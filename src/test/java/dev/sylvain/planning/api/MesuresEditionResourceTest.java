package dev.sylvain.planning.api;

import static io.restassured.RestAssured.given;

import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

/** The refusals of the measures' routes: an unknown indicator is a 404, never a 500. */
@QuarkusTest
class MesuresEditionResourceTest {

    @Test
    void deletingAnUnknownIndicatorAnswers404() {
        given().header("X-Edition-Id", "E1")
                .when()
                .delete("/api/mesures-edition/indicateurs/999999999")
                .then()
                .statusCode(404);
    }
}
