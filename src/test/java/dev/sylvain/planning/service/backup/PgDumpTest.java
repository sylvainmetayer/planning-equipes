package dev.sylvain.planning.service.backup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * {@link PgDump} against a stand-in script, so both ways of running the
 * binary — to a file and into a stream — are read without the real
 * {@code pg_dump}, whose presence and version belong to the machine.
 */
class PgDumpTest {

    @TempDir
    Path directory;

    private PgDump with(String script, Duration timeout) throws IOException {
        Path binary = directory.resolve("fake-pg-dump");
        Files.writeString(binary, "#!/bin/sh\n" + script + "\n");
        assertThat(binary.toFile().setExecutable(true)).isTrue();
        BackupConfiguration configuration = new BackupConfiguration(
                Optional.of(directory.toString()),
                10,
                "0 0 4 * * ?",
                "Europe/Paris",
                binary.toString(),
                "pg_restore",
                3,
                timeout,
                Optional.empty());
        return new PgDump(
                configuration,
                Optional.of("jdbc:postgresql://db.example:5432/planning"),
                Optional.of("planning"),
                Optional.of("secret"));
    }

    @Test
    void writesTheDumpToTheFileItIsGiven() throws IOException {
        PgDump dump = with(
                "for a in \"$@\"; do case $a in --file=*) echo DUMP > \"${a#--file=}\";; esac; done",
                Duration.ofSeconds(10));
        Path target = directory.resolve("out.dump");

        dump.dumpTo(target);

        assertThat(Files.readString(target)).isEqualTo("DUMP\n");
    }

    @Test
    void reportsTheOutputOfAFailingFileDump() throws IOException {
        PgDump dump = with("echo refused; exit 3", Duration.ofSeconds(10));

        assertThatThrownBy(() -> dump.dumpTo(directory.resolve("out.dump")))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("failed (exit 3)")
                .hasMessageContaining("refused");
    }

    @Test
    void streamsTheStandardOutputIntoTheSink() throws IOException {
        PgDump dump = with(
                "echo DUMP; echo \"$PGPASSWORD\" >&2; case \"$*\" in *--file*) exit 9;; esac", Duration.ofSeconds(10));
        ByteArrayOutputStream sink = new ByteArrayOutputStream();

        dump.dumpTo(sink);

        assertThat(sink.toString(StandardCharsets.UTF_8)).isEqualTo("DUMP\n");
    }

    @Test
    void reportsTheErrorOutputOfAFailingStreamedDump() throws IOException {
        PgDump dump = with("echo denied >&2; exit 2", Duration.ofSeconds(10));

        assertThatThrownBy(() -> dump.dumpTo(new ByteArrayOutputStream()))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("failed (exit 2)")
                .hasMessageContaining("denied");
    }

    @Test
    void refusesAStreamedDumpThatOutlastsItsTimeout() throws IOException {
        PgDump dump = with("exec sleep 30", Duration.ofMillis(300));

        assertThatThrownBy(() -> dump.dumpTo(new ByteArrayOutputStream()))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("did not finish");
    }

    /** A dump that says nothing and never ends: the output read must not hold the timeout back. */
    @Test
    void stopsASilentFileDumpAtItsTimeout() throws IOException {
        PgDump dump = with("exec sleep 30", Duration.ofMillis(300));

        assertTimeoutPreemptively(
                Duration.ofSeconds(10),
                () -> assertThatThrownBy(() -> dump.dumpTo(directory.resolve("out.dump")))
                        .isInstanceOf(IOException.class)
                        .hasMessageContaining("did not finish"));
    }

    @Test
    void namesAMissingBinary() throws IOException {
        PgDump dump = with("true", Duration.ofSeconds(10));
        Files.delete(directory.resolve("fake-pg-dump"));

        assertThatThrownBy(() -> dump.dumpTo(new ByteArrayOutputStream()))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("Could not run");
        assertThatThrownBy(() -> dump.dumpTo(directory.resolve("x")))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("Could not run");
    }
}
