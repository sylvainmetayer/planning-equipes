package dev.sylvain.planning.solver.constraints;

import ai.timefold.solver.core.api.score.HardMediumSoftScore;
import ai.timefold.solver.core.api.score.stream.Constraint;
import ai.timefold.solver.core.api.score.stream.ConstraintCollectors;
import dev.sylvain.planning.domain.PosteAffectation;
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

    /** One tuple per animateur: every timed seat they hold, past ones included, charged unless all are past. */
    private static Constraint define(SeatStreams seats, PersonWeekRule rule) {
        return ConstraintToggleSupport.actif(
                        seats.timed()
                                .groupBy(PosteAffectation::getAnimateur, ConstraintCollectors.toList())
                                .filter((animateur, postes) -> PastSeats.reproachable(postes)
                                        && RuleBatches.penalty(rule, postes, animateur) > 0),
                        rule.name())
                .penalize(unit(rule), (animateur, postes) -> RuleBatches.penalty(rule, postes, animateur))
                .asConstraint(rule.name());
    }

    private static Constraint define(SeatStreams seats, SingleSeatRule rule) {
        HardMediumSoftScore unit = unit(rule);
        return ConstraintToggleSupport.actif(
                        seats.timed()
                                .filter(poste -> PastSeats.reproachable(poste)
                                        && RuleBatches.penalty(rule, poste, poste.getAnimateur()) > 0),
                        rule.name())
                .penalize(unit, poste -> RuleBatches.penalty(rule, poste, poste.getAnimateur()))
                .asConstraint(rule.name());
    }
}
