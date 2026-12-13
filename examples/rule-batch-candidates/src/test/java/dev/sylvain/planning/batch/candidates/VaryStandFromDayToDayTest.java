package dev.sylvain.planning.batch.candidates;

import static dev.sylvain.planning.batch.candidates.Seats.PERSON;
import static dev.sylvain.planning.batch.candidates.Seats.days;
import static dev.sylvain.planning.batch.candidates.Seats.seats;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class VaryStandFromDayToDayTest {

    private final VaryStandFromDayToDay rule = new VaryStandFromDayToDay();

    @Test
    void aStandHeldTwoDaysRunningCostsOnePointPerPair() {
        assertThat(rule.penalty(PERSON, seats("1:9:A", "2:9:A"), days(1, 2))).isEqualTo(1);
        // Three days on A: 1→2 and 2→3; two seats on A the same day count once.
        assertThat(rule.penalty(PERSON, seats("1:9:A", "1:10:A", "2:9:A", "3:9:A"), days(1, 2, 3)))
                .isEqualTo(2);
        // Two stands carried over from one day to the next: one point each.
        assertThat(rule.penalty(PERSON, seats("1:9:A", "1:10:B", "2:9:B", "2:10:A"), days(1, 2)))
                .isEqualTo(2);
    }

    @Test
    void anotherStandTheNextDayCostsNothing() {
        assertThat(rule.penalty(PERSON, seats("1:9:A", "2:9:B", "3:9:A"), days(1, 2, 3)))
                .isZero();
    }

    @Test
    void aRestDayBreaksTheRunButADayWithNoTimeslotDoesNot() {
        // Rest on the 2nd, a day of the event: the 1st and the 3rd do not follow each other.
        assertThat(rule.penalty(PERSON, seats("1:9:A", "3:9:A"), days(1, 2, 3))).isZero();
        // No timeslot at all on the 2nd: the 3rd is the next day of the event.
        assertThat(rule.penalty(PERSON, seats("1:9:A", "3:9:A"), days(1, 3))).isEqualTo(1);
    }

    @Test
    void aSingleSeatOrASingleDayCostsNothing() {
        assertThat(rule.penalty(PERSON, seats("1:9:A"), days(1, 2))).isZero();
        assertThat(rule.penalty(PERSON, seats("2:9:A", "2:10:A"), days(2))).isZero();
    }
}
