package dev.sylvain.planning.api;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;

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
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Several days moved to one state at once: each by the rules of a single day, a report that tells
 * moved from already there from refused from passed, one line of the journal for the batch.
 *
 * <p>The grid: the 11th and the 13th hold a timeslot, the 12th none; the 13th has an empty seat.</p>
 */
@QuarkusTest
class EtatsJourneeBatchTest {

    @Inject
    PlanningPersistenceService persistence;

    @BeforeEach
    void seed() {
        Animateur alice = new Animateur("LOT-A", "Alice", "Martin", LocalDate.of(1990, 1, 1), false);
        Stand stand = new Stand("LOT-S", "Stand lot", Set.of(), 1, 1, false);
        List<PosteAffectation> seats = new ArrayList<>();
        PosteAffectation first = new PosteAffectation(
                "LOT-P1",
                stand,
                new Creneau(9601L, 1, LocalDate.of(2026, 7, 11), LocalTime.of(14, 0), LocalTime.of(16, 0)));
        first.setAnimateur(alice);
        seats.add(first);
        // The 13th: nobody on the seat.
        seats.add(new PosteAffectation(
                "LOT-P2",
                stand,
                new Creneau(9602L, 3, LocalDate.of(2026, 7, 13), LocalTime.of(14, 0), LocalTime.of(16, 0))));
        persistence.persist(new PlanningEvenement(LocalDate.of(2026, 7, 11), List.of(alice), seats));
    }

    @AfterEach
    void reset() {
        given().header("X-Edition-Id", "E1")
                .when()
                .post("/api/planning/reset")
                .then()
                .statusCode(200);
    }

    @Test
    void thePreviewListsEachDayWithItsPrerequisitesBeforeAnyWrite() {
        given().header("X-Edition-Id", "E1")
                .queryParam("jusqua", "2026-07-13")
                .when()
                .get("/api/etats-journee/2026-07-11/apercu")
                .then()
                .statusCode(200)
                .body("", hasSize(3))
                .body("[1].jour", equalTo("2026-07-12"))
                .body("[1].sansCreneau", equalTo(true))
                .body("[2].sansCreneau", equalTo(false))
                .body("[2].prerequis.find { it.code == 'SIEGES_VIDES' }.satisfait", equalTo(false));
        assertThat(states().values()).containsOnly("A_RELIRE");
    }

    @Test
    void aRangeIsReadInOneOperationAndReportsWhatBecameOfEachDay() {
        batch("2026-07-11", "2026-07-13", "RELUE", "Tout relu", List.of())
                .statusCode(200)
                .body("posees", equalTo(2))
                .body("passees", equalTo(1))
                .body("jours.find { it.jour == '2026-07-12' }.issue", equalTo("PASSEE"))
                .body("jours.find { it.jour == '2026-07-12' }.raison", equalTo("sans_creneau"))
                .body("jours.find { it.jour == '2026-07-11' }.issue", equalTo("POSEE"));
        assertThat(states()).containsEntry("2026-07-11", "RELUE").containsEntry("2026-07-13", "RELUE");

        // Again: already there, nothing written, nothing refused.
        batch("2026-07-11", "2026-07-13", "RELUE", null, List.of())
                .statusCode(200)
                .body("posees", equalTo(0))
                .body("dejaDansCetEtat", equalTo(2))
                .body("refusees", equalTo(0));
    }

    @Test
    void aPassedDayIsLeftAloneAndFreezingLaysTheLockOnTheOthers() {
        batch("2026-07-11", "2026-07-13", "RELUE", "relu", List.of()).statusCode(200);

        batch("2026-07-11", "2026-07-13", "FIGEE", null, List.of("2026-07-13"))
                .statusCode(200)
                .body("posees", equalTo(1))
                .body("jours.find { it.jour == '2026-07-13' }.raison", equalTo("choisie"));

        assertThat(states()).containsEntry("2026-07-11", "FIGEE").containsEntry("2026-07-13", "RELUE");
        // Freezing without a comment kept the reading's: the lock and the reading stay together.
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/etats-journee")
                .then()
                .body("find { it.jour == '2026-07-11' }.commentaire", equalTo("relu"));
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/verrouillages")
                .then()
                .body("size()", equalTo(1));

        batch("2026-07-11", "2026-07-13", "A_RELIRE", null, List.of())
                .statusCode(200)
                .body("posees", equalTo(2));
        assertThat(states()).containsEntry("2026-07-11", "A_RELIRE").containsEntry("2026-07-13", "A_RELIRE");
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/verrouillages")
                .then()
                .body("size()", equalTo(0));
    }

    @Test
    void aReversedOrOutOfEventRangeIsRefusedWhole() {
        batch("2026-07-13", "2026-07-11", "RELUE", null, List.of())
                .statusCode(400)
                .body("message", containsString("inversée"));
        batch("2026-07-10", "2026-07-13", "RELUE", null, List.of())
                .statusCode(400)
                .body("message", containsString("sort de l'événement"));
        assertThat(states().values()).hasSize(2).containsOnly("A_RELIRE");
    }

    @Test
    void theBatchIsOneJournalLineWithoutTheComment() {
        batch("2026-07-11", "2026-07-13", "RELUE", "texte libre secret", List.of())
                .statusCode(200);

        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/historique?entiteId=2026-07-11&limite=20")
                .then()
                .statusCode(200)
                .body(containsString("JOURNEES_ETAT_CHANGE"))
                .body(not(containsString("texte libre secret")))
                .body("findAll { it.action == 'JOURNEES_ETAT_CHANGE' }", hasSize(1));
    }

    private Map<String, String> states() {
        Map<String, String> states = new java.util.LinkedHashMap<>();
        List<Map<String, Object>> rows = given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/etats-journee")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath()
                .getList("$");
        rows.forEach(row -> states.put((String) row.get("jour"), (String) row.get("etat")));
        return states;
    }

    private static ValidatableResponse batch(
            String from, String to, String etat, String commentaire, List<String> passer) {
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("etat", etat);
        body.put("jusqua", to);
        body.put("commentaire", commentaire);
        body.put("passer", passer);
        return given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body(body)
                .when()
                .post("/api/etats-journee/" + from + "/lot")
                .then();
    }
}
