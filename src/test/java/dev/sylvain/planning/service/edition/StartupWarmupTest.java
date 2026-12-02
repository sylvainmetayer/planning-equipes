package dev.sylvain.planning.service.edition;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/** The start-up read never holds the boot. */
class StartupWarmupTest {

    @Test
    void theBootReturnsWhileTheReadIsStillRunning() throws InterruptedException {
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch started = new CountDownLatch(1);

        long before = System.nanoTime();
        Thread warmup = StartupWarmup.inBackground(() -> {
            started.countDown();
            try {
                release.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        long returnedAfterMillis = (System.nanoTime() - before) / 1_000_000;

        try {
            assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(warmup.isAlive()).isTrue();
            assertThat(warmup.isDaemon())
                    .as("never keeps the JVM up at shutdown")
                    .isTrue();
            assertThat(returnedAfterMillis).isLessThan(1_000);
        } finally {
            release.countDown();
            warmup.join(5_000);
        }
        assertThat(warmup.isAlive()).isFalse();
    }
}
