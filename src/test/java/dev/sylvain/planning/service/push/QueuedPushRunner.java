package dev.sylvain.planning.service.push;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * The runner of the tests: work runs inline, and what the application asks to
 * run <em>later</em> — a retry, the end of a one-minute window — waits until the
 * test says the delay has passed. No thread, no sleep, no flaky test.
 */
@Alternative
@Priority(1)
@ApplicationScoped
public class QueuedPushRunner implements PushRunner {

    private static final List<Runnable> LATER = new ArrayList<>();

    private static final List<Duration> DELAYS = new ArrayList<>();

    @Override
    public void run(Runnable task) {
        task.run();
    }

    @Override
    public synchronized void runLater(Runnable task, Duration delay) {
        LATER.add(task);
        DELAYS.add(delay);
    }

    /** Runs everything that was deferred, including what that work defers in turn; says how many ran. */
    public static int elapse() {
        int ran = 0;
        while (true) {
            Runnable next;
            synchronized (QueuedPushRunner.class) {
                if (LATER.isEmpty()) {
                    return ran;
                }
                next = LATER.removeFirst();
            }
            next.run();
            ran++;
        }
    }

    /** How long the application asked to wait, in the order it asked, since the last {@link #reset()}. */
    public static synchronized List<Duration> delays() {
        return List.copyOf(DELAYS);
    }

    public static synchronized void reset() {
        LATER.clear();
        DELAYS.clear();
    }
}
