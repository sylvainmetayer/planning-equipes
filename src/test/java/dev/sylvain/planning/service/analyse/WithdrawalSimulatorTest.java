package dev.sylvain.planning.service.analyse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.NiveauCompetence;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.analyse.WithdrawalSimulator.Bound;
import dev.sylvain.planning.service.analyse.WithdrawalSimulator.WithdrawalSimulation;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Plain Java, no Quarkus and no solve: the simulation reads the seats and the referential alone. */
class WithdrawalSimulatorTest {

    private static final LocalDate JOUR = LocalDate.of(2026, 7, 10);

    private final WithdrawalSimulator simulator = new WithdrawalSimulator();

    @Test
    void sameSeedRateAndPlanGiveTheSameResult() {
        PlanningEvenement plan = twoStandsTwoHolders();

        WithdrawalSimulation first = simulator.simulate(plan, JOUR, 0.3, 42L, 300, false);
        WithdrawalSimulation second = simulator.simulate(plan, JOUR, 0.3, 42L, 300, false);

        assertThat(second).isEqualTo(first);
        assertThat(first.drawsDone()).isEqualTo(300);
        assertThat(first.bound()).isEqualTo(Bound.NONE);
        assertThat(first.seed()).isEqualTo(42L);
    }

    @Test
    void aSecondSimulationWhileOneRunsIsTurnedAwayAtOnce() throws Exception {
        var loading = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        var pool = java.util.concurrent.Executors.newSingleThreadExecutor();
        try {
            var first = pool.submit(() -> simulator.simulateAlone(
                    () -> {
                        loading.countDown();
                        try {
                            release.await();
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                        return twoStandsTwoHolders();
                    },
                    JOUR,
                    0.3,
                    1L,
                    10,
                    false));
            loading.await();

            assertThatThrownBy(() -> simulator.simulateAlone(
                            WithdrawalSimulatorTest::twoStandsTwoHolders, JOUR, 0.3, 1L, 10, false))
                    .isInstanceOf(BusinessError.Conflict.class)
                    .hasMessage("Une simulation est déjà en cours, réessayez dans un instant.");

            release.countDown();
            assertThat(first.get().drawsDone()).isEqualTo(10);
            // The permit came back: the next one computes.
            assertThat(simulator
                            .simulateAlone(WithdrawalSimulatorTest::twoStandsTwoHolders, JOUR, 0.3, 1L, 10, false)
                            .drawsDone())
                    .isEqualTo(10);
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }

    @Test
    void aZeroRateFlagsNothing() {
        WithdrawalSimulation result = simulator.simulate(twoStandsTwoHolders(), JOUR, 0.0, 1L, 200, false);

        assertThat(result.simulatedSlots()).isEqualTo(2);
        assertThat(result.exposedSlots()).isZero();
        assertThat(result.mostExposed()).isEmpty();
        assertThat(result.probabilityAnyShort()).isZero();
    }

    @Test
    void aFullRateFlagsEverySlotEveryTime() {
        WithdrawalSimulation result = simulator.simulate(twoStandsTwoHolders(), JOUR, 1.0, 1L, 50, false);

        assertThat(result.exposedSlots()).isEqualTo(2);
        assertThat(result.mostExposed()).allSatisfy(slot -> {
            assertThat(slot.probability()).isEqualTo(1.0);
            assertThat(slot.probabilityWithReinforcement()).isEqualTo(1.0);
        });
        assertThat(result.probabilityAnyShort()).isEqualTo(1.0);
        assertThat(result.meanShortSlots()).isEqualTo(2.0);
    }

    @Test
    void aFreeCompetentSubstituteCatchesMostWithdrawals() {
        // Alice holds the seat, Bob is free and competent: the seat stays held
        // unless both are absent — about a quarter of the draws at 50 %.
        Stand stand = stand("A", "JEUX");
        Creneau matin = creneau(1, LocalTime.of(10, 0), LocalTime.of(12, 0));
        Animateur alice = animateur("alice", "JEUX");
        Animateur bob = animateur("bob", "JEUX");

        WithdrawalSimulation result = simulator.simulate(
                new PlanningEvenement(JOUR, List.of(alice, bob), seats(stand, matin, alice)),
                JOUR,
                0.5,
                7L,
                WithdrawalSimulator.MAX_DRAWS,
                false);

        assertThat(result.mostExposed().getFirst().probability()).isBetween(0.2, 0.3);
    }

    @Test
    void aMinorNeverStandsInWhereTheHardRulesForbidIt() {
        // Bob is competent and free, but a minor on a stand reserved for adults.
        Stand stand = stand("A", "JEUX");
        stand.setReserveMajeurs(true);
        Creneau matin = creneau(1, LocalTime.of(10, 0), LocalTime.of(12, 0));
        Animateur alice = animateur("alice", "JEUX");
        Animateur bob = animateur("bob", "JEUX");
        bob.setDateNaissance(JOUR.minusYears(16));

        WithdrawalSimulation result = simulator.simulate(
                new PlanningEvenement(JOUR, List.of(alice, bob), seats(stand, matin, alice)),
                JOUR,
                0.5,
                7L,
                WithdrawalSimulator.MAX_DRAWS,
                false);

        assertThat(result.mostExposed().getFirst().probability()).isBetween(0.45, 0.55);
    }

    @Test
    void aPolyvalentStandsInOnOneWindowAtATime() {
        // Two overlapping stands, one polyvalent free for both. At 50 %, with
        // the polyvalent taken once, a draw leaves 0.625 slot short on average;
        // counted twice, it would leave 0.5.
        Creneau matin = creneau(1, LocalTime.of(10, 0), LocalTime.of(12, 0));
        Stand a = stand("A", "JEUX");
        Stand b = stand("B", "JEUX");
        Animateur alice = animateur("alice", "JEUX");
        Animateur bob = animateur("bob", "JEUX");
        Animateur polyvalent = animateur("poly", "AUTRE");
        polyvalent.setPolyvalent(true);
        List<PosteAffectation> postes = new ArrayList<>(seats(a, matin, alice));
        postes.addAll(seats(b, matin, bob));

        WithdrawalSimulation result = simulator.simulate(
                new PlanningEvenement(JOUR, List.of(alice, bob, polyvalent), postes),
                JOUR,
                0.5,
                3L,
                WithdrawalSimulator.MAX_DRAWS,
                false);

        assertThat(result.meanShortSlots()).isBetween(0.58, 0.67);
    }

    @Test
    void aLockedHolderIsNeverDrawnAbsent() {
        Stand stand = stand("A", "JEUX");
        Creneau matin = creneau(1, LocalTime.of(10, 0), LocalTime.of(12, 0));
        Animateur alice = animateur("alice", "JEUX");
        List<PosteAffectation> postes = seats(stand, matin, alice);
        postes.getFirst().setVerrouille(true);

        WithdrawalSimulation result =
                simulator.simulate(new PlanningEvenement(JOUR, List.of(alice), postes), JOUR, 1.0, 1L, 20, false);

        assertThat(result.exposedSlots()).isZero();
    }

    @Test
    void pastDaysAndSlotsAlreadyShortAreLeftOut() {
        Stand stand = stand("A", "JEUX");
        Animateur alice = animateur("alice", "JEUX");
        List<PosteAffectation> postes = new ArrayList<>(seats(stand, creneau(1, JOUR.minusDays(1)), alice));
        postes.addAll(seats(stand, creneau(2, JOUR), (Animateur) null));

        WithdrawalSimulation result =
                simulator.simulate(new PlanningEvenement(JOUR, List.of(alice), postes), JOUR, 1.0, 1L, 20, false);

        assertThat(result.pastDaysExcluded()).isEqualTo(1);
        assertThat(result.alreadyShortSlots()).isEqualTo(1);
        assertThat(result.simulatedSlots()).isZero();
        assertThat(result.drawsDone()).isZero();
    }

    @Test
    void theTimeLimitStopsTheRunAndSaysSo() {
        WithdrawalSimulation result =
                simulator.simulate(twoStandsTwoHolders(), JOUR, 0.1, 1L, 100, false, Duration.ZERO);

        assertThat(result.drawsDone()).isEqualTo(1);
        assertThat(result.drawsRequested()).isEqualTo(100);
        assertThat(result.bound()).isEqualTo(Bound.TIME);
    }

    @Test
    void noRateIsInventedAndTheDrawsAreBounded() {
        PlanningEvenement plan = twoStandsTwoHolders();

        assertThatThrownBy(() -> simulator.simulate(plan, JOUR, null, 1L, 10, false))
                .isInstanceOf(BusinessError.Invalid.class);
        assertThatThrownBy(() -> simulator.simulate(plan, JOUR, 1.5, 1L, 10, false))
                .isInstanceOf(BusinessError.Invalid.class);
        assertThatThrownBy(() -> simulator.simulate(plan, JOUR, 0.1, 1L, WithdrawalSimulator.MAX_DRAWS + 1, false))
                .isInstanceOf(BusinessError.Invalid.class);
    }

    private static PlanningEvenement twoStandsTwoHolders() {
        Creneau matin = creneau(1, LocalTime.of(10, 0), LocalTime.of(12, 0));
        Animateur alice = animateur("alice", "JEUX");
        Animateur bob = animateur("bob", "ESCAPE");
        List<PosteAffectation> postes = new ArrayList<>(seats(stand("A", "JEUX"), matin, alice));
        postes.addAll(seats(stand("B", "ESCAPE"), matin, bob));
        return new PlanningEvenement(JOUR, List.of(alice, bob), postes);
    }

    private static Stand stand(String id, String typologie) {
        return new Stand(id, id, Set.of(typologie), 1, 1, false);
    }

    private static Creneau creneau(long id, LocalTime debut, LocalTime fin) {
        return new Creneau(id, 1, JOUR, debut, fin);
    }

    private static Creneau creneau(long id, LocalDate date) {
        return new Creneau(id, 1, date, LocalTime.of(10, 0), LocalTime.of(12, 0));
    }

    private static Animateur animateur(String id, String typologie) {
        Animateur animateur = new Animateur(id, id, id.toUpperCase(Locale.ROOT), LocalDate.of(1990, 1, 1), false);
        animateur.getCompetences().put(typologie, NiveauCompetence.AUTONOME);
        return animateur;
    }

    private static List<PosteAffectation> seats(Stand stand, Creneau creneau, Animateur... titulaires) {
        List<PosteAffectation> postes = new ArrayList<>();
        for (int seat = 0; seat < titulaires.length; seat++) {
            PosteAffectation poste =
                    new PosteAffectation(stand.getId() + "-" + creneau.getId() + "-" + seat, stand, creneau);
            poste.setAnimateur(titulaires[seat]);
            postes.add(poste);
        }
        return postes;
    }
}
