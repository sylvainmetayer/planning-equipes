package dev.sylvain.planning.service.backup;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/**
 * Runs the real {@code pg_dump} against the configured datasource.
 *
 * <p>A separate bean, and not three private methods of {@link BackupService},
 * for one reason: it is the single part of the feature that cannot run in a
 * test. Everything above it — rotation, the retention, what the screen shows
 * after a failure — is exercised against a stub replacing this bean, so the
 * suite never shells out to a binary whose presence and version depend on the
 * machine.</p>
 *
 * <p>It runs as the database <b>owner</b> ({@code DB_OWNER_USER}, read from
 * {@code quarkus.flyway.username}), never as the application's limited account:
 * the row policies of V194 would show {@code pg_dump} one edition at a time, and
 * it refuses to run under them rather than write an incomplete backup.</p>
 *
 * <p>The custom format is what the restore procedure expects: it is compressed,
 * it carries the schema, and {@code pg_restore --clean --if-exists} replays it
 * without the application being up. Restoring is out of the application's
 * scope on purpose — see {@code site/src/docs/installer/exploitation.md}.</p>
 */
@ApplicationScoped
public class PgDump {

    private final BackupConfiguration configuration;

    /**
     * Optional, all three: with dev services the datasource is configured at
     * runtime, and a required injection would fail the boot of every test
     * before this class ever ran. A deployment missing them fails at the first
     * backup instead, where the message is recorded and shown.
     */
    private final Optional<String> jdbcUrl;

    private final Optional<String> username;

    private final Optional<String> password;

    @Inject
    public PgDump(
            BackupConfiguration configuration,
            @ConfigProperty(name = "quarkus.datasource.jdbc.url") Optional<String> jdbcUrl,
            @ConfigProperty(name = "quarkus.flyway.username") Optional<String> username,
            @ConfigProperty(name = "quarkus.flyway.password") Optional<String> password) {
        this.configuration = configuration;
        this.jdbcUrl = jdbcUrl;
        this.username = username;
        this.password = password;
    }

    /**
     * Writes a compressed dump of the whole database at {@code target}.
     *
     * @throws IOException when the binary is missing, the server refuses, or
     *         the dump does not finish inside {@code planning.backup.timeout}
     */
    public void dumpTo(Path target) throws IOException {
        List<String> command = command("--file=" + target.toAbsolutePath());
        ProcessBuilder builder = new ProcessBuilder(command);
        Map<String, String> environment = builder.environment();
        environment.put("PGPASSWORD", password.orElse(""));
        builder.redirectErrorStream(true);
        run(builder, command.get(0));
    }

    /**
     * Streams the same dump into {@code sink} instead of a file: the standard
     * output of {@code pg_dump}, so that it can be encrypted on the way and no
     * plaintext copy ever reaches the disk. The sink is not closed here.
     *
     * @throws IOException as {@link #dumpTo(Path)}, or when the sink refuses a write
     */
    public void dumpTo(OutputStream sink) throws IOException {
        List<String> command = command("");
        ProcessBuilder builder = new ProcessBuilder(command);
        builder.environment().put("PGPASSWORD", password.orElse(""));
        String binary = command.get(0);
        Process process;
        try {
            process = builder.start();
        } catch (IOException e) {
            throw new IOException("Could not run " + binary + ": " + e.getMessage(), e);
        }
        AtomicBoolean timedOut = watchdog(process);
        // The error output is drained beside the dump: a full pipe would stop pg_dump.
        StringBuilder errors = new StringBuilder();
        Thread reader = Thread.startVirtualThread(() -> {
            try (InputStream stream = process.getErrorStream()) {
                String text = new String(stream.readNBytes(8192), StandardCharsets.UTF_8);
                errors.append(text.trim());
                stream.transferTo(OutputStream.nullOutputStream());
            } catch (IOException e) {
                // The exit code says enough.
            }
        });
        try (InputStream stdout = process.getInputStream()) {
            stdout.transferTo(sink);
        } catch (IOException e) {
            process.destroyForcibly();
            if (timedOut.get()) {
                throw new IOException(binary + " did not finish within " + configuration.timeout(), e);
            }
            throw e;
        }
        try {
            process.waitFor();
            reader.join(5000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
            throw new IOException("Interrupted while waiting for " + binary, e);
        }
        if (timedOut.get()) {
            throw new IOException(binary + " did not finish within " + configuration.timeout());
        }
        if (process.exitValue() != 0) {
            String output = errors.toString();
            throw new IOException(
                    binary + " failed (exit " + process.exitValue() + ")" + (output.isEmpty() ? "" : ": " + output));
        }
    }

    /** Kills {@code process} once the configured timeout has run, and says so through the flag. */
    private AtomicBoolean watchdog(Process process) {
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
        return timedOut;
    }

    private List<String> command(String fileOption) {
        DatabaseCoordinates coordinates = DatabaseCoordinates.parse(
                jdbcUrl.orElseThrow(() -> new IllegalStateException("No datasource URL is configured")));
        List<String> command = new java.util.ArrayList<>(List.of(
                configuration.pgDumpCommand(),
                "--host=" + coordinates.host(),
                "--port=" + coordinates.port(),
                "--username=" + username.orElse(""),
                "--dbname=" + coordinates.database(),
                "--format=custom",
                // The password travels in the environment, never on a command
                // line every process on the host can read.
                "--no-password"));
        if (!fileOption.isEmpty()) {
            command.add(fileOption);
        }
        return command;
    }

    private void run(ProcessBuilder builder, String binary) throws IOException {
        Process process;
        try {
            process = builder.start();
        } catch (IOException e) {
            throw new IOException("Could not run " + binary + ": " + e.getMessage(), e);
        }
        AtomicBoolean timedOut = watchdog(process);
        // Read beside the watchdog: a silent dump blocks this read, so the timeout must not wait behind it.
        String output;
        try (InputStream stream = process.getInputStream()) {
            output = new String(stream.readAllBytes(), StandardCharsets.UTF_8).trim();
        }
        try {
            process.waitFor();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
            throw new IOException("Interrupted while waiting for " + binary, e);
        }
        if (timedOut.get()) {
            throw new IOException(binary + " did not finish within " + configuration.timeout());
        }
        if (process.exitValue() != 0) {
            throw new IOException(
                    binary + " failed (exit " + process.exitValue() + ")" + (output.isEmpty() ? "" : ": " + output));
        }
    }
}
