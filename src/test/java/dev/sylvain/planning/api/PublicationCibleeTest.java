package dev.sylvain.planning.api;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import dev.sylvain.planning.service.solve.PlanningPersistenceService;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Notifying only a few people (issue #503): « Prévenir les 2 personnes » after
 * an échange accepted. « Exclure à la publication » is gone (4.0): a general
 * publication writes to everybody, whatever a client still sends.
 *
 * <p>What has to hold is the promise the feature makes — a deferred person is
 * <b>not</b> a person written off. The publication happens for everybody, so
 * the espace stays coherent, but their own reference does not move: the next
 * preview names them again, with the écart counted from what they really
 * received rather than from a plan they were never sent.</p>
 */
@QuarkusTest
class PublicationCibleeTest {

    private static final LocalDate JOUR = LocalDate.of(2026, 7, 11);
    private static final long CRENEAU_ID = 9401L;
    private static final String EMAIL_ALICE = "alice-excl@example.org";
    private static final String EMAIL_BRUNO = "bruno-excl@example.org";

    @Inject
    PlanningPersistenceService persistence;

    @Inject
    ReferenceDataService referenceData;

    @Inject
    MockMailbox mailbox;

    @Inject
    DataSource dataSource;

    @BeforeEach
    void seed() {
        mailbox.clear();
        forgetPublications();
        persistence.clearDatabase();
        persistPlan("EXC-A", "EXC-B");
        withEmail("EXC-A", EMAIL_ALICE);
        withEmail("EXC-B", EMAIL_BRUNO);
    }

    @AfterEach
    void cleanUp() {
        forgetPublications();
    }

    /* ------------------------------- Nominal ------------------------------- */

    @Test
    void aPersonNotTargetedReceivesNothingAndStaysToBeTold() {
        publier();
        mailbox.clear();
        swapTheTwoSeats();

        JsonPath rapport = publier("EXC-A");

        assertThat(rapport.getInt("envoyes")).isEqualTo(1);
        assertThat(rapport.getList("differes")).containsExactly("Bruno Petit");
        assertThat(mailbox.getMailsSentTo(EMAIL_ALICE)).hasSize(1);
        assertThat(mailbox.getMailsSentTo(EMAIL_BRUNO)).isEmpty();

        JsonPath apercu = apercu();
        assertThat(apercu.getInt("nombreConcernes")).isEqualTo(1);
        assertThat(apercu.getList("destinataires.nomAffiche")).containsExactly("Bruno Petit");
        assertThat(apercu.getList("destinataires.reporte")).containsExactly(true);
        assertThat(apercu.getList("destinataires[0].changements", String.class))
                .contains("samedi 11/07 : Stand excl un 14h-16h remplace Stand excl deux 14h-16h");
    }

    /**
     * The écart accumulates: somebody deferred twice reads, when their message
     * finally goes out, the difference with what they were last sent — not
     * with a plan that changed twice behind their back.
     */
    @Test
    void theGapAccumulatesUntilTheMessageFinallyGoesOut() {
        publier();
        swapTheTwoSeats();
        publier("EXC-A");
        // A third state: Bruno leaves the plan entirely.
        persistPlanSolo("EXC-A");
        publier("EXC-A");
        mailbox.clear();

        JsonPath apercu = apercu();
        assertThat(apercu.getList("destinataires.nomAffiche")).containsExactly("Bruno Petit");
        assertThat(apercu.getList("destinataires[0].changements", String.class))
                .containsExactly("samedi 11/07 : Stand excl deux 14h-16h (retiré)");

        publier();
        assertThat(mailbox.getMailsSentTo(EMAIL_BRUNO)).hasSize(1);
        assertThat(apercu().getInt("nombreConcernes")).isZero();
    }

    @Test
    void theTraceAndTheHistoryBothNameWhoWasDeferred() {
        publier();
        swapTheTwoSeats();
        publier("EXC-A");

        JsonPath trace = given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/planning/publication/destinataires")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath();
        List<String> ids = trace.getList("animateurId", String.class);
        assertThat(trace.getList("statut", String.class).get(ids.indexOf("EXC-B")))
                .isEqualTo("EXCLU");

        JsonPath historique = given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/historique?limite=50")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath();
        List<String> actions = historique.getList("action", String.class);
        assertThat(actions).contains("PUBLICATION_DIFFEREE");
        assertThat(historique.getList("entiteId", String.class).get(actions.indexOf("PUBLICATION_DIFFEREE")))
                .isEqualTo("EXC-B");
    }

    /* -------------------------------- Limites ------------------------------ */

    /** A client of the 3.x still sends « exclusions »: nobody is left out any more. */
    @Test
    void theFormerExclusionsFieldIsIgnoredAndEverybodyIsTold() {
        JsonPath rapport = given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body(Map.of("exclusions", List.of("EXC-A", "EXC-B")))
                .when()
                .post("/api/planning/publication")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath();

        assertThat(rapport.getInt("envoyes")).isEqualTo(2);
        assertThat(rapport.getList("differes")).isEmpty();
        assertThat(mailbox.getMailsSentTo(EMAIL_ALICE)).hasSize(1);
        assertThat(mailbox.getMailsSentTo(EMAIL_BRUNO)).hasSize(1);
    }

    /** Targeting nobody the preview names is refused rather than publishing to nobody. */
    @Test
    void targetingSomebodyUnknownIsRefused() {
        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body(Map.of("cibles", List.of("EXC-INCONNU")))
                .when()
                .post("/api/planning/publication")
                .then()
                .statusCode(409)
                .body("message", containsString("ne préviendrait personne"));
        assertThat(mailbox.getTotalMessagesSent()).isZero();
    }

    /* ---------------------------------- CSV -------------------------------- */

    @Test
    void theReviewTableIsDownloadableAsOneLinePerPerson() {
        String csv = given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/planning/publication/export")
                .then()
                .statusCode(200)
                .contentType("text/csv")
                .extract()
                .asString();

        String[] lignes = csv.split("\n");
        assertThat(lignes[0])
                .isEqualTo("﻿animateurId;nomAffiche;email;premiereDiffusion;reporte;ajouts;retraits;"
                        + "deplacements;mineur;confirmation;changements;demandes");
        assertThat(lignes).hasSize(3);
        assertThat(lignes[1]).startsWith("EXC-A;Alice Martin;" + EMAIL_ALICE + ";true;false;1;0;0;false;;");
    }

    /* ------------------------ Deleting a replaced publication ------------------------ */

    /**
     * A replaced publication is still the last plan somebody deferred was sent: deleting it would null
     * their marker, and their next mail would read as a first one. Refused until they are told.
     */
    @Test
    void aPublicationSomebodyDeferredWasLastSentIsKeptUntilTheyAreTold() {
        publier();
        long premiere = firstPublication();
        swapTheTwoSeats();
        publier("EXC-A");

        given().header("X-Edition-Id", "E1")
                .when()
                .delete("/api/planning/versions/" + premiere)
                .then()
                .statusCode(409)
                .body("message", containsString("prévenues"));

        publier();
        given().header("X-Edition-Id", "E1")
                .when()
                .delete("/api/planning/versions/" + premiere)
                .then()
                .statusCode(204);
    }

    /**
     * Somebody the next publication had nothing to say to keeps the replaced one as their marker; deleting
     * it hands the marker over to the publication that says the same thing to them, instead of nulling it.
     */
    @Test
    void deletingAReplacedPublicationHandsTheMarkerOfTheUnchangedOver() {
        publier();
        long premiere = firstPublication();
        // Bruno leaves the plan, Alice keeps her seat: the second publication has nothing to tell her.
        persistPlanSolo("EXC-A");
        publier();

        given().header("X-Edition-Id", "E1")
                .when()
                .delete("/api/planning/versions/" + premiere)
                .then()
                .statusCode(204);

        assertThat(markerOf("EXC-A")).isNotNull().isNotEqualTo(premiere);
    }

    /* -------------------------------- Helpers ------------------------------ */

    private long firstPublication() {
        return queryLong("SELECT min(id) FROM version_plan WHERE publie_le IS NOT NULL");
    }

    private Long markerOf(String animateurId) {
        return queryLong("SELECT plan_notifie_id FROM animateur WHERE id = '" + animateurId + "'");
    }

    private Long queryLong(String sql) {
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement();
                ResultSet rs = statement.executeQuery(sql)) {
            rs.next();
            long value = rs.getLong(1);
            return rs.wasNull() ? null : value;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to read " + sql, e);
        }
    }

    private JsonPath apercu() {
        return given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/planning/publication")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath();
    }

    /** No target means everybody concerned. */
    private JsonPath publier(String... cibles) {
        return given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body(cibles.length == 0 ? Map.of() : Map.of("cibles", List.of(cibles)))
                .when()
                .post("/api/planning/publication")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath();
    }

    private void forgetPublications() {
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement()) {
            statement.executeUpdate("DELETE FROM version_plan");
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to clear the plan snapshots", e);
        }
    }

    private void persistPlan(String surStandUn, String surStandDeux) {
        Animateur alice = alice();
        Animateur bruno = bruno();
        Creneau creneau = creneau();
        PosteAffectation posteUn = new PosteAffectation("EXC-P1", firstStand(), creneau);
        posteUn.setAnimateur("EXC-A".equals(surStandUn) ? alice : bruno);
        PosteAffectation posteDeux = new PosteAffectation("EXC-P2", secondStand(), creneau);
        posteDeux.setAnimateur("EXC-A".equals(surStandDeux) ? alice : bruno);
        persistence.persist(new PlanningEvenement(JOUR, List.of(alice, bruno), List.of(posteUn, posteDeux)));
    }

    /** Only the first stand is staffed: the other seat leaves the plan with its holder. */
    private void persistPlanSolo(String surStandUn) {
        Animateur alice = alice();
        Animateur bruno = bruno();
        PosteAffectation posteUn = new PosteAffectation("EXC-P1", firstStand(), creneau());
        posteUn.setAnimateur("EXC-A".equals(surStandUn) ? alice : bruno);
        persistence.persist(new PlanningEvenement(JOUR, List.of(alice, bruno), List.of(posteUn)));
    }

    private void swapTheTwoSeats() {
        persistPlan("EXC-B", "EXC-A");
    }

    private static Animateur alice() {
        return new Animateur("EXC-A", "Alice", "Martin", LocalDate.of(1990, 1, 1), false);
    }

    private static Animateur bruno() {
        return new Animateur("EXC-B", "Bruno", "Petit", LocalDate.of(1992, 2, 2), false);
    }

    private static Stand firstStand() {
        return new Stand("EXC-S1", "Stand excl un", Set.of(), 1, 1, false);
    }

    private static Stand secondStand() {
        return new Stand("EXC-S2", "Stand excl deux", Set.of(), 1, 1, false);
    }

    private static Creneau creneau() {
        return new Creneau(CRENEAU_ID, 1, JOUR, LocalTime.of(14, 0), LocalTime.of(16, 0));
    }

    private void withEmail(String animateurId, String email) {
        Animateur animateur = referenceData.listAnimateurs().stream()
                .filter(candidat -> candidat.getId().equals(animateurId))
                .findFirst()
                .orElseThrow();
        animateur.setEmail(email);
        referenceData.updateAnimateur(animateurId, animateur);
    }
}
