package dev.sylvain.planning.api;

import io.quarkus.smallrye.openapi.OpenApiFilter;
import java.util.List;
import java.util.Map;
import org.eclipse.microprofile.openapi.OASFactory;
import org.eclipse.microprofile.openapi.OASFilter;
import org.eclipse.microprofile.openapi.models.OpenAPI;
import org.eclipse.microprofile.openapi.models.Operation;
import org.eclipse.microprofile.openapi.models.PathItem;

/**
 * Declares on every operation the refusals any of them may answer, so a
 * client generated from the contract does not meet a status it was never told
 * about.
 *
 * <p>The three statuses are those of {@link BusinessErrorMapper}, and none is
 * tied to a kind of route: a request without its edition is a 400 on a read
 * as on a write, a path segment naming nothing is a 404, and a write while a
 * solve holds the edition, a stale stamp or a frozen referential is a 409.
 * Declaring them route by route would be a list to keep in step with every
 * service; declared everywhere, the contract is loose on a route that never
 * refuses, never false. A status an operation already describes is left as
 * written.</p>
 */
@OpenApiFilter(OpenApiFilter.RunStage.BUILD)
public class RefusalsDeclared implements OASFilter {

    /** In this order on the wire: the committed contract is compared byte for byte. */
    private static final List<Map.Entry<String, String>> REFUSALS =
            List.of(Map.entry("400", "Bad Request"), Map.entry("404", "Not Found"), Map.entry("409", "Conflict"));

    @Override
    public void filterOpenAPI(OpenAPI openAPI) {
        if (openAPI.getPaths() == null || openAPI.getPaths().getPathItems() == null) {
            return;
        }
        for (PathItem item : openAPI.getPaths().getPathItems().values()) {
            if (item.getOperations() == null) {
                continue;
            }
            for (Operation operation : item.getOperations().values()) {
                if (operation.getResponses() == null) {
                    operation.setResponses(OASFactory.createAPIResponses());
                }
                for (Map.Entry<String, String> refusal : REFUSALS) {
                    if (!operation.getResponses().hasAPIResponse(refusal.getKey())) {
                        operation
                                .getResponses()
                                .addAPIResponse(
                                        refusal.getKey(),
                                        OASFactory.createAPIResponse().description(refusal.getValue()));
                    }
                }
            }
        }
    }
}
