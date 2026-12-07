package dev.sylvain.planning.service.solve;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.service.solve.ProblemBuilder.StatistiquesIncremental;
import dev.sylvain.planning.service.solve.ReplanificationDiff.ChangementAffectation;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The reconciliation of an incremental re-solve (issue #86), exercised on
 * {@code ProblemBuilder.figerPostesIncremental} and on the diff directly: no
 * database, no Quarkus context, no solve.
 *
 * <p>What these tests pin down is the perimeter itself — which seats the solver
 * is even allowed to touch. Getting it wrong is not a cosmetic bug: too wide
 * and a validated plan silently reshuffles, too narrow and the seat a
 * last-minute absence just emptied stays empty.</p>
 */
class PlanningServiceIncrementalTest {

    private static final LocalDate J1 = LocalDate.of(2026, 7, 8);
    private static final LocalDate J2 = LocalDate.of(2026, 7, 9);

    private final Stand standA = new Stand("STAND-A", "Stand A", Set.of("STRATEGIE"), 2, 2, false);
    private final Stand standB = new Stand("STAND-B", "Stand B", Set.of("STRATEGIE"), 1, 1, false);
    private final Creneau matinJ1 = new Creneau(1L, 1, J1, LocalTime.of(9, 0), LocalTime.of(13, 0));
    private final Creneau matinJ2 = new Creneau(2L, 2, J2, LocalTime.of(9, 0), LocalTime.of(13, 0));
    private final Animateur alice = new Animateur("A1", "Alice", "Martin", LocalDate.of(2000, 1, 1), false);
    private final Animateur bob = new Animateur("A2", "Bob", "Durand", LocalDate.of(2000, 1, 1), false);

    private final List<Animateur> animateurs = List.of(alice, bob);

    private static String key(String standId, long creneauId) {
        return PlanningPersistenceService.standCreneauKey(standId, creneauId);
    }

    private static PosteAffectation poste(String id, Stand stand, Creneau creneau) {
        return new PosteAffectation(id, stand, creneau);
    }

    @Test
    void unSiegeEncoreValideEstFigeAvecSonTitulaire() {
        List<PosteAffectation> postes = List.of(poste("p0", standA, matinJ1), poste("p1", standA, matinJ1));

        StatistiquesIncremental stats = ProblemBuilder.figerPostesIncremental(
                postes, animateurs, Map.of(key("STAND-A", 1L), List.of("A1", "A2")), ReplanificationScope.automatic());

        assertThat(postes.get(0).getAnimateur()).isEqualTo(alice);
        assertThat(postes.get(0).isVerrouille()).isTrue();
        assertThat(postes.get(1).getAnimateur()).isEqualTo(bob);
        assertThat(postes.get(1).isVerrouille()).isTrue();
        assertThat(stats).isEqualTo(new StatistiquesIncremental(2, 2, 0, 0, 0, 0, 0));
    }

    @Test
    void unSiegeInvalideParUneIndisponibiliteFraicheEstLibere() {
        // The late change the whole feature exists for: Alice declares herself
        // unavailable on J1 after the plan was solved.
        alice.setJoursIndisponibles(Set.of(J1));
        List<PosteAffectation> postes = List.of(poste("p0", standA, matinJ1), poste("p1", standA, matinJ2));

        StatistiquesIncremental stats = ProblemBuilder.figerPostesIncremental(
                postes,
                animateurs,
                Map.of(key("STAND-A", 1L), List.of("A1"), key("STAND-A", 2L), List.of("A1")),
                ReplanificationScope.automatic());

        assertThat(postes.get(0).getAnimateur()).isNull();
        assertThat(postes.get(0).isVerrouille()).isFalse();
        // The other day is untouched: only what the change invalidated re-opens.
        assertThat(postes.get(1).getAnimateur()).isEqualTo(alice);
        assertThat(postes.get(1).isVerrouille()).isTrue();
        assertThat(stats).isEqualTo(new StatistiquesIncremental(2, 1, 1, 0, 0, 0, 0));
    }

    @Test
    void unTitulaireSupprimeDuReferentielLibereSonSiege() {
        List<PosteAffectation> postes = List.of(poste("p0", standA, matinJ1));

        StatistiquesIncremental stats = ProblemBuilder.figerPostesIncremental(
                postes, animateurs, Map.of(key("STAND-A", 1L), List.of("DISPARU")), ReplanificationScope.automatic());

        assertThat(postes.get(0).getAnimateur()).isNull();
        assertThat(stats.postesLiberes()).isEqualTo(1);
    }

    @Test
    void unSiegeNouveauOuJamaisPourvuResteLibreSansCompterCommeLibere() {
        // p1 is a seat the previous solve left empty, p2 belongs to a stand
        // added since: neither was ever staffed, so neither was "freed".
        List<PosteAffectation> postes =
                List.of(poste("p0", standA, matinJ1), poste("p1", standA, matinJ1), poste("p2", standB, matinJ1));

        StatistiquesIncremental stats = ProblemBuilder.figerPostesIncremental(
                postes, animateurs, Map.of(key("STAND-A", 1L), List.of("A1")), ReplanificationScope.automatic());

        assertThat(postes.get(1).getAnimateur()).isNull();
        assertThat(postes.get(2).getAnimateur()).isNull();
        assertThat(stats).isEqualTo(new StatistiquesIncremental(3, 1, 0, 0, 2, 0, 0));
    }

    @Test
    void lePerimetreManuelRouvreUnAnimateurUnJourOuUnStandEncoreValides() {
        List<PosteAffectation> byAnimateur = List.of(poste("p0", standA, matinJ1), poste("p1", standA, matinJ1));
        Map<String, List<String>> persiste = Map.of(key("STAND-A", 1L), List.of("A1", "A2"));

        StatistiquesIncremental stats = ProblemBuilder.figerPostesIncremental(
                byAnimateur, animateurs, persiste, new ReplanificationScope(Set.of("A1"), Set.of(), Set.of()));

        // Alice's seat is re-opened even though nothing invalidated it — that is
        // the operator saying "elle se désiste, refais-le".
        assertThat(byAnimateur.get(0).getAnimateur()).isNull();
        assertThat(byAnimateur.get(1).getAnimateur()).isEqualTo(bob);
        assertThat(stats).isEqualTo(new StatistiquesIncremental(2, 1, 0, 1, 0, 0, 0));

        List<PosteAffectation> parJour = List.of(poste("p0", standA, matinJ1), poste("p1", standA, matinJ2));
        ProblemBuilder.figerPostesIncremental(
                parJour,
                animateurs,
                Map.of(key("STAND-A", 1L), List.of("A1"), key("STAND-A", 2L), List.of("A2")),
                new ReplanificationScope(Set.of(), Set.of(J1), Set.of()));
        assertThat(parJour.get(0).getAnimateur()).isNull();
        assertThat(parJour.get(1).getAnimateur()).isEqualTo(bob);

        List<PosteAffectation> parStand = List.of(poste("p0", standA, matinJ1), poste("p1", standB, matinJ1));
        ProblemBuilder.figerPostesIncremental(
                parStand,
                animateurs,
                Map.of(key("STAND-A", 1L), List.of("A1"), key("STAND-B", 1L), List.of("A2")),
                new ReplanificationScope(Set.of(), Set.of(), Set.of("STAND-B")));
        assertThat(parStand.get(0).getAnimateur()).isEqualTo(alice);
        assertThat(parStand.get(1).getAnimateur()).isNull();
    }

    @Test
    void aReopenedDayKeepsWhoConfirmedUnlessNamedOrNoLongerValid() {
        Map<String, List<String>> persisted = Map.of(key("STAND-A", 1L), List.of("A1", "A2"));
        ReplanificationScope day = new ReplanificationScope(Set.of(), Set.of(J1), Set.of(), true);

        List<PosteAffectation> kept = List.of(poste("p0", standA, matinJ1), poste("p1", standA, matinJ1));
        StatistiquesIncremental stats =
                ProblemBuilder.figerPostesIncremental(kept, animateurs, persisted, day, null, Set.of("A1"));
        // Alice confirmed: her seat stays pinned while Bob's is re-opened with the day.
        assertThat(kept.get(0).getAnimateur()).isEqualTo(alice);
        assertThat(kept.get(0).isVerrouille()).isTrue();
        assertThat(kept.get(1).getAnimateur()).isNull();
        assertThat(stats).isEqualTo(new StatistiquesIncremental(2, 1, 0, 1, 0, 0, 0));

        // Naming her is the operator's word: it wins over her confirmation.
        List<PosteAffectation> named = List.of(poste("p0", standA, matinJ1), poste("p1", standA, matinJ1));
        ProblemBuilder.figerPostesIncremental(
                named,
                animateurs,
                persisted,
                new ReplanificationScope(Set.of("A1"), Set.of(), Set.of(), true),
                null,
                Set.of("A1"));
        assertThat(named.get(0).getAnimateur()).isNull();

        // A confirmed seat she can no longer hold is freed, never pinned on a violation.
        alice.setJoursIndisponibles(Set.of(J1));
        List<PosteAffectation> invalid = List.of(poste("p0", standA, matinJ1), poste("p1", standA, matinJ1));
        ProblemBuilder.figerPostesIncremental(invalid, animateurs, persisted, day, null, Set.of("A1"));
        assertThat(invalid.get(0).getAnimateur()).isNull();
        assertThat(invalid.get(0).isVerrouille()).isFalse();
    }

    @Test
    void theConfirmedWhoseCellsChangedAreReportedAndOnlyThey() {
        PlanningEvenement solved =
                planningWith(affecte(poste("p0", standA, matinJ1), bob), affecte(poste("p1", standA, matinJ2), alice));

        List<String> moved = ReplanificationDiff.moved(
                Set.of("A1", "A2"),
                Map.of(key("STAND-A", 1L), List.of("A1", "A2"), key("STAND-A", 2L), List.of("A1")),
                solved);

        // Bob still holds his one cell; Alice lost the first of her two.
        assertThat(moved).containsExactly("A1");
    }

    @Test
    void unePermutationDeSiegesInterchangeablesNEstPasUnChangement() {
        // Same crew on the same stand × créneau, seats swapped: nobody's
        // planning changed, so nobody must be told it did.
        PlanningEvenement solved =
                planningWith(affecte(poste("p0", standA, matinJ1), bob), affecte(poste("p1", standA, matinJ1), alice));

        List<ChangementAffectation> changements =
                ReplanificationDiff.compute(Map.of(key("STAND-A", 1L), List.of("A1", "A2")), solved);

        assertThat(changements).isEmpty();
    }

    @Test
    void unRemplacementEstRapporteAvecLesDeuxEquipesEnClair() {
        PlanningEvenement solved =
                planningWith(affecte(poste("p0", standA, matinJ1), bob), affecte(poste("p1", standA, matinJ2), alice));

        List<ChangementAffectation> changements = ReplanificationDiff.compute(
                Map.of(key("STAND-A", 1L), List.of("A1"), key("STAND-A", 2L), List.of("A1")), solved);

        assertThat(changements).singleElement().satisfies(changement -> {
            assertThat(changement.standId()).isEqualTo("STAND-A");
            assertThat(changement.date()).isEqualTo(J1.toString());
            assertThat(changement.avant()).containsExactly("Alice Martin");
            assertThat(changement.apres()).containsExactly("Bob Durand");
        });
    }

    @Test
    void unSiegeVideApresCoupEstRapporteCommeUneEquipeVide() {
        PlanningEvenement solved = planningWith(poste("p0", standA, matinJ1));

        List<ChangementAffectation> changements =
                ReplanificationDiff.compute(Map.of(key("STAND-A", 1L), List.of("A1")), solved);

        assertThat(changements).singleElement().satisfies(changement -> {
            assertThat(changement.avant()).containsExactly("Alice Martin");
            assertThat(changement.apres()).isEmpty();
        });
    }

    /* ---- The days a solve moved: what withdraws a « relu et accepté » ---- */

    @Test
    void aDayWhoseCrewChangedIsReportedAsMoved() {
        PlanningEvenement solved =
                planningWith(affecte(poste("p0", standA, matinJ1), bob), affecte(poste("p1", standA, matinJ2), alice));

        assertThat(ReplanificationDiff.joursModifies(
                        Map.of(key("STAND-A", 1L), List.of("A1"), key("STAND-A", 2L), List.of("A1")), solved))
                .containsExactly(J1);
    }

    /** Two interchangeable seats swapping holders is not a change anybody read differently. */
    @Test
    void swappingTwoInterchangeableSeatsMovesNoDay() {
        PlanningEvenement solved =
                planningWith(affecte(poste("p0", standA, matinJ1), bob), affecte(poste("p1", standA, matinJ1), alice));

        assertThat(ReplanificationDiff.joursModifies(Map.of(key("STAND-A", 1L), List.of("A1", "A2")), solved))
                .isEmpty();
    }

    /** A cell that had nobody and now has somebody moved just as much as a swap. */
    @Test
    void aCellFilledForTheFirstTimeMovesItsDay() {
        PlanningEvenement solved = planningWith(affecte(poste("p0", standB, matinJ2), alice));

        assertThat(ReplanificationDiff.joursModifies(Map.of(), solved)).containsExactly(J2);
    }

    @Test
    void aDayReportedOnceHoweverManyOfItsCellsMoved() {
        PlanningEvenement solved =
                planningWith(affecte(poste("p0", standA, matinJ1), bob), affecte(poste("p1", standB, matinJ1), alice));

        assertThat(ReplanificationDiff.joursModifies(Map.of(), solved)).containsExactly(J1);
    }

    /**
     * A cell held before and gone from the solved plan — its opening withdrawn
     * — moved its day: nothing of what was read there is worked any more.
     */
    @Test
    void aCellTheSolvedPlanNoLongerHasMovesItsDay() {
        PlanningEvenement solved = planningWith(affecte(poste("p0", standA, matinJ1), alice));

        assertThat(ReplanificationDiff.joursModifies(
                        Map.of(key("STAND-A", 1L), List.of("A1"), key("STAND-B", 2L), List.of("A2")),
                        Map.of(key("STAND-A", 1L), J1, key("STAND-B", 2L), J2),
                        solved))
                .containsExactly(J2);
    }

    /** Without its date, a vanished cell cannot name a day: it is left out rather than guessed. */
    @Test
    void aVanishedCellWithoutADateMovesNoDay() {
        PlanningEvenement solved = planningWith(affecte(poste("p0", standA, matinJ1), alice));

        assertThat(ReplanificationDiff.joursModifies(
                        Map.of(key("STAND-A", 1L), List.of("A1"), key("STAND-B", 2L), List.of("A2")), solved))
                .isEmpty();
    }

    /** A day is frozen only once every one of its seats has started: one seat ahead and it is recomputed. */
    @Test
    void aDayIsFrozenOnlyWhenEveryOneOfItsSeatsIsPast() {
        PosteAffectation matinPasse = poste("p0", standA, matinJ1);
        matinPasse.setPasse(true);
        PosteAffectation autrePasse = poste("p1", standB, matinJ1);
        autrePasse.setPasse(true);
        PosteAffectation j2Passe = poste("p2", standA, matinJ2);
        j2Passe.setPasse(true);
        PosteAffectation j2AVenir = poste("p3", standB, matinJ2);

        assertThat(SolvePipeline.frozenDays(planningWith(matinPasse, autrePasse, j2Passe, j2AVenir)))
                .containsExactly(J1);
    }

    private static PosteAffectation affecte(PosteAffectation poste, Animateur animateur) {
        poste.setAnimateur(animateur);
        return poste;
    }

    private PlanningEvenement planningWith(PosteAffectation... postes) {
        return new PlanningEvenement(J1, animateurs, new ArrayList<>(List.of(postes)));
    }
}
