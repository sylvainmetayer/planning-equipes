package dev.sylvain.planning.service.solve;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** A finished solve waits for a database that is down, and never for ever. */
class SolvePipelineDatabaseWaitTest {

    private static final Duration PAUSE = Duration.ofMillis(5);

    private final AtomicInteger probes = new AtomicInteger();

    private Runnable downFor(int tries) {
        return () -> {
            if (probes.incrementAndGet() <= tries) {
                throw new IllegalStateException("connection refused");
            }
        };
    }

    @Test
    void goes_on_as_soon_as_the_database_answers() {
        SolvePipeline.awaitDatabase(downFor(3), () -> false, Duration.ofMinutes(1), PAUSE);
        assertEquals(4, probes.get());
    }

    @Test
    void stops_waiting_at_the_limit() {
        SolvePipeline.awaitDatabase(downFor(Integer.MAX_VALUE), () -> false, Duration.ofMillis(50), PAUSE);
        assertTrue(probes.get() >= 1);
    }

    @Test
    void stops_waiting_when_the_server_goes_down() {
        SolvePipeline.awaitDatabase(downFor(Integer.MAX_VALUE), () -> probes.get() >= 2, Duration.ofMinutes(1), PAUSE);
        assertEquals(2, probes.get());
    }

    @Test
    void an_interrupted_wait_leaves_the_thread_interrupted() {
        SolvePipeline.awaitDatabase(
                () -> {
                    probes.incrementAndGet();
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("connection refused");
                },
                () -> false,
                Duration.ofMinutes(1),
                PAUSE);
        assertTrue(Thread.interrupted());
        assertEquals(1, probes.get());
    }
}
