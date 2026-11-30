package dev.sylvain.planning.service.espace;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.service.espace.JourJService.AnimateurAffecte;
import dev.sylvain.planning.service.espace.JourJService.Identite;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Where somebody is and with whom, on the day screen: no absentee as a teammate, no teammate at another hour. */
class JourJPersonSeatTest {

    private static final LocalDate DAY = LocalDate.of(2026, 7, 13);
    private static final LocalDateTime NOW = DAY.atTime(8, 0);
    private static final Stand STAND = new Stand("S1", "Stand un", Set.of(), 1, 4, false);
    private static final Creneau SLOT = new Creneau(1L, 1, DAY, LocalTime.of(9, 0), LocalTime.of(13, 0));

    private static final Map<String, Identite> NAMES = Map.of(
            "A", new Identite("Alice", "Martin", null),
            "B", new Identite("Bruno", "Petit", null),
            "C", new Identite("Chloé", "Durand", null),
            "D", new Identite("Denis", "Roux", null));

    private static PosteAffectation seat(String id, String who, LocalTime from, LocalTime to) {
        PosteAffectation seat = new PosteAffectation(id, STAND, SLOT);
        seat.setAnimateur(new Animateur(who, who, who, LocalDate.of(1990, 1, 1), false));
        seat.setHeureDebutEffective(from);
        seat.setHeureFinEffective(to);
        return seat;
    }

    private static AnimateurAffecte of(List<AnimateurAffecte> all, String id) {
        return all.stream().filter(a -> a.animateurId().equals(id)).findFirst().orElseThrow();
    }

    @Test
    void anAbsenteeIsNeverATeammateAndIsNotSaidToBeOnTheStand() {
        List<PosteAffectation> seats = List.of(
                seat("P1", "A", LocalTime.of(9, 0), LocalTime.of(13, 0)),
                seat("P2", "B", LocalTime.of(9, 0), LocalTime.of(13, 0)),
                seat("P3", "C", LocalTime.of(9, 0), LocalTime.of(13, 0)));

        List<AnimateurAffecte> all = JourJService.animateursAffectes(seats, NAMES, Set.of("B"), NOW);

        assertThat(of(all, "A").prochainPoste().coequipiers()).containsExactly("Chloé");
        assertThat(of(all, "B").absent()).isTrue();
        assertThat(of(all, "B").prochainPoste()).isNull();
    }

    @Test
    void theTwoHalvesOfASplitSeatAreNotTogether() {
        List<PosteAffectation> seats = List.of(
                seat("P1", "A", LocalTime.of(9, 0), LocalTime.of(11, 0)),
                seat("P2", "B", LocalTime.of(11, 0), LocalTime.of(13, 0)),
                seat("P3", "C", LocalTime.of(10, 0), LocalTime.of(12, 0)));

        List<AnimateurAffecte> all = JourJService.animateursAffectes(seats, NAMES, Set.of(), NOW);

        assertThat(of(all, "A").prochainPoste().coequipiers()).containsExactly("Chloé");
        assertThat(of(all, "B").prochainPoste().coequipiers()).containsExactly("Chloé");
        assertThat(of(all, "C").prochainPoste().coequipiers()).containsExactlyInAnyOrder("Alice", "Bruno");
    }
}
