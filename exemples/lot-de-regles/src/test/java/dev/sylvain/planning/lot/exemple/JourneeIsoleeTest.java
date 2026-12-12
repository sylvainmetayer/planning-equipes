package dev.sylvain.planning.lot.exemple;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.solver.batch.RuleBatch;
import dev.sylvain.planning.solver.batch.RuleBatches;
import dev.sylvain.planning.solver.batch.SeatView;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;
import java.util.ServiceLoader;
import java.util.Set;
import org.junit.jupiter.api.Test;

class JourneeIsoleeTest {

    private final JourneeIsolee rule = new JourneeIsolee();

    private static List<SeatView> worked(int... days) {
        return Arrays.stream(days)
                .mapToObj(d -> new SeatView(
                        "p" + d,
                        "s",
                        Set.of(),
                        false,
                        false,
                        LocalDate.of(2026, 7, d),
                        LocalTime.of(9, 0),
                        LocalTime.of(12, 0)))
                .toList();
    }

    @Test
    void aDayWorkedAloneBetweenTwoRestsAndTheRestsAroundItAreCharged() {
        // 1-2, rest on 3 (a lone rest), 4 alone (an isolated day), rests on 5-6, 7-8.
        assertThat(rule.penalty("a", worked(1, 2, 4, 7, 8))).isEqualTo(2);
    }

    @Test
    void seriesWithoutHoleAndTheEdgesOfTheEventCostNothing() {
        assertThat(rule.penalty("a", worked(1, 2, 3, 4))).isZero();
        assertThat(rule.penalty("a", worked(1, 2, 3, 6, 7))).isZero();
        assertThat(rule.penalty("a", worked(5))).isZero();
    }

    @Test
    void theBatchIsFoundByTheServiceLoaderAndPassesTheStartupChecks() {
        List<RuleBatch> found = ServiceLoader.load(RuleBatch.class).stream()
                .map(ServiceLoader.Provider::get)
                .toList();

        assertThat(found).hasSize(1);
        assertThat(RuleBatches.validate(found, Set.of())).singleElement().satisfies(r -> {
            assertThat(r.name()).isEqualTo("eviterJourneeIsolee");
            assertThat(r.activeByDefault()).isFalse();
        });
    }
}
