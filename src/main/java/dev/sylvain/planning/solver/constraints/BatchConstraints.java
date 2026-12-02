package dev.sylvain.planning.solver.constraints;

import ai.timefold.solver.core.api.score.HardMediumSoftScore;
import ai.timefold.solver.core.api.score.stream.Constraint;
import dev.sylvain.planning.solver.ConstraintCatalog;
import dev.sylvain.planning.solver.batch.RuleBatches;
import dev.sylvain.planning.solver.batch.SingleSeatRule;

/**
 * The constraint of each rule of the batches found on the classpath (ADR 0145):
 * every held seat not yet past is charged what the rule's own function says of
 * it and its holder. Nothing in the default build: no batch, no constraint.
 *
 * <p>The direct engine charges the same function in
 * {@code FlatProblem.staticTerms}; the rule itself is written once.</p>
 */
public final class BatchConstraints {

    public Constraint[] define(SeatStreams seats) {
        return ConstraintCatalog.batchRules().stream()
                .map(rule -> define(seats, rule))
                .toArray(Constraint[]::new);
    }

    private static Constraint define(SeatStreams seats, SingleSeatRule rule) {
        HardMediumSoftScore unit =
                switch (rule.defaultLevel()) {
                    case HARD -> HardMediumSoftScore.ONE_HARD;
                    case MEDIUM -> HardMediumSoftScore.ONE_MEDIUM;
                    case SOFT -> HardMediumSoftScore.ONE_SOFT;
                };
        return ConstraintToggleSupport.actif(
                        seats.timed()
                                .filter(poste -> PastSeats.reproachable(poste)
                                        && RuleBatches.penalty(rule, poste, poste.getAnimateur()) > 0),
                        rule.name())
                .penalize(unit, poste -> RuleBatches.penalty(rule, poste, poste.getAnimateur()))
                .asConstraint(rule.name());
    }
}
