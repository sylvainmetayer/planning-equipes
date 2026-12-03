package dev.sylvain.planning.service.backup;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * What the backup asks of the machine after a dump is written: that the file can
 * be read back in full, and how much room the volume has left.
 *
 * <p>A bean of its own for the reason {@link PgDump} is one: it runs a binary
 * ({@code pg_restore}) and reads the volume, neither of which a test may do. The
 * suite replaces it with a stub, so no test ever shells out.</p>
 *
 * <p>The read is a <b>full</b> one — {@code pg_restore --file=/dev/null} replays
 * every entry into nowhere, no database involved — because a table-of-contents
 * listing succeeds on a truncated custom-format dump. An encrypted dump is
 * decrypted into the tool's standard input, so the GCM tag proves the file whole
 * too.</p>
 */
@ApplicationScoped
public class DumpChecker {

    private final BackupConfiguration configuration;

    @Inject
    public DumpChecker(BackupConfiguration configuration) {
        this.configuration = configuration;
    }

    /** Free bytes the application may still write on the volume holding {@code directory}. */
    public long freeBytes(Path directory) throws IOException {
        return Files.getFileStore(directory).getUsableSpace();
    }

    /**
     * The file itself is proven bad: the tool refused it, or its encryption did not hold. Any other
     * {@link IOException} from {@link #verify} means the dump was not checked, which says nothing of the file.
     */
    public static class UnreadableDumpException extends IOException {
        public UnreadableDumpException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /**
     * Reads {@code dump} to its end.
     *
     * @param encrypted whether the file is a {@code BackupCipher} stream: passed, not guessed from the name, since
     *        a dump is read back under its temporary name
     * @throws UnreadableDumpException when the file is truncated, altered, or encrypted with another key
     * @throws IOException when it could not be checked: the tool is missing, timed out, or no key is set
     */
    public void verify(Path dump, boolean encrypted) throws IOException {
        Optional<BackupCipher> cipher = configuration.cipher();
        if (encrypted && cipher.isEmpty()) {
            throw new IOException("The dump is encrypted but no BACKUP_ENCRYPTION_KEY is set to read it back");
        }
        String binary = configuration.pgRestoreCommand();
        ProcessBuilder builder = new ProcessBuilder(binary, "--file=/dev/null");
        if (!encrypted) {
            builder.command().add(dump.toAbsolutePath().toString());
        }
        builder.redirectOutput(ProcessBuilder.Redirect.DISCARD);
        Process process;
        try {
            process = builder.start();
        } catch (IOException e) {
            throw new IOException("Could not run " + binary + ": " + e.getMessage(), e);
        }
        AtomicBoolean timedOut = new AtomicBoolean();
        Thread.startVirtualThread(() -> {
            try {
                if (!process.waitFor(configuration.timeout().toMillis(), TimeUnit.MILLISECONDS)) {
                    timedOut.set(true);
                    process.destroyForcibly();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        AtomicReference<IOException> feedFailure = new AtomicReference<>();
        Thread feeder = null;
        if (encrypted) {
            feeder = Thread.startVirtualThread(() -> {
                try (InputStream in = Files.newInputStream(dump);
                        OutputStream stdin = process.getOutputStream()) {
                    cipher.get().decrypt(in, stdin);
                } catch (IOException e) {
                    feedFailure.set(e);
                }
            });
        }
        String errors;
        try (InputStream stream = process.getErrorStream()) {
            errors = new String(stream.readAllBytes(), StandardCharsets.UTF_8).trim();
            process.waitFor();
            // The failure is stored after the pipe is closed: read it only once the feeder is done.
            if (feeder != null) {
                feeder.join();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
            throw new IOException("Interrupted while reading back the dump", e);
        }
        if (timedOut.get()) {
            throw new IOException(binary + " did not read the dump within " + configuration.timeout());
        }
        IOException feed = feedFailure.get();
        boolean brokenPipe = feed != null && String.valueOf(feed.getMessage()).contains("Broken pipe");
        if (process.exitValue() != 0) {
            // A refused key or a failed tag is the cause; the tool's complaint about a short input is its echo.
            throw new UnreadableDumpException(
                    feed != null && !brokenPipe
                            ? String.valueOf(feed.getMessage())
                            : binary + " could not read the dump (exit " + process.exitValue() + ")"
                                    + (errors.isEmpty() ? "" : ": " + errors),
                    feed);
        }
        if (feed != null && !brokenPipe) {
            throw new UnreadableDumpException(String.valueOf(feed.getMessage()), feed);
        }
    }
}
