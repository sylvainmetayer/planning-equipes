package dev.sylvain.planning.api;

import static dev.sylvain.planning.OidcTests.token;
import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.OidcTests;
import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.PlageStand;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.service.compte.Compte;
import dev.sylvain.planning.service.compte.CompteService;
import dev.sylvain.planning.service.compte.RoleHabilitation;
import dev.sylvain.planning.service.edition.EditionRepository;
import dev.sylvain.planning.service.solve.PlanningPersistenceService;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

/**
 * The control sheet (ADR 0144): the one document that prints a phone number. An organiser and an
 * administrator download it, a read-only account and a stand lead are refused, every download is
 * journalled and nothing may keep a copy.
 */
@QuarkusTest
@TestProfile(OidcTests.Profil.class)
class ControlSheetResourceTest {

    private static final LocalDate DAY = LocalDate.of(2026, 7, 11);
    private static final String PHONE = "06 12 34 56 78";
    private static final String PATH = "/api/jour-j/feuille-de-regie?date=" + DAY;

    @Inject
    PlanningPersistenceService persistence;

    @Inject
    CompteService comptes;

    @Inject
    EditionRepository editions;

    @Inject
    DataSource dataSource;

    private String edition;

    @BeforeEach
    void seed() {
        persistence.clearDatabase();
        Animateur alice = new Animateur("CS-A", "Alice", "Martin", LocalDate.of(1990, 1, 1), false);
        alice.setTelephone(PHONE);
        Stand stand = new Stand("CS-S", "Buvette", Set.of(), 1, 1, false);
        stand.setPlages(List.of(PlageStand.fermeture(null, DAY, LocalTime.of(11, 0), null, "Orage")));
        Creneau slot = new Creneau(9601L, 1, DAY, LocalTime.of(10, 0), LocalTime.of(12, 0));
        PosteAffectation seat = new PosteAffectation("CS-P", stand, slot);
        seat.setAnimateur(alice);
        persistence.persist(new PlanningEvenement(DAY, List.of(alice), List.of(seat)));
        edition = editions.activeEditionId().orElseThrow();
        // The plan's persistence leaves the fiche's number alone: it is written on the fiche, as in production.
        try (var connection = dataSource.getConnection();
                var ps = connection.prepareStatement(
                        "UPDATE animateur SET telephone = ? WHERE edition_id = ? AND id = 'CS-A'")) {
            ps.setString(1, PHONE);
            ps.setString(2, edition);
            ps.executeUpdate();
        } catch (java.sql.SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    @AfterEach
    void clean() {
        persistence.clearDatabase();
    }

    private String bearer(RoleHabilitation role, String editionId) {
        String email = "regie-" + UUID.randomUUID() + "@example.org";
        Compte compte = comptes.create(email, null);
        if (role == RoleHabilitation.RESPONSABLE_STAND) {
            comptes.grant(compte.id(), role, editionId, null, List.of("CS-S"));
        } else {
            comptes.grant(compte.id(), role, editionId, null);
        }
        return token("s-" + UUID.randomUUID(), email, true);
    }

    private io.restassured.response.Response get(String bearer) {
        return given().header("X-Edition-Id", edition)
                .header("Authorization", bearer)
                .get(PATH);
    }

    private int journalCount() throws Exception {
        try (var connection = dataSource.getConnection();
                var ps = connection.prepareStatement(
                        "SELECT count(*) FROM journal_action WHERE edition_id = ? AND action = 'EXPORT_FEUILLE_REGIE'")) {
            ps.setString(1, edition);
            try (var rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    @Test
    void anOrganiserAndAnAdministratorDownloadItAndEachDownloadIsJournalled() throws Exception {
        int before = journalCount();
        for (String bearer :
                List.of(bearer(RoleHabilitation.ORGANISATEUR, edition), bearer(RoleHabilitation.ADMIN, null))) {
            var response = get(bearer);
            response.then().statusCode(200).contentType("application/pdf");
            assertThat(response.header("Cache-Control")).contains("no-store");
            assertThat(response.header("Content-Disposition")).contains("feuille-de-regie-" + DAY);
            PdfReader reader = new PdfReader(response.asByteArray());
            try {
                String text = new PdfTextExtractor(reader).getTextFromPage(1);
                assertThat(text).contains("Alice Martin").contains(PHONE).contains("À DÉTRUIRE APRÈS L'ÉVÉNEMENT");
            } finally {
                reader.close();
            }
        }
        assertThat(journalCount()).isEqualTo(before + 2);
    }

    @Test
    void aStandClosedInTheDayIsMarkedWithItsReason() throws Exception {

        var response = get(bearer(RoleHabilitation.ORGANISATEUR, edition));

        response.then().statusCode(200);
        PdfReader reader = new PdfReader(response.asByteArray());
        try {
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1).replaceAll("\\s+", " "))
                    .contains("fermé depuis 11 h 00 — Orage");
        } finally {
            reader.close();
        }
    }

    @Test
    void aReadOnlyAccountAndAStandLeadAreRefused() {
        get(bearer(RoleHabilitation.LECTEUR, edition)).then().statusCode(403);
        get(bearer(RoleHabilitation.RESPONSABLE_STAND, edition)).then().statusCode(403);
    }
}
