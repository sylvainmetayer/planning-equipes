package dev.sylvain.planning.service.backup;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.sentry.Sentry;
import io.sentry.SentryEvent;
import jakarta.annotation.Priority;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The nightly backup, end to end — everything but the {@code pg_dump} process
 * itself, which a stub stands in for: its presence and its version depend on
 * the machine, and a suite that shells out to it would prove nothing about
 * this code and fail for reasons belonging to another one.
 *
 * <p>What is proven here is what the operator is promised: a run leaves exactly
 * one new dump, the retention bounds how many survive, a failure is <b>kept and
 * shown</b> rather than swallowed into a log, and the switch really stops the
 * scheduled run.</p>
 */
@QuarkusTest
@TestProfile(BackupServiceTest.Profil.class)
class BackupServiceTest {

    /** Two, so one run on a seeded directory is enough to watch the rotation bite. */
    private static final int RETENTION = 2;

    static final Path DIRECTORY = Path.of(System.getProperty("java.io.tmpdir"), "planning-backup-test");

    /** Flipped by the tests that want the dump to fail. */
    static boolean dumpFails;

    /** When set, the dump waits on it: a backup that is still being written. */
    static volatile java.util.concurrent.CountDownLatch hold;

    public static class Profil implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of(
                    "planning.backup.directory", DIRECTORY.toString(),
                    "planning.backup.retention", String.valueOf(RETENTION));
        }

        @Override
        public Set<Class<?>> getEnabledAlternatives() {
            return Set.of(PgDumpStub.class, DumpCheckerStub.class, DatabaseOutage.class);
        }
    }

    /**
     * The repository, with a database that stops answering on demand — the
     * likeliest cause of a failed night, and the one the alert must survive.
     * No {@code @Priority}: selected by {@link Profil} alone.
     */
    @Alternative
    // Singleton, not normal-scoped: a client proxy would need a no-args
    // constructor, which the constructor-injected parent no longer has.
    @Singleton
    public static class DatabaseOutage extends BackupRepository {
        static boolean readFails;
        static boolean writeFails;

        @Inject
        public DatabaseOutage(DataSource dataSource) {
            super(dataSource);
        }

        @Override
        public boolean isActive() {
            if (readFails) {
                throw new IllegalStateException("Failed to read the automatic backup settings");
            }
            return super.isActive();
        }

        @Override
        public BackupStreak saveLastRun(BackupRun run, int unrecordedFailures) {
            if (writeFails) {
                throw new IllegalStateException("Failed to record the last automatic backup");
            }
            return super.saveLastRun(run, unrecordedFailures);
        }
    }

    /**
     * Writes a plausible file instead of calling the binary. Enabled for this
     * test only ({@link Profil#getEnabledAlternatives()}): no other test should
     * silently inherit a fake backup.
     */
    @Alternative
    @Priority(1)
    // Singleton, not normal-scoped: a client proxy would need a no-args
    // constructor, which the constructor-injected parent no longer has.
    @Singleton
    public static class PgDumpStub extends PgDump {
        @Inject
        public PgDumpStub(BackupConfiguration configuration) {
            super(configuration, Optional.empty(), Optional.empty(), Optional.empty());
        }

        @Override
        public void dumpTo(Path target) throws IOException {
            if (dumpFails) {
                throw new IOException("pg_dump failed (exit 1): connection refused");
            }
            java.util.concurrent.CountDownLatch gate = hold;
            if (gate != null) {
                try {
                    gate.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            Files.writeString(target, "PGDMP stub");
        }

        /** What the encrypted run uses: the dump goes through a stream, never to a path. */
        @Override
        public void dumpTo(OutputStream sink) throws IOException {
            sink.write("PGDMP stub".getBytes(StandardCharsets.UTF_8));
            if (dumpFails) {
                throw new IOException("pg_dump failed (exit 1): connection lost");
            }
        }
    }

    /** Reads nothing and measures nothing: no test runs {@code pg_restore} nor depends on the real disk. */
    @Alternative
    @Priority(1)
    @Singleton
    public static class DumpCheckerStub extends DumpChecker {
        static String unreadable;
        static String unchecked;
        static long free = Long.MAX_VALUE;

        @Inject
        public DumpCheckerStub(BackupConfiguration configuration) {
            super(configuration);
        }

        @Override
        public void verify(Path dump, boolean encrypted) throws IOException {
            if (unreadable != null) {
                throw new UnreadableDumpException(unreadable, null);
            }
            if (unchecked != null) {
                throw new IOException(unchecked);
            }
        }

        @Override
        public long freeBytes(Path directory) {
            return free;
        }
    }

    @Inject
    BackupService backupService;

    @Inject
    BackupRepository repository;

    @Inject
    MockMailbox mailbox;

    @Inject
    MeterRegistry registry;

    /** The {@code %test} value of {@code MAIL_ADMIN}. */
    private static final String ADMIN = "admin@example.org";

    @BeforeEach
    void emptyTheDirectory() throws IOException {
        mailbox.clear();
        dumpFails = false;
        DumpCheckerStub.unreadable = null;
        DumpCheckerStub.unchecked = null;
        DumpCheckerStub.free = Long.MAX_VALUE;
        hold = null;
        DatabaseOutage.readFails = false;
        DatabaseOutage.writeFails = false;
        Files.createDirectories(DIRECTORY);
        for (Path path : entries()) {
            Files.delete(path);
        }
        repository.setActive(true);
        repository.saveLastRun(BackupRun.never());
    }

    /**
     * The service keeps the failures the database refused in memory, and the
     * bean outlives each test: a successful run folds them in so none leaks
     * into the next test's counts.
     */
    @AfterEach
    void foldWhatTheDatabaseMissed() {
        DatabaseOutage.readFails = false;
        DatabaseOutage.writeFails = false;
        dumpFails = false;
        backupService.run();
    }

    @Test
    void aRunWritesOneDumpAndRecordsIt() throws IOException {
        BackupRun run = backupService.run();

        assertThat(run.succeeded()).isTrue();
        assertThat(backupService.state().encrypted()).isFalse();
        assertThat(run.file()).matches("planning-\\d{8}-\\d{6}\\.dump");
        assertThat(entries()).hasSize(1);
        assertThat(repository.lastRun().file()).isEqualTo(run.file());
    }

    @Test
    void theRetentionBoundsHowManyDumpsSurvive() throws IOException {
        seed("planning-20260301-040000.dump", "planning-20260302-040000.dump", "planning-20260303-040000.dump");

        backupService.run();

        assertThat(names()).hasSize(RETENTION);
        // The one just written, and the most recent of the seeded ones.
        assertThat(names())
                .contains("planning-20260303-040000.dump")
                .doesNotContain("planning-20260301-040000.dump", "planning-20260302-040000.dump");
    }

    /**
     * A failure at four in the morning that only reaches the container log is a
     * failure nobody reads. It is recorded, and the screen shows it.
     */
    @Test
    void aFailedDumpIsRecordedRatherThanThrown() throws IOException {
        dumpFails = true;

        BackupRun run = backupService.run();

        assertThat(run.succeeded()).isFalse();
        assertThat(run.message()).contains("connection refused");
        assertThat(entries()).isEmpty();
        assertThat(repository.lastRun().succeeded()).isFalse();
    }

    /** A truncated dump fails the night, says so, and is not kept nor allowed to evict a good copy. */
    @Test
    void anUnreadableDumpFailsTheBackupAndEvictsNothing() throws IOException {
        seed("planning-20260302-040000.dump", "planning-20260303-040000.dump");
        DumpCheckerStub.unreadable = "pg_restore could not read the dump: unexpected end of file";

        BackupRun run = backupService.run();

        assertThat(run.succeeded()).isFalse();
        assertThat(run.message()).contains("cannot be read back").contains("unexpected end of file");
        assertThat(names()).containsExactlyInAnyOrder("planning-20260302-040000.dump", "planning-20260303-040000.dump");
        assertThat(repository.lastRun().succeeded()).isFalse();
    }

    /** A checker that cannot run proves nothing against the file: kept, reported, and no good copy is rotated out. */
    @Test
    void anUncheckedDumpIsKeptAndRotatesNothing() throws IOException {
        seed("planning-20260301-040000.dump", "planning-20260302-040000.dump", "planning-20260303-040000.dump");
        DumpCheckerStub.unchecked = "Could not run pg_restore: No such file or directory";

        BackupRun run = backupService.run();

        assertThat(run.succeeded()).isFalse();
        assertThat(run.message())
                .contains("written and kept but could not be checked")
                .contains("pg_restore");
        assertThat(run.file()).isNotNull();
        assertThat(names()).hasSize(4).contains("planning-20260301-040000.dump", run.file());
    }

    /** A manual dump that fails its read-back leaves the previous manual copy where it was. */
    @Test
    void aManualDumpFailingTheReadBackKeepsThePreviousManualCopy() throws IOException {
        backupService.runManual(DIRECTORY);
        Path manual = DIRECTORY.resolve("planning-manuel.dump");
        Files.writeString(manual, "previous");
        DumpCheckerStub.unreadable = "unexpected end of file";

        backupService.runManual(DIRECTORY);

        assertThat(backupService.state().manualRun().succeeded()).isFalse();
        assertThat(backupService.state().manualRun().message()).contains("cannot be read back");
        assertThat(Files.readString(manual)).isEqualTo("previous");
        assertThat(entries()).hasSize(1);
    }

    /** The dump is good but the volume is nearly full: a failure, so the alert goes out while there is still room. */
    @Test
    void aCrossedFreeSpaceThresholdIsABackupFailure() throws IOException {
        DumpCheckerStub.free = 2L * "PGDMP stub".length();

        BackupRun run = backupService.run();

        assertThat(run.succeeded()).isFalse();
        assertThat(run.message()).contains("volume").contains("3 times");
        // The dump is there: the run names it, and the last-success gauge follows it.
        assertThat(run.file()).matches("planning-\\d{8}-\\d{6}\\.dump");
        assertThat(entries()).hasSize(1);
        assertThat(repository.lastRun().file()).isEqualTo(run.file());
        assertThat(backupService.freeSpaceSufficient()).contains(false);
    }

    @Test
    void theFreeSpaceIsSufficientWhenThereIsRoomForTheFactor() {
        backupService.run();
        DumpCheckerStub.free = 3L * "PGDMP stub".length();

        assertThat(backupService.freeSpaceSufficient()).contains(true);
    }

    /** A success is timed, and dates and sizes the last good backup for the scraper. */
    @Test
    void aRunUpdatesTheDurationAndTheLastSuccessMetrics() {
        long before = backupTimerCount("success");

        BackupRun run = backupService.run();

        assertThat(backupTimerCount("success")).isEqualTo(before + 1);
        assertThat(registry.get(BackupMetrics.LAST_SUCCESS).gauge().value())
                .isEqualTo((double) run.attemptedAt().getEpochSecond());
        assertThat(registry.get(BackupMetrics.SIZE).gauge().value()).isEqualTo((double) "PGDMP stub".length());
    }

    /** A failure is timed under its own outcome and leaves the last success where it was. */
    @Test
    void aFailedRunIsTimedAsAFailureAndMovesNoSuccessGauge() {
        BackupRun success = backupService.run();
        long before = backupTimerCount("failure");
        dumpFails = true;

        backupService.run();

        assertThat(backupTimerCount("failure")).isEqualTo(before + 1);
        assertThat(registry.get(BackupMetrics.LAST_SUCCESS).gauge().value())
                .isEqualTo((double) success.attemptedAt().getEpochSecond());
    }

    private long backupTimerCount(String outcome) {
        Timer timer =
                registry.find(BackupMetrics.DURATION).tag("outcome", outcome).timer();
        return timer == null ? 0 : timer.count();
    }

    @Test
    void aSuspendedBackupSkipsItsScheduledRun() throws IOException {
        backupService.setActive(false);

        backupService.scheduledBackup();

        assertThat(entries()).isEmpty();
        assertThat(repository.lastRun().ranAtLeastOnce()).isFalse();
    }

    @Test
    void theScheduledRunBacksUpWhileTheSwitchIsOn() throws IOException {
        backupService.scheduledBackup();

        assertThat(entries()).hasSize(1);
    }

    /**
     * A failure at four in the morning is recorded for the screen, and the
     * admin hears about it without opening that screen.
     */
    @Test
    void aFailedScheduledBackupMailsTheAdmin() {
        backupService.scheduledBackup();
        mailbox.clear();
        dumpFails = true;

        backupService.scheduledBackup();

        assertThat(mailbox.getMailsSentTo(ADMIN)).hasSize(1);
        var mail = mailbox.getMailsSentTo(ADMIN).get(0);
        assertThat(mail.getSubject())
                .contains("Échec de la sauvegarde nocturne")
                .doesNotContain("consécutives");
        assertThat(mail.getText()).contains("connection refused").contains("Dernière sauvegarde réussie");
    }

    @Test
    void aSecondFailedNightSaysHowManyInARow() {
        dumpFails = true;
        backupService.scheduledBackup();
        backupService.scheduledBackup();

        var mails = mailbox.getMailsSentTo(ADMIN);
        assertThat(mails).hasSize(2);
        assertThat(mails.get(1).getSubject()).contains("2 nuits consécutives");
        assertThat(mails.get(1).getText()).contains("Aucune sauvegarde réussie n'est enregistrée");
    }

    /**
     * The streak lives in the database, not in the bean — which holds no
     * state at all — so reading it back through the repository is what a
     * restart would do.
     */
    @Test
    void theStreakIsReadBackFromTheDatabase() {
        dumpFails = true;
        backupService.scheduledBackup();
        backupService.scheduledBackup();

        BackupStreak streak = repository.saveLastRun(repository.lastRun());

        assertThat(streak.failuresBefore()).isEqualTo(2);
    }

    @Test
    void theFirstSuccessAfterAFailureClosesTheLoop() {
        dumpFails = true;
        backupService.scheduledBackup();
        mailbox.clear();
        dumpFails = false;
        DatabaseOutage.readFails = false;
        DatabaseOutage.writeFails = false;

        backupService.scheduledBackup();

        assertThat(mailbox.getMailsSentTo(ADMIN)).hasSize(1);
        assertThat(mailbox.getMailsSentTo(ADMIN).get(0).getSubject()).contains("rétablie");

        mailbox.clear();
        backupService.scheduledBackup();
        assertThat(mailbox.getMailsSentTo(ADMIN)).isEmpty();
    }

    /** Suspended is a choice, not an outage: nothing to alert about. */
    @Test
    void aSuspendedBackupAlertsNobody() {
        dumpFails = true;
        backupService.setActive(false);

        backupService.scheduledBackup();

        assertThat(mailbox.getMailsSentTo(ADMIN)).isEmpty();
    }

    /**
     * The switch cannot be read: the run is attempted anyway, and its failure
     * still reaches the admin.
     */
    @Test
    void anUnreadableSwitchStillAttemptsAndAlerts() {
        DatabaseOutage.readFails = true;
        dumpFails = true;

        backupService.scheduledBackup();

        assertThat(mailbox.getMailsSentTo(ADMIN)).hasSize(1);
        assertThat(repository.lastRun().succeeded()).isFalse();
    }

    /**
     * The database refuses the record: the mail goes out all the same, and
     * says it cannot date the last success rather than claiming there was none.
     */
    @Test
    void aFailureTheDatabaseCannotRecordIsStillMailedAsUnknown() {
        DatabaseOutage.writeFails = true;
        dumpFails = true;

        backupService.scheduledBackup();

        var mails = mailbox.getMailsSentTo(ADMIN);
        assertThat(mails).hasSize(1);
        assertThat(mails.get(0).getSubject()).doesNotContain("consécutives");
        assertThat(mails.get(0).getText()).contains("inconnue");
    }

    /**
     * The failure the database never saw is still owed its « rétablie »: the
     * success that follows folds it in and closes the loop.
     */
    @Test
    void theSuccessAfterAnUnrecordedFailureStillClosesTheLoop() {
        DatabaseOutage.writeFails = true;
        dumpFails = true;
        backupService.scheduledBackup();
        mailbox.clear();
        DatabaseOutage.writeFails = false;
        dumpFails = false;

        backupService.scheduledBackup();

        var mails = mailbox.getMailsSentTo(ADMIN);
        assertThat(mails).hasSize(1);
        assertThat(mails.get(0).getSubject()).contains("rétablie");
        assertThat(mails.get(0).getText()).contains("après une tentative en échec");

        mailbox.clear();
        backupService.scheduledBackup();
        assertThat(mailbox.getMailsSentTo(ADMIN)).isEmpty();
    }

    @Test
    void anUnrecordedFailureStillCountsInTheStreak() {
        dumpFails = true;
        backupService.scheduledBackup();
        DatabaseOutage.writeFails = true;
        backupService.scheduledBackup();
        DatabaseOutage.writeFails = false;
        mailbox.clear();

        backupService.scheduledBackup();

        assertThat(mailbox.getMailsSentTo(ADMIN).get(0).getSubject()).contains("3 nuits consécutives");
    }

    /**
     * A database migrated while the last attempt was a failure knows of no
     * success, although the dumps before it are on disk: the newest one dates it.
     */
    @Test
    void theNewestDumpOnDiskDatesTheLastSuccessWhenTheDatabaseCannot() throws IOException {
        seed("planning-20260301-040000.dump", "planning-20260308-040000.dump");
        dumpFails = true;

        backupService.scheduledBackup();

        assertThat(mailbox.getMailsSentTo(ADMIN).get(0).getText())
                .contains("Dernière sauvegarde réussie : 8 mars 2026 à 04:00")
                .doesNotContain("Aucune sauvegarde réussie")
                .doesNotContain("inconnue");
    }

    /** Observed without a real tracker: the event is caught before it would leave. */
    @Test
    void aFailureIsReportedToTheErrorTracker() {
        List<SentryEvent> sent = new CopyOnWriteArrayList<>();
        Sentry.init(options -> {
            options.setDsn("https://public@sentry.invalid/1");
            options.setBeforeSend((event, hint) -> {
                sent.add(event);
                return null;
            });
        });
        try {
            dumpFails = true;

            backupService.run();

            assertThat(sent).hasSize(1);
            assertThat(sent.get(0).getTag("job.type")).isEqualTo("backup");
            assertThat(sent.get(0).getThrowable()).hasMessageContaining("connection refused");
        } finally {
            Sentry.close();
        }
    }

    @Test
    void theEndpointReportsWhatTheDeploymentConfiguredAndWhatIsOnDisk() {
        backupService.run();

        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/backups")
                .then()
                .statusCode(200)
                .body("configured", is(true))
                .body("directory", equalTo(DIRECTORY.toString()))
                .body("active", is(true))
                .body("retention", equalTo(RETENTION))
                .body("directoryError", nullValue())
                .body("alertRecipientMissing", is(false))
                .body("files.size()", equalTo(1))
                .body("lastRun.succeeded", is(true));
    }

    @Test
    void theEndpointSuspendsAndResumesTheBackup() {
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(Map.of("active", false))
                .when()
                .put("/api/backups/active")
                .then()
                .statusCode(200)
                .body("active", is(false));

        assertThat(repository.isActive()).isFalse();

        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(Map.of("active", true))
                .when()
                .put("/api/backups/active")
                .then()
                .statusCode(200)
                .body("active", is(true));
    }

    @Test
    void aManualBackupHasItsOwnNameAndTheRotationNeverTouchesIt() throws IOException {
        seed("planning-20260101-040000.dump", "planning-20260102-040000.dump");

        backupService.runManual(DIRECTORY);

        assertThat(names())
                .containsExactly(
                        "planning-20260101-040000.dump", "planning-20260102-040000.dump", "planning-manuel.dump");

        backupService.run();

        assertThat(names())
                .as("the night rotates its own copies and leaves the manual one")
                .hasSize(RETENTION + 1)
                .contains("planning-manuel.dump")
                .doesNotContain("planning-20260101-040000.dump");
    }

    @Test
    void aSecondManualBackupReplacesTheFirstAndLeavesTheNightAlone() throws IOException {
        backupService.runManual(DIRECTORY);
        backupService.runManual(DIRECTORY);

        assertThat(names()).containsExactly("planning-manuel.dump");
        assertThat(repository.lastRun().attemptedAt())
                .as("the nightly record is not written")
                .isNull();
        assertThat(backupService.state().manualFile().name()).isEqualTo("planning-manuel.dump");
        assertThat(backupService.state().files()).isEmpty();
    }

    @Test
    void aFailedManualBackupShowsItsReasonAndAlertsNobody() throws IOException {
        dumpFails = true;

        backupService.runManual(DIRECTORY);

        BackupRun run = backupService.state().manualRun();
        assertThat(run.succeeded()).isFalse();
        assertThat(run.message()).contains("connection refused");
        assertThat(names()).isEmpty();
        assertThat(mailbox.getTotalMessagesSent()).isZero();
        assertThat(repository.lastRun().attemptedAt()).isNull();
    }

    @Test
    void aManualBackupRunsInTheBackgroundAndASecondOneIsRefusedWhileItRuns() throws Exception {
        java.util.concurrent.CountDownLatch gate = new java.util.concurrent.CountDownLatch(1);
        hold = gate;
        try {
            given().header("X-Edition-Id", "E1")
                    .when()
                    .post("/api/backups/manual")
                    .then()
                    .statusCode(200)
                    .body("manualRunning", is(true));

            given().header("X-Edition-Id", "E1")
                    .when()
                    .post("/api/backups/manual")
                    .then()
                    .statusCode(409);
        } finally {
            gate.countDown();
        }

        org.awaitility.Awaitility.await()
                .atMost(java.time.Duration.ofSeconds(10))
                .untilAsserted(() -> given().header("X-Edition-Id", "E1")
                        .when()
                        .get("/api/backups")
                        .then()
                        .statusCode(200)
                        .body("manualRunning", is(false))
                        .body("manualRun.succeeded", is(true))
                        .body("manualFile.name", equalTo("planning-manuel.dump")));
    }

    @Test
    void theNightWaitsForAManualBackupThenRuns() throws Exception {
        java.util.concurrent.CountDownLatch gate = new java.util.concurrent.CountDownLatch(1);
        hold = gate;
        backupService.setNightWait(java.time.Duration.ofSeconds(30));
        try {
            backupService.startManual();
            java.util.concurrent.CompletableFuture<Void> night =
                    java.util.concurrent.CompletableFuture.runAsync(backupService::scheduledBackup);
            Thread.sleep(500);
            assertThat(night).as("the night is waiting, not skipped").isNotDone();
            gate.countDown();
            night.get(20, java.util.concurrent.TimeUnit.SECONDS);
        } finally {
            gate.countDown();
            backupService.setNightWait(java.time.Duration.ofMinutes(30));
        }

        assertThat(names()).hasSize(2).contains("planning-manuel.dump");
        assertThat(repository.lastRun().succeeded()).isTrue();
    }

    @Test
    void aNightThatCannotRunForAManualBackupIsAFailedNightLikeAnyOther() throws Exception {
        java.util.concurrent.CountDownLatch gate = new java.util.concurrent.CountDownLatch(1);
        hold = gate;
        backupService.setNightWait(java.time.Duration.ofMillis(300));
        try {
            backupService.startManual();

            backupService.scheduledBackup();

            assertThat(repository.lastRun().succeeded()).isFalse();
            assertThat(repository.lastRun().message()).contains("manual backup was still being written");
            assertThat(mailbox.getMailsSentTo(ADMIN)).hasSize(1);
        } finally {
            gate.countDown();
            backupService.setNightWait(java.time.Duration.ofMinutes(30));
            org.awaitility.Awaitility.await()
                    .atMost(java.time.Duration.ofSeconds(10))
                    .until(() -> !backupService.state().manualRunning());
        }
    }

    private void seed(String... names) throws IOException {
        for (String name : names) {
            Files.writeString(DIRECTORY.resolve(name), name);
        }
    }

    private List<String> names() throws IOException {
        return entries().stream()
                .map(path -> path.getFileName().toString())
                .sorted()
                .toList();
    }

    private List<Path> entries() throws IOException {
        try (Stream<Path> paths = Files.list(DIRECTORY)) {
            return paths.toList();
        }
    }
}
