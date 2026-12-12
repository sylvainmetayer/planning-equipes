package dev.sylvain.planning.solver.batch;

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
 * deterministic and read nothing but its arguments.</p>
 */
public interface PersonWeekRule extends BatchRule {

    /**
     * What this person's seats cost together, in units of the rule's level; 0
     * when they cost nothing, never negative. The seats are read-only and
     * sorted by date, start, end then seat id, whichever engine asks. The
     * person is their id alone: no name, no birth date.
     */
    int penalty(String animateurId, List<SeatView> seats);
}
