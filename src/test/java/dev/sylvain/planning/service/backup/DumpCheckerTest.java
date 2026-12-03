package dev.sylvain.planning.service.backup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The read-back, against a script standing in for {@code pg_restore}: the real tool never runs in a test. */
class DumpCheckerTest {

    @TempDir
    Path directory;

    private DumpChecker checker(String script, String key) throws IOException {
        Path binary = directory.resolve("fake-pg-restore");
        Files.writeString(binary, "#!/bin/sh\n" + script + "\n");
        assertThat(binary.toFile().setExecutable(true)).isTrue();
        return new DumpChecker(new BackupConfiguration(
                Optional.of(directory.toString()),
                10,
                "0 0 4 * * ?",
                "Europe/Paris",
                "pg_dump",
                binary.toString(),
                3,
                Duration.ofSeconds(30),
                Optional.ofNullable(key)));
    }

    @Test
    void aReadableClearDumpPasses() throws IOException {
        Path dump = Files.writeString(directory.resolve("planning-20260301-040000.dump"), "PGDMP");

        checker("test \"$1\" = --file=/dev/null && test -f \"$2\"", null).verify(dump, false);
    }

    @Test
    void aDumpTheToolRefusesIsReportedWithItsComplaint() throws IOException {
        Path dump = Files.writeString(directory.resolve("planning-20260301-040000.dump"), "PGDMP");

        assertThatThrownBy(() -> checker("echo 'unexpected end of file' >&2; exit 1", null)
                        .verify(dump, false))
                .isInstanceOf(DumpChecker.UnreadableDumpException.class)
                .hasMessageContaining("exit 1")
                .hasMessageContaining("unexpected end of file");
    }

    @Test
    void anEncryptedDumpIsDecryptedIntoTheToolsInput() throws IOException {
        String key = Base64.getEncoder().encodeToString(new byte[32]);
        BackupCipher cipher = BackupCipher.withKey(key);
        Path dump = directory.resolve("planning-20260301-040000.dump.enc");
        try (OutputStream out = cipher.encrypt(Files.newOutputStream(dump))) {
            out.write("PGDMP clear text".getBytes());
        }

        // The tool succeeds only when it receives the clear text on standard input.
        checker("grep -q 'PGDMP clear text'", key).verify(dump, true);
    }

    @Test
    void aTruncatedEncryptedDumpIsRefused() throws IOException {
        String key = Base64.getEncoder().encodeToString(new byte[32]);
        Path dump = directory.resolve("planning-20260301-040000.dump.enc");
        try (OutputStream out = BackupCipher.withKey(key).encrypt(Files.newOutputStream(dump))) {
            out.write("PGDMP clear text".getBytes());
        }
        byte[] whole = Files.readAllBytes(dump);
        Files.write(dump, java.util.Arrays.copyOf(whole, whole.length - 5));

        // The tool exits 0 on its short input: only the decryption failure, joined before it is read, refuses it.
        assertThatThrownBy(() -> checker("cat > /dev/null", key).verify(dump, true))
                .isInstanceOf(DumpChecker.UnreadableDumpException.class)
                .hasMessageContaining("truncated or altered");
    }

    /** A tool that cannot run says nothing about the file: not "unreadable", or the dump would be discarded. */
    @Test
    void aMissingToolIsNotAnUnreadableDump() throws IOException {
        Path dump = Files.writeString(directory.resolve("planning-20260301-040000.dump"), "PGDMP");
        DumpChecker checker = checker("exit 0", null);
        Files.delete(directory.resolve("fake-pg-restore"));

        assertThatThrownBy(() -> checker.verify(dump, false))
                .isInstanceOf(IOException.class)
                .isNotInstanceOf(DumpChecker.UnreadableDumpException.class)
                .hasMessageContaining("Could not run");
    }
}
