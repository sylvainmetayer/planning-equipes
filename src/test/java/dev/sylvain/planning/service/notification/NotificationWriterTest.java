package dev.sylvain.planning.service.notification;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.domain.DemandeEchange;
import dev.sylvain.planning.service.ProductName;
import dev.sylvain.planning.service.espace.ApplicationLinks;
import dev.sylvain.planning.service.mail.MailTemplates;
import dev.sylvain.planning.service.publication.AdminAddress;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The writing of the notifications (issue #165), with no {@code Mailer}, no
 * SMTP and no Quarkus context: since writing is a pure function of the
 * notification and of the configuration, every assertion on the wording is read
 * straight off the {@link MailDraft} produced.
 *
 * <p>An empty {@link Optional} means "nobody to notify" — no admin address
 * configured, or an animateur with no address on their record. That is a normal
 * result, not a failure: the person concerned sees everything in their
 * espace.</p>
 */
class NotificationWriterTest {

    private NotificationWriter redacteur;

    @BeforeEach
    void buildWriter() {
        redacteur = writer(adminAddress("admin@example.org"), linksTo("https://planning.example.org"));
    }

    private static NotificationWriter writer(AdminAddress adminAddress, ApplicationLinks liens) {
        return new NotificationWriter(
                adminAddress, liens, ProductName.neutral(), MailTemplates.standalone(ProductName.neutral()));
    }

    private static AdminAddress adminAddress(String address) {
        return new AdminAddress(Optional.ofNullable(address));
    }

    private static ApplicationLinks linksTo(String baseUrl) {
        return new ApplicationLinks(Optional.ofNullable(baseUrl));
    }

    private static DemandeEchange demande(Boolean prevalidationOk) {
        DemandeEchange demande = new DemandeEchange();
        demande.setId("D1");
        demande.setPrevalidationOk(prevalidationOk);
        return demande;
    }

    private MailDraft rediger(Notification notification) {
        return redacteur.rediger(notification).orElseThrow();
    }

    // --- Demandes soumises (admin) -----------------------------------------

    @Test
    void withoutAnAdminAddressNoSubmissionIsNotified() {
        for (String address : new String[] {null, "  "}) {
            redacteur = writer(adminAddress(address), linksTo("https://planning.example.org"));

            assertThat(redacteur.rediger(new Notification.DemandesSoumises("Alice Dupont", List.of(demande(true)))))
                    .isEmpty();
        }
    }

    @Test
    void unLotVideNEcritRien() {
        assertThat(redacteur.rediger(new Notification.DemandesSoumises("Alice Dupont", List.of())))
                .isEmpty();
    }

    /** One batch = one single mail, with the count of requests and the admin link. */
    @Test
    void unLotDeDemandesDonneUnSeulCourrierAvecLeLienAdmin() {
        MailDraft courrier = rediger(new Notification.DemandesSoumises(
                "Alice Dupont", List.of(demande(true), demande(true), demande(false))));

        assertThat(courrier.destinataire()).isEqualTo("admin@example.org");
        assertThat(courrier.sujet()).contains("3 nouvelles demandes").contains("Alice Dupont");
        assertThat(courrier.corps())
                .contains("3 demandes d'échange")
                .contains("Attention : 1 demande casse")
                .contains("https://planning.example.org/echanges");
    }

    @Test
    void uneDemandeUniqueEstAnnonceeAuSingulier() {
        MailDraft courrier = rediger(new Notification.DemandesSoumises("Alice Dupont", List.of(demande(true))));

        assertThat(courrier.sujet()).contains("Nouvelle demande d'échange de Alice Dupont");
        assertThat(courrier.corps()).doesNotContain("Attention");
    }

    /** With no public URL configured the mail still leaves — without the link. */
    @Test
    void withoutAPublicUrlTheMailLeavesWithoutTheLink() {
        redacteur = writer(adminAddress("admin@example.org"), linksTo(null));

        MailDraft courrier = rediger(new Notification.DemandesSoumises("Alice Dupont", List.of(demande(true))));

        assertThat(courrier.corps()).doesNotContain("http");
    }

    /** An unfilled prevalidation is not a failed prevalidation. */
    @Test
    void unePrevalidationInconnueNAlertePas() {
        MailDraft courrier =
                rediger(new Notification.DemandesSoumises("Alice Dupont", List.of(demande(null), demande(true))));

        assertThat(courrier.corps()).doesNotContain("Attention");
    }

    // --- Solicited and declined (targeted colleague) -----------------------

    @Test
    void theTargetedColleagueIsSentToTheirEspace() {
        String espace = "https://planning.example.org/animateur/jeton/echanges";
        MailDraft courrier = rediger(new Notification.TargetSolicited(
                "A1",
                "bob@example.org",
                "Alice Dupont",
                2,
                List.of(
                        new Notification.ProposedSwap(
                                "mardi 11/08, 14h-15h, Stand jeux", "mercredi 12/08, 9h-10h, Stand B"),
                        new Notification.ProposedSwap("jeudi 13/08, 9h-10h, Stand jeux", null)),
                espace));

        assertThat(courrier.destinataire()).isEqualTo("bob@example.org");
        assertThat(courrier.sujet()).contains("Alice Dupont").contains("des échanges de créneaux");
        // It reads, and opens, from the mail alone: day, hours, stand, and the way in.
        assertThat(courrier.corps())
                .contains("2 échanges de créneaux")
                .contains("- mardi 11/08, 14h-15h, Stand jeux, contre le vôtre : mercredi 12/08, 9h-10h, Stand B")
                .contains("- jeudi 13/08, 9h-10h, Stand jeux\n")
                .contains("Votre accord est nécessaire")
                .contains("Répondre à la demande : " + espace);
        assertThat(courrier.html()).contains("Répondre à la demande</a>").contains("href=\"" + espace + "\"");
    }

    @Test
    void aDeclineTellsTheRequesterTheyMayProposeElsewhere() {
        MailDraft courrier = rediger(new Notification.DemandeDeclinee(
                "A1", "alice@example.org", "Bob Martin", "samedi 11/07, 10h-12h, Stand jeux", "https://x/e"));

        assertThat(courrier.corps())
                .contains("Bob Martin a décliné")
                .contains("(samedi 11/07, 10h-12h, Stand jeux)")
                .contains("Voir mes échanges : https://x/e")
                .contains("proposer l'échange à quelqu'un d'autre");
    }

    // --- End of a solve (admin) --------------------------------------------

    @Test
    void endOfSolveAnnouncesEditionScoreAndFeasibility() {
        MailDraft courrier =
                rediger(new Notification.ResolutionTerminee("Année 2026", "0hard/-3medium/-120soft", true));

        assertThat(courrier.destinataire()).isEqualTo("admin@example.org");
        // The state fits in the subject: that is what is read on a phone without
        // opening the message, after starting a solve and leaving.
        assertThat(courrier.sujet()).contains("Année 2026").contains("planning faisable");
        assertThat(courrier.corps())
                .startsWith("Voir le détail des règles : https://planning.example.org/diagnostic?onglet=problemes")
                .contains("Le calcul de « Année 2026 » est terminé")
                .doesNotContain("0hard")
                .contains("toutes les règles obligatoires sont tenues")
                .contains("https://planning.example.org/diagnostic?onglet=problemes");
    }

    @Test
    void unPlanningInfaisableLeDitDesLObjetDuMessage() {
        MailDraft courrier = rediger(new Notification.ResolutionTerminee("Canicule", "-4hard/0medium/0soft", false));

        assertThat(courrier.sujet()).contains("NON faisable");
        assertThat(courrier.corps()).contains("n'est pas utilisable en l'état");
    }

    @Test
    void withoutAnAdminAddressTheEndOfSolveWritesNothing() {
        for (String address : new String[] {null, "   "}) {
            redacteur = writer(adminAddress(address), linksTo("https://planning.example.org"));

            assertThat(redacteur.rediger(
                            new Notification.ResolutionTerminee("Année 2026", "0hard/0medium/0soft", true)))
                    .isEmpty();
        }
    }

    /** The fact is fired for the webhooks whatever the setting; the mail follows the setting. */
    @Test
    void aSolveWhoseMailWasNotAskedForWritesNothing() {
        assertThat(redacteur.rediger(
                        new Notification.ResolutionTerminee("Année 2026", "0hard/0medium/0soft", true, false)))
                .isEmpty();
    }

    // --- Weather (admin) ----------------------------------------------------

    @Test
    void aWeatherAlertListsItsLinesWithTheirLinkAndTheAttribution() {
        MailDraft courrier = rediger(new Notification.WeatherAlert(
                "Année 2026",
                List.of(
                        new Notification.WeatherAlert.Line(
                                LocalDate.of(2026, 7, 15),
                                "chaleur",
                                "Mer. 15/07 : 36 °C prévus à Kiosque (seuil 33 °C). Suggestion : Plan canicule.",
                                36,
                                33,
                                1,
                                1,
                                "P1",
                                "https://planning.example.org/regles?onglet=consignes&date=2026-07-15"),
                        new Notification.WeatherAlert.Line(
                                LocalDate.of(2026, 7, 16),
                                "orage",
                                "Jeu. 16/07 : orage prévu à Kiosque.",
                                95,
                                95,
                                0,
                                1,
                                null,
                                null))));

        assertThat(courrier.destinataire()).isEqualTo("admin@example.org");
        assertThat(courrier.sujet()).contains("2 alertes météo").contains("Année 2026");
        assertThat(courrier.corps())
                .contains("36 °C prévus à Kiosque")
                .contains("orage prévu à Kiosque")
                .contains("Préparer la consigne : https://planning.example.org/regles")
                .contains("Rien n'a été appliqué")
                .contains("Open-Meteo.com (CC BY 4.0)");
        assertThat(courrier.html()).contains("Open-Meteo.com").contains("CC BY 4.0");
    }

    @Test
    void aSilentWeatherServiceIsSaidWithItsFirstDay() {
        MailDraft courrier = rediger(new Notification.WeatherUnreachable(
                "Année 2026", LocalDate.of(2026, 7, 11), "Le service météo a répondu 500."));

        assertThat(courrier.sujet()).contains("Le service météo ne répond plus");
        assertThat(courrier.corps())
                .contains("samedi 11 juillet")
                .contains("Le service météo a répondu 500.")
                .contains("https://planning.example.org/parametres?onglet=edition#meteo");
    }

    @Test
    void unScoreNonMesureNEmpechePasLaNotification() {
        // A solve cancelled very early may have no score to announce: the mail
        // still goes out, and says so.
        MailDraft courrier = rediger(new Notification.ResolutionTerminee("Année 2026", null, false));

        assertThat(courrier.corps()).contains("n'est pas utilisable en l'état").doesNotContain("Score");
    }

    @Test
    void uneDeclarationSoumiseCompteLesJoursEtLesSouhaitsSansLesNommer() {
        MailDraft courrier = rediger(new Notification.DeclarationSoumise("Alice Dupont", 3, 2));

        assertThat(courrier.sujet()).contains("Déclaration de disponibilités de Alice Dupont");
        assertThat(courrier.corps()).contains("3 jours d'indisponibilité");
        assertThat(courrier.corps()).contains("2 souhaits");
        assertThat(courrier.corps()).contains("Rien n'est appliqué");
        assertThat(courrier.corps()).contains("https://planning.example.org/animateurs?onglet=disponibilites");
        // The days themselves stay out of the mailbox: the screen shows them,
        // the mail only says that something is waiting.
        assertThat(courrier.corps()).doesNotMatch("(?s).*\\d{4}-\\d{2}-\\d{2}.*");
    }

    @Test
    void uneDeclarationSansJourNiSouhaitEstAnnonceeQuandMeme() {
        // "I am available every day and have no preference" is a statement, and
        // the admin has to be told it landed.
        MailDraft courrier = rediger(new Notification.DeclarationSoumise("Bruno Petit", 0, 0));

        assertThat(courrier.corps()).contains("aucun jour d'indisponibilité");
        assertThat(courrier.corps()).contains("aucun souhait");
    }

    @Test
    void aReportedAbsenceSaysTheDayTheSeatAndTheReasonAndWhereToRepairIt() {
        MailDraft courrier = rediger(new Notification.EmpechementSignale(
                "Alice Dupont", java.time.LocalDate.of(2026, 7, 11), "Cirque 09:00-12:00", "transport"));

        assertThat(courrier.destinataire()).isEqualTo("admin@example.org");
        assertThat(courrier.sujet()).contains("Empêchement signalé par Alice Dupont");
        assertThat(courrier.corps())
                .contains("samedi 11 juillet")
                .contains("sur la séance Cirque 09:00-12:00")
                .contains("(motif : transport)")
                .contains("Rien n'est modifié au planning")
                .contains("https://planning.example.org/aujourdhui");
    }

    @Test
    void anAnnouncedLateArrivalSaysTheDelayAndNeverAnAbsence() {
        MailDraft courrier = rediger(new Notification.RetardAnnonce(
                "Alice Dupont", java.time.LocalDate.of(2026, 7, 11), "Cirque 09:00-12:00", 30));

        assertThat(courrier.destinataire()).isEqualTo("admin@example.org");
        assertThat(courrier.sujet()).contains("Retard annoncé par Alice Dupont");
        assertThat(courrier.corps())
                .contains("retard d'environ 30 minutes sur son poste Cirque 09:00-12:00")
                .contains("samedi 11 juillet")
                .doesNotContain("pas pouvoir être là");
    }

    @Test
    void withoutAnAdminAddressNoLateArrivalIsNotified() {
        redacteur = writer(adminAddress(null), linksTo("https://planning.example.org"));

        assertThat(redacteur.rediger(new Notification.RetardAnnonce(
                        "Alice Dupont", java.time.LocalDate.of(2026, 7, 11), "Cirque 09:00-12:00", 60)))
                .isEmpty();
    }

    @Test
    void aReportedDayWithoutAReasonSaysTheWholeDay() {
        MailDraft courrier = rediger(
                new Notification.EmpechementSignale("Bruno Petit", java.time.LocalDate.of(2026, 7, 12), null, null));

        assertThat(courrier.corps()).contains("toute la journée").doesNotContain("motif");
    }

    @Test
    void aFiledReportTellsTheAnimateurTheirPlanningWasLeftAsItWas() {
        MailDraft siege = rediger(new Notification.AbsenceReportFiled(
                "A1",
                "alice@example.org",
                "Alice",
                java.time.LocalDate.of(2026, 7, 11),
                "Cirque 09:00-12:00",
                "https://planning.example.org/animateur/t0k"));
        MailDraft journee = rediger(new Notification.AbsenceReportFiled(
                "A1", "alice@example.org", " ", java.time.LocalDate.of(2026, 7, 12), null, null));

        assertThat(siege.destinataire()).isEqualTo("alice@example.org");
        assertThat(siege.sujet()).contains("Votre signalement a été classé");
        assertThat(siege.corps())
                .contains("Bonjour Alice")
                .contains("pour la séance Cirque 09:00-12:00 du samedi 11 juillet")
                .contains("ne modifie pas votre planning")
                .contains("https://planning.example.org/animateur/t0k");
        assertThat(siege.html()).contains("Cirque 09:00-12:00").contains("https://planning.example.org/animateur/t0k");
        assertThat(journee.corps())
                .contains("pour la journée du dimanche 12 juillet")
                .doesNotContain("Bonjour")
                .doesNotContain("http");
    }

    @Test
    void anAcceptedReportTellsTheAnimateurTheyAreNoLongerExpected() {
        MailDraft siege = rediger(new Notification.AbsenceReportAccepted(
                "A1",
                "alice@example.org",
                "Alice",
                java.time.LocalDate.of(2026, 7, 11),
                "Cirque 09:00-12:00",
                "https://planning.example.org/animateur/t0k"));
        MailDraft journee = rediger(new Notification.AbsenceReportAccepted(
                "A1", "alice@example.org", "Alice", java.time.LocalDate.of(2026, 7, 12), null, null));

        assertThat(siege.destinataire()).isEqualTo("alice@example.org");
        assertThat(siege.sujet()).contains("Votre absence est prise en compte");
        assertThat(siege.corps())
                .contains("sur la séance Cirque 09:00-12:00 du samedi 11 juillet")
                .contains("plus attendu")
                .contains("https://planning.example.org/animateur/t0k");
        assertThat(siege.html()).contains("Cirque 09:00-12:00");
        assertThat(journee.corps()).contains("votre absence le dimanche 12 juillet");
    }

    /** The collection's reminder says the deadline and where to declare — and nothing without an address. */
    @Test
    void theCollectionReminderGivesTheDeadlineAndTheDeclarationLink() {
        MailDraft relance = rediger(new Notification.RelanceCollecte(
                "A1",
                "alice@example.org",
                "Alice",
                java.time.LocalDate.of(2026, 7, 11),
                "https://planning.example.org/animateur/t0k/disponibilites"));
        MailDraft sansLien = rediger(new Notification.RelanceCollecte(
                "A1", "alice@example.org", " ", java.time.LocalDate.of(2026, 7, 11), null));

        assertThat(relance.destinataire()).isEqualTo("alice@example.org");
        assertThat(relance.template()).isEqualTo("mail/relance-collecte");
        assertThat(relance.sujet()).contains("avant le samedi 11 juillet");
        assertThat(relance.corps())
                .contains("Bonjour Alice")
                .contains("La collecte se termine le samedi 11 juillet")
                .contains("https://planning.example.org/animateur/t0k/disponibilites");
        assertThat(relance.html())
                .contains("samedi 11 juillet")
                .contains("https://planning.example.org/animateur/t0k/disponibilites");
        assertThat(sansLien.corps()).doesNotContain("Bonjour Alice").doesNotContain("http");
        assertThat(redacteur.rediger(new Notification.RelanceCollecte(
                        "A1", " ", "Alice", java.time.LocalDate.of(2026, 7, 11), null)))
                .isEmpty();
    }

    @Test
    void withoutAnAdminAddressNoDeclarationIsNotified() {
        redacteur = writer(adminAddress(null), linksTo("https://planning.example.org"));

        assertThat(redacteur.rediger(new Notification.DeclarationSoumise("Alice Dupont", 1, 0)))
                .isEmpty();
    }

    // --- Automatic backup (admin) ------------------------------------------

    private static final ZonedDateTime NUIT = ZonedDateTime.of(2026, 3, 8, 4, 0, 0, 0, ZoneId.of("Europe/Paris"));

    @Test
    void aFailedBackupSaysWhenWhyAndSinceWhen() {
        MailDraft courrier =
                rediger(new Notification.BackupFailed(NUIT, "No space left on device", NUIT.minusDays(1), 1));

        assertThat(courrier.destinataire()).isEqualTo("admin@example.org");
        assertThat(courrier.sujet()).contains("Échec de la sauvegarde nocturne");
        assertThat(courrier.corps())
                .contains("8 mars 2026 à 04:00")
                .contains("No space left on device")
                .contains("Dernière sauvegarde réussie : 7 mars 2026 à 04:00")
                .contains("https://planning.example.org/parametres?onglet=instance");
        assertThat(courrier.html()).contains("No space left on device");
    }

    @Test
    void aBackupThatNeverWorkedSaysSoAndCountsTheNights() {
        MailDraft courrier = rediger(new Notification.BackupFailed(NUIT, "boom", null, 3));

        assertThat(courrier.sujet()).contains("3 nuits consécutives");
        assertThat(courrier.corps())
                .contains("Aucune sauvegarde réussie n'est enregistrée")
                .contains("3e tentative");
    }

    /** The database itself was down: no count, no date, and the mail says why. */
    @Test
    void anUnknownStreakNamesNoCountAndNoDate() {
        MailDraft courrier = rediger(new Notification.BackupFailed(NUIT, "connection refused", null, 0));

        assertThat(courrier.sujet()).doesNotContain("consécutives");
        assertThat(courrier.corps()).contains("date de la dernière sauvegarde réussie est inconnue");
    }

    @Test
    void aRecoveredBackupClosesTheLoop() {
        MailDraft courrier = rediger(new Notification.BackupRecovered(NUIT, "planning-20260308-040000.dump", 2));

        assertThat(courrier.sujet()).contains("rétablie");
        assertThat(courrier.corps()).contains("planning-20260308-040000.dump").contains("2 tentatives");
    }

    @Test
    void withoutAnAdminAddressNoBackupAlertIsWritten() {
        redacteur = writer(adminAddress(null), linksTo("https://planning.example.org"));

        assertThat(redacteur.rediger(new Notification.BackupFailed(NUIT, "boom", null, 1)))
                .isEmpty();
        assertThat(redacteur.rediger(new Notification.BackupRecovered(NUIT, "f.dump", 1)))
                .isEmpty();
    }

    // --- Purge notice (admin) -----------------------------------------------

    @Test
    void thePurgeNoticeNamesTheEditionAndTheDayAndNobodyElse() {
        MailDraft courrier = rediger(new Notification.PurgeAnnoncee("Année 2023", java.time.LocalDate.of(2027, 1, 12)));

        assertThat(courrier.destinataire()).isEqualTo("admin@example.org");
        assertThat(courrier.sujet()).contains("Année 2023").contains("12 janvier 2027");
        assertThat(courrier.corps())
                .contains("« Année 2023 »")
                .contains("12 janvier 2027")
                .contains("EDITION_RETENTION")
                .contains("https://planning.example.org/parametres?onglet=instance");
        assertThat(courrier.html()).contains("Année 2023").contains("12 janvier 2027");
    }

    @Test
    void withoutAnAdminAddressNoPurgeNoticeIsWritten() {
        redacteur = writer(adminAddress(null), linksTo("https://planning.example.org"));

        assertThat(redacteur.rediger(new Notification.PurgeAnnoncee("Année 2023", java.time.LocalDate.of(2027, 1, 12))))
                .isEmpty();
    }

    // --- Covoiturage (animateur) -------------------------------------------

    @Test
    void aValidatedCarpoolNamesTheTeammatesAndLinksToTheCovoiturageTab() {
        MailDraft courrier = rediger(new Notification.CarpoolValidated(
                "A1",
                "bob@example.org",
                "Bob",
                List.of("Alice Martin", "Chloé Petit"),
                "https://planning.example.org/animateur/t0k/covoiturage"));

        assertThat(courrier.destinataire()).isEqualTo("bob@example.org");
        assertThat(courrier.sujet()).contains("arrivée groupée est validée");
        assertThat(courrier.corps())
                .startsWith("Bonjour Bob,")
                .contains("avec Alice Martin, Chloé Petit")
                .contains("pas une garantie de travailler sur le même stand")
                .contains("adressez-vous à elle")
                .contains("https://planning.example.org/animateur/t0k/covoiturage");
        assertThat(courrier.html()).contains("href=\"https://planning.example.org/animateur/t0k/covoiturage\"");
    }

    @Test
    void aDecisionToldToAnAnimateurWithoutAnAddressIsWrittenToNobody() {
        assertThat(redacteur.rediger(new Notification.CarpoolValidated("A1", null, "Bob", List.of("Alice"), null)))
                .isEmpty();
        assertThat(redacteur.rediger(new Notification.AbsenceReportFiled(
                        "A1", null, "Alice", java.time.LocalDate.of(2026, 7, 11), null, null)))
                .isEmpty();
        assertThat(redacteur.rediger(new Notification.AbsenceReportAccepted(
                        "A1", " ", "Alice", java.time.LocalDate.of(2026, 7, 11), null, null)))
                .isEmpty();
    }

    @Test
    void theDayBeforeReminderSaysTheDayAndWelcomesInTheSubject() {
        MailDraft rappel = rediger(new Notification.RappelVeille(
                "A1",
                "alice@example.org",
                "Alice",
                LocalDate.of(2026, 8, 11),
                List.of("Stand jeux 9h-12h"),
                "https://planning.example.org/animateur/jeton"));

        assertThat(rappel.sujet()).isEqualTo("Demain, mardi 11/08 : on vous attend — Planning Équipes");
        assertThat(rappel.html()).contains("Stand jeux 9h-12h");
    }
}
