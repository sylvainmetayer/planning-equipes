package dev.sylvain.planning.api;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

/**
 * The refusals of the measures' routes: a missing or unreadable parameter is a
 * 400 with its sentence, never a 500.
 */
@QuarkusTest
class MesuresEditionResourceTest {

    private static final String DETAIL = "/api/mesures-edition/realise/detail";

    private static String body(String path, String query) {
        return given().header("X-Edition-Id", "E1")
                .when()
                .get(path + query)
                .then()
                .statusCode(400)
                .extract()
                .asString();
    }

    @Test
    void detailWithoutStandIsRefused() {
        assertThat(body(DETAIL, "?jour=2026-07-01")).contains("Le stand est obligatoire");
        assertThat(body(DETAIL, "?jour=2026-07-01&stand=")).contains("Le stand est obligatoire");
    }

    @Test
    void detailWithoutOrWithUnreadableDayIsRefused() {
        assertThat(body(DETAIL, "?stand=S1")).contains("La journée est obligatoire");
        assertThat(body(DETAIL, "?stand=S1&jour=demain")).contains("Journée illisible : demain");
    }

    @Test
    void deletingAnUnknownIndicatorAnswers404() {
        given().header("X-Edition-Id", "E1")
                .when()
                .delete("/api/mesures-edition/indicateurs/999999999")
                .then()
                .statusCode(404);
    }

    @Test
    void theGridAndItsCsvAnswer() {
        String path = "/api/mesures-edition/realise";
        given().header("X-Edition-Id", "E1").when().get(path).then().statusCode(200);
        given().header("X-Edition-Id", "E1")
                .when()
                .get(path + "/export")
                .then()
                .statusCode(200)
                .contentType("text/csv");
    }
}
