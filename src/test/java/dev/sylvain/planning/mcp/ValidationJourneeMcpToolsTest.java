package dev.sylvain.planning.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.DayState;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.service.solve.PlanningPersistenceService;
import dev.sylvain.planning.service.validation.ValidationJourneeBatchService;
import dev.sylvain.planning.service.validation.ValidationJourneeBatchService.Issue;
import dev.sylvain.planning.service.validation.ValidationJourneeService;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * {@code modifier_etat_journee} with {@code jusqua}: the range is an argument of the same tool (one
 * tool per object and verb, ADR 0127), its answer gains a key and the single-day answer does not.
 * The 11th is ready, the 13th has an empty seat, the 12th no timeslot.
 */
@QuarkusTest
class ValidationJourneeMcpToolsTest {

    @Inject
    ValidationJourneeMcpTools tools;

    @Inject
    ValidationJourneeService states;

    @Inject
    ValidationJourneeBatchService lot;

    @Inject
    PlanningPersistenceService persistence;

    @BeforeEach
    void seed() {
        Animateur alice = new Animateur("MLT-A", "Alice", "Martin", LocalDate.of(1990, 1, 1), false);
        Stand stand = new Stand("MLT-S", "Stand mcp lot", Set.of(), 1, 1, false);
        List<PosteAffectation> seats = new ArrayList<>();
        PosteAffectation ready = new PosteAffectation(
                "MLT-P1",
                stand,
                new Creneau(9611L, 1, LocalDate.of(2026, 7, 11), LocalTime.of(14, 0), LocalTime.of(16, 0)));
        ready.setAnimateur(alice);
        seats.add(ready);
        seats.add(new PosteAffectation(
                "MLT-P2",
                stand,
                new Creneau(9612L, 3, LocalDate.of(2026, 7, 13), LocalTime.of(14, 0), LocalTime.of(16, 0))));
        persistence.persist(new PlanningEvenement(LocalDate.of(2026, 7, 11), List.of(alice), seats));
    }

    @AfterEach
    void reset() {
        persistence.clearDatabase();
    }

    @Test
    void aSingleDayKeepsItsAnswerAndCarriesNoBatchKey() {
        var view = tools.updateJourneeState("2026-07-11", "RELUE", null, null, null, "E1");

        assertThat(view.etat()).isEqualTo(DayState.RELUE);
        assertThat(view.lot()).isNull();
    }

    @Test
    void aRangePassesTheDaysKnownNotToBeReadyUnlessAsked() {
        LocalDate first = LocalDate.of(2026, 7, 11);
        LocalDate last = LocalDate.of(2026, 7, 13);
        Set<LocalDate> blocked = lot.listNotReady(first, last);
        // The 13th has an empty seat: a prerequisite known to be missed.
        assertThat(blocked).contains(last);

        var view = tools.updateJourneeState("2026-07-11", "RELUE", null, "2026-07-13", null, "E1");

        // Passed: the blocked days and the 12th, which has no timeslot.
        assertThat(view.lot().passees()).isEqualTo(blocked.size() + 1);
        assertThat(states.stateOf(last)).isEqualTo(DayState.A_RELIRE);

        var including = tools.updateJourneeState("2026-07-11", "RELUE", null, "2026-07-13", true, "E1");
        assertThat(states.stateOf(last)).isEqualTo(DayState.RELUE);
        assertThat(including.lot().jours())
                .filteredOn(day -> day.issue() == Issue.PASSEE)
                .extracting(day -> day.jour())
                .containsExactly(LocalDate.of(2026, 7, 12));
    }

    @Test
    void theReadyOnlyArgumentIsRefusedWithoutARange() {
        assertThatThrownBy(() -> tools.updateJourneeState("2026-07-11", "RELUE", null, null, true, "E1"))
                .hasMessageContaining("inclureNonPrets ne vaut que pour jusqua");
    }
}
