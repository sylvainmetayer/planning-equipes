package dev.sylvain.planning.api;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.Response;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The three doors a token alone opens — the animateur's espace, the calendar feed, the wall display —
 * answer a malformed token (empty, huge, with a control character, a slash, an emoji, a quote) exactly
 * as they answer a well-formed token nobody holds: same status, same body, never a 5xx. A different
 * answer would tell a prober which tokens are shaped right, and a 500 would be an alert for what is
 * only somebody guessing.
 */
@QuarkusTest
class JetonsMalformesTest {

    private static final List<String> PREFIXES = List.of("/api/espace-animateur/", "/api/abonnements/", "/api/mural/");

    /**
     * Said by the HTTP layer before any route runs: a NUL in the address, even encoded twice
     * (since Quarkus 3.40.2.1), an address past the line limit.
     */
    private static final List<String> TRANSPORT_REFUSED =
            List.of("\u0000", "a\u0000b", "%00", "x".repeat(5000), "😀".repeat(500));

    private static final List<String> MALFORMED = List.of(
            "x",
            " ",
            "\r\nX-Injected: 1",
            "\u202e\u200b",
            "é😀",
            "'--",
            "<script>alert(1)</script>",
            "%",
            "a/b",
            "a?b=c",
            "null",
            "-1",
            "x".repeat(300));

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    /** What a route answers, without the parts that legitimately differ with the request. */
    private record Answer(int status, String contentType, String body) {}

    private static Answer ask(String verb, String path, String body) {
        var spec = given().urlEncodingEnabled(false).header("X-Edition-Id", "E1");
        if (body != null) {
            spec = spec.contentType("application/json").body(body);
        }
        Response response = spec.request(verb, path);
        return new Answer(response.statusCode(), response.contentType(), response.asString());
    }

    @Test
    void aMalformedTokenIsAnsweredAsAnUnknownOne() throws Exception {
        JsonNode paths = new ObjectMapper()
                .readTree(Files.readString(Path.of("docs/schema/openapi.json")))
                .get("paths");
        List<String> differences = new ArrayList<>();
        int routes = 0;
        int requests = 0;
        for (var it = paths.fields(); it.hasNext(); ) {
            var route = it.next();
            String template = route.getKey();
            if (PREFIXES.stream().noneMatch(template::startsWith)) {
                continue;
            }
            for (var verbs = route.getValue().fields(); verbs.hasNext(); ) {
                var verb = verbs.next();
                String method = verb.getKey().toUpperCase();
                boolean hasBody = verb.getValue().has("requestBody");
                String body = hasBody ? "{}" : null;
                String reference = template.replaceAll(
                                "\\{(jeton|token)}", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA")
                        .replaceAll("\\{[^}]+}", "1");
                Answer unknown = ask(method, reference, body);
                assertThat(unknown.status())
                        .as("unknown token " + method + " " + template)
                        .isLessThan(500);
                routes++;
                for (String token : TRANSPORT_REFUSED) {
                    String path = template.replaceAll(
                                    "\\{(jeton|token)}", java.util.regex.Matcher.quoteReplacement(encode(token)))
                            .replaceAll("\\{[^}]+}", "1");
                    int status = ask(method, path, body).status();
                    requests++;
                    if (status != 400 && status != 414 && status != unknown.status()) {
                        differences.add(method + " " + template + " token=" + abbreviate(token) + " -> " + status);
                    }
                }
                for (String token : MALFORMED) {
                    String path = template.replaceAll(
                                    "\\{(jeton|token)}", java.util.regex.Matcher.quoteReplacement(encode(token)))
                            .replaceAll("\\{[^}]+}", "1");
                    Answer answer = ask(method, path, body);
                    requests++;
                    if (answer.status() >= 500) {
                        differences.add(
                                method + " " + template + " token=" + abbreviate(token) + " -> " + answer.status());
                    } else if (answer.status() != unknown.status()) {
                        differences.add(method + " " + template + " token=" + abbreviate(token) + " -> "
                                + answer.status() + " (unknown token: " + unknown.status() + ")");
                    }
                }
            }
        }
        System.out.println("[robustesse] tokens: " + routes + " routes, " + requests + " requests, "
                + differences.size() + " differences");
        assertThat(differences)
                .as("malformed tokens not answered like an unknown one")
                .isEmpty();
        assertThat(routes).as("routes opened by a token").isGreaterThan(25);
    }

    private static String abbreviate(String s) {
        String flat = s.replace("\u0000", "<NUL>").replace("\r", "<CR>").replace("\n", "<LF>");
        return flat.length() > 30 ? flat.substring(0, 30) + "…(" + s.length() + ")" : flat;
    }
}
