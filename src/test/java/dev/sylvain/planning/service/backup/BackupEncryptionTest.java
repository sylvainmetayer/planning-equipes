package dev.sylvain.planning.service.backup;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The nightly backup with {@code BACKUP_ENCRYPTION_KEY} set: the dump reaches
 * the disk only encrypted, under its own suffix, and a failed run leaves
 * nothing — not even a partial file in clear.
 */
@QuarkusTest
@TestProfile(BackupEncryptionTest.Profile.class)
class BackupEncryptionTest {

    private static final Path DIRECTORY =
            Path.of(System.getProperty("java.io.tmpdir"), "planning-backup-encrypted-test");
    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);

    public static class Profile implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("planning.backup.directory", DIRECTORY.toString(), "planning.backup.encryption-key", KEY);
        }

        @Override
        public Set<Class<?>> getEnabledAlternatives() {
            return Set.of(BackupServiceTest.PgDumpStub.class, BackupServiceTest.DumpCheckerStub.class);
        }
    }

    @Inject
    BackupService backupService;

    @Inject
    BackupRepository repository;

    @BeforeEach
    void emptyTheDirectory() throws IOException {
        BackupServiceTest.dumpFails = false;
        Files.createDirectories(DIRECTORY);
        try (Stream<Path> entries = Files.list(DIRECTORY)) {
            for (Path entry : entries.toList()) {
                Files.delete(entry);
            }
        }
        repository.setActive(true);
        repository.saveLastRun(BackupRun.never());
    }

    @AfterEach
    void restore() {
        BackupServiceTest.dumpFails = false;
    }

    private static Path[] files() throws IOException {
        try (Stream<Path> entries = Files.list(DIRECTORY)) {
            return entries.sorted().toArray(Path[]::new);
        }
    }

    @Test
    void writesOnlyAnEncryptedFileThatTheKeyReadsBack() throws IOException {
        BackupRun run = backupService.run();

        assertThat(run.succeeded()).isTrue();
        assertThat(run.file()).matches("planning-\\d{8}-\\d{6}\\.dump\\.enc");
        Path[] written = files();
        assertThat(written).hasSize(1);
        byte[] file = Files.readAllBytes(written[0]);
        assertThat(new String(file, StandardCharsets.ISO_8859_1)).doesNotContain("PGDMP");
        ByteArrayOutputStream plain = new ByteArrayOutputStream();
        BackupCipher.withKey(KEY).decrypt(new ByteArrayInputStream(file), plain);
        assertThat(plain.toString(StandardCharsets.UTF_8)).isEqualTo("PGDMP stub");
        assertThat(backupService.state().encrypted()).isTrue();
    }

    /** A dump that dies midway has already written part of itself: no file of any name may remain. */
    @Test
    void aFailedDumpLeavesNothingOnDisk() throws IOException {
        BackupServiceTest.dumpFails = true;

        BackupRun run = backupService.run();

        assertThat(run.succeeded()).isFalse();
        assertThat(files()).isEmpty();
    }

    @Test
    void theManualCopyIsEncryptedToo_replacesAClearOneAndTheRotationLeavesItAlone() throws IOException {
        Files.writeString(DIRECTORY.resolve("planning-manuel.dump"), "PGDMP old clear copy");

        backupService.runManual(DIRECTORY);

        Path[] written = files();
        assertThat(written).hasSize(1);
        assertThat(written[0]).hasFileName("planning-manuel.dump.enc");
        byte[] file = Files.readAllBytes(written[0]);
        assertThat(new String(file, StandardCharsets.ISO_8859_1)).doesNotContain("PGDMP");
        ByteArrayOutputStream plain = new ByteArrayOutputStream();
        BackupCipher.withKey(KEY).decrypt(new ByteArrayInputStream(file), plain);
        assertThat(plain.toString(StandardCharsets.UTF_8)).isEqualTo("PGDMP stub");
        assertThat(backupService.state().manualFile().name()).isEqualTo("planning-manuel.dump.enc");
        assertThat(backupService.state().files()).isEmpty();

        backupService.run();
        backupService.run();
        backupService.run();
        backupService.run();

        assertThat(files()).extracting(path -> path.getFileName().toString()).contains("planning-manuel.dump.enc");
    }

    @Test
    void aFailedManualDumpLeavesNoFileAndKeepsThePreviousManualCopy() throws IOException {
        backupService.runManual(DIRECTORY);
        BackupServiceTest.dumpFails = true;

        backupService.runManual(DIRECTORY);

        assertThat(backupService.state().manualRun().succeeded()).isFalse();
        assertThat(files())
                .extracting(path -> path.getFileName().toString())
                .containsExactly("planning-manuel.dump.enc");
    }
}
