package dev.sylvain.planning.api;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.anyOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;

import dev.sylvain.planning.config.DevMode;
import dev.sylvain.planning.testing.ActiveEdition;
import io.quarkus.test.junit.QuarkusMock;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * The wall display end to end: the admin creates, lists and revokes links, and
 * a link opens the view of the day on the server's clock — a frozen one here,
 * so that « the shift under way » means the same thing on every run.
 */
@QuarkusTest
class AffichageMuralResourceTest {

    @Inject
    dev.sylvain.planning.testing.OwnerDataSource dataSource;

    private static final String JOUR = "2026-07-08";

    /** A server launched with {@code quarkus:dev}, as far as the clock's guard can tell. */
    private static final class DevModeActif extends DevMode {
        @Override
        public boolean isActive() {
            return true;
        }
    }

    @AfterEach
    void handEverythingBack() {
        QuarkusMock.installMockForType(new DevModeActif(), DevMode.class);
        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body("{\"dateDuJour\":null}")
                .when()
                .put("/api/horloge")
                .then()
                .statusCode(200);
        for (Object id : given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/affichage-mural")
                .jsonPath()
                .getList("id")) {
            given().header("X-Edition-Id", "E1").when().delete("/api/affichage-mural/" + id);
        }
        given().header("X-Edition-Id", "E1")
                .when()
                .post("/api/planning/reset")
                .then()
                .statusCode(200);
    }

    @Test
    void theAdminCreatesListsAndRevokesALink() {
        JsonPath cree = create("{\"libelle\":\"TV PC sécurité\"}");
        String token = cree.getString("token");
        long id = cree.getLong("link.id");

        assertThat(token).hasSizeGreaterThanOrEqualTo(40);
        assertThat(cree.getBoolean("link.fullNames")).isFalse();
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/affichage-mural")
                .then()
                .statusCode(200)
                .body("find { it.id == " + id + " }.libelle", equalTo("TV PC sécurité"))
                // Only the hash is stored: the list has no token to give back.
                .body("find { it.id == " + id + " }", not(hasKey("token")));

        given().header("X-Edition-Id", "E1")
                .when()
                .delete("/api/affichage-mural/" + id)
                .then()
                .statusCode(204);

        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/affichage-mural")
                .then()
                .statusCode(200)
                .body("id", not(hasItem((int) id)));
        given().header("X-Edition-Id", "E1")
                .when()
                .delete("/api/affichage-mural/" + id)
                .then()
                .statusCode(404);
    }

    @Test
    void creationAndRevocationAreJournalledButReadsAreNot() {
        JsonPath cree = create("{\"libelle\":\"Accueil\"}");
        String id = String.valueOf(cree.getLong("link.id"));
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/mural/" + cree.getString("token"))
                .then()
                .statusCode(200);
        given().header("X-Edition-Id", "E1")
                .when()
                .delete("/api/affichage-mural/" + id)
                .then()
                .statusCode(204);

        JsonPath historique = given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/historique")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath();

        assertThat(historique.getString("find { it.action == 'AFFICHAGE_MURAL_CREE' }.entiteId"))
                .isEqualTo(id);
        assertThat(historique.getString("find { it.action == 'AFFICHAGE_MURAL_REVOQUE' }.entiteId"))
                .isEqualTo(id);
        // The token never reaches the history, in any column.
        assertThat(historique.prettify()).doesNotContain(cree.getString("token"));
    }

    @Test
    void aLinkNeedsALabelAndKnownEmplacements() {
        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body("{\"libelle\":\"  \"}")
                .when()
                .post("/api/affichage-mural")
                .then()
                .statusCode(400);
        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body("{\"libelle\":\"Zone\",\"emplacements\":[\"nulle-part\"]}")
                .when()
                .post("/api/affichage-mural")
                .then()
                .statusCode(400)
                .body("message", containsString("nulle-part"));
    }

    /**
     * A zone's link keeps its restriction when its emplacement is deleted: the
     * foreign key drops the emplacement from the filter, and the screen then
     * shows nothing rather than, silently, the whole edition.
     */
    @Test
    void aRestrictedLinkOutlivesItsEmplacementWithoutShowingEverything() {
        solveScenario();
        String emplacement = given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body("{\"nom\":\"Zone mural\"}")
                .when()
                .post("/api/emplacements")
                .then()
                .statusCode(200)
                .extract()
                .path("id");
        JsonPath cree = create("{\"libelle\":\"Zone\",\"emplacements\":[\"" + emplacement + "\"]}");
        assertThat(cree.getBoolean("link.restricted")).isTrue();
        assertThat(cree.getList("link.emplacements", String.class)).containsExactly(emplacement);

        given().header("X-Edition-Id", "E1")
                .when()
                .delete("/api/emplacements/" + emplacement)
                .then()
                .statusCode(anyOf(equalTo(200), equalTo(204)));

        long id = cree.getLong("link.id");
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/affichage-mural")
                .then()
                .body("find { it.id == " + id + " }.restricted", equalTo(true))
                .body("find { it.id == " + id + " }.emplacements", org.hamcrest.Matchers.empty());
        assertThat(view(cree.getString("token")).getList("stands")).isEmpty();
    }

    /** Unknown and revoked answer the same thing: nothing tells a dead link from an invented one. */
    @Test
    void unknownAndRevokedTokensGetTheSameAnswer() {
        JsonPath cree = create("{\"libelle\":\"TV\"}");
        given().header("X-Edition-Id", "E1")
                .when()
                .delete("/api/affichage-mural/" + cree.getLong("link.id"))
                .then()
                .statusCode(204);

        Response revoque = given().header("X-Edition-Id", "E1").when().get("/api/mural/" + cree.getString("token"));
        Response inconnu = given().header("X-Edition-Id", "E1").when().get("/api/mural/jeton-invente-de-toutes-pieces");

        assertThat(revoque.statusCode()).isEqualTo(404);
        assertThat(inconnu.statusCode()).isEqualTo(404);
        assertThat(revoque.body().asString()).isEqualTo(inconnu.body().asString());
    }

    @Test
    void theViewIsNeverCachedNorIndexed() {
        String token = create("{\"libelle\":\"TV\"}").getString("token");

        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/mural/" + token)
                .then()
                .statusCode(200)
                .header("Cache-Control", "no-store")
                .header("X-Robots-Tag", containsString("noindex"));
    }

    /**
     * On the frozen day, between the two slots of {@code scenario.yml}: the
     * afternoon is ahead, names are the first name and an initial, and the
     * last read is stamped on the link.
     */
    @Test
    void theViewReadsThePersistedPlanOnTheServerClock() {
        solveScenario();
        freezeClock(JOUR, "13:30");
        JsonPath cree = create("{\"libelle\":\"TV\"}");

        JsonPath vue = view(cree.getString("token"));

        assertThat(vue.getString("jour")).isEqualTo(JOUR);
        assertThat(vue.getString("now")).isEqualTo(JOUR + "T13:30:00");
        assertThat(vue.getString("libelle")).isEqualTo("TV");
        assertThat(vue.getList("stands")).isNotEmpty();
        // Minimised: an initial, a second letter where two of the day's people
        // would read the same, the whole name only past that.
        List<String> noms = vue.getList("stands.vacations.flatten().noms.flatten()", String.class);
        assertThat(noms).isNotEmpty().anySatisfy(nom -> assertThat(nom).matches(".+ \\p{Lu}\\."));
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/affichage-mural")
                .then()
                .body("find { it.id == " + cree.getLong("link.id") + " }.lastAccessAt", notNullValue());
    }

    @Test
    void fullNamesOnlyWhenTheLinkWasCreatedSo() {
        solveScenario();
        freezeClock(JOUR, "13:30");
        String token = create("{\"libelle\":\"TV\",\"fullNames\":true}").getString("token");

        List<String> noms = view(token).getList("stands.vacations.flatten().noms.flatten()", String.class);

        assertThat(noms).isNotEmpty().noneSatisfy(nom -> assertThat(nom).matches(".+ \\p{Lu}\\."));
    }

    /**
     * The television hangs in a public room: a phone number on every fiche
     * reaches neither the view a link opens — full names or not — nor the
     * admin's print of the day.
     */
    @Test
    void noPhoneNumberReachesTheWall() throws SQLException {
        solveScenario();
        freezeClock(JOUR, "13:30");
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement()) {
            statement.executeUpdate("UPDATE animateur SET telephone = '06 99 88 77 66'");
        }
        String initiales = create("{\"libelle\":\"TV\"}").getString("token");
        String complets = create("{\"libelle\":\"TV noms\",\"fullNames\":true}").getString("token");

        for (String token : List.of(initiales, complets)) {
            assertThat(given().header("X-Edition-Id", "E1")
                            .when()
                            .get("/api/mural/" + token)
                            .then()
                            .statusCode(200)
                            .extract()
                            .asString())
                    .isNotBlank()
                    .doesNotContain("06 99 88 77 66");
        }
        assertThat(given().header("X-Edition-Id", "E1")
                        .queryParam("date", JOUR)
                        .when()
                        .get("/api/affichage-mural/apercu")
                        .then()
                        .statusCode(200)
                        .extract()
                        .asString())
                .doesNotContain("06 99 88 77 66");
    }

    /** A replacement made on the mode jour J screen shows at the next read, with no republication. */
    @Test
    void anAbsenceMarkedOnTheDayShowsAtTheNextRead() {
        solveScenario();
        freezeClock(JOUR, "13:30");
        String token = create("{\"libelle\":\"TV\"}").getString("token");
        int libresAvant = emptySeats(view(token));
        String absent = given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/jour-j?date=" + JOUR + "&maintenant=" + JOUR + "T13:30")
                .jsonPath()
                .getString("animateursDeService[0].animateurId");

        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body("{\"animateurId\":\"" + absent + "\"}")
                .when()
                .post("/api/jour-j/absences?date=" + JOUR + "&maintenant=" + JOUR + "T13:30")
                .then()
                .statusCode(200);

        assertThat(emptySeats(view(token))).isGreaterThan(libresAvant);
    }

    /**
     * « Imprimer cette journée » (issue #712): the day the admin asks for, under
     * the session and without any link — full names, every stand, never
     * cached — and a date that is not one is refused rather than guessed.
     */
    @Test
    void theAdminPrintsAnyDayWithoutALink() {
        solveScenario();
        freezeClock(JOUR, "13:30");

        JsonPath apercu = given().header("X-Edition-Id", "E1")
                .queryParam("date", JOUR)
                .when()
                .get("/api/affichage-mural/apercu")
                .then()
                .statusCode(200)
                .header("Cache-Control", "no-store")
                .extract()
                .jsonPath();

        assertThat(apercu.getString("jour")).isEqualTo(JOUR);
        assertThat(apercu.getList("stands")).isNotEmpty();
        assertThat(apercu.getList("stands.vacations.flatten().noms.flatten()", String.class))
                .isNotEmpty()
                .noneSatisfy(nom -> assertThat(nom).matches(".+ \\p{Lu}\\."));
        assertThat(given().header("X-Edition-Id", "E1")
                        .when()
                        .get("/api/affichage-mural")
                        .jsonPath()
                        .getList("id"))
                .isEmpty();
        given().header("X-Edition-Id", "E1")
                .queryParam("date", "demain")
                .when()
                .get("/api/affichage-mural/apercu")
                .then()
                .statusCode(400);
    }

    /**
     * A day other than the one under way is printed as of its own start: the
     * sheet, alerts included, does not depend on when it is asked for.
     */
    @Test
    void printingAnotherDayDoesNotDependOnTheClock() {
        solveScenario();
        freezeClock("2026-07-09", "10:00");
        JsonPath lendemain = preview(JOUR);
        freezeClock("2026-07-12", "18:45");
        JsonPath plusTard = preview(JOUR);

        assertThat(lendemain.getString("jour")).isEqualTo(JOUR);
        assertThat(lendemain.getString("now")).startsWith(JOUR + "T00:00");
        assertThat(plusTard.getString("now")).isEqualTo(lendemain.getString("now"));
        assertThat(plusTard.getList("alerts")).isEqualTo(lendemain.getList("alerts"));
    }

    private static JsonPath preview(String date) {
        return given().header("X-Edition-Id", "E1")
                .queryParam("date", date)
                .when()
                .get("/api/affichage-mural/apercu")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath();
    }

    @Test
    void deletingTheEditionTakesItsLinksAlong() {
        String edition = given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body("{\"nom\":\"Mural éphémère\"}")
                .when()
                .post("/api/editions")
                .then()
                .statusCode(200)
                .extract()
                .path("id");
        String token = given().header("X-Edition-Id", edition)
                .contentType(ContentType.JSON)
                .body("{\"libelle\":\"TV\"}")
                .when()
                .post("/api/affichage-mural")
                .then()
                .statusCode(201)
                .extract()
                .jsonPath()
                .getString("token");
        // Not the active edition: its wall display is closed, like an unknown link (ADR 0072).
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/mural/" + token)
                .then()
                .statusCode(404);
        ActiveEdition.during(
                edition,
                () -> given().header("X-Edition-Id", "E1")
                        .when()
                        .get("/api/mural/" + token)
                        .then()
                        .statusCode(200)
                        .body("edition", equalTo("Mural éphémère")));

        given().header("X-Edition-Id", "E1")
                .when()
                .delete("/api/editions/" + edition)
                .then()
                .statusCode(anyOf(equalTo(200), equalTo(204)));

        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/mural/" + token)
                .then()
                .statusCode(404);
    }

    /**
     * A television reads its link with no edition header: the last read is
     * stamped on the link's own edition, which is where the admin of that
     * edition lists it — and nothing is stamped on the default edition.
     */
    @Test
    void theLastReadIsListedInTheLinksOwnEdition() {
        String edition = given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body("{\"nom\":\"Mural dernier accès\"}")
                .when()
                .post("/api/editions")
                .then()
                .statusCode(200)
                .extract()
                .path("id");
        try {
            JsonPath cree = given().header("X-Edition-Id", edition)
                    .contentType(ContentType.JSON)
                    .body("{\"libelle\":\"TV\"}")
                    .when()
                    .post("/api/affichage-mural")
                    .then()
                    .statusCode(201)
                    .extract()
                    .jsonPath();
            long id = cree.getLong("link.id");
            assertThat(listIn(edition).getString("find { it.id == " + id + " }.libelle"))
                    .isEqualTo("TV");
            assertThat(listIn(edition).getString("find { it.id == " + id + " }.lastAccessAt"))
                    .as("never read yet")
                    .isNull();

            ActiveEdition.during(
                    edition,
                    () -> given().header("X-Edition-Id", "E1")
                            .when()
                            .get("/api/mural/" + cree.getString("token"))
                            .then()
                            .statusCode(200));

            assertThat(listIn(edition).getString("find { it.id == " + id + " }.lastAccessAt"))
                    .isNotNull();
            assertThat(given().header("X-Edition-Id", "E1")
                            .when()
                            .get("/api/affichage-mural")
                            .jsonPath()
                            .getList("id"))
                    .doesNotContain((int) id);
        } finally {
            given().header("X-Edition-Id", "E1").when().delete("/api/editions/" + edition);
        }
    }

    private static JsonPath listIn(String edition) {
        return given().header("X-Edition-Id", edition)
                .when()
                .get("/api/affichage-mural")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath();
    }

    @Test
    void theQrCodeIsAGridOfModules() {
        JsonPath qr = given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body("{\"link\":\"https://planning.example.org/mural/abc\"}")
                .when()
                .post("/api/affichage-mural/qr-code")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath();

        int size = qr.getInt("size");
        assertThat(qr.getList("rows", String.class))
                .hasSize(size)
                .allSatisfy(row -> assertThat(row).matches("[01]{" + size + "}"));
    }

    /* ------------------------------ Fixtures ----------------------------- */

    private static JsonPath create(String body) {
        return given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body(body)
                .when()
                .post("/api/affichage-mural")
                .then()
                .statusCode(201)
                .header("Cache-Control", "no-store")
                .extract()
                .jsonPath();
    }

    private static JsonPath view(String token) {
        return given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/mural/" + token)
                .then()
                .statusCode(200)
                .extract()
                .jsonPath();
    }

    private static int emptySeats(JsonPath vue) {
        return vue.getList("stands.vacations.flatten().emptySeats", Integer.class).stream()
                .mapToInt(Integer::intValue)
                .sum();
    }

    private static void freezeClock(String date, String heure) {
        QuarkusMock.installMockForType(new DevModeActif(), DevMode.class);
        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body(Map.of("dateDuJour", date, "heureDuJour", heure))
                .when()
                .put("/api/horloge")
                .then()
                .statusCode(200);
    }

    private static void solveScenario() {
        String sample = given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/planning/sample?name=scenario.yml")
                .then()
                .statusCode(200)
                .extract()
                .asString();
        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body(sample)
                .when()
                .post("/api/solve?seconds=3")
                .then()
                .statusCode(200);
    }
}
