package dev.sylvain.planning.service.push;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Keeps a burst to one notification per person and per minute. The first fact
 * of a window leaves at once; the others that arrive before the window ends
 * wait, and leave together when it does — one message that says « several
 * things », not five buzzes. At a jour J, when a plan is published and a
 * reminder and an answer fall within a minute of each other, this is what
 * keeps a phone from ringing like an alarm.
 *
 * <p>Pure: a clock, a timer and a sink are given, nothing else. A map of
 * windows in memory — a restart forgets them, which costs at worst one extra
 * message.</p>
 */
final class PushCoalescer {

    /** Who a window belongs to. */
    record Key(String editionId, String animateurId) {}

    /** Where the facts of a window go. */
    interface Sink {
        void send(Key key, Set<PushKind> kinds);
    }

    /** Runs something later; the production one is a scheduled executor. */
    interface Timer {
        void later(Runnable task, Duration delay);
    }

    private static final class Window {
        Instant start;
        final Set<PushKind> pending = EnumSet.noneOf(PushKind.class);
        boolean flushScheduled;

        Window(Instant start) {
            this.start = start;
        }
    }

    /** Past this many windows, the ones that have ended are dropped on the next offer. */
    private static final int SWEEP_ABOVE = 1_000;

    private final Clock clock;

    private final Duration window;

    private final Sink sink;

    private final Timer timer;

    private final Map<Key, Window> windows = new HashMap<>();

    PushCoalescer(Clock clock, Duration window, Sink sink, Timer timer) {
        this.clock = clock;
        this.window = window;
        this.sink = sink;
        this.timer = timer;
    }

    void offer(Key key, PushKind kind) {
        Set<PushKind> now = null;
        synchronized (this) {
            Instant at = clock.instant();
            if (windows.size() > SWEEP_ABOVE) {
                windows.values().removeIf(w -> !w.flushScheduled && !at.isBefore(w.start.plus(window)));
            }
            Window current = windows.get(key);
            if (current == null || (!current.flushScheduled && !at.isBefore(current.start.plus(window)))) {
                windows.put(key, new Window(at));
                now = EnumSet.of(kind);
            } else {
                current.pending.add(kind);
                if (!current.flushScheduled) {
                    current.flushScheduled = true;
                    timer.later(() -> flush(key), Duration.between(at, current.start.plus(window)));
                }
            }
        }
        if (now != null) {
            sink.send(key, now);
        }
    }

    private void flush(Key key) {
        Set<PushKind> due;
        synchronized (this) {
            Window current = windows.get(key);
            if (current == null || current.pending.isEmpty()) {
                return;
            }
            due = EnumSet.copyOf(current.pending);
            current.pending.clear();
            current.flushScheduled = false;
            // What leaves now opens the next window, so a third wave waits its turn too.
            current.start = clock.instant();
        }
        sink.send(key, due);
    }
}
