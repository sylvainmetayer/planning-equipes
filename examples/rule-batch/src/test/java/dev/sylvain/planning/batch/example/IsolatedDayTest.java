package dev.sylvain.planning.batch.example;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.solver.batch.PersonView;
import dev.sylvain.planning.solver.batch.RuleBatch;
import dev.sylvain.planning.solver.batch.RuleBatches;
import dev.sylvain.planning.solver.batch.SeatView;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.Set;
import org.junit.jupiter.api.Test;

class IsolatedDayTest {

    private static final PersonView PERSON = new PersonView(Map.of(), false, false);

    private final IsolatedDay rule = new IsolatedDay();

    private static LocalDate july(int d) {
        return LocalDate.of(2026, 7, d);
    }

    private static List<LocalDate> days(int... days) {
        return Arrays.stream(days).mapToObj(IsolatedDayTest::july).toList();
    }

    private static List<SeatView> worked(int... days) {
        return Arrays.stream(days)
                .mapToObj(d -> new SeatView(
                        "p" + d, "s", Set.of(), false, false, july(d), LocalTime.of(9, 0), LocalTime.of(12, 0)))
                .toList();
    }

    @Test
    void aDayWorkedAloneBetweenTwoRestsAndTheRestsAroundItAreCharged() {
        // 1-2, rest on 3 (a lone rest), 4 alone (an isolated day), rests on 5-6, 7-8.
        assertThat(rule.penalty(PERSON, worked(1, 2, 4, 7, 8), days(1, 2, 3, 4, 5, 6, 7, 8)))
                .isEqualTo(2);
    }

    @Test
    void seriesWithoutHoleAndTheEdgesOfTheEventCostNothing() {
        assertThat(rule.penalty(PERSON, worked(1, 2, 3, 4), days(1, 2, 3, 4))).isZero();
        assertThat(rule.penalty(PERSON, worked(1, 2, 3, 6, 7), days(1, 2, 3, 4, 5, 6, 7)))
                .isZero();
        assertThat(rule.penalty(PERSON, worked(5), days(1, 2, 3, 4, 5, 6, 7))).isZero();
    }

    @Test
    void aDayWithNoTimeslotIsNeitherARestNorADay() {
        // Closed on the 8th: working the 7th and the 9th is one series, not a lone rest.
        assertThat(rule.penalty(PERSON, worked(7, 9), days(6, 7, 9, 10))).isZero();
        // Monday, Wednesday, Friday edition, all three worked: no rest between them.
        assertThat(rule.penalty(PERSON, worked(6, 8, 10), days(6, 8, 10))).isZero();
        // Same edition, the middle day off: a lone rest between two days worked.
        assertThat(rule.penalty(PERSON, worked(6, 10), days(6, 8, 10))).isEqualTo(1);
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
