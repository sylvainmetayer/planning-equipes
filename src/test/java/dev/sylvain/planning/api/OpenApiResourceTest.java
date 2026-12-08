package dev.sylvain.planning.api;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;

import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

@QuarkusTest
class OpenApiResourceTest {

    @Test
    void openApiSpecIsExposed() {
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/q/openapi")
                .then()
                .statusCode(200)
                .body(containsString("openapi"));
    }

    @Test
    void swaggerUiIsExposed() {
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/q/swagger-ui")
                .then()
                .statusCode(200)
                .body(containsString("swagger-ui"));
    }

    /** A known path asked with a verb it does not serve: 405 and the verbs it does, never a 404. */
    @Test
    void anUnsupportedMethodOnAKnownPathAnswers405WithAllow() {
        given().header("X-Edition-Id", "E1")
                .when()
                .patch("/api/typologies")
                .then()
                .statusCode(405)
                .header("Allow", equalTo("GET, POST"));
        given().header("X-Edition-Id", "E1")
                .when()
                .patch("/api/consignes/prereglages/P1")
                .then()
                .statusCode(405)
                .header("Allow", equalTo("DELETE, PUT"));
    }

    @Test
    void optionsNamesTheVerbsOfItsPathAndNotThoseOfTheWholeResource() {
        given().header("X-Edition-Id", "E1")
                .when()
                .options("/api/typologies")
                .then()
                .header("Allow", equalTo("GET, HEAD, OPTIONS, POST"));
        given().header("X-Edition-Id", "E1")
                .when()
                .options("/api/consignes/prereglages/P1")
                .then()
                .header("Allow", equalTo("DELETE, OPTIONS, PUT"));
    }
}
