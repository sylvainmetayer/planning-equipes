package dev.sylvain.planning.api;

import static dev.sylvain.planning.OidcTests.token;
import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.OidcTests;
import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.service.EditionContext;
import dev.sylvain.planning.service.compte.Compte;
import dev.sylvain.planning.service.compte.CompteService;
import dev.sylvain.planning.service.compte.RoleHabilitation;
import dev.sylvain.planning.service.publication.EnvoiPlanningRepository;
import dev.sylvain.planning.service.publication.EnvoiPlanningRepository.CauseEchec;
import dev.sylvain.planning.service.publication.EnvoiPlanningRepository.NatureEnvoi;
import dev.sylvain.planning.service.publication.PublicationTraceRepository.StatutEnvoi;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.path.json.JsonPath;
import jakarta.inject.Inject;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * The number to call on a Diffuser line (a failed mail): read by an organiser, never by the read-only
 * account — masked by the server, not by the screen — and only on the lines that need a call.
 */
@QuarkusTest
@TestProfile(OidcTests.Profil.class)
class EtatEnvoisTelephoneTest {

    private static final String NUMERO = "06 12 34 56 78";

    @Inject
    CompteService comptes;

    @Inject
    EditionContext editionContext;

    @Inject
    ReferenceDataService referenceData;

    @Inject
    EnvoiPlanningRepository envois;

    private String enEchec;
    private String sansProbleme;

    @AfterEach
    void clean() {
        editionContext.executeIn("E1", () -> {
            for (String id : List.of(enEchec, sansProbleme)) {
                if (id != null) {
                    referenceData.deleteAnimateur(id);
                }
            }
            return null;
        });
    }

    private String bearer(RoleHabilitation role) {
        String email = "diffuser-" + UUID.randomUUID() + "@example.org";
        Compte compte = comptes.create(email, null);
        comptes.grant(compte.id(), role, "E1", null);
        return token("s-" + UUID.randomUUID(), email, true);
    }

    private JsonPath etat(String bearer) {
        return given().header("X-Edition-Id", "E1")
                .header("Authorization", bearer)
                .get("/api/planning/publication/etat")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath();
    }

    private String telephoneOf(JsonPath etat, String animateurId) {
        return etat.getString("personnes.find { it.animateurId == '" + animateurId + "' }.telephone");
    }

    @Test
    void theNumberReachesAnOrganiserOnAFailedLineAndNeverAReadOnlyAccount() {
        editionContext.executeIn("E1", () -> {
            for (int i = 0; i < 2; i++) {
                Animateur animateur = new Animateur(null, "Diffuser" + i, "Telephone", LocalDate.of(1990, 1, 1), false);
                animateur.setTelephone(NUMERO);
                String id = referenceData.createAnimateur(animateur).getId();
                if (i == 0) {
                    enEchec = id;
                } else {
                    sansProbleme = id;
                }
            }
            envois.recordAll(List.of(new EnvoiPlanningRepository.Envoi(
                    enEchec,
                    null,
                    NatureEnvoi.PUBLICATION,
                    StatutEnvoi.ECHEC,
                    CauseEchec.ADRESSE_REFUSEE,
                    Instant.now())));
            return null;
        });

        JsonPath organisateur = etat(bearer(RoleHabilitation.ORGANISATEUR));
        assertThat(telephoneOf(organisateur, enEchec)).isEqualTo(NUMERO);
        // A line that needs no call carries no number at all.
        assertThat(telephoneOf(organisateur, sansProbleme)).isNull();

        String lecteur = given().header("X-Edition-Id", "E1")
                .header("Authorization", bearer(RoleHabilitation.LECTEUR))
                .get("/api/planning/publication/etat")
                .asString();
        assertThat(lecteur).doesNotContain(NUMERO).doesNotContain(NUMERO.replace(" ", ""));
        assertThat(telephoneOf(etat(bearer(RoleHabilitation.LECTEUR)), enEchec)).isNull();
    }
}
