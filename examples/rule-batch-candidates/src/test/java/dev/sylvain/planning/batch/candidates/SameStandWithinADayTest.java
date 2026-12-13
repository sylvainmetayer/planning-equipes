package dev.sylvain.planning.batch.candidates;

import static dev.sylvain.planning.batch.candidates.Seats.PERSON;
import static dev.sylvain.planning.batch.candidates.Seats.days;
import static dev.sylvain.planning.batch.candidates.Seats.seats;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SameStandWithinADayTest {

    private final SameStandWithinADay rule = new SameStandWithinADay();

    @Test
    void eachMoveToAnotherStandWithinADayCostsOnePoint() {
        assertThat(rule.penalty(PERSON, seats("1:9:A", "1:10:B"), days(1))).isEqualTo(1);
        // There and back again: two walks, not one extra stand.
        assertThat(rule.penalty(PERSON, seats("1:9:A", "1:10:B", "1:11:A"), days(1)))
                .isEqualTo(2);
    }

    @Test
    void oneStandADayCostsNothingWhateverTheStandOfTheNextDay() {
        assertThat(rule.penalty(PERSON, seats("1:9:A", "1:10:A", "2:9:B", "2:14:B"), days(1, 2)))
                .isZero();
        // Days that do not follow each other are no different.
        assertThat(rule.penalty(PERSON, seats("1:9:A", "5:9:B"), days(1, 3, 5))).isZero();
    }

    @Test
    void aPersonOnASingleSeatCostsNothing() {
        assertThat(rule.penalty(PERSON, seats("1:9:A"), days(1))).isZero();
    }

    @Test
    void itStaysWithinTheBoundOfTheContract() {
        assertThat(rule.penalty(PERSON, seats("1:9:A", "1:10:B", "1:11:A", "1:12:B"), days(1)))
                .isEqualTo(3)
                .isLessThanOrEqualTo(4 * dev.sylvain.planning.solver.batch.RuleBatches.MAX_PENALTY);
    }
}
