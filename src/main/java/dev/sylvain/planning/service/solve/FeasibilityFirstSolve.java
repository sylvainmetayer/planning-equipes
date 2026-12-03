package dev.sylvain.planning.service.solve;

import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.solver.ConstraintCatalog;

/**
 * The solve until feasibility of an edition that has published a plan, with
 * the stability rule suspended.
 *
 * <p>Filling a hole often takes a chain: someone leaves the seat they were
 * told about to take the hole, then that seat is filled in turn. The first
 * link is hard-neutral, and once a plan is published
 * {@code stabiliteDuPlanPublie} gives it a medium price, so late acceptance
 * stops taking it and the plan stays infeasible — a medium rule deciding hard
 * feasibility, which the levels exist to forbid. So a search until
 * feasibility ({@code SolveRunner.solvePreparedUntilFeasible}) weighs that
 * rule at zero when a plan is published and the edition keeps the rule on.
 * See ADR 0067, whose two-stage solve this is what remains of.</p>
 */
final class FeasibilityFirstSolve {

    /** The rule whose price is suspended. */
    static final String STABILITY_RULE = "stabiliteDuPlanPublie";

    private FeasibilityFirstSolve() {}

    /** Whether a <em>prepared</em> problem — toggles and published facts in place — has the stability rule to suspend. */
    static boolean applies(PlanningEvenement prepared) {
        return prepared != null
                && prepared.getAffectationsPubliees() != null
                && !prepared.getAffectationsPubliees().isEmpty()
                && ConstraintCatalog.isActive(prepared.getConstraintsDesactivees(), STABILITY_RULE);
    }
}
