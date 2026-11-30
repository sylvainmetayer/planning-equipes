package dev.sylvain.planning.api;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;

import dev.sylvain.planning.service.solve.PlanningPersistenceService;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

/**
 * {@code GET /api/fragilite/desistements}: the rules are
 * {@code WithdrawalSimulatorTest}'s; this pins the route — no rate is
 * invented, and an edition with nothing persisted simulates nothing.
 */
@QuarkusTest
class FragiliteWithdrawalsResourceTest {

    @Inject
    PlanningPersistenceService persistence;

    @Test
    void aMissingRateIsRefusedAndAnEmptyPlanSimulatesNothing() {
        persistence.clearDatabase();

        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/fragilite/desistements")
                .then()
                .statusCode(400);
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/fragilite/desistements?taux=0.08&graine=7&tirages=100")
                .then()
                .statusCode(200)
                .body("seed", equalTo(7))
                .body("drawsRequested", equalTo(100))
                .body("drawsDone", equalTo(0))
                .body("simulatedSlots", equalTo(0))
                .body("solveRunning", equalTo(false));
    }
}
