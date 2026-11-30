package dev.sylvain.planning.api;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.anyOf;
import static org.hamcrest.Matchers.is;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.restassured.response.Response;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The remaining time of a form session, read without extending it: the
 * warning before the end of a session must not be what keeps it alive. The
 * cookie is reissued here after a second, so the test sees a renewal the read
 * drops and an ordinary call keeps.
 */
@QuarkusTest
@TestProfile(SessionExpirationTest.Profil.class)
class SessionExpirationTest {

    public static class Profil implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of(
                    "quarkus.http.auth.permission.admin-api.policy", "role-gestion",
                    "quarkus.http.auth.form.new-cookie-interval", "PT1S");
        }
    }

    /** The dev default of {@code ADMIN_PASSWORD} — not a secret. */
    private static final String MOT_DE_PASSE_DEV = "admin";

    private static String signIn() {
        return given().contentType("application/x-www-form-urlencoded")
                .formParam("j_username", "admin")
                .formParam("j_password", MOT_DE_PASSE_DEV)
                .redirects()
                .follow(false)
                .when()
                .post("/j_security_check")
                .then()
                .statusCode(anyOf(is(302), is(200)))
                .extract()
                .cookie("planning-session");
    }

    private static Response get(String path, String cookie) {
        return given().header("X-Edition-Id", "E1")
                .cookie("planning-session", cookie)
                .when()
                .get(path);
    }

    @Test
    void theRemainingTimeIsReadWithoutRenewingTheSession() throws InterruptedException {
        String cookie = signIn();
        Thread.sleep(1500);

        Response lecture = get("/api/auth/session/expiration", cookie);

        assertThat(lecture.statusCode()).isEqualTo(200);
        assertThat(lecture.jsonPath().getLong("secondesRestantes")).isBetween(8 * 3600L - 60, 8 * 3600L);
        assertThat(lecture.getHeaders().getValues("Set-Cookie")).noneMatch(c -> c.startsWith("planning-session="));
        // The control: an ordinary call past the interval does renew it.
        assertThat(get("/api/auth/me", cookie).getHeaders().getValues("Set-Cookie"))
                .anyMatch(c -> c.startsWith("planning-session="));
    }

    /** Behind the admin wall like the rest of the API: nothing to read without a session. */
    @Test
    void withoutASessionTheReadIsRefused() {
        given().when().get("/api/auth/session/expiration").then().statusCode(401);
    }
}
