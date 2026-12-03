package dev.sylvain.planning.service.rgpd;

import static io.restassured.RestAssured.given;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** A demo instance answers no request of a person, search included (ADR 0146): nothing there is real. */
@QuarkusTest
@TestProfile(PersonRequestDemoTest.Profile.class)
class PersonRequestDemoTest {

    public static class Profile implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("DEMO_INSTANCE", "true");
        }
    }

    private static final String REFUSAL = "Instance de démonstration : ";

    @Test
    void everyRouteIsRefusedWithTheSentenceOfADemo() {
        given().contentType("application/json")
                .body("{\"q\": \"blanc\"}")
                .post("/api/demandes-personne/candidats")
                .then()
                .statusCode(409)
                .body(org.hamcrest.Matchers.containsString(REFUSAL));
        for (String route : new String[] {"/apercu", "/export", "/anonymisation", "/suppression"}) {
            given().contentType("application/json")
                    .body("{\"fiches\": [{\"editionId\": \"E1\", \"animateurId\": \"A1\"}],"
                            + " \"demandeur\": \"PERSONNE\", \"verification\": \"PIECE_IDENTITE\"}")
                    .post("/api/demandes-personne" + route)
                    .then()
                    .statusCode(409);
        }
    }
}
