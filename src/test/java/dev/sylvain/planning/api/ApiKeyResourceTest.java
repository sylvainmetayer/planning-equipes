package dev.sylvain.planning.api;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.startsWith;

import dev.sylvain.planning.service.apikey.ApiKeyService;
import dev.sylvain.planning.service.compte.SessionOpenings;
import dev.sylvain.planning.service.journal.CatalogueActions;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The screen's side of the named API keys (ADR 0136): made, listed, renewed and revoked by an administrator. */
@QuarkusTest
class ApiKeyResourceTest {

    @Inject
    dev.sylvain.planning.testing.OwnerDataSource dataSource;

    @Inject
    ApiKeyService keys;

    @Inject
    SessionOpenings openings;

    @AfterEach
    void clean() throws Exception {
        try (Connection c = dataSource.getConnection();
                PreparedStatement ps = c.prepareStatement("DELETE FROM cle_api")) {
            ps.executeUpdate();
        }
        keys.invalidate();
    }

    private String session(long secondsAgo) {
        String session = "s-" + UUID.randomUUID();
        openings.record(session, Instant.now().minusSeconds(secondsAgo));
        return session;
    }

    private Response create(String nom, String role, List<String> editions, String expireLe, long signedAgo) {
        String body = "{\"nom\":\"" + nom + "\",\"role\":\"" + role + "\",\"editions\":["
                + String.join(",", editions.stream().map(e -> "\"" + e + "\"").toList()) + "]"
                + (expireLe == null ? "" : ",\"expireLe\":\"" + expireLe + "\"") + "}";
        return given().header("X-Edition-Id", "E1")
                .cookie("planning-session", session(signedAgo))
                .contentType(ContentType.JSON)
                .body(body)
                .post("/api/cles-api");
    }

    @Test
    void theValueIsShownOnceAndOnlyItsPrefixAndFingerprintAreKept() throws Exception {
        Response created = create("Tableau de bord", "LECTEUR", List.of("E1"), null, 0);
        created.then().statusCode(201);
        String value = created.path("valeur");
        String id = created.path("cle.id");
        assertThat(value).startsWith("apk_");
        assertThat(created.<String>path("cle.prefixe")).isEqualTo(value.substring(0, 8));

        String list = given().header("X-Edition-Id", "E1")
                .get("/api/cles-api")
                .then()
                .statusCode(200)
                .extract()
                .asString();
        assertThat(list).contains(id).contains("Tableau de bord").doesNotContain(value);
        assertThat(list).doesNotContain("empreinte").doesNotContain("valeur");

        try (Connection c = dataSource.getConnection();
                PreparedStatement ps = c.prepareStatement("SELECT empreinte, prefixe FROM cle_api WHERE id = ?")) {
            ps.setString(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getString("empreinte")).hasSize(64).isNotEqualTo(value);
                assertThat(rs.getString("prefixe")).isEqualTo(value.substring(0, 8));
            }
        }
    }

    @Test
    void aKeyNeedsANameARoleAnExistingEditionAndAFutureExpiry() {
        create("", "LECTEUR", List.of("E1"), null, 0).then().statusCode(400);
        create("x", "ADMIN", List.of("E1"), null, 0).then().statusCode(400);
        create("x", "LECTEUR", List.of(), null, 0).then().statusCode(400);
        create("x", "LECTEUR", List.of("INCONNUE"), null, 0).then().statusCode(400);
        create("x", "LECTEUR", List.of("E1"), "2020-01-01T00:00:00Z", 0).then().statusCode(400);
        assertThat(keys.list()).isEmpty();
    }

    @Test
    void creatingAndRenewingAskForARecentSignIn() {
        create("Vieux", "LECTEUR", List.of("E1"), null, 11 * 60)
                .then()
                .statusCode(409)
                .body("code", startsWith("RECONNEXION_REQUISE_"));
        String id = create("Récent", "LECTEUR", List.of("E1"), null, 0).path("cle.id");
        given().header("X-Edition-Id", "E1")
                .cookie("planning-session", session(11 * 60))
                .contentType(ContentType.JSON)
                .body("{}")
                .post("/api/cles-api/" + id + "/rotation")
                .then()
                .statusCode(409);
    }

    @Test
    void theNumberOfKeysInForceIsCapped() {
        for (int i = 0; i < 20; i++) {
            create("k" + i, "LECTEUR", List.of("E1"), null, 0).then().statusCode(201);
        }
        create("de trop", "LECTEUR", List.of("E1"), null, 0).then().statusCode(409);
        // A revoked key frees its place.
        String id = keys.list().get(0).id();
        given().header("X-Edition-Id", "E1")
                .delete("/api/cles-api/" + id)
                .then()
                .statusCode(200);
        create("enfin", "LECTEUR", List.of("E1"), null, 0).then().statusCode(201);
    }

    @Test
    void revokingKeepsTheRowAndSaysSo() {
        String id = create("À révoquer", "ORGANISATEUR", List.of("E1"), null, 0).path("cle.id");
        given().header("X-Edition-Id", "E1")
                .delete("/api/cles-api/" + id)
                .then()
                .statusCode(200)
                .body("statut", equalTo("REVOQUEE"));
        // Twice is not an error, an unknown id is a 404.
        given().header("X-Edition-Id", "E1")
                .delete("/api/cles-api/" + id)
                .then()
                .statusCode(200);
        given().header("X-Edition-Id", "E1")
                .delete("/api/cles-api/inconnue")
                .then()
                .statusCode(404);
        assertThat(keys.list()).extracting(ApiKeyService.ApiKey::statut).containsExactly("REVOQUEE");
    }

    @Test
    void aRevokedKeyCannotBeRenewed() {
        String id = create("k", "LECTEUR", List.of("E1"), null, 0).path("cle.id");
        given().header("X-Edition-Id", "E1")
                .delete("/api/cles-api/" + id)
                .then()
                .statusCode(200);
        given().header("X-Edition-Id", "E1")
                .cookie("planning-session", session(0))
                .contentType(ContentType.JSON)
                .body("{}")
                .post("/api/cles-api/" + id + "/rotation")
                .then()
                .statusCode(409);
    }

    @Test
    void creationRenewalAndRevocationAreActionsOfTheJournal() {
        assertThat(CatalogueActions.forRoute("ApiKeyResource#create")).isPresent();
        assertThat(CatalogueActions.forRoute("ApiKeyResource#rotate")).isPresent();
        assertThat(CatalogueActions.forRoute("ApiKeyResource#revoke")).isPresent();
        String id = create("Journalisée", "LECTEUR", List.of("E1"), null, 0).path("cle.id");
        given().header("X-Edition-Id", "E1")
                .delete("/api/cles-api/" + id)
                .then()
                .statusCode(200);
        String history = given().header("X-Edition-Id", "E1")
                .get("/api/historique")
                .then()
                .statusCode(200)
                .extract()
                .asString();
        assertThat(history)
                .contains("CLE_API_CREEE")
                .contains("CLE_API_REVOQUEE")
                .contains(id);
        // The key's name and value never go in: an id, as everywhere else.
        assertThat(history).doesNotContain("Journalisée");
    }
}
