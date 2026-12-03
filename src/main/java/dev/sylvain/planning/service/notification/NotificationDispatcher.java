package dev.sylvain.planning.service.notification;

import dev.sylvain.planning.service.EditionContext;
import dev.sylvain.planning.service.mail.MailDeliveryOutcome;
import dev.sylvain.planning.service.mail.MailFailureCategory;
import dev.sylvain.planning.service.mail.MailMetrics;
import dev.sylvain.planning.service.mail.MailTemplates;
import dev.sylvain.planning.service.push.PushChannel;
import dev.sylvain.planning.service.push.PushKind;
import io.quarkus.logging.Log;
import io.quarkus.mailer.Mailer;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.util.Optional;

/**
 * Delivers every {@link Notification} fired in the application, and owns the
 * one policy that goes with them: <b>best-effort</b>. A notification decorates
 * a business operation that has already happened — a demande submitted, a
 * decision taken, a solve finished — so a broken SMTP server must never roll
 * it back. The failure is logged, loudly, and stops there.
 *
 * <p>That policy used to be re-implemented by hand at each call site (a
 * {@code try/catch (RuntimeException)} around every send, in five services);
 * it is now stated once, and business code cannot forget it because it no
 * longer sends anything — it fires a fact.</p>
 *
 * <p>Deliberately a <b>synchronous</b> {@code @Observes} rather than
 * {@code @ObservesAsync}: the notification must be attempted within the
 * operation that caused it, so "the solve is done" and "the admin was told"
 * stay causally ordered and observable from the same call — the end-to-end
 * tests assert on the mailbox right after the HTTP call returns. Isolation is
 * not lost by being synchronous, it is simply written here instead of being
 * delegated to the container.</p>
 *
 * <p><b>Only the active edition speaks</b> (ADR 0072). A notification born in
 * an edition that is not the active one — a swap decided while preparing next
 * year, a solve finished on a draft — is dropped here, before anything is
 * written: the people it would reach are those of the edition under way.
 * The instance's own messages (the nightly backup) belong to no edition and
 * always go; {@link #editionScoped} says which is which, exhaustively.</p>
 *
 * <p>Explicit admin sends do <b>not</b> go through here: sending an animateur
 * their planning, or an espace access code, must fail loudly so the caller can
 * report who could not be reached. Those stay direct calls on
 * {@code MailService}.</p>
 */
@ApplicationScoped
public class NotificationDispatcher {

    private final Mailer mailer;

    private final NotificationWriter redacteur;

    private final MailTemplates templates;

    private final MailMetrics metrics;

    private final EditionContext editionContext;

    private final PushChannel push;

    /** The mail path alone, without the push channel: what the unit tests of the wording build. */
    NotificationDispatcher(
            Mailer mailer,
            NotificationWriter redacteur,
            MailTemplates templates,
            MailMetrics metrics,
            EditionContext editionContext) {
        this(mailer, redacteur, templates, metrics, editionContext, PushChannel.NONE);
    }

    @Inject
    public NotificationDispatcher(
            Mailer mailer,
            NotificationWriter redacteur,
            MailTemplates templates,
            MailMetrics metrics,
            EditionContext editionContext,
            PushChannel push) {
        this.push = push;
        this.editionContext = editionContext;
        this.mailer = mailer;
        this.redacteur = redacteur;
        this.templates = templates;
        this.metrics = metrics;
    }

    /**
     * The observer every fired {@link Notification} reaches. Its outcome is
     * dropped on purpose: whoever fired a fact does not wait for a mail.
     */
    void surNotification(@Observes Notification notification) {
        deliver(notification);
    }

    /**
     * Writes and sends one notification now, and says what became of it —
     * for the two nightly jobs, which must not count as reminded somebody
     * whose mail never left, and must leave an alert instead.
     *
     * <p>Still best-effort: nothing is thrown, whatever happens. The outcome
     * is <b>returned</b> rather than propagated, so a caller learns of a
     * failure without the policy of {@code site/src/docs/comprendre/taches-de-fond-et-notifications.md} changing —
     * the operation it reports on stands either way. The outcome is also
     * recorded against the animateur by {@link MailMetrics} when the
     * notification names one ({@link Notification.ToAnimateur}).</p>
     *
     * <p>The single {@code catch} of the whole notification path, and it wraps
     * writing as well as sending: whatever goes wrong between "a demande was
     * submitted" and "someone was told" must not reach the caller, who already
     * committed the operation being announced.</p>
     *
     * @return empty when there was nobody to write to — no address on the
     *         fiche, no admin address configured, nothing to say
     */
    public Optional<MailDeliveryOutcome> deliver(Notification notification) {
        String animateurId =
                notification instanceof Notification.ToAnimateur toAnimateur ? toAnimateur.animateurId() : null;
        try {
            String editionId = editionScoped(notification) ? editionContext.editionIdCourant() : null;
            if (editionId != null && !editionContext.isActive(editionId)) {
                Log.infof(
                        "Notification %s dropped: its edition is not the active one",
                        notification.getClass().getSimpleName());
                return Optional.empty();
            }
            // The same fact on the push channel, before the mail and apart from it: a person with
            // no address still has a phone, and a mail that fails must not silence the push.
            if (notification instanceof Notification.ToAnimateur toAnimateur) {
                pushKind(notification).ifPresent(kind -> push.notify(toAnimateur.animateurId(), kind));
            }
            Optional<MailDraft> draft = redacteur.rediger(notification, editionId);
            if (draft.isEmpty()) {
                return Optional.empty();
            }
            MailDraft courrier = draft.get();
            metrics.send(
                    mailer,
                    courrier.template(),
                    templates.toMail(courrier.destinataire(), courrier.sujet(), courrier.corps(), courrier.html()),
                    animateurId);
            return Optional.of(MailDeliveryOutcome.SENT);
        } catch (RuntimeException e) {
            MailDeliveryOutcome failed = MailDeliveryOutcome.failed(e);
            MailFailureCategory.logFailure(
                    e,
                    "Notification %s could not be delivered",
                    notification.getClass().getSimpleName());
            return Optional.of(failed);
        }
    }

    /**
     * What a notification says on the push channel, when it says anything: the
     * day-before reminder, and the organisation's answer to an absence a person
     * reported (filed or recorded). Everything else — a swap, a collection, a
     * backup — is mail only. A switch without {@code default}, so a new case
     * does not compile until somebody decides whether a phone hears of it.
     */
    static Optional<PushKind> pushKind(Notification notification) {
        return switch (notification) {
            case Notification.RappelVeille _ -> Optional.of(PushKind.RAPPEL_VEILLE);
            case Notification.AbsenceReportFiled _, Notification.AbsenceReportAccepted _ ->
                Optional.of(PushKind.REPONSE_SIGNALEMENT);
            case Notification.TargetSolicited _,
                    Notification.DemandeDeclinee _,
                    Notification.DemandesSoumises _,
                    Notification.DeclarationSoumise _,
                    Notification.EmpechementSignale _,
                    Notification.RetardAnnonce _,
                    Notification.CarpoolValidated _,
                    Notification.ResolutionTerminee _,
                    Notification.RelanceConfirmation _,
                    Notification.RelanceCollecte _,
                    Notification.PendingEchanges _,
                    Notification.BackupFailed _,
                    Notification.BackupRecovered _,
                    Notification.PurgeAnnoncee _,
                    Notification.WeatherAlert _,
                    Notification.WeatherUnreachable _,
                    Notification.ReplacementApplied _,
                    Notification.SwapArbitrated _,
                    Notification.ConsigneChanged _,
                    Notification.ResumeStandDemain _,
                    Notification.PublicationStandChangee _,
                    Notification.MailBatchFailed _ -> Optional.empty();
        };
    }

    /**
     * Whether the notification belongs to the edition it was fired in — every
     * one but the instance's own messages. A switch without {@code default},
     * so a new case does not compile until somebody decides.
     */
    static boolean editionScoped(Notification notification) {
        return switch (notification) {
            // The edition announced is, by definition, not the active one: the instance speaks.
            case Notification.BackupFailed _, Notification.BackupRecovered _, Notification.PurgeAnnoncee _ -> false;
            case Notification.TargetSolicited _,
                    Notification.DemandeDeclinee _,
                    Notification.DemandesSoumises _,
                    Notification.DeclarationSoumise _,
                    Notification.EmpechementSignale _,
                    Notification.RetardAnnonce _,
                    Notification.AbsenceReportFiled _,
                    Notification.AbsenceReportAccepted _,
                    Notification.CarpoolValidated _,
                    Notification.ResolutionTerminee _,
                    Notification.RappelVeille _,
                    Notification.RelanceConfirmation _,
                    Notification.RelanceCollecte _,
                    Notification.PendingEchanges _,
                    // The weather is read for the active edition only, and the
                    // alert speaks of that edition's dates and places.
                    Notification.WeatherAlert _,
                    Notification.WeatherUnreachable _,
                    Notification.ReplacementApplied _,
                    Notification.SwapArbitrated _,
                    Notification.ConsigneChanged _,
                    Notification.ResumeStandDemain _,
                    Notification.PublicationStandChangee _,
                    Notification.MailBatchFailed _ -> true;
        };
    }
}
