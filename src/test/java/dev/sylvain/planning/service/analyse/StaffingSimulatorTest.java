package dev.sylvain.planning.service.analyse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.analyse.StaffingAnalyzer.StaffingRules;
import dev.sylvain.planning.service.analyse.StaffingAnalyzer.StaffingSummary;
import dev.sylvain.planning.service.analyse.StaffingSimulator.Hypothesis;
import dev.sylvain.planning.service.analyse.StaffingSimulator.HypothesisKind;
import dev.sylvain.planning.service.analyse.StaffingSimulator.Inputs;
import dev.sylvain.planning.service.analyse.StaffingSimulator.StaffingSimulation;
import dev.sylvain.planning.service.referentiel.TypologieItem;
import dev.sylvain.planning.service.solve.ProblemBuilder.Seats;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/**
 * Each hypothesis of the « Et si… » panel alone, then together, on one fixture:
 * stand A holds two seats and stand B one on the first two timeslots of the
 * day, A alone holds the third. Three adults and a minor are known.
 */
class StaffingSimulatorTest {

    private static final LocalDate JOUR = LocalDate.of(2026, 7, 10);

    private static final Stand A = new Stand("A", "A", Set.of("JEUX"), 2, 2, false);
    private static final Stand B = new Stand("B", "B", Set.of("JEUX"), 1, 1, false);
    private static final Creneau MATIN = new Creneau(1L, 1, JOUR, LocalTime.of(10, 0), LocalTime.of(12, 0));
    private static final Creneau MIDI = new Creneau(2L, 1, JOUR, LocalTime.of(12, 0), LocalTime.of(14, 0));
    private static final Creneau APRES_MIDI = new Creneau(3L, 1, JOUR, LocalTime.of(14, 0), LocalTime.of(16, 0));

    private final StaffingAnalyzer analyzer = new StaffingAnalyzer();

    private final List<PosteAffectation> postes = new ArrayList<>();

    private final List<Animateur> animateurs =
            List.of(adult("M1"), adult("M2"), adult("M3"), new Animateur("m1", null, null, JOUR.minusYears(17), false));

    StaffingSimulatorTest() {
        postes.addAll(seats(A, MATIN, 2));
        postes.addAll(seats(B, MATIN, 1));
        postes.addAll(seats(A, MIDI, 2));
        postes.addAll(seats(B, MIDI, 1));
        postes.addAll(seats(A, APRES_MIDI, 2));
    }

    @Test
    void aTeamChangePastFiftyIsRefused() {
        assertThatThrownBy(() -> simulate(List.of(team(HypothesisKind.MAJEURS, 51))))
                .isInstanceOf(BusinessError.Invalid.class);
        assertThatThrownBy(() -> simulate(List.of(team(HypothesisKind.MINEURS, -51))))
                .isInstanceOf(BusinessError.Invalid.class);
        simulate(List.of(team(HypothesisKind.MAJEURS, 50)));
    }

    @Test
    void aSecondSimulationWhileOneRunsIsTurnedAwayAndTheFirstKeepsItsPermit() {
        Semaphore permit = new Semaphore(1);
        String inner = StaffingSimulator.whileAlone(permit, () -> {
            assertThatThrownBy(() -> StaffingSimulator.whileAlone(permit, () -> "second"))
                    .isInstanceOf(BusinessError.Conflict.class);
            return "first";
        });
        assertThat(inner).isEqualTo("first");
        assertThat(StaffingSimulator.whileAlone(permit, () -> "after")).isEqualTo("after");
    }

    @Test
    void withoutHypothesisTheBoundsAreTheEditionsAndNothingMoves() {
        StaffingSimulation simulation = simulate(List.of());

        assertThat(simulation.avant().picSimultane()).isEqualTo(3);
        assertThat(simulation.avant().effectif()).isEqualTo(4);
        assertThat(simulation.avant().majeurs()).isEqualTo(3);
        assertThat(simulation.apres()).isEqualTo(simulation.avant());
        assertThat(simulation.parHypothese()).isEmpty();
    }

    @Test
    void moreAdultsMoveTheMarginsAndNoBound() {
        StaffingSimulation simulation = simulate(List.of(team(HypothesisKind.MAJEURS, 2)));

        assertThat(simulation.ecart().minimumTotal()).isZero();
        assertThat(simulation.ecart().picSimultane()).isZero();
        assertThat(simulation.ecart().effectif()).isEqualTo(2);
        assertThat(simulation.ecart().marge()).isEqualTo(2);
        assertThat(simulation.ecart().majeurs()).isEqualTo(2);
        assertThat(simulation.ecart().margeMajeurs()).isEqualTo(2);
    }

    @Test
    void oneMinorFewerShrinksTheTeamAndLeavesTheAdults() {
        StaffingSimulation simulation = simulate(List.of(team(HypothesisKind.MINEURS, -1)));

        assertThat(simulation.ecart().effectif()).isEqualTo(-1);
        assertThat(simulation.ecart().marge()).isEqualTo(-1);
        assertThat(simulation.ecart().majeurs()).isZero();
    }

    @Test
    void removingMoreMinorsThanKnownIsRefused() {
        assertThatThrownBy(() -> simulate(List.of(team(HypothesisKind.MINEURS, -2))))
                .isInstanceOf(BusinessError.Invalid.class)
                .hasMessageContaining("mineurs");
    }

    @Test
    void aStandClosedForTheDayTakesItsSeatsOutOfThePeak() {
        StaffingSimulation simulation = simulate(List.of(standDay(HypothesisKind.STAND_FERME, "B", null, null)));

        assertThat(simulation.apres().picSimultane()).isEqualTo(2);
        assertThat(simulation.ecart().picSimultane()).isEqualTo(-1);
        assertThat(simulation.ecart().marge()).isEqualTo(-simulation.ecart().minimumTotal());
    }

    @Test
    void oneSeatFewerOverTheDayTakesOneSeatOffEachTimeslotOfTheStand() {
        List<Inputs> vus = new ArrayList<>();
        StaffingSimulation simulation = simulate(List.of(standDay(HypothesisKind.SIEGE_RETIRE, "A", null, null)), vus);

        assertThat(vus.get(1).postes()).hasSize(postes.size() - 3);
        assertThat(simulation.apres().picSimultane()).isEqualTo(2);
    }

    @Test
    void oneSeatFewerOnAWindowTouchesOnlyTheTimeslotsInIt() {
        List<Inputs> vus = new ArrayList<>();
        StaffingSimulation simulation = simulate(
                List.of(standDay(HypothesisKind.SIEGE_RETIRE, "A", LocalTime.of(10, 0), LocalTime.of(11, 0))), vus);

        List<PosteAffectation> restants = vus.get(1).postes();
        assertThat(restants).hasSize(postes.size() - 1);
        assertThat(restants.stream()
                        .filter(poste -> poste.getStand() == A && poste.getCreneau() == MATIN)
                        .count())
                .isEqualTo(1);
        // Midday still holds three seats at once: the window did not reach it.
        assertThat(simulation.ecart().picSimultane()).isZero();
    }

    @Test
    void twoTimeslotsMergedBecomeOneSeatSpanningBothPerPair() {
        List<Inputs> vus = new ArrayList<>();
        simulate(List.of(merge(1L, 2L)), vus);

        List<PosteAffectation> restants = vus.get(1).postes();
        // A: 2 + 2 seats become 2, B: 1 + 1 becomes 1, the afternoon is left alone.
        assertThat(restants).hasSize(5);
        assertThat(restants.stream()
                        .filter(poste -> poste.getCreneau() == MATIN)
                        .allMatch(poste -> poste.heureDebutEffectif().equals(LocalTime.of(10, 0))
                                && poste.heureFinEffectif().equals(LocalTime.of(14, 0))))
                .isTrue();
        assertThat(restants.stream().noneMatch(poste -> poste.getCreneau() == MIDI))
                .isTrue();
    }

    @Test
    void timeslotsThatDoNotFollowEachOtherAreRefused() {
        assertThatThrownBy(() -> simulate(List.of(merge(1L, 3L))))
                .isInstanceOf(BusinessError.Invalid.class)
                .hasMessageContaining("ne se suivent pas");
    }

    @Test
    void anUnknownStandIsRefused() {
        assertThatThrownBy(() -> simulate(List.of(standDay(HypothesisKind.STAND_FERME, "Z", null, null))))
                .isInstanceOf(BusinessError.Invalid.class);
    }

    @Test
    void tooManyHypothesesAreRefused() {
        List<Hypothesis> trop =
                Collections.nCopies(StaffingSimulator.MAX_HYPOTHESES + 1, team(HypothesisKind.MAJEURS, 1));
        assertThatThrownBy(() -> simulate(trop)).isInstanceOf(BusinessError.Invalid.class);
    }

    @Test
    void hypothesesAddUpTogetherAndAreEachMeasuredAlone() {
        List<PosteAffectation> avant = List.copyOf(postes);
        StaffingSimulation simulation = simulate(
                List.of(standDay(HypothesisKind.STAND_FERME, "B", null, null), team(HypothesisKind.MAJEURS, 1)));

        assertThat(simulation.parHypothese()).hasSize(2);
        assertThat(simulation.parHypothese().get(0).ecart().picSimultane()).isEqualTo(-1);
        assertThat(simulation.parHypothese().get(0).ecart().effectif()).isZero();
        assertThat(simulation.parHypothese().get(1).ecart().picSimultane()).isZero();
        assertThat(simulation.parHypothese().get(1).ecart().effectif()).isEqualTo(1);
        assertThat(simulation.ecart().picSimultane()).isEqualTo(-1);
        assertThat(simulation.ecart().effectif()).isEqualTo(1);
        // Copies only: the edition's seats are untouched.
        assertThat(postes).containsExactlyElementsOf(avant);
        assertThat(postes).allMatch(poste -> poste.getHeureFinEffective() == null);
    }

    private StaffingSimulation simulate(List<Hypothesis> hypotheses) {
        return simulate(hypotheses, new ArrayList<>());
    }

    /** {@code vus} receives every input analysed: the edition first, then each hypothesis alone. */
    private StaffingSimulation simulate(List<Hypothesis> hypotheses, List<Inputs> vus) {
        StaffingRules rules = new StaffingRules(48 * 60, 30, 35 * 60, List.of(), null, true);
        List<TypologieItem> typologies = List.of(new TypologieItem("JEUX", "Jeux de société"));
        Function<Inputs, StaffingSummary> analyze = inputs -> {
            vus.add(inputs);
            return analyzer.analyze(inputs.postes(), inputs.animateurs(), typologies, rules, List.of());
        };
        return StaffingSimulator.simulate(
                new Seats(List.of(A, B), List.of(MATIN, MIDI, APRES_MIDI), postes), animateurs, hypotheses, analyze);
    }

    private static Hypothesis team(HypothesisKind type, int nombre) {
        return new Hypothesis(type, nombre, null, null, null, null, null, null);
    }

    private static Hypothesis standDay(HypothesisKind type, String standId, LocalTime debut, LocalTime fin) {
        return new Hypothesis(type, null, standId, JOUR, debut, fin, null, null);
    }

    private static Hypothesis merge(long premier, long suivant) {
        return new Hypothesis(HypothesisKind.CRENEAUX_FUSIONNES, null, null, null, null, null, premier, suivant);
    }

    private static Animateur adult(String id) {
        return new Animateur(id, null, null, JOUR.minusYears(30), false);
    }

    private static List<PosteAffectation> seats(Stand stand, Creneau creneau, int nombre) {
        List<PosteAffectation> seats = new ArrayList<>();
        for (int i = 0; i < nombre; i++) {
            seats.add(new PosteAffectation(stand.getId() + "-" + creneau.getId() + "-" + i, stand, creneau));
        }
        return seats;
    }
}
