package dev.sylvain.planning.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import dev.sylvain.planning.mcp.PlanningMcpTools.AffectationView;
import dev.sylvain.planning.mcp.SolveurMcpTools.JobMcpView;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.solve.SolverJobService;
import dev.sylvain.planning.service.solve.SolverJobService.JobStatus;
import io.quarkiverse.mcp.server.ToolCallException;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * What the switch to the replayable submissions buys, seen from outside: a
 * solve launched over MCP can wait its turn, and a partial re-solve exists at
 * all.
 *
 * <p>Queueing is the observable proof of the change. Only a job that builds
 * its own problem may be queued, so the previous {@code submitSolve} — handed
 * a problem built on the calling thread — could not have produced a
 * {@code QUEUED} job whatever the arguments.</p>
 */
@QuarkusTest
class SolveurMcpToolsQueueTest {

    private static final Duration POLL_TIMEOUT = Duration.ofSeconds(80);
    private static final Duration POLL_INTERVAL = Duration.ofMillis(250);

    private static final Set<String> ETATS_TERMINAUX = Stream.of(
                    JobStatus.COMPLETED, JobStatus.FAILED, JobStatus.CANCELLED, JobStatus.INTERROMPU)
            .map(Enum::name)
            .collect(Collectors.toSet());

    @Inject
    ScenarioMcpTools scenarioTools;

    @Inject
    SolveurMcpTools solveurTools;

    @Inject
    PlanningMcpTools planningTools;

    @Inject
    SolverJobService solverJobService;

    @AfterEach
    void clearEdition() {
        awaitSolverIdle();
        scenarioTools.deleteEditionData("E1");
    }

    @Test
    void theStatusOfAnIdleSolverIsAnAnswerAndAnUnknownJobARefusal() {
        awaitSolverIdle();

        JobMcpView idle = solveurTools.consultCalcul(null, null).calcul();

        assertThat(idle).as("null is what the MCP transport cannot encode").isNotNull();
        assertThat(idle.status()).isEqualTo("IDLE");
        assertThat(idle.id()).isNull();
        assertThat(idle.avertissement()).isEqualTo("Aucun solveur ne tourne.");
        assertThatThrownBy(() -> solveurTools.consultCalcul("job-inconnu", null).calcul())
                .as("a refusal of the domain, rendered as a tool result in error")
                .isInstanceOf(ToolCallException.class)
                .hasMessageContaining("job-inconnu");
    }

    @Test
    void aSolveCanWaitForItsTurnInsteadOfFailing() {
        loadScenario();
        JobMcpView premier = solveurTools.startCalcul(4L, null, null, null, "E1");

        JobMcpView enFile = solveurTools.startCalcul(1L, true, null, null, "E1");

        assertThat(enFile.status()).isEqualTo(JobStatus.QUEUED.name());
        assertThat(enFile.id()).isNotEqualTo(premier.id());
        assertThat(awaitFinished(enFile.id()).status()).isEqualTo(JobStatus.COMPLETED.name());
    }

    @Test
    void withoutQueueingAConcurrentSolveIsRefused() {
        loadScenario();
        JobMcpView premier = solveurTools.startCalcul(4L, null, null, null, "E1");

        assertThatThrownBy(() -> solveurTools.startCalcul(1L, false, null, null, "E1"))
                .isInstanceOf(ToolCallException.class)
                .hasCauseInstanceOf(BusinessError.Conflict.class)
                .hasMessageContaining(premier.id())
                .hasMessageContaining("enFile");

        solveurTools.stopCalcul(premier.id());
    }

    @Test
    void theIncrementalSolveStartsFromThePersistedPlanning() {
        loadScenario();
        assertThat(awaitFinished(solveurTools
                                .startCalcul(1L, null, null, null, "E1")
                                .id())
                        .status())
                .isEqualTo(JobStatus.COMPLETED.name());
        int affectations = planningTools
                .consultPlanning("etat", null, null, null, null, null, "E1")
                .etat()
                .affectationsPersistees();
        String animateurId = planningTools
                .consultPlanning("affectations", null, null, null, false, null, "E1")
                .affectations()
                .affectations()
                .stream()
                .map(AffectationView::animateurId)
                .filter(Objects::nonNull)
                .findFirst()
                .orElseThrow(() -> new AssertionError("le solve n'a pourvu aucun poste"));

        JobMcpView incremental = solveurTools.startCorrection(List.of(animateurId), null, null, 1L, null, null, "E1");

        assertThat(incremental.type()).isEqualTo("SOLVE_INCREMENTAL");
        assertThat(awaitFinished(incremental.id()).status()).isEqualTo(JobStatus.COMPLETED.name());
        assertThat(planningTools
                        .consultPlanning("etat", null, null, null, null, null, "E1")
                        .etat()
                        .affectationsPersistees())
                .isEqualTo(affectations);
    }

    @Test
    void aScopeWithoutTargetSolvesWhatTheChangesInvalidated() {
        loadScenario();
        assertThat(awaitFinished(solveurTools
                                .startCalcul(1L, null, null, null, "E1")
                                .id())
                        .status())
                .isEqualTo(JobStatus.COMPLETED.name());

        JobMcpView incremental = solveurTools.startCorrection(null, null, null, 1L, null, null, "E1");

        assertThat(awaitFinished(incremental.id()).status()).isEqualTo(JobStatus.COMPLETED.name());
    }

    @Test
    void aMalformedDayInTheScopeIsRefusedBeforeAnyStart() {
        List<String> dates = List.of("15/08/2026");
        assertThatThrownBy(() -> solveurTools.startCorrection(null, dates, null, 1L, null, null, "E1"))
                .isInstanceOf(ToolCallException.class)
                .hasCauseInstanceOf(BusinessError.Invalid.class)
                .hasMessageContaining("AAAA-MM-JJ");
        assertThat(solverJobService.findActive()).isEmpty();
    }

    private void loadScenario() {
        awaitSolverIdle();
        scenarioTools.deleteEditionData("E1");
        scenarioTools.importScenario("scenario.yml", null, "E1");
    }

    private JobMcpView awaitFinished(String jobId) {
        return await().alias("Job " + jobId + " toujours en cours")
                .atMost(POLL_TIMEOUT)
                .pollInterval(POLL_INTERVAL)
                .until(
                        () -> solveurTools.consultCalcul(jobId, null).calcul(),
                        job -> job != null && ETATS_TERMINAUX.contains(job.status()));
    }

    private void awaitSolverIdle() {
        await().alias("Solveur toujours occupé")
                .atMost(POLL_TIMEOUT)
                .pollInterval(POLL_INTERVAL)
                .until(() -> solverJobService.findActive().isEmpty());
    }
}
