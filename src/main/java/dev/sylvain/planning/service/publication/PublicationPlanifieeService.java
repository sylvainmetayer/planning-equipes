package dev.sylvain.planning.service.publication;

import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.edition.RequiresActiveEdition;
import dev.sylvain.planning.service.journal.JournalActionService;
import dev.sylvain.planning.service.publication.PublicationPlanifieeRepository.Etat;
import dev.sylvain.planning.service.publication.PublicationPlanifieeRepository.Planifiee;
import dev.sylvain.planning.service.solve.PlanSnapshotService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.jboss.logging.Logger;

/**
 * « Prévenir plus tard »: the plan is published at once, and the messages leave
 * at the time the organiser chose rather than at the click, so that 150 people
 * are not woken at 23 h.
 *
 * <p>Nothing here is scheduled by itself: the hourly sweep of the nightly
 * notifications wakes {@link PublicationPlanifieeJob}, which asks this service
 * for what is due. The send goes through {@link PlanPublicationService} like
 * any publication — the same ledger, the same progress, the same failure
 * report — with the one difference that it reads the plan in force <b>at that
 * time</b>: republishing before the time changes what is announced, not how many
 * messages leave.</p>
 */
@ApplicationScoped
public class PublicationPlanifieeService {

    /** How far ahead a send can be planned. */
    public static final Duration HORIZON = Duration.ofDays(7);

    /** Past this lateness (a server that was down) a send is signalled as missed instead of leaving. */
    public static final Duration GRACE = Duration.ofHours(12);

    /** A claim older than this is a send that died with its server. */
    static final Duration STALE_CLAIM = Duration.ofMinutes(30);

    /** The least margin for a time to count as « in the future ». */
    private static final Duration MARGIN = Duration.ofMinutes(1);

    private static final Logger LOG = Logger.getLogger(PublicationPlanifieeService.class);

    /**
     * What the Diffuser screen shows of the planned send.
     *
     * @param planifiee the latest planned send, {@code null} when there never was one
     * @param fuseau    the instance's zone, the one the time is read and written in
     */
    public record EtatPlanifie(@Schema(nullable = true) Planifiee planifiee, String fuseau) {}

    private final PublicationPlanifieeRepository repository;

    private final PlanPublicationService publication;

    private final JournalActionService journal;

    private final String zone;

    @Inject
    public PublicationPlanifieeService(
            PublicationPlanifieeRepository repository,
            PlanPublicationService publication,
            JournalActionService journal,
            @ConfigProperty(name = "planning.notifications.zone") String zone) {
        this.repository = repository;
        this.publication = publication;
        this.journal = journal;
        this.zone = zone;
    }

    /** The zone the instance reads its hours in — the notifications' one. */
    public ZoneId zoneId() {
        try {
            return ZoneId.of(zone);
        } catch (RuntimeException _) {
            return ZoneId.systemDefault();
        }
    }

    /**
     * The instant a wall-clock time of the instance's zone is: a time that
     * does not exist (spring forward) moves to the first one that does, one
     * that exists twice (fall back) is the first of the two.
     */
    public static Instant instantOf(LocalDateTime quand, ZoneId zone) {
        return ZonedDateTime.ofLocal(quand, zone, null).toInstant();
    }

    /** The planned send of the current edition, as the screen shows it. */
    public EtatPlanifie etat() {
        return new EtatPlanifie(repository.latest().orElse(null), zoneId().getId());
    }

    /**
     * Publishes now and plans the messages for {@code quand}.
     *
     * @param quand  a wall-clock time in the instance's zone: the hour typed is
     *               the hour read back, whatever the clock changes in between
     *               (a time that does not exist on a spring-forward night moves
     *               to the first one that does; one that exists twice on an
     *               autumn night is the first)
     * @param cibles the only people to write to, {@code null} for everybody
     * @throws BusinessError.Invalid when the time is not in the next seven days
     */
    @RequiresActiveEdition
    public EtatPlanifie planifier(LocalDateTime quand, List<String> cibles) {
        if (quand == null) {
            throw new BusinessError.Invalid("L'heure d'envoi est obligatoire.");
        }
        Instant envoyerLe = instantOf(quand, zoneId());
        Instant now = Instant.now();
        if (envoyerLe.isBefore(now.plus(MARGIN))) {
            throw new BusinessError.Invalid("L'heure d'envoi doit être dans le futur.");
        }
        if (envoyerLe.isAfter(now.plus(HORIZON))) {
            throw new BusinessError.Invalid("L'heure d'envoi doit tomber dans les 7 prochains jours.");
        }
        PlanSnapshotService.SnapshotMeta meta = publication.publishWithoutSending(cibles);
        repository.planify(meta.id(), envoyerLe, cibles);
        return etat();
    }

    /** Whether the pending send would write to {@code animateurId} if it left now. */
    public boolean concerns(Planifiee planifiee, String animateurId) {
        return planifiee.etat() == Etat.EN_ATTENTE
                && publication.pendingRecipients(planifiee.cibles()).contains(animateurId);
    }

    /** Withdraws the pending send; the plan stays published and nobody is written to. */
    @RequiresActiveEdition
    public EtatPlanifie cancel() {
        if (!repository.cancel()) {
            throw new BusinessError.Conflict("Aucun envoi planifié n'est en attente.");
        }
        return etat();
    }

    /** « Envoyer maintenant »: carries the pending send out at once. */
    @RequiresActiveEdition
    public EtatPlanifie sendNow() {
        refuseWhileSending();
        Instant now = Instant.now();
        Planifiee due = repository
                .claim(now, true, now.minus(STALE_CLAIM))
                .orElseThrow(() -> new BusinessError.Conflict("Aucun envoi planifié n'est en attente."))
                .row();
        carryOut(due);
        return etat();
    }

    /**
     * The send of the active edition whose time has come, if any. Called by the
     * hourly sweep, inside the edition; claimed in the database first, so two
     * sweeps never both send it.
     *
     * @return how many people were written to
     */
    public int sendDue(Instant now) {
        // Left pending for the next sweep: claiming it now would strand it behind a publication under way.
        if (publication.progression().enCours()) {
            return 0;
        }
        Optional<PublicationPlanifieeRepository.Claimed> claimed = repository.claim(now, false, now.minus(STALE_CLAIM));
        if (claimed.isEmpty()) {
            return 0;
        }
        Planifiee due = claimed.get().row();
        // A send already begun carries on whatever the time: its grace was spent writing to people.
        boolean begun = claimed.get().fond() || claimed.get().resumed();
        if (!begun && due.envoyerLe().plus(GRACE).isBefore(now)) {
            repository.finish(due.id(), Etat.MANQUEE, null, null);
            journal.recordSystemAction("PUBLICATION_PLANIFIEE_MANQUEE", null);
            LOG.warnf("The planned publication of %s was missed by more than %s", due.envoyerLe(), GRACE);
            return 0;
        }
        return carryOut(due);
    }

    private void refuseWhileSending() {
        if (publication.progression().enCours()) {
            throw new BusinessError.Conflict("Une publication est en cours d'envoi : attendez qu'elle se termine.");
        }
    }

    /** Closes, as « annulé : édition inactive », the send whose time came on an edition that is not active. */
    public int cancelDueIfInactive(Instant now) {
        return repository.cancelDueOfInactiveEdition(now, now.minus(STALE_CLAIM));
    }

    /** With a cadence limit the send leaves in the background; without one, here and now. */
    private int carryOut(Planifiee due) {
        if (publication.paced()) {
            publication.carryOutInBackground(due);
            return 0;
        }
        return publication.carryOut(due);
    }

    /**
     * After a restart, with a cadence limit: a send the previous run left under way is given back and
     * resumed in the background; who was already written to is in the ledger, so nobody is written twice.
     * The 30 minutes of the stale-claim rule are not waited for: nothing else sends from this instance.
     */
    public void resumeAfterRestart() {
        repository.reopen(null);
        sendDue(Instant.now());
    }
}
