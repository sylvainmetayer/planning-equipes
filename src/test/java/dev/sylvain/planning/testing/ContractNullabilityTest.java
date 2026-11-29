package dev.sylvain.planning.testing;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The check every response of the suite goes through must itself say no when it should. */
class ContractNullabilityTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final String CONTRACT = """
            {
              "paths": {
                "/api/stands": {
                  "get": {"responses": {"200": {"content": {"application/json": {"schema":
                    {"type": "array", "items": {"$ref": "#/components/schemas/Stand"}}}}}}}
                },
                "/api/stands/{id}": {
                  "get": {"responses": {"200": {"content": {"application/json": {"schema":
                    {"$ref": "#/components/schemas/Stand"}}}}}}
                },
                "/api/stands/grille": {
                  "get": {"responses": {"200": {"content": {"application/json": {"schema":
                    {"type": "object", "additionalProperties": {"$ref": "#/components/schemas/Place"}}}}}}}
                }
              },
              "components": {"schemas": {
                "Stand": {
                  "type": "object",
                  "required": ["id", "code", "place"],
                  "properties": {
                    "id": {"type": "string"},
                    "code": {"type": ["string", "null"]},
                    "place": {"anyOf": [{"$ref": "#/components/schemas/Place"}, {"type": "null"}]},
                    "note": {"type": "string", "x-absent-when-null": true},
                    "anything": {}
                  }
                },
                "Place": {
                  "type": "object",
                  "required": ["nom"],
                  "properties": {"nom": {"type": "string"}, "ouvertLe": {"$ref": "#/components/schemas/LocalDate"}}
                },
                "LocalDate": {"type": "string", "format": "date"}
              }}
            }
            """;

    private static ContractNullability contract() {
        return new ContractNullability(json(CONTRACT));
    }

    private static JsonNode json(String text) {
        try {
            return MAPPER.readTree(text);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException(e);
        }
    }

    private static List<String> breaches(String path, String body) {
        return contract().breaches("GET", path, 200, json(body));
    }

    @Test
    void aResponseThatFollowsTheContractHasNoBreach() {
        assertThat(breaches("/api/stands/S1", """
                {"id": "S1", "code": null, "place": null, "anything": null}""")).isEmpty();
        assertThat(breaches("/api/stands/S1", """
                {"id": "S1", "code": "A", "place": {"nom": "Kiosque", "ouvertLe": "2026-07-04"}, "note": "x"}""")).isEmpty();
    }

    @Test
    void aNullTheContractForbidsIsNamedWithItsPlaceAndItsSchema() {
        assertThat(breaches("/api/stands", """
                [{"id": "S1", "code": "A", "place": null}, {"id": null, "code": "B", "place": {"nom": null}}]"""))
                .containsExactly(
                        "$[1].id is null, which the contract does not allow — Stand.id in the contract",
                        "$[1].place.nom is null, which the contract does not allow — Place.nom in the contract");
    }

    @Test
    void aNullBehindAReferenceIsHeldToTheSchemaItNames() {
        assertThat(breaches("/api/stands/S1", """
                {"id": "S1", "code": "A", "place": {"nom": "Kiosque", "ouvertLe": null}}"""))
                .containsExactly(
                        "$.place.ouvertLe is null, which the contract does not allow — Place.ouvertLe in the contract");
    }

    @Test
    void aRequiredKeyLeftOutIsABreachAndAnOptionalOneIsNot() {
        assertThat(breaches("/api/stands/S1", """
                {"id": "S1", "place": null}"""))
                .containsExactly("$.code is absent, which the contract does not allow — Stand.code in the contract");
    }

    @Test
    void aKeyDroppedWhenNullMayBeAbsentButNeverNull() {
        assertThat(breaches("/api/stands/S1", """
                {"id": "S1", "code": "A", "place": null, "note": null}"""))
                .containsExactly("$.note is null, which the contract does not allow — Stand.note in the contract");
    }

    @Test
    void theValuesOfAMapAreHeldToItsAdditionalProperties() {
        assertThat(breaches("/api/stands/grille", """
                {"nord": {"nom": "Kiosque"}, "sud": {"nom": null}}"""))
                .containsExactly("$.sud.nom is null, which the contract does not allow — Place.nom in the contract");
    }

    @Test
    void aLiteralSegmentWinsOverAVariable() {
        assertThat(contract().template("/api/stands/grille")).contains("/api/stands/grille");
        assertThat(contract().template("/api/stands/S1")).contains("/api/stands/{id}");
        assertThat(contract().template("/api/animateurs")).isEmpty();
    }

    @Test
    void whatTheContractDoesNotDescribeIsNotHeldToIt() {
        assertThat(contract().breaches("GET", "/api/stands/S1", 409, json("{\"id\": null}")))
                .isEmpty();
        assertThat(contract().breaches("POST", "/api/stands", 200, json("[{\"id\": null}]")))
                .isEmpty();
        assertThat(contract().breaches("GET", "/api/animateurs", 200, json("[{\"id\": null}]")))
                .isEmpty();
    }
}
