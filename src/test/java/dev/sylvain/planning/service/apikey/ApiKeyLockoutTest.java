package dev.sylvain.planning.service.apikey;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.service.apikey.ApiKeyService.NewApiKey;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * A run of refused keys locks an address out, on {@code /api} as on {@code /mcp}, and an expired or revoked key counts
 * in the run like a guess (ADR 0136): nothing tells the caller which of the refusals it earned.
 */
@QuarkusTest
@TestProfile(ApiKeyLockoutTest.Profile.class)
class ApiKeyLockoutTest {

    private static final int CEILING = 3;

    public static class Profile implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of(
                    "quarkus.http.auth.permission.admin-api.policy", "role-gestion",
                    "planning.mcp.lockout.max-failures", String.valueOf(CEILING),
                    "planning.mcp.lockout.duration", "PT10M");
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

    private static Response api(String key) {
        return given().header("X-Edition-Id", "E1").header("X-Api-Key", key).get("/api/stands");
    }

    private static Response mcp(String key) {
        return given().header("X-Edition-Id", "E1").header("X-MCP-Api-Key", key).post("/mcp");
    }

    @Test
    void expiredRevokedAndUnknownKeysAllCountAndTheLockoutIsSharedByBothDoors() throws Exception {
        NewApiKey living = keys.create("vivante", "LECTEUR", List.of("E1"), null);
        NewApiKey expired = keys.create("expirée", "LECTEUR", List.of("E1"), null);
        NewApiKey revoked = keys.create("révoquée", "LECTEUR", List.of("E1"), null);
        try (Connection c = dataSource.getConnection();
                PreparedStatement ps = c.prepareStatement("UPDATE cle_api SET expire_le = ? WHERE id = ?")) {
            ps.setTimestamp(1, Timestamp.from(Instant.now().minusSeconds(5)));
            ps.setString(2, expired.cle().id());
            ps.executeUpdate();
        }
        keys.revoke(revoked.cle().id());
        keys.invalidate();

        assertThat(api(expired.valeur()).statusCode()).isEqualTo(401);
        assertThat(api(revoked.valeur()).statusCode()).isEqualTo(401);
        // Over the other door: the same run.
        assertThat(mcp("apk_inconnue").statusCode()).isEqualTo(401);

        assertThat(api("apk_encore").statusCode()).isEqualTo(429);
        assertThat(mcp("apk_encore").statusCode()).isEqualTo(429);
        // A key in force passes the lock, like a generated MCP key (256 random bits), and leaves the run alone.
        assertThat(api(living.valeur()).statusCode()).isEqualTo(200);
        assertThat(api("apk_toujours").statusCode()).isEqualTo(429);
    }
}
