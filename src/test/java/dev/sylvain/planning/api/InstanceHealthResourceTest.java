package dev.sylvain.planning.api;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.path.json.JsonPath;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.Test;

/** « Prêt pour l'événement »: a state per check, and nothing of the configuration it was read from. */
@QuarkusTest
class InstanceHealthResourceTest {

    @ConfigProperty(name = "planning.mail.admin")
    String adminAddress;

    @ConfigProperty(name = "planning.public-url")
    String publicUrl;

    @ConfigProperty(name = "quarkus.mailer.from")
    String mailFrom;

    @Test
    void eachCheckCarriesAStateALabelAndItsGuideAndNoConfigurationValue() {
        String body = given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/instance/sante")
                .then()
                .statusCode(200)
                .extract()
                .asString();

        List<Map<String, Object>> lines = JsonPath.from(body).getList("$");
        assertThat(lines).isNotEmpty();
        assertThat(lines).allSatisfy(line -> {
            assertThat(line.keySet()).isEqualTo(Set.of("code", "libelle", "etat", "guide", "compte", "detail"));
            assertThat(line.get("etat")).isIn("OK", "ATTENTION", "NOT_APPLICABLE");
        });
        // Not a public instance under test: the legal notice is not asked.
        assertThat(lines).extracting(line -> line.get("code")).doesNotContain("LEGAL_NOTICE");
        assertThat(body).doesNotContain(adminAddress).doesNotContain(publicUrl).doesNotContain(mailFrom);
    }
}
