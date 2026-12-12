package dev.sylvain.planning.solver.constraints;

import ai.timefold.solver.core.api.score.HardMediumSoftScore;
import ai.timefold.solver.core.api.score.stream.Constraint;
import dev.sylvain.planning.solver.ConstraintCatalog;
import dev.sylvain.planning.solver.batch.BatchRule;
import dev.sylvain.planning.solver.batch.PersonWeekRule;
import dev.sylvain.planning.solver.batch.RuleBatches;
import dev.sylvain.planning.solver.batch.SingleSeatRule;

/**
 * The constraint of each rule of the batches found on the classpath (ADR 0152):
 * every held seat not yet past is charged what the rule's own function says of
 * it and its holder. Nothing in the default build: no batch, no constraint.
 *
 * <p>The direct engine charges the same function in
 * {@code FlatProblem.staticTerms}; the rule itself is written once.</p>
 */
public final class BatchConstraints {

    public Constraint[] define(SeatStreams seats) {
        return ConstraintCatalog.batchRules().stream()
                .map(rule -> rule instanceof SingleSeatRule single
                        ? define(seats, single)
                        : define(seats, (PersonWeekRule) rule))
                .toArray(Constraint[]::new);
    }

    private static HardMediumSoftScore unit(BatchRule rule) {
        return switch (rule.defaultLevel()) {
            case HARD -> HardMediumSoftScore.ONE_HARD;
            case MEDIUM -> HardMediumSoftScore.ONE_MEDIUM;
            case SOFT -> HardMediumSoftScore.ONE_SOFT;
        };
    }

    /**
     * One tuple per animateur: every timed seat they hold, past ones included
     * ({@link SeatStreams#perAnimateur()}), with the dates of the event beside
     * it. The function is evaluated once per tuple, as the weigher of
     * {@code penalize}: a match that weighs nothing is no match, so the tuple
     * keeps its facts (the animateur and their seats) for the diagnostics
     * without a filter calling the function a first time.
     */
    private static Constraint define(SeatStreams seats, PersonWeekRule rule) {
        return ConstraintToggleSupport.actif(
                        seats.perAnimateur()
                                .filter((animateur, postes) -> PastSeats.reproachable(postes))
                                .join(seats.eventDays()),
                        rule.name())
                .penalize(unit(rule), (animateur, postes, days) -> RuleBatches.penalty(rule, postes, animateur, days))
                .asConstraint(rule.name());
    }

    /** Every held seat not yet past, charged what the rule says of it: one evaluation, as the weigher. */
    private static Constraint define(SeatStreams seats, SingleSeatRule rule) {
        return ConstraintToggleSupport.actif(seats.timed().filter(PastSeats::reproachable), rule.name())
                .penalize(unit(rule), poste -> RuleBatches.penalty(rule, poste, poste.getAnimateur()))
                .asConstraint(rule.name());
    }
}
