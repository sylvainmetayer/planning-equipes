package dev.sylvain.planning.batch.candidates;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.solver.batch.RuleBatch;
import dev.sylvain.planning.solver.batch.RuleBatches;
import java.util.List;
import java.util.ServiceLoader;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CandidatesBatchTest {

    @Test
    void theBatchIsFoundByTheServiceLoaderAndPassesTheStartupChecksSwitchedOff() {
        List<RuleBatch> found = ServiceLoader.load(RuleBatch.class).stream()
                .map(ServiceLoader.Provider::get)
                .toList();

        assertThat(found).hasSize(1);
        assertThat(RuleBatches.validate(found, Set.of()))
                .extracting(r -> r.name() + "/" + r.activeByDefault())
                .containsExactly("garderLeMemeStandDansLaJournee/false", "varierDeStandDUnJourALAutre/false");
    }
}
