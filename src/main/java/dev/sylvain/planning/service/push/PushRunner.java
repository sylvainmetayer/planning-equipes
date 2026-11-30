package dev.sylvain.planning.service.push;

import java.time.Duration;

/**
 * Where push work runs: off the caller's thread — a notification is a
 * decoration of an operation that already happened, and a mail must never wait
 * for a push service — now or after a delay. The one implementation is a
 * small scheduled pool; the tests replace it with one that runs inline.
 */
public interface PushRunner {

    void run(Runnable task);

    void runLater(Runnable task, Duration delay);
}
