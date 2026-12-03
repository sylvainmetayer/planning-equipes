package dev.sylvain.planning.service.backup;

import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.demo.RefusedOnDemoInstance;
import dev.sylvain.planning.service.notification.Notification;
import dev.sylvain.planning.service.publication.AdminAddress;
import io.quarkus.runtime.StartupEvent;
import io.quarkus.scheduler.Scheduled;
import io.quarkus.scheduler.Scheduler;
import io.sentry.Sentry;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.jboss.logging.Logger;

/**
 * Nightly {@code pg_dump} of the whole database, kept to a bounded number of
 * copies.
 *
 * <p>It exists for one failure: a wrong click that empties the data. The
 * screen's SQL import already replays a dump the application produced, but it
 * goes through a browser and needs the application standing; this one writes to
 * a volume, on its own, and what it writes is restored by the infrastructure
 * operator with {@code pg_restore} — <b>restoring is deliberately outside this
 * application</b>, see {@code site/src/docs/installer/exploitation.md}.</p>
 *
 * <p>A failed backup never propagates: the scheduler would swallow it into a
 * log line nobody reads, and the next night would try again as if nothing had
 * happened. It is recorded instead, and the Paramètres screen shows it — the
 * only place where "the backup stopped working three weeks ago" becomes
 * visible before it matters.</p>
 *
 * <p>And a scheduled run that fails does not wait for someone to open that
 * screen: it fires {@link Notification.BackupFailed}, which mails
 * {@code MAIL_ADMIN}, and the first success after one or more failures fires
 * {@link Notification.BackupRecovered} to close the loop. Both go through the
 * notification path, best-effort, so an SMTP outage on top of a backup
 * failure is logged and stops there — and a second channel (a webhook) can
 * observe the same facts without this class changing. The exception itself
 * is also sent to the error tracker when one is configured.</p>
 */
@ApplicationScoped
public class BackupService {

    /** Names the job so its next fire time can be read back for the screen. */
    static final String JOB_IDENTITY = "database-backup";

    private static final Logger LOG = Logger.getLogger(BackupService.class);

    private final BackupConfiguration configuration;

    private final BackupRepository repository;

    private final PgDump pgDump;

    private final DumpChecker checker;

    private final Scheduler scheduler;

    private final AdminAddress adminAddress;

    private final Event<Notification> notifications;

    private final BackupMetrics metrics;

    @Inject
    public BackupService(
            BackupConfiguration configuration,
            BackupRepository repository,
            PgDump pgDump,
            DumpChecker checker,
            Scheduler scheduler,
            AdminAddress adminAddress,
            Event<Notification> notifications,
            BackupMetrics metrics) {
        this.configuration = configuration;
        this.repository = repository;
        this.pgDump = pgDump;
        this.checker = checker;
        this.scheduler = scheduler;
        this.adminAddress = adminAddress;
        this.notifications = notifications;
        this.metrics = metrics;
    }

    /**
     * Failed attempts the database refused to record — the outage the alert
     * is most likely about. Kept here until the next write that goes through
     * folds them into the persisted streak: otherwise the success that follows
     * would find no failure on record and never send the « rétablie » mail the
     * failure mail promised, and every later count would be short. Lost on a
     * restart, which is the one thing memory cannot do better.
     */
    private final AtomicInteger unrecordedFailures = new AtomicInteger();

    /**
     * One dump at a time, nightly or manual: two {@code pg_dump} would slow
     * each other and the store's cleanup of a partial file would eat the other
     * one's. In memory, which is enough for a single application instance.
     */
    private final AtomicBoolean dumping = new AtomicBoolean();

    /** Outcome of the last manual run of this process; not persisted, it never feeds the nightly alert. */
    private final java.util.concurrent.atomic.AtomicReference<BackupRun> manualRun =
            new java.util.concurrent.atomic.AtomicReference<>(BackupRun.never());

    private volatile boolean manualInFlight;

    private final ExecutorService manualExecutor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "manual-backup");
        thread.setDaemon(true);
        return thread;
    });

    /**
     * Said once at startup rather than every night: with a backup configured
     * and no admin address, a failure can only be seen on the screen. The
     * screen says it too ({@link BackupState#alertRecipientMissing()}).
     */
    void warnWhenNobodyCanBeAlerted(@Observes StartupEvent startup) {
        if (configuration.configured() && adminAddress.resolue().isEmpty()) {
            LOG.warn("Automatic backup is configured but MAIL_ADMIN is empty: a failed backup will alert nobody,"
                    + " it will only show on the Paramètres screen");
        }
    }

    /**
     * Gives the metrics the last good backup the process did not see: without
     * it, a restart would leave "when did the backup last succeed" empty until
     * the next night. Read from the database, sized from the dump still on
     * disk; a failure only costs the metric, never the start.
     */
    void seedMetrics(@Observes StartupEvent startup) {
        if (!configuration.configured()) {
            return;
        }
        try {
            Instant lastSuccess = repository.lastSuccessAt();
            if (lastSuccess != null) {
                metrics.succeeded(lastSuccess, newestDumpSize());
            }
        } catch (RuntimeException e) {
            LOG.warn("Could not read the last successful backup for the metrics", e);
        }
    }

    /** A dump's size for the metrics — which must never turn a written dump into a failed run. */
    private static long sizeOf(Path dump) {
        try {
            return Files.size(dump);
        } catch (IOException e) {
            LOG.warn("Could not size the dump just written", e);
            return 0L;
        }
    }

    /** Size of the most recent dump on disk, zero when there is none or it cannot be read. */
    private long newestDumpSize() {
        try {
            return new BackupStore(configuration.targetDirectory().orElseThrow())
                    .list().stream().findFirst().map(BackupFile::sizeBytes).orElse(0L);
        } catch (IOException | RuntimeException e) {
            LOG.warn("Could not list the backup directory to size the last backup", e);
            return 0L;
        }
    }

    /**
     * The nightly run. It waits for a manual dump in progress (up to {@link #nightWait}) rather than skipping
     * its night. {@code SKIP} rather than a queue for another night's run: a dump still running
     * when the next one is due means the database is far larger than this
     * schedule assumes, and stacking a second {@code pg_dump} on top of it
     * would make that worse rather than catch up.
     */
    @Scheduled(
            identity = JOB_IDENTITY,
            cron = "{planning.backup.cron}",
            timeZone = "{planning.backup.zone}",
            concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    public void scheduledBackup() {
        if (!configuration.configured()) {
            return;
        }
        boolean active;
        try {
            active = repository.isActive();
        } catch (RuntimeException e) {
            // The database does not answer: the likeliest cause of a failure at
            // four in the morning, and the one where the screen is unreachable
            // too. The switch cannot be read, so the run is attempted — pg_dump
            // will fail on the same outage — and the alert still goes out.
            LOG.error("Could not read the backup switch, attempting the backup anyway", e);
            active = true;
        }
        if (!active) {
            LOG.debug("Automatic backup is suspended, skipping the scheduled run");
            return;
        }
        Attempt attempt;
        if (awaitDumpSlot()) {
            try {
                attempt = attempt();
            } finally {
                dumping.set(false);
            }
        } else {
            // The night waited for the manual dump and it never ended: a night without a backup is a failed night,
            // recorded, counted in the streak and alerted like any other.
            LOG.errorf("A manual backup was still being written %s after the scheduled run was due", nightWait);
            BackupRun skipped = new BackupRun(
                    Instant.now(),
                    false,
                    null,
                    "A manual backup was still being written " + nightWait.toMinutes()
                            + " minutes after the scheduled run was due: no nightly backup was taken");
            metrics.attempted(false, Duration.ZERO);
            attempt = new Attempt(skipped, recordOutcome(skipped));
        }
        if (!attempt.run().succeeded()) {
            Instant lastSuccess = attempt.streak().lastSuccessAt();
            notifications.fire(new Notification.BackupFailed(
                    attempt.run().attemptedAt().atZone(zoneId()),
                    attempt.run().message(),
                    lastSuccess != null ? lastSuccess.atZone(zoneId()) : newestDumpOnDisk(),
                    attempt.streak().consecutiveFailures()));
        } else if (attempt.streak().recovered()) {
            notifications.fire(new Notification.BackupRecovered(
                    attempt.run().attemptedAt().atZone(zoneId()),
                    attempt.run().file(),
                    attempt.streak().failuresBefore()));
        }
    }

    /** How long the night waits for a manual dump to end before it counts as a failed night. */
    private volatile Duration nightWait = Duration.ofMinutes(30);

    /** For the tests, which cannot wait half an hour. */
    void setNightWait(Duration nightWait) {
        this.nightWait = nightWait;
    }

    /** Takes the one dump slot, waiting up to {@link #nightWait} for a manual dump to release it. */
    private boolean awaitDumpSlot() {
        long deadline = System.nanoTime() + nightWait.toNanos();
        while (!dumping.compareAndSet(false, true)) {
            if (System.nanoTime() - deadline >= 0) {
                return false;
            }
            try {
                Thread.sleep(250);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return true;
    }

    /**
     * Produces one dump and applies the rotation, recording the outcome either
     * way.
     *
     * @return what was recorded
     */
    public BackupRun run() {
        return attempt().run();
    }

    /**
     * Starts « Sauvegarder maintenant » in the background and returns at once:
     * a dump can last as long as {@code BACKUP_TIMEOUT}, far more than an HTTP
     * request should be held. The screen reads the progress back through
     * {@link #state()}. The dump goes under its own name and neither rotates
     * the nightly copies nor touches the failure streak or the alert.
     */
    @RefusedOnDemoInstance("a demo instance takes no backup")
    public BackupState startManual() {
        Path directory = configuration
                .targetDirectory()
                .orElseThrow(() -> new BusinessError.Invalid("No backup directory is configured (BACKUP_DIR)"));
        if (!dumping.compareAndSet(false, true)) {
            throw new BusinessError.Conflict("A backup is already being written");
        }
        manualInFlight = true;
        manualExecutor.execute(() -> {
            try {
                runManual(directory);
            } finally {
                manualInFlight = false;
                dumping.set(false);
            }
        });
        return state();
    }

    /** The manual dump itself; package-private so the tests can play it without a thread. */
    void runManual(Path directory) {
        Instant attemptedAt = Instant.now();
        BackupStore store = new BackupStore(directory);
        try {
            store.prepare();
            Optional<BackupCipher> cipher = configuration.cipher();
            AtomicReference<String> unchecked = new AtomicReference<>();
            Path dump = store.publishManual(
                    cipher.isPresent(), readBack(cipher.isPresent(), dumpWriter(cipher), unchecked));
            if (unchecked.get() != null) {
                LOG.warnf("Manual database backup %s kept but not checked: %s", dump, unchecked.get());
                manualRun.set(new BackupRun(
                        attemptedAt, false, dump.getFileName().toString(), notChecked(dump, unchecked.get())));
                return;
            }
            LOG.infof("Manual database backup written to %s", dump);
            manualRun.set(new BackupRun(attemptedAt, true, dump.getFileName().toString(), null));
        } catch (IOException | RuntimeException e) {
            LOG.error("Manual database backup failed", e);
            reportToErrorTracker(e);
            manualRun.set(new BackupRun(attemptedAt, false, null, reason(e)));
        }
    }

    /** One attempt and the failure streak it leaves behind. */
    record Attempt(BackupRun run, BackupStreak streak) {}

    private Attempt attempt() {
        Instant attemptedAt = Instant.now();
        Path directory = configuration
                .targetDirectory()
                .orElseThrow(() -> new IllegalStateException("No backup directory is configured (BACKUP_DIR)"));
        BackupStore store = new BackupStore(directory);
        long started = System.nanoTime();
        BackupRun outcome;
        String name = null;
        try {
            store.prepare();
            Optional<BackupCipher> cipher = configuration.cipher();
            AtomicReference<String> unchecked = new AtomicReference<>();
            // With a key the dump never exists in clear on disk: pg_dump's output is encrypted on its way to the file.
            // It is read back before it is published, so an unreadable one never counts as a copy kept.
            Path dump = store.publish(
                    LocalDateTime.ofInstant(attemptedAt, zoneId()),
                    cipher.isPresent(),
                    readBack(cipher.isPresent(), dumpWriter(cipher), unchecked));
            name = dump.getFileName().toString();
            long size = sizeOf(dump);
            if (unchecked.get() != null) {
                // Not proven bad: kept, but nothing is rotated out on the strength of a dump nobody could read.
                throw new IOException(notChecked(dump, unchecked.get()));
            }
            List<String> deleted = store.rotate(configuration.retention());
            LOG.infof("Database backup written to %s (%d older dump(s) removed)", dump, deleted.size());
            String lowSpace = lowSpaceMessage(directory, size);
            if (lowSpace != null) {
                // The dump is good and counts for the metrics; the run still fails, so the alert goes out in time.
                metrics.attempted(false, Duration.ofNanos(System.nanoTime() - started));
                metrics.succeeded(attemptedAt, size);
                LOG.error(lowSpace);
                outcome = new BackupRun(attemptedAt, false, name, lowSpace);
                return new Attempt(outcome, recordOutcome(outcome));
            }
            // No message on success: the screen shows the file and its size,
            // and a sentence written here would be a French one shipped from a
            // backend whose UI is translated at runtime.
            outcome = new BackupRun(attemptedAt, true, name, null);
            metrics.attempted(true, Duration.ofNanos(System.nanoTime() - started));
            metrics.succeeded(attemptedAt, size);
        } catch (IOException | RuntimeException e) {
            LOG.error("Database backup failed", e);
            reportToErrorTracker(e);
            outcome = new BackupRun(attemptedAt, false, name, reason(e));
            metrics.attempted(false, Duration.ofNanos(System.nanoTime() - started));
        }
        return new Attempt(outcome, recordOutcome(outcome));
    }

    private BackupStore.DumpWriter dumpWriter(Optional<BackupCipher> cipher) {
        return cipher.isPresent() ? partial -> writeEncrypted(cipher.get(), partial) : pgDump::dumpTo;
    }

    /**
     * Wraps {@code write} so the partial file is read back before it is published. A dump proven unreadable fails
     * the write, and the store then removes the partial, leaving the directory (and the previous manual copy) as it
     * found it. A dump that could not be <i>checked</i> is published all the same, and the reason lands in
     * {@code unchecked}.
     */
    private BackupStore.DumpWriter readBack(
            boolean encrypted, BackupStore.DumpWriter write, AtomicReference<String> unchecked) {
        return partial -> {
            write.writeTo(partial);
            try {
                checker.verify(partial, encrypted);
            } catch (DumpChecker.UnreadableDumpException e) {
                throw new IOException(
                        "The dump was written but cannot be read back, so it was discarded: " + reason(e), e);
            } catch (IOException | RuntimeException e) {
                unchecked.set(reason(e));
            }
        };
    }

    private static String notChecked(Path dump, String why) {
        return "The dump " + dump.getFileName() + " was written and kept but could not be checked: " + why;
    }

    /** {@code null} when the volume has room; otherwise what to tell, the dump being there all the same. */
    private String lowSpaceMessage(Path directory, long dumpSize) throws IOException {
        int factor = configuration.freeSpaceFactor();
        if (factor <= 0) {
            return null;
        }
        long free = checker.freeBytes(directory);
        return spaceSufficient(free, dumpSize, factor)
                ? null
                : "The dump was written, but the backup volume has " + mebibytes(free) + " MiB left, less than "
                        + factor + " times the last dump (" + mebibytes(dumpSize)
                        + " MiB): it is about to fill up";
    }

    static boolean spaceSufficient(long freeBytes, long lastDumpBytes, int factor) {
        return freeBytes >= factor * lastDumpBytes;
    }

    private static long mebibytes(long bytes) {
        return bytes / (1024 * 1024);
    }

    /**
     * Whether the backup volume still has room for {@code BACKUP_FREE_SPACE_FACTOR} dumps of the last one's size;
     * empty when there is nothing to say: no backup directory, the check off, or no dump yet to size it by.
     * An unreadable volume answers {@code false}.
     */
    public Optional<Boolean> freeSpaceSufficient() {
        int factor = configuration.freeSpaceFactor();
        Optional<Path> directory = configuration.targetDirectory();
        long size = directory.isPresent() && factor > 0 ? newestDumpSize() : 0L;
        if (size == 0L) {
            return Optional.empty();
        }
        try {
            return Optional.of(spaceSufficient(checker.freeBytes(directory.get()), size, factor));
        } catch (IOException | RuntimeException e) {
            LOG.warn("Could not read the free space of the backup volume", e);
            return Optional.of(false);
        }
    }

    private void writeEncrypted(BackupCipher cipher, Path partial) throws IOException {
        try (OutputStream sink = cipher.encrypt(Files.newOutputStream(partial))) {
            pgDump.dumpTo(sink);
        }
    }

    /**
     * Records the attempt, or says the streak is unknown when the database
     * refuses the write — the alert must not depend on the very database whose
     * outage it may be reporting.
     */
    private BackupStreak recordOutcome(BackupRun outcome) {
        int pending = unrecordedFailures.get();
        try {
            BackupStreak streak = repository.saveLastRun(outcome, pending);
            unrecordedFailures.addAndGet(-pending);
            return streak;
        } catch (RuntimeException e) {
            LOG.error("Could not record the backup attempt", e);
            if (!outcome.succeeded()) {
                unrecordedFailures.incrementAndGet();
            }
            return BackupStreak.unknown();
        }
    }

    /**
     * When the most recent dump still on disk was taken, for a failure mail
     * whose database has no date to give: unreachable, or migrated from a
     * version that only kept the last attempt — which, when it had failed,
     * left no trace of the successes before it. Read from the file name, not
     * the modification time, which a copy or a volume restore rewrites.
     *
     * @return {@code null} when the directory holds no dump or cannot be read
     */
    private ZonedDateTime newestDumpOnDisk() {
        Optional<Path> directory = configuration.targetDirectory();
        if (directory.isEmpty()) {
            return null;
        }
        try {
            return new BackupStore(directory.get())
                    .list().stream()
                            .findFirst()
                            .flatMap(file -> BackupStore.takenAt(file.name()))
                            .map(at -> at.atZone(zoneId()))
                            .orElse(null);
        } catch (IOException | RuntimeException e) {
            LOG.warn("Could not list the backup directory to date the last successful backup", e);
            return null;
        }
    }

    /**
     * Best-effort, like the solver's: no {@code SENTRY_DSN} makes it a no-op,
     * and a tracker that is down must not turn a recorded failure into a lost
     * one. Nothing to mask: a backup failure carries no URL and no token.
     */
    private static void reportToErrorTracker(Exception failure) {
        try {
            Sentry.captureException(failure, scope -> scope.setTag("job.type", "backup"));
        } catch (RuntimeException e) {
            LOG.warn("The backup failure could not be reported to the error tracker", e);
        }
    }

    /**
     * The outcome of the last night's attempt, {@code null} when no backup
     * directory is configured — nothing is planned, so nothing can fail. What
     * the home screen's « À traiter aujourd'hui » reads, without listing the
     * directory as {@link #state()} does.
     */
    public BackupRun lastConfiguredRun() {
        return configuration.targetDirectory().isPresent() ? repository.lastRun() : null;
    }

    /** The screen's whole view of the feature, in one read. */
    public BackupState state() {
        Optional<Path> directory = configuration.targetDirectory();
        List<BackupFile> files = List.of();
        BackupFile manualFile = null;
        String directoryError = null;
        if (directory.isPresent()) {
            try {
                files = new BackupStore(directory.get()).list();
                manualFile = new BackupStore(directory.get()).manual().orElse(null);
            } catch (IOException | RuntimeException e) {
                directoryError = reason(e);
            }
        }
        return new BackupState(
                directory.isPresent(),
                directory.map(Path::toString).orElse(null),
                repository.isActive(),
                configuration.retention(),
                configuration.cron(),
                configuration.zone(),
                directory.isPresent() ? nextRun() : null,
                repository.lastRun(),
                files,
                directoryError,
                directory.isPresent() && adminAddress.resolue().isEmpty(),
                configuration.cipher().isPresent(),
                manualInFlight,
                manualRun.get(),
                manualFile);
    }

    /** Suspends or resumes the nightly run, and returns the refreshed state. */
    public BackupState setActive(boolean active) {
        repository.setActive(active);
        return state();
    }

    /**
     * When the scheduler will fire next, or {@code null} when it is off — which
     * it is in tests, and would be in any deployment that disabled it.
     *
     * <p>The {@code isRunning()} guard is not belt and braces: with
     * {@code quarkus.scheduler.enabled=false},
     * {@code getScheduledJob()} does not answer {@code null}, it throws
     * {@code UnsupportedOperationException("Scheduler was not started")}. The
     * null check below never gets its chance, and since this method is reached
     * from {@link #state()}, the whole backup screen answers 500 — on the one
     * configuration this method claims to handle.</p>
     */
    private Instant nextRun() {
        if (!scheduler.isRunning()) {
            return null;
        }
        var job = scheduler.getScheduledJob(JOB_IDENTITY);
        return job == null || job.getNextFireTime() == null ? null : job.getNextFireTime();
    }

    private ZoneId zoneId() {
        try {
            return ZoneId.of(configuration.zone());
        } catch (RuntimeException _) {
            // The scheduler already refused this value; naming the file in the
            // system zone is better than losing the dump over its name.
            LOG.warnf("Unknown backup time zone %s, naming the dump in the system zone", configuration.zone());
            return ZoneId.systemDefault();
        }
    }

    private static String reason(Throwable e) {
        String message = e.getMessage();
        return message == null || message.isBlank() ? e.getClass().getSimpleName() : message;
    }
}
