package dev.sylvain.planning.service.edition;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.sylvain.planning.config.ConfigRetention;
import dev.sylvain.planning.domain.Edition;
import dev.sylvain.planning.domain.EditionPhase;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.EditionContext;
import dev.sylvain.planning.service.journal.ConservationJournalRepository;
import dev.sylvain.planning.service.journal.ConservationNature;
import dev.sylvain.planning.service.notification.JournalNotificationsRepository;
import dev.sylvain.planning.service.notification.JournalNotificationsRepository.Type;
import dev.sylvain.planning.service.notification.Notification;
import dev.sylvain.planning.service.notification.NotificationDispatcher;
import dev.sylvain.planning.service.referentiel.CreneauRepository;
import dev.sylvain.planning.service.referentiel.CreneauRepository.DateBounds;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jboss.logging.Logger;

/**
 * The retention of the editions (ADR 0145): an edition is deleted whole, as the
 * Delete button of the Éditions screen does it, once {@code EDITION_RETENTION}
 * has elapsed since its <b>last timeslot</b> — the dates of an edition are
 * derived, never stored. Four guards, each one a way to delete what must not be:
 *
 * <ul>
 *   <li><b>Unset means nothing</b>: with no retention, nothing is ever purged.</li>
 *   <li><b>The active edition is never purged</b>, whatever its dates, nor one still in
 *       <b>preparation</b>: only signalled.</li>
 *   <li><b>An edition with no timeslot has no dates</b>: never purged, only
 *       said in the log.</li>
 *   <li><b>Nothing is purged unannounced</b>: thirty days before, the card
 *       « Prêt pour l'événement » shows it and the administrators are mailed,
 *       once — claimed in {@link JournalNotificationsRepository} first, never
 *       read-then-acted. The purge falls due on the later of the expiry and
 *       thirty days after that notice, so a retention set on old editions
 *       announces before it deletes.</li>
 * </ul>
 *
 * <p>A refusal of the Delete path (an edition a computation still works on, the
 * last remaining one) leaves the edition for the next run: it is logged, never
 * forced.</p>
 */
@ApplicationScoped
public class EditionConservationService {

    private static final Logger LOG = Logger.getLogger(EditionConservationService.class);

    /** How far ahead of its purge an edition is announced. */
    public static final Duration NOTICE = Duration.ofDays(30);

    /** An edition that will be purged, and the day. */
    public record Announcement(String editionId, String editionNom, LocalDate purgeLe) {}

    /** What one sweep did. */
    public record Outcome(int announced, int purged) {}

    private final EditionService editions;

    private final EditionRepository editionRepository;

    private final EditionContext editionContext;

    private final CreneauRepository creneaux;

    private final JournalNotificationsRepository notices;

    private final ConservationJournalRepository journal;

    private final NotificationDispatcher notifications;

    private final ObjectMapper mapper;

    private final Optional<Duration> retention;

    @Inject
    public EditionConservationService(
            EditionService editions,
            EditionRepository editionRepository,
            EditionContext editionContext,
            CreneauRepository creneaux,
            JournalNotificationsRepository notices,
            ConservationJournalRepository journal,
            NotificationDispatcher notifications,
            ObjectMapper mapper,
            ConfigRetention config) {
        this.editions = editions;
        this.editionRepository = editionRepository;
        this.editionContext = editionContext;
        this.creneaux = creneaux;
        this.notices = notices;
        this.journal = journal;
        this.notifications = notifications;
        this.mapper = mapper;
        this.retention = config.edition();
    }

    /** Refuses to start on a retention outside its bounds, rather than trimming it in silence. */
    void verifyRetention(@Observes StartupEvent startup) {
        ConfigRetention.checked("planning.retention.edition", retention);
    }

    public Optional<Duration> retention() {
        return retention;
    }

    /** The day {@code lastDay}'s edition outlives its retention. */
    static LocalDate expiry(LocalDate lastDay, Duration retention) {
        return lastDay.plusDays(retention.toDays());
    }

    /** What the sweep knows of one candidate: where it stands against its notice. */
    private record Candidate(Edition edition, LocalDate expiry, Optional<Instant> noticedAt) {

        boolean inNotice(LocalDate today) {
            return !today.isBefore(expiry.minusDays(NOTICE.toDays()));
        }

        /** The later of the expiry and thirty days after the notice (or after today, when none went yet). */
        LocalDate dueOn(LocalDate today, ZoneId zone) {
            LocalDate noticed =
                    noticedAt.map(at -> at.atZone(zone).toLocalDate()).orElse(today);
            LocalDate afterNotice = noticed.plusDays(NOTICE.toDays());
            return afterNotice.isAfter(expiry) ? afterNotice : expiry;
        }
    }

    /** The editions in their notice window, from the stored state alone: reads, writes nothing. */
    private List<Candidate> candidates(LocalDate today, boolean say) {
        if (retention.isEmpty()) {
            return List.of();
        }
        List<Candidate> found = new ArrayList<>();
        for (Edition edition : editions.listEditions()) {
            if (edition.isActive()) {
                continue;
            }
            // Still being prepared (a copy of last year's, never activated): its dates are not an event's.
            if (edition.getPhase() == EditionPhase.PREPARATION) {
                if (say) {
                    LOG.warnf("Edition %s is still in preparation: it is never purged", edition.getId());
                }
                continue;
            }
            Optional<DateBounds> bounds = editionContext.executeIn(edition.getId(), creneaux::dateBounds);
            if (bounds.isEmpty()) {
                if (say) {
                    LOG.warnf("Edition %s has no timeslot, so no date: it is never purged", edition.getId());
                }
                continue;
            }
            LocalDate expiry = expiry(bounds.get().last(), retention.get());
            Optional<Instant> noticedAt = editionContext.executeIn(
                    edition.getId(), () -> notices.claimedAt(Type.PURGE_ANNONCEE, expiry.toString()));
            Candidate candidate = new Candidate(edition, expiry, noticedAt);
            if (candidate.inNotice(today)) {
                found.add(candidate);
            }
        }
        return found;
    }

    /** The editions announced for purge, with the day each falls due — what the readiness card shows. */
    public List<Announcement> announced(LocalDate today, ZoneId zone) {
        return candidates(today, false).stream()
                .map(c -> new Announcement(c.edition().getId(), c.edition().getNom(), c.dueOn(today, zone)))
                .toList();
    }

    /**
     * One sweep: announces what enters its window, purges what has fallen due.
     * Each edition on its own, a failure on one leaving the others to go on.
     */
    public Outcome run(LocalDate today, ZoneId zone) {
        int announced = 0;
        int purged = 0;
        for (Candidate candidate : candidates(today, true)) {
            String id = candidate.edition().getId();
            try {
                if (candidate.noticedAt().isEmpty()) {
                    if (announce(candidate)) {
                        announced++;
                    }
                } else if (!today.isBefore(candidate.dueOn(today, zone))) {
                    purged += purge(id) ? 1 : 0;
                }
            } catch (RuntimeException e) {
                // By id, never by name: the exception below may quote a row.
                LOG.errorf(e, "The retention of edition %s could not be applied; the next run tries again", id);
            }
        }
        return new Outcome(announced, purged);
    }

    /**
     * Claims the notice and writes it; the thirty days start only once a notice
     * really went out. A mail that FAILED gives the claim back, so the next
     * sweep tries again. When nobody can be written to (no administrator
     * address), the claim stays: the readiness card is then the notice.
     */
    private boolean announce(Candidate candidate) {
        String id = candidate.edition().getId();
        String key = candidate.expiry().toString();
        boolean claimed = editionContext.executeIn(id, () -> notices.claim(Type.PURGE_ANNONCEE, key, null));
        if (!claimed) {
            return false;
        }
        var outcome = notifications.deliver(
                new Notification.PurgeAnnoncee(candidate.edition().getNom(), candidate.expiry()));
        if (outcome.isPresent() && !outcome.get().wasSent()) {
            editionContext.executeIn(id, () -> {
                notices.release(Type.PURGE_ANNONCEE, key);
                return null;
            });
            LOG.warnf("The purge notice of edition %s could not be mailed; the next run tries again", id);
            return false;
        }
        return true;
    }

    private boolean purge(String id) {
        Map<String, Integer> counts = editionContext.executeIn(id, editionRepository::countObjects);
        try {
            editions.delete(id);
        } catch (BusinessError e) {
            LOG.warnf(
                    "Edition %s is past its retention but its deletion is refused, left for the next run: %s",
                    id, e.getMessage());
            return false;
        }
        int total = counts.values().stream().mapToInt(Integer::intValue).sum();
        LOG.infof("Edition %s purged after its retention (%d objects)", id, total);
        try {
            journal.append(ConservationNature.EDITION_PURGEE, id, total, mapper.writeValueAsString(counts), null);
        } catch (JsonProcessingException | RuntimeException e) {
            LOG.errorf(e, "Edition %s was purged but its line could not be written to the journal: %s", id, counts);
        }
        return true;
    }
}
