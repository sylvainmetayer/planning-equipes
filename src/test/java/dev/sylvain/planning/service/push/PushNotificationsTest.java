package dev.sylvain.planning.service.push;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.Edition;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.service.EditionContext;
import dev.sylvain.planning.service.edition.EditionService;
import dev.sylvain.planning.service.notification.Notification;
import dev.sylvain.planning.service.notification.NotificationDispatcher;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import dev.sylvain.planning.service.solve.PlanningPersistenceService;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The three facts that reach a phone — a publication that moves a person's
 * shifts, the reminder of the day before, the answer to an absence they
 * reported — to that person only, from the places where the mail already
 * leaves, and what becomes of each attempt: expired, transient, refused,
 * unreadable. The push service is the test's own ({@link RecordingPushTransport}):
 * nothing leaves the machine, and its answers are scripted.
 */
@QuarkusTest
class PushNotificationsTest {

    private static final LocalDate JOUR = LocalDate.of(2026, 7, 11);

    @Inject
    PushService push;

    @Inject
    NotificationDispatcher dispatcher;

    @Inject
    ReferenceDataService referenceData;

    @Inject
    PushDeliveryRepository deliveries;

    @Inject
    PushSubscriptionRepository subscriptions;

    @Inject
    PlanningPersistenceService persistence;

    @Inject
    EditionService editionService;

    @Inject
    EditionContext editionContext;

    @Inject
    MockMailbox mailbox;

    @Inject
    dev.sylvain.planning.testing.OwnerDataSource dataSource;

    @BeforeEach
    void reset() {
        RecordingPushTransport.reset();
        QueuedPushRunner.reset();
        mailbox.clear();
    }

    /** A person with one device, under a fresh id: the one-minute window is per person. */
    private Animateur person(String email) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Animateur created = referenceData.createAnimateur(
                new Animateur(null, "Prénom" + suffix, "Nomsecret" + suffix, LocalDate.of(2010, 5, 5), false));
        created.setEmail(email);
        referenceData.updateAnimateur(created.getId(), created);
        push.subscribe(
                created.getId(), PushTestSupport.subscription(PushTestSupport.endpoint("device-" + created.getId())));
        return referenceData.findAnimateur(created.getId()).orElseThrow();
    }

    private static String endpointOf(Animateur person) {
        return PushTestSupport.endpoint("device-" + person.getId());
    }

    @Test
    void aReminderReachesThePersonWhoseReminderItIsAndNobodyElse() {
        Animateur alice = person(null);
        Animateur bruno = person(null);

        dispatcher.deliver(new Notification.RappelVeille(
                alice.getId(), null, "Alice", JOUR, List.of("Stand A 10:00-12:00"), "http://x/animateur/t"));

        assertThat(RecordingPushTransport.sent()).singleElement().satisfies(sent -> {
            assertThat(sent.address()).isEqualTo(endpointOf(alice));
            assertThat(sent.payload())
                    .contains("\"title\":\"Vous avez un poste demain\"")
                    .contains("\"url\":\"/animateur/" + alice.getAccessToken() + "\"")
                    .contains("\"tag\":\"RAPPEL_VEILLE\"");
        });
        assertThat(RecordingPushTransport.sent())
                .noneMatch(sent -> sent.address().equals(endpointOf(bruno)));
    }

    /** The mail has nothing to go to, and the phone is told all the same. */
    @Test
    void aPersonWithNoAddressStillHasAPhone() {
        Animateur alice = person(null);

        dispatcher.deliver(new Notification.AbsenceReportAccepted(
                alice.getId(), null, "Alice", JOUR, "Stand A 10:00-12:00", null));

        assertThat(mailbox.getTotalMessagesSent()).isZero();
        assertThat(RecordingPushTransport.sent())
                .singleElement()
                .satisfies(sent -> assertThat(sent.payload()).contains("L'organisation a répondu à votre signalement"));
    }

    @Test
    void theAnswerToAnAbsenceReportedIsToldWhetherFiledOrRecorded() {
        Animateur alice = person("alice-push@example.org");
        Animateur bruno = person("bruno-push@example.org");

        dispatcher.deliver(new Notification.AbsenceReportFiled(
                alice.getId(), "alice-push@example.org", "Alice", JOUR, null, null));
        dispatcher.deliver(new Notification.AbsenceReportAccepted(
                bruno.getId(), "bruno-push@example.org", "Bruno", JOUR, "Stand A", null));

        assertThat(RecordingPushTransport.sent())
                .extracting(RecordingPushTransport.Sent::address)
                .containsExactlyInAnyOrder(endpointOf(alice), endpointOf(bruno));
    }

    @Test
    void aFactTheMailTellsButThePhoneDoesNotIsNotPushed() {
        Animateur alice = person("alice-demande@example.org");

        dispatcher.deliver(new Notification.DemandeDeclinee(
                alice.getId(), "alice-demande@example.org", "Bruno B.", "Samedi 10:00", null));
        dispatcher.deliver(
                new Notification.RelanceConfirmation(alice.getId(), "alice-demande@example.org", "Alice", null));

        assertThat(RecordingPushTransport.sent()).isEmpty();
        assertThat(mailbox.getTotalMessagesSent()).isEqualTo(2);
    }

    @Test
    void aPublicationTellsTheDevicesOfThosePeopleItWritesTo() {
        persistence.clearDatabase();
        Animateur alice = new Animateur("PSH-A", "Alice", "Martin", LocalDate.of(1990, 1, 1), false);
        Animateur bruno = new Animateur("PSH-B", "Bruno", "Petit", LocalDate.of(1992, 2, 2), false);
        Stand stand = new Stand("PSH-S1", "Stand push", Set.of(), 1, 1, false);
        Creneau creneau = new Creneau(9601L, 1, JOUR, LocalTime.of(14, 0), LocalTime.of(16, 0));
        PosteAffectation poste = new PosteAffectation("PSH-P1", stand, creneau);
        poste.setAnimateur(alice);
        persistence.persist(new PlanningEvenement(JOUR, List.of(alice, bruno), List.of(poste)));
        push.subscribe("PSH-A", PushTestSupport.subscription(PushTestSupport.endpoint("alice-publication")));
        push.subscribe("PSH-B", PushTestSupport.subscription(PushTestSupport.endpoint("bruno-publication")));

        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body(Map.of())
                .post("/api/planning/publication")
                .then()
                .statusCode(200);

        // Alice holds a seat, Bruno none: the publication has something for Alice only.
        assertThat(RecordingPushTransport.sent())
                .extracting(RecordingPushTransport.Sent::address)
                .contains(PushTestSupport.endpoint("alice-publication"));
        assertThat(RecordingPushTransport.sent())
                .filteredOn(sent -> sent.address().endsWith("alice-publication"))
                .singleElement()
                .satisfies(sent -> assertThat(sent.payload())
                        .contains("Votre planning a changé")
                        .doesNotContain("Alice")
                        .doesNotContain("Martin")
                        .doesNotContain("Stand push"));
    }

    /** No name, no birth date, nothing about a minor: the text says that something waits, and where. */
    @Test
    void theTextNeverNamesAnybodyNorAMinor() {
        Animateur minor = person(null);

        for (PushKind kind : PushKind.values()) {
            assertThat(kind.title() + " " + kind.body())
                    .doesNotContain(minor.getPrenom())
                    .doesNotContainIgnoringCase("mineur")
                    .doesNotContainPattern("\\d{1,2}[/h:]\\d");
        }
        push.notify(minor.getId(), PushKind.PUBLICATION);
        assertThat(RecordingPushTransport.sent())
                .singleElement()
                .satisfies(sent -> assertThat(sent.payload())
                        .doesNotContain(minor.getPrenom())
                        .doesNotContain(minor.getNom()));
    }

    /* ----------------------------- What becomes of an attempt ---------------------------- */

    @Test
    void anExpiredSubscriptionIsDeletedAtTheFirstAnswerAndSaidSo() {
        Animateur alice = person(null);
        RecordingPushTransport.script(PushOutcome.GONE);

        push.notify(alice.getId(), PushKind.PUBLICATION);

        assertThat(subscriptions.count(alice.getId())).isZero();
        assertThat(deliveries.ofAnimateur(alice.getId()))
                .singleElement()
                .satisfies(d -> assertThat(d.status()).isEqualTo(PushDeliveryRepository.Status.EXPIRE));
        assertThat(RecordingPushTransport.sent()).hasSize(1);
    }

    @Test
    void aTransientFailureIsRetriedAFewTimesThenDelivered() {
        Animateur alice = person(null);
        RecordingPushTransport.script(PushOutcome.TRANSIENT, PushOutcome.TRANSIENT, PushOutcome.DELIVERED);

        push.notify(alice.getId(), PushKind.PUBLICATION);
        assertThat(RecordingPushTransport.sent()).as("the first try").hasSize(1);
        assertThat(QueuedPushRunner.elapse()).isEqualTo(2);

        assertThat(RecordingPushTransport.sent()).hasSize(3);
        assertThat(QueuedPushRunner.delays()).containsExactly(Duration.ofSeconds(30), Duration.ofMinutes(2));
        assertThat(deliveries.ofAnimateur(alice.getId()))
                .singleElement()
                .satisfies(d -> assertThat(d.status()).isEqualTo(PushDeliveryRepository.Status.ENVOYE));
    }

    @Test
    void aTransientFailureThatLastsIsRecordedAfterABoundedNumberOfTriesAndTheSubscriptionKept() {
        Animateur alice = person(null);
        RecordingPushTransport.script(
                PushOutcome.TRANSIENT, PushOutcome.TRANSIENT, PushOutcome.TRANSIENT, PushOutcome.TRANSIENT);

        push.notify(alice.getId(), PushKind.PUBLICATION);
        QueuedPushRunner.elapse();

        assertThat(RecordingPushTransport.sent()).as("three tries and no more").hasSize(PushService.ATTEMPTS);
        assertThat(subscriptions.count(alice.getId())).isEqualTo(1);
        assertThat(deliveries.ofAnimateur(alice.getId())).singleElement().satisfies(d -> {
            assertThat(d.status()).isEqualTo(PushDeliveryRepository.Status.ECHEC);
            assertThat(d.failure()).isEqualTo(PushDeliveryRepository.Failure.TEMPORAIRE);
        });
    }

    @Test
    void aDeviceThatTimesOutTwoWavesInARowIsWithdrawnLikeAnExpiredOne() {
        Animateur alice = person(null);
        RecordingPushTransport.script(
                PushOutcome.TIMED_OUT,
                PushOutcome.TIMED_OUT,
                PushOutcome.TIMED_OUT,
                PushOutcome.TIMED_OUT,
                PushOutcome.TIMED_OUT,
                PushOutcome.TIMED_OUT);

        push.notify(alice.getId(), PushKind.PUBLICATION);
        QueuedPushRunner.elapse();
        assertThat(subscriptions.count(alice.getId())).as("one wave: kept").isEqualTo(1);

        push.notify(alice.getId(), PushKind.RAPPEL_VEILLE);
        QueuedPushRunner.elapse();
        QueuedPushRunner.elapse();

        assertThat(subscriptions.count(alice.getId()))
                .as("two waves: withdrawn")
                .isZero();
        assertThat(deliveries.ofAnimateur(alice.getId()))
                .anySatisfy(d -> assertThat(d.status()).isEqualTo(PushDeliveryRepository.Status.EXPIRE));
    }

    @Test
    void aTimeoutFollowedByADeliveryDoesNotCountTowardsWithdrawal() {
        Animateur alice = person(null);
        RecordingPushTransport.script(
                PushOutcome.TIMED_OUT,
                PushOutcome.TIMED_OUT,
                PushOutcome.TIMED_OUT,
                PushOutcome.DELIVERED,
                PushOutcome.TIMED_OUT,
                PushOutcome.TIMED_OUT,
                PushOutcome.TIMED_OUT);

        push.notify(alice.getId(), PushKind.PUBLICATION);
        QueuedPushRunner.elapse();
        push.notify(alice.getId(), PushKind.RAPPEL_VEILLE);
        QueuedPushRunner.elapse();
        QueuedPushRunner.elapse();
        push.notify(alice.getId(), PushKind.PUBLICATION);
        QueuedPushRunner.elapse();
        QueuedPushRunner.elapse();

        assertThat(subscriptions.count(alice.getId())).isEqualTo(1);
    }

    @Test
    void aPersonCannotRegisterMoreOftenThanTheWindowAllows() {
        Animateur alice = person(null);
        for (int i = 1; i < PushService.SUBSCRIPTIONS_PER_WINDOW; i++) {
            push.subscribe(alice.getId(), PushTestSupport.subscription(endpointOf(alice)));
        }

        assertThatThrownBy(() -> push.subscribe(alice.getId(), PushTestSupport.subscription(endpointOf(alice))))
                .isInstanceOf(dev.sylvain.planning.service.BusinessError.Conflict.class)
                .hasMessageContaining("Trop d'abonnements");
        // Another person has their own window.
        person(null);
    }

    @Test
    void aRetryIsDroppedWhenTheDeviceWasWithdrawnMeanwhile() {
        Animateur alice = person(null);
        RecordingPushTransport.script(PushOutcome.TRANSIENT);

        push.notify(alice.getId(), PushKind.PUBLICATION);
        push.unsubscribe(alice.getId(), endpointOf(alice));
        QueuedPushRunner.elapse();

        assertThat(RecordingPushTransport.sent()).hasSize(1);
    }

    @Test
    void aRefusalIsRecordedOnceAndNotRetried() {
        Animateur alice = person(null);
        RecordingPushTransport.script(PushOutcome.REFUSED);

        push.notify(alice.getId(), PushKind.PUBLICATION);

        assertThat(QueuedPushRunner.elapse()).isZero();
        assertThat(subscriptions.count(alice.getId())).isEqualTo(1);
        assertThat(deliveries.ofAnimateur(alice.getId()))
                .singleElement()
                .satisfies(d -> assertThat(d.failure()).isEqualTo(PushDeliveryRepository.Failure.REFUSE));
    }

    @Test
    void anAddressTheGuardRefusesAtSendTimeDeletesTheSubscription() {
        Animateur alice = person(null);
        RecordingPushTransport.script(PushOutcome.FORBIDDEN);

        push.notify(alice.getId(), PushKind.PUBLICATION);

        assertThat(subscriptions.count(alice.getId())).isZero();
        assertThat(deliveries.ofAnimateur(alice.getId()))
                .singleElement()
                .satisfies(d -> assertThat(d.failure()).isEqualTo(PushDeliveryRepository.Failure.ADRESSE_INTERDITE));
    }

    @Test
    void aRowThatCannotBeDecryptedIsRecordedAndLeftForThePersonToWithdraw() throws Exception {
        Animateur alice = person(null);
        try (Connection c = dataSource.getConnection();
                PreparedStatement ps = c.prepareStatement(
                        "UPDATE abonnement_push SET adresse_chiffree = 'v1:nope' WHERE animateur_id = ?")) {
            ps.setString(1, alice.getId());
            ps.executeUpdate();
        }

        push.notify(alice.getId(), PushKind.PUBLICATION);

        assertThat(RecordingPushTransport.sent()).isEmpty();
        assertThat(subscriptions.count(alice.getId())).isEqualTo(1);
        assertThat(deliveries.ofAnimateur(alice.getId()))
                .singleElement()
                .satisfies(d -> assertThat(d.failure()).isEqualTo(PushDeliveryRepository.Failure.ILLISIBLE));
    }

    /* --------------------------------- Bursts and editions --------------------------------- */

    @Test
    void aBurstIsToldOncePerPersonAndPerMinute() {
        Animateur alice = person(null);

        push.notify(alice.getId(), PushKind.PUBLICATION);
        push.notify(alice.getId(), PushKind.RAPPEL_VEILLE);
        push.notify(alice.getId(), PushKind.REPONSE_SIGNALEMENT);

        assertThat(RecordingPushTransport.sent())
                .as("the first leaves, the others wait")
                .hasSize(1);
        assertThat(QueuedPushRunner.delays())
                .singleElement()
                .satisfies(d -> assertThat(d).isLessThanOrEqualTo(PushService.WINDOW));

        QueuedPushRunner.elapse();

        assertThat(RecordingPushTransport.sent()).hasSize(2);
        assertThat(RecordingPushTransport.sent().get(1).payload()).contains("Du nouveau dans votre espace");
    }

    @Test
    void nothingLeavesForAnEditionThatIsNotTheActiveOne() {
        editionService.listEditions().stream()
                .filter(e -> "Édition push muette".equals(e.getNom()))
                .forEach(e -> editionService.delete(e.getId()));
        String inactive = editionService
                .create(new Edition(null, "Édition push muette", false, null))
                .getId();
        try {
            editionContext.executeIn(inactive, () -> {
                Animateur other = referenceData.createAnimateur(
                        new Animateur(null, "Muet", "Inactif", LocalDate.of(1991, 3, 3), false));
                push.subscribe(
                        other.getId(), PushTestSupport.subscription(PushTestSupport.endpoint("mute-" + other.getId())));
                push.notify(other.getId(), PushKind.PUBLICATION);
                dispatcher.deliver(
                        new Notification.RappelVeille(other.getId(), null, "Muet", JOUR, List.of("Stand A"), null));
            });

            assertThat(RecordingPushTransport.sent()).isEmpty();
        } finally {
            editionService.delete(inactive);
        }
    }

    @Test
    void aPersonWithNoDeviceCostsNothing() {
        Animateur alice = person(null);
        push.unsubscribe(alice.getId(), endpointOf(alice));

        push.notify(alice.getId(), PushKind.PUBLICATION);

        assertThat(RecordingPushTransport.sent()).isEmpty();
        assertThat(QueuedPushRunner.delays()).isEmpty();
        assertThat(deliveries.ofAnimateur(alice.getId())).isEmpty();
    }
}
