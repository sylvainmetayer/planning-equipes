package dev.sylvain.planning.service.notification;

import dev.sylvain.planning.domain.DemandeEchange;
import dev.sylvain.planning.service.ProductName;
import dev.sylvain.planning.service.espace.ApplicationLinks;
import dev.sylvain.planning.service.mail.MailTemplates;
import dev.sylvain.planning.service.mail.MailTemplates.MailContent;
import dev.sylvain.planning.service.publication.AdminAddress;
import dev.sylvain.planning.service.publication.PublicationDiffService;
import dev.sylvain.planning.service.publication.RelanceConfirmationMail;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Turns a {@link Notification} into the {@link MailDraft} that says it — the
 * only place that decides who is told and under which subject, and a pure
 * function of the notification plus the configuration: no transport, no I/O,
 * no exception handling. The body itself is a pair of Qute templates under
 * {@code resources/templates/mail/}, rendered by {@link MailTemplates}: this
 * class names the template and hands it its values.
 *
 * <p>An empty result means "nobody to tell": no admin address configured, or
 * an animateur with no address on their fiche. That is a normal outcome, not a
 * failure — they still see everything in their espace.</p>
 *
 * <p>The dispatch is an exhaustive {@code switch} over the sealed
 * {@link Notification} hierarchy, deliberately without a {@code default}: a new
 * notification does not compile until its case — and so its template — exists.</p>
 */
@ApplicationScoped
public class NotificationWriter {

    /** Template value: how many items the mail is about. */
    private static final String KEY_NOMBRE = "nombre";

    /** Template value: the name of the edition the mail is about. */
    private static final String KEY_EDITION = "edition";

    // Template values: the seat, the reason, the first name and the espace link.
    private static final String KEY_POSTE = "poste";
    private static final String KEY_MOTIF = "motif";
    private static final String KEY_PRENOM = "prenom";
    private static final String KEY_LIEN_ESPACE = "lienEspace";

    /** A date with its year, for what is read months ahead: « 12 janvier 2027 ». */
    private static final DateTimeFormatter DATE_COMPLETE = DateTimeFormatter.ofPattern("d MMMM uuuu", Locale.FRENCH);

    /**
     * « samedi 11 juillet » — the same way a planning is read aloud.
     *
     * <p>Package-private rather than private: {@code RappelVeilleJob} words the
     * same day in the alert it leaves on the recent messages of the home screen, and two
     * definitions would drift into a mail saying « samedi 11 juillet » next to
     * an alert saying « 2026-07-11 ».</p>
     */
    static final DateTimeFormatter JOUR = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRENCH);

    private final AdminAddress adminAddress;

    private final ApplicationLinks liens;

    /** Every subject opens with the deployment's own name, never the vendor's. */
    private final ProductName productName;

    private final MailTemplates templates;

    @Inject
    public NotificationWriter(
            AdminAddress adminAddress, ApplicationLinks liens, ProductName productName, MailTemplates templates) {
        this.adminAddress = adminAddress;
        this.liens = liens;
        this.productName = productName;
        this.templates = templates;
    }

    /** The mail of a notification that names no edition: an instance's own, or a test's. */
    public Optional<MailDraft> rediger(Notification notification) {
        return rediger(notification, null);
    }

    /**
     * The mail of {@code notification}, fired in {@code editionId}: every link
     * to an admin screen names that edition ({@link ApplicationLinks#inEdition}),
     * so a reader whose browser works in another one is asked before switching.
     */
    public Optional<MailDraft> rediger(Notification notification, String editionId) {
        return switch (notification) {
            case Notification.TargetSolicited n -> targetSolicited(n);
            case Notification.DemandeDeclinee n -> demandeDeclinee(n);
            case Notification.DemandesSoumises n -> demandesSoumises(n, editionId);
            case Notification.DeclarationSoumise n -> declarationSoumise(n, editionId);
            case Notification.EmpechementSignale n -> empechementSignale(n, editionId);
            case Notification.RetardAnnonce n -> retardAnnonce(n, editionId);
            case Notification.AbsenceReportFiled n -> absenceReportFiled(n);
            case Notification.AbsenceReportAccepted n -> absenceReportAccepted(n);
            case Notification.CarpoolValidated n -> carpoolValidated(n);
            case Notification.ResolutionTerminee n -> resolutionTerminee(n, editionId);
            case Notification.RappelVeille n -> rappelVeille(n);
            case Notification.RelanceConfirmation n -> relanceConfirmation(n);
            case Notification.RelanceCollecte n -> relanceCollecte(n);
            case Notification.PendingEchanges n -> pendingEchanges(n, editionId);
            case Notification.BackupFailed n -> backupFailed(n);
            case Notification.BackupRecovered n -> backupRecovered(n);
            case Notification.PurgeAnnoncee n -> purgeAnnoncee(n);
            case Notification.WeatherAlert n -> weatherAlert(n, editionId);
            case Notification.WeatherUnreachable n -> weatherUnreachable(n, editionId);
            case Notification.ResumeStandDemain n -> resumeStandDemain(n);
            case Notification.PublicationStandChangee n -> publicationStandChangee(n);
            // Facts for the webhooks alone: nobody is mailed about them.
            case Notification.ReplacementApplied _,
                    Notification.SwapArbitrated _,
                    Notification.ConsigneChanged _,
                    Notification.MailBatchFailed _ -> Optional.empty();
        };
    }

    private Optional<MailDraft> declarationSoumise(Notification.DeclarationSoumise n, String editionId) {
        Optional<String> admin = adminAddress.resolue();
        if (admin.isEmpty()) {
            return Optional.empty();
        }
        String sujet = productName.subject("déclaration de disponibilités de " + n.animateurNomComplet());
        return Optional.of(draft(
                admin.get(),
                "mail/declaration-soumise",
                sujet,
                MailTemplates.values(
                        "nom", n.animateurNomComplet(),
                        "joursIndisponibles", n.joursIndisponibles(),
                        "souhaits", n.souhaits(),
                        "lien",
                                ApplicationLinks.inEdition(
                                        liens.disponibilitesScreen().orElse(null), editionId))));
    }

    /**
     * An absence reported from an espace: the organisation hears it at once,
     * with the day, the seat and the reason when one was chosen, and where to
     * repair it.
     */
    private Optional<MailDraft> empechementSignale(Notification.EmpechementSignale n, String editionId) {
        Optional<String> admin = adminAddress.resolue();
        if (admin.isEmpty()) {
            return Optional.empty();
        }
        String sujet = productName.subject("empêchement signalé par " + n.animateurNomComplet());
        return Optional.of(draft(
                admin.get(),
                "mail/empechement-signale",
                sujet,
                MailTemplates.values(
                        "nom",
                        n.animateurNomComplet(),
                        "jour",
                        JOUR.format(n.jour()),
                        KEY_POSTE,
                        n.poste(),
                        KEY_MOTIF,
                        n.motif(),
                        "lien",
                        ApplicationLinks.inEdition(liens.jourScreen().orElse(null), editionId))));
    }

    /** A late arrival announced from an espace: the organisation hears it, worded as what it is. */
    private Optional<MailDraft> retardAnnonce(Notification.RetardAnnonce n, String editionId) {
        Optional<String> admin = adminAddress.resolue();
        if (admin.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(draft(
                admin.get(),
                "mail/retard-annonce",
                productName.subject("retard annoncé par " + n.animateurNomComplet()),
                MailTemplates.values(
                        "nom",
                        n.animateurNomComplet(),
                        "jour",
                        JOUR.format(n.jour()),
                        KEY_POSTE,
                        n.poste(),
                        "minutes",
                        n.delayMinutes(),
                        "lien",
                        ApplicationLinks.inEdition(liens.jourScreen().orElse(null), editionId))));
    }

    /** The one who reported an absence hears it was filed, and that their planning was left as it was. */
    private Optional<MailDraft> absenceReportFiled(Notification.AbsenceReportFiled n) {
        if (withoutRecipient(n.email())) {
            return Optional.empty();
        }
        return Optional.of(draft(
                n.email(),
                "mail/signalement-classe",
                productName.subject("votre signalement a été classé"),
                MailTemplates.values(
                        KEY_PRENOM,
                        blankToNull(n.prenom()),
                        "jour",
                        JOUR.format(n.jour()),
                        KEY_POSTE,
                        n.poste(),
                        KEY_LIEN_ESPACE,
                        n.espaceLink())));
    }

    /** The one who reported an absence hears it was recorded: they are no longer expected there. */
    private Optional<MailDraft> absenceReportAccepted(Notification.AbsenceReportAccepted n) {
        if (withoutRecipient(n.email())) {
            return Optional.empty();
        }
        return Optional.of(draft(
                n.email(),
                "mail/signalement-accepte",
                productName.subject("votre absence est prise en compte"),
                MailTemplates.values(
                        KEY_PRENOM,
                        blankToNull(n.prenom()),
                        "jour",
                        JOUR.format(n.jour()),
                        KEY_POSTE,
                        n.poste(),
                        KEY_LIEN_ESPACE,
                        n.espaceLink())));
    }

    /**
     * Each member of a validated covoiturage hears it from the organisation:
     * the group now binds them all, and changing it is no longer theirs to do.
     */
    private Optional<MailDraft> carpoolValidated(Notification.CarpoolValidated n) {
        if (withoutRecipient(n.email())) {
            return Optional.empty();
        }
        return Optional.of(draft(
                n.email(),
                "mail/covoiturage-valide",
                productName.subject("votre arrivée groupée est validée"),
                MailTemplates.values(
                        KEY_PRENOM,
                        blankToNull(n.prenom()),
                        "coequipiers",
                        String.join(", ", n.teammates()),
                        KEY_LIEN_ESPACE,
                        n.espaceLink())));
    }

    /**
     * The day-before reminder. Repeats the seats of the <b>published</b> plan
     * and nothing else: a reminder that announced a change would be a
     * publication in disguise, sent at night, with nobody having reviewed it.
     */
    private Optional<MailDraft> rappelVeille(Notification.RappelVeille n) {
        if (withoutRecipient(n.email()) || n.postes().isEmpty()) {
            return Optional.empty();
        }
        String sujet =
                productName.subject("demain, " + PublicationDiffService.libelleJour(n.date()) + " : on vous attend");
        return Optional.of(draft(
                n.email(),
                "mail/rappel-veille",
                sujet,
                MailTemplates.values(
                        KEY_PRENOM,
                        blankToNull(n.prenom()),
                        "jour",
                        JOUR.format(n.date()),
                        "postes",
                        n.postes(),
                        KEY_LIEN_ESPACE,
                        n.lienEspace())));
    }

    /**
     * One reminder, never a series: the RELANCE status is what makes it the last.
     *
     * <p>Worded by {@link RelanceConfirmationMail}, shared with the manual
     * reminder of {@code MailService}: the night and the hand send the same
     * text, only their failure policies differ.</p>
     */
    private Optional<MailDraft> relanceConfirmation(Notification.RelanceConfirmation n) {
        if (withoutRecipient(n.email())) {
            return Optional.empty();
        }
        MailContent content = RelanceConfirmationMail.render(templates, productName, n.prenom(), n.lienEspace());
        return Optional.of(new MailDraft(
                n.email(), content.subject(), content.text(), content.html(), RelanceConfirmationMail.TEMPLATE));
    }

    /**
     * The collection closes soon and nothing was declared: the deadline, and
     * where to declare. Says neither what the others did nor how many are
     * late — it is written to one person about their own answer.
     */
    private Optional<MailDraft> relanceCollecte(Notification.RelanceCollecte n) {
        if (withoutRecipient(n.email())) {
            return Optional.empty();
        }
        return Optional.of(draft(
                n.email(),
                "mail/relance-collecte",
                productName.subject("vos disponibilités sont attendues avant le " + JOUR.format(n.fin())),
                MailTemplates.values(
                        KEY_PRENOM,
                        blankToNull(n.prenom()),
                        "fin",
                        JOUR.format(n.fin()),
                        KEY_LIEN_ESPACE,
                        n.lienEspace())));
    }

    /**
     * Counted, never named: the admin has to know a queue is ageing, and the
     * Échanges screen — one click away — is where the people are.
     */
    private Optional<MailDraft> pendingEchanges(Notification.PendingEchanges n, String editionId) {
        Optional<String> admin = adminAddress.resolue();
        if (admin.isEmpty() || n.nombre() <= 0) {
            return Optional.empty();
        }
        String sujet = productName.subject(
                n.nombre() == 1
                        ? "une demande d'échange attend une décision"
                        : n.nombre() + " demandes d'échange attendent une décision");
        return Optional.of(draft(
                admin.get(),
                "mail/echanges-en-attente",
                sujet,
                MailTemplates.values(
                        KEY_NOMBRE,
                        n.nombre(),
                        "joursMax",
                        n.joursMax(),
                        "lien",
                        ApplicationLinks.inEdition(liens.echangesScreen().orElse(null), editionId))));
    }

    private Optional<MailDraft> targetSolicited(Notification.TargetSolicited n) {
        if (withoutRecipient(n.emailCible())) {
            return Optional.empty();
        }
        String sujet = productName.subject(n.demandeurNomComplet()
                + (n.nombre() == 1 ? " vous propose un échange de créneau" : " vous propose des échanges de créneaux"));
        List<Map<String, Object>> echanges = n.echanges().stream()
                .map(echange -> MailTemplates.values("offre", echange.offre(), "contre", echange.contre()))
                .toList();
        return Optional.of(draft(
                n.emailCible(),
                "mail/echange-propose",
                sujet,
                MailTemplates.values(
                        "demandeur",
                        n.demandeurNomComplet(),
                        KEY_NOMBRE,
                        n.nombre(),
                        "echanges",
                        echanges,
                        KEY_LIEN_ESPACE,
                        n.espaceLink())));
    }

    private Optional<MailDraft> demandeDeclinee(Notification.DemandeDeclinee n) {
        if (withoutRecipient(n.emailDemandeur())) {
            return Optional.empty();
        }
        return Optional.of(draft(
                n.emailDemandeur(),
                "mail/echange-decline",
                productName.subject("votre demande d'échange a été déclinée"),
                MailTemplates.values(
                        "cible",
                        n.cibleNomComplet(),
                        "libelleCreneau",
                        n.libelleCreneau(),
                        KEY_LIEN_ESPACE,
                        n.espaceLink())));
    }

    private Optional<MailDraft> demandesSoumises(Notification.DemandesSoumises n, String editionId) {
        List<DemandeEchange> demandes = n.demandes();
        Optional<String> admin = adminAddress.resolue();
        if (admin.isEmpty() || demandes.isEmpty()) {
            return Optional.empty();
        }
        String sujet = productName.subject(
                demandes.size() == 1
                        ? "nouvelle demande d'échange de " + n.demandeurNomComplet()
                        : demandes.size() + " nouvelles demandes d'échange de " + n.demandeurNomComplet());
        long infaisables = demandes.stream()
                .filter(demande -> Boolean.FALSE.equals(demande.getPrevalidationOk()))
                .count();
        return Optional.of(draft(
                admin.get(),
                "mail/demandes-soumises",
                sujet,
                MailTemplates.values(
                        "demandeur",
                        n.demandeurNomComplet(),
                        KEY_NOMBRE,
                        demandes.size(),
                        "infaisables",
                        infaisables,
                        "lien",
                        ApplicationLinks.inEdition(liens.echangesScreen().orElse(null), editionId))));
    }

    private Optional<MailDraft> resolutionTerminee(Notification.ResolutionTerminee n, String editionId) {
        Optional<String> admin = adminAddress.resolue();
        if (admin.isEmpty() || !n.mailRequested()) {
            return Optional.empty();
        }
        String etat = n.faisable() ? "planning faisable" : "planning NON faisable";
        String sujet = productName.subject("calcul terminé sur « " + n.editionNom() + " » : " + etat);
        return Optional.of(draft(
                admin.get(),
                "mail/resolution-terminee",
                sujet,
                MailTemplates.values(
                        KEY_EDITION,
                        n.editionNom(),
                        "faisable",
                        n.faisable(),
                        "lien",
                        ApplicationLinks.inEdition(liens.problemesScreen().orElse(null), editionId))));
    }

    /** « 8 mars 2026 à 04:00 », in the zone the backup runs in. */
    private static final DateTimeFormatter HORODATAGE =
            DateTimeFormatter.ofPattern("d MMMM yyyy 'à' HH:mm", Locale.FRENCH);

    /**
     * Written for the person who must act, before anything else: when it
     * failed, why, since when nothing has been saved, and where to look. The
     * reason is the one the screen shows; it names no path beyond the backup
     * directory, which is already on that screen.
     */
    private Optional<MailDraft> backupFailed(Notification.BackupFailed n) {
        Optional<String> admin = adminAddress.resolue();
        if (admin.isEmpty()) {
            return Optional.empty();
        }
        String sujet = productName.subject(
                n.consecutiveFailures() > 1
                        ? "échec de la sauvegarde nocturne (" + n.consecutiveFailures() + " nuits consécutives)"
                        : "échec de la sauvegarde nocturne");
        return Optional.of(draft(
                admin.get(),
                "mail/sauvegarde-echouee",
                sujet,
                MailTemplates.values(
                        "tentative", HORODATAGE.format(n.attemptedAt()),
                        "raison", n.reason() == null || n.reason().isBlank() ? "raison inconnue" : n.reason(),
                        "dernierSucces", n.lastSuccessAt() == null ? null : HORODATAGE.format(n.lastSuccessAt()),
                        "echecs", n.consecutiveFailures(),
                        "lien", liens.parametresGlobauxScreen().orElse(null))));
    }

    /** The thirty days' notice before an edition is purged: the edition's name and the day, nothing else. */
    private Optional<MailDraft> purgeAnnoncee(Notification.PurgeAnnoncee n) {
        Optional<String> admin = adminAddress.resolue();
        if (admin.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(draft(
                admin.get(),
                "mail/purge-annoncee",
                productName.subject(
                        "l'édition « " + n.editionNom() + " » sera purgée le " + DATE_COMPLETE.format(n.purgeLe())),
                MailTemplates.values(
                        KEY_EDITION,
                        n.editionNom(),
                        "purgeLe",
                        DATE_COMPLETE.format(n.purgeLe()),
                        "lien",
                        liens.parametresGlobauxScreen().orElse(null))));
    }

    private Optional<MailDraft> backupRecovered(Notification.BackupRecovered n) {
        Optional<String> admin = adminAddress.resolue();
        if (admin.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(draft(
                admin.get(),
                "mail/sauvegarde-retablie",
                productName.subject("la sauvegarde nocturne est rétablie"),
                MailTemplates.values(
                        "tentative", HORODATAGE.format(n.attemptedAt()),
                        "fichier", n.file(),
                        "echecs", n.failuresBefore(),
                        "lien", liens.parametresGlobauxScreen().orElse(null))));
    }

    /**
     * The morning's weather alerts, one line each with the consignes screen of
     * its date — a suggestion: the mail says that nothing was applied. The
     * Open-Meteo attribution travels with the data, as its licence asks.
     */
    private Optional<MailDraft> weatherAlert(Notification.WeatherAlert n, String editionId) {
        Optional<String> admin = adminAddress.resolue();
        if (admin.isEmpty() || n.lines().isEmpty()) {
            return Optional.empty();
        }
        List<Map<String, Object>> alertes = n.lines().stream()
                .map(line -> MailTemplates.values(
                        "libelle", line.label(), "lien", ApplicationLinks.inEdition(line.link(), editionId)))
                .toList();
        String sujet = productName.subject(
                n.lines().size() == 1
                        ? "alerte météo sur « " + n.editionNom() + " »"
                        : n.lines().size() + " alertes météo sur « " + n.editionNom() + " »");
        return Optional.of(draft(
                admin.get(),
                "mail/alerte-meteo",
                sujet,
                MailTemplates.values(
                        KEY_EDITION, n.editionNom(), KEY_NOMBRE, n.lines().size(), "alertes", alertes)));
    }

    private Optional<MailDraft> weatherUnreachable(Notification.WeatherUnreachable n, String editionId) {
        Optional<String> admin = adminAddress.resolue();
        if (admin.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(draft(
                admin.get(),
                "mail/meteo-injoignable",
                productName.subject("le service météo ne répond plus"),
                MailTemplates.values(
                        KEY_EDITION,
                        n.editionNom(),
                        "depuis",
                        JOUR.format(n.since()),
                        "erreur",
                        n.error() == null || n.error().isBlank() ? "raison inconnue" : n.error(),
                        "lien",
                        ApplicationLinks.inEdition(liens.parametresMeteoScreen().orElse(null), editionId))));
    }

    private Optional<MailDraft> resumeStandDemain(Notification.ResumeStandDemain n) {
        if (withoutRecipient(n.email()) || n.stands().isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(draft(
                n.email(),
                "mail/resume-stand",
                productName.subject("votre stand demain, " + PublicationDiffService.libelleJour(n.jour())),
                MailTemplates.values(
                        KEY_PRENOM,
                        blankToNull(n.nom()),
                        "jour",
                        JOUR.format(n.jour()),
                        "stands",
                        n.stands(),
                        "lien",
                        n.lien())));
    }

    private Optional<MailDraft> publicationStandChangee(Notification.PublicationStandChangee n) {
        if (withoutRecipient(n.email()) || n.stands().isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(draft(
                n.email(),
                "mail/stand-modifie",
                productName.subject("le planning de votre stand a changé"),
                MailTemplates.values(KEY_PRENOM, blankToNull(n.nom()), "stands", n.stands(), "lien", n.lien())));
    }

    private MailDraft draft(String destinataire, String template, String sujet, Map<String, Object> values) {
        MailContent content = templates.render(template, sujet, values);
        return new MailDraft(destinataire, content.subject(), content.text(), content.html(), template);
    }

    private static boolean withoutRecipient(String email) {
        return email == null || email.isBlank();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
