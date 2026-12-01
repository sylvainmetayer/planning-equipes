package dev.sylvain.planning.service.solve;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.NiveauCompetence;
import dev.sylvain.planning.domain.ParametresQualite;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.service.EmptyReferenceData;
import dev.sylvain.planning.service.analyse.FeasibilityAnalyzer;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.eclipse.microprofile.config.spi.ConfigProviderResolver;
import org.junit.jupiter.api.Test;

/**
 * A restart empties {@link ConstraintAnalysisStore} while the plan it describes
 * stays in the database — and the screens reading it must not pretend the plan
 * was never analysed.
 *
 * <p>That is the whole defect this class pins: the Problèmes tab of the
 * Diagnostic screen merges the feasibility causes, which are recomputed on
 * every read, with the violations of the analysis, which lived in memory only.
 * The morning after a deployment, « Actualiser » brought back the first half
 * and silently dropped the second — the rules in default disappeared from a
 * plan that still broke them, and no amount of refreshing brought them back
 * before the next solve.</p>
 */
class ConstraintAnalysisStoreRestartTest {

    /** The rule the plan below breaks exactly once — see {@link #planWithOneViolation()}. */
    private static final String CONTRAINTE = "standComplexeAvecReferent";

    /**
     * Nothing recorded, a plan in the database: the analysis is derived from
     * that plan instead of coming back as "never analysed".
     */
    @Test
    void aRestartedProcessStillReportsTheAnalysisOfThePersistedPlan() {
        PersistenceStub persistence = new PersistenceStub();
        ConstraintAnalysisStore store = storeAfterRestart(persistence);

        ConstraintAnalysisStore.StoredAnalysis analysis = store.latest();

        assertThat(analysis).isNotNull();
        assertThat(analysis.analysedAt()).isNotNull();
        assertThat(analysis.diagnostic().contraintes())
                .filteredOn(contrainte -> contrainte.name().equals(CONTRAINTE))
                .singleElement()
                .satisfies(contrainte -> assertThat(contrainte.matchCount()).isEqualTo(1));
    }

    /**
     * A reloaded plan carries no score, and the derivation scores it once:
     * the score the screens read is that one, not an empty one.
     */
    @Test
    void theDerivedAnalysisCarriesTheScoreOfTheReloadedPlan() {
        ConstraintAnalysisStore store = storeAfterRestart(new PersistenceStub());

        String score = store.latest().diagnostic().score();

        assertThat(score).matches("-?\\d+hard/-?\\d+medium/-?\\d+soft").isNotEqualTo("0hard/0medium/0soft");
    }

    /** Derived once and kept: refreshing a screen must not re-score the plan every time. */
    @Test
    void theDerivedAnalysisIsKeptRatherThanRecomputedOnEveryRead() {
        PersistenceStub persistence = new PersistenceStub();
        ConstraintAnalysisStore store = storeAfterRestart(persistence);

        store.latest();
        store.latest();

        assertThat(persistence.loads.get()).isEqualTo(1);
    }

    /**
     * The ordinary state before the first solve: no plan, no analysis — and the
     * referential is not loaded to establish it, the seats are counted.
     */
    @Test
    void anEditionWithoutAPersistedPlanIsAnsweredWithoutLoadingIt() {
        PersistenceStub persistence = new PersistenceStub();
        persistence.sieges = 0;
        ConstraintAnalysisStore store = storeAfterRestart(persistence);

        assertThat(store.latest()).isNull();
        assertThat(persistence.loads.get()).isZero();
    }

    /**
     * Best-effort: a plan that cannot be read leaves the readers with the
     * "never analysed" state they already handle, rather than turning every
     * screen that shows a diagnostic into an error.
     */
    @Test
    void anAnalysisThatCannotBeProducedIsNotAnErrorForItsReaders() {
        PersistenceStub persistence = new PersistenceStub() {
            @Override
            public PlanningEvenement loadPersistedPlanning() {
                throw new IllegalStateException("database down");
            }
        };
        ConstraintAnalysisStore store = storeAfterRestart(persistence);

        assertThat(store.latest()).isNull();
    }

    /** A recorded analysis stands: the derivation is a fallback, not a second opinion. */
    @Test
    void aRecordedAnalysisIsServedWithoutTouchingTheDatabase() {
        PersistenceStub persistence = new PersistenceStub();
        PlanningService planningService = planningService(persistence);
        ConstraintAnalysisStore store = new ConstraintAnalysisStore(null, planningService, persistence);

        store.store(planningService.diagnosePersistedPlan());
        int loadsAfterRecording = persistence.loads.get();
        store.latest();

        assertThat(persistence.loads.get()).isEqualTo(loadsAfterRecording);
    }

    /**
     * After a restart every screen asks at once: readers arriving together on
     * an empty store wait for one derivation instead of each scoring the plan.
     */
    @Test
    void concurrentReadersOnAnEmptyStoreScoreThePlanOnce() throws Exception {
        PersistenceStub persistence = new PersistenceStub() {
            @Override
            public PlanningEvenement loadPersistedPlanning() {
                try {
                    Thread.sleep(300);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return super.loadPersistedPlanning();
            }
        };
        ConstraintAnalysisStore store = storeAfterRestart(persistence);
        int readers = 8;
        CyclicBarrier start = new CyclicBarrier(readers);
        ExecutorService pool = Executors.newFixedThreadPool(readers);
        try {
            List<Future<ConstraintAnalysisStore.StoredAnalysis>> answers = new ArrayList<>();
            for (int i = 0; i < readers; i++) {
                answers.add(pool.submit(() -> {
                    start.await();
                    return store.latest();
                }));
            }
            Set<ConstraintAnalysisStore.StoredAnalysis> distinct = new HashSet<>();
            for (Future<ConstraintAnalysisStore.StoredAnalysis> answer : answers) {
                distinct.add(answer.get(30, TimeUnit.SECONDS));
            }

            assertThat(persistence.loads.get()).isEqualTo(1);
            assertThat(distinct).singleElement().isNotNull();
        } finally {
            pool.shutdownNow();
        }
    }

    /**
     * Sharing a derivation keeps nothing stale: once the plan is rewritten, the
     * refresh of the Contraintes screen scores the new plan, and the readers
     * after it are served that one.
     */
    @Test
    void aRewrittenPlanIsScoredAfreshByTheRefresh() {
        PersistenceStub persistence = new PersistenceStub();
        ConstraintAnalysisStore store = storeAfterRestart(persistence);
        assertThat(store.latest().diagnostic().contraintes())
                .filteredOn(contrainte -> contrainte.name().equals(CONTRAINTE))
                .singleElement()
                .satisfies(contrainte -> assertThat(contrainte.matchCount()).isEqualTo(1));

        persistence.violation = false;
        ConstraintAnalysisStore.StoredAnalysis refreshed = store.refreshFromPersistedPlan();

        assertThat(persistence.loads.get()).isEqualTo(2);
        assertThat(store.latest()).isSameAs(refreshed);
        assertThat(refreshed.diagnostic().contraintes())
                .filteredOn(contrainte -> contrainte.name().equals(CONTRAINTE))
                .allSatisfy(contrainte -> assertThat(contrainte.matchCount()).isZero());
    }

    /** The store as a freshly started process holds it: empty, over a database that is not. */
    private static ConstraintAnalysisStore storeAfterRestart(PersistenceStub persistence) {
        return new ConstraintAnalysisStore(null, planningService(persistence), persistence);
    }

    private static PlanningService planningService(PersistenceStub persistence) {
        return new PlanningService(
                2L,
                1L,
                ParametresQualite.EMPLACEMENTS_DISTINCTS_PAR_JOUR_MAX_PAR_DEFAUT,
                new EmptyReferenceData(),
                new FeasibilityAnalyzer(),
                persistence,
                null,
                ConfigProviderResolver.instance().getBuilder().build());
    }

    /** The database, reduced to the two questions this store asks it. */
    private static class PersistenceStub extends PlanningPersistenceService {

        PersistenceStub() {
            super(null, null, null, null, null);
        }

        private final AtomicInteger loads = new AtomicInteger();
        private int sieges = 1;
        private boolean violation = true;

        @Override
        public int countPersistedAssignments() {
            return sieges;
        }

        @Override
        public PlanningEvenement loadPersistedPlanning() {
            loads.incrementAndGet();
            return violation ? planWithOneViolation() : planWithoutViolation();
        }
    }

    /** The same seat held by a referent: {@code standComplexeAvecReferent} has nothing to say. */
    private static PlanningEvenement planWithoutViolation() {
        PlanningEvenement plan = planWithOneViolation();
        plan.getPostes().getFirst().getAnimateur().setCompetences(Map.of("STRATEGIE", NiveauCompetence.REFERENT));
        return plan;
    }

    /**
     * One beginner alone on a complex stand: {@code standComplexeAvecReferent}
     * fires once, and nothing else does — the animateur is skilled for and
     * wishes the typology, so neither {@code appreciationIncompatible} nor
     * {@code souhaitsIncompatibles} joins in.
     */
    private static PlanningEvenement planWithOneViolation() {
        Stand stand = new Stand("S1", "S1", Set.of("STRATEGIE"), 1, 1, false);
        Creneau creneau = new Creneau(1L, 1, LocalDate.of(2026, 7, 8), LocalTime.of(9, 0), LocalTime.of(13, 0));
        Animateur debutant = new Animateur("D1", "D1", "D1", LocalDate.of(2000, 1, 1), false);
        debutant.setCompetences(Map.of("STRATEGIE", NiveauCompetence.DEBUTANT));
        debutant.setSouhaits(Set.of("STRATEGIE"));
        PosteAffectation poste = new PosteAffectation("P1", stand, creneau);
        poste.setAnimateur(debutant);
        return new PlanningEvenement(creneau.getDate(), List.of(debutant), List.of(poste));
    }
}
