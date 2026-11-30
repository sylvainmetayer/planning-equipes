package dev.sylvain.planning.service.publication;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/**
 * The instance's mail cadence: at most {@code planning.mail.max-per-minute}
 * mails of a <b>publication</b> per minute, spread evenly (one every
 * 60 / limit seconds, the first at once). Without a limit — the default —
 * {@link #await()} returns at once and a publication is synchronous.
 *
 * <p>Only the publication asks for it. The access code of the espace, the test
 * mail and the account mails never wait, and the reminder, the team message,
 * the individual send and the invitation to declare are not paced in this
 * version: a code that waits a quarter of an hour is unusable.</p>
 *
 * <p>shortcut: the next free slot lives in memory, which is right for the one
 * instance the application is; a restart forgets it and the first mail leaves
 * at once.</p>
 */
@ApplicationScoped
public class MailPacer {

    /** Waits for {@code nanos}; a seam so the tests keep a simulated clock. */
    @FunctionalInterface
    interface Sleeper {
        void sleep(long nanos) throws InterruptedException;
    }

    private final int perMinute;

    private final LongSupplier nanoClock;

    private final Sleeper sleeper;

    private long nextSlot;

    private boolean started;

    @Inject
    public MailPacer(@ConfigProperty(name = "planning.mail.max-per-minute", defaultValue = "0") int perMinute) {
        this(perMinute, System::nanoTime, nanos -> TimeUnit.NANOSECONDS.sleep(nanos));
    }

    MailPacer(int perMinute, LongSupplier nanoClock, Sleeper sleeper) {
        if (perMinute < 0) {
            throw new IllegalStateException(
                    "MAIL_MAX_PER_MINUTE must be 0 (no limit) or a number of mails per minute above 0, not "
                            + perMinute);
        }
        this.perMinute = perMinute;
        this.nanoClock = nanoClock;
        this.sleeper = sleeper;
    }

    public boolean enabled() {
        return perMinute > 0;
    }

    /** Blocks until the next mail may leave; an interruption (a shutdown) stops the send with an exception. */
    public synchronized void await() {
        if (!enabled()) {
            return;
        }
        long now = nanoClock.getAsLong();
        if (!started || now > nextSlot) {
            started = true;
            nextSlot = now;
        }
        long wait = nextSlot - now;
        nextSlot += TimeUnit.MINUTES.toNanos(1) / perMinute;
        if (wait > 0) {
            try {
                sleeper.sleep(wait);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("The paced send was interrupted", e);
            }
        }
    }
}
