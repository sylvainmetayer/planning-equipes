package dev.sylvain.planning.batch.example;

import dev.sylvain.planning.solver.batch.PersonWeekRule;
import dev.sylvain.planning.solver.batch.RuleBatch;
import dev.sylvain.planning.solver.batch.SingleSeatRule;
import java.util.List;

/** The example batch: one rule on the seats of a person, shipped switched off. */
public final class ExampleBatch implements RuleBatch {

    @Override
    public String name() {
        return "example-batch";
    }

    @Override
    public List<SingleSeatRule> rules() {
        return List.of();
    }

    @Override
    public List<PersonWeekRule> personWeekRules() {
        return List.of(new IsolatedDay());
    }
}
