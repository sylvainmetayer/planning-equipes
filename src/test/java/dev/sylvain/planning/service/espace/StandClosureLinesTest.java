package dev.sylvain.planning.service.espace;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.domain.PlageStand;
import dev.sylvain.planning.domain.Stand;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** What a mail says of a day a closure changed: the reason, the stands, the minute — and nobody's name. */
class StandClosureLinesTest {

    private static final LocalDate JOUR = LocalDate.of(2026, 7, 8);

    private static Stand stand(String id, String nom, PlageStand... plages) {
        Stand stand = new Stand(id, nom, Set.of(), 1, 1, false);
        stand.setPlages(List.of(plages));
        return stand;
    }

    @Test
    void theClosuresOfOneDayAndReasonAreOneLine() {
        PlageStand orage = PlageStand.fermeture(1L, JOUR, LocalTime.of(15, 0), null, "Orage");
        List<Stand> stands =
                List.of(stand("S1", "Stand 07", orage), stand("S2", "Stand 08", orage), stand("S3", "Libre"));

        assertThat(StandClosureService.closureLines(stands, List.of(JOUR)))
                .containsExactly("mercredi 08/07 : horaires modifiés — Orage (Stand 07, Stand 08 fermés dès 15h)");
    }

    @Test
    void aBoundedClosureAConsigneAndAnotherDayAreNotThis_gesture() {
        Stand bounded = stand(
                "S1", "Stand 07", PlageStand.fermeture(1L, JOUR, LocalTime.of(12, 0), LocalTime.of(14, 0), "Pause"));
        PlageStand laidByConsigne = PlageStand.fermeture(2L, JOUR, LocalTime.of(16, 30), null, "Canicule");
        laidByConsigne.setConsigne(true);
        Stand byConsigne = stand("S2", "Stand 08", laidByConsigne);
        Stand otherDay =
                stand("S3", "Stand 09", PlageStand.fermeture(3L, JOUR.plusDays(1), LocalTime.of(15, 0), null, "Orage"));

        assertThat(StandClosureService.closureLines(List.of(bounded, byConsigne, otherDay), List.of(JOUR)))
                .isEmpty();
    }

    @Test
    void theMinuteIsWordedLikeTheConsignesOwn() {
        Stand stand = stand("S1", "Stand 07", PlageStand.fermeture(1L, JOUR, LocalTime.of(15, 5), null, null));

        assertThat(StandClosureService.closureLines(List.of(stand), List.of(JOUR)))
                .containsExactly("mercredi 08/07 : horaires modifiés — Stand 07 fermé dès 15h05");
    }

    /** The espace names a closure only on a stand the person holds a seat on, and on the day they hold it. */
    @Test
    void theEspaceSaysItOnlyForTheStandsAndDaysOfThePerson() {
        Stand mine = stand("S1", "Stand 07", PlageStand.fermeture(1L, JOUR, LocalTime.of(15, 0), null, "Orage"));
        Stand other = stand("S2", "Stand 08", PlageStand.fermeture(2L, JOUR, LocalTime.of(15, 0), null, "Orage"));
        var seat = new EspaceAnimateurService.PosteAnimateurView(
                1L,
                JOUR,
                LocalTime.of(14, 0),
                LocalTime.of(18, 0),
                "S1",
                "Stand 07",
                List.of(),
                null,
                null,
                null,
                null,
                null);
        var otherDay = new EspaceAnimateurService.PosteAnimateurView(
                2L,
                JOUR.plusDays(1),
                LocalTime.of(14, 0),
                LocalTime.of(18, 0),
                "S1",
                "Stand 07",
                List.of(),
                null,
                null,
                null,
                null,
                null);

        assertThat(EspaceAnimateurService.closuresOf(List.of(seat, otherDay), List.of(mine, other)))
                .singleElement()
                .satisfies(closure -> {
                    assertThat(closure.standName()).isEqualTo("Stand 07");
                    assertThat(closure.since()).isEqualTo(LocalTime.of(15, 0));
                    assertThat(closure.reason()).isEqualTo("Orage");
                });
    }
}
