package dev.sylvain.planning.mcp;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.sylvain.planning.domain.Edition;
import dev.sylvain.planning.service.apikey.ApiKeyService;
import dev.sylvain.planning.service.edition.EditionService;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.List;
import java.util.UUID;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * A named key on {@code /mcp} (ADR 0136): the tools that read answer in its editions, every other one is refused as
 * for the lecteur role, an organiser key never meets the instance's tools, and a key revoked opens nothing.
 */
@QuarkusTest
class ApiKeyMcpTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static final String REFUS_ECRITURE = "sans pouvoir la modifier";

    @Inject
    ApiKeyService keys;

    @Inject
    EditionService editions;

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

    private JsonNode call(UnaryOperator<RequestSpecification> auth, String tool, String arguments) throws Exception {
        Response init = post(auth, null, """
                {"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-06-18",
                 "capabilities":{},"clientInfo":{"name":"test","version":"1"}}}""");
        assertThat(init.statusCode()).as("initialize").isEqualTo(200);
        String session = init.header("Mcp-Session-Id");
        post(auth, session, "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}");
        Response answer = post(
                auth,
                session,
                "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/call\",\"params\":{\"name\":\"" + tool
                        + "\",\"arguments\":" + arguments + "}}");
        assertThat(answer.statusCode()).as("tools/call").isEqualTo(200);
        String body = answer.asString();
        for (String line : body.split("\n")) {
            if (line.startsWith("data:")) {
                body = line.substring(5).trim();
            }
        }
        return JSON.readTree(body).get("result");
    }

    private static Response post(UnaryOperator<RequestSpecification> auth, String session, String body) {
        RequestSpecification request = auth.apply(
                given().header("Accept", "application/json, text/event-stream").contentType("application/json"));
        if (session != null) {
            request = request.header("Mcp-Session-Id", session);
        }
        return request.body(body).post("/mcp");
    }

    private static UnaryOperator<RequestSpecification> header(String key) {
        return request -> request.header("X-MCP-Api-Key", key);
    }

    private static boolean isError(JsonNode result) {
        return result.has("isError") && result.get("isError").asBoolean();
    }

    @Test
    void aLecteurKeyReadsItsEditionsAndEverythingElseIsRefusedAsForTheLecteurRole() throws Exception {
        String hors = editions.create(new Edition(null, "HORS-CLE-" + UUID.randomUUID(), false, null))
                .getId();
        try {
            var auth = header(
                    keys.create("lecteur", "LECTEUR", List.of("E1"), null).valeur());

            JsonNode liste = call(auth, "lister_editions", "{}");
            assertThat(liste.toString()).contains("E1").doesNotContain(hors);
            assertThat(isError(call(auth, "lister_stands", "{\"edition\":\"E1\"}")))
                    .isFalse();

            JsonNode horsPerimetre = call(auth, "lister_stands", "{\"edition\":\"" + hors + "\"}");
            assertThat(isError(horsPerimetre)).isTrue();
            assertThat(horsPerimetre.toString()).doesNotContain("HORS-CLE");

            for (String refused : List.of(
                    "supprimer_creneaux|{\"ids\":[1],\"edition\":\"E1\"}",
                    "lancer_calcul|{\"edition\":\"E1\"}",
                    "diagnostiquer_plan|{\"edition\":\"E1\"}",
                    "supprimer_calcul|{\"jobId\":\"x\"}")) {
                String[] parts = refused.split("\\|");
                JsonNode result = call(auth, parts[0], parts[1]);
                assertThat(isError(result)).as(parts[0]).isTrue();
                assertThat(result.toString()).as(parts[0]).contains(REFUS_ECRITURE);
            }
            JsonNode instance = call(auth, "creer_edition", "{\"nom\":\"X\"}");
            assertThat(isError(instance)).isTrue();
            assertThat(instance.toString()).contains("administrateurs");
        } finally {
            editions.delete(hors);
        }
    }

    @Test
    void anOrganiserKeyWritesInItsEditionsAndNeverMeetsAnInstanceTool() throws Exception {
        String hors = editions.create(new Edition(null, "HORS-ORGA-" + UUID.randomUUID(), false, null))
                .getId();
        try {
            // Bearer, the other way a client carries it.
            String key =
                    keys.create("orga", "ORGANISATEUR", List.of("E1"), null).valeur();
            UnaryOperator<RequestSpecification> bearer = request -> request.header("Authorization", "Bearer " + key);

            assertThat(call(bearer, "supprimer_creneaux", "{\"ids\":[1],\"edition\":\"E1\"}")
                            .toString())
                    .doesNotContain(REFUS_ECRITURE);
            JsonNode horsPerimetre = call(bearer, "supprimer_creneaux", "{\"ids\":[1],\"edition\":\"" + hors + "\"}");
            assertThat(isError(horsPerimetre)).isTrue();
            assertThat(horsPerimetre.toString()).doesNotContain("HORS-ORGA");
            JsonNode instance = call(bearer, "creer_edition", "{\"nom\":\"X\"}");
            assertThat(isError(instance)).isTrue();
            assertThat(instance.toString()).contains("administrateurs");
        } finally {
            editions.delete(hors);
        }
    }

    @Test
    void aRevokedOrUnknownKeyOpensNothingAndNoKeyNeverDoes() {
        ApiKeyService.NewApiKey created = keys.create("k", "LECTEUR", List.of("E1"), null);
        given().header("X-MCP-Api-Key", created.valeur())
                .post("/mcp")
                .then()
                .statusCode(org.hamcrest.Matchers.not(401));
        keys.revoke(created.cle().id());
        given().header("X-MCP-Api-Key", created.valeur()).post("/mcp").then().statusCode(401);
        given().header("X-MCP-Api-Key", "apk_inconnue").post("/mcp").then().statusCode(401);
        given().post("/mcp").then().statusCode(401);
    }
}
