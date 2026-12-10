package dev.sylvain.planning.service.apikey;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * The proxy's headers that guard {@code /mcp} guard a named key on {@code /api} too: a key presented without them
 * is refused exactly like an unknown one, so the origin cannot be reached around the access proxy.
 */
@QuarkusTest
@TestProfile(ApiKeyRequiredHeadersTest.Profile.class)
class ApiKeyRequiredHeadersTest {

    public static class Profile implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of(
                    "quarkus.http.auth.permission.admin-api.policy", "role-gestion",
                    "planning.mcp.required-headers", "P-Access-Token-Id=id-42");
        }
    }

    @Inject
    ApiKeyService keys;

    @Inject
    dev.sylvain.planning.testing.OwnerDataSource dataSource;

    @AfterEach
    void clean() throws Exception {
        try (Connection c = dataSource.getConnection();
                PreparedStatement ps = c.prepareStatement("DELETE FROM cle_api")) {
            ps.executeUpdate();
        }
        keys.invalidate();
    }

    private static Response get(String key, String proxyId) {
        var request = given().header("X-Edition-Id", "E1").header("X-Api-Key", key);
        return (proxyId == null ? request : request.header("P-Access-Token-Id", proxyId)).get("/api/stands");
    }

    @Test
    void aNamedKeyWithoutTheProxyHeadersIsAnUnknownKey() {
        String key = keys.create("lecteur", "LECTEUR", List.of("E1"), null).valeur();

        Response unknown = get("apk_inconnue", null);
        Response without = get(key, null);
        Response wrong = get(key, "autre");

        assertThat(unknown.statusCode()).isEqualTo(401);
        assertThat(without.statusCode()).isEqualTo(401);
        assertThat(without.asString()).isEqualTo(unknown.asString());
        assertThat(wrong.statusCode()).isEqualTo(401);
        assertThat(get(key, "id-42").statusCode()).isEqualTo(200);
    }
}
