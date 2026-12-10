package dev.sylvain.planning.service.apikey;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.Edition;
import dev.sylvain.planning.service.EditionContext;
import dev.sylvain.planning.service.apikey.ApiKeyService.NewApiKey;
import dev.sylvain.planning.service.edition.EditionService;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * What a named key opens on {@code /api} (ADR 0136), against the real policy of the application: a lecteur key is a
 * lecteur, an organiser key an organiser of its editions, neither an administrator — and a key that is unknown,
 * expired, revoked or out of scope answers exactly like a request carrying none.
 */
@QuarkusTest
@TestProfile(ApiKeyAuthenticationTest.Profile.class)
class ApiKeyAuthenticationTest {

    public static class Profile implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of(
                    "quarkus.http.auth.permission.admin-api.policy", "role-gestion",
                    "planning.api-keys.max-requests", "30");
        }
    }

    private static final String HEADER = "X-Api-Key";

    @Inject
    ApiKeyService keys;

    @Inject
    EditionService editions;

    @Inject
    EditionContext editionContext;

    @Inject
    ReferenceDataService referenceData;

    @Inject
    dev.sylvain.planning.testing.OwnerDataSource dataSource;

    private String other;

    @BeforeEach
    void otherEdition() {
        other = editions.create(new Edition(null, "AUTRE-" + UUID.randomUUID(), false, null))
                .getId();
    }

    @AfterEach
    void clean() throws Exception {
        try (Connection c = dataSource.getConnection();
                PreparedStatement ps = c.prepareStatement("DELETE FROM cle_api")) {
            ps.executeUpdate();
        }
        keys.invalidate();
        editions.delete(other);
    }

    private NewApiKey lecteur(String... editionIds) {
        return keys.create("lecteur", "LECTEUR", List.of(editionIds), null);
    }

    private static RequestSpecification as(String key, String edition) {
        RequestSpecification request = given().header("X-Edition-Id", edition);
        return key == null ? request : request.header(HEADER, key);
    }

    @Test
    void aLecteurKeyReadsItsEditionsAndNothingElseGetsThrough() {
        String key = lecteur("E1").valeur();
        assertThat(as(key, "E1").get("/api/stands").statusCode()).isEqualTo(200);

        // The answers of the lecteur role: the write refused in 403 with its sentence.
        as(key, "E1")
                .contentType("application/json")
                .body("{}")
                .post("/api/stands")
                .then()
                .statusCode(403)
                .body("message", org.hamcrest.Matchers.containsString("sans pouvoir la modifier"));
        as(key, "E1").delete("/api/stands/inconnu").then().statusCode(403);
        // A computation is a write for a lecteur.
        as(key, "E1")
                .contentType("application/json")
                .body("{}")
                .post("/api/solve")
                .then()
                .statusCode(403);
        // An edition outside the scope is refused as one that does not exist.
        Response hors = as(key, other).get("/api/stands");
        Response inexistante = as(key, "n'existe-pas").get("/api/stands");
        assertThat(hors.statusCode()).isEqualTo(inexistante.statusCode()).isEqualTo(400);
        assertThat(hors.<String>path("code")).isEqualTo(inexistante.<String>path("code"));
        // ... and never listed.
        assertThat(as(key, "E1").get("/api/editions").jsonPath().getList("id", String.class))
                .containsExactly("E1");
    }

    @Test
    void anOrganiserKeyWritesInItsEditionsOnlyAndNeverOnTheInstanceRoutes() {
        String key = keys.create("orga", "ORGANISATEUR", List.of("E1"), null).valeur();
        assertThat(as(key, "E1").delete("/api/stands/inconnu").statusCode()).isNotEqualTo(403);
        assertThat(as(key, other).delete("/api/stands/inconnu").statusCode()).isEqualTo(400);
        for (String instance : List.of("/api/comptes", "/api/cles-api", "/api/webhooks", "/api/mcp/statut")) {
            assertThat(as(key, "E1").get(instance).statusCode()).as(instance).isEqualTo(403);
        }
        // No key makes keys, and none takes the other doors' rights.
        as(key, "E1")
                .contentType("application/json")
                .body("{}")
                .post("/api/cles-api")
                .then()
                .statusCode(403);
        assertThat(as(key, "E1").get("/api/rh/editions/E1/conformite").statusCode())
                .isEqualTo(403);
        assertThat(as(key, "E1").get("/api/responsable/editions").statusCode()).isEqualTo(403);
    }

    @Test
    void aLecteurNeverSeesAnEspaceTokenEvenByKey() {
        Animateur animateur = editionContext.executeIn("E1", () -> {
            Animateur created =
                    referenceData.createAnimateur(new Animateur(null, "Jeton", "Cle", LocalDate.of(1990, 1, 1), false));
            referenceData.regenerateAnimateurToken(created.getId());
            return created;
        });
        try {
            String token = editionContext.executeIn(
                    "E1",
                    () -> referenceData.listAnimateurs().stream()
                            .filter(a -> a.getId().equals(animateur.getId()))
                            .findFirst()
                            .orElseThrow()
                            .getAccessToken());
            assertThat(token).isNotBlank();
            String seen =
                    as(lecteur("E1").valeur(), "E1").get("/api/animateurs").asString();
            assertThat(seen).doesNotContain(token);
            String organiserSees = as(
                            keys.create("o", "ORGANISATEUR", List.of("E1"), null)
                                    .valeur(),
                            "E1")
                    .get("/api/animateurs")
                    .asString();
            assertThat(organiserSees).contains(token);
        } finally {
            editionContext.executeIn("E1", () -> referenceData.deleteAnimateur(animateur.getId()));
        }
    }

    @Test
    void unknownExpiredRevokedAndNoKeyAreOneAnswer() throws Exception {
        NewApiKey expired = lecteur("E1");
        NewApiKey revoked = lecteur("E1");
        NewApiKey living = lecteur("E1");
        try (Connection c = dataSource.getConnection();
                PreparedStatement ps = c.prepareStatement("UPDATE cle_api SET expire_le = ? WHERE id = ?")) {
            ps.setTimestamp(1, Timestamp.from(Instant.now().minusSeconds(5)));
            ps.setString(2, expired.cle().id());
            ps.executeUpdate();
        }
        keys.revoke(revoked.cle().id());
        keys.invalidate();

        Response none = as(null, "E1").get("/api/stands");
        assertThat(none.statusCode()).isEqualTo(401);
        for (String refused : List.of("apk_inconnue", expired.valeur(), revoked.valeur())) {
            Response response = as(refused, "E1").get("/api/stands");
            assertThat(response.statusCode()).as(refused).isEqualTo(401);
            assertThat(response.asString()).isEqualTo(none.asString());
            assertThat(response.headers().asList().stream()
                            .map(h -> h.getName())
                            .toList())
                    .containsExactlyInAnyOrderElementsOf(none.headers().asList().stream()
                            .map(h -> h.getName())
                            .toList());
        }
        assertThat(as(living.valeur(), "E1").get("/api/stands").statusCode()).isEqualTo(200);
    }

    @Test
    void aRevocationTakesEffectOnTheNextRequest() {
        NewApiKey created = lecteur("E1");
        assertThat(as(created.valeur(), "E1").get("/api/stands").statusCode()).isEqualTo(200);
        keys.revoke(created.cle().id());
        assertThat(as(created.valeur(), "E1").get("/api/stands").statusCode()).isEqualTo(401);
    }

    @Test
    void anEditionDeletedFromTheScopeJustDisappears() {
        String gone = editions.create(new Edition(null, "PERDUE-" + UUID.randomUUID(), false, null))
                .getId();
        String key = lecteur("E1", gone).valeur();
        assertThat(as(key, gone).get("/api/stands").statusCode()).isEqualTo(200);
        editions.delete(gone);
        assertThat(as(key, gone).get("/api/stands").statusCode()).isEqualTo(400);
        assertThat(as(key, "E1").get("/api/stands").statusCode()).isEqualTo(200);
        assertThat(as(key, "E1").get("/api/editions").statusCode()).isEqualTo(200);
    }

    @Test
    void aRenewalKeepsTheOldValueForTheOverlapOnly() {
        NewApiKey created = lecteur("E1");
        NewApiKey renewed = keys.rotate(created.cle().id(), 30);
        assertThat(renewed.valeur()).isNotEqualTo(created.valeur());
        assertThat(as(renewed.valeur(), "E1").get("/api/stands").statusCode()).isEqualTo(200);
        assertThat(as(created.valeur(), "E1").get("/api/stands").statusCode()).isEqualTo(200);

        NewApiKey cut = keys.rotate(created.cle().id(), 0);
        assertThat(as(renewed.valeur(), "E1").get("/api/stands").statusCode()).isEqualTo(401);
        assertThat(as(created.valeur(), "E1").get("/api/stands").statusCode()).isEqualTo(401);
        assertThat(as(cut.valeur(), "E1").get("/api/stands").statusCode()).isEqualTo(200);
    }

    @Test
    void theLastUseIsWrittenOncePerMinuteAndTheValueIsNeverRead() throws Exception {
        NewApiKey created = lecteur("E1");
        assertThat(created.cle().derniereUtilisationLe()).isNull();
        as(created.valeur(), "E1").get("/api/stands").then().statusCode(200);
        Instant first = lastUse(created.cle().id());
        assertThat(first).isNotNull();
        Thread.sleep(50);
        as(created.valeur(), "E1").get("/api/stands").then().statusCode(200);
        assertThat(lastUse(created.cle().id())).isEqualTo(first);
        // The screen reads the use, never the value.
        assertThat(keys.list().get(0).toString()).doesNotContain(created.valeur());
    }

    @Test
    void aKeyDoesNotReachTheApiWithoutItsOwnHeader() {
        String key = lecteur("E1").valeur();
        // The Authorization header is the OIDC bearer's and the instance key's, never a named key on /api.
        assertThat(given().header("X-Edition-Id", "E1")
                        .header("Authorization", "Bearer " + key)
                        .get("/api/stands")
                        .statusCode())
                .isEqualTo(401);
        // The key of the instance never opens /api either.
        assertThat(as("test-mcp-key", "E1").get("/api/stands").statusCode()).isEqualTo(401);
    }

    @Test
    void aKeyIsLimitedPerKeyWhateverTheAddress() {
        String key = lecteur("E1").valeur();
        int refused = 0;
        for (int i = 0; i < 45; i++) {
            Response response = as(key, "E1").get("/api/config");
            if (response.statusCode() == 429) {
                refused++;
                assertThat(response.header("Retry-After")).isNotNull();
            }
        }
        assertThat(refused).isGreaterThanOrEqualTo(10);
        // Counted from the second request on: the first one loads the keys.
        // Another key is not slowed by it.
        assertThat(as(lecteur("E1").valeur(), "E1").get("/api/stands").statusCode())
                .isEqualTo(200);
    }

    private Instant lastUse(String id) throws Exception {
        try (Connection c = dataSource.getConnection();
                PreparedStatement ps = c.prepareStatement("SELECT derniere_utilisation_le FROM cle_api WHERE id = ?")) {
            ps.setString(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                assertThat(rs.next()).isTrue();
                Timestamp t = rs.getTimestamp(1);
                return t == null ? null : t.toInstant();
            }
        }
    }
}
