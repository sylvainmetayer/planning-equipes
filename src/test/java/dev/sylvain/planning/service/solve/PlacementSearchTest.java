package dev.sylvain.planning.service.solve;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.ParametresLegaux;
import dev.sylvain.planning.domain.ParametresQualite;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.domain.TypeVerrouillage;
import dev.sylvain.planning.domain.VerrouillagePlanning;
import dev.sylvain.planning.service.EmptyReferenceData;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.api.Test;

/** « Où placer cette personne ? »: the empty seats one animateur passes the hard rules on. */
class PlacementSearchTest {

    private static final LocalDate JOUR1 = LocalDate.of(2027, 9, 4);
    private static final LocalDate JOUR2 = JOUR1.plusDays(1);
    private static final LocalDate JOUR3 = JOUR1.plusDays(2);

    private final Stand plateau = new Stand("PLATEAU", "Plateau", Set.of("JEUX"), 1, 1, false);
    private final Animateur alice = adulte("A1");
    private final Animateur bob = adulte("A2");

    private Creneau creneau(long id, LocalDate date, int hour) {
        return new Creneau(id, 1, date, LocalTime.of(hour, 0), LocalTime.of(hour + 3, 0));
    }

    private PlanningEvenement plan(List<Animateur> people, PosteAffectation... seats) {
        PlanningEvenement plan = new PlanningEvenement(JOUR1, new ArrayList<>(people), new ArrayList<>(List.of(seats)));
        plan.setParametresLegaux(List.of(new ParametresLegaux()));
        return plan;
    }

    /** Only empty seats come back, each one passing the hard rules, the day she already works last on a tie. */
    @Test
    void listsOnlyEmptySeatsTheLightestDayFirstOnATie() {
        PosteAffectation busy = seat("p0", creneau(1, JOUR1, 10), bob);
        PosteAffectation hers = seat("p1", creneau(2, JOUR1, 14), alice);
        PosteAffectation sameDay = seat("p2", creneau(3, JOUR1, 18), null);
        PosteAffectation otherDay = seat("p3", creneau(4, JOUR2, 10), null);
        PlanningEvenement plan = plan(List.of(alice, bob), busy, hers, sameDay, otherDay);

        PlanningWhatIf.PlacementSearch search = whatIf().placements(plan, "A1", 20);

        assertThat(search.emptySeats()).isEqualTo(2);
        assertThat(search.truncated()).isFalse();
        assertThat(search.reason()).isNull();
        assertThat(search.placements()).extracting("posteId").containsExactlyInAnyOrder("p2", "p3");
        // Same gain on both: the day she is not yet working comes first.
        assertThat(search.placements().getFirst().delta())
                .isEqualTo(search.placements().getLast().delta());
        assertThat(search.placements()).extracting("posteId").containsExactly("p3", "p2");
        // The simulation leaves the plan as it found it.
        assertThat(sameDay.getAnimateur()).isNull();
        assertThat(otherDay.getAnimateur()).isNull();
    }

    /** The budget counts from the entry of the search: one already spent leaves one seat looked at, and says so. */
    @Test
    void theBudgetCountsFromTheEntryOfTheSearch() {
        PosteAffectation hers = seat("p1", creneau(2, JOUR1, 14), alice);
        PosteAffectation sameDay = seat("p2", creneau(3, JOUR1, 18), null);
        PosteAffectation otherDay = seat("p3", creneau(4, JOUR2, 10), null);
        PlanningEvenement plan = plan(List.of(alice, bob), hers, sameDay, otherDay);

        PlanningWhatIf.PlacementSearch search =
                whatIf().placements(plan, "A1", 20, System.nanoTime() - 1_000_000_000L, 1L);

        assertThat(search.evaluatedSeats()).isEqualTo(1);
        assertThat(search.truncated()).isTrue();
    }

    /** A seat on a day she is off is not offered. */
    @Test
    void leavesOutADayOff() {
        alice.setJoursIndisponibles(Set.of(JOUR2));
        PlanningEvenement plan =
                plan(List.of(alice), seat("p1", creneau(1, JOUR1, 10), null), seat("p2", creneau(2, JOUR2, 10), null));

        PlanningWhatIf.PlacementSearch search = whatIf().placements(plan, "A1", 20);

        assertThat(search.eligibleSeats()).isEqualTo(1);
        assertThat(search.placements()).extracting("posteId").containsExactly("p1");
    }

    /** The bound is the cap, and the answer says it stopped there. */
    @Test
    void saysWhenTheCapTruncates() {
        PlanningEvenement plan = plan(
                List.of(alice),
                seat("p1", creneau(1, JOUR1, 10), null),
                seat("p2", creneau(2, JOUR2, 10), null),
                seat("p3", creneau(3, JOUR3, 10), null));

        PlanningWhatIf.PlacementSearch search = whatIf().placements(plan, "A1", 2);

        assertThat(search.eligibleSeats()).isEqualTo(3);
        assertThat(search.evaluatedSeats()).isEqualTo(2);
        assertThat(search.truncated()).isTrue();
        assertThat(search.cap()).isEqualTo(2);
    }

    /** Off the whole period: an empty list, and why. */
    @Test
    void anAbsentPersonGetsAnEmptyListWithTheReason() {
        alice.setJoursIndisponibles(Set.of(JOUR1, JOUR2));
        PlanningEvenement plan =
                plan(List.of(alice), seat("p1", creneau(1, JOUR1, 10), null), seat("p2", creneau(2, JOUR2, 10), null));

        PlanningWhatIf.PlacementSearch search = whatIf().placements(plan, "A1", 20);

        assertThat(search.placements()).isEmpty();
        assertThat(search.reason()).isEqualTo(PlanningWhatIf.PlacementSearch.UNAVAILABLE);
    }

    /** Nothing empty, nothing to offer, and it is said. */
    @Test
    void saysWhenNoSeatIsEmpty() {
        PlanningEvenement plan = plan(List.of(alice, bob), seat("p1", creneau(1, JOUR1, 10), bob));

        PlanningWhatIf.PlacementSearch search = whatIf().placements(plan, "A1", 20);

        assertThat(search.placements()).isEmpty();
        assertThat(search.reason()).isEqualTo(PlanningWhatIf.PlacementSearch.NO_EMPTY_SEAT);
    }

    /** A frozen day, and a lock forbidding her that very timeslot, take their seats out of the list. */
    @Test
    void leavesOutLockedSeatsAndTheOnesHerOwnLockForbids() {
        VerrouillagePlanning frozenDay = new VerrouillagePlanning("v1", TypeVerrouillage.JOUR);
        frozenDay.setJour(JOUR1);
        VerrouillagePlanning hers = new VerrouillagePlanning("v2", TypeVerrouillage.ANIMATEUR_CRENEAU);
        hers.setAnimateurId("A1");
        hers.setCreneauId(2L);
        PlanningEvenement plan = plan(
                List.of(alice),
                seat("p1", creneau(1, JOUR1, 10), null),
                seat("p2", creneau(2, JOUR2, 10), null),
                seat("p3", creneau(3, JOUR3, 10), null));

        PlanningWhatIf.PlacementSearch search = whatIf(List.of(frozenDay, hers)).placements(plan, "A1", 20);

        assertThat(search.placements()).extracting("posteId").containsExactly("p3");
    }

    private static PosteAffectation seatOf(String id, Stand stand, Creneau creneau, Animateur animateur) {
        PosteAffectation poste = new PosteAffectation(id, stand, creneau);
        poste.setAnimateur(animateur);
        return poste;
    }

    private PosteAffectation seat(String id, Creneau creneau, Animateur animateur) {
        return seatOf(id, plateau, creneau, animateur);
    }

    private static Animateur adulte(String id) {
        return new Animateur(id, "Prénom " + id, "Nom " + id, LocalDate.of(1990, 1, 1), false);
    }

    private static PlanningWhatIf whatIf() {
        return whatIf(List.of());
    }

    private static PlanningWhatIf whatIf(List<VerrouillagePlanning> locks) {
        EmptyReferenceData data = new EmptyReferenceData() {
            @Override
            public List<VerrouillagePlanning> listVerrouillages() {
                return locks;
            }
        };
        SolverConfiguration configuration = new SolverConfiguration(
                3L,
                2L,
                ParametresQualite.EMPLACEMENTS_DISTINCTS_PAR_JOUR_MAX_PAR_DEFAUT,
                data,
                ConfigProvider.getConfig());
        return new PlanningWhatIf(configuration.diagnosticService(), data, null, planning -> {});
    }
}
