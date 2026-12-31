package dev.sylvain.planning.service.solve;

import ai.timefold.solver.core.api.solver.Solver;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.EditionContext;
import dev.sylvain.planning.service.analyse.PlanningDiagnosticService;
import dev.sylvain.planning.service.edition.EditionRepository;
import dev.sylvain.planning.service.journal.JournalActionService;
import dev.sylvain.planning.service.referentiel.RefusedWhileFrozen;
import dev.sylvain.planning.service.solve.SolverJobRepository.LigneJob;
import dev.sylvain.planning.solver.batch.RuleBatchFailure;
import io.quarkus.runtime.StartupEvent;
import io.sentry.Sentry;
import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

/**
 * Runs long solver calls (solve / analyze) outside of the HTTP request thread.
 *
 * <p>A solve can take several minutes; blocking the browser for that long is
 * not acceptable. Callers submit a job, get an id back immediately, and poll
 * {@code /api/jobs/{id}} until the job is finished. Every completed solve is
 * persisted by {@link PlanningPersistenceService}.</p>
 *
 * <p>A job can also be <b>queued</b> instead of refused when the solver is
 * busy (the "Planifier" buttons): it starts by itself as soon as the running
 * one finishes, so preparing another edition no longer means waiting in front
 * of the screen for a solve to end. The queue is FIFO, and a queued job builds
 * its problem only when it actually starts — the referential it reads is the
 * one in place at that moment, not the one of the click.</p>
 *
 * <p><b>The queue lives in memory only</b> (ADR 0110): a restart loses the jobs
 * still waiting, and says so. Every status transition <em>from the moment a
 * job holds the solver</em> is mirrored into {@code solver_job} through
 * {@link SolverJobRepository}, so the history survives; a {@link
 * JobStatus#QUEUED} job is never written. {@link #restaurer()} replays
 * nothing at startup: a row left {@code QUEUED} (a 3.x queue, or a crash that
 * the in-memory design cannot see) and a row that <b>was</b> holding the
 * solver both come back as {@link JobStatus#INTERROMPU} with a message that
 * says the work was lost, rather than as a ghost {@code RUNNING} that would
 * hold the lock forever. The one exception is a full solve still running on a
 * worker (ADR 0086), which is followed again.</p>
 *
 * <p>The "a solver run is in progress" state lives here, not in the browser:
 * only one solve or analyze may run at a time for the whole server, so any
 * client (other browser, private window) sees the same lock and the same
 * elapsed time through {@code GET /api/jobs/active}. That lock stays
 * <b>global</b> now that the referential is partitioned into groups: a lock per
 * group would put two Timefold solvers on the same JVM at once, which the
 * current memory sizing does not anticipate. Each job does record the group it
 * was submitted for, and writes its result there.</p>
 */
@ApplicationScoped
public class SolverJobService {

    private static final Logger LOG = Logger.getLogger(SolverJobService.class);

    /** Completed jobs are dropped from the registry after this delay. */
    private static final Duration COMPLETED_JOB_RETENTION = Duration.ofHours(1);

    public enum JobType {
        SOLVE,
        /** Incremental re-solve (issue #86) — its own type so the UI can name it. */
        SOLVE_INCREMENTAL
    }

    public enum JobStatus {
        /** Handed to the worker pool, about to run: already holds the solver. */
        PENDING,
        /**
         * Was holding the solver when the server stopped. A terminal state, on
         * purpose: nothing will ever finish it, so it must not keep the solver
         * lock. Two ways in. After a full restart, what it had computed is
         * gone with the JVM. When the container stopped under it — a graceful
         * shutdown, a live reload — the run was cut short and its best plan so
         * far kept only if it beat the persisted one; the {@code error}
         * message says which.
         */
        INTERROMPU,
        /** Waiting for the running job to finish; does not hold the solver yet. */
        QUEUED,
        RUNNING,
        COMPLETED,
        FAILED,
        CANCELLED
    }

    private final SolverJobTasks tasks;

    private final EditionContext editionContext;

    private final EditionRepository editionRepository;

    private final SolverJobPersistence persistence;

    /**
     * Announces every transition below to the open {@code /api/jobs/stream}
     * connections. Called at the <em>end</em> of a state change, never inside
     * one: a subscriber reads this service back to build its snapshot, and a
     * hand-over must look atomic from outside — see {@link #finishAndChain}.
     */
    private final JobStreamBroadcaster jobStream;

    /**
     * Records the score curve of the running solve (issue #304). Fed by the
     * listener {@code SolverJobTasks#onSolverReady} registers, read back by
     * {@code GET /api/jobs/score} and by the {@code score} events of
     * {@code /api/jobs/stream}.
     */
    private final SolverScoreTrace scoreTrace;

    /** Operating metrics — durations, outcomes, the queue (site/src/docs/installer/observabilite.md). */
    private final SolverMetrics metrics;

    /**
     * Whether the jobs a previous run left unfinished are settled at startup
     * ({@link #restaurer}). On by default, switched off under {@code %test},
     * where a job left on a worker by a previous run would be followed again
     * as the next test boots.
     */
    private final boolean replayAtStartup;

    /** Turns a launch's requested duration and the edition's settings into the job's budget. */
    private final SolveBudgetPolicy budgetPolicy;

    /** Told when a job takes the solver, so a staffing check holding the cores gives way. */
    private final Event<SolveStarting> solveStarting;

    /** The operator's hourly quota and queue cap, checked at submission only — never on a replay. */
    private final SolverQuota quota;

    /** Where a solve runs when not here, and what a restart finds of one left on a worker. */
    private final RemoteSolves remoteSolves;

    /** Who is calling, as an account id — the same identity the action journal records. */
    private final JournalActionService journal;

    @Inject
    public SolverJobService(
            SolverJobTasks tasks,
            EditionContext editionContext,
            EditionRepository editionRepository,
            SolverJobPersistence persistence,
            JobStreamBroadcaster jobStream,
            SolverScoreTrace scoreTrace,
            SolverMetrics metrics,
            SolveBudgetPolicy budgetPolicy,
            Event<SolveStarting> solveStarting,
            SolverQuota quota,
            RemoteSolves remoteSolves,
            JournalActionService journal,
            @ConfigProperty(name = "planning.jobs.reprise-au-demarrage", defaultValue = "true")
                    boolean replayAtStartup) {
        this.journal = journal;
        this.remoteSolves = remoteSolves;
        this.solveStarting = solveStarting;
        this.quota = quota;
        this.budgetPolicy = budgetPolicy;
        this.tasks = tasks;
        this.editionContext = editionContext;
        this.editionRepository = editionRepository;
        this.persistence = persistence;
        this.jobStream = jobStream;
        this.scoreTrace = scoreTrace;
        this.metrics = metrics;
        this.replayAtStartup = replayAtStartup;
    }

    private final Map<String, SolverJob> jobs = new ConcurrentHashMap<>();
    /** FIFO of jobs waiting for the solver. Guarded by this service's monitor. */
    private final Deque<QueuedTask> file = new ArrayDeque<>();

    private final ExecutorService executor = Executors.newFixedThreadPool(2, new SolverThreadFactory());
    /**
     * Raised by {@link #shutdown()} and never lowered: from then on a run that
     * returns was cut short by the server, not by its budget. Read by the
     * pipeline after the solver hands back, and by {@link #finishAndChain}.
     */
    private volatile boolean shutdownRequested;

    /** A queued job and the work it will run once the solver frees up. */
    private record QueuedTask(SolverJob job, SolverJobTasks.JobTask task) {}

    /**
     * Solves, then always analyzes the result in the same job — the two are
     * never split across a client-visible gap, so the score analysis reaches
     * the caller even if the browser reloads, closes, or never asks again. The
     * solved planning itself is persisted but not returned as part of the job
     * result: it is fetched from {@code /api/planning/persisted} by whichever
     * dedicated screen needs it, so the (possibly huge) job-polling payload
     * stays limited to the diagnostic.
     *
     * <p>Refused at submission while any family of the referential is frozen,
     * for the reason {@link SolvePipeline#execute(PlanningEvenement, Long)}
     * gives: the problem is the caller's, and its landing would overwrite
     * what the freeze protects.</p>
     */
    @RefusedWhileFrozen
    public SolverJob submitSolve(PlanningEvenement problem, Long secondsLimit) {
        // Not replayable: the problem came in the request body, which is not
        // stored. Never queued either, so a restart can only ever find it in a
        // terminal state or interrupted.
        SolveBudget budget = budgetPolicy.forSolve(secondsLimit);
        return submit(
                JobType.SOLVE, budget, false, null, false, tasks.solve(problem, budget, this::isShutdownRequested));
    }

    /**
     * Result of a full solve: the usual diagnostic, plus the plan it replaced
     * (issue #274) — a solve that announces only its own score lets an
     * operator walk away with a worse planning than the one they had, without
     * ever being told.
     *
     * @param interruption set when the server stopped under the run, and says
     *                     whether its partial plan was kept; {@code null} for
     *                     a solve that finished
     */
    public record ResultatSolve(
            PlanningDiagnosticService.PlanningDiagnostic diagnostic,
            PreviousPlan previousPlan,
            ReamorcageEffectue reamorcage,
            SolvePipeline.ImpactPublication impactPublication,
            SolvePipeline.ImpactValidations impactValidations,
            SolvePipeline.Interruption interruption) {}

    /**
     * Where a full solve actually started from (issue #174), for the
     * recap: « réamorcé (N postes) » or « de zéro ». {@code mode} is never
     * {@link Reamorcage#AUTO} — the request was resolved into what was done.
     *
     * @param postesLiberes seats the persisted plan staffed but that had to
     *                      start empty (animateur gone, or since unavailable)
     * @param postesPasses  seats of timeslots already started, re-seeded from
     *                      the persisted plan and pinned whatever the mode
     *                      (ADR 0044); 0 when the freeze is off or the event
     *                      is still ahead
     * @param postesPassesVides among them, the seats holding nobody: shown
     *                      as a warning on the recap, never charged
     */
    public record ReamorcageEffectue(
            Reamorcage mode, int postes, int postesLiberes, int postesPasses, int postesPassesVides) {}

    /**
     * Full solve whose problem is built <b>inside the job</b>, from the
     * reference data of the job's edition. Deferring the build is what makes
     * queueing meaningful: a job planned while another one runs must solve the
     * edition as it stands when its turn comes, not as it stood at the click —
     * the whole point being to keep preparing that edition meanwhile.
     *
     * @param enFile when the solver is busy, wait for it instead of being refused
     */
    public SolverJob submitSolveFromReferenceData(Long secondsLimit, boolean enFile) {
        return submitSolveFromReferenceData(secondsLimit, enFile, Reamorcage.AUTO);
    }

    /**
     * Same, saying where to start from (issue #174). {@link Reamorcage#AUTO}
     * re-seeds from the persisted plan when there is one — the default of
     * every entry point, screen, API and MCP alike, because starting cold is
     * what silently loses the plan already reached. The choice is persisted
     * with the job: a queued solve replayed after a restart starts the way it
     * was asked to.
     */
    public SolverJob submitSolveFromReferenceData(Long secondsLimit, boolean enFile, Reamorcage reamorcage) {
        return submitSolveFromReferenceData(secondsLimit, enFile, reamorcage, null);
    }

    /**
     * Same, saying where the search runs (ADR 0086): {@code true} on the
     * instance's worker, {@code false} here, {@code null} wherever the
     * instance defaults to. Refused when a worker is asked for and none is
     * configured.
     */
    public SolverJob submitSolveFromReferenceData(
            Long secondsLimit, boolean enFile, Reamorcage reamorcage, Boolean remote) {
        boolean onWorker = remoteSolves.resolvePlace(remote);
        SolveBudget budget = budgetPolicy.forSolve(secondsLimit);
        Reamorcage depart = reamorcage == null ? Reamorcage.AUTO : reamorcage;
        return submit(
                JobType.SOLVE,
                budget,
                enFile,
                null,
                depart,
                true,
                onWorker,
                tasks.replayable(JobType.SOLVE, budget, null, depart, this::isShutdownRequested));
    }

    /**
     * Result of an incremental re-solve (issue #86): the usual diagnostic, plus
     * how much of the problem was frozen and exactly which stand × créneau
     * crews changed — replanning partially is only worth it if one can say who
     * is impacted.
     *
     * @param confirmedMoved ids of the animateurs who had confirmed their
     *                       planning and whose seats changed all the same
     */
    public record ResultatSolveIncremental(
            PlanningDiagnosticService.PlanningDiagnostic diagnostic,
            ProblemBuilder.StatistiquesIncremental statistiques,
            List<ReplanificationDiff.ChangementAffectation> changements,
            List<String> confirmedMoved,
            PreviousPlan previousPlan,
            SolvePipeline.ImpactPublication impactPublication,
            SolvePipeline.ImpactValidations impactValidations,
            SolvePipeline.Interruption interruption) {}

    /**
     * Incremental re-solve (issue #86): starts from the persisted plan, pins
     * everything a late change did not invalidate and {@code scope} does
     * not re-open (see
     * {@link PlanningService#buildIncrementalFromReferenceData}), and
     * re-fills only the rest — which is why a far shorter budget than a full
     * solve is enough: {@link SolveBudgetPolicy#forIncremental} keeps its own
     * duration, under the same ceiling and with the edition's plateau.
     *
     * <p>The problem is built <b>inside</b> the job, on the job's edition,
     * because it reads the persisted plan: building it on the request thread
     * would race with the previous job's persistence.</p>
     */
    public SolverJob submitSolveIncremental(Long secondsLimitDemande, ReplanificationScope scope, boolean enFile) {
        SolveBudget budget = budgetPolicy.forIncremental(secondsLimitDemande);
        return submitReplayable(JobType.SOLVE_INCREMENTAL, budget, scope, null, enFile);
    }

    /**
     * Submits a job that knows how to rebuild its own problem. These are the
     * only ones that may be queued — and therefore the only ones a restart can
     * replay, which is the same property seen from the other end: what makes a
     * job queueable (it builds its problem when it starts, from the referential
     * of that moment) is exactly what makes it replayable.
     *
     * <p>Routing both cases through {@link SolverJobTasks#replayable} is deliberate: a
     * job restored at startup then runs the very same code as the click that
     * originally queued it, instead of a second implementation free to
     * drift.</p>
     */
    private SolverJob submitReplayable(
            JobType type, SolveBudget budget, ReplanificationScope scope, Reamorcage reamorcage, boolean enFile) {
        return submit(
                type,
                budget,
                enFile,
                scope,
                reamorcage,
                true,
                tasks.replayable(type, budget, scope, reamorcage, this::isShutdownRequested));
    }

    /**
     * Registers the job and either hands it to the worker pool or queues it.
     * Synchronized so two simultaneous requests cannot both pass the "no
     * active job" check — the same monitor {@link #finishAndChain} holds
     * while it promotes the next queued job, so there is no window in which
     * the solver looks free while a hand-over is under way.
     *
     * <p>Every submission — the screen, the API, MCP — passes the operator's
     * guard here ({@link SolverQuota}): the queue cap when the job would wait,
     * then the hourly quota.</p>
     */
    private synchronized SolverJob submit(
            JobType type,
            SolveBudget budget,
            boolean enFile,
            ReplanificationScope scope,
            boolean rejouable,
            SolverJobTasks.JobTask task) {
        return submit(type, budget, enFile, scope, null, rejouable, task);
    }

    private synchronized SolverJob submit(
            JobType type,
            SolveBudget budget,
            boolean enFile,
            ReplanificationScope scope,
            Reamorcage reamorcage,
            boolean rejouable,
            SolverJobTasks.JobTask task) {
        return submit(type, budget, enFile, scope, reamorcage, rejouable, false, task);
    }

    @SuppressWarnings("java:S107") // what a job is: each parameter is one of its persisted fields
    private synchronized SolverJob submit(
            JobType type,
            SolveBudget budget,
            boolean enFile,
            ReplanificationScope scope,
            Reamorcage reamorcage,
            boolean rejouable,
            boolean remote,
            SolverJobTasks.JobTask task) {
        purgeExpiredJobs();
        Optional<SolverJob> actif = findActive();
        if (actif.isPresent() && !enFile) {
            throw new SolverBusyException(actif.get(), SolverBusyException.Refus.LANCEMENT);
        }
        // Captured here, on the request thread: the worker has no request of
        // its own to read the X-Edition-Id header from, and the job must keep
        // writing to the edition it was launched for even if the browser has
        // switched to another one in the meantime.
        String editionId = editionContext.editionIdCourant();
        if (actif.isPresent()) {
            refuseDuplicate(type, editionId);
            quota.checkQueue(file.size());
        }
        // Last, under the monitor: a launch refused above consumes nothing,
        // and two simultaneous requests cannot both take the last run of the
        // hour. Only a public instance counts (ADR 0110).
        quota.consume();
        SolverJob job = new SolverJob(type, budget, editionId, nomEdition(editionId), scope, reamorcage, rejouable);
        // On the request thread, like the edition: the worker has nobody to ask.
        job.lancePar = journal.nomAdmin();
        job.remote = remote;
        jobs.put(job.getId(), job);
        if (actif.isPresent()) {
            job.markQueued();
            // Not written: the queue is in memory only (ADR 0110).
            file.addLast(new QueuedTask(job, task));
        } else {
            // Written before the hand-over, never after: the worker may have
            // reached RUNNING (and written that) by the time this method
            // resumes, and a late PENDING row would overwrite it.
            persistence.store(job);
            executor.submit(() -> run(job, task));
        }
        jobStream.publish();
        return job;
    }

    /**
     * Refuses a second job of the same kind on the same edition <b>already in
     * the queue</b>. This is the double-click guard: two identical planned runs
     * would solve the same edition twice in a row, the second discarding the
     * first one's result.
     *
     * <p>Deliberately blind to the <em>running</em> job: planning a fresh solve
     * of the edition currently being solved is a legitimate — and expected —
     * move. The run under way started before the last corrections and cannot
     * account for them; queueing another is precisely how one says "redo it
     * with what I just fixed". Two different kinds are likewise allowed:
     * chaining a full solve and an incremental replanning is a real sequence.</p>
     */
    private void refuseDuplicate(JobType type, String editionId) {
        file.stream()
                .map(QueuedTask::job)
                .filter(job -> job.getType() == type && job.getEditionId().equals(editionId))
                .findFirst()
                .ifPresent(dejaPlanifie -> {
                    throw new SolverBusyException(dejaPlanifie, SolverBusyException.Refus.DEJA_EN_FILE);
                });
    }

    /**
     * Binds the queue and the solver lock to their gauges at startup, so a
     * scrape before the first solve already reads them — a solve found again
     * on its worker at startup included.
     */
    void bindMetrics(@Observes StartupEvent startup) {
        metrics.bind(() -> fileAttente().size(), () -> findActive().isPresent());
    }

    /** The jobs waiting for the solver, in the order they will run. */
    public synchronized List<SolverJob> fileAttente() {
        return file.stream().map(QueuedTask::job).toList();
    }

    /**
     * Human-readable name of the edition a job is submitted for, resolved once
     * at submit time — the UI shows it wherever the job is reported, so an
     * operator who switched editions still knows which one the solver writes
     * to. Falls back to the id if the edition vanishes mid-lookup.
     */
    private String nomEdition(String editionId) {
        return editionRepository.nameOf(editionId);
    }

    private void run(SolverJob job, SolverJobTasks.JobTask task) {
        if (job.getStatus() == JobStatus.CANCELLED) {
            // Cancelled between promotion and start: the solver is free, so the
            // queue must still move on rather than stall behind a dead job.
            chain();
            return;
        }
        job.markRunning();
        persistence.store(job);
        jobStream.publish();
        try {
            solveStarting.fire(new SolveStarting(job.getId()));
        } catch (RuntimeException e) {
            // A listener that fails must not cost the solve it was told about.
            LOG.warnf(e, "A listener of the start of job %s failed", job.getId());
        }
        Object result = null;
        Exception failure = null;
        try {
            result = editionContext.executeIn(job.getEditionId(), () -> task.execute(job));
        } catch (Exception e) {
            failure = e;
        } catch (Error e) {
            // An Error (a stack overflow, a class a jar could not link) ends the job too: escaping
            // here, into a Future nobody reads, it would leave the job running and the queue held.
            // Thrown again for form only: run() is submitted to the executor, so the Error ends in
            // that same unread Future, and the log is the one place it is heard. finishAndChain logs
            // it with the job, except for a job stopped by hand, which it closes in silence.
            if (job.isCancelRequested()) {
                LOG.errorf(e, "Solver job %s, stopped by hand, died on an error", job.getId());
            }
            finishAndChain(
                    job,
                    null,
                    new IllegalStateException(
                            "Le calcul s'est arrêté sur une erreur de la machine virtuelle ("
                                    + e.getClass().getSimpleName() + ").",
                            e));
            throw e;
        }
        finishAndChain(job, result, failure);
    }

    /**
     * Reports a solve that died to the error tracker, and to the log.
     *
     * <p>Nothing else does. The request that started the solve was accepted
     * long before — {@code 202}, then the screen polls the job — so the
     * failure never passes through {@code GlobalExceptionMapper} and never
     * reaches Sentry: the one class of failure the operator sees and we never
     * do. Here the exception is still in hand, with its stack, and every entry
     * point goes through this method — the screen, the API, MCP and the queue
     * replayed after a restart.</p>
     *
     * <p>Best-effort, and last: a tracker that is down, or absent (no
     * {@code SENTRY_DSN}, where every call is a no-op), must not turn a
     * reported failure into a lost one.</p>
     */
    private static void reportFailure(SolverJob job, Exception failure) {
        LOG.errorf(failure, "Solver job %s (%s, edition %s) failed", job.getId(), job.getType(), job.getEditionId());
        try {
            Sentry.captureException(failure, scope -> {
                scope.setTag("job.type", job.getType().name());
                scope.setTag("job.id", job.getId());
                scope.setTag("edition", job.getEditionId());
                scope.setTag("solve.perimetre", job.getPerimetre() == null ? "complet" : "incremental");
            });
        } catch (RuntimeException e) {
            LOG.warn("The solver failure could not be reported to the error tracker", e);
        }
    }

    /**
     * Records the job's outcome and starts the next queued one, both under the
     * service monitor. Atomic on purpose: between "this job is finished" and
     * "the next one holds the solver" there must be no instant where a
     * concurrent {@link #submit} sees an idle solver — it would start a second
     * run alongside the one being promoted.
     */
    private synchronized void finishAndChain(SolverJob job, Object result, Exception failure) {
        // Closes the score curve before anything else, so the screen stops it
        // on the run's real final score — whether it completed, failed, or was
        // stopped by hand.
        scoreTrace.finish(job.getId());
        if (failure instanceof RemoteSolver.Detached) {
            // The worker goes on solving and the job is not over: its line
            // stays RUNNING, which is what restaurer() follows it again from.
            LOG.infof("Solver job %s left solving on its worker; the next start follows it again", job.getId());
            return;
        }
        SolvePipeline.Interruption interruption = interruptionOf(result);
        boolean refused = false;
        if (failure != null) {
            if (job.isCancelRequested()) {
                job.markCancelled(null);
            } else if (shutdownRequested) {
                // Died while the server was going down — a pool already
                // closed, a bean already gone. Not a bug to report: the run
                // is lost, the persisted plan stands.
                LOG.warnf(failure, "Solver job %s was stopped by the server shutdown and its run is lost", job.getId());
                job.markInterrompu(SHUTDOWN_RUN_LOST, null);
            } else if (RuleBatchFailure.in(failure).orElse(null) instanceof RuleBatchFailure rule) {
                // A rule of a batch that throws or answers out of range (ADR 0152): the operator's
                // to fix — the jar, or the rule switched off — and the job says it in the rule's
                // sentence, whatever wrapped it on the way. Not a bug of the application. Before the
                // worker's failures: a rule failing on the worker is the same refusal (RemoteSolver.failure).
                job.markFailed(rule);
                refused = true;
                LOG.warnf(
                        "Solver job %s (%s, edition %s) refused by a rule batch: %s",
                        job.getId(), job.getType(), job.getEditionId(), rule.getMessage());
            } else if (failure instanceof RemoteSolver.Failed) {
                // A machine that did not come up, a worker lost, a plan
                // refused on its way back (ADR 0086): an operating failure the
                // operator reads on the job, not a bug to page anyone for.
                job.markFailed(failure);
                metrics.failed(job);
                LOG.warnf(
                        "Solver job %s (%s, edition %s) failed on its worker: %s",
                        job.getId(), job.getType(), job.getEditionId(), failure.getMessage());
            } else if (failure instanceof BusinessError) {
                // A refusal from the domain — nothing left to plan, every
                // seat already past (ADR 0044) — is the job's answer, not a
                // bug: the operator reads it on the job, and nobody is paged
                // for it.
                job.markFailed(failure);
                refused = true;
                LOG.infof(
                        "Solver job %s (%s, edition %s) refused: %s",
                        job.getId(), job.getType(), job.getEditionId(), failure.getMessage());
            } else {
                job.markFailed(failure);
                reportFailure(job, failure);
                metrics.failed(job);
            }
        } else if (job.isCancelRequested()) {
            job.markCancelled(result);
        } else if (interruption != null) {
            // Never COMPLETED: a run the server cut short would otherwise be
            // indistinguishable from one that spent its budget.
            job.markInterrompu(describe(interruption), result);
        } else {
            job.markCompleted(result);
        }
        metrics.finished(job, refused);
        persistence.store(job);
        startNext();
        // After startNext, not before: between "finished" and "the next one
        // holds the solver" there is an instant where the solver looks idle,
        // and publishing it would make every screen blink through a state that
        // never really existed.
        jobStream.publish();
    }

    private static final String SHUTDOWN_RUN_LOST =
            "Interrompue par l'arrêt du serveur : le calcul en cours a été perdu.";

    private static SolvePipeline.Interruption interruptionOf(Object result) {
        return switch (result) {
            case ResultatSolve solve -> solve.interruption();
            case ResultatSolveIncremental solve -> solve.interruption();
            case null, default -> null;
        };
    }

    /** What the operator reads on a job the server stopped under: what became of its plan. */
    private static String describe(SolvePipeline.Interruption interruption) {
        if (interruption.partialPlanKept()) {
            return interruption.persistedScore() == null
                    ? "Interrompue par l'arrêt du serveur : le meilleur plan trouvé (" + interruption.partialScore()
                            + ") a été enregistré, aucun plan ne l'était avant."
                    : "Interrompue par l'arrêt du serveur : le meilleur plan trouvé (" + interruption.partialScore()
                            + ") remplace le plan enregistré (" + interruption.persistedScore() + "), qu'il améliore.";
        }
        return "Interrompue par l'arrêt du serveur : le plan enregistré (" + interruption.persistedScore()
                + ") est conservé, le calcul partiel (" + interruption.partialScore() + ") ne l'améliorait pas.";
    }

    private boolean isShutdownRequested() {
        return shutdownRequested;
    }

    private synchronized void chain() {
        startNext();
        jobStream.publish();
    }

    /**
     * Promotes the first queued job that is still wanted. Marking it PENDING
     * before releasing the monitor is what makes it visible to
     * {@link #findActive()} — and therefore what keeps the solver lock held
     * across the hand-over. Must be called while holding the monitor.
     */
    private void startNext() {
        if (shutdownRequested) {
            // The server is going down: promoting a queued job would start a
            // fresh solve the shutdown then has to interrupt. The queue is in
            // memory only: shutdown() says what is lost.
            return;
        }
        QueuedTask suivante;
        while ((suivante = file.pollFirst()) != null) {
            if (suivante.job().getStatus() == JobStatus.CANCELLED) {
                continue;
            }
            suivante.job().markPending();
            persistence.store(suivante.job());
            QueuedTask aLancer = suivante;
            executor.submit(() -> run(aLancer.job(), aLancer.task()));
            return;
        }
    }

    public Optional<SolverJob> find(String jobId) {
        return Optional.ofNullable(jobs.get(jobId));
    }

    /**
     * The job currently holding the solver, if any. Shared by every client so
     * the "solver busy" state does not depend on browser-local storage.
     *
     * <p>A {@link JobStatus#QUEUED} job is deliberately <b>not</b> active: it
     * holds nothing yet, and reporting it as active would freeze data entry on
     * its edition — precisely the edition the operator queued it to keep
     * preparing.</p>
     */
    public Optional<SolverJob> findActive() {
        return jobs.values().stream()
                .filter(job -> job.getStatus() == JobStatus.PENDING || job.getStatus() == JobStatus.RUNNING)
                .min(Comparator.comparing(SolverJob::getSubmittedAt));
    }

    /**
     * Refuses the caller when a solve holds the solver <b>for the current
     * edition</b> — used by the referential deletes, which that solve would
     * otherwise undo.
     *
     * <p>{@link SolvePipeline#execute} builds its problem from the referential,
     * then persists the result; {@code PlanningPersistenceService.persist}
     * re-upserts the stands and animateurs that result names. So deleting one
     * <em>while</em> a solve is in flight lets the solve put it back, seats and
     * all, minutes after the operator watched it disappear. For an animateur
     * that is personal data returning on its own, on a base that holds
     * minors — so the delete is refused rather than silently reverted.</p>
     *
     * <p><b>Scoped to the job's own edition</b>, not to the solver as a whole.
     * A job runs inside {@code editionContext.executeIn(job.getEditionId(), …)},
     * so its landing persist writes to that edition and no other: a solve on the
     * fallback variant cannot resurrect anything in the edition being prepared
     * next door. Refusing there anyway would break the promise the queue exists
     * to keep — preparing the next edition without waiting in front of the
     * screen. Compared on the <em>job's</em> edition rather than on whoever
     * submitted it, so a run launched on A stays blocking for A even once the
     * operator's tab has moved to B. Same comparison {@link #refuseDuplicate}
     * already makes.</p>
     *
     * <p>Scoped to {@link #findActive}, hence to PENDING and RUNNING only: a
     * QUEUED job has not built its problem yet and will read the referential as
     * it stands when its turn comes, deletion included. Blocking on it would
     * freeze data entry on the very edition it was queued to keep preparing,
     * which is the trade-off {@link #findActive} already documents. Filtering
     * its single result is enough because the solver lock is global and
     * sequential (decision 0008): at most one job is ever PENDING or RUNNING.</p>
     *
     * <p>{@code synchronized} on the same monitor as {@link #submit}, so a job
     * cannot take the solver while this check is being made.</p>
     */
    public synchronized void refuseIfSolving() {
        // No purge here, deliberately: this only looks at PENDING and RUNNING,
        // which are never purgeable, so purging would be a DELETE and a monitor
        // hold per call — 200 of them behind a 200-row bulk delete, serialising
        // the referential screen against job submission for nothing.
        activeJobForCurrentEdition().ifPresent(job -> {
            throw new SolverBusyException(job, SolverBusyException.Refus.SAISIE);
        });
    }

    /**
     * The job holding the solver <b>for the current edition</b> — RUNNING or
     * PENDING, never QUEUED — read without
     * refusing anything — the half of {@link #refuseIfSolving} a write that is
     * accepted during a solve needs, to say in its answer that the running
     * solve will not see it (the {@code RESOLUTION_EN_COURS} warning of the MCP
     * tools).
     *
     * <p>Same scope as the guard, on purpose: a job of another edition holds
     * nothing here, and a {@link JobStatus#QUEUED} one has not read the
     * referential yet — it will read it, write included, when its turn comes
     * (see {@link #findActive}).</p>
     */
    public Optional<SolverJob> activeJobForCurrentEdition() {
        String editionId = editionContext.editionIdCourant();
        return findActive().filter(job -> job.getEditionId().equals(editionId));
    }

    /**
     * The first job of {@code editionId} not finished yet — queued, about to
     * run or running —, whatever the edition the caller works in. What refuses
     * deleting that edition ({@code EditionService#delete}): a running job
     * would land its plan in an edition gone from under it, a queued one
     * would start in it.
     *
     * <p>Unlike {@link #findActive}, a {@link JobStatus#QUEUED} job counts:
     * it will read that edition when its turn comes. A solve found again on
     * its worker at startup ({@link #restaurer}) is in the same registry, so it
     * counts too.
     * Not a {@code refuseIfSolving}: the question is not whether a landing
     * would undo a write in the current edition, but whether a job still
     * needs the edition the caller names — which is never the current one,
     * since deleting it is refused first.</p>
     */
    public Optional<SolverJob> findUnfinishedJob(String editionId) {
        return jobs.values().stream()
                .filter(job -> !job.isFinished() && job.getEditionId().equals(editionId))
                .min(Comparator.comparing(SolverJob::getSubmittedAt));
    }

    /** Newest job first, so the UI can show a readable history. */
    public List<SolverJob> list() {
        return jobs.values().stream()
                .sorted(Comparator.comparing(SolverJob::getSubmittedAt).reversed())
                .toList();
    }

    /**
     * Forgets a finished job (or cancels one still queued). A running job is
     * refused: dropping it would release the server-side solver lock while the
     * solver keeps working. Use {@link #cancel} to stop a running job instead.
     */
    public synchronized boolean forget(String jobId) {
        SolverJob job = jobs.get(jobId);
        if (job == null) {
            return false;
        }
        if (job.getStatus() == JobStatus.QUEUED) {
            // Taking a job out of the queue: nothing ran, nothing to stop.
            file.removeIf(task -> task.job().getId().equals(jobId));
        } else if (job.getStatus() == JobStatus.PENDING) {
            job.markCancelledIfPending();
        } else if (!job.isFinished()) {
            throw new SolverBusyException(job, SolverBusyException.Refus.SUPPRESSION);
        }
        jobs.remove(jobId);
        persistence.forget(jobId);
        jobStream.publish();
        return true;
    }

    /**
     * Stops a solver job started by mistake: a queued job is cancelled outright,
     * a running one has its underlying Timefold {@link Solver} terminated early
     * (it returns the best solution found so far, which is then still persisted
     * and analyzed, same as a normal run reaching its time limit) so the job
     * transitions to {@link JobStatus#CANCELLED} rather than being killed. A
     * job that already finished is left untouched. Returns the job, or empty if
     * {@code jobId} is unknown.
     */
    public synchronized Optional<SolverJob> cancel(String jobId) {
        SolverJob job = jobs.get(jobId);
        if (job == null) {
            return Optional.empty();
        }
        if (!job.isFinished() && job.arretePar == null) {
            job.arretePar = journal.nomAdmin();
            job.arreteLe = Instant.now();
        }
        if (job.getStatus() == JobStatus.QUEUED) {
            job.markCancelledIfPending();
            file.removeIf(task -> task.job().getId().equals(jobId));
        } else if (job.getStatus() == JobStatus.PENDING) {
            job.markCancelledIfPending();
        } else if (job.getStatus() == JobStatus.RUNNING) {
            job.requestCancel();
        }
        // A running job is only flagged here; its terminal state is written by
        // finishAndChain once the solver actually stops.
        persistence.store(job);
        jobStream.publish();
        return Optional.of(job);
    }

    private void purgeExpiredJobs() {
        Instant cutoff = Instant.now().minus(COMPLETED_JOB_RETENTION);
        jobs.values()
                .removeIf(job -> job.isFinished()
                        && job.getFinishedAt() != null
                        && job.getFinishedAt().isBefore(cutoff));
        persistence.purgeFinishedBefore(cutoff);
    }

    /**
     * Settles the jobs a previous run left unfinished when the server starts.
     * Failing here never prevents the application from booting: a ghost job is
     * a degraded start, a refused start is an outage.
     */
    void reprendreAuDemarrage(@Observes StartupEvent demarrage) {
        if (!replayAtStartup) {
            return;
        }
        try {
            restaurer();
        } catch (RuntimeException e) {
            LOG.error("Solver queue could not be restored; starting with an empty queue", e);
        }
    }

    /**
     * Rebuilds the in-memory registry from {@code solver_job}: nothing that was
     * queued comes back (the queue is in memory only, ADR 0110) — a queued or
     * <em>holding</em> job becomes {@link JobStatus#INTERROMPU} with the reason
     * said on it and in the log, except a full solve still running on a worker,
     * which is followed again — and finished jobs come back as history
     * (without their result payload, which is not stored — see
     * {@link SolverJobRepository}).
     *
     * <p>Package-private rather than private so a test can run it without
     * restarting a JVM.</p>
     *
     * @return how many jobs went back to the solver (followed on a worker)
     */
    synchronized int restaurer() {
        purgeExpiredJobs();
        int rejoues = 0;
        int perdus = 0;
        for (LigneJob ligne : persistence.list()) {
            if (jobs.containsKey(ligne.id())) {
                continue;
            }
            SolverJob job = new SolverJob(ligne);
            jobs.put(job.getId(), job);
            SolverJobTasks.JobTask resumed = leftOnAWorker(ligne) ? taskOrNothing(ligne) : null;
            if (resumed != null) {
                // Was solving on a worker when the application stopped (ADR
                // 0086): the worker never noticed. First in the queue, and
                // followed rather than sent again.
                job.remote = true;
                job.markPending();
                file.addFirst(new QueuedTask(job, resumed));
                rejoues++;
            } else if (!job.isFinished()) {
                // Was queued (the queue is not persisted any more, ADR 0110:
                // a row of a 3.x install) or holding the solver: nothing can
                // finish it now, and leaving it RUNNING would hold the lock
                // forever. Said, never lost in silence.
                if (ligne.statut() == JobStatus.QUEUED) {
                    perdus++;
                    job.markInterrompu(QUEUE_LOST, null);
                } else {
                    job.markInterrompu();
                }
                persistence.store(job);
            }
        }
        if (perdus > 0) {
            LOG.warnf("%d planned solver job(s) of the previous run were lost: the queue is in memory only", perdus);
        }
        if (rejoues > 0) {
            LOG.infof("%d solver job(s) found again on their worker", rejoues);
            startNext();
        }
        return rejoues;
    }

    private boolean leftOnAWorker(LigneJob ligne) {
        try {
            return (ligne.statut() == JobStatus.RUNNING || ligne.statut() == JobStatus.PENDING)
                    && ligne.rejouable()
                    && remoteSolves.configured()
                    && remoteSolves.hasPending(ligne.id());
        } catch (RuntimeException e) {
            LOG.warnf(
                    e, "Solver job %s: its remote solve could not be looked up; it comes back interrupted", ligne.id());
            return false;
        }
    }

    /**
     * The work of a row to replay, or {@code null} when it cannot be rebuilt —
     * a row hand-edited in the database, or a job type added later without an
     * entry in {@link SolverJobTasks#replayable}. Losing one job to a corrupt row is
     * acceptable; letting it sink the whole queue is not.
     */
    private SolverJobTasks.JobTask taskOrNothing(LigneJob ligne) {
        try {
            return tasks.replayable(
                    ligne.type(),
                    new SolveBudget(ligne.secondsLimit(), ligne.plateauSeconds()),
                    ligne.scope(),
                    ligne.reamorcage(),
                    this::isShutdownRequested);
        } catch (RuntimeException e) {
            LOG.warnf(e, "Solver job %s cannot be replayed; it comes back interrupted", ligne.id());
            return null;
        }
    }

    /**
     * The container going down — a graceful stop, or a live reload in dev.
     *
     * <p>The running solver is asked to stop and given a moment to hand back
     * its best solution and go through {@link #finishAndChain}, which reads
     * {@link #shutdownRequested} and ends the job {@code INTERROMPU} rather
     * than {@code COMPLETED}. The pool is not interrupted first: an
     * interrupted thread is refused by the connection pool, and the partial
     * plan may deserve to be written. Only what is still running once the
     * grace period is over gets interrupted, as a last resort; a job that
     * still did not end is found {@code RUNNING} at the next start and
     * marked by {@link #restaurer}.</p>
     */
    @PreDestroy
    void shutdown() {
        shutdownRequested = true;
        synchronized (this) {
            if (!file.isEmpty()) {
                LOG.warnf("The solver queue is in memory only: %d planned job(s) are lost with this stop", file.size());
            }
        }
        jobs.values().stream()
                .filter(job -> job.getStatus() == JobStatus.RUNNING)
                .forEach(SolverJob::stopSolver);
        executor.shutdown();
        try {
            if (!executor.awaitTermination(SHUTDOWN_GRACE, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException _) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    /**
     * How long a running solve gets to stop and write its outcome. Below the
     * ten seconds Docker allows a container before killing it, so a graceful
     * stop stays graceful.
     */
    private static final long SHUTDOWN_GRACE = 8;

    private static final String QUEUE_LOST = "Perdue au redémarrage du serveur : la file d'attente des calculs"
            + " n'est plus conservée, relancez le calcul.";

    /** Raised when a solve or analyze is requested while another one runs. */
    public static final class SolverBusyException extends RuntimeException {

        /** What was refused, so the 409 can say why in the words of that gesture. */
        public enum Refus {
            LANCEMENT,
            DEJA_EN_FILE,
            SAISIE,
            SUPPRESSION
        }

        private final transient SolverJob activeJob;

        private final Refus refus;

        SolverBusyException(SolverJob activeJob, Refus refus) {
            super("A solver job is already running (" + activeJob.getType() + ", id " + activeJob.getId() + ")");
            this.activeJob = activeJob;
            this.refus = refus;
        }

        public Refus getRefus() {
            return refus;
        }

        public SolverJob getActiveJob() {
            return activeJob;
        }
    }

    private static final class SolverThreadFactory implements ThreadFactory {

        private final AtomicInteger counter = new AtomicInteger();

        @Override
        public Thread newThread(Runnable runnable) {
            Thread thread = new Thread(runnable, "solver-job-" + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        }
    }

    /** Mutable job handle shared between the HTTP threads and the worker. */
    public static final class SolverJob {

        private final String id;
        private final JobType type;
        /** What it was launched with — duration, plateau, and why they differ from the edition's, if they do. */
        private final SolveBudget budget;
        /** Edition this job was submitted for, and the one its result is written to. */
        private final String editionId;
        /** Display name of that edition, resolved at submit time. */
        private final String editionNom;
        /** Perimeter of an incremental re-solve; null for the other types. */
        private final ReplanificationScope scope;
        /** Where a full solve was asked to start from (issue #174); null for the other types. */
        private final Reamorcage reamorcage;
        /** Whether this job can rebuild its own problem — see {@link SolverJobTasks#replayable}. */
        private final boolean rejouable;

        private final Instant submittedAt;
        private volatile JobStatus status = JobStatus.PENDING;
        private volatile Instant startedAt;
        private volatile Instant finishedAt;
        private final AtomicReference<Object> result = new AtomicReference<>();
        private volatile String error;
        private volatile boolean cancelRequested;
        /** Account ids (never names, joined at read time) of who launched and who stopped the job; {@code null} when nobody is known. */
        private volatile String lancePar;

        private volatile String arretePar;
        private volatile Instant arreteLe;
        /** A cancel or a shutdown asked the solver to stop; honoured by {@link #attachSolver} if it is not built yet. */
        private volatile boolean stopRequested;

        /**
         * Seconds into the run at which the best plan first became feasible
         * (zero hard); {@code null} until then. The first thing the screen
         * tells the organiser while the solve goes on: from here the plan is
         * usable, and what follows is quality. Not persisted, like the
         * result: the row of a job stores the intention to replay, never what
         * the run produced, and a restart forgets both together.
         */
        private volatile Long feasibleAtSeconds;

        /** Whether the search runs on the instance's worker (ADR 0086). Set before the job is handed over. */
        private volatile boolean remote;

        /** Where a remote solve stands; {@code null} for a solve run here, and before it starts. */
        private volatile SolveListener.RemoteStage remoteStage;

        private final AtomicReference<Solver<PlanningEvenement>> solver = new AtomicReference<>();

        /** A new job, under a fresh random id. */
        private SolverJob(
                JobType type,
                SolveBudget budget,
                String editionId,
                String editionNom,
                ReplanificationScope scope,
                Reamorcage reamorcage,
                boolean rejouable) {
            this.id = UUID.randomUUID().toString();
            this.type = type;
            this.budget = budget == null ? SolveBudget.DEFAULT : budget;
            this.editionId = editionId;
            this.editionNom = editionNom;
            this.scope = scope;
            this.reamorcage = reamorcage;
            this.rejouable = rejouable;
            this.submittedAt = Instant.now();
        }

        /**
         * Rebuilds a job from its persisted row (see {@link #restaurer()}).
         * {@code result} stays null: the payload is deliberately not stored,
         * and what it described is already in the database.
         */
        private SolverJob(LigneJob ligne) {
            this.id = ligne.id();
            this.type = ligne.type();
            this.budget = new SolveBudget(ligne.secondsLimit(), ligne.plateauSeconds());
            this.editionId = ligne.editionId();
            this.editionNom = ligne.editionNom();
            this.scope = ligne.scope();
            this.reamorcage = ligne.reamorcage();
            this.rejouable = ligne.rejouable();
            this.submittedAt = ligne.soumisLe();
            this.status = ligne.statut();
            this.startedAt = ligne.demarreLe();
            this.finishedAt = ligne.termineLe();
            this.error = ligne.erreur();
            this.lancePar = ligne.lancePar();
            this.arretePar = ligne.arretePar();
            this.arreteLe = ligne.arreteLe();
        }

        private void markQueued() {
            status = JobStatus.QUEUED;
        }

        /** Queued job promoted to "about to run": from here it holds the solver. */
        private void markPending() {
            status = JobStatus.PENDING;
        }

        private void markRunning() {
            status = JobStatus.RUNNING;
            startedAt = Instant.now();
        }

        private void markCompleted(Object value) {
            result.set(value);
            finishedAt = Instant.now();
            status = JobStatus.COMPLETED;
        }

        private void markFailed(Exception e) {
            error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            finishedAt = Instant.now();
            status = JobStatus.FAILED;
        }

        private void markCancelledIfPending() {
            if (status == JobStatus.PENDING || status == JobStatus.QUEUED) {
                status = JobStatus.CANCELLED;
                finishedAt = Instant.now();
            }
        }

        /**
         * Terminal state of a job the server stopped under. {@code finishedAt}
         * is the moment the restart noticed, not the moment the run died — so
         * the elapsed time of an interrupted job spans the downtime too, which
         * is the honest reading of "it never finished".
         */
        private void markInterrompu() {
            markInterrompu("Interrompue par un redémarrage du serveur : le calcul en cours a été perdu.", null);
        }

        /**
         * Same state, reached while the server is still up: the container
         * stopped under the run, and {@code message} says what became of its
         * partial plan. {@code value} is the result the run still produced,
         * so a screen can read its diagnostic like a cancelled job's.
         */
        private void markInterrompu(String message, Object value) {
            error = message;
            result.set(value);
            finishedAt = Instant.now();
            status = JobStatus.INTERROMPU;
        }

        private void markCancelled(Object value) {
            result.set(value);
            finishedAt = Instant.now();
            status = JobStatus.CANCELLED;
        }

        /**
         * Called once by {@link PlanningService#solve} right after building
         * the {@link Solver}, before it blocks on {@code solve()}. Terminates it
         * immediately if a cancel was already requested (the narrow race window
         * between {@link #requestCancel()} and this call).
         */
        void attachSolver(Solver<PlanningEvenement> solver) {
            this.solver.set(solver);
            if (stopRequested) {
                solver.terminateEarly();
            }
        }

        /** Stops the solver as soon as it exists, and flags the job as cancelled. */
        private void requestCancel() {
            cancelRequested = true;
            stopSolver();
        }

        /**
         * Stops the solver as soon as it exists, without deciding what the job
         * becomes: a cancel and a server shutdown both end here, and
         * {@link #finishAndChain} tells them apart.
         */
        private void stopSolver() {
            stopRequested = true;
            Solver<PlanningEvenement> currentSolver = solver.get();
            if (currentSolver != null) {
                currentSolver.terminateEarly();
            }
        }

        public boolean isRemote() {
            return remote;
        }

        /** {@code PREPARING} or {@code SOLVING} while a remote solve is under way; {@code null} otherwise. */
        public String getRemoteStage() {
            SolveListener.RemoteStage stage = remoteStage;
            return isFinished() || stage == null ? null : stage.name();
        }

        void setRemoteStage(SolveListener.RemoteStage stage) {
            this.remoteStage = stage;
        }

        boolean isCancelRequested() {
            return cancelRequested;
        }

        /** Whether a cancel or a shutdown asked the solver to stop — never cleared once set. */
        boolean isStopRequested() {
            return stopRequested;
        }

        public boolean isFinished() {
            return status == JobStatus.COMPLETED
                    || status == JobStatus.FAILED
                    || status == JobStatus.CANCELLED
                    || status == JobStatus.INTERROMPU;
        }

        /**
         * Seconds since the job entered the queue, frozen once it is finished.
         * Computed server-side so every client displays the same duration,
         * whatever its own clock or when it connected.
         */
        public long getElapsedSeconds() {
            if (status == JobStatus.QUEUED) {
                // Time spent waiting is not time spent solving: a queued job
                // must not display a duration that suggests it is under way.
                return 0;
            }
            Instant end = finishedAt == null ? Instant.now() : finishedAt;
            return Math.max(0, Duration.between(submittedAt, end).getSeconds());
        }

        public String getId() {
            return id;
        }

        public JobType getType() {
            return type;
        }

        public Long getSecondsLimit() {
            return budget.secondsLimit();
        }

        /** The feasible-plateau bailout the job runs under, {@code 0} for none; {@code null} on a legacy row. */
        public Long getPlateauSeconds() {
            return budget.plateauSeconds();
        }

        /** Seconds into the run at which the best plan first became feasible; {@code null} until it does. */
        public Long getFeasibleAtSeconds() {
            return feasibleAtSeconds;
        }

        /**
         * Records the first feasible best plan, at {@code seconds} into the
         * run. Kept the first time only: feasibility, once reached, is never
         * lost — Timefold keeps the best plan — so a later call says nothing new.
         *
         * @return whether this call was the one that recorded it
         */
        boolean markFeasible(long seconds) {
            if (feasibleAtSeconds != null) {
                return false;
            }
            feasibleAtSeconds = seconds;
            return true;
        }

        public String getEditionId() {
            return editionId;
        }

        public String getEditionNom() {
            return editionNom;
        }

        /** Where a full solve was asked to start from (issue #174); null for an incremental job. */
        public Reamorcage getReamorcage() {
            return reamorcage;
        }

        /** Bookkeeping for {@link #store}, not part of the public job view. */
        ReplanificationScope getPerimetre() {
            return scope;
        }

        /** Bookkeeping for {@link #store}, not part of the public job view. */
        boolean isRejouable() {
            return rejouable;
        }

        public Instant getSubmittedAt() {
            return submittedAt;
        }

        public JobStatus getStatus() {
            return status;
        }

        public Instant getStartedAt() {
            return startedAt;
        }

        public Instant getFinishedAt() {
            return finishedAt;
        }

        public Object getResult() {
            return result.get();
        }

        public String getError() {
            return error;
        }

        public String getLancePar() {
            return lancePar;
        }

        public String getArretePar() {
            return arretePar;
        }

        public Instant getArreteLe() {
            return arreteLe;
        }
    }
}
