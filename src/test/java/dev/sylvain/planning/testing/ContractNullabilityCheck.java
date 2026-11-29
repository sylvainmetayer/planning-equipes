package dev.sylvain.planning.testing;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.test.junit.callback.QuarkusTestBeforeEachCallback;
import io.quarkus.test.junit.callback.QuarkusTestMethodContext;
import io.restassured.RestAssured;
import io.restassured.filter.Filter;
import io.restassured.filter.FilterContext;
import io.restassured.response.Response;
import io.restassured.specification.FilterableRequestSpecification;
import io.restassured.specification.FilterableResponseSpecification;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.TreeSet;

/**
 * Holds every JSON response of every {@code @QuarkusTest} to what the contract
 * says about presence and {@code null}.
 *
 * <p>The contract promised values the server did not send: a fuzzer found some
 * two hundred keys holding {@code null} under a schema that forbade it. A
 * declaration nobody confronts with the server drifts back the day a field is
 * added, so the confrontation is not one test somebody remembers to extend: it
 * rides on the requests the suite already makes. A test that receives a
 * {@code null} the contract forbids, or misses a key it requires, fails on that
 * very call, with the place in the body.</p>
 *
 * <p>The contract read is the one the application under test publishes
 * ({@code /q/openapi}), not the committed file: the two are compared elsewhere,
 * and a field added in the same change is then already described. A class
 * that runs under the real security policy cannot read it, and is checked only
 * when a class before it did.</p>
 *
 * <p><b>What it cannot see</b>: a response no test asks for, a {@code null} no
 * fixture produces, and a response the contract gives no schema — a route
 * returning a bare {@code Response}, an error body.</p>
 *
 * <p>{@code -Dcontract.nullability.report=<file>} turns the failure into a line
 * appended to that file, to survey a whole run at once instead of stopping at
 * the first breach of each test. Registered through {@code META-INF/services},
 * so no test can forget it.</p>
 */
public class ContractNullabilityCheck implements QuarkusTestBeforeEachCallback {

    private static final String REPORT_PROPERTY = "contract.nullability.report";

    @Override
    public void beforeEach(QuarkusTestMethodContext context) {
        if (RestAssured.filters().stream().noneMatch(Check.class::isInstance)) {
            RestAssured.filters(new Check());
        }
    }

    /** Reads each response once it is back and confronts it with the contract. */
    static final class Check implements Filter {

        private static final ObjectMapper MAPPER = new ObjectMapper();

        private ContractNullability contract;

        @Override
        public Response filter(
                FilterableRequestSpecification request, FilterableResponseSpecification response, FilterContext ctx) {
            Response answer = ctx.next(request, response);
            String contentType = answer.getContentType();
            String path = URI.create(request.getURI()).getPath();
            if (contentType == null || !contentType.startsWith("application/json") || !path.startsWith("/api/")) {
                return answer;
            }
            ContractNullability known = contract();
            if (known == null
                    || known.responseSchema(request.getMethod(), path, answer.statusCode())
                            .isEmpty()) {
                return answer;
            }
            JsonNode body;
            try {
                body = MAPPER.readTree(answer.asByteArray());
            } catch (IOException _) {
                // Not JSON after all: nothing this check can say about it.
                return answer;
            }
            List<String> breaches = known.breaches(request.getMethod(), path, answer.statusCode(), body);
            if (!breaches.isEmpty()) {
                String call =
                        request.getMethod() + " " + known.template(path).orElse(path) + " → " + answer.statusCode();
                report(call, breaches);
            }
            return answer;
        }

        private synchronized ContractNullability contract() {
            if (contract == null) {
                Response published = RestAssured.given()
                        .noFilters()
                        .header("Connection", "close")
                        .get("/q/openapi?format=json");
                if (published.statusCode() != 200) {
                    // A class that restores the real security policy closes /q/openapi too:
                    // its responses go unchecked unless an earlier class already read the contract.
                    return null;
                }
                try {
                    contract = new ContractNullability(MAPPER.readTree(published.asByteArray()));
                } catch (JsonProcessingException e) {
                    throw new IllegalStateException("/q/openapi did not answer JSON", e);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
            return contract;
        }

        private static void report(String call, List<String> breaches) {
            String file = System.getProperty(REPORT_PROPERTY);
            if (file == null || file.isBlank()) {
                throw new AssertionError(call + " does not answer what the contract declares. A key that may hold "
                        + "null says so with @Schema(nullable = true) on its field or record component; a key "
                        + "that may be missing carries the x-absent-when-null extension (see "
                        + "PresentUnlessDeclared):\n  " + String.join("\n  ", breaches));
            }
            // Indexes are dropped so that a list of two hundred rows reports its key once.
            TreeSet<String> lines = new TreeSet<>();
            for (String breach : breaches) {
                lines.add(call + " :: " + breach.replaceAll("\\[\\d+]", "[]"));
            }
            try {
                Files.write(Path.of(file), lines, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }
}
