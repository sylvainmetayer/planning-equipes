package dev.sylvain.planning.api;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.Edition;
import dev.sylvain.planning.service.EditionContext;
import dev.sylvain.planning.service.edition.EditionService;
import dev.sylvain.planning.service.push.PushService;
import dev.sylvain.planning.service.push.PushTestSupport;
import dev.sylvain.planning.service.push.QueuedPushRunner;
import dev.sylvain.planning.service.push.RecordingPushTransport;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import jakarta.inject.Inject;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The routes of the experimental push notifications, under the espace: the
 * session of the person is the only credential, a device is registered by an
 * explicit act and withdrawn in one gesture, the address it came with is
 * encrypted at rest, and nothing but a public https address is accepted.
 */
@QuarkusTest
class EspacePushTest {

    @Inject
    ReferenceDataService referenceData;

    @Inject
    MockMailbox mailbox;

    @Inject
    dev.sylvain.planning.testing.OwnerDataSource dataSource;

    @Inject
    EditionService editionService;

    @Inject
    EditionContext editionContext;

    private String id;
    private String token;
    private String session;

    @BeforeEach
    void seed() {
        RecordingPushTransport.reset();
        QueuedPushRunner.reset();
        mailbox.clear();
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String email = "push-" + suffix + "@example.org";
        Animateur created = referenceData.createAnimateur(
                new Animateur(null, "Alice" + suffix, "Pushable", LocalDate.of(1990, 1, 1), false));
        created.setEmail(email);
        referenceData.updateAnimateur(created.getId(), created);
        id = created.getId();
        token = referenceData.listAnimateurs().stream()
                .filter(a -> a.getId().equals(id))
                .findFirst()
                .orElseThrow()
                .getAccessToken();
        session = EspaceSessions.open(mailbox, token, email);
    }

    private RequestSpecification espace() {
        return given().header("X-Edition-Id", "E1")
                .cookie("planning-espace", session)
                .contentType(ContentType.JSON);
    }

    private String url() {
        return "/api/espace-animateur/" + token + "/notifications-push";
    }

    @Test
    void theStateOffersTheKeyAndCountsTheDevicesOfThePersonOnly() {
        espace().get(url())
                .then()
                .statusCode(200)
                .body("available", equalTo(true))
                .body("publicKey", startsWith("B"))
                .body("devices", equalTo(0))
                .body("maxDevices", equalTo(PushService.MAX_DEVICES));
    }

    @Test
    void everyRouteWantsTheSessionOfThePersonAndNothingElse() {
        given().header("X-Edition-Id", "E1").get(url()).then().statusCode(401);
        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body(PushTestSupport.body(PushTestSupport.subscription(PushTestSupport.endpoint("x"))))
                .put(url())
                .then()
                .statusCode(401);
        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body(java.util.Map.of("endpoint", PushTestSupport.endpoint("x")))
                .post(url() + "/retrait")
                .then()
                .statusCode(401);
        given().header("X-Edition-Id", "E1")
                .cookie("planning-espace", session)
                .get("/api/espace-animateur/jeton-invente/notifications-push")
                .then()
                .statusCode(404);
    }

    @Test
    void registeringIsAnExplicitActAndTheAddressIsEncryptedAtRest() throws Exception {
        String endpoint = PushTestSupport.endpoint("alice-" + id);

        espace().body(PushTestSupport.body(PushTestSupport.subscription(endpoint)))
                .put(url())
                .then()
                .statusCode(200)
                .body("devices", equalTo(1));

        try (Connection c = dataSource.getConnection();
                PreparedStatement ps =
                        c.prepareStatement("SELECT empreinte, adresse_chiffree, cles_chiffrees FROM abonnement_push"
                                + " WHERE animateur_id = ?")) {
            ps.setString(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getString("empreinte"))
                        .isEqualTo(HexFormat.of()
                                .formatHex(MessageDigest.getInstance("SHA-256")
                                        .digest(endpoint.getBytes(java.nio.charset.StandardCharsets.UTF_8))));
                assertThat(rs.getString("adresse_chiffree")).startsWith("v1:").doesNotContain("198.51.100.7");
                assertThat(rs.getString("cles_chiffrees")).startsWith("v1:");
                assertThat(rs.next()).isFalse();
            }
        }
    }

    @Test
    void registeringTheSameDeviceTwiceKeepsOneRow() {
        PushService.PushSubscriptionRequest device =
                PushTestSupport.subscription(PushTestSupport.endpoint("twice-" + id));

        espace().body(PushTestSupport.body(device)).put(url()).then().statusCode(200);
        espace().body(PushTestSupport.body(device))
                .put(url())
                .then()
                .statusCode(200)
                .body("devices", equalTo(1));
    }

    @Test
    void withdrawingIsOneGestureAndOnlyForTheOwnDevice() {
        PushService.PushSubscriptionRequest device =
                PushTestSupport.subscription(PushTestSupport.endpoint("gone-" + id));
        espace().body(PushTestSupport.body(device)).put(url()).then().statusCode(200);

        espace().body(java.util.Map.of("endpoint", device.endpoint()))
                .post(url() + "/retrait")
                .then()
                .statusCode(200)
                .body("devices", equalTo(0));
        // Withdrawing a device that is not there is not an error: the gesture is idempotent.
        espace().body(java.util.Map.of("endpoint", device.endpoint()))
                .post(url() + "/retrait")
                .then()
                .statusCode(200)
                .body("devices", equalTo(0));
    }

    @Test
    void aSixthDeviceIsRefusedButAKnownOneIsStillRegistered() {
        for (int i = 0; i < PushService.MAX_DEVICES; i++) {
            espace().body(PushTestSupport.body(
                            PushTestSupport.subscription(PushTestSupport.endpoint("cap-" + id + "-" + i))))
                    .put(url())
                    .then()
                    .statusCode(200);
        }

        espace().body(PushTestSupport.body(
                        PushTestSupport.subscription(PushTestSupport.endpoint("cap-" + id + "-six"))))
                .put(url())
                .then()
                .statusCode(409);
        espace().body(PushTestSupport.body(PushTestSupport.subscription(PushTestSupport.endpoint("cap-" + id + "-0"))))
                .put(url())
                .then()
                .statusCode(200)
                .body("devices", equalTo(PushService.MAX_DEVICES));
    }

    /** A request towards an address a browser chose: never an internal one, never clear text, never another port. */
    @Test
    void anAddressTheServerMustNotCallIsRefusedAndNeverEchoed() {
        for (String forbidden : new String[] {
            "https://127.0.0.1/push/secret-path",
            "https://10.1.2.3/push/secret-path",
            "https://169.254.169.254/latest/meta-data",
            "http://198.51.100.7/push/secret-path",
            "https://198.51.100.7:8080/push/secret-path",
            "https://user:pw@198.51.100.7/push/secret-path",
            "ftp://198.51.100.7/push",
            "not a url",
        }) {
            espace().body(PushTestSupport.body(PushTestSupport.subscription(forbidden)))
                    .put(url())
                    .then()
                    .statusCode(400)
                    .body("message", not(org.hamcrest.Matchers.containsString("secret-path")))
                    .body("message", not(org.hamcrest.Matchers.containsString("127.0.0.1")));
        }
    }

    @Test
    void keysThatAreNotAP256KeyAreRefused() {
        PushService.PushSubscriptionRequest good = PushTestSupport.subscription(PushTestSupport.endpoint("keys-" + id));

        for (java.util.Map<String, String> body : java.util.List.of(
                java.util.Map.of("endpoint", good.endpoint(), "p256dh", "AAAA", "auth", good.auth()),
                java.util.Map.of("endpoint", good.endpoint(), "p256dh", good.p256dh(), "auth", "AAAA"),
                java.util.Map.of("endpoint", good.endpoint(), "p256dh", good.p256dh()),
                java.util.Map.of("endpoint", "", "p256dh", good.p256dh(), "auth", good.auth()))) {
            espace().body(body).put(url()).then().statusCode(400);
        }
        espace().get(url()).then().body("devices", equalTo(0));
    }

    @Test
    void theFicheDeletedTakesItsSubscriptionsWithIt() throws Exception {
        espace().body(PushTestSupport.body(PushTestSupport.subscription(PushTestSupport.endpoint("cascade-" + id))))
                .put(url())
                .then()
                .statusCode(200);

        referenceData.deleteAnimateur(id);

        try (Connection c = dataSource.getConnection();
                PreparedStatement ps =
                        c.prepareStatement("SELECT count(*) FROM abonnement_push WHERE animateur_id = ?")) {
            ps.setString(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                assertThat(rs.getInt(1)).isZero();
            }
        }
    }

    /** The espace of an edition that is not the active one is closed, and so is what it holds. */
    @Test
    void anInactiveEditionAnswersLikeAnUnknownLink() {
        editionService.listEditions().stream()
                .filter(e -> "Édition push inactive".equals(e.getNom()))
                .forEach(e -> editionService.delete(e.getId()));
        String inactive = editionService
                .create(new Edition(null, "Édition push inactive", false, null))
                .getId();
        String otherToken = editionContext.executeIn(inactive, () -> {
            String other = referenceData
                    .createAnimateur(new Animateur(null, "Bruno", "Inactif", LocalDate.of(1991, 3, 3), false))
                    .getId();
            return referenceData.listAnimateurs().stream()
                    .filter(a -> a.getId().equals(other))
                    .findFirst()
                    .orElseThrow()
                    .getAccessToken();
        });
        try {
            given().header("X-Edition-Id", "E1")
                    .cookie("planning-espace", session)
                    .get("/api/espace-animateur/" + otherToken + "/notifications-push")
                    .then()
                    .statusCode(404);
        } finally {
            editionService.delete(inactive);
        }
    }
}
