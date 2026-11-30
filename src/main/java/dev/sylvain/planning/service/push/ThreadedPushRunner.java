package dev.sylvain.planning.service.push;

import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.jboss.logging.Logger;

/** Two daemon threads: enough for an event of a few hundred people, and never the caller's. */
@ApplicationScoped
public class ThreadedPushRunner implements PushRunner {

    private static final Logger LOG = Logger.getLogger(ThreadedPushRunner.class);

    private final ScheduledExecutorService pool = Executors.newScheduledThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "web-push");
        thread.setDaemon(true);
        return thread;
    });

    @Override
    public void run(Runnable task) {
        runLater(task, Duration.ZERO);
    }

    @Override
    public void runLater(Runnable task, Duration delay) {
        pool.schedule(
                () -> {
                    try {
                        task.run();
                    } catch (RuntimeException e) {
                        // The sentence only: a push is best-effort and its exception may carry an address.
                        LOG.warnf("A push task failed (%s)", e.getClass().getSimpleName());
                    }
                },
                delay.toMillis(),
                TimeUnit.MILLISECONDS);
    }

    @PreDestroy
    void close() {
        pool.shutdownNow();
    }
}
