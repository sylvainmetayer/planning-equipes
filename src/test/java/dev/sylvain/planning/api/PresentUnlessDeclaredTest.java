package dev.sylvain.planning.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.eclipse.microprofile.openapi.OASFactory;
import org.eclipse.microprofile.openapi.models.OpenAPI;
import org.eclipse.microprofile.openapi.models.Operation;
import org.eclipse.microprofile.openapi.models.media.Schema;
import org.junit.jupiter.api.Test;

/** The rule the filter writes into the contract, on a contract small enough to read. */
class PresentUnlessDeclaredTest {

    private static final String PREFIX = "#/components/schemas/";

    @Test
    void everyKeyOfAResponseOnlySchemaIsRequired() {
        OpenAPI contract = contract();
        contract.getComponents().addSchema("Vue", object("id", string(), "note", string()));

        new PresentUnlessDeclared().filterOpenAPI(contract);

        assertThat(required(contract, "Vue")).containsExactlyInAnyOrder("id", "note");
    }

    @Test
    void aKeyItsTypeDropsWhenNullStaysOptional() {
        OpenAPI contract = contract();
        Schema dropped = string().addExtension(PresentUnlessDeclared.ABSENT_WHEN_NULL, true);
        Schema droppedReference = OASFactory.createSchema()
                .addAllOf(ref("Vue").addExtension(PresentUnlessDeclared.ABSENT_WHEN_NULL, true));
        contract.getComponents()
                .addSchema("Vue", object("id", string(), "message", dropped, "parent", droppedReference));

        new PresentUnlessDeclared().filterOpenAPI(contract);

        assertThat(required(contract, "Vue")).containsExactly("id");
    }

    @Test
    void aSchemaARequestBodyReachesKeepsWhatItsAnnotationsSay() {
        OpenAPI contract = contract();
        Schema fiche = object(
                "id",
                string(),
                "lieu",
                ref("Lieu"),
                "plages",
                OASFactory.createSchema().items(ref("Plage")));
        fiche.setRequired(List.of("id"));
        contract.getComponents()
                .addSchema("Fiche", fiche)
                .addSchema("Lieu", object("code", string()))
                .addSchema("Plage", object("jour", string()))
                .addSchema("Rapport", object("total", string()));
        contract.getPaths()
                .addPathItem(
                        "/fiches",
                        OASFactory.createPathItem()
                                .POST(operation()
                                        .requestBody(OASFactory.createRequestBody()
                                                .content(OASFactory.createContent()
                                                        .addMediaType(
                                                                "application/json",
                                                                OASFactory.createMediaType()
                                                                        .schema(ref("Fiche")))))));

        new PresentUnlessDeclared().filterOpenAPI(contract);

        // What the body reaches, through a reference and through the items of a list, is left alone.
        assertThat(required(contract, "Fiche")).containsExactly("id");
        assertThat(required(contract, "Lieu")).isNull();
        assertThat(required(contract, "Plage")).isNull();
        assertThat(required(contract, "Rapport")).containsExactly("total");
    }

    @Test
    void aSchemaAParameterReachesIsARequestSchemaToo() {
        OpenAPI contract = contract();
        contract.getComponents().addSchema("Filtre", object("depuis", string()));
        contract.getPaths()
                .addPathItem(
                        "/lignes",
                        OASFactory.createPathItem()
                                .GET(operation()
                                        .addParameter(OASFactory.createParameter()
                                                .name("filtre")
                                                .schema(ref("Filtre")))));

        new PresentUnlessDeclared().filterOpenAPI(contract);

        assertThat(required(contract, "Filtre")).isNull();
    }

    @Test
    void aContractWithoutSchemasIsLeftAsItIs() {
        OpenAPI contract = OASFactory.createOpenAPI();

        new PresentUnlessDeclared().filterOpenAPI(contract);

        assertThat(contract.getComponents()).isNull();
    }

    private static OpenAPI contract() {
        return OASFactory.createOpenAPI()
                .components(OASFactory.createComponents())
                .paths(OASFactory.createPaths());
    }

    private static Operation operation() {
        return OASFactory.createOperation();
    }

    private static List<String> required(OpenAPI contract, String name) {
        return contract.getComponents().getSchemas().get(name).getRequired();
    }

    private static Schema string() {
        return OASFactory.createSchema().type(List.of(Schema.SchemaType.STRING));
    }

    private static Schema ref(String name) {
        return OASFactory.createSchema().ref(PREFIX + name);
    }

    /** An object schema from alternating property names and schemas. */
    private static Schema object(Object... properties) {
        Schema schema = OASFactory.createSchema().type(List.of(Schema.SchemaType.OBJECT));
        for (int i = 0; i < properties.length; i += 2) {
            schema.addProperty((String) properties[i], (Schema) properties[i + 1]);
        }
        return schema;
    }
}
