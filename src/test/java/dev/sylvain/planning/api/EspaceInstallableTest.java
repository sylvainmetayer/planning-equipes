package dev.sylvain.planning.api;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.Edition;
import dev.sylvain.planning.service.EditionContext;
import dev.sylvain.planning.service.edition.EditionService;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/**
 * The espace can be added to a phone's home screen: its manifest lives under
 * the person's own address (the token is already in every call's path, so no
 * new public route and nothing more exposed), and the icons — the instance's
 * mark, nothing personal — are the only tokenless routes.
 */
@QuarkusTest
class EspaceInstallableTest {

    private static final String EDITION_INACTIVE = "Édition installable inactive";

    @Inject
    ReferenceDataService referenceData;

    @Inject
    EditionService editionService;

    @Inject
    EditionContext editionContext;

    private String token() {
        Animateur animateur = referenceData.createAnimateur(
                new Animateur(null, "Alice", "Installable", LocalDate.of(1990, 1, 1), false));
        return referenceData.listAnimateurs().stream()
                .filter(candidat -> candidat.getId().equals(animateur.getId()))
                .findFirst()
                .orElseThrow()
                .getAccessToken();
    }

    @Test
    void theManifestIsTheEspacesOwnAndNeedsNoSession() {
        String token = token();
        Response response = given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/espace-animateur/" + token + "/manifeste.webmanifest");
        response.then()
                .statusCode(200)
                .contentType(containsString("application/manifest+json"))
                .header("Cache-Control", containsString("private"))
                .header("Referrer-Policy", equalTo("no-referrer"))
                .body("name", equalTo("Planning Équipes"))
                .body("short_name", equalTo("Planning Équipes"))
                .body("display", equalTo("standalone"))
                .body("start_url", equalTo("/animateur/" + token))
                .body("scope", equalTo("/animateur/" + token))
                .body("theme_color", equalTo("#3a6ea5"))
                .body("icons.sizes", org.hamcrest.Matchers.hasItems("192x192", "512x512"))
                .body("icons.type", org.hamcrest.Matchers.everyItem(equalTo("image/png")));
        // The icons are the instance's, never the person's: no token in their addresses.
        assertThat(response.jsonPath().getList("icons.src", String.class))
                .containsExactly("/api/branding/icone/192", "/api/branding/icone/512")
                .noneMatch(src -> src.contains(token));
        // The CSP already lets the manifest and the icons through, with no directive widened for them.
        String csp = response.header("Content-Security-Policy");
        assertThat(csp).contains("default-src 'self'").doesNotContain("manifest-src");
    }

    /** Exactly like every other route of the espace: no hint on whether a token exists. */
    @Test
    void anUnknownTokenAndAnInactiveEditionAnswerTheSame404() {
        String unknown = given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/espace-animateur/jeton-invente/manifeste.webmanifest")
                .then()
                .statusCode(404)
                .extract()
                .asString();
        editionService.listEditions().stream()
                .filter(edition -> EDITION_INACTIVE.equals(edition.getNom()))
                .forEach(edition -> editionService.delete(edition.getId()));
        String inactive = editionService
                .create(new Edition(null, EDITION_INACTIVE, false, null))
                .getId();
        String token = editionContext.executeIn(inactive, () -> {
            String id = referenceData
                    .createAnimateur(new Animateur(null, "Bruno", "Inactif", LocalDate.of(1991, 3, 3), false))
                    .getId();
            return referenceData.listAnimateurs().stream()
                    .filter(candidat -> candidat.getId().equals(id))
                    .findFirst()
                    .orElseThrow()
                    .getAccessToken();
        });
        try {
            String answer = given().header("X-Edition-Id", "E1")
                    .when()
                    .get("/api/espace-animateur/" + token + "/manifeste.webmanifest")
                    .then()
                    .statusCode(404)
                    .extract()
                    .asString();
            assertThat(answer).isEqualTo(unknown);
        } finally {
            editionService.delete(inactive);
        }
    }

    @Test
    void theNeutralIconsAreServedWithoutTokenAtBothSizes() throws Exception {
        for (int size : new int[] {192, 512}) {
            byte[] png = given().when()
                    .get("/api/branding/icone/" + size)
                    .then()
                    .statusCode(200)
                    .contentType("image/png")
                    .extract()
                    .asByteArray();
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
            assertThat(image.getWidth()).isEqualTo(size);
            assertThat(image.getHeight()).isEqualTo(size);
        }
        given().when().get("/api/branding/icone/256").then().statusCode(404);
        given().when().get("/api/branding/icone/abc").then().statusCode(404);
    }

    @Test
    void theManifestHoldsNothingPersonal() {
        String body = given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/espace-animateur/" + token() + "/manifeste.webmanifest")
                .then()
                .statusCode(200)
                .body(not(containsString("Alice")))
                .body(not(containsString("Installable")))
                .extract()
                .asString();
        assertThat(body).doesNotContain("@");
    }
}
