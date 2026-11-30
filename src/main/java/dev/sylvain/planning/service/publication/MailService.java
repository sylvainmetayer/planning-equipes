package dev.sylvain.planning.service.publication;

import dev.sylvain.planning.service.ProductName;
import dev.sylvain.planning.service.edition.RequiresActiveEdition;
import dev.sylvain.planning.service.mail.MailMetrics;
import dev.sylvain.planning.service.mail.MailTemplates;
import dev.sylvain.planning.service.mail.MailTemplates.MailContent;
import dev.sylvain.planning.service.publication.PublicationDiffService.Vacation;
import io.quarkus.mailer.Mailer;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The mails an administrator <b>asks for</b>, and only those: sending an
 * animateur their individual planning, sending an espace access code, inviting
 * the animateurs to declare their availability, reminding the silent ones by
 * hand from the Animateurs page, sending the test mail of the Débogage screen.
 *
 * <p>What these have in common — and what separates them from every
 * notification of
 * {@link dev.sylvain.planning.service.notification} — is that
 * <b>a failure must propagate</b>. The mail is not decorating an operation
 * here, it <i>is</i> the operation: without it the animateur has no code and
 * cannot get in, or the admin believes a planning was delivered that never
 * left. The caller reports who could not be reached, so nothing is swallowed.
 *
 * <p>Everything that is best-effort — échange notifications, end-of-solve —
 * fires a
 * {@link dev.sylvain.planning.service.notification.Notification}
 * instead, whose delivery policy lives in one place. Adding a
 * {@code notifierXxx} method here would recreate the fork this split removed:
 * two opposite failure policies behind identically-shaped methods, with no way
 * to tell from the signature which one you were calling.</p>
 *
 * <p>Every send to an animateur names them by id, which {@link MailMetrics}
 * records with the outcome — sent, or failed and why — so the Animateurs page
 * can tell a failed mail from a silence. Recording does not change the policy
 * above: the failure is recorded <i>and</i> propagated.</p>
 *
 * <p>The wording lives in {@code resources/templates/mail/}, one text and one
 * HTML template per mail (see {@link MailTemplates}); this class names the
 * template, hands it its values, and attaches what goes with it.</p>
 */
@ApplicationScoped
public class MailService {

    /** Template value: the animateur's first name, which every mail to one of them opens with. */
    private static final String KEY_PRENOM = "prenom";

    private static final String INDIVIDUAL_PLANNING = "mail/planning-individuel";
    private static final String PUBLISHED_PLANNING = "mail/planning-publie";
    private static final String ACCESS_CODE = "mail/code-acces";
    /**
     * The invitation to declare one's availabilities. Public because the
     * nightly reminder of the collection reads who it reached from
     * {@code envoi_mail}, which records sends under this template.
     */
    public static final String AVAILABILITY_INVITATION = "mail/invitation-declaration";

    /** The organisation's free message to the team; public for the same reason as the invitation. */
    public static final String TEAM_MESSAGE = "mail/message-equipe";

    private static final String TEST_MAIL = "mail/test";
    private static final String ACCOUNT_LINK = "mail/compte-lien";
    private static final String ACCOUNT_CODE = "mail/compte-code";
    private static final String ACCOUNT_CHANGED = "mail/compte-modifie";

    private final Mailer mailer;

    private final AdminAddress adminAddress;

    /**
     * Every subject opens with the product name of this deployment: the first
     * thing an animateur reads in their inbox must be the service they signed
     * up with, not the software vendor's.
     */
    private final ProductName productName;

    private final MailTemplates templates;

    /** Every send goes through it, so every send is counted by its template. */
    private final MailMetrics metrics;

    @Inject
    public MailService(
            Mailer mailer,
            AdminAddress adminAddress,
            ProductName productName,
            MailTemplates templates,
            MailMetrics metrics) {
        this.mailer = mailer;
        this.adminAddress = adminAddress;
        this.productName = productName;
        this.templates = templates;
        this.metrics = metrics;
    }

    /**
     * The seat a person starts with, worded for the first sentence of a mail
     * so that it reads without opening the attachment.
     *
     * @param jour  « mardi 10/08 »
     * @param heure « 9h » or « 9h30 »
     */
    public record PremierCreneau(String jour, String heure, String stand) {

        /** {@code null} for nobody's seat: the sentence is then left out of the mail. */
        public static PremierCreneau of(Vacation vacation) {
            if (vacation == null) {
                return null;
            }
            String stand = vacation.standNom() == null || vacation.standNom().isBlank()
                    ? vacation.standId()
                    : vacation.standNom();
            return new PremierCreneau(
                    PublicationDiffService.libelleJour(vacation.date()),
                    PublicationDiffService.libelleHeure(vacation.debut()),
                    stand);
        }
    }

    /** The template values of the first-seat sentence, absent when there is none. */
    private static Map<String, Object> premierCreneau(PremierCreneau premier) {
        return MailTemplates.values(
                "premierJour", premier == null ? null : premier.jour(),
                "premiereHeure", premier == null ? null : premier.heure(),
                "premierStand", premier == null ? null : premier.stand());
    }

    /**
     * Sends one animateur their individual planning: the PDF attached, the
     * espace link in the body.
     */
    @RequiresActiveEdition
    public void sendIndividualPlanning(
            String animateurId,
            String emailAnimateur,
            String prenom,
            String lienEspace,
            PremierCreneau premier,
            byte[] pdf,
            String fileName) {
        Map<String, Object> values = premierCreneau(premier);
        values.put(KEY_PRENOM, blankToNull(prenom));
        values.put("lienEspace", blankToNull(lienEspace));
        MailContent content =
                templates.render(INDIVIDUAL_PLANNING, productName.subject("votre planning est prêt"), values);
        metrics.send(
                mailer,
                INDIVIDUAL_PLANNING,
                templates.toMail(emailAnimateur, content).addAttachment(fileName, pdf, "application/pdf"),
                animateurId);
    }

    /**
     * What the mail announcing a publication says, around the attached planning.
     *
     * @param premiereDiffusion nothing was ever published to this person, so
     *                          their whole planning is the news; the change
     *                          list is then their planning, not a list of
     *                          corrections, and is left out of the body
     * @param changements       one sentence per moved vacation, in reading order
     * @param demandes          where their échange requests stand, if any
     * @param jours             the days those changes belong to, which the subject names
     * @param premierCreneau    their first seat, {@code null} when they hold none
     * @param journeesModifiees the days of their planning a consigne governs
     *                          (issue #4), each with its motif — an arrêté is
     *                          the one reason a vacation moves that the person
     *                          must hear, not just see
     */
    public record PlanningPublie(
            String prenom,
            String lienEspace,
            boolean premiereDiffusion,
            List<String> changements,
            List<String> demandes,
            List<String> journeesModifiees,
            List<LocalDate> jours,
            PremierCreneau premierCreneau) {}

    private static List<String> orEmpty(List<String> lignes) {
        return lignes == null ? List.of() : lignes;
    }

    /**
     * Sends one animateur the planning that has just been published, and what
     * changed for <b>them</b> since the last one (issue #245).
     *
     * <p>The lines are computed and reviewed upstream: the admin saw exactly
     * these sentences on screen before clicking Publier. Nothing is worded
     * here beyond the frame around them — a mail that says what moved is worth
     * more than a PDF redelivered without a word.</p>
     *
     * @param message what the mail says around the attached planning
     */
    @RequiresActiveEdition
    public void sendPlanningPublie(
            String animateurId, String emailAnimateur, byte[] pdf, String fileName, PlanningPublie message) {
        Map<String, Object> values = premierCreneau(message.premierCreneau());
        values.put(KEY_PRENOM, blankToNull(message.prenom()));
        values.put("lienEspace", blankToNull(message.lienEspace()));
        values.put("premiereDiffusion", message.premiereDiffusion());
        values.put("changements", orEmpty(message.changements()));
        values.put("demandes", orEmpty(message.demandes()));
        values.put("journeesModifiees", orEmpty(message.journeesModifiees()));
        MailContent content = templates.render(
                PUBLISHED_PLANNING,
                productName.subject(
                        message.premiereDiffusion() ? "votre planning est prêt" : subjectChanged(message.jours())),
                values);
        metrics.send(
                mailer,
                PUBLISHED_PLANNING,
                templates.toMail(emailAnimateur, content).addAttachment(fileName, pdf, "application/pdf"),
                animateurId);
    }

    /**
     * The attachment's name: dated, ASCII, and carrying nobody's name — the mail
     * is already theirs, and a file saved from it travels without that context.
     * Two sends on two days are two files instead of one overwriting the other.
     */
    public static String planningAttachmentName(LocalDate day) {
        return "planning-" + day + ".pdf";
    }

    /** « votre planning a changé : mardi 10/08 », two days named at most, the rest counted. */
    static String subjectChanged(List<LocalDate> jours) {
        if (jours == null || jours.isEmpty()) {
            return "votre planning est à jour";
        }
        String first = PublicationDiffService.libelleJour(jours.get(0));
        return "votre planning a changé : "
                + switch (jours.size()) {
                    case 1 -> first;
                    case 2 -> first + " et " + PublicationDiffService.libelleJour(jours.get(1));
                    default -> first + " et " + (jours.size() - 1) + " autres jours";
                };
    }

    /**
     * Sends the espace access code — the second factor of the espace animateur.
     *
     * @param lienEspace the espace the code opens, {@code null} without a public URL
     * @param expireLe   when the code stops working, said as an hour rather than as a duration
     */
    @RequiresActiveEdition
    public void sendAccessCode(
            String animateurId,
            String emailAnimateur,
            String prenom,
            String code,
            String lienEspace,
            Instant expireLe) {
        MailContent content = templates.render(
                ACCESS_CODE,
                productName.subject("votre code d'accès"),
                MailTemplates.values(
                        KEY_PRENOM,
                        blankToNull(prenom),
                        "code",
                        code,
                        "lienEspace",
                        blankToNull(lienEspace),
                        "jusqua",
                        PublicationDiffService.libelleHeure(LocalTime.ofInstant(expireLe, templates.zone()))));
        metrics.send(mailer, ACCESS_CODE, templates.toMail(emailAnimateur, content), animateurId);
    }

    /**
     * Invites one animateur to declare their availability from their espace
     * (issue #291), on a collection window the admin has just opened.
     *
     * <p>An explicit administration action, ticked on the opening dialog, so it
     * belongs here rather than in the notifications: it is indispensable on the
     * first round and merely tiresome on a reopening, and the caller reports
     * who could not be reached.</p>
     *
     * @param lienDeclaration the declaration tab of their espace, built by
     *                        {@link ApplicationLinks} — never concatenated
     * @param debut           first day of the window, {@code null} when the
     *                        admin set no bound
     * @param fin             last day of the window, {@code null} likewise
     */
    @RequiresActiveEdition
    public void sendInvitationDeclaration(
            String animateurId,
            String emailAnimateur,
            String prenom,
            String lienDeclaration,
            LocalDate debut,
            LocalDate fin) {
        MailContent content = templates.render(
                AVAILABILITY_INVITATION,
                productName.subject("vos disponibilités sont attendues"),
                MailTemplates.values(
                        KEY_PRENOM,
                        blankToNull(prenom),
                        "lienDeclaration",
                        lienDeclaration,
                        "fenetre",
                        describeFenetre(debut, fin)));
        metrics.send(mailer, AVAILABILITY_INVITATION, templates.toMail(emailAnimateur, content), animateurId);
    }

    /** The window in one sentence, {@code null} when the admin bounded neither end. */
    private static String describeFenetre(LocalDate debut, LocalDate fin) {
        if (debut == null && fin == null) {
            return null;
        }
        if (debut == null) {
            return "Vous avez jusqu'au " + fin + " pour répondre.";
        }
        if (fin == null) {
            return "La collecte est ouverte depuis le " + debut + ".";
        }
        return "La collecte est ouverte du " + debut + " au " + fin + ".";
    }

    /**
     * Reminds one animateur, by hand, that their published planning is still
     * waiting for their « J'ai lu et je serai là » (issue #504).
     *
     * <p>The same words as the nightly reminder — {@link RelanceConfirmationMail}
     * renders both — but not the same policy: the night is best-effort and
     * swallows a failed send, while this one is an organiser clicking
     * « Relancer maintenant » the day before the event, so a failure
     * <b>propagates</b> and {@link RelanceManuelleService} reports it by id.
     * That difference in policy is exactly why it lives here and not as a
     * {@code Notification}.</p>
     */
    @RequiresActiveEdition
    public void sendRelanceConfirmation(String animateurId, String emailAnimateur, String prenom, String lienEspace) {
        MailContent content = RelanceConfirmationMail.render(templates, productName, prenom, lienEspace);
        metrics.send(mailer, RelanceConfirmationMail.TEMPLATE, templates.toMail(emailAnimateur, content), animateurId);
    }

    /**
     * Writes the organisation's own words to one animateur (« les portes ouvrent
     * à 8 h 30 »). The text is free and leaves as typed, escaped in the HTML part;
     * it is rendered into the mail and kept nowhere else: {@code envoi_mail}
     * records the outcome of the send, never what it said.
     *
     * <p>An explicit send of an organiser: a failure <b>propagates</b>, and
     * {@code MessageEquipeService} reports who could not be reached.</p>
     *
     * @param objet the organiser's subject, on one line
     * @param texte the text, paragraphs separated by a blank line
     */
    @RequiresActiveEdition
    public void sendTeamMessage(
            String animateurId, String emailAnimateur, String prenom, String objet, String texte, String lienEspace) {
        MailContent content = templates.render(
                TEAM_MESSAGE,
                productName.subject(objet),
                MailTemplates.values(
                        KEY_PRENOM,
                        blankToNull(prenom),
                        "objet",
                        objet,
                        "texte",
                        texte,
                        "paragraphes",
                        paragraphs(texte),
                        "lienEspace",
                        blankToNull(lienEspace)));
        metrics.send(mailer, TEAM_MESSAGE, templates.toMail(emailAnimateur, content), animateurId);
    }

    /** The text cut at its blank lines, each paragraph into its lines: what the HTML part lays out. */
    static List<List<String>> paragraphs(String texte) {
        List<List<String>> paragraphs = new ArrayList<>();
        for (String bloc : texte.replace("\r\n", "\n").split("\n[ \t]*\n")) {
            List<String> lines = bloc.strip().lines().map(String::strip).toList();
            if (!lines.isEmpty()) {
                paragraphs.add(lines);
            }
        }
        return paragraphs;
    }

    /**
     * Sends a local account the link to choose its password: an invitation
     * (the admin added it) or a reset. The failure propagates when an admin
     * asked for it; the caller of the public « forgot my password » swallows it.
     *
     * @param link     built by {@code ApplicationLinks}, the single-use token in it
     * @param validity how long it holds, in words (« 72 heures »)
     */
    public void sendAccountLink(String to, String nom, String link, String validity, boolean invitation) {
        MailContent content = templates.render(
                ACCOUNT_LINK,
                productName.subject(invitation ? "choisissez votre mot de passe" : "nouveau mot de passe"),
                MailTemplates.values(
                        "nom", blankToNull(nom),
                        "lien", link,
                        "duree", validity,
                        "invitation", invitation,
                        "produit", productName.value()));
        metrics.send(mailer, ACCOUNT_LINK, templates.toMail(to, content));
    }

    /** Tells the owner that the password of their account was just changed: the one thing an intruder cannot hide. */
    public void sendPasswordChanged(String to, String nom) {
        MailContent content = templates.render(
                ACCOUNT_CHANGED,
                productName.subject("votre mot de passe a été changé"),
                MailTemplates.values("nom", blankToNull(nom), "produit", productName.value()));
        metrics.send(mailer, ACCOUNT_CHANGED, templates.toMail(to, content));
    }

    /** Sends the six-digit code that ends a local sign-in: the mailbox is the second factor. */
    public void sendAccountCode(String to, String nom, String code) {
        MailContent content = templates.render(
                ACCOUNT_CODE,
                productName.subject("votre code de connexion"),
                MailTemplates.values("nom", blankToNull(nom), "code", code));
        metrics.send(mailer, ACCOUNT_CODE, templates.toMail(to, content));
    }

    /**
     * Sends a test mail to the admin address. The whole point of the Débogage
     * button is to surface a broken SMTP setup, so this propagates like the
     * two above.
     */
    public String sendTestMail() {
        String destinataire = adminAddress
                .resolue()
                .orElseThrow(() ->
                        new IllegalStateException("Aucune adresse e-mail administrateur configurée (MAIL_ADMIN)."));
        MailContent content = templates.render(
                TEST_MAIL,
                productName.subject("mail de test"),
                MailTemplates.values(
                        "horodatage", ZonedDateTime.now(ZoneId.systemDefault()).toString()));
        metrics.send(mailer, TEST_MAIL, templates.toMail(destinataire, content));
        return destinataire;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
