package dev.sylvain.planning.service.responsable;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.sylvain.planning.OidcTests;
import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.EditionContext;
import dev.sylvain.planning.service.analyse.AlerteService;
import dev.sylvain.planning.service.compte.Compte;
import dev.sylvain.planning.service.compte.CompteService;
import dev.sylvain.planning.service.compte.RoleHabilitation;
import dev.sylvain.planning.service.edition.EditionActivationService;
import dev.sylvain.planning.service.edition.EditionRepository;
import dev.sylvain.planning.service.mail.MailDeliveryRepository;
import dev.sylvain.planning.service.mail.MailMetrics;
import dev.sylvain.planning.service.publication.PlanPublicationService;
import dev.sylvain.planning.service.solve.PlanningPersistenceService;
import io.micrometer.core.instrument.MeterRegistry;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.Mailer;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The two mails of a responsable de stand: « mon stand demain » and the alert of a publication that
 * moves a seat of the stand. Same fixture as the responsable's screen: stand S1 in scope with Alice
 * and an empty seat, S2 out of it.
 */
@QuarkusTest
@TestProfile(OidcTests.Profil.class)
class AvisResponsableTest {

    private static final LocalDate JOUR = LocalDate.of(2026, 7, 11);
    private static final ZonedDateTime VEILLE_19H =
            ZonedDateTime.of(JOUR.minusDays(1), LocalTime.of(19, 0), ZoneId.of("Europe/Paris"));
    private static final LocalTime HEURE = LocalTime.of(18, 0);

    @Inject
    PlanningPersistenceService persistence;

    @Inject
    PlanPublicationService publication;

    @Inject
    CompteService comptes;

    @Inject
    EditionRepository editions;

    @Inject
    EditionContext editionContext;

    @Inject
    EditionActivationService activation;

    @Inject
    AvisResponsableService avis;

    @Inject
    ReglageResponsableService reglages;

    @Inject
    MockMailbox mailbox;

    @Inject
    AlerteService alertes;

    @Inject
    MailDeliveryRepository deliveries;

    @Inject
    MeterRegistry meterRegistry;

    @Inject
    dev.sylvain.planning.testing.OwnerDataSource dataSource;

    private String edition;
    private String email;
    private Compte compte;

    @BeforeEach
    void seed() {
        sql("DELETE FROM version_plan");
        persistence.clearDatabase();
        sql("DELETE FROM reglage_noms_responsable");
        sql("DELETE FROM notification_planifiee");
        persist(false, false);
        withEmails();
        edition = editions.activeEditionId().orElseThrow();
        email = "avis-" + UUID.randomUUID() + "@example.org";
        compte = comptes.grant(
                comptes.create(email, "Rita").id(),
                RoleHabilitation.RESPONSABLE_STAND,
                edition,
                null,
                List.of("RESP-S1"));
        publication.publier();
        mailbox.clear();
    }

    @AfterEach
    void clean() {
        sql("DELETE FROM version_plan");
        sql("DELETE FROM reglage_noms_responsable");
        sql("DELETE FROM avis_responsable");
        sql("DELETE FROM notification_planifiee");
    }

    /** S1: Alice and a seat (Bruno's when asked); S2: Bruno, who changes when asked. */
    private void persist(boolean s1SecondSeatFilled, boolean s2Changed) {
        Animateur alice = new Animateur("RESP-A", "Alice", "Martin", LocalDate.of(1990, 1, 1), false);
        Animateur bruno = new Animateur("RESP-B", "Bruno", "Petit", LocalDate.of(2011, 2, 2), false);
        Stand s1 = new Stand("RESP-S1", "Buvette", Set.of(), 2, 2, false);
        Stand s2 = new Stand("RESP-S2", "Billetterie secrete", Set.of(), 1, 1, false);
        Creneau matin = new Creneau(9501L, 1, JOUR, LocalTime.of(10, 0), LocalTime.of(12, 0));
        PosteAffectation p1 = new PosteAffectation("RESP-P1", s1, matin);
        // « Moved » swaps the holder of the first seat: the cell keeps its head count, not its people.
        p1.setAnimateur(s1SecondSeatFilled ? bruno : alice);
        PosteAffectation p2 = new PosteAffectation("RESP-P2", s1, matin);
        PosteAffectation p4 = new PosteAffectation("RESP-P4", s2, matin);
        p4.setAnimateur(s2Changed ? alice : bruno);
        persistence.persist(new PlanningEvenement(JOUR, List.of(alice, bruno), List.of(p1, p2, p4)));
    }

    /** A publication writes to the people whose own schedule moved: they need an address. */
    private void withEmails() {
        sql("UPDATE animateur SET email = id || '@example.org' WHERE id IN ('RESP-A', 'RESP-B')");
    }

    private void turnOn(boolean resume, boolean alerte) {
        String droit = compte.habilitations().getFirst().id();
        Instant lu = avis.lignes().stream()
                .filter(l -> l.habilitationId().equals(droit))
                .findFirst()
                .orElseThrow()
                .modifieLe();
        avis.save(droit, "RESP-S1", resume, alerte, lu);
    }

    private int summaries(ZonedDateTime moment) {
        return editionContext.executeIn(edition, () -> avis.sendSummaries(moment, HEURE));
    }

    private String lastBody() {
        return mailbox.getMailsSentTo(email).getLast().getText();
    }

    @Test
    void theSummaryListsTomorrowsShiftsWithoutANameAndOnlyOncePerDay() {
        turnOn(true, false);

        assertThat(summaries(VEILLE_19H)).isEqualTo(1);

        assertThat(mailbox.getMailsSentTo(email)).hasSize(1);
        assertThat(lastBody())
                .contains("Buvette", "10h-12h", "1 siège(s) pourvu(s) sur 2")
                .doesNotContain("Alice", "Martin", "Bruno", "Billetterie");
        assertThat(summaries(VEILLE_19H)).isZero();
        assertThat(mailbox.getMailsSentTo(email)).hasSize(1);
    }

    @Test
    void nothingGoesWhenThereIsNothingTomorrowOrBeforeTheTimeOrWhenOff() {
        turnOn(true, false);
        assertThat(summaries(VEILLE_19H.minusDays(3))).isZero();
        assertThat(summaries(VEILLE_19H.withHour(9))).isZero();
        turnOn(false, true);
        assertThat(summaries(VEILLE_19H)).isZero();
        assertThat(mailbox.getMailsSentTo(email)).isEmpty();
    }

    @Test
    void namesAppearOnlyWhereTheSettingSaysSoAndNeverForAnEmptySeat() {
        turnOn(true, false);
        reglages.replace(new ReglagesResponsables(new ReglageNoms(true, null), Map.of()));

        summaries(VEILLE_19H);

        assertThat(lastBody())
                .contains("Alice Martin", "1 siège(s) pourvu(s) sur 2")
                .doesNotContain("Bruno");
    }

    @Test
    void aWithdrawnRightReceivesNothingFromTheNextSend() {
        turnOn(true, true);
        comptes.withdraw(compte.id(), compte.habilitations().getFirst().id());

        assertThat(summaries(VEILLE_19H)).isZero();
        assertThat(mailbox.getMailsSentTo(email)).isEmpty();
    }

    @Test
    void aPublicationThatMovesASeatOfTheStandSendsOneAlertAndAnUnchangedOneNone() {
        turnOn(false, true);

        persist(true, false);
        long snapshot = publication.publier().snapshotId();

        assertThat(mailbox.getMailsSentTo(email)).hasSize(1);
        assertThat(lastBody())
                .contains("Buvette", "10h-12h", "1 siège(s) pourvu(s) sur 2")
                .doesNotContain("Bruno");

        // Claimed, not checked: the same publication handled again writes to nobody twice.
        assertThat(editionContext.executeIn(edition, () -> avis.alert(snapshot)))
                .isZero();
        assertThat(mailbox.getMailsSentTo(email)).hasSize(1);
    }

    @Test
    void whatMovedWhileASendWasPlannedIsToldWithTheNextAnnouncedPublication() {
        turnOn(false, true);

        // S1 announced: only the other stand moved, nothing for the responsable.
        persist(false, true);
        withEmails();
        publication.publier();
        assertThat(mailbox.getMailsSentTo(email)).isEmpty();

        // S2 captured and planned for later: the seat of the stand moves, nobody is written to.
        persist(true, true);
        withEmails();
        publication.publishWithoutSending(null);
        assertThat(mailbox.getMailsSentTo(email)).isEmpty();

        // S3 announced: it differs from S2 only elsewhere, but against S1 the stand moved.
        persist(true, false);
        withEmails();
        publication.publier();

        assertThat(mailbox.getMailsSentTo(email)).hasSize(1);
        assertThat(lastBody()).contains("Buvette");
    }

    @Test
    void aPublicationThatOnlyMovesAnotherStandSendsNothing() {
        turnOn(false, true);

        persist(false, true);
        withEmails();
        publication.publier();

        assertThat(mailbox.getMailsSentTo(email)).isEmpty();
    }

    @Test
    void aSeatFreedThenTakenAgainInOnePublicationLeavesNoChange() {
        // The diff compares what was published before with what is published now.
        PlanningEvenement avant = plan(false);
        PlanningEvenement apres = plan(false);

        assertThat(AvisResponsableService.changedCells(avant, apres, Set.of("RESP-S1")))
                .isEmpty();
        assertThat(AvisResponsableService.changedCells(avant, plan(true), Set.of("RESP-S1")))
                .containsOnlyKeys("RESP-S1");
    }

    @Test
    void anInactiveEditionSendsNeitherTheSummaryNorTheAlert() {
        turnOn(true, true);
        persist(true, false);
        long snapshot = publication.publier().snapshotId();
        mailbox.clear();
        sql("DELETE FROM notification_planifiee");
        activation.deactivate(edition);
        try {
            assertThat(summaries(VEILLE_19H)).isZero();
            assertThat(editionContext.executeIn(edition, () -> avis.alert(snapshot)))
                    .isZero();
        } finally {
            activation.activate(edition);
        }

        assertThat(mailbox.getMailsSentTo(email)).isEmpty();
        assertThat(alertes.alertes(null)).isEmpty();
    }

    @Test
    void aMailThatDoesNotLeaveRaisesAnAlertAndIsNotCountedAsSent() {
        turnOn(true, false);
        Mailer refusing = mails -> {
            throw new IllegalStateException("421 4.3.0 Try again later");
        };
        QuarkusMock.installMockForType(
                new MailMetrics(meterRegistry, deliveries) {
                    @Override
                    public void send(Mailer mailer, String template, Mail mail, String animateurId) {
                        super.send(refusing, template, mail, animateurId);
                    }
                },
                MailMetrics.class);

        assertThat(summaries(VEILLE_19H)).isZero();

        assertThat(mailbox.getMailsSentTo(email)).isEmpty();
        assertThat(alertes.alertes(null))
                .filteredOn(alerte -> "AVIS_RESPONSABLE_INJOIGNABLE".equals(alerte.type()))
                .singleElement()
                .satisfies(alerte -> assertThat(alerte.libelle()).contains("Rita", "n'est pas parti"));
    }

    @Test
    void aSwitchSavedFromAnOutdatedReadIsRefusedAndAFirstSaveCannotCrushAnother() {
        String droit = compte.habilitations().getFirst().id();
        // Two administrators read the row while nothing is stored: the first one creates it ...
        avis.save(droit, "RESP-S1", true, false, null);
        // ... the second, who read no row either, must not replace it.
        assertThatThrownBy(() -> avis.save(droit, "RESP-S1", false, true, null))
                .isInstanceOf(BusinessError.Stale.class);

        Instant lu = avis.lignes().getFirst().modifieLe();
        avis.save(droit, "RESP-S1", true, true, lu);
        // The stamp read before that second write is outdated now.
        assertThatThrownBy(() -> avis.save(droit, "RESP-S1", false, false, lu)).isInstanceOf(BusinessError.Stale.class);
        assertThat(avis.lignes().getFirst().resume()).isTrue();
    }

    private static PlanningEvenement plan(boolean secondSeatFilled) {
        Animateur alice = new Animateur("RESP-A", "Alice", "Martin", LocalDate.of(1990, 1, 1), false);
        Stand s1 = new Stand("RESP-S1", "Buvette", Set.of(), 2, 2, false);
        Creneau matin = new Creneau(9501L, 1, JOUR, LocalTime.of(10, 0), LocalTime.of(12, 0));
        PosteAffectation p1 = new PosteAffectation("RESP-P1", s1, matin);
        p1.setAnimateur(alice);
        PosteAffectation p2 = new PosteAffectation("RESP-P2", s1, matin);
        if (secondSeatFilled) {
            p2.setAnimateur(new Animateur("RESP-B", "Bruno", "Petit", LocalDate.of(2011, 2, 2), false));
        }
        return new PlanningEvenement(JOUR, List.of(alice), List.of(p1, p2));
    }

    private void sql(String requete) {
        try (var connection = dataSource.getConnection();
                var statement = connection.createStatement()) {
            statement.execute(requete);
        } catch (java.sql.SQLException e) {
            throw new IllegalStateException(e);
        }
    }
}
