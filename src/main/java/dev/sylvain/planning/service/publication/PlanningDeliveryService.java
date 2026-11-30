package dev.sylvain.planning.service.publication;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.edition.RequiresActiveEdition;
import dev.sylvain.planning.service.export.PdfTheme;
import dev.sylvain.planning.service.export.PlanningExportService;
import dev.sylvain.planning.service.journal.JournalActionService;
import dev.sylvain.planning.service.publication.PublicationTraceRepository.StatutEnvoi;
import dev.sylvain.planning.service.solve.PlanSnapshotService;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Sends <b>one</b> animateur their individual planning — their PDF as an
 * attachment, the link to their espace in the body.
 *
 * <p>Everything is read server-side from the persisted planning: the planning
 * (potentially huge) never travels through the browser.</p>
 *
 * <p>Unlike the swap notifications, best-effort by nature, this is an explicit
 * administration action: the report says who was reached, who has no address,
 * and whose delivery failed.</p>
 *
 * <p>Sending to everybody used to live here too. Since issue #245 it is
 * {@link PlanPublicationService} instead, and it is no longer « to everybody »:
 * publishing writes to the people whose own schedule moved. What is left here
 * is the individual resend — the way back when one publication mail bounced,
 * and the only send that does not change what is published.</p>
 */
@ApplicationScoped
public class PlanningDeliveryService {

    private final PlanPublieService planPublieService;

    private final PlanningExportService planningExportService;

    private final MailService mailService;

    private final EnvoiPlanningRepository envois;

    private final JournalActionService journal;

    @Inject
    public PlanningDeliveryService(
            PlanPublieService planPublieService,
            PlanningExportService planningExportService,
            MailService mailService,
            EnvoiPlanningRepository envois,
            JournalActionService journal) {
        this.planPublieService = planPublieService;
        this.planningExportService = planningExportService;
        this.mailService = mailService;
        this.envois = envois;
        this.journal = journal;
    }

    /**
     * Outcome of a send: {@code sansEmail} and {@code echecs} carry display
     * names, ready to be shown to the admin as-is.
     */
    public record DeliveryReport(int envoyes, List<String> sansEmail, List<String> echecs) {}

    /**
     * Sends one animateur their planning. A send that failed comes back
     * described rather than as a stack trace: {@code echecs} then carries what
     * to tell the operator, and the resource decides which status carries it.
     *
     * <p>Resends the <b>published</b> plan, not the working one: the PDF must
     * say the same thing as their espace and as the mail they already got.
     * Resending a plan nobody announced would create a second version in
     * circulation, which is the whole problem issue #245 removes.</p>
     *
     * @throws BusinessError.NotFound when the id names nobody in the plan
     * @throws BusinessError.Invalid    when their fiche carries no address, or
     *         when nothing has been published yet
     */
    @RequiresActiveEdition
    public DeliveryReport sendToOneAnimateur(String animateurId) {
        if (planPublieService.jamaisPublie()) {
            throw new BusinessError.Invalid("Le planning n'a pas encore été publié : il n'y a rien à renvoyer.");
        }
        PlanningEvenement planning = planPublieService.planPublie();
        Animateur animateur = planning.getAnimateurs().stream()
                .filter(candidat -> candidat.getId().equals(animateurId))
                .findFirst()
                .orElseThrow(() -> new BusinessError.NotFound("Animateur inconnu : " + animateurId));
        if (!hasAddress(animateur)) {
            // By id, not by name: a refusal now travels to whoever asked, MCP
            // included, and no BusinessError may name a person (issue #529).
            // The screen loses nothing — it is the fiche of that very
            // animateur that carries the button.
            throw new BusinessError.Invalid("L'animateur " + animateurId + " n'a pas d'adresse e-mail sur sa fiche.");
        }
        PlanSnapshotService.SnapshotMeta publiee = planPublieService.lastPublication();
        Long version = publiee == null ? null : publiee.id();
        try {
            send(planning, animateur);
        } catch (RuntimeException e) {
            Log.errorf(e, "Failed to mail the planning of animateur %s", animateur.getId());
            recordResend(animateur.getId(), version, StatutEnvoi.ECHEC, EnvoiPlanningRepository.CauseEchec.of(e));
            // The route's own journal line records the request; this one says
            // it failed, as a failed publication mail does — by id.
            journal.recordAdminFailure("PUBLICATION_ECHEC", animateur.getId());
            return new DeliveryReport(0, List.of(), List.of("Échec de l'envoi à " + animateur.getEmail()));
        }
        recordResend(animateur.getId(), version, StatutEnvoi.ENVOYE, null);
        return new DeliveryReport(1, List.of(), List.of());
    }

    /**
     * Writes the resend to the delivery ledger, so the Diffuser table shows
     * « envoyé » where it showed « échec » — the whole point of resending.
     */
    private void recordResend(
            String animateurId, Long version, StatutEnvoi statut, EnvoiPlanningRepository.CauseEchec cause) {
        envois.recordAll(List.of(new EnvoiPlanningRepository.Envoi(
                animateurId, version, EnvoiPlanningRepository.NatureEnvoi.RENVOI, statut, cause, Instant.now())));
    }

    private static boolean hasAddress(Animateur animateur) {
        return animateur.getEmail() != null && !animateur.getEmail().isBlank();
    }

    private void send(PlanningEvenement planning, Animateur animateur) {
        byte[] pdf = planningExportService.exportAnimateurPdfPublie(planning, animateur.getId());
        mailService.sendIndividualPlanning(
                animateur.getId(),
                animateur.getEmail(),
                animateur.getPrenom(),
                planningExportService.lienEspaceAnimateur(planning, animateur.getId()),
                MailService.PremierCreneau.of(PublicationDiffService.firstVacation(planning, animateur.getId())
                        .orElse(null)),
                pdf,
                MailService.planningAttachmentName(LocalDate.now(PdfTheme.EVENT_ZONE)));
    }
}
