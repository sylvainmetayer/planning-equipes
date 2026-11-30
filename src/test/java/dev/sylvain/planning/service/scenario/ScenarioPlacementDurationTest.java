package dev.sylvain.planning.service.scenario;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.service.solve.PlanningService;
import dev.sylvain.planning.service.solve.PlanningWhatIf.PlacementSearch;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * « Où placer cette personne ? » on the largest shipped edition (30 days, 150
 * stands, 320 animateurs): one search at the largest cap stays inside the
 * search's own budget. The plan is solved to feasibility, then one seat in ten
 * is emptied, so the simulation runs against a staffed plan as in production.
 *
 * <p>Tagged {@code scenario-lent}: the construction alone takes tens of seconds.</p>
 */
@Tag("scenario-lent")
class ScenarioPlacementDurationTest {

    @Test
    void aSearchAtTheLargestCapAnswersWithinItsBudgetOnTheBiggestEdition() {
        ScenarioLadder.Loaded loaded = ScenarioLadder.load("gamme-25-30j-150stands-320animateurs-edition-complete");
        PlanningEvenement solved = ScenarioLadder.solveUntilFeasible(loaded, 900L);
        List<PosteAffectation> seats = solved.getPostes();
        for (int i = 0; i < seats.size(); i += 10) {
            seats.get(i).setAnimateur(null);
        }
        PlanningService service = ScenarioLadder.service();
        String person = solved.getAnimateurs().getFirst().getId();

        long started = System.nanoTime();
        PlacementSearch search = service.placements(solved, person, PlanningService.SUGGESTIONS_PLAFOND_MAX);
        Duration took = Duration.ofNanos(System.nanoTime() - started);

        assertThat(search.evaluatedSeats()).isPositive();
        // 10 s is the search's own budget; one analyse over it is the most it can overrun by.
        assertThat(took).isLessThan(Duration.ofSeconds(30));
        assertThat(search.evaluatedSeats()).isLessThanOrEqualTo(PlanningService.SUGGESTIONS_PLAFOND_MAX);
    }
}
