package dev.sylvain.planning.api;

import io.quarkus.smallrye.openapi.OpenApiFilter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.eclipse.microprofile.openapi.OASFilter;
import org.eclipse.microprofile.openapi.models.OpenAPI;
import org.eclipse.microprofile.openapi.models.Operation;
import org.eclipse.microprofile.openapi.models.PathItem;
import org.eclipse.microprofile.openapi.models.media.Content;
import org.eclipse.microprofile.openapi.models.media.MediaType;
import org.eclipse.microprofile.openapi.models.media.Schema;

/**
 * Writes into the contract the rule every response of this API follows: a key
 * is always on the wire, and holds a value unless it says it may be null.
 *
 * <p>Jackson writes every property of a type, {@code null} included, so a
 * response field is <b>present</b> by construction; SmallRye, left alone,
 * declares it optional unless an annotation says otherwise, and declares it
 * non-nullable unless another one does. Annotating two thousand fields
 * {@code required} one by one would be noise nobody reads, so the rule is
 * written once, here: every property of a schema that is <b>only ever a
 * response</b> is {@code required}. What is left to the Java type is the one
 * thing no rule can know — whether the value may be {@code null}, which the
 * field says with {@code @Schema(nullable = true)}.</p>
 *
 * <p>Two kinds of schema are left as their annotations describe them:</p>
 *
 * <ul>
 *   <li>a schema a <b>request body</b> reaches, alone or also returned: there
 *       {@code required} means « the server refuses the request without it »,
 *       which only its {@code @Schema(requiredProperties = …)} can tell. A type
 *       read and written under one schema therefore under-declares what a
 *       response always carries — loose, never false;</li>
 *   <li>a property carrying the {@value #ABSENT_WHEN_NULL} extension: its type
 *       drops it instead of writing {@code null}
 *       ({@code @JsonInclude(NON_NULL)}), so it is optional and never null.</li>
 * </ul>
 *
 * <p>{@code NullabilityContractStructuralTest} holds the Java side of the rule
 * and the test filter {@code ContractNullabilityCheck} holds every response of
 * the suite to the contract this produces.</p>
 */
@OpenApiFilter(OpenApiFilter.RunStage.BUILD)
public class PresentUnlessDeclared implements OASFilter {

    /** The extension of a property its type leaves out of the payload when it has no value. */
    public static final String ABSENT_WHEN_NULL = "x-absent-when-null";

    private static final String COMPONENT_PREFIX = "#/components/schemas/";

    @Override
    public void filterOpenAPI(OpenAPI openAPI) {
        if (openAPI.getComponents() == null || openAPI.getComponents().getSchemas() == null) {
            return;
        }
        Map<String, Schema> schemas = openAPI.getComponents().getSchemas();
        Set<String> requested = reachable(requestSchemas(openAPI), schemas);
        schemas.forEach((name, schema) -> {
            if (!requested.contains(name)
                    && schema.getProperties() != null
                    && !schema.getProperties().isEmpty()) {
                schema.setRequired(alwaysWritten(schema.getProperties()));
            }
        });
    }

    private static List<String> alwaysWritten(Map<String, Schema> properties) {
        List<String> names = new ArrayList<>();
        properties.forEach((name, property) -> {
            if (!absentWhenNull(property)) {
                names.add(name);
            }
        });
        return names;
    }

    private static boolean absentWhenNull(Schema property) {
        if (hasExtension(property)) {
            return true;
        }
        // A nullable reference is rendered as anyOf[$ref, null]; a described one as allOf[$ref].
        return property.getAllOf() != null
                && property.getAllOf().stream().anyMatch(PresentUnlessDeclared::hasExtension);
    }

    private static boolean hasExtension(Schema schema) {
        return schema.getExtensions() != null
                && Boolean.TRUE.equals(schema.getExtensions().get(ABSENT_WHEN_NULL));
    }

    /** The schemas a client sends: request bodies and parameters. */
    private static List<Schema> requestSchemas(OpenAPI openAPI) {
        List<Schema> roots = new ArrayList<>();
        if (openAPI.getPaths() == null || openAPI.getPaths().getPathItems() == null) {
            return roots;
        }
        for (PathItem item : openAPI.getPaths().getPathItems().values()) {
            if (item.getOperations() == null) {
                continue;
            }
            for (Operation operation : item.getOperations().values()) {
                if (operation.getRequestBody() != null) {
                    addContent(operation.getRequestBody().getContent(), roots);
                }
                if (operation.getParameters() != null) {
                    operation.getParameters().forEach(parameter -> {
                        if (parameter.getSchema() != null) {
                            roots.add(parameter.getSchema());
                        }
                    });
                }
            }
        }
        return roots;
    }

    private static void addContent(Content content, List<Schema> roots) {
        if (content == null || content.getMediaTypes() == null) {
            return;
        }
        for (MediaType mediaType : content.getMediaTypes().values()) {
            if (mediaType.getSchema() != null) {
                roots.add(mediaType.getSchema());
            }
        }
    }

    /** The names of the component schemas the given ones reach, through every nesting. */
    private static Set<String> reachable(List<Schema> roots, Map<String, Schema> components) {
        Set<String> names = new HashSet<>();
        Set<Schema> seen = new HashSet<>();
        Deque<Schema> queue = new ArrayDeque<>(roots);
        while (!queue.isEmpty()) {
            Schema schema = queue.poll();
            if (!seen.add(schema)) {
                continue;
            }
            String ref = schema.getRef();
            if (ref != null && ref.startsWith(COMPONENT_PREFIX)) {
                String name = ref.substring(COMPONENT_PREFIX.length());
                if (names.add(name)) {
                    add(components.get(name), queue);
                }
            }
            addParts(schema, queue);
        }
        return names;
    }

    /** Everything a schema is made of: its properties, its items and the schemas it composes. */
    private static void addParts(Schema schema, Deque<Schema> queue) {
        if (schema.getProperties() != null) {
            queue.addAll(schema.getProperties().values());
        }
        add(schema.getItems(), queue);
        add(schema.getAdditionalPropertiesSchema(), queue);
        add(schema.getNot(), queue);
        addAll(schema.getAllOf(), queue);
        addAll(schema.getAnyOf(), queue);
        addAll(schema.getOneOf(), queue);
    }

    /** An {@code ArrayDeque} refuses {@code null}, and most of a schema's parts are absent. */
    private static void add(Schema schema, Deque<Schema> queue) {
        if (schema != null) {
            queue.add(schema);
        }
    }

    private static void addAll(List<Schema> schemas, Deque<Schema> queue) {
        if (schemas != null) {
            queue.addAll(schemas);
        }
    }
}
