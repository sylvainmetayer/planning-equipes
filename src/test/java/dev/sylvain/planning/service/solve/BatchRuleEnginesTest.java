package dev.sylvain.planning.service.solve;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import ai.timefold.solver.core.api.score.HardMediumSoftScore;
import dev.sylvain.planning.solver.ConstraintCatalog;
import dev.sylvain.planning.solver.handsearch.HandSearch;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.concurrent.ConcurrentSkipListSet;
import org.junit.jupiter.api.Test;

/**
 * The two engines score a rule of a batch alike (ADR 0152): the engine's own
 * breakdown against the constraint provider's, on plans chosen to make the
 * example rule bite, at the level it ships and as an obligatoire rule. Played
 * in the {@code batch-rules} surefire execution, the one JVM that carries the
 * example batch; the full {@code HandSearchDifferentialTest} stays blind to it.
 */
class BatchRuleEnginesTest {

    private static final List<String> RULES = List.of("eviterDebutantLeDimanche", "eviterSemaineDispersee");

    private static final List<String> SCENARIOS = List.of(
            "gamme-09-4j-6stands-14animateurs-typologies-polyvalente-emplacements.yaml",
            "gamme-12-7j-10stands-24animateurs-semaine-complete-ferie.yaml",
            "gamme-16-14j-25stands-72animateurs-mineurs-ferie-nocturnes.yaml");

    @Test
    void theEnginesAgreeOnTheExampleRuleAtEachLevelAndItBites() {
        assumeTrue(!ConstraintCatalog.batchRules().isEmpty(), "played in the batch-rules execution");
        Set<String> bit = new ConcurrentSkipListSet<>();
        for (String rule : RULES) {
            for (boolean obligatoire : List.of(false, true)) {
                for (String scenario : SCENARIOS) {
                    HandSearchFixtures.Loaded loaded = HandSearchFixtures.load(scenario);
                    if (obligatoire) {
                        Map<String, Boolean> chosen = new HashMap<>();
                        chosen.put(rule, true);
                        loaded.problem()
                                .setPonderationsContraintes(
                                        loaded.configuration().constraintWeightOverrides(null, chosen));
                    }
                    SplittableRandom random = new SplittableRandom(scenario.hashCode());
                    for (int i = 0; i < 3; i++) {
                        HandSearchFixtures.randomPlan(loaded.problem(), random);
                        assertThat(loaded.disagreements())
                                .as("%s, plan %d", scenario, i)
                                .isEmpty();
                        if (loaded.refereeBreakdown().getOrDefault(rule, 0L) != 0) {
                            bit.add(rule + obligatoire + scenario);
                        }
                    }
                }
            }
        }
        for (String rule : RULES) {
            assertThat(bit)
                    .as("the example rule %s compared on a non-zero score, at both levels", rule)
                    .anyMatch(key -> key.startsWith(rule + "true"))
                    .anyMatch(key -> key.startsWith(rule + "false"));
        }
    }

    @Test
    void theScoreTheSearchKeptMoveByMoveIsTheConstraintProvidersWithTheRulesOfTheBatches() {
        assumeTrue(!ConstraintCatalog.batchRules().isEmpty(), "played in the batch-rules execution");
        for (String scenario : SCENARIOS) {
            HandSearchFixtures.Loaded loaded = HandSearchFixtures.load(scenario);
            SplittableRandom random = new SplittableRandom(scenario.hashCode());
            HandSearchFixtures.emptyPlan(loaded.problem());
            HardMediumSoftScore kept = HandSearchFixtures.search(loaded.problem(), 3, 0);

            assertThat(kept)
                    .as("%s: the score kept through every move, against the constraint provider's", scenario)
                    .isEqualTo(loaded.configuration().solutionManager().update(loaded.problem()));
            assertThat(loaded.disagreements()).as("%s, searched", scenario).isEmpty();
            HandSearchFixtures.perturb(loaded.problem(), random);
            assertThat(loaded.disagreements())
                    .as("%s, searched then perturbed", scenario)
                    .isEmpty();
        }
    }

    @Test
    void theEnginesBreakdownNamesEveryRuleOfTheBatches() {
        assumeTrue(!ConstraintCatalog.batchRules().isEmpty(), "played in the batch-rules execution");
        HandSearchFixtures.Loaded loaded = HandSearchFixtures.load(SCENARIOS.get(0));

        Map<String, Long> own = HandSearch.breakdown(loaded.problem());

        ConstraintCatalog.batchRules().forEach(rule -> assertThat(own).containsKey(rule.name()));
        assertThat(own.keySet())
                .containsAll(ConstraintCatalog.definitions().stream()
                        .map(ConstraintCatalog.ConstraintDefinition::name)
                        .toList());
    }
}
