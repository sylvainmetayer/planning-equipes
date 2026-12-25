package dev.sylvain.planning.solver.batch;

/**
 * A rule that reads one seat and the animateur holding it, and nothing else:
 * a pure function of the two views to a penalty, in units of the rule's level.
 *
 * <p>It is written once. The constraint streams get a generated constraint
 * ({@code BatchConstraints}) and the direct engine a term of its static table
 * ({@code FlatProblem.staticTerms}), both calling {@link #penalty}, so the two
 * cannot disagree on what it counts. The function must be deterministic and
 * must read nothing but its arguments: no clock, no random, no I/O, no state.
 * It is called for every (seat, animateur) pair the engine may try, <b>eligible
 * or not</b>: the direct engine fills its table over every pair, where
 * Timefold only sees the seats somebody holds. An exception it throws fails the
 * solve, naming the rule and its batch.</p>
 */
public interface SingleSeatRule extends BatchRule {

    /** What one seat held by this person costs, in units of the rule's level, between 0 and {@link RuleBatches#MAX_PENALTY}. */
    int penalty(SeatView seat, PersonView person);
}
