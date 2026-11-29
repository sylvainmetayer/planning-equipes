package dev.sylvain.planning.testing;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Reads a response against the OpenAPI contract for the two things the contract
 * says about a key: that it is there, and whether it may hold {@code null}.
 *
 * <p>Nothing else is checked — not the types, not the formats, not the keys the
 * contract does not know ({@code JsonContractTest} freezes those). A response
 * the contract does not describe (a status or a media type it does not list,
 * a route outside it) is not a breach: there is nothing to hold it to.</p>
 *
 * <p>Pure and static, so its own test needs no application.</p>
 */
public final class ContractNullability {

    private static final String COMPONENT_PREFIX = "#/components/schemas/";

    private final JsonNode contract;

    public ContractNullability(JsonNode contract) {
        this.contract = contract;
    }

    /**
     * The breaches of one response, each naming the place in the body, empty
     * when the body agrees with the contract or the contract does not describe it.
     */
    public List<String> breaches(String method, String path, int status, JsonNode body) {
        Optional<JsonNode> schema = responseSchema(method, path, status);
        if (schema.isEmpty()) {
            return List.of();
        }
        List<String> breaches = new ArrayList<>();
        check(body, schema.get(), "$", null, breaches, 0);
        return breaches;
    }

    /** The template of the contract a concrete path answers to, literal segments winning over variables. */
    public Optional<String> template(String path) {
        String best = null;
        int bestLiterals = -1;
        Iterator<String> templates = contract.path("paths").fieldNames();
        while (templates.hasNext()) {
            String template = templates.next();
            int literals = literalSegmentsWhenMatching(template, path);
            if (literals > bestLiterals) {
                best = template;
                bestLiterals = literals;
            }
        }
        return Optional.ofNullable(best);
    }

    /** The JSON schema the contract gives the answer of this call, when it gives one. */
    public Optional<JsonNode> responseSchema(String method, String path, int status) {
        Optional<String> template = template(path);
        if (template.isEmpty()) {
            return Optional.empty();
        }
        JsonNode responses = contract.path("paths")
                .path(template.get())
                .path(method.toLowerCase())
                .path("responses");
        JsonNode response = responses.has(Integer.toString(status)) ? responses.get(Integer.toString(status)) : null;
        if (response == null) {
            return Optional.empty();
        }
        JsonNode schema = response.path("content").path("application/json").path("schema");
        return schema.isObject() ? Optional.of(schema) : Optional.empty();
    }

    private static int literalSegmentsWhenMatching(String template, String path) {
        String[] expected = template.split("/", -1);
        String[] actual = path.split("/", -1);
        if (expected.length != actual.length) {
            return -1;
        }
        int literals = 0;
        for (int i = 0; i < expected.length; i++) {
            if (expected[i].equals(actual[i])) {
                literals++;
            } else if (!VARIABLE.matcher(expected[i]).find() || actual[i].isEmpty()) {
                return -1;
            }
        }
        return literals;
    }

    private static final Pattern VARIABLE = Pattern.compile("\\{[^}/]+}");

    private void check(
            JsonNode value, JsonNode schema, String at, String declaredAs, List<String> breaches, int depth) {
        if (value == null || schema == null || !schema.isObject() || depth > 64) {
            return;
        }
        if (value.isNull()) {
            if (!allowsNull(schema, 0)) {
                breaches.add(at + " is null, which the contract does not allow" + naming(declaredAs));
            }
            return;
        }
        JsonNode resolved = resolve(schema);
        for (String combinator : List.of("allOf", "anyOf", "oneOf")) {
            // A non-null value is held to every branch that is not the null one: the
            // contract only ever combines one reference with "or null" or a description.
            for (JsonNode branch : resolved.path(combinator)) {
                if (!"null".equals(branch.path("type").asText())) {
                    check(value, branch, at, declaredAs, breaches, depth + 1);
                }
            }
        }
        if (value.isObject()) {
            String owner = componentName(schema);
            for (JsonNode required : resolved.path("required")) {
                if (!value.has(required.asText())) {
                    breaches.add(at + "." + required.asText() + " is absent, which the contract does not allow"
                            + naming(owner == null ? null : owner + "." + required.asText()));
                }
            }
            JsonNode properties = resolved.path("properties");
            JsonNode additional = resolved.path("additionalProperties");
            for (Map.Entry<String, JsonNode> entry : value.properties()) {
                JsonNode property = properties.has(entry.getKey()) ? properties.get(entry.getKey()) : additional;
                String declared = owner != null && properties.has(entry.getKey()) ? owner + "." + entry.getKey() : null;
                check(entry.getValue(), property, at + "." + entry.getKey(), declared, breaches, depth + 1);
            }
        } else if (value.isArray()) {
            JsonNode items = resolved.path("items");
            for (int i = 0; i < value.size(); i++) {
                check(value.get(i), items, at + "[" + i + "]", declaredAs, breaches, depth + 1);
            }
        }
    }

    private static String naming(String declaredAs) {
        return declaredAs == null ? "" : " — " + declaredAs + " in the contract";
    }

    /** The component a reference names, {@code null} for a schema written in place. */
    private static String componentName(JsonNode schema) {
        String ref = schema.path("$ref").asText("");
        return ref.startsWith(COMPONENT_PREFIX) ? ref.substring(COMPONENT_PREFIX.length()) : null;
    }

    private JsonNode resolve(JsonNode schema) {
        JsonNode current = schema;
        for (int hops = 0; hops < 16 && current.has("$ref"); hops++) {
            String ref = current.get("$ref").asText();
            if (!ref.startsWith(COMPONENT_PREFIX)) {
                return current;
            }
            current = contract.path("components").path("schemas").path(ref.substring(COMPONENT_PREFIX.length()));
        }
        return current;
    }

    /** Whether the schema lets a key hold {@code null}: no constraint at all, a null type, or a branch that does. */
    private boolean allowsNull(JsonNode schema, int depth) {
        JsonNode resolved = resolve(schema);
        if (depth > 16 || !resolved.isObject() || resolved.isEmpty()) {
            return true;
        }
        JsonNode type = resolved.path("type");
        if (type.isTextual()) {
            return "null".equals(type.asText());
        }
        if (type.isArray()) {
            for (JsonNode one : type) {
                if ("null".equals(one.asText())) {
                    return true;
                }
            }
            return false;
        }
        for (String combinator : List.of("anyOf", "oneOf")) {
            if (resolved.has(combinator)) {
                for (JsonNode branch : resolved.get(combinator)) {
                    if (allowsNull(branch, depth + 1)) {
                        return true;
                    }
                }
                return false;
            }
        }
        if (resolved.has("allOf")) {
            for (JsonNode branch : resolved.get("allOf")) {
                if (!allowsNull(branch, depth + 1)) {
                    return false;
                }
            }
            return true;
        }
        // No type and no combinator: a schema that only describes, or an enum without a type.
        return !resolved.has("enum") && !resolved.has("properties") && !resolved.has("items");
    }
}
