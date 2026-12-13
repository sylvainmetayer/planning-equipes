package dev.sylvain.planning.service.solve;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.sylvain.planning.domain.ConstraintToggle;
import dev.sylvain.planning.solver.ConstraintCatalog;
import dev.sylvain.planning.solver.batch.BatchRule;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/**
 * The two engines score the candidate rules of {@code examples/rule-batch-candidates}
 * alike (ADR 0152). That batch is built after the application, so it is on no
 * classpath of the ordinary suite: CI plays this class once more, the batch's
 * classes given by {@code -Dbatch.rules.extraClasspath} and
 * {@code -Dplanning.candidateRulesRequired=true}; anywhere else it is skipped.
 */
class BatchRuleCandidatesTest {

    private static final List<String> RULES = List.of("garderLeMemeStandDansLaJournee", "varierDeStandDUnJourALAutre");

    private static final List<String> SCENARIOS = List.of(
            "gamme-09-4j-6stands-14animateurs-typologies-polyvalente-emplacements.yaml",
            "gamme-12-7j-10stands-24animateurs-semaine-complete-ferie.yaml",
            "gamme-16-14j-25stands-72animateurs-mineurs-ferie-nocturnes.yaml");

    @Test
    void theEnginesAgreeOnTheCandidateRulesSwitchedOnAtEachLevelAndTheyBite() {
        boolean loaded = ConstraintCatalog.batchRules().stream()
                .map(BatchRule::name)
                .toList()
                .containsAll(RULES);
        if (Boolean.getBoolean("planning.candidateRulesRequired")) {
            assertThat(loaded).as("the candidate batch is on the classpath").isTrue();
        } else {
            assumeTrue(loaded, "played by CI once the candidate batch is built");
        }
        Set<String> bit = new TreeSet<>();
        for (boolean obligatoire : List.of(false, true)) {
            for (String scenario : SCENARIOS) {
                HandSearchFixtures.Loaded on = HandSearchFixtures.load(scenario);
                List<ConstraintToggle> toggles = new ArrayList<>(on.problem().getConstraintsDesactivees());
                RULES.forEach(rule -> toggles.add(new ConstraintToggle(rule, true)));
                on.problem().setConstraintsDesactivees(toggles);
                if (obligatoire) {
                    Map<String, Boolean> chosen = new HashMap<>();
                    RULES.forEach(rule -> chosen.put(rule, true));
                    on.problem().setPonderationsContraintes(on.configuration().constraintWeightOverrides(null, chosen));
                }
                SplittableRandom random = new SplittableRandom(scenario.hashCode());
                for (int i = 0; i < 3; i++) {
                    HandSearchFixtures.randomPlan(on.problem(), random);
                    assertThat(on.disagreements())
                            .as("%s, plan %d", scenario, i)
                            .isEmpty();
                    on.refereeBreakdown().forEach((rule, points) -> {
                        if (points != 0) {
                            bit.add(rule + obligatoire);
                        }
                    });
                }
            }
        }
        for (String rule : RULES) {
            assertThat(bit).as("compared on a non-zero score at both levels").contains(rule + true, rule + false);
        }
    }
}
