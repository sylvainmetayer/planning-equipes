package dev.sylvain.planning.service.solve;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.service.solve.PlanSnapshotService.AffectationSnapshot;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * What a restore and a deletion compare two plans on: the days whose seats differ, whose reading a restore
 * withdraws, and the seats one person holds, on which a deleted publication hands its marker over.
 */
class PlanSnapshotChangedDaysTest {

    private static AffectationSnapshot seat(String id, String date, String animateur) {
        return new AffectationSnapshot(id, "S1", "1", date, "09:00", "13:00", animateur, null, null);
    }

    @Test
    void onlyTheDaysWhoseSeatsDifferAreChanged() {
        List<AffectationSnapshot> avant =
                List.of(seat("P1", "2026-07-04", "A1"), seat("P2", "2026-07-05", "A1"), seat("P3", "2026-07-06", "A2"));
        // The 4th keeps its holder under another seat id, the 5th changes hands, the 6th leaves, the 7th appears.
        List<AffectationSnapshot> apres =
                List.of(seat("P9", "2026-07-04", "A1"), seat("P2", "2026-07-05", "A2"), seat("P4", "2026-07-07", null));

        assertThat(PlanSnapshotService.changedDays(
                        PlanSnapshotService.seatsByDay(avant), PlanSnapshotService.seatsByDay(apres)))
                .containsExactlyInAnyOrder(
                        LocalDate.of(2026, 7, 5), LocalDate.of(2026, 7, 6), LocalDate.of(2026, 7, 7));
    }

    @Test
    void thePlanPutBackAsItStoodChangesNoDay() {
        List<AffectationSnapshot> plan = List.of(seat("P1", "2026-07-04", "A1"), seat("P2", "2026-07-05", null));

        assertThat(PlanSnapshotService.changedDays(
                        PlanSnapshotService.seatsByDay(plan), PlanSnapshotService.seatsByDay(plan)))
                .isEmpty();
    }

    @Test
    void aPersonHoldsTheSameSeatsWhateverTheSeatIdsAndTheEmptySeats() {
        List<AffectationSnapshot> avant = List.of(seat("P1", "2026-07-04", "A1"), seat("P2", "2026-07-05", "A2"));
        List<AffectationSnapshot> apres =
                List.of(seat("P7", "2026-07-04", "A1"), seat("P2", "2026-07-05", null), seat("P3", "2026-07-06", null));

        assertThat(PlanSnapshotService.seatsByAnimateur(apres).get("A1"))
                .isEqualTo(PlanSnapshotService.seatsByAnimateur(avant).get("A1"));
        assertThat(PlanSnapshotService.seatsByAnimateur(apres).getOrDefault("A2", Set.of()))
                .isEmpty();
    }
}
