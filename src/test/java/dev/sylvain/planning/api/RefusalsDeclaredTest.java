package dev.sylvain.planning.api;

import static org.assertj.core.api.Assertions.assertThat;

import org.eclipse.microprofile.openapi.OASFactory;
import org.eclipse.microprofile.openapi.models.OpenAPI;
import org.eclipse.microprofile.openapi.models.Operation;
import org.junit.jupiter.api.Test;

/** The refusals the filter writes on every operation, on a contract small enough to read. */
class RefusalsDeclaredTest {

    @Test
    void everyOperationDeclaresTheRefusalsAndKeepsTheOnesItDescribes() {
        Operation read = OASFactory.createOperation();
        Operation write = OASFactory.createOperation()
                .responses(OASFactory.createAPIResponses()
                        .addAPIResponse("400", OASFactory.createAPIResponse().description("Nom manquant")));
        OpenAPI contract = OASFactory.createOpenAPI()
                .paths(OASFactory.createPaths()
                        .addPathItem(
                                "/stands", OASFactory.createPathItem().GET(read).POST(write)));

        new RefusalsDeclared().filterOpenAPI(contract);

        assertThat(read.getResponses().getAPIResponses()).containsOnlyKeys("400", "401", "403", "404", "409");
        assertThat(write.getResponses().getAPIResponses()).containsOnlyKeys("400", "401", "403", "404", "409");
        assertThat(write.getResponses().getAPIResponse("400").getDescription()).isEqualTo("Nom manquant");
    }

    @Test
    void aMethodReturningNothingOrABareResponseDeclares204() {
        Operation returnsNothing = OASFactory.createOperation()
                .responses(OASFactory.createAPIResponses()
                        .addAPIResponse("201", OASFactory.createAPIResponse().description("Created")));
        Operation bareResponse = OASFactory.createOperation()
                .responses(OASFactory.createAPIResponses()
                        .addAPIResponse(
                                "200",
                                OASFactory.createAPIResponse()
                                        .content(OASFactory.createContent()
                                                .addMediaType(
                                                        "application/json",
                                                        OASFactory.createMediaType()
                                                                .schema(OASFactory.createSchema())))));
        Operation typed = OASFactory.createOperation()
                .responses(OASFactory.createAPIResponses()
                        .addAPIResponse(
                                "200",
                                OASFactory.createAPIResponse()
                                        .content(OASFactory.createContent()
                                                .addMediaType(
                                                        "application/json",
                                                        OASFactory.createMediaType()
                                                                .schema(OASFactory.createSchema()
                                                                        .ref("#/components/schemas/Stand"))))));
        OpenAPI contract = OASFactory.createOpenAPI()
                .paths(OASFactory.createPaths()
                        .addPathItem(
                                "/stands",
                                OASFactory.createPathItem()
                                        .POST(returnsNothing)
                                        .DELETE(bareResponse)
                                        .GET(typed)));

        new RefusalsDeclared().filterOpenAPI(contract);

        assertThat(returnsNothing.getResponses().getAPIResponses())
                .containsKey("204")
                .doesNotContainKey("201");
        assertThat(bareResponse.getResponses().getAPIResponses()).containsKeys("200", "204");
        assertThat(typed.getResponses().getAPIResponses()).doesNotContainKey("204");
    }
}
