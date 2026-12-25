package dev.sylvain.planning.solver.batch;

import java.time.LocalDate;
import java.util.List;

/**
 * A rule that reads every seat one person holds, and nothing else: a pure
 * function of the person's seats to a penalty, in units of the rule's level.
 * What a person's days look like together — a day worked alone between two
 * rests — is out of reach of a rule on one seat.
 *
 * <p>Written once, like {@link SingleSeatRule}: the constraint streams group
 * the held seats by animateur and the direct engine reads the seats of the
 * animateurs a move touched, both calling {@link #penalty} through
 * {@link RuleBatches}. The function is called only for a person holding at
 * least one seat, and charged only when one of them is not past; it must be
 * deterministic and read nothing but its arguments, and an exception it throws
 * fails the solve, naming the rule and its batch.</p>
 */
public interface PersonWeekRule extends BatchRule {

    /**
     * What this person's seats cost together, in units of the rule's level,
     * between 0 and {@link RuleBatches#MAX_PENALTY} times the number of seats
     * held; 0 when they cost nothing.
     * The seats are read-only and sorted by date, start, end then seat id,
     * whichever engine asks.
     *
     * @param person the qualities of the person, never who they are
     *     ({@link PersonView}); {@code minor} means a minor on at least one day of the event
     * @param seats every seat the person holds, past ones included, at least one
     * @param eventDays the dates of the event, ascending and distinct: the dates
     *     the problem's seats fall on, held or not, so a date with no timeslot at
     *     all (a closed Wednesday) is neither a day worked nor a rest day
     */
    int penalty(PersonView person, List<SeatView> seats, List<LocalDate> eventDays);
}
