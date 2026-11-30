package dev.sylvain.planning.api;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.path.json.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * « Relu et accepté » over the API: what a reading may name, what it offers to
 * freeze, and what a solve does to it afterwards.
 *
 * <p>The sample scenario is one day (2026-07-08) on one stand, which is enough
 * for every rule here: the progression counts days, and the withdrawal is
 * decided per day.</p>
 */
@QuarkusTest
class ValidationJourneeResourceTest {

    private static final String JOUR = "2026-07-08";

    @AfterEach
    void resetDatabase() {
        UNAVAILABLE.clear();
        given().header("X-Edition-Id", "E1")
                .when()
                .post("/api/planning/reset")
                .then()
                .statusCode(200);
    }

    /** Solves the sample scenario, which persists a plan for the single day above. */
    private void aPersistedPlan() {
        String sample = given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/planning/sample?name=scenario.yml")
                .then()
                .statusCode(200)
                .extract()
                .asString();
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(problemWithDaysOff(sample))
                .when()
                .post("/api/solve?seconds=3")
                .then()
                .statusCode(200);
    }

    /** Reads the day, with a comment or none; answers the id of the reading. */
    private static String read(String commentaire) {
        Map<String, Object> corps = new java.util.HashMap<>(Map.of("etat", "RELUE"));
        if (commentaire != null) {
            corps.put("commentaire", commentaire);
        }
        return given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(corps)
                .when()
                .put("/api/etats-journee/" + JOUR)
                .then()
                .statusCode(200)
                .extract()
                .jsonPath()
                .getString("validationId");
    }

    @Test
    void readingADayRecordsItAndMovesTheProgression() {
        aPersistedPlan();

        String id = read("Relu avec le responsable");

        assertThat(id).isNotBlank();
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/etats-journee")
                .then()
                .statusCode(200)
                .body("size()", is(1))
                .body("[0].jour", equalTo(JOUR))
                .body("[0].etat", equalTo("RELUE"))
                .body("[0].commentaire", equalTo("Relu avec le responsable"));
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/validations/progression")
                .then()
                .statusCode(200)
                .body("journees", is(1))
                .body("journeesValidees", is(1));
    }

    /** Re-reading a day is a new reading, not a second row. */
    @Test
    void readingADayAgainReplacesItsValidation() {
        aPersistedPlan();

        String premiere = read("Première lecture");
        assertThat(read("Deuxième lecture")).isNotEqualTo(premiere);

        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/etats-journee")
                .then()
                .statusCode(200)
                .body("size()", is(1))
                .body("[0].commentaire", equalTo("Deuxième lecture"));
    }

    @Test
    void anUnreadableDayIsRefusedRatherThanIgnored() {
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/validations/prerequis?jour=hier")
                .then()
                .statusCode(400)
                .body(containsString("illisible"));
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/validations/prerequis")
                .then()
                .statusCode(400);
    }

    @Test
    void prerequisitesReadTheDayOfThePersistedPlan() {
        aPersistedPlan();

        JsonPath prerequis = given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/validations/prerequis?jour=" + JOUR)
                .then()
                .statusCode(200)
                .body("jour", equalTo(JOUR))
                .body("validee", is(false))
                .extract()
                .jsonPath();

        List<String> codes = prerequis.getList("prerequis.code");
        assertThat(codes)
                .containsExactlyInAnyOrder(
                        "ECARTS_DURS", "SIEGES_VIDES", "PAUSES_NON_RELAYEES", "POSTES_IRREMPLACABLES");
    }

    /**
     * The one place the two mechanisms meet: a solve that moves a seat of an
     * accepted day withdraws the reading, because nobody has read what the
     * solver has just written.
     *
     * <p>The day is made to move by declaring its holder unavailable — a real
     * late change, and the one thing that makes the move certain rather than
     * hoped for.</p>
     */
    @Test
    void aSolveThatMovesAnAcceptedDayWithdrawsItsValidation() {
        aPersistedPlan();
        read(null);
        markUnavailable(aSeatedAnimateur());

        aPersistedPlan();

        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/etats-journee")
                .then()
                .statusCode(200)
                .body("[0].etat", equalTo("A_RELIRE"));
    }

    /** An animateur the persisted plan seats somewhere on the day. */
    private static String aSeatedAnimateur() {
        String id = PersistedPlan.read("E1").getString("postes.find { it.animateur != null }.animateur.id");
        assertThat(id).as("the sample plan should seat somebody").isNotBlank();
        return id;
    }

    /** A late change the next solve has to work around: this person is out that day, on their fiche. */
    private static void markUnavailable(String animateurId) {
        UNAVAILABLE.add(animateurId);
    }

    /** Animateurs declared out on {@code JOUR}: the solve reads the days off of the problem it is posted. */
    private static final java.util.Set<String> UNAVAILABLE = new java.util.HashSet<>();

    /** The sample problem, with the days off of the fiches declared since. */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> problemWithDaysOff(String sample) {
        Map<String, Object> problem = JsonPath.from(sample).getMap("$");
        for (Map<String, Object> animateur : (List<Map<String, Object>>) problem.get("animateurs")) {
            if (UNAVAILABLE.contains(animateur.get("id"))) {
                List<Object> jours = new java.util.ArrayList<>();
                if (animateur.get("joursIndisponibles") instanceof List<?> existing) {
                    jours.addAll(existing);
                }
                jours.add(JOUR);
                animateur.put("joursIndisponibles", jours);
            }
        }
        return problem;
    }

    /** The publication panel says how many days would go out unread. */
    @Test
    void thePublicationPreviewCountsTheDaysNobodyHasRead() {
        aPersistedPlan();

        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/planning/publication")
                .then()
                .statusCode(200)
                .body("journeesNonValidees", is(1));

        read(null);

        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/planning/publication")
                .then()
                .statusCode(200)
                .body("journeesNonValidees", is(0));
    }

    /**
     * The last look: three counts read on the persisted plan, matching what the
     * Règles du planning screen says of the same plan, and nothing named.
     */
    @Test
    @SuppressWarnings("unchecked")
    void thePublicationPreviewCountsEmptySeatsMandatoryBreachesAndTheMissingContact() {
        aPersistedPlan();
        JsonPath analysis = given().header("X-Edition-Id", "E1")
                .when()
                .post("/api/constraints/diagnostic")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath();
        int empty = analysis.getInt("postesNonPourvus");
        int breaches = analysis.getList("contraintes", Map.class).stream()
                .filter(c -> c.get("matchCount") != null
                        && !String.valueOf(c.get("score")).startsWith("0hard"))
                .mapToInt(c -> (Integer) c.get("matchCount"))
                .sum();

        // Without the explicit parameter the plan is not scored again: the other readers of the route pay nothing.
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/planning/publication")
                .then()
                .statusCode(200)
                .body("siegesVides", is(empty))
                .body("ecartsObligatoires", is(0));
        given().header("X-Edition-Id", "E1")
                .queryParam("dernierRegard", true)
                .when()
                .get("/api/planning/publication")
                .then()
                .statusCode(200)
                .body("siegesVides", is(empty))
                .body("ecartsObligatoires", is(breaches))
                .body("contactAbsent", is(true));

        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(Map.of("telephone", "01 02 03 04 05"))
                .when()
                .put("/api/parametres-contact")
                .then()
                .statusCode(200);
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/planning/publication")
                .then()
                .statusCode(200)
                .body("contactAbsent", is(false));
    }

    /* ------------------- The state of a day (ADR 0121) ------------------- */

    private static JsonPath setState(String etat) {
        return given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(Map.of("etat", etat))
                .when()
                .put("/api/etats-journee/" + JOUR)
                .then()
                .statusCode(200)
                .extract()
                .jsonPath();
    }

    private static int dayLocks() {
        return given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/verrouillages")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath()
                .getList("findAll { it.type == 'JOUR' }")
                .size();
    }

    @Test
    void aDayGoesThroughItsThreeStatesAndOnlyFrozenHoldsALock() {
        aPersistedPlan();
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/etats-journee")
                .then()
                .statusCode(200)
                .body("size()", is(1))
                .body("[0].jour", equalTo(JOUR))
                .body("[0].etat", equalTo("A_RELIRE"));

        assertThat(setState("RELUE").getString("etat")).isEqualTo("RELUE");
        assertThat(dayLocks()).isZero();

        assertThat(setState("FIGEE").getString("etat")).isEqualTo("FIGEE");
        assertThat(dayLocks()).isEqualTo(1);
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/validations/progression")
                .then()
                .statusCode(200)
                .body("journeesValidees", is(1));

        assertThat(setState("A_RELIRE").getString("etat")).isEqualTo("A_RELIRE");
        assertThat(dayLocks()).isZero();
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/validations/progression")
                .then()
                .statusCode(200)
                .body("journeesValidees", is(0));
    }

    @Test
    void aFrozenDayStaysFrozenAcrossASolve() {
        aPersistedPlan();
        setState("FIGEE");
        markUnavailable(aSeatedAnimateur());

        aPersistedPlan();

        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/etats-journee")
                .then()
                .statusCode(200)
                .body("[0].etat", equalTo("FIGEE"));
    }

    @Test
    void aStateTheDayCannotTakeIsRefused() {
        aPersistedPlan();

        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(Map.of("etat", "VALIDEE"))
                .when()
                .put("/api/etats-journee/" + JOUR)
                .then()
                .statusCode(400);
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(Map.of())
                .when()
                .put("/api/etats-journee/" + JOUR)
                .then()
                .statusCode(400);
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(Map.of("etat", "FIGEE"))
                .when()
                .put("/api/etats-journee/2000-01-01")
                .then()
                .statusCode(400);
        assertThat(dayLocks()).isZero();
    }
}
