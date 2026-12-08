package dev.sylvain.planning.api;

import io.quarkus.smallrye.openapi.OpenApiFilter;
import java.util.List;
import java.util.Map;
import org.eclipse.microprofile.openapi.OASFactory;
import org.eclipse.microprofile.openapi.OASFilter;
import org.eclipse.microprofile.openapi.models.OpenAPI;
import org.eclipse.microprofile.openapi.models.Operation;
import org.eclipse.microprofile.openapi.models.PathItem;
import org.eclipse.microprofile.openapi.models.media.Schema;
import org.eclipse.microprofile.openapi.models.responses.APIResponse;

/**
 * Declares on every operation the refusals any of them may answer, so a
 * client generated from the contract does not meet a status it was never told
 * about.
 *
 * <p>400, 404 and 409 are those of {@link BusinessErrorMapper}, and none is
 * tied to a kind of route: a request without its edition is a 400 on a read
 * as on a write, a path segment naming nothing is a 404, and a write while a
 * solve holds the edition, a stale stamp or a frozen referential is a 409.
 * 401 and 403 are the session's: a request without one, or one whose account
 * may not do this.
 * Declaring them route by route would be a list to keep in step with every
 * service; declared everywhere, the contract is loose on a route that never
 * refuses, never false. A status an operation already describes is left as
 * written.</p>
 *
 * <p>It also puts right the two successes the generator guesses wrong: a
 * method returning nothing answers 204 where it wrote 201, and a method
 * returning a bare {@code Response} — whose 200 it describes without a type —
 * may answer 204.</p>
 */
@OpenApiFilter(OpenApiFilter.RunStage.BUILD)
public class RefusalsDeclared implements OASFilter {

    /** In this order on the wire: the committed contract is compared byte for byte. */
    private static final List<Map.Entry<String, String>> REFUSALS = List.of(
            Map.entry("400", "Bad Request"),
            Map.entry("401", "Not Authorized"),
            Map.entry("403", "Not Allowed"),
            Map.entry("404", "Not Found"),
            Map.entry("409", "Conflict"));

    private static final String NO_CONTENT = "No Content";

    @Override
    public void filterOpenAPI(OpenAPI openAPI) {
        if (openAPI.getPaths() == null || openAPI.getPaths().getPathItems() == null) {
            return;
        }
        for (PathItem item : openAPI.getPaths().getPathItems().values()) {
            if (item.getOperations() == null) {
                continue;
            }
            item.getOperations().values().forEach(RefusalsDeclared::declare);
        }
    }

    private static void declare(Operation operation) {
        if (operation.getResponses() == null) {
            operation.setResponses(OASFactory.createAPIResponses());
        }
        APIResponse created = operation.getResponses().getAPIResponse("201");
        if (created != null && created.getContent() == null) {
            operation.getResponses().removeAPIResponse("201");
            operation
                    .getResponses()
                    .addAPIResponse("204", OASFactory.createAPIResponse().description(NO_CONTENT));
        }
        if (untyped(operation.getResponses().getAPIResponse("200"))
                && !operation.getResponses().hasAPIResponse("204")) {
            operation
                    .getResponses()
                    .addAPIResponse("204", OASFactory.createAPIResponse().description(NO_CONTENT));
        }
        for (Map.Entry<String, String> refusal : REFUSALS) {
            if (!operation.getResponses().hasAPIResponse(refusal.getKey())) {
                operation
                        .getResponses()
                        .addAPIResponse(
                                refusal.getKey(), OASFactory.createAPIResponse().description(refusal.getValue()));
            }
        }
    }

    /** A 200 the generator could give no type: the method returns a bare {@code Response}. */
    private static boolean untyped(APIResponse ok) {
        if (ok == null || ok.getContent() == null || ok.getContent().getMediaTypes() == null) {
            return false;
        }
        return ok.getContent().getMediaTypes().values().stream().allMatch(media -> {
            Schema schema = media.getSchema();
            return schema != null
                    && schema.getRef() == null
                    && schema.getType() == null
                    && schema.getProperties() == null
                    && schema.getItems() == null;
        });
    }
}
