package dev.sylvain.planning.api;

import static org.assertj.core.api.Assertions.assertThat;

import org.eclipse.microprofile.openapi.OASFactory;
import org.eclipse.microprofile.openapi.models.OpenAPI;
import org.eclipse.microprofile.openapi.models.Operation;
import org.junit.jupiter.api.Test;

/** The refusals the filter writes on every operation, on a contract small enough to read. */
class RefusalsDeclaredTest {

    @Test
    void everyOperationDeclaresTheThreeRefusalsAndKeepsTheOnesItDescribes() {
        Operation read = OASFactory.createOperation();
        Operation write = OASFactory.createOperation()
                .responses(OASFactory.createAPIResponses()
                        .addAPIResponse("400", OASFactory.createAPIResponse().description("Nom manquant")));
        OpenAPI contract = OASFactory.createOpenAPI()
                .paths(OASFactory.createPaths()
                        .addPathItem(
                                "/stands", OASFactory.createPathItem().GET(read).POST(write)));

        new RefusalsDeclared().filterOpenAPI(contract);

        assertThat(read.getResponses().getAPIResponses()).containsOnlyKeys("400", "404", "409");
        assertThat(write.getResponses().getAPIResponses()).containsOnlyKeys("400", "404", "409");
        assertThat(write.getResponses().getAPIResponse("400").getDescription()).isEqualTo("Nom manquant");
    }
}
