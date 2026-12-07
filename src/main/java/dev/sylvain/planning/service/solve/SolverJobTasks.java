package dev.sylvain.planning.service.solve;

import ai.timefold.solver.core.api.score.HardMediumSoftScore;
import ai.timefold.solver.core.api.solver.Solver;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.StatutConfirmation;
import dev.sylvain.planning.service.publication.ConfirmationPlanningRepository;
import dev.sylvain.planning.service.solve.SolverJobService.JobType;
import dev.sylvain.planning.service.solve.SolverJobService.ReamorcageEffectue;
import dev.sylvain.planning.service.solve.SolverJobService.ResultatSolve;
import dev.sylvain.planning.service.solve.SolverJobService.ResultatSolveIncremental;
import dev.sylvain.planning.service.solve.SolverJobService.SolverJob;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

/**
 * What a solver job <em>does</em> once the queue hands it the solver: the
 * three kinds of work, built as tasks the queue runs without knowing which.
 *
 * <p>Split out of {@code SolverJobService} (issue #392, A11) along the one
 * line that separates cleanly: the queue, the registry and the replay share a
 * monitor and stay together; building a task touches no shared state at all.
 * A task built here for a replayable job is rebuilt identically from the
 * persisted intention at startup, which is the whole point of
 * {@link #replayable}.</p>
 */
@ApplicationScoped
public class SolverJobTasks {

    /** The work of one job, run on the solver thread. */
    @FunctionalInterface
    interface JobTask {
        Object execute(SolverJob job);
    }

    private final SolvePipeline pipeline;

    private final PlanningService planningService;

    private final SolverScoreTrace scoreTrace;

    private final JobStreamBroadcaster jobStream;

    private final ConfirmationPlanningRepository confirmations;

    @Inject
    public SolverJobTasks(
            SolvePipeline pipeline,
            PlanningService planningService,
            SolverScoreTrace scoreTrace,
            JobStreamBroadcaster jobStream,
            ConfirmationPlanningRepository confirmations) {
        this.confirmations = confirmations;
        this.pipeline = pipeline;
        this.planningService = planningService;
        this.scoreTrace = scoreTrace;
        this.jobStream = jobStream;
    }

    /** A one-off solve of a problem that came in the request body — never replayable, the body is not stored. */
    JobTask solve(PlanningEvenement problem, SolveBudget budget, BooleanSupplier shutdownRequested) {
        return job -> resultatSolve(
                pipeline.execute(job.getEditionNom(), problem, budget, onSolverReady(job, null), shutdownRequested));
    }

    /** Rebuilds the work of a replayable job from its persisted intention. */
    JobTask replayable(
            JobType type,
            SolveBudget budget,
            ReplanificationScope scope,
            Reamorcage reamorcage,
            BooleanSupplier shutdownRequested) {
        return switch (type) {
            case SOLVE ->
                solveFromReferenceData(budget, reamorcage == null ? Reamorcage.AUTO : reamorcage, shutdownRequested);
            case SOLVE_INCREMENTAL -> incremental(budget, scope, shutdownRequested);
        };
    }

    private JobTask solveFromReferenceData(
            SolveBudget budget, Reamorcage reamorcage, BooleanSupplier shutdownRequested) {
        return job -> {
            SolvePipeline.Resolution<ProblemBuilder.ProblemeReamorce> resolution = pipeline.execute(
                    job.getEditionNom(),
                    () -> planningService.buildFromReferenceData(reamorcage),
                    ProblemBuilder.ProblemeReamorce::planning,
                    budget,
                    onSolverReady(job, job.isRemote() ? shutdownRequested : null),
                    shutdownRequested);
            ProblemBuilder.ProblemeReamorce probleme = resolution.probleme();
            return new ResultatSolve(
                    resolution.diagnostic(),
                    resolution.previousPlan(),
                    new ReamorcageEffectue(
                            probleme.reamorcage(),
                            probleme.postesReamorces(),
                            probleme.postesLiberes(),
                            probleme.postesPasses(),
                            probleme.postesPassesVides()),
                    resolution.impactPublication(),
                    resolution.impactValidations(),
                    resolution.interruption());
        };
    }

    private JobTask incremental(SolveBudget budget, ReplanificationScope scope, BooleanSupplier shutdownRequested) {
        return job -> {
            // Read with the problem, in the edition the pipeline entered.
            AtomicReference<Set<String>> confirmed = new AtomicReference<>(Set.of());
            SolvePipeline.Resolution<ProblemBuilder.ProblemeIncremental> resolution = pipeline.execute(
                    job.getEditionNom(),
                    () -> {
                        confirmed.set(confirmations.byAnimateur().values().stream()
                                .filter(each -> each.statut() == StatutConfirmation.CONFIRME)
                                .map(ConfirmationPlanningRepository.Confirmation::animateurId)
                                .collect(Collectors.toSet()));
                        return planningService.buildIncrementalFromReferenceData(
                                scope, scope != null && scope.keepConfirmed() ? confirmed.get() : Set.of());
                    },
                    ProblemBuilder.ProblemeIncremental::planning,
                    budget,
                    // Always here: its minute of budget is what a machine takes to start.
                    onSolverReady(job, null),
                    shutdownRequested);
            ProblemBuilder.ProblemeIncremental probleme = resolution.probleme();
            return new ResultatSolveIncremental(
                    resolution.diagnostic(),
                    probleme.statistiques(),
                    ReplanificationDiff.compute(probleme.affectationsPrecedentes(), resolution.planning()),
                    ReplanificationDiff.moved(
                            confirmed.get(), probleme.affectationsPrecedentes(), resolution.planning()),
                    resolution.previousPlan(),
                    resolution.impactPublication(),
                    resolution.impactValidations(),
                    resolution.interruption());
        };
    }

    private static ResultatSolve resultatSolve(SolvePipeline.Resolution<?> resolution) {
        return new ResultatSolve(
                resolution.diagnostic(),
                resolution.previousPlan(),
                null,
                resolution.impactPublication(),
                resolution.impactValidations(),
                resolution.interruption());
    }

    /**
     * @param remoteShutdown whether the server is going down, for a job whose
     *                       search runs on a worker; {@code null} for one that
     *                       solves here
     */
    private SolveListener onSolverReady(SolverJob job, BooleanSupplier remoteShutdown) {
        return new SolveListener() {
            @Override
            public void startingScore(HardMediumSoftScore score) {
                if (score.isFeasible()) {
                    markFeasible(job);
                }
            }

            @Override
            public void accept(Solver<PlanningEvenement> solver) {
                handOver(job, solver);
            }

            @Override
            public RemoteTicket remote() {
                return remoteShutdown == null
                        ? null
                        : new RemoteTicket(job.getId(), remoteShutdown, stage -> {
                            job.setRemoteStage(stage);
                            jobStream.publish();
                        });
            }
        };
    }

    /**
     * Records the first feasible plan of {@code job}, on the job's own clock,
     * and announces it at once rather than at the next poll.
     */
    private void markFeasible(SolverJob job) {
        if (job.getStartedAt() != null
                && job.markFeasible(
                        Duration.between(job.getStartedAt(), Instant.now()).toSeconds())) {
            jobStream.publish();
        }
    }

    private void handOver(SolverJob job, Solver<PlanningEvenement> solver) {
        // Holding it first: attachSolver honours a cancel that arrived
        // while the problem was being built, by terminating the solver
        // before it ever starts.
        job.attachSolver(solver);
        // Timefold clears a stop requested before solve() started — a
        // cancel that raced the hand-over. Asked again at each new best, the
        // job's own flag, which nothing clears, has the last word.
        solver.addEventListener(event -> {
            if (job.isStopRequested() && !solver.isTerminateEarly()) {
                solver.terminateEarly();
            }
            // The first feasible best plan is the moment the organiser is
            // told the plan is usable.
            if (event.isNewBestSolutionInitialized()
                    && event.getNewBestScore() != null
                    && event.getNewBestScore().isFeasible()) {
                markFeasible(job);
            }
        });
        if (job.isCancelRequested()) {
            // And then there is nothing to follow. Starting a trace anyway
            // would clear the previous run's curve and replace it with an
            // empty one — the screen would announce "no solution yet" for a
            // solve that finished minutes ago.
            return;
        }
        scoreTrace.follow(job.getId(), job.getEditionId(), solver);
    }
}
