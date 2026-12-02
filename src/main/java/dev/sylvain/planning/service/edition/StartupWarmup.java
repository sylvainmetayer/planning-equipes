package dev.sylvain.planning.service.edition;

import dev.sylvain.planning.service.EditionContext;
import io.quarkus.runtime.LaunchMode;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.util.Optional;
import org.jboss.logging.Logger;

/**
 * Reads the active edition's home screen once, right after the boot, so the
 * first organiser to open it after a restart does not pay what a cold JVM
 * builds on a first call: the classes, the score director that derives the
 * analysis of the persisted plan, and the coherence checklist and feasibility
 * check, which then wait in {@code EditionReadCache} for that first visitor.
 *
 * <p>On a thread of its own, at the lowest priority: the boot, and the health
 * check that answers once it is done, never wait for it. Nothing happens
 * without an active edition, and a failure is logged — the first visitor then
 * pays as before. Off under tests, whose boots would otherwise race a read of
 * their own fixtures.</p>
 */
@ApplicationScoped
public class StartupWarmup {

    private static final Logger LOG = Logger.getLogger(StartupWarmup.class);

    private final EditionContext editionContext;

    private final EtatEditionService etat;

    @Inject
    public StartupWarmup(EditionContext editionContext, EtatEditionService etat) {
        this.editionContext = editionContext;
        this.etat = etat;
    }

    void onStart(@Observes StartupEvent startup) {
        if (LaunchMode.current() != LaunchMode.TEST) {
            inBackground(this::warm);
        }
    }

    /** Starts {@code work} and returns at once. */
    static Thread inBackground(Runnable work) {
        return Thread.ofPlatform()
                .daemon()
                .name("planning-warmup")
                .priority(Thread.MIN_PRIORITY)
                .start(work);
    }

    /** One read of the active edition's home screen; nothing without one. */
    void warm() {
        try {
            Optional<String> active = editionContext.activeEditionId();
            if (active.isEmpty()) {
                return;
            }
            long start = System.nanoTime();
            editionContext.executeIn(active.get(), etat::etat);
            LOG.infof(
                    "Home screen of edition %s read ahead in %d ms",
                    active.get(), (System.nanoTime() - start) / 1_000_000);
        } catch (RuntimeException e) {
            LOG.warn("The start-up read of the active edition failed; its first visitor pays it", e);
        }
    }
}
