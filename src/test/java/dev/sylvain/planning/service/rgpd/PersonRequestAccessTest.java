package dev.sylvain.planning.service.rgpd;

import static dev.sylvain.planning.OidcTests.token;
import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.OidcTests;
import dev.sylvain.planning.service.compte.Compte;
import dev.sylvain.planning.service.compte.CompteService;
import dev.sylvain.planning.service.compte.RoleHabilitation;
import dev.sylvain.planning.service.edition.EditionService;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Who may reach the requests of one person (ADR 0146): the administrator alone. An organiser,
 * even of every edition, and a lecteur are refused on every route — search, preview, export,
 * anonymisation, deletion — and the export is a raw personal export, never cached.
 */
@QuarkusTest
@TestProfile(OidcTests.Profil.class)
class PersonRequestAccessTest {

    private static final String BASE = "/api/demandes-personne";

    @Inject
    CompteService comptes;

    @Inject
    EditionService editions;

    private String bearerOf(RoleHabilitation role, String editionId) {
        String email = "demande-" + UUID.randomUUID() + "@example.org";
        Compte compte = comptes.create(email, null);
        comptes.grant(compte.id(), role, editionId, null);
        return token("s-" + UUID.randomUUID(), email, true);
    }

    private static String body(String editionId) {
        return "{\"fiches\": [{\"editionId\": \"" + editionId + "\", \"animateurId\": \"A1\"}],"
                + " \"demandeur\": \"PERSONNE\", \"verification\": \"PIECE_IDENTITE\"}";
    }

    @Test
    void onlyAnAdministratorReachesTheRoutesAndTheExportIsNeverCached() throws Exception {
        String admin = bearerOf(RoleHabilitation.ADMIN, null);
        String scenario = Files.readString(Path.of("src/main/resources/scenarios/scenario-complet.yaml"))
                .replace(
                        "schemaVersion: 7\n",
                        "schemaVersion: 7\nedition:\n  nom: Accès demande " + UUID.randomUUID() + "\n");
        String edition = given().header("X-Edition-Id", "E1")
                .header("Authorization", admin)
                .contentType("application/x-yaml; charset=UTF-8")
                .body(scenario.getBytes(StandardCharsets.UTF_8))
                .post("/api/reference-data/import-scenario-fichier")
                .then()
                .statusCode(200)
                .extract()
                .path("editionId");
        try {
            String organiser = bearerOf(RoleHabilitation.ORGANISATEUR, null);
            String lecteur = bearerOf(RoleHabilitation.LECTEUR, "E1");

            for (String refused : new String[] {organiser, lecteur}) {
                given().header("Authorization", refused)
                        .contentType("application/json")
                        .body("{\"q\": \"blanc\"}")
                        .post(BASE + "/candidats")
                        .then()
                        .statusCode(403);
                for (String route : new String[] {"/apercu", "/export", "/anonymisation", "/suppression"}) {
                    given().header("Authorization", refused)
                            .contentType("application/json")
                            .body(body(edition))
                            .post(BASE + route)
                            .then()
                            .statusCode(403);
                }
            }
            given().header("Authorization", admin)
                    .contentType("application/json")
                    .body("{\"q\": \"blanc\"}")
                    .post(BASE + "/candidats")
                    .then()
                    .statusCode(200);
            var export = given().header("Authorization", admin)
                    .contentType("application/json")
                    .body(body(edition))
                    .post(BASE + "/export")
                    .then()
                    .statusCode(200)
                    .extract();
            assertThat(export.header("Cache-Control")).isEqualTo("no-store");
            assertThat(export.contentType()).startsWith("application/pdf");
            assertThat(export.header("Content-Disposition")).startsWith("attachment");
            assertThat(export.asByteArray()).startsWith("%PDF".getBytes(StandardCharsets.US_ASCII));
        } finally {
            editions.delete(edition);
        }
    }
}
