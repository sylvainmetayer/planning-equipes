package dev.sylvain.planning.service.solve;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.solver.batch.RuleBatchFailure;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.quarkus.test.junit.QuarkusMock;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import jakarta.inject.Inject;
import java.time.Duration;
import java.util.List;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The solver's operating metrics, read from the registry the Prometheus
 * endpoint serves: a finished run is timed under its type and outcome, a run
 * that dies on a bug is counted, and the queue gauge follows the queue.
 */
@QuarkusTest
class SolverMetricsTest {

    private static final Duration POLL_TIMEOUT = Duration.ofSeconds(120);
    private static final Duration POLL_INTERVAL = Duration.ofMillis(250);

    @Inject
    MeterRegistry registry;

    @BeforeEach
    @AfterEach
    void idleSolver() {
        for (String id : queuedIds()) {
            given().header("X-Edition-Id", "E1").when().delete("/api/jobs/" + id);
        }
        awaitIdleSolver();
    }

    @Test
    void twoQueuedJobsShowOnTheQueueGaugeAndAFinishedRunIsTimed() {
        importScenario();
        long completedBefore = completedFullRuns();
        String running = given().header("X-Edition-Id", "E1")
                .when()
                .post("/api/solve/async/reference-data?seconds=4")
                .then()
                .statusCode(202)
                .extract()
                .path("id");
        awaitActive(running);

        String queuedFull = given().header("X-Edition-Id", "E1")
                .when()
                .post("/api/solve/async/reference-data?enFile=true&seconds=1")
                .then()
                .statusCode(202)
                .extract()
                .path("id");
        String queuedIncremental = given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .when()
                .post("/api/solve/incremental/async?enFile=true&seconds=1")
                .then()
                .statusCode(202)
                .extract()
                .path("id");

        assertThat(gauge(SolverMetrics.QUEUE_SIZE)).isEqualTo(2.0);
        assertThat(gauge(SolverMetrics.ACTIVE)).isEqualTo(1.0);

        given().header("X-Edition-Id", "E1")
                .when()
                .delete("/api/jobs/" + queuedFull)
                .then()
                .statusCode(204);
        given().header("X-Edition-Id", "E1")
                .when()
                .delete("/api/jobs/" + queuedIncremental)
                .then()
                .statusCode(204);
        assertThat(gauge(SolverMetrics.QUEUE_SIZE)).isZero();

        assertThat(pollUntilFinished(running).getString("status")).isEqualTo("COMPLETED");
        awaitIdleSolver();
        assertThat(gauge(SolverMetrics.ACTIVE)).isZero();
        assertThat(completedFullRuns()).isEqualTo(completedBefore + 1);
    }

    @Test
    void aRunThatDiesOnABugIsCounted() {
        QuarkusMock.installMockForType(new FailingTasks(), SolverJobTasks.class);
        double before = registry.get(SolverMetrics.FAILURES)
                .tag("type", "full")
                .counter()
                .count();
        String planning = given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/planning/sample")
                .then()
                .statusCode(200)
                .extract()
                .asString();

        String jobId = given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body(planning)
                .when()
                .post("/api/solve/async?seconds=1")
                .then()
                .statusCode(202)
                .extract()
                .path("id");

        assertThat(pollUntilFinished(jobId).getString("status")).isEqualTo("FAILED");
        awaitIdleSolver();
        assertThat(registry.get(SolverMetrics.FAILURES)
                        .tag("type", "full")
                        .counter()
                        .count())
                .isEqualTo(before + 1);
        assertThat(registry.get(SolverMetrics.DURATION)
                        .tag("type", "full")
                        .tag("outcome", "failed")
                        .timer()
                        .count())
                .isPositive();
    }

    /**
     * A rule of a batch that fails (ADR 0152), however wrapped on its way out: the
     * job says the rule's sentence alone, and counts as a refusal, not a bug.
     */
    @Test
    void aRunStoppedByARuleOfABatchSaysTheRulesSentenceAndIsNoBug() {
        String sentence = "La règle « regleDeTest » du lot « lot-test » a échoué (IllegalArgumentException)";
        QuarkusMock.installMockForType(
                new FailingTasks(() -> {
                    throw new IllegalStateException(
                            "wrapped by the engine", new RuleBatchFailure(sentence, new IllegalArgumentException()));
                }),
                SolverJobTasks.class);
        double before = failures();

        JsonPath finished = pollUntilFinished(submitSample());

        assertThat(finished.getString("status")).isEqualTo("FAILED");
        assertThat(finished.getString("error")).isEqualTo(sentence);
        awaitIdleSolver();
        assertThat(failures()).isEqualTo(before);
    }

    /** The same failure on a worker is classed alike: the rule's sentence, a refusal, no failure counted. */
    @Test
    void aRuleOfABatchFailingOnTheWorkerIsClassedAsItIsHere() {
        String sentence = "La règle « regleDeTest » du lot « lot-test » a échoué (IllegalArgumentException)";
        QuarkusMock.installMockForType(
                new FailingTasks(() -> {
                    throw RemoteSolver.failure(
                            new SolveWorker.Status(
                                    SolveWorker.State.FAILED, List.of(), 0, sentence, SolveExchange.RULE_FAILED_CODE),
                            "");
                }),
                SolverJobTasks.class);
        double before = failures();

        JsonPath finished = pollUntilFinished(submitSample());

        assertThat(finished.getString("status")).isEqualTo("FAILED");
        assertThat(finished.getString("error")).isEqualTo(sentence);
        awaitIdleSolver();
        assertThat(failures()).isEqualTo(before);
    }

    /**
     * An {@code Error} out of the run — a stack overflow, a class a jar could
     * not link — ends the job as failed and frees the solver for the next one,
     * instead of leaving the job running and the queue held for ever.
     */
    @Test
    void aRunThatDiesOnAnErrorEndsFailedAndFreesTheSolver() {
        QuarkusMock.installMockForType(
                new FailingTasks(() -> {
                    throw new StackOverflowError();
                }),
                SolverJobTasks.class);

        JsonPath finished = pollUntilFinished(submitSample());

        assertThat(finished.getString("status")).isEqualTo("FAILED");
        assertThat(finished.getString("error")).contains("StackOverflowError");
        awaitIdleSolver();
    }

    private double failures() {
        return registry.get(SolverMetrics.FAILURES)
                .tag("type", "full")
                .counter()
                .count();
    }

    private String submitSample() {
        String planning = given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/planning/sample")
                .then()
                .statusCode(200)
                .extract()
                .asString();
        return given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body(planning)
                .when()
                .post("/api/solve/async?seconds=1")
                .then()
                .statusCode(202)
                .extract()
                .path("id");
    }

    /** A solve that throws what no business rule throws — a bug, the case the counter is for. */
    static class FailingTasks extends SolverJobTasks {
        private final Runnable failure;

        FailingTasks() {
            this(() -> {
                throw new IllegalStateException("simulated solver bug");
            });
        }

        FailingTasks(Runnable failure) {
            super(null, null, null, null, null);
            this.failure = failure;
        }

        @Override
        JobTask solve(PlanningEvenement problem, SolveBudget budget, BooleanSupplier shutdownRequested) {
            return job -> {
                failure.run();
                return null;
            };
        }
    }

    private long completedFullRuns() {
        Timer timer = registry.find(SolverMetrics.DURATION)
                .tag("type", "full")
                .tag("outcome", "completed")
                .timer();
        return timer == null ? 0 : timer.count();
    }

    private double gauge(String name) {
        return registry.get(name).gauge().value();
    }

    private void importScenario() {
        given().header("X-Edition-Id", "E1")
                .when()
                .post("/api/planning/reset")
                .then()
                .statusCode(200);
        given().header("X-Edition-Id", "E1")
                .when()
                .post("/api/reference-data/import-scenario?name=scenario.yml")
                .then()
                .statusCode(200);
    }

    private List<String> queuedIds() {
        return given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/jobs/file")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath()
                .getList("id");
    }

    private void awaitActive(String jobId) {
        await().alias("Job " + jobId + " never became active")
                .atMost(POLL_TIMEOUT)
                .pollInterval(POLL_INTERVAL)
                .until(() -> {
                    var response = given().header("X-Edition-Id", "E1")
                            .when()
                            .get("/api/jobs/active")
                            .then()
                            .extract();
                    return response.statusCode() == 200
                            && jobId.equals(response.jsonPath().getString("id"));
                });
    }

    private void awaitIdleSolver() {
        await().alias("Solver still busy")
                .atMost(POLL_TIMEOUT)
                .pollInterval(POLL_INTERVAL)
                .until(() -> given().header("X-Edition-Id", "E1")
                                .when()
                                .get("/api/jobs/active")
                                .then()
                                .extract()
                                .statusCode()
                        == 204);
    }

    private JsonPath pollUntilFinished(String jobId) {
        return await().alias("Job " + jobId + " did not finish in time")
                .atMost(POLL_TIMEOUT)
                .pollInterval(POLL_INTERVAL)
                .until(
                        () -> given().header("X-Edition-Id", "E1")
                                .when()
                                .get("/api/jobs/" + jobId)
                                .then()
                                .statusCode(200)
                                .extract()
                                .jsonPath(),
                        job -> List.of("COMPLETED", "FAILED", "CANCELLED").contains(job.getString("status")));
    }
}
