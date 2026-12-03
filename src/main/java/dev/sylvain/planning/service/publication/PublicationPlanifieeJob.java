package dev.sylvain.planning.service.publication;

import dev.sylvain.planning.domain.Edition;
import dev.sylvain.planning.service.EditionContext;
import dev.sylvain.planning.service.edition.EditionRepository;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.time.Instant;
import org.jboss.logging.Logger;

/**
 * What the hourly sweep of the nightly notifications does for the planned
 * publications: sends the active edition's one whose time has come, and closes
 * the due ones of the editions that are not active — « annulé : édition
 * inactive » — since nothing may leave from them (ADR 0072).
 *
 * <p>Not a {@code @Scheduled} of its own: the sweep that already runs every
 * hour wakes it, and a failure is logged rather than propagated, like the rest
 * of that sweep.</p>
 */
@ApplicationScoped
public class PublicationPlanifieeJob {

    private static final Logger LOG = Logger.getLogger(PublicationPlanifieeJob.class);

    private final PublicationPlanifieeService service;

    private final EditionContext editionContext;

    private final EditionRepository editions;

    private final MailPacer pacer;

    @Inject
    public PublicationPlanifieeJob(
            PublicationPlanifieeService service,
            EditionContext editionContext,
            EditionRepository editions,
            MailPacer pacer) {
        this.pacer = pacer;
        this.service = service;
        this.editionContext = editionContext;
        this.editions = editions;
    }

    /**
     * With a cadence limit, a publication that was sending when the application stopped carries on at boot.
     * Without one, nothing changes: the hourly sweep takes a dead claim back once it is stale.
     */
    void resumeAtStartup(@Observes StartupEvent event) {
        if (pacer.enabled()) {
            resume();
        }
    }

    /** Gives back and resumes the active edition's send that a restart cut short. */
    public void resume() {
        try {
            editionContext
                    .activeEditionId()
                    .ifPresent(active -> editionContext.executeIn(active, () -> service.resumeAfterRestart()));
        } catch (RuntimeException e) {
            LOG.errorf(e, "The publication cut short by the restart could not be resumed");
        }
    }

    /** @return how many people the planned send of the active edition wrote to */
    public int run(Instant now) {
        String active = editionContext.activeEditionId().orElse(null);
        int sent = 0;
        for (Edition edition : editions.listEditions()) {
            try {
                if (edition.getId().equals(active)) {
                    sent += editionContext.executeIn(active, () -> service.sendDue(now));
                } else {
                    editionContext.executeIn(edition.getId(), () -> service.cancelDueIfInactive(now));
                }
            } catch (RuntimeException e) {
                LOG.errorf(e, "The planned publications of edition %s could not be carried out", edition.getId());
            }
        }
        return sent;
    }
}
