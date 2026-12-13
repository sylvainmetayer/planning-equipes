package dev.sylvain.planning.batch.candidates;

import dev.sylvain.planning.solver.batch.PersonWeekRule;
import dev.sylvain.planning.solver.batch.RuleBatch;
import dev.sylvain.planning.solver.batch.SingleSeatRule;
import java.util.List;

/**
 * Candidate rules waiting for somebody to ask for them, written outside the
 * catalogue for a demonstration: both read the seats of one person, both ship
 * switched off.
 */
public final class CandidatesBatch implements RuleBatch {

    @Override
    public String name() {
        return "regles-candidates";
    }

    @Override
    public List<SingleSeatRule> rules() {
        return List.of();
    }

    @Override
    public List<PersonWeekRule> personWeekRules() {
        return List.of(new SameStandWithinADay(), new VaryStandFromDayToDay());
    }
}
