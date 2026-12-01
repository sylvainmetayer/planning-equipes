package dev.sylvain.planning.api;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.lessThan;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

import dev.sylvain.planning.service.EditionContext;
import dev.sylvain.planning.service.solve.ConstraintAnalysisStore;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.path.json.JsonPath;
import jakarta.inject.Inject;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Refreshing the Contraintes screen is a diagnostic of the persisted plan, not
 * a solve.
 *
 * <p>It used to launch a full solve whose result was thrown away: the screen
 * then showed the score of a planning that was never persisted and that no
 * other screen would ever display. What is checked here is the opposite
 * property — the analysis describes the plan actually in the database, and is
 * produced without holding the solver.</p>
 */
@QuarkusTest
class ConstraintDiagnosticResourceTest {

    private static final String HEADER = "X-Edition-Id";
    private static final String EDITION_NOM = "Diagnostic du plan";

    /** The target edition, created before each test under an id the application draws (ADR 0050). */
    private String edition;

    private static final Duration POLL_TIMEOUT = Duration.ofSeconds(120);
    private static final Duration POLL_INTERVAL = Duration.ofMillis(250);

    /** Emptied by hand below: it is the only thing a restart takes away. */
    @Inject
    ConstraintAnalysisStore analysisStore;

    @Inject
    EditionContext editionContext;

    @BeforeEach
    void createTargetEdition() {
        edition = given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body("{\"nom\":\"" + EDITION_NOM + "\"}")
                .when()
                .post("/api/editions")
                .then()
                .statusCode(200)
                .extract()
                .path("id");
    }

    @AfterEach
    void dropTargetEdition() {
        given().header("X-Edition-Id", "E1").when().delete("/api/editions/" + edition);
    }

    @Test
    void diagnosticDescribesThePersistedPlanAndScoresTheCatalogue() {
        importScenario();
        solve();

        JsonPath diagnostic = given().header(HEADER, edition)
                .when()
                .post("/api/constraints/diagnostic")
                .then()
                .statusCode(200)
                .body("analysedAt", notNullValue())
                .body("scoreGlobal", notNullValue())
                .body("postesNonPourvus", notNullValue())
                .extract()
                .jsonPath();

        // The catalogue ids must match the solver constraint ids, otherwise the
        // screen would silently show rules without any result.
        List<String> scored = diagnostic.getList("contraintes.findAll { it.score != null }.name");
        assertThat(scored).isNotEmpty();
        assertThat(Set.copyOf(diagnostic.getList("contraintes.name"))).containsAll(scored);

        // Same plan, same analysis: nothing was solved, so nothing moved.
        JsonPath again = given().header(HEADER, edition)
                .when()
                .post("/api/constraints/diagnostic")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath();
        assertThat(again.getString("scoreGlobal")).isEqualTo(diagnostic.getString("scoreGlobal"));
    }

    /** A seat freed by hand moves the plan: the stored analysis says it no longer describes it, until refreshed. */
    @Test
    void anAnalysisSaysWhenTheSeatsChangedAfterIt() {
        importScenario();
        solve();
        given().header(HEADER, edition)
                .when()
                .post("/api/constraints/diagnostic")
                .then()
                .statusCode(200);
        given().header(HEADER, edition).when().get("/api/constraints").then().body("planChangedSince", equalTo(false));

        String posteId = given().header(HEADER, edition)
                .when()
                .get("/api/planning/persisted")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath()
                .getString("postes.find { it.animateurId != null }.id");
        given().header(HEADER, edition)
                .when()
                .post("/api/postes/" + posteId + "/affectation")
                .then()
                .statusCode(204);

        given().header(HEADER, edition).when().get("/api/constraints").then().body("planChangedSince", equalTo(true));
        // The home screen's « Dernier calcul » reads the same fact.
        given().header(HEADER, edition)
                .when()
                .get("/api/editions/courant/etat")
                .then()
                .statusCode(200)
                .body("resolution.planChangedSince", equalTo(true));
        given().header(HEADER, edition)
                .when()
                .post("/api/constraints/diagnostic")
                .then()
                .body("planChangedSince", equalTo(false));
    }

    /**
     * The floor reading of issue #495, end to end. {@code scenario.yml}
     * declares no wish on any animateur, so {@code souhaitsIncompatibles}
     * penalises every filled seat whatever the solver does: the view names the
     * missing data and the screen to enter it, and carries a score net of that
     * constant next to the raw one. A rule whose single match is an aggregate
     * ({@code equilibrerCharge}) has no such reading — and nothing here is
     * switched off: the rule stays active.
     */
    @Test
    void aRulePenalisingEverySeatForLackOfDataIsReportedAsAFloor() {
        importScenario();
        solve();

        JsonPath diagnostic = given().header(HEADER, edition)
                .when()
                .post("/api/constraints/diagnostic")
                .then()
                .statusCode(200)
                .body("scoreHorsPlancher", notNullValue())
                .body("plancherMedium", lessThan(0))
                .body("plancherSoft", notNullValue())
                .extract()
                .jsonPath();

        String souhaits = "contraintes.find { it.name == 'souhaitsIncompatibles' }";
        assertThat(diagnostic.getInt(souhaits + ".postesEvalues")).isPositive();
        assertThat(diagnostic.getDouble(souhaits + ".plancher.ratio")).isGreaterThanOrEqualTo(0.95);
        assertThat(diagnostic.getString(souhaits + ".plancher.motif")).isEqualTo("SOUHAITS");
        assertThat(diagnostic.getString(souhaits + ".plancher.libelle")).contains("souhait");
        assertThat(diagnostic.getString(souhaits + ".plancher.lien")).isEqualTo("/animateurs");
        assertThat(diagnostic.getBoolean(souhaits + ".actif")).isTrue();
        // « Que faire ? » starts with the data to enter, on the screen that
        // enters it, and explains itself in its own words: the rule's advice
        // ends on lowering its importance, which is the last button's to say.
        assertThat(diagnostic.getString(souhaits + ".actions[0].code")).isEqualTo("SAISIR_DONNEE_MANQUANTE");
        assertThat(diagnostic.getString(souhaits + ".actions[0].route")).isEqualTo("/animateurs");
        assertThat(diagnostic.getString(souhaits + ".remediation")).contains("importance");
        assertThat(diagnostic.getString(souhaits + ".actions[0].explication"))
                .contains("faute de donnée")
                .doesNotContain("importance");
        assertThat(diagnostic.getList(souhaits + ".actions.code", String.class)).contains("BAISSER_POIDS");

        String equilibre = "contraintes.find { it.name == 'equilibrerCharge' }";
        assertThat(diagnostic.getString(equilibre + ".postesEvalues")).isNull();
        assertThat(diagnostic.getString(equilibre + ".plancher")).isNull();

        // Raw score minus the floor, level by level: the medium part moves by
        // exactly what the flagged rules cost, hard and the format stay.
        assertThat(diagnostic.getString("scoreHorsPlancher")).isNotEqualTo(diagnostic.getString("scoreGlobal"));
        assertThat(mediumOf(diagnostic.getString("scoreHorsPlancher")))
                .isEqualTo(mediumOf(diagnostic.getString("scoreGlobal")) - diagnostic.getInt("plancherMedium"));

        // Same reading from the catalogue route, which serves the stored analysis.
        given().header(HEADER, edition)
                .when()
                .get("/api/constraints")
                .then()
                .statusCode(200)
                .body(souhaits + ".plancher.motif", equalTo("SOUHAITS"))
                .body("plancherMedium", lessThan(0));
    }

    private static final Pattern MEDIUM = Pattern.compile("hard/(-?\\d++)medium");

    private static int mediumOf(String score) {
        Matcher medium = MEDIUM.matcher(score);
        assertThat(medium.find()).as("medium level of %s", score).isTrue();
        return Integer.parseInt(medium.group(1));
    }

    /**
     * Nothing solved yet: the screen says "no analysis" rather than being
     * refused — that empty state is what it has always shown before the first
     * solve. No plan, no floor either: the net score is absent, not zero.
     */
    @Test
    void diagnosticWithoutAPersistedPlanReturnsTheEmptyView() {
        given().header(HEADER, edition)
                .when()
                .post("/api/constraints/diagnostic")
                .then()
                .statusCode(200)
                .body("analysedAt", nullValue())
                .body("scoreGlobal", nullValue())
                .body("scoreHorsPlancher", nullValue())
                .body("plancherMedium", nullValue())
                .body("contraintes.size()", greaterThan(0))
                .body("contraintes.findAll { it.plancher != null }.size()", equalTo(0))
                .body("contraintes.findAll { it.postesEvalues != null }.size()", equalTo(0));
    }

    /**
     * A restart loses the analysis, not the plan — and the screens reading it
     * must not answer « aucune analyse » for a planning that is right there.
     *
     * <p>The analysis lives in memory only, so the morning after a deployment
     * {@code GET /api/constraints} served an empty view: the Problèmes tab of
     * the Diagnostic screen kept its feasibility causes, which are recomputed
     * on every read, and silently dropped the rules in default — and pressing
     * « Actualiser » re-read the same empty map. It is now derived from the
     * persisted plan on the first read, once per edition and per restart.</p>
     */
    @Test
    void theCatalogueStillDescribesThePersistedPlanAfterARestart() {
        importScenario();
        solve();
        forgetTheAnalysisAsARestartWould();

        JsonPath catalogue = given().header(HEADER, edition)
                .when()
                .get("/api/constraints")
                .then()
                .statusCode(200)
                .body("analysedAt", notNullValue())
                .body("scoreGlobal", notNullValue())
                .body("postesNonPourvus", notNullValue())
                .extract()
                .jsonPath();
        assertThat(catalogue.getList("contraintes.findAll { it.score != null }.name"))
                .as("les règles doivent porter leur score, comme après un solve")
                .isNotEmpty();
    }

    /** The one piece of state a restart takes away, taken away. */
    private void forgetTheAnalysisAsARestartWould() {
        editionContext.executeIn(edition, () -> {
            analysisStore.clear();
        });
    }

    private void importScenario() {
        given().header(HEADER, edition)
                .when()
                .post("/api/reference-data/import-scenario?name=scenario.yml")
                .then()
                .statusCode(200);
    }

    private void solve() {
        awaitIdleSolver();
        String jobId = given().header(HEADER, edition)
                .when()
                .post("/api/solve/async/reference-data?seconds=1")
                .then()
                .statusCode(202)
                .extract()
                .path("id");
        await().alias("Solve toujours en cours")
                .atMost(POLL_TIMEOUT)
                .pollInterval(POLL_INTERVAL)
                .until(
                        () -> given().header("X-Edition-Id", "E1")
                                .when()
                                .get("/api/jobs/" + jobId)
                                .then()
                                .statusCode(200)
                                .extract()
                                .<String>path("status"),
                        status -> {
                            // A failed or cancelled preparation stops the wait at once.
                            assertThat(status)
                                    .as("le solve de préparation doit aboutir")
                                    .isIn("COMPLETED", "PENDING", "RUNNING", "QUEUED");
                            return "COMPLETED".equals(status);
                        });
    }

    private void awaitIdleSolver() {
        await().alias("Calcul toujours occupé")
                .atMost(POLL_TIMEOUT)
                .pollInterval(POLL_INTERVAL)
                .until(() -> given().header("X-Edition-Id", "E1")
                                .when()
                                .get("/api/jobs/active")
                                .then()
                                .extract()
                                .statusCode()
                        == 204);
    }
}
