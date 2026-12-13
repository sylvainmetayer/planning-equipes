package dev.sylvain.planning.service.solve;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.timefold.solver.core.api.score.HardMediumSoftScore;
import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.ConstraintToggle;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.service.diagnostic.ConstraintContribution;
import dev.sylvain.planning.service.diagnostic.ConstraintDiagnosticService;
import dev.sylvain.planning.solver.ConstraintCatalog;
import dev.sylvain.planning.solver.batch.BatchExecution;
import dev.sylvain.planning.solver.batch.BatchRule;
import dev.sylvain.planning.solver.batch.ExampleProbeBatch;
import dev.sylvain.planning.solver.batch.ExampleProbeBatch.Mode;
import dev.sylvain.planning.solver.batch.PersonWeekRule;
import dev.sylvain.planning.solver.batch.RuleBatches;
import dev.sylvain.planning.solver.batch.SingleSeatRule;
import dev.sylvain.planning.solver.handsearch.HandSearch;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.concurrent.ConcurrentSkipListSet;
import java.util.stream.Collectors;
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
        long chargedSeats = 0;
        peopleAtZero = 0;
        for (String scenario : SCENARIOS) {
            chargedSeats += matchesAreTheTuplesThatCharge(scenario);
        }
        assertThat(chargedSeats).as("the seat rule charged somewhere").isPositive();
        assertThat(peopleAtZero).as("somebody held seats and was not charged").isPositive();
    }

    private long peopleAtZero;

    /** Checks one plan; answers how many seats the seat rule charged. */
    private long matchesAreTheTuplesThatCharge(String scenario) {
        HandSearchFixtures.Loaded loaded = HandSearchFixtures.load(scenario);
        HandSearchFixtures.randomPlan(loaded.problem(), new SplittableRandom(scenario.hashCode()));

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

        // One match per tuple that charges, never one per person or seat the rule looked at.
        List<PosteAffectation> held = loaded.problem().getPostes().stream()
                .filter(poste -> poste.getAnimateur() != null)
                .toList();
        long charged = held.stream()
                .filter(poste ->
                        RuleBatches.penalty((SingleSeatRule) rule(RULES.get(0)), poste, poste.getAnimateur()) > 0)
                .count();
        // The dates of the event: those of every seat, held or not.
        List<LocalDate> days = loaded.problem().getPostes().stream()
                .map(poste -> poste.getCreneau().getDate())
                .distinct()
                .sorted()
                .toList();
        Map<Animateur, List<PosteAffectation>> byPerson =
                held.stream().collect(Collectors.groupingBy(PosteAffectation::getAnimateur));
        long chargedPeople = byPerson.entrySet().stream()
                .filter(e ->
                        RuleBatches.penalty((PersonWeekRule) rule(RULES.get(1)), e.getValue(), e.getKey(), days) > 0)
                .count();
        assertThat(sunday.matchCount()).as(scenario).isEqualTo(charged);
        // each form needs a tuple that charges and one that does not, in every scenario, or half the check is empty
        // (the seat rule needs a beginner on a Sunday: whether it charges somewhere is asserted over all scenarios)
        assertThat(held.size() - charged).as("%s: seats at zero", scenario).isPositive();
        assertThat(chargedPeople)
                .as("%s: people the person rule charges", scenario)
                .isPositive();
        // (a random plan scatters everyone in a long scenario: somebody at zero is asserted over all scenarios)
        peopleAtZero += byPerson.size() - chargedPeople;
        assertThat(week.matchCount()).as(scenario).isEqualTo(chargedPeople);
        // The facts are the seat, or the person and their seats: no count, no dates of the event.
        assertThat(week.matches())
                .allSatisfy(match -> assertThat(match.facts()).hasSize(2).satisfies(facts -> {
                    assertThat(facts.get(0)).isInstanceOf(Animateur.class);
                    assertThat(facts.get(1)).isInstanceOf(List.class);
                }));
        assertThat(sunday.matches())
                .allSatisfy(match -> assertThat(match.facts()).hasSize(1).allMatch(PosteAffectation.class::isInstance));
        return charged;
    }

    private static BatchRule rule(String name) {
        return ConstraintCatalog.batchRules().stream()
                .filter(r -> r.name().equals(name))
                .findFirst()
                .orElseThrow();
    }

    private static final String SEAT_PROBE = "regleSondeDuPoste";

    private static final String PERSON_PROBE = "regleSondeDeLaPersonne";

    private static void switchOn(HandSearchFixtures.Loaded loaded, String... names) {
        List<ConstraintToggle> toggles = new ArrayList<>(loaded.problem().getConstraintsDesactivees());
        for (String name : names) {
            toggles.add(new ConstraintToggle(name, true));
        }
        loaded.problem().setConstraintsDesactivees(toggles);
    }

    @Test
    void aRuleSwitchedOffIsNeverCalledByEitherEngineAndSwitchedOnTheyBothRefuseItNamingIt() {
        BatchExecution.requireBatch();
        ExampleProbeBatch.mode = Mode.THROW;
        try {
            HandSearchFixtures.Loaded loaded = HandSearchFixtures.load(SCENARIOS.get(0));
            HandSearchFixtures.randomPlan(loaded.problem(), new SplittableRandom(3));

            // off: both compute, without error, to the same score
            assertThat(loaded.disagreements()).isEmpty();
            assertThat(loaded.refereeBreakdown()).containsEntry(SEAT_PROBE, 0L).containsEntry(PERSON_PROBE, 0L);

            for (String probe : List.of(SEAT_PROBE, PERSON_PROBE)) {
                HandSearchFixtures.Loaded on = HandSearchFixtures.load(SCENARIOS.get(0));
                HandSearchFixtures.randomPlan(on.problem(), new SplittableRandom(3));
                switchOn(on, probe);
                assertThatThrownBy(on::refereeBreakdown)
                        .as("Timefold, %s on", probe)
                        .hasStackTraceContaining("La règle « " + probe + " »");
                // the diagnostic tells the screen the sentence instead of an internal error
                assertThatThrownBy(() -> on.configuration().diagnosticService().analyze(on.problem()))
                        .as("the diagnostic, %s on", probe)
                        .isInstanceOf(dev.sylvain.planning.service.BusinessError.Conflict.class)
                        .hasMessageContaining("La règle « " + probe + " » du lot « example-probe »");
                assertThatThrownBy(() -> HandSearch.breakdown(on.problem()))
                        .as("the direct engine, %s on", probe)
                        .hasStackTraceContaining("La règle « " + probe + " »");
            }
        } finally {
            ExampleProbeBatch.mode = Mode.QUIET;
        }
    }

    /**
     * A solve stopped by a rule of a batch says the rule's sentence and nothing
     * else: no « erreur inattendue », no class name, no text of the batch's own.
     */
    @Test
    void aSolveStoppedByAFailingRuleSaysTheRulesSentenceAlone() {
        BatchExecution.requireBatch();
        ExampleProbeBatch.mode = Mode.THROW;
        try {
            for (String probe : List.of(SEAT_PROBE, PERSON_PROBE)) {
                HandSearchFixtures.Loaded on = HandSearchFixtures.load(SCENARIOS.get(0));
                switchOn(on, probe);
                HandSearchSolver solver = new HandSearchSolver(
                        new SolverConfiguration.SearchSettings(1, 0, 0),
                        0,
                        on.configuration().solutionManager());

                assertThatThrownBy(() -> solver.solve(on.problem()))
                        .as(probe)
                        .hasMessage("La règle « " + probe
                                + " » du lot « example-probe » a échoué (IllegalArgumentException)")
                        .satisfies(e -> assertThat(dev.sylvain.planning.solver.batch.RuleBatchFailure.in(e))
                                .isPresent());
            }
        } finally {
            ExampleProbeBatch.mode = Mode.QUIET;
        }
    }

    /**
     * The same failure on a worker, over real HTTP: the status the application reads back
     * carries the worker's code and the rule's sentence, which is all {@code RemoteSolver}
     * classes it by. Without the code the job would take it for a failure of the machine.
     */
    @Test
    void aRuleFailingOnTheWorkerComesBackUnderItsCodeWithTheRulesSentence() throws Exception {
        BatchExecution.requireBatch();
        ExampleProbeBatch.mode = Mode.THROW;
        try (SolveWorkerServer server = new SolveWorkerServer(
                new SolveWorker(),
                "secret",
                "1.0.0",
                new java.net.InetSocketAddress(java.net.InetAddress.getLoopbackAddress(), 0),
                null)) {
            HandSearchFixtures.Loaded on = HandSearchFixtures.load(SCENARIOS.get(0));
            switchOn(on, SEAT_PROBE);
            WorkerClient client = new WorkerClient(
                    new WorkerClient.Endpoint("http://127.0.0.1:" + server.port(), "secret", null),
                    new com.fasterxml.jackson.databind.ObjectMapper());
            String id = client.submit(
                    new SolveExchange(new com.fasterxml.jackson.databind.ObjectMapper())
                            .outbound(on.problem())
                            .payload(),
                    new SolverConfiguration.SearchSettings(5, 0, 0),
                    "1.0.0");

            long deadline = System.nanoTime() + java.time.Duration.ofSeconds(60).toNanos();
            SolveWorker.Status status = client.status(id, 0);
            while (status.state() == SolveWorker.State.RUNNING && System.nanoTime() < deadline) {
                Thread.sleep(50);
                status = client.status(id, 0);
            }

            assertThat(status.state()).isEqualTo(SolveWorker.State.FAILED);
            assertThat(status.code()).isEqualTo(SolveExchange.RULE_FAILED_CODE);
            assertThat(status.error())
                    .isEqualTo("La règle « " + SEAT_PROBE
                            + " » du lot « example-probe » a échoué (IllegalArgumentException)");
        } finally {
            ExampleProbeBatch.mode = Mode.QUIET;
        }
    }

    /**
     * « Qui est disponible sur ce créneau » with a rule of a batch that throws for one
     * candidate only: the screen is told the rule's sentence as a refusal, and the plan
     * comes back with its occupant and the score it carried — none computed by a
     * network a failed rule left halfway through a propagation. Both implementations.
     */
    @Test
    void theBenchOfASeatToldARuleFailingForOneCandidateRefusesAndHandsThePlanBackAsItWas() {
        BatchExecution.requireBatch();
        ExampleProbeBatch.mode = Mode.THROW_FOR_A_MINOR;
        try {
            HandSearchFixtures.Loaded loaded = HandSearchFixtures.load(SCENARIOS.get(2));
            loaded.problem().getPostes().forEach(poste -> poste.setAnimateur(null));
            switchOn(loaded, SEAT_PROBE);
            PosteAffectation seat = loaded.problem().getPostes().getFirst();
            LocalDate date = seat.getCreneau().getDate();
            List<Animateur> adults = loaded.problem().getAnimateurs().stream()
                    .filter(animateur -> !animateur.isMineurOn(date))
                    .limit(2)
                    .toList();
            Animateur minor = loaded.problem().getAnimateurs().stream()
                    .filter(animateur -> animateur.isMineurOn(date))
                    .findFirst()
                    .orElseThrow();
            seat.setAnimateur(adults.get(0));
            HardMediumSoftScore before =
                    loaded.configuration().solutionManager().update(loaded.problem());
            ConstraintDiagnosticService fast = loaded.configuration().diagnosticService();
            ConstraintDiagnosticService naive = fast::analyze;

            for (ConstraintDiagnosticService diagnostic : List.of(fast, naive)) {
                assertThat(diagnostic.hypotheses(loaded.problem(), seat, adults))
                        .as("adults alone are probed")
                        .hasSize(2);
                assertThatThrownBy(() -> diagnostic.hypotheses(
                                loaded.problem(), seat, List.of(adults.get(1), minor, adults.get(1))))
                        .isInstanceOf(dev.sylvain.planning.service.BusinessError.Conflict.class)
                        .hasMessage("La règle « " + SEAT_PROBE
                                + " » du lot « example-probe » a échoué (IllegalArgumentException)");
                assertThat(seat.getAnimateur()).isSameAs(adults.get(0));
                assertThat(loaded.problem().getScore()).isEqualTo(before);
            }
        } finally {
            ExampleProbeBatch.mode = Mode.QUIET;
        }
    }

    @Test
    void aRuleOnAPersonsSeatsMayChargeUpToTheBoundPerSeatTheyHoldAndNoMore() {
        BatchExecution.requireBatch();
        try {
            for (Mode mode : List.of(Mode.ONE_PER_SEAT, Mode.AT_BOUND)) {
                ExampleProbeBatch.mode = mode;
                HandSearchFixtures.Loaded loaded = holdingOverAHundredSeats(SCENARIOS.get(2));
                assertThat(loaded.disagreements()).as(mode.name()).isEmpty();
                assertThat(HandSearch.breakdown(loaded.problem()).get(PERSON_PROBE))
                        .as(mode.name())
                        .isGreaterThan(RuleBatches.MAX_PENALTY);
            }
            ExampleProbeBatch.mode = Mode.OVER_BOUND;
            HandSearchFixtures.Loaded loaded = holdingOverAHundredSeats(SCENARIOS.get(2));
            assertThatThrownBy(loaded::refereeBreakdown)
                    .as("Timefold")
                    .hasStackTraceContaining("La règle « " + PERSON_PROBE + " »")
                    .hasStackTraceContaining("hors de 0..");
            assertThatThrownBy(() -> HandSearch.breakdown(loaded.problem()))
                    .as("the direct engine")
                    .hasStackTraceContaining("La règle « " + PERSON_PROBE + " »")
                    .hasStackTraceContaining("hors de 0..");
        } finally {
            ExampleProbeBatch.mode = Mode.QUIET;
        }
    }

    /** One person on 120 seats, the person probe switched on. */
    private static HandSearchFixtures.Loaded holdingOverAHundredSeats(String scenario) {
        HandSearchFixtures.Loaded loaded = HandSearchFixtures.load(scenario);
        HandSearchFixtures.emptyPlan(loaded.problem());
        Animateur person = loaded.problem().getAnimateurs().get(0);
        List<PosteAffectation> seats = loaded.problem().getPostes().stream()
                .filter(HandSearchFixtures::movable)
                .limit(120)
                .toList();
        assertThat(seats).hasSize(120);
        seats.forEach(poste -> poste.setAnimateur(person));
        switchOn(loaded, PERSON_PROBE);
        return loaded;
    }

    @Test
    void aSeatWithoutAStandIsRefusedReadablyWhateverTheRulesOfTheBatches() {
        BatchExecution.requireBatch();
        HandSearchFixtures.Loaded loaded = HandSearchFixtures.load(SCENARIOS.get(0));
        loaded.problem().getPostes().get(0).setStand(null);

        assertThatThrownBy(() -> HandSearch.breakdown(loaded.problem()))
                .hasMessageContaining("n'a pas de stand ou pas d'horaire complet");
        // The one call both engines make: a view the application cannot build is its own bug,
        // never told as the batch's refusal.
        PosteAffectation withoutStand = loaded.problem().getPostes().get(0);
        Animateur anybody = loaded.problem().getAnimateurs().get(0);
        assertThatThrownBy(() -> RuleBatches.penalty((SingleSeatRule) rule(SEAT_PROBE), withoutStand, anybody))
                .isInstanceOf(NullPointerException.class);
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
