package dev.sylvain.planning.api;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.Response;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The published contract as an input generator: every route of {@code docs/schema/openapi.json}
 * receives degenerate bodies, path values and query values — a field missing, {@code null}, of the
 * wrong type, empty, huge, with control characters, a negative or enormous number, an impossible
 * date, an empty list or one with duplicates — and none may answer 5xx. A refusal is the caller's
 * to hear (400, 404, 409), never the generic « Internal server error » and its alert.
 *
 * <p>The generator is a small seeded program, not a library: the same requests every run. It works
 * in a throwaway edition filled from {@code scenario.yml}, so a write that goes through harms nothing
 * the other classes read. A route is left out only when it is argued in {@link #LEFT_OUT}; a route
 * that still answers 5xx and is not fixed is argued in {@link #KNOWN}, with its reason.</p>
 */
@QuarkusTest
class RobustesseContratTest {

    private static final long SEED = 20261201L;

    /**
     * Requests tried per route and per verb at most, the sample drawn with {@link #SEED}. Eight keeps the class
     * at about half a minute; {@code -Drobustesse.par-route=60} sweeps deeper (a few minutes) when hunting.
     */
    private static final int PER_ROUTE = Integer.getInteger("robustesse.par-route", 8);

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final JsonNodeFactory F = JsonNodeFactory.instance;

    /** Routes the sweep must not call, each with its reason. */
    private static final Map<String, String> LEFT_OUT = Map.ofEntries(
            Map.entry("/api/debug/test-exception", "throws a 500 on purpose, to prove the alert"),
            Map.entry("/api/database/import", "replaces the whole database"),
            Map.entry("/api/jobs/stream", "a stream that never ends"),
            Map.entry("/api/solve", "starts a solve: the solver is global to the instance"),
            Map.entry("/api/solve/async", "starts a solve"),
            Map.entry("/api/solve/async/reference-data", "starts a solve"),
            Map.entry("/api/solve/incremental/async", "starts a solve"),
            Map.entry("/api/staffing/verification", "starts a staffing solve"),
            Map.entry("/api/staffing/simulation", "starts a staffing solve"),
            Map.entry("/api/horloge", "moves the simulated clock of the whole instance"),
            Map.entry("/api/backups/active", "suspends the instance's backups"),
            Map.entry("/api/auth/oidc/login", "redirects to an identity provider that is not there"));

    /** Prefixes of instance-level writes: only the whole-body degenerate forms, never a plausible body. */
    private static final List<String> INSTANCE = List.of(
            "/api/comptes",
            "/api/cles-api",
            "/api/webhooks",
            "/api/mcp/",
            "/api/auth/",
            "/api/mon-compte",
            "/api/editions",
            "/api/affichage-mural");

    /** Requests answering 5xx that nobody fixed yet: « verb path ». Empty is the goal. */
    private static final Set<String> KNOWN = Set.of();

    private final Random random = new Random(SEED);

    private final List<String> failures = new ArrayList<>();
    private int routes;
    private int requests;

    private JsonNode schemas;

    @Test
    void noRouteAnswersAServerErrorToADegenerateInput() throws Exception {
        JsonNode contract = JSON.readTree(Files.readString(Path.of("docs/schema/openapi.json")));
        schemas = contract.get("components").get("schemas");
        String edition = given().contentType("application/json")
                .body("{\"nom\": \"Robustesse\"}")
                .post("/api/editions")
                .then()
                .statusCode(200)
                .extract()
                .path("id");
        try {
            given().header("X-Edition-Id", edition)
                    .post("/api/reference-data/import-scenario?name=scenario.yml")
                    .then()
                    .statusCode(200);
            Map<String, String> ids = realIds(edition);
            List<Route> all = new ArrayList<>();
            for (var it = contract.get("paths").fields(); it.hasNext(); ) {
                var path = it.next();
                for (var verbs = path.getValue().fields(); verbs.hasNext(); ) {
                    var verb = verbs.next();
                    all.add(new Route(verb.getKey().toUpperCase(), path.getKey(), verb.getValue()));
                }
            }
            // Deletions and wipes last, so the data they remove is there for the others.
            all.sort(java.util.Comparator.comparingInt(r -> r.destructive() ? 1 : 0));
            for (Route route : all) {
                if (LEFT_OUT.containsKey(route.path())) {
                    continue;
                }
                sweep(edition, route, ids);
            }
        } finally {
            given().delete("/api/editions/" + edition);
        }
        System.out.println(
                "[robustesse] " + routes + " routes, " + requests + " requests, " + failures.size() + " server errors");
        assertThat(failures).as("requests answering 5xx").isEmpty();
        assertThat(routes).as("routes swept").isGreaterThan(250);
        assertThat(requests).as("requests sent").isGreaterThan(1500);
    }

    private record Route(String verb, String path, JsonNode operation) {
        boolean destructive() {
            return verb.equals("DELETE") || path.endsWith("/reset") || path.contains("/restauration");
        }
    }

    private Map<String, String> realIds(String edition) {
        Map<String, String> ids = new LinkedHashMap<>();
        for (String[] kind : new String[][] {
            {"animateur", "/api/animateurs"},
            {"stand", "/api/stands"},
            {"creneau", "/api/creneaux"},
            {"typologie", "/api/typologies"},
            {"emplacement", "/api/emplacements"}
        }) {
            List<Object> list =
                    given().header("X-Edition-Id", edition).get(kind[1]).path("id");
            if (list != null && !list.isEmpty()) {
                ids.put(kind[0], String.valueOf(list.get(0)));
            }
        }
        return ids;
    }

    // ---------------------------------------------------------------- sweep

    private void sweep(String edition, Route route, Map<String, String> ids) {
        JsonNode op = route.operation();
        List<JsonNode> params = new ArrayList<>();
        op.path("parameters").forEach(params::add);
        List<JsonNode> pathParams = params.stream()
                .filter(p -> p.path("in").asText().equals("path"))
                .toList();
        List<JsonNode> queryParams = params.stream()
                .filter(p -> p.path("in").asText().equals("query"))
                .toList();
        JsonNode bodySchema = bodySchema(op);
        boolean wholeBodyOnly = INSTANCE.stream().anyMatch(route.path()::startsWith)
                && !route.verb().equals("GET");

        // Candidates: (path values, query values, body).
        List<Request> candidates = new ArrayList<>();
        Map<String, String> goodPath = new LinkedHashMap<>();
        for (JsonNode p : pathParams) {
            goodPath.put(p.get("name").asText(), plausible(p, route.path(), ids));
        }
        Map<String, String> goodQuery = new LinkedHashMap<>();
        for (JsonNode p : queryParams) {
            goodQuery.put(p.get("name").asText(), plausible(p, route.path(), ids));
        }
        String goodBody = bodySchema == null ? null : write(base(bodySchema, 0));
        candidates.add(new Request(goodPath, goodQuery, goodBody));
        if (!wholeBodyOnly) {
            for (JsonNode p : pathParams) {
                for (String v : stringVariants(p)) {
                    Map<String, String> m = new LinkedHashMap<>(goodPath);
                    m.put(p.get("name").asText(), v);
                    candidates.add(new Request(m, goodQuery, goodBody));
                }
            }
            for (JsonNode p : queryParams) {
                for (String v : stringVariants(p)) {
                    Map<String, String> m = new LinkedHashMap<>(goodQuery);
                    m.put(p.get("name").asText(), v);
                    candidates.add(new Request(goodPath, m, goodBody));
                }
            }
        }
        if (bodySchema != null || route.verb().matches("POST|PUT|PATCH")) {
            for (String body : WHOLE_BODIES) {
                candidates.add(new Request(goodPath, goodQuery, body));
            }
            if (bodySchema != null && !wholeBodyOnly) {
                JsonNode base = base(bodySchema, 0);
                for (JsonNode mutated : mutations(base, bodySchema, 0)) {
                    candidates.add(new Request(goodPath, goodQuery, write(mutated)));
                }
            }
        }
        // A seeded sample keeps a route with many fields from dominating the run.
        List<Request> picked = new ArrayList<>(candidates.subList(1, candidates.size()));
        Collections.shuffle(picked, random);
        List<Request> run = new ArrayList<>();
        run.add(candidates.get(0));
        run.addAll(picked.subList(0, Math.min(picked.size(), PER_ROUTE)));
        routes++;
        for (Request r : run) {
            send(edition, route, r);
        }
    }

    private record Request(Map<String, String> path, Map<String, String> query, String body) {}

    private static final List<String> WHOLE_BODIES = List.of(
            "",
            "null",
            "{",
            "{\"a\":",
            "[]",
            "[null]",
            "\"x\"",
            "123",
            "true",
            "{}",
            "{\"\":1}",
            "[[[[[[[[[[1]]]]]]]]]]",
            "{\"a\":{\"a\":{\"a\":{\"a\":{\"a\":{\"a\":{\"a\":1}}}}}}}",
            "\u0000",
            "\uFEFF{}",
            "{\"x\":1e999}",
            "<xml/>");

    private void send(String edition, Route route, Request r) {
        requests++;
        String url = route.path();
        for (var e : r.path().entrySet()) {
            url = url.replace("{" + e.getKey() + "}", encode(e.getValue()));
        }
        var spec = given().urlEncodingEnabled(false).header("X-Edition-Id", edition);
        for (var e : r.query().entrySet()) {
            url += (url.contains("?") ? "&" : "?") + encode(e.getKey()) + "=" + encode(e.getValue());
        }
        if (r.body() != null) {
            spec = spec.contentType("application/json").body(r.body());
        }
        String label = route.verb() + " " + route.path() + " " + abbreviate(url) + " body=" + abbreviate(r.body());
        int status;
        try {
            Response response = spec.request(route.verb(), url);
            status = response.statusCode();
        } catch (AssertionError outOfContract) {
            // ContractNullabilityCheck: the answer holds what the published contract forbids.
            failures.add(label + " -> out of contract: "
                    + abbreviate(String.valueOf(outOfContract.getMessage()).replace('\n', ' ')));
            return;
        } catch (RuntimeException e) {
            // A refusal of the HTTP client itself (a value it cannot send) is no server answer.
            if (e.getMessage() != null && e.getMessage().contains("Illegal")) {
                return;
            }
            failures.add(label + " -> " + e);
            return;
        }
        if (status >= 500 && !KNOWN.contains(route.verb() + " " + route.path())) {
            failures.add(label + " -> " + status);
        }
    }

    private static String encode(String value) {
        return java.net.URLEncoder.encode(value, java.nio.charset.StandardCharsets.UTF_8)
                .replace("+", "%20");
    }

    private static String abbreviate(String s) {
        if (s == null) {
            return "-";
        }
        String flat = s.replace("\u0000", "<NUL>");
        return flat.length() > 140 ? flat.substring(0, 140) + "…(" + s.length() + ")" : flat;
    }

    // ----------------------------------------------------- value generation

    private String plausible(JsonNode param, String path, Map<String, String> ids) {
        String name = param.get("name").asText().toLowerCase();
        JsonNode schema = resolve(param.path("schema"));
        if (name.contains("animateur") || (name.equals("id") && path.contains("animateur"))) {
            return ids.getOrDefault("animateur", "x");
        }
        if (name.contains("stand") || (name.equals("id") && path.contains("stands"))) {
            return ids.getOrDefault("stand", "x");
        }
        if (name.contains("creneau") || (name.equals("id") && path.contains("creneaux"))) {
            return ids.getOrDefault("creneau", "x");
        }
        if (name.contains("typologie")) {
            return ids.getOrDefault("typologie", "x");
        }
        return scalar(schema, name);
    }

    private static String scalar(JsonNode schema, String name) {
        if (schema.has("enum")) {
            return schema.get("enum").get(0).asText();
        }
        String type = schema.path("type").asText("string");
        String format = schema.path("format").asText("");
        if (type.equals("integer") || type.equals("number")) {
            return "1";
        }
        if (type.equals("boolean")) {
            return "false";
        }
        if (format.equals("date") || name.contains("jour") || name.equals("date")) {
            return "2027-07-01";
        }
        if (format.equals("date-time")) {
            return "2027-07-01T10:00:00Z";
        }
        if (format.equals("time") || name.contains("heure")) {
            return "09:00";
        }
        return "x";
    }

    /** Degenerate single values for a path or query parameter. */
    private List<String> stringVariants(JsonNode param) {
        JsonNode schema = resolve(param.path("schema"));
        String type = schema.path("type").asText("string");
        List<String> v = new ArrayList<>(List.of(
                "",
                " ",
                "inconnu",
                "0",
                "-1",
                "9223372036854775808",
                "-9223372036854775809",
                "1e999",
                "NaN",
                "\u0000",
                "a\u0000b",
                "\u202E\u200B",
                "\r\nX-Injected: 1",
                "../../etc/passwd",
                "%",
                "é😀",
                "x".repeat(3000),
                "2027-02-30",
                "0000-00-00",
                "9999-12-31",
                "-999999999-01-01",
                "+999999999-12-31",
                "25:61",
                "2027-07-01T99:00:00Z",
                "true",
                "[]",
                "{}",
                "null"));
        if (type.equals("array")) {
            v.addAll(List.of("a,a,a", ",", "1,,2", "x,".repeat(500)));
        }
        return v;
    }

    private JsonNode resolve(JsonNode schema) {
        for (int i = 0; i < 10 && schema.has("$ref"); i++) {
            String ref = schema.get("$ref").asText();
            schema = schemas.get(ref.substring(ref.lastIndexOf('/') + 1));
        }
        if (schema.has("allOf") && schema.get("allOf").size() > 0) {
            return resolve(schema.get("allOf").get(0));
        }
        if (schema.has("oneOf") && schema.get("oneOf").size() > 0) {
            return resolve(schema.get("oneOf").get(0));
        }
        if (schema.has("anyOf") && schema.get("anyOf").size() > 0) {
            return resolve(schema.get("anyOf").get(0));
        }
        return schema;
    }

    private JsonNode bodySchema(JsonNode op) {
        JsonNode content = op.path("requestBody").path("content");
        JsonNode json = content.path("application/json");
        return json.has("schema") ? resolve(json.get("schema")) : null;
    }

    private String write(JsonNode node) {
        try {
            return JSON.writeValueAsString(node);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** A plausible instance of the schema: every property present, typed. */
    private JsonNode base(JsonNode schema, int depth) {
        schema = resolve(schema);
        String type = schema.path("type").asText(schema.has("properties") ? "object" : "string");
        switch (type) {
            case "object" -> {
                ObjectNode o = F.objectNode();
                if (depth < 3) {
                    schema.path("properties")
                            .fields()
                            .forEachRemaining(e -> o.set(e.getKey(), base(e.getValue(), depth + 1)));
                }
                return o;
            }
            case "array" -> {
                ArrayNode a = F.arrayNode();
                if (depth < 3 && schema.has("items")) {
                    a.add(base(schema.get("items"), depth + 1));
                }
                return a;
            }
            case "integer" -> {
                return F.numberNode(1);
            }
            case "number" -> {
                return F.numberNode(1.5);
            }
            case "boolean" -> {
                return F.booleanNode(false);
            }
            default -> {
                return F.textNode(scalar(schema, ""));
            }
        }
    }

    /** Every single-node mutation of {@code base}, down to depth 3. */
    private List<JsonNode> mutations(JsonNode base, JsonNode schema, int depth) {
        List<JsonNode> out = new ArrayList<>();
        mutate(base, resolve(schema), base, new ArrayList<>(), out, 0);
        return out;
    }

    private void mutate(JsonNode root, JsonNode schema, JsonNode node, List<Object> at, List<JsonNode> out, int depth) {
        schema = resolve(schema);
        if (node.isObject() && depth < 3) {
            ObjectNode obj = (ObjectNode) node;
            for (var it = obj.fields(); it.hasNext(); ) {
                var field = it.next();
                JsonNode child = schema.path("properties").path(field.getKey());
                List<Object> next = new ArrayList<>(at);
                next.add(field.getKey());
                // Remove it, then each degenerate value of its type.
                out.add(replaced(root, next, MISSING));
                for (JsonNode v : degenerate(resolve(child), field.getValue())) {
                    out.add(replaced(root, next, v));
                }
                mutate(root, child, field.getValue(), next, out, depth + 1);
            }
        } else if (node.isArray() && depth < 3) {
            JsonNode items = schema.path("items");
            List<Object> next = new ArrayList<>(at);
            next.add(0);
            JsonNode first = node.size() > 0 ? node.get(0) : null;
            if (first != null) {
                out.add(replaced(root, at, F.arrayNode()));
                out.add(replaced(root, at, F.arrayNode().add(first).add(first)));
                out.add(replaced(root, at, F.arrayNode().addNull()));
                for (JsonNode v : degenerate(resolve(items), first)) {
                    out.add(replaced(root, next, v));
                }
                mutate(root, items, first, next, out, depth + 1);
            }
        }
    }

    private static final JsonNode MISSING = F.missingNode();

    private JsonNode replaced(JsonNode root, List<Object> at, JsonNode value) {
        if (at.isEmpty()) {
            return value;
        }
        JsonNode copy = root.deepCopy();
        JsonNode parent = copy;
        for (int i = 0; i < at.size() - 1; i++) {
            parent = at.get(i) instanceof Integer n ? parent.get(n) : parent.get((String) at.get(i));
        }
        Object last = at.get(at.size() - 1);
        if (parent instanceof ObjectNode o) {
            if (value == MISSING) {
                o.remove((String) last);
            } else {
                o.set((String) last, value);
            }
        } else if (parent instanceof ArrayNode a) {
            a.set((Integer) last, value);
        }
        return copy;
    }

    private List<JsonNode> degenerate(JsonNode schema, JsonNode current) {
        List<JsonNode> v = new ArrayList<>();
        v.add(F.nullNode());
        v.add(F.textNode(""));
        v.add(F.textNode("x".repeat(20_000)));
        v.add(F.textNode("a\u0000b"));
        v.add(F.textNode("\u202E\r\n\t\u0007"));
        v.add(F.textNode("é😀\uD800"));
        v.add(F.numberNode(-1));
        v.add(F.numberNode(0));
        v.add(F.numberNode(Long.MAX_VALUE));
        v.add(F.numberNode(new java.math.BigInteger("99999999999999999999999")));
        v.add(F.numberNode(1e308));
        v.add(F.numberNode(-0.5));
        v.add(F.booleanNode(true));
        v.add(F.arrayNode());
        v.add(F.arrayNode().add("a").add("a"));
        v.add(F.objectNode());
        v.add(F.textNode("2027-02-30"));
        v.add(F.textNode("0000-00-00"));
        v.add(F.textNode("9999-12-31"));
        v.add(F.textNode("+999999999-12-31"));
        v.add(F.textNode("25:61"));
        v.add(F.textNode("24:00"));
        v.add(F.textNode("2027-07-01T99:00:00Z"));
        String type = schema.path("type").asText("");
        if (type.equals("array") && current.isArray() && current.size() > 0) {
            ArrayNode big = F.arrayNode();
            for (int i = 0; i < 500; i++) {
                big.add(current.get(0));
            }
            v.add(big);
        }
        // Keep the type-consistent ones plus a few wrong-typed, to hold the sample small.
        Collections.shuffle(v, random);
        return v.subList(0, Math.min(v.size(), 10));
    }
}
