package dev.sylvain.planning.api;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.service.solve.PlanningPersistenceService;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The free note of a seat: written by natural key, kept when a solve rewrites the seats, orphaned when its seat goes. */
@QuarkusTest
class NoteSiegeResourceTest {

    private static final LocalDate JOUR = LocalDate.of(2026, 7, 11);
    private static final String CLE = "/api/notes-sieges/NS-S1/2026-07-11/14:00/16:00";

    @Inject
    PlanningPersistenceService persistence;

    @Inject
    dev.sylvain.planning.testing.OwnerDataSource dataSource;

    @Inject
    dev.sylvain.planning.testing.NotificationSpy spy;

    @BeforeEach
    void seed() {
        execute("DELETE FROM note_siege");
        persistSeat("NS-P1", LocalTime.of(14, 0));
    }

    @Test
    void anUnreadableKeyOrStampIsRefusedWithItsReason() {
        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body(Map.of("texte", "x"))
                .put("/api/notes-sieges/NS-S1/pas-un-jour/14:00/16:00")
                .then()
                .statusCode(400)
                .body("message", containsString("Journée illisible"));
        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body(Map.of("texte", "x"))
                .put("/api/notes-sieges/NS-S1/2026-07-11/midi/16:00")
                .then()
                .statusCode(400)
                .body("message", containsString("Heure illisible"));
        given().header("X-Edition-Id", "E1")
                .queryParam("modifieLe", "hier")
                .delete(CLE)
                .then()
                .statusCode(400)
                .body("message", containsString("Date de modification illisible"));
    }

    @Test
    void aNoteIsLaidChangedReadAndDeletedByTheSeatsNaturalKey() {
        String stamp = put("Julie prend le relais, elle a la clé", null)
                .statusCode(200)
                .body("orpheline", equalTo(false))
                .body("texte", equalTo("Julie prend le relais, elle a la clé"))
                .extract()
                .path("modifieLe");

        put("Clé à la réserve", stamp).statusCode(200).body("texte", equalTo("Clé à la réserve"));

        given().header("X-Edition-Id", "E1")
                .queryParam("jour", "2026-07-11")
                .when()
                .get("/api/notes-sieges")
                .then()
                .statusCode(200)
                .body("", hasSize(1))
                .body("[0].standId", equalTo("NS-S1"))
                .body("[0].heureDebut", equalTo("14:00:00"));

        given().header("X-Edition-Id", "E1").when().delete(CLE).then().statusCode(204);
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/notes-sieges")
                .then()
                .body("", hasSize(0));
    }

    @Test
    void aLongNoteIsRefusedWithAClearMessage() {
        put("x".repeat(281), null).statusCode(400).body("message", containsString("280 caractères au plus"));
        put("x".repeat(280), null).statusCode(200);
        put("   ", null).statusCode(400);
    }

    @Test
    void aNoteCannotBeLaidOnAKeyNoSeatCarries() {
        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body(Map.of("texte", "ailleurs"))
                .when()
                .put("/api/notes-sieges/NS-S1/2026-07-11/09:00/10:00")
                .then()
                .statusCode(400);
    }

    @Test
    void aConcurrentWriteIsRefusedAsStale() {
        String stamp = put("première", null).statusCode(200).extract().path("modifieLe");
        // Somebody else wrote since: the second session still holds the first stamp.
        put("de l'autre session", stamp).statusCode(200);

        put("la mienne", stamp).statusCode(409).body("modifieLe", org.hamcrest.Matchers.notNullValue());
        // And a note believed new, when one exists, is the same refusal.
        put("croyait neuve", null).statusCode(409);
        given().header("X-Edition-Id", "E1")
                .queryParam("modifieLe", stamp)
                .when()
                .delete(CLE)
                .then()
                .statusCode(409);
    }

    @Test
    void theNoteFollowsTheSeatThroughARewriteAndIsOrphanedWhenTheSeatGoes() {
        put("à garder", null).statusCode(200);

        // A solve rewrites every seat, under new ids: same stand, day and hours.
        persistSeat("NS-P2", LocalTime.of(14, 0));
        assertThat(orphans()).isEmpty();

        // The seat is now at other hours: the note is kept, flagged, never moved.
        persistSeat("NS-P3", LocalTime.of(15, 0));
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/notes-sieges")
                .then()
                .body("[0].orpheline", equalTo(true))
                .body("[0].texte", equalTo("à garder"));

        given().header("X-Edition-Id", "E1").when().delete(CLE).then().statusCode(204);
        assertThat(orphans()).isEmpty();
    }

    @Test
    void layingANoteIsJournalledWithoutItsValue() {
        put("secret : téléphone 06 00 00 00 00", null).statusCode(200);

        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/historique?entiteId=NS-S1&limite=20")
                .then()
                .statusCode(200)
                .body(containsString("NOTE_SIEGE_ENREGISTREE"))
                .body(containsString("texte"))
                .body(org.hamcrest.Matchers.not(containsString("téléphone")));
        // No notification carries a note either.
        assertThat(spy.of(dev.sylvain.planning.service.notification.Notification.class)
                        .toString())
                .doesNotContain("téléphone");
    }

    private List<Object> orphans() {
        return given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/notes-sieges")
                .then()
                .extract()
                .jsonPath()
                .getList("findAll { it.orpheline }");
    }

    private static ValidatableResponse put(String texte, String modifieLe) {
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("texte", texte);
        body.put("modifieLe", modifieLe);
        return given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body(body)
                .when()
                .put(CLE)
                .then();
    }

    private void persistSeat(String posteId, LocalTime debut) {
        Animateur animateur = new Animateur("NS-A", "Alice", "Martin", LocalDate.of(1990, 1, 1), false);
        Stand stand = new Stand("NS-S1", "Stand note", Set.of(), 1, 1, false);
        Creneau creneau = new Creneau(9501L, 1, JOUR, debut, debut.plusHours(2));
        PosteAffectation poste = new PosteAffectation(posteId, stand, creneau);
        poste.setAnimateur(animateur);
        persistence.persist(new PlanningEvenement(JOUR, List.of(animateur), List.of(poste)));
    }

    private void execute(String sql) {
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement()) {
            statement.executeUpdate(sql);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to run " + sql, e);
        }
    }
}
