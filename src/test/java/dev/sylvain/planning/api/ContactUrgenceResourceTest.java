package dev.sylvain.planning.api;

import static dev.sylvain.planning.OidcTests.token;
import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;

import dev.sylvain.planning.OidcTests;
import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.Edition;
import dev.sylvain.planning.service.EditionContext;
import dev.sylvain.planning.service.compte.Compte;
import dev.sylvain.planning.service.compte.CompteService;
import dev.sylvain.planning.service.compte.RoleHabilitation;
import dev.sylvain.planning.service.edition.EditionRepository;
import dev.sylvain.planning.service.edition.EditionService;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import dev.sylvain.planning.service.rh.ContactsAnimateur;
import dev.sylvain.planning.service.rh.ContactsService;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The emergency contact read one animateur at a time: open to an organiser and an administrator,
 * closed to a lecteur and to a stand lead, journalled on every read, and in no list.
 */
@QuarkusTest
@TestProfile(OidcTests.Profil.class)
class ContactUrgenceResourceTest {

    private static final String NUMERO = "06 98 76 54 32";

    @Inject
    CompteService comptes;

    @Inject
    ContactsService contacts;

    @Inject
    ReferenceDataService referenceData;

    @Inject
    EditionContext editionContext;

    @Inject
    EditionRepository editions;

    @Inject
    EditionService editionService;

    @Inject
    dev.sylvain.planning.testing.OwnerDataSource dataSource;

    private String edition;
    private String animateurId;

    @BeforeEach
    void seed() {
        edition = editions.activeEditionId().orElseThrow();
        animateurId = editionContext.executeIn(edition, () -> {
            Animateur mineur = referenceData.createAnimateur(
                    new Animateur(null, "Zoe", "Urgence", LocalDate.now().minusYears(15), false));
            contacts.save(
                    mineur.getId(),
                    new ContactsAnimateur("Camille Tiers", NUMERO, "Robin Tuteur", "06 11 22 33 44", null));
            return mineur.getId();
        });
    }

    @AfterEach
    void clean() {
        editionContext.executeIn(edition, () -> referenceData.deleteAnimateur(animateurId));
        sql("DELETE FROM stand WHERE id = 'URGENCE'");
        sql("DELETE FROM journal_action WHERE action = 'CONTACT_URGENCE_CONSULTE'");
    }

    private String bearer(RoleHabilitation role, String editionId, List<String> stands) {
        String email = "urgence-" + UUID.randomUUID() + "@example.org";
        Compte compte = comptes.create(email, null);
        if (stands == null) {
            comptes.grant(compte.id(), role, editionId, null);
        } else {
            comptes.grant(compte.id(), role, editionId, null, stands);
        }
        return token("s-" + UUID.randomUUID(), email, true);
    }

    private String path() {
        return "/api/animateurs/" + animateurId + "/contacts";
    }

    @Test
    void anOrganiserReadsTheEmergencyContactAndTheRepresentativeOfAMinorAndTheReadLeavesALine() throws Exception {
        given().header("X-Edition-Id", edition)
                .header("Authorization", bearer(RoleHabilitation.ORGANISATEUR, edition, null))
                .get(path())
                .then()
                .statusCode(200)
                .body("urgenceNom", equalTo("Camille Tiers"))
                .body("urgenceTelephone", equalTo(NUMERO))
                .body("representantNom", equalTo("Robin Tuteur"));

        // One line, on the animateur's id: no number, no name.
        try (var connection = dataSource.getConnection();
                var ps = connection.prepareStatement("SELECT entite_id, champs::text FROM journal_action"
                        + " WHERE action = 'CONTACT_URGENCE_CONSULTE'")) {
            try (var rs = ps.executeQuery()) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getString(1)).isEqualTo(animateurId);
                assertThat(String.valueOf(rs.getString(2)))
                        .doesNotContain("Camille")
                        .doesNotContain(NUMERO);
                assertThat(rs.next()).isFalse();
            }
        }
    }

    @Test
    void aLecteurAndAStandLeadReadNothingAndNoListCarriesTheNumber() {
        sql("INSERT INTO stand (edition_id, id, nom, effectif_min, effectif_max) VALUES ('" + edition
                + "', 'URGENCE', 'Urgence', 1, 1)");
        given().header("X-Edition-Id", edition)
                .header("Authorization", bearer(RoleHabilitation.LECTEUR, edition, null))
                .get(path())
                .then()
                .statusCode(403);
        given().header("X-Edition-Id", edition)
                .header("Authorization", bearer(RoleHabilitation.RESPONSABLE_STAND, edition, List.of("URGENCE")))
                .get(path())
                .then()
                .statusCode(403);

        String organiser = bearer(RoleHabilitation.ORGANISATEUR, edition, null);
        assertThat(given().header("X-Edition-Id", edition)
                        .header("Authorization", organiser)
                        .get("/api/animateurs")
                        .asString())
                .doesNotContain(NUMERO)
                .doesNotContain("Camille");
        assertThat(given().header("X-Edition-Id", edition)
                        .header("Authorization", organiser)
                        .get("/api/animateurs/" + animateurId + "/fiche")
                        .asString())
                .doesNotContain(NUMERO)
                .doesNotContain("Camille");
    }

    @Test
    void theReadIsNeverKeptByABrowserOrAProxy() {
        given().header("X-Edition-Id", edition)
                .header("Authorization", bearer(RoleHabilitation.ORGANISATEUR, edition, null))
                .get(path())
                .then()
                .statusCode(200)
                .header("Cache-Control", "no-store");
        given().header("Authorization", bearer(RoleHabilitation.RH, edition, null))
                .get("/api/rh/editions/" + edition + "/contacts")
                .then()
                .statusCode(200)
                .header("Cache-Control", "no-store");
    }

    @Test
    void anOrganiserReadsInTheActiveEditionOnlyAndAnAdministratorKeepsEveryEdition() {
        String other = editionService
                .create(new Edition(null, "AUTRE-" + UUID.randomUUID(), false, null))
                .getId();
        // Entitled on the inactive edition: still refused, it is not the one under way.
        given().header("X-Edition-Id", other)
                .header("Authorization", bearer(RoleHabilitation.ORGANISATEUR, other, null))
                .get(path())
                .then()
                .statusCode(409);
        // Entitled on the active one, asking in another: refused.
        given().header("X-Edition-Id", other)
                .header("Authorization", bearer(RoleHabilitation.ORGANISATEUR, edition, null))
                .get(path())
                .then()
                .statusCode(org.hamcrest.Matchers.anyOf(equalTo(400), equalTo(403), equalTo(404)));
        // The administrator is not held to the active edition: the animateur is simply not there.
        given().header("X-Edition-Id", other)
                .header("Authorization", bearer(RoleHabilitation.ADMIN, null, null))
                .get(path())
                .then()
                .statusCode(404);
    }

    @Test
    void theReadinessCardCountsTheMinorsWithoutAnEmergencyContact() {
        assertThat(editionContext.executeIn(edition, contacts::minorsWithoutEmergencyContact))
                .isZero();
        editionContext.executeIn(
                edition,
                () -> contacts.save(
                        animateurId,
                        ContactsAnimateur.VIDE.stamped(contacts.of(animateurId).modifieLe())));
        assertThat(editionContext.executeIn(edition, contacts::minorsWithoutEmergencyContact))
                .isEqualTo(1);
    }

    private void sql(String request) {
        try (var connection = dataSource.getConnection();
                var statement = connection.createStatement()) {
            statement.execute(request);
        } catch (java.sql.SQLException e) {
            throw new IllegalStateException(e);
        }
    }
}
