package dev.sylvain.planning.api;

import static io.restassured.RestAssured.given;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Duration;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;

/**
 * The staffing need is promised « avant la saisie d'aucun animateur » (issue
 * #416): the seats depend on the stands and the timeslots only, so an edition
 * without a single animateur still gets its bounds — and the payload names
 * what is missing instead of showing a zero.
 */
@QuarkusTest
class StaffingResourceTest {

    @Inject
    DataSource dataSource;

    @Test
    void withStandsAndTimeslotsButNoAnimateurTheBoundsAreProvenAndTheRosterIsNamedMissing() {
        given().header("X-Edition-Id", "E1")
                .when()
                .post("/api/planning/reset")
                .then()
                .statusCode(200);
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body("""
                        {
                          "id":"STAND-STAFFING",
                          "nom":"Stand sans animateur",
                          "typologiesProposees":["STRATEGIE"],
                          "effectifMin":2,
                          "effectifMax":3,
                          "reserveMajeurs":false
                        }
                        """)
                .when()
                .post("/api/stands")
                .then()
                .statusCode(200);
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body("""
                        {
                          "jour":1,
                          "date":"2026-08-01",
                          "heureDebut":"10:00:00",
                          "heureFin":"12:00:00"
                        }
                        """)
                .when()
                .post("/api/creneaux")
                .then()
                .statusCode(200);

        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/staffing")
                .then()
                .statusCode(200)
                // Two seats at once: the bound is at least two, whoever is known.
                .body("minimumTotal", greaterThanOrEqualTo(2))
                .body("picSimultane", equalTo(2))
                .body("parJour.size()", equalTo(1))
                .body("parJour[0].sieges", equalTo(2))
                .body("parJour[0].disponibles", equalTo(0))
                .body("referentielsManquants", contains("ANIMATEURS"))
                // What the « Goulot par compétence » card keys its message on.
                .body("parCompetence.animateursTotal", equalTo(0));

        // Leave a coherent dataset behind for the other test classes.
        seedScenario();
    }

    @Test
    void anEmptyEditionNamesEveryMissingReferential() {
        given().header("X-Edition-Id", "E1")
                .when()
                .post("/api/planning/reset")
                .then()
                .statusCode(200);

        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/staffing")
                .then()
                .statusCode(200)
                .body("minimumTotal", equalTo(0))
                .body("parJour.size()", equalTo(0))
                .body("referentielsManquants", contains("STANDS", "CRENEAUX", "ANIMATEURS"));

        seedScenario();
    }

    /**
     * The need against the past editions: two of them document a category with
     * far more specialists per hour, so it is flagged; a row older than the
     * figure is read without error and ignored; the absence margin is the
     * median of the measured editions and leaves the minimum alone.
     */
    @Test
    void theNeedIsReadAgainstThePastEditionsAndAnOldRowIsIgnored() throws Exception {
        seedScenario();
        io.restassured.path.json.JsonPath besoin = given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/staffing")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath();
        String typologie =
                besoin.getString("parCompetence.parTypologie.find { !it.polyvalent && it.heures > 0 }.typologie");
        String label =
                besoin.getString("parCompetence.parTypologie.find { it.typologie == '" + typologie + "' }.label");
        int minimum = besoin.getInt("minimumTotal");
        String figures = "{\"parTypologie\":[{\"typologie\":\"" + typologie + "\",\"label\":\"" + label
                + "\",\"heures\":1,\"specialistes\":1000}]}";
        // Quoted for the SQL literal below: a label may hold an apostrophe.
        figures = figures.replace("'", "''");
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement()) {
            // The database is shared: what another class's solves recorded would enter the median.
            statement.executeUpdate("DELETE FROM mesure_edition WHERE edition_id <> 'E1'");
            statement.executeUpdate("INSERT INTO mesure_edition (nature, edition_id, edition_nom, kpi) VALUES "
                    + "('INDICATEURS', 'HIST-A', 'Hist A', '" + figures + "'::jsonb), "
                    + "('INDICATEURS', 'HIST-B', 'Hist B', '" + figures + "'::jsonb), "
                    + "('INDICATEURS', 'HIST-C', 'Hist C', '{\"postesTotal\":3}'::jsonb)");
            statement.executeUpdate("INSERT INTO mesure_edition (nature, edition_id, edition_nom, typologie_id, "
                    + "premier_jour, dernier_jour, jours_comptes, sieges_publies, sieges_tenus, absences, "
                    + "remplacements, sieges_vides, sieges_retires, sieges_ajoutes, minutes_publiees, "
                    + "minutes_realisees, minutes_perdues) VALUES "
                    + "('REALISE', 'HIST-A', 'Hist A', '', DATE '2020-07-01', DATE '2020-07-02', 2, 100, 90, 10, 0, "
                    + "0, 0, 0, 0, 0, 0), "
                    + "('REALISE', 'HIST-B', 'Hist B', '', DATE '2021-07-01', DATE '2021-07-02', 2, 100, 80, 20, 0, "
                    + "0, 0, 0, 0, 0, 0)");
        }
        try {
            given().header("X-Edition-Id", "E1")
                    .when()
                    .get("/api/staffing/historique")
                    .then()
                    .statusCode(200)
                    .body("parTypologie.find { it.typologie == '" + typologie + "' }.alerte", equalTo(true))
                    .body(
                            "parTypologie.find { it.typologie == '" + typologie + "' }.editionsReference",
                            containsInAnyOrder("Hist A", "Hist B"))
                    .body("typologiesEnRetrait", greaterThanOrEqualTo(1))
                    .body("absence.tauxMedian", equalTo(0.15f))
                    .body("absence.minimumTotal", equalTo(minimum));
            // For information on the home screen too, never a step to do.
            given().header("X-Edition-Id", "E1")
                    .when()
                    .get("/api/editions/courant/etat")
                    .then()
                    .statusCode(200)
                    .body("besoin.typologiesEnRetrait", greaterThanOrEqualTo(1));
            // The need itself is untouched.
            given().header("X-Edition-Id", "E1")
                    .when()
                    .get("/api/staffing")
                    .then()
                    .body("minimumTotal", equalTo(minimum));
        } finally {
            try (Connection connection = dataSource.getConnection();
                    Statement statement = connection.createStatement()) {
                statement.executeUpdate(
                        "DELETE FROM mesure_edition WHERE edition_id IN ('HIST-A', 'HIST-B', 'HIST-C')");
            }
        }
    }

    /**
     * The « Et si… » panel computes while a solve holds the edition, and writes
     * nothing: the need read afterwards is the need read before.
     */
    @Test
    void theSimulationAnswersDuringASolveAndWritesNothing() {
        seedScenario();
        String standId = given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/stands")
                .then()
                .statusCode(200)
                .extract()
                .path("[0].id");
        String date = given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/creneaux")
                .then()
                .statusCode(200)
                .extract()
                .path("[0].date");
        String avant = given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/staffing")
                .then()
                .statusCode(200)
                .extract()
                .asString();
        int minimum = given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/staffing")
                .then()
                .extract()
                .path("minimumTotal");

        String jobId = given().header("X-Edition-Id", "E1")
                .when()
                .post("/api/solve/async/reference-data?seconds=30")
                .then()
                .statusCode(202)
                .extract()
                .path("id");
        try {
            given().header("X-Edition-Id", "E1")
                    .contentType("application/json")
                    .body("[{\"type\":\"STAND_FERME\",\"standId\":\"" + standId + "\",\"date\":\"" + date
                            + "\"},{\"type\":\"MAJEURS\",\"nombre\":1}]")
                    .when()
                    .post("/api/staffing/simulation")
                    .then()
                    .statusCode(200)
                    .body("avant.minimumTotal", equalTo(minimum))
                    .body("parHypothese.size()", equalTo(2))
                    .body("parHypothese[1].ecart.effectif", equalTo(1))
                    .body("ecart.effectif", equalTo(1));
            given().header("X-Edition-Id", "E1")
                    .contentType("application/json")
                    .body("[{\"type\":\"STAND_FERME\",\"standId\":\"INCONNU\",\"date\":\"" + date + "\"}]")
                    .when()
                    .post("/api/staffing/simulation")
                    .then()
                    .statusCode(400);
        } finally {
            given().header("X-Edition-Id", "E1").when().post("/api/jobs/" + jobId + "/cancel");
            await().atMost(Duration.ofSeconds(60))
                    .pollInterval(Duration.ofMillis(250))
                    .until(() -> given().header("X-Edition-Id", "E1")
                                    .when()
                                    .get("/api/jobs/active")
                                    .then()
                                    .extract()
                                    .statusCode()
                            == 204);
        }

        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/staffing")
                .then()
                .statusCode(200)
                .body(equalTo(avant));
    }

    @Test
    void aCheckStaffsTheSeatsWithAMadeUpTeamAndSaysWhetherItHolds() {
        seedSeats();

        // No animateur at all: the team is made up, of the floor's size.
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body("{\"calcul\":true}")
                .when()
                .post("/api/staffing/verification")
                .then()
                .statusCode(202)
                .body("effectif", equalTo(2))
                .body("sieges", equalTo(2));

        awaitTheEnd();
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/staffing/verification")
                .then()
                .statusCode(200)
                .body("etat", equalTo("TERMINEE"))
                .body("majeurs", equalTo(2))
                .body("mineurs", equalTo(0))
                .body("realisable", equalTo(true))
                .body("siegesNonPourvus", equalTo(0));

        // The trail: launched by the admin, ended by the application, both
        // naming the check, whose figures the history joins.
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/historique")
                .then()
                .statusCode(200)
                .body("find { it.action == 'VERIFICATION_BESOIN_TERMINEE' }.acteur", equalTo("SYSTEME"))
                .body("find { it.action == 'VERIFICATION_BESOIN_TERMINEE' }.verification.realisable", equalTo(true))
                .body("find { it.action == 'VERIFICATION_BESOIN_LANCEE' }.entite", equalTo("VERIFICATION_BESOIN"))
                .body("find { it.action == 'VERIFICATION_BESOIN_LANCEE' }.verification.effectif", equalTo(2));

        seedScenario();
    }

    /** The default answer is the exact bound: finished on the spot, no solve behind it, and kept in the trail. */
    @Test
    void aCheckWithoutACalculationAnswersFromTheExactBoundWithoutSolving() {
        seedSeats();

        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body("{\"calcul\":false}")
                .when()
                .post("/api/staffing/verification")
                .then()
                .statusCode(202)
                .body("etat", equalTo("TERMINEE"))
                .body("methode", equalTo("BORNE"))
                .body("minimum", equalTo(2))
                .body("effectif", equalTo(2))
                .body("realisable", equalTo(true));

        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body("{\"majeurs\":1,\"calcul\":false}")
                .when()
                .post("/api/staffing/verification")
                .then()
                .statusCode(202)
                .body("methode", equalTo("BORNE"))
                .body("realisable", equalTo(false));

        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/staffing/verification")
                .then()
                .statusCode(200)
                .body("methode", equalTo("BORNE"))
                .body("realisable", equalTo(false));
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/jobs/active")
                .then()
                .statusCode(204);

        seedScenario();
    }

    @Test
    void aCheckTakesAdultsMinorsAndATimeOfItsOwn() {
        seedSeats();

        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body("{\"majeurs\":1,\"mineurs\":1,\"dureeSecondes\":10,\"calcul\":true}")
                .when()
                .post("/api/staffing/verification")
                .then()
                .statusCode(202)
                .body("effectif", equalTo(2))
                .body("majeurs", equalTo(1))
                .body("mineurs", equalTo(1))
                .body("plafondSecondes", equalTo(10));
        awaitTheEnd();
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/staffing/verification")
                .then()
                .statusCode(200)
                .body("etat", equalTo("TERMINEE"))
                .body("majeurs", equalTo(1))
                .body("mineurs", equalTo(1))
                .body("plafondSecondes", equalTo(10));

        seedScenario();
    }

    /** A solve that starts while a check runs takes the cores: the check gives way, and says why. */
    @Test
    void aSolveStartingStopsTheRunningCheck() {
        seedSeats();
        // One person for two seats at the same time: no plan exists, so the
        // check would run its whole minute if nothing stopped it.
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body("{\"majeurs\":1,\"dureeSecondes\":60,\"calcul\":true}")
                .when()
                .post("/api/staffing/verification")
                .then()
                .statusCode(202);

        String jobId = given().header("X-Edition-Id", "E1")
                .when()
                .post("/api/solve/async/reference-data?seconds=1")
                .then()
                .statusCode(202)
                .extract()
                .path("id");
        try {
            await().atMost(Duration.ofSeconds(30))
                    .pollInterval(Duration.ofMillis(250))
                    .until(() -> !"EN_COURS"
                            .equals(given().header("X-Edition-Id", "E1")
                                    .when()
                                    .get("/api/staffing/verification")
                                    .then()
                                    .extract()
                                    .path("etat")));
            given().header("X-Edition-Id", "E1")
                    .when()
                    .get("/api/staffing/verification")
                    .then()
                    .statusCode(200)
                    .body("etat", equalTo("ECHEC"))
                    .body("erreur", containsString("un calcul a démarré"));
        } finally {
            given().header("X-Edition-Id", "E1").when().post("/api/jobs/" + jobId + "/cancel");
            await().atMost(Duration.ofSeconds(60))
                    .pollInterval(Duration.ofMillis(250))
                    .until(() -> given().header("X-Edition-Id", "E1")
                                    .when()
                                    .get("/api/jobs/active")
                                    .then()
                                    .extract()
                                    .statusCode()
                            == 204);
        }

        seedScenario();
    }

    @Test
    void aCheckOutOfRangeIsRefused() {
        seedSeats();

        for (String body : new String[] {
            "{\"majeurs\":0}",
            "{\"majeurs\":0,\"mineurs\":0}",
            "{\"majeurs\":-1,\"mineurs\":3}",
            "{\"majeurs\":2,\"dureeSecondes\":5,\"calcul\":true}",
            "{\"majeurs\":2,\"dureeSecondes\":7200,\"calcul\":true}"
        }) {
            given().header("X-Edition-Id", "E1")
                    .contentType("application/json")
                    .body(body)
                    .when()
                    .post("/api/staffing/verification")
                    .then()
                    .statusCode(400);
        }

        seedScenario();
    }

    @Test
    void anEditionWithoutSeatsHasNothingToCheck() {
        given().header("X-Edition-Id", "E1")
                .when()
                .post("/api/planning/reset")
                .then()
                .statusCode(200);

        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body("{}")
                .when()
                .post("/api/staffing/verification")
                .then()
                .statusCode(400);

        seedScenario();
    }

    /** One stand of two seats on one timeslot, and no animateur at all. */
    private static void seedSeats() {
        given().header("X-Edition-Id", "E1")
                .when()
                .post("/api/planning/reset")
                .then()
                .statusCode(200);
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body("""
                        {
                          "id":"STAND-VERIF",
                          "nom":"Stand vérifié",
                          "typologiesProposees":["STRATEGIE"],
                          "effectifMin":2,
                          "effectifMax":2,
                          "reserveMajeurs":false
                        }
                        """)
                .when()
                .post("/api/stands")
                .then()
                .statusCode(200);
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body("""
                        {"jour":1,"date":"2026-08-01","heureDebut":"10:00:00","heureFin":"12:00:00"}
                        """)
                .when()
                .post("/api/creneaux")
                .then()
                .statusCode(200);
    }

    private static void awaitTheEnd() {
        await().atMost(Duration.ofSeconds(60))
                .pollInterval(Duration.ofMillis(250))
                .until(() -> !"EN_COURS"
                        .equals(given().header("X-Edition-Id", "E1")
                                .when()
                                .get("/api/staffing/verification")
                                .then()
                                .statusCode(200)
                                .extract()
                                .path("etat")));
    }

    private static void seedScenario() {
        given().header("X-Edition-Id", "E1")
                .when()
                .post("/api/planning/reset")
                .then()
                .statusCode(200);
        given().header("X-Edition-Id", "E1")
                .when()
                .post("/api/reference-data/import-scenario?name=scenario.yml")
                .then()
                .statusCode(200);
    }
}
