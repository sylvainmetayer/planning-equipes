package dev.sylvain.planning.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import dev.sylvain.planning.mcp.PlanningMcpTools.AffectationView;
import dev.sylvain.planning.mcp.SolveurMcpTools.JobMcpView;
import dev.sylvain.planning.mcp.VerrouillageMcpTools.VerrouillageView;
import dev.sylvain.planning.mcp.VersionMcpTools.VersionDetailView;
import dev.sylvain.planning.mcp.VersionMcpTools.VersionView;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.solve.SolverJobService;
import dev.sylvain.planning.service.solve.SolverJobService.JobStatus;
import io.quarkiverse.mcp.server.ToolCallException;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.time.Duration;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * The loop MCP could not run before: solve, capture, freeze what is good,
 * compare, put the previous plan back — end to end, over the tools only,
 * against the real database.
 *
 * <p>Driving it through the tools rather than through {@code /api} is the
 * point: what has to hold is that an assistant holding nothing but the MCP
 * surface can complete the loop.</p>
 */
@QuarkusTest
class PlanificationMcpToolsTest {

    private static final Duration POLL_TIMEOUT = Duration.ofSeconds(60);
    private static final Duration POLL_INTERVAL = Duration.ofMillis(250);

    /** PENDING and QUEUED are not the only non-terminal states: a job also sits PENDING while it starts. */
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
    VerrouillageMcpTools verrouillageTools;

    @Inject
    VersionMcpTools instantaneTools;

    @Inject
    SolverJobService solverJobService;

    /**
     * Leaves the edition empty. These tests persist a solved plan, and a
     * persisted seat holds its créneau: a later test class deleting a créneau
     * of its own would hit the foreign key and fail for a reason that has
     * nothing to do with it.
     */
    @AfterEach
    void clearEdition() {
        awaitSolverIdle();
        scenarioTools.deleteEditionData("E1");
    }

    @Test
    void captureCompareThenRestoreAPlanning() {
        VersionView capture = solveAndCapture();
        assertThat(capture.origine()).isEqualTo("MANUELLE");
        assertThat(instantaneTools.listSnapshots("E1"))
                .extracting(VersionView::id)
                .contains(capture.id());

        var comparaison = instantaneTools.compareSnapshots(String.valueOf(capture.id()), "courant", "E1");
        assertThat(comparaison.base().snapshotId()).isEqualTo(capture.id());
        assertThat(comparaison.variante().snapshotId()).isNull();
        assertThat(comparaison.editionsDifferentes()).isFalse();

        var restauration = instantaneTools.restoreSnapshot(capture.id(), null, "E1");
        assertThat(restauration.affectationsRestaurees()).isEqualTo(capture.nombreAffectations());

        assertThat(instantaneTools.deleteSnapshot(capture.id(), "E1").supprime())
                .isTrue();
    }

    @Test
    void readingASnapshotReturnsOnlyIds() {
        VersionView capture = solveAndCapture();

        VersionDetailView detail = instantaneTools.getSnapshot(capture.id(), null, null, 5, "E1");

        assertThat(detail.affectations()).hasSizeLessThanOrEqualTo(5);
        assertThat(detail.affectationsTotal()).isEqualTo(capture.nombreAffectations());
        assertThat(detail.affectations())
                .allSatisfy(affectation -> assertThat(affectation.standId()).isNotBlank());

        instantaneTools.deleteSnapshot(capture.id(), "E1");
    }

    @Test
    void lockThenUnlockAnAnimateurOfThePlanning() {
        solve();
        AffectationView tenu = planningTools
                .consultPlanning("affectations", null, null, null, false, null, "E1")
                .affectations()
                .affectations()
                .stream()
                .filter(vue -> vue.animateurId() != null)
                .findFirst()
                .orElseThrow(() -> new AssertionError("le solve n'a pourvu aucun poste"));
        String animateurId = tenu.animateurId();

        VerrouillageView pose = verrouillageTools
                .lock("ANIMATEUR_CRENEAU", animateurId, null, tenu.creneauId(), null, "vérifié avec l'équipe", "E1")
                .verrouillage();

        assertThat(pose.type()).isEqualTo("ANIMATEUR_CRENEAU");
        assertThat(pose.animateurId()).isEqualTo(animateurId);
        assertThat(pose.id()).isNotBlank();
        assertThat(verrouillageTools.listVerrouillages("E1"))
                .extracting(VerrouillageView::id)
                .contains(pose.id());

        assertThat(verrouillageTools.unlock(pose.id(), "E1").supprime()).isTrue();
        assertThat(verrouillageTools.listVerrouillages("E1"))
                .extracting(VerrouillageView::id)
                .doesNotContain(pose.id());
    }

    @Test
    void lockingAnUnknownTargetIsRefused() {
        assertThatThrownBy(() -> verrouillageTools.lock(
                        "STAND_JOUR", null, "STAND-QUI-NEXISTE-PAS", null, "2026-08-15", null, "E1"))
                .isInstanceOf(ToolCallException.class)
                .hasCauseInstanceOf(BusinessError.Invalid.class)
                .hasMessageContaining("STAND-QUI-NEXISTE-PAS");
    }

    @Test
    void anUnknownLockTypeListsThePossibleTypes() {
        assertThatThrownBy(() -> verrouillageTools.lock("JOURNEE", null, null, null, "2026-08-15", null, "E1"))
                .isInstanceOf(ToolCallException.class)
                .hasCauseInstanceOf(BusinessError.Invalid.class)
                .hasMessageContaining("ANIMATEUR_CRENEAU");
    }

    @Test
    void capturingWithoutAPersistedPlanningIsRefused() {
        awaitSolverIdle();
        scenarioTools.deleteEditionData("E1");

        assertThatThrownBy(() -> instantaneTools.captureSnapshot("Sur du vide", "E1"))
                .isInstanceOf(ToolCallException.class)
                .hasCauseInstanceOf(BusinessError.Conflict.class)
                .hasMessageContaining("résolution");
    }

    @Test
    void restoringAnUnknownSnapshotIsRefused() {
        assertThatThrownBy(() -> instantaneTools.restoreSnapshot(999_999L, null, "E1"))
                .isInstanceOf(ToolCallException.class)
                .hasCauseInstanceOf(BusinessError.NotFound.class);
    }

    private VersionView solveAndCapture() {
        solve();
        VersionView capture = instantaneTools.captureSnapshot("Après le premier solve", "E1");
        assertThat(capture.nombreAffectations()).isPositive();
        return capture;
    }

    /** Loads the sample scenario and solves it once, so a plan is persisted. */
    private void solve() {
        awaitSolverIdle();
        scenarioTools.deleteEditionData("E1");
        scenarioTools.importScenario("scenario.yml", null, "E1");
        JobMcpView job = solveurTools.startCalcul(1L, null, null, null, "E1");
        assertThat(awaitFinished(job.id()).status()).isEqualTo("COMPLETED");
        assertThat(planningTools
                        .consultPlanning("etat", null, null, null, null, null, "E1")
                        .etat()
                        .affectationsPersistees())
                .isPositive();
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
