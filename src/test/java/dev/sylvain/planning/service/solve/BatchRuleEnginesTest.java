package dev.sylvain.planning.service.solve;

import static org.assertj.core.api.Assertions.assertThat;

import ai.timefold.solver.core.api.score.HardMediumSoftScore;
import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.ConstraintToggle;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.service.diagnostic.ConstraintContribution;
import dev.sylvain.planning.solver.ConstraintCatalog;
import dev.sylvain.planning.solver.batch.BatchExecution;
import dev.sylvain.planning.solver.handsearch.HandSearch;
import java.util.ArrayList;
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

    private static final String SWITCHED_OFF = "eviterTypologiesDuStand";

    private static final List<String> ALL_RULES = List.of(RULES.get(0), RULES.get(1), SWITCHED_OFF);

    private static final List<String> SCENARIOS = List.of(
            "gamme-09-4j-6stands-14animateurs-typologies-polyvalente-emplacements.yaml",
            "gamme-12-7j-10stands-24animateurs-semaine-complete-ferie.yaml",
            "gamme-16-14j-25stands-72animateurs-mineurs-ferie-nocturnes.yaml");

    @Test
    void theEnginesAgreeOnTheExampleRuleAtEachLevelAndItBites() {
        BatchExecution.requireBatch();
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
    void theEnginesAgreeOnPastSeatsLockedSeatsAndPublishedPlans() {
        BatchExecution.requireBatch();
        Set<String> bit = new ConcurrentSkipListSet<>();
        for (String scenario : SCENARIOS) {
            HandSearchFixtures.Loaded loaded = HandSearchFixtures.load(scenario);
            SplittableRandom random = new SplittableRandom(scenario.hashCode());
            HandSearchFixtures.randomPlan(loaded.problem(), random);
            HandSearchFixtures.fabricateBranches(loaded.problem(), random);
            for (int i = 0; i < 3; i++) {
                HandSearchFixtures.randomPlan(loaded.problem(), random); // the past and pinned seats stay
                assertThat(loaded.disagreements())
                        .as("%s, plan %d with past and pinned seats", scenario, i)
                        .isEmpty();
                loaded.refereeBreakdown().forEach((rule, points) -> {
                    if (points != 0 && RULES.contains(rule)) {
                        bit.add(rule);
                    }
                });
            }
        }
        assertThat(bit).containsAll(RULES);
    }

    @Test
    void aRuleShippedOffIsSilentUntilSwitchedOnThenBothEnginesCountItAlike() {
        BatchExecution.requireBatch();
        String scenario = SCENARIOS.get(1);
        HandSearchFixtures.Loaded loaded = HandSearchFixtures.load(scenario);
        HandSearchFixtures.randomPlan(loaded.problem(), new SplittableRandom(7));

        assertThat(loaded.disagreements()).isEmpty();
        assertThat(loaded.refereeBreakdown().get(SWITCHED_OFF)).isZero();
        assertThat(HandSearch.breakdown(loaded.problem()).get(SWITCHED_OFF)).isZero();

        List<ConstraintToggle> toggles = new ArrayList<>(loaded.problem().getConstraintsDesactivees());
        toggles.add(new ConstraintToggle(SWITCHED_OFF, true));
        loaded.problem().setConstraintsDesactivees(toggles);

        assertThat(loaded.disagreements()).isEmpty();
        assertThat(loaded.refereeBreakdown().get(SWITCHED_OFF)).isPositive();
        assertThat(HandSearch.breakdown(loaded.problem()).get(SWITCHED_OFF)).isPositive();
    }

    @Test
    void aWeightOtherThanTheDefaultMultipliesBothEnginesAlike() {
        BatchExecution.requireBatch();
        for (String scenario : SCENARIOS) {
            HandSearchFixtures.Loaded loaded = HandSearchFixtures.load(scenario);
            Map<String, Integer> weights = new HashMap<>();
            ALL_RULES.forEach(rule -> weights.put(rule, 7));
            loaded.problem()
                    .setPonderationsContraintes(loaded.configuration().constraintWeightOverrides(weights, null));
            List<ConstraintToggle> toggles = new ArrayList<>(loaded.problem().getConstraintsDesactivees());
            toggles.add(new ConstraintToggle(SWITCHED_OFF, true));
            loaded.problem().setConstraintsDesactivees(toggles);
            HandSearchFixtures.randomPlan(loaded.problem(), new SplittableRandom(scenario.hashCode()));

            assertThat(loaded.disagreements()).as(scenario).isEmpty();
            Map<String, Long> referee = loaded.refereeBreakdown();
            assertThat(referee.get(SWITCHED_OFF)).as("%s, weighed 7", scenario).isPositive();
        }
    }

    @Test
    void aRuleOfABatchMatchesOnlyWhereItChargesAndKeepsTheFactsOfItsSeatsAndPeople() {
        BatchExecution.requireBatch();
        HandSearchFixtures.Loaded loaded = HandSearchFixtures.load(SCENARIOS.get(1));
        HandSearchFixtures.randomPlan(loaded.problem(), new SplittableRandom(11));

        ConstraintContribution sunday =
                loaded.configuration().diagnosticService().analyze(loaded.problem()).contributions().stream()
                        .filter(c -> c.constraintName().equals(RULES.get(0)))
                        .findFirst()
                        .orElseThrow();
        ConstraintContribution week =
                loaded.configuration().diagnosticService().analyze(loaded.problem()).contributions().stream()
                        .filter(c -> c.constraintName().equals(RULES.get(1)))
                        .findFirst()
                        .orElseThrow();

        assertThat(week.matchCount()).isPositive();
        assertThat(week.matches()).allSatisfy(match -> assertThat(match.facts()).anyMatch(Animateur.class::isInstance));
        assertThat(sunday.matches())
                .allSatisfy(match -> assertThat(match.facts()).anyMatch(PosteAffectation.class::isInstance));
        // A rule that charges nothing leaves no match: the line of a violation is a real one.
        assertThat(week.score().softScore() + week.score().mediumScore()).isNegative();
    }

    @Test
    void theScoreTheSearchKeptMoveByMoveIsTheConstraintProvidersWithTheRulesOfTheBatches() {
        BatchExecution.requireBatch();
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
        BatchExecution.requireBatch();
        HandSearchFixtures.Loaded loaded = HandSearchFixtures.load(SCENARIOS.get(0));

        Map<String, Long> own = HandSearch.breakdown(loaded.problem());

        ConstraintCatalog.batchRules().forEach(rule -> assertThat(own).containsKey(rule.name()));
        assertThat(own.keySet())
                .containsAll(ConstraintCatalog.definitions().stream()
                        .map(ConstraintCatalog.ConstraintDefinition::name)
                        .toList());
    }
}
