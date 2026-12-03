package dev.sylvain.planning.service.notification;

import dev.sylvain.planning.domain.DemandeEchange;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;

/**
 * Something worth telling someone about, as a fact rather than as an order to
 * send a mail. Business services fire these; they do not know that a mail is
 * what comes out, nor whether anything comes out at all.
 *
 * <p>The type is {@code sealed} on purpose: {@link NotificationWriter}
 * turns a notification into a message with an exhaustive {@code switch} and no
 * {@code default} branch, so adding a case here is a <b>compile error</b>
 * until someone writes what it says. A notification that silently produced no
 * mail is exactly the failure this shape removes.</p>
 *
 * @see NotificationDispatcher for the delivery policy (best-effort, in one place)
 */
public sealed interface Notification {

    /**
     * A notification written to one animateur, who is named by id.
     *
     * <p>The id is what lets the outcome of the send be recorded against the
     * person — sent, or failed and why — without storing the address it went
     * to: the dispatcher reads it here, never by looking an address up in the
     * referential (see {@code MailDeliveryRepository}).</p>
     */
    sealed interface ToAnimateur extends Notification {

        /** The animateur the mail is for. */
        String animateurId();
    }

    /**
     * The colleague a demande targets is waiting for THEIR agreement — the
     * step that spares the admin from asking both sides.
     */
    record TargetSolicited(
            String animateurId,
            String emailCible,
            String demandeurNomComplet,
            int nombre,
            List<ProposedSwap> echanges,
            String espaceLink)
            implements ToAnimateur {}

    /**
     * One swap proposed, worded: the seat the requester gives up and, when the
     * request is directed, the seat of the targeted colleague it asks for.
     */
    record ProposedSwap(String offre, String contre) {}

    /** The targeted colleague declined; the admin never had to arbitrate. */
    record DemandeDeclinee(
            String animateurId, String emailDemandeur, String cibleNomComplet, String libelleCreneau, String espaceLink)
            implements ToAnimateur {}

    /** One or more demandes reached the admin's desk — one notification per batch, not per demande. */
    record DemandesSoumises(String demandeurNomComplet, List<DemandeEchange> demandes) implements Notification {}

    /**
     * An animateur declared their unavailable days and wishes from their
     * espace (issue #291), and the proposal is waiting on the admin's desk.
     *
     * <p>Carries counts rather than the days and the categories themselves:
     * the mail says that something is waiting and where to look at it, the
     * screen says what it contains. A mail is the least protected place these
     * data pass through, and nothing here needs them to do its job.</p>
     */
    record DeclarationSoumise(String animateurNomComplet, int joursIndisponibles, int souhaits)
            implements Notification {}

    /**
     * An animateur reported from their espace that they will not be there —
     * a whole day, or one seat — and the report waits on the day's screen.
     * Told to the organisation at once, without waiting for somebody to open
     * a screen: the seat may start within the hour.
     *
     * @param poste  the seat, worded (« Stand 07 09:00-12:00 »), {@code null}
     *               for a whole day
     * @param motif  the closed-list reason, worded, {@code null} when none was
     *               given — never free text
     */
    record EmpechementSignale(String animateurNomComplet, LocalDate jour, String poste, String motif)
            implements Notification {}

    /**
     * An animateur announced from their espace that they will arrive late on
     * one seat: a declaration, never a presence check. Told to the
     * organisation like an absence, with a wording of its own.
     *
     * @param poste        the seat, worded (« Stand 07 09:00-12:00 »)
     * @param delayMinutes the approximate delay, one of 15, 30, 60 or 120
     */
    record RetardAnnonce(String animateurNomComplet, LocalDate jour, String poste, int delayMinutes)
            implements Notification {}

    /**
     * The organisation filed an absence reported from an espace (« Classer »):
     * told to the one who reported it, so that silence never reads as « it was
     * taken into account ». The plan was left as it stood.
     *
     * @param poste      the seat, worded (« Stand 07 09:00-12:00 »), {@code null}
     *                   for a whole day
     * @param espaceLink their espace, {@code null} when no public URL is
     *                   configured or the fiche carries no token
     */
    record AbsenceReportFiled(
            String animateurId, String email, String prenom, LocalDate jour, String poste, String espaceLink)
            implements ToAnimateur {}

    /**
     * The organisation recorded the absence reported from an espace
     * (« Marquer absent et remplacer »): the one who reported it is no longer
     * expected there, and hears it.
     *
     * @param poste      the seat, worded, {@code null} for a whole day
     * @param espaceLink their espace, {@code null} when none can be printed
     */
    record AbsenceReportAccepted(
            String animateurId, String email, String prenom, LocalDate jour, String poste, String espaceLink)
            implements ToAnimateur {}

    /**
     * The organisation validated a covoiturage: one notification per member of
     * the grouped arrival, the declarant and the teammates alike — each of
     * them now rides in a car they can no longer change from their espace.
     *
     * @param teammates  the others in the car, named: they chose to travel
     *                   together, and « validé avec qui ? » is the question
     * @param espaceLink the Covoiturage tab of their espace, {@code null} when
     *                   no public URL is configured or the fiche has no token
     */
    record CarpoolValidated(String animateurId, String email, String prenom, List<String> teammates, String espaceLink)
            implements ToAnimateur {}

    /**
     * A solve just finished: which edition, what score, and whether the plan is
     * feasible — the three facts one waits for when a multi-minute run was
     * launched before walking away.
     *
     * @param faisable no hard constraint left broken; anything else means the
     *                 plan cannot be used as is, which is why it is said in the
     *                 subject line rather than in the body
     * @param mailRequested the edition asked for the end-of-solve mail. The
     *                 fact is fired either way — a webhook may be subscribed
     *                 to it — and the mail is what this flag governs
     */
    record ResolutionTerminee(String editionNom, String score, boolean faisable, boolean mailRequested)
            implements Notification {

        /** A solve whose mail was asked for — the shape every mail test builds. */
        public ResolutionTerminee(String editionNom, String score, boolean faisable) {
            this(editionNom, score, faisable, true);
        }
    }

    /**
     * The day-before reminder (issue #298): what this person holds tomorrow,
     * in the published plan and in no other.
     *
     * @param postes one line per seat, already worded — the reminder repeats
     *               what was communicated, it never announces anything new
     * @param lienEspace their espace, {@code null} when no public URL is
     *                   configured or the fiche carries no token
     */
    record RappelVeille(
            String animateurId, String email, String prenom, LocalDate date, List<String> postes, String lienEspace)
            implements ToAnimateur {}

    /**
     * A published planning nobody acknowledged (issue #299). Sent once and
     * once only: the status moves to RELANCE, which is what stops the loop.
     */
    record RelanceConfirmation(String animateurId, String email, String prenom, String lienEspace)
            implements ToAnimateur {}

    /**
     * The collection of availabilities closes in three days or less, and this
     * person, invited to declare, has declared nothing. Sent once per person
     * and per closing date: a later {@code fin} is a new deadline, and may
     * remind again.
     *
     * @param fin        the last day a declaration is accepted
     * @param lienEspace the « Mes disponibilités » page of their espace,
     *                   {@code null} when no public URL is configured or the
     *                   fiche carries no token
     */
    record RelanceCollecte(String animateurId, String email, String prenom, LocalDate fin, String lienEspace)
            implements ToAnimateur {}

    /**
     * Swap requests left waiting for a decision (issue #300), counted rather
     * than named: the admin needs to know there is a queue and how old it is,
     * and the Échanges screen — one click away — is where the names live.
     *
     * @param nombre    how many crossed the threshold in this run
     * @param joursMax  age of the oldest of them, in days
     */
    record PendingEchanges(int nombre, long joursMax) implements Notification {}

    /**
     * A scheduled backup failed. Sent at every failed attempt — at most one a
     * night with the default schedule — so a second night says « 2 nuits
     * consécutives » rather than staying silent.
     *
     * @param attemptedAt         when it ran, in the backup's own time zone
     * @param reason              what went wrong, the sentence the Paramètres
     *                            screen shows
     * @param lastSuccessAt       the last backup that did work, {@code null}
     *                            when none is on record
     * @param consecutiveFailures failed attempts in a row, this one included;
     *                            zero when the database could not say
     */
    record BackupFailed(ZonedDateTime attemptedAt, String reason, ZonedDateTime lastSuccessAt, int consecutiveFailures)
            implements Notification {}

    /**
     * The first successful backup after one or more failures: the alert above
     * is closed, and an admin who stopped hearing about it knows why.
     *
     * @param file           the dump just written
     * @param failuresBefore how many attempts had failed in a row
     */
    record BackupRecovered(ZonedDateTime attemptedAt, String file, int failuresBefore) implements Notification {}

    /**
     * An edition has outlived its retention and will be deleted on {@code purgeLe}
     * (ADR 0145), unless the operator moves the setting first. Told to the
     * administrators once, thirty days ahead; the edition is named by its own
     * name, which is not personal data, and no person appears in it.
     */
    record PurgeAnnoncee(String editionNom, LocalDate purgeLe) implements Notification {}

    /**
     * The morning weather query found something to prepare for (ADR 0074):
     * one notification per run, carrying every alert it raised. Told to the
     * admin, who decides — nothing is applied.
     *
     * @param editionNom the edition the forecast was read for
     * @param lines      one per new alert, worded and with its link
     */
    record WeatherAlert(String editionNom, List<Line> lines) implements Notification {

        /**
         * One alert.
         *
         * @param phenomenon the published code: {@code chaleur}, {@code rafales}, {@code orage}
         * @param label      the sentence of the home screen, places named — never a person
         * @param places     how many places cross the threshold
         * @param presetId   the consigne preset suggested, {@code null} when none is, or when
         *                   a consigne is already in place on that date
         * @param link       the consignes screen on that date, {@code null} without a public URL
         */
        public record Line(
                LocalDate date,
                String phenomenon,
                String label,
                int value,
                int threshold,
                int level,
                int places,
                String presetId,
                String link) {}
    }

    /**
     * The weather service has not answered for two days in a row: the alert
     * is blind, and somebody should know. Told once per streak.
     *
     * @param since the first day it stopped answering
     * @param error the sentence of the last failure
     */
    record WeatherUnreachable(String editionNom, LocalDate since, String error) implements Notification {}
    /**
     * A seat was handed to somebody by hand (a repair, the Siège panel, the
     * jour-J screen). Told to the webhooks only, as a date and a seat: no mail.
     *
     * @param poste the seat, worded (« Stand 07 09:00-12:00 »), never the person seated
     */
    record ReplacementApplied(LocalDate jour, String poste) implements Notification {}

    /** The organisation accepted or refused a swap request: a fact for the webhooks, counted, no mail. */
    record SwapArbitrated(boolean accepted) implements Notification {}

    /**
     * Consignes were laid down or lifted, one notification per operation.
     *
     * @param jours the dates concerned
     * @param laid  {@code true} when laid down, {@code false} when lifted
     */
    record ConsigneChanged(List<LocalDate> jours, boolean laid) implements Notification {}

    /**
     * A batch of mails left with failures: how many, out of how many, and which
     * template — never an address nor a name.
     *
     * @param modele the batch: {@code publication}, {@code relance} or {@code message}
     */
    /** One vacation of a stand as a responsable de stand's mail words it; names only when the view showed them. */
    record AvisVacation(String libelle, String detail) {}

    /** One stand of those mails, projected from {@code ResponsableView}: nothing it would not have shown. */
    record AvisStand(String standNom, String emplacementNom, List<AvisVacation> vacations) {}

    /** « Mon stand demain » (issue-less summary, best effort): the published shifts of the day after. */
    record ResumeStandDemain(
            String compteId, String email, String nom, LocalDate jour, List<AvisStand> stands, String lien)
            implements Notification {}

    /** A publication moved a seat of the stands of this responsable. */
    record PublicationStandChangee(String compteId, String email, String nom, List<AvisStand> stands, String lien)
            implements Notification {}

    record MailBatchFailed(String modele, int echecs, int total) implements Notification {}
}
