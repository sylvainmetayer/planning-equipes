package dev.sylvain.planning.api;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.service.publication.PublicationPlanifieeJob;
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
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * « Prévenir plus tard »: the plan is published at once and the messages leave
 * at the hour chosen — once, from the plan in force then, and only while the
 * edition is the active one.
 */
@QuarkusTest
class PublicationPlanifieeTest {

    private static final LocalDate JOUR = LocalDate.of(2026, 7, 11);
    private static final String EMAIL_ALICE = "alice-plan@example.org";
    private static final String EMAIL_BRUNO = "bruno-plan@example.org";
    private static final String EMAIL_CHLOE = "chloe-plan@example.org";

    @Inject
    PlanningPersistenceService persistence;

    @Inject
    ReferenceDataService referenceData;

    @Inject
    MockMailbox mailbox;

    @Inject
    dev.sylvain.planning.testing.OwnerDataSource dataSource;

    @Inject
    PublicationPlanifieeJob job;

    @BeforeEach
    void seed() {
        mailbox.clear();
        reset();
        persistence.clearDatabase();
        persistPlan("PLN-A", "PLN-B");
        withEmail("PLN-A", EMAIL_ALICE);
        withEmail("PLN-B", EMAIL_BRUNO);
        withEmail("PLN-C", EMAIL_CHLOE);
    }

    @AfterEach
    void cleanUp() {
        reset();
        given().when().put("/api/editions/E1/active");
    }

    @Test
    void thePlanIsPublishedAtOnceButNobodyIsWrittenToBeforeTheHour() {
        LocalDateTime quand = inHours(3);
        planifier(quand, 200);

        assertThat(mailbox.getTotalMessagesSent()).isZero();
        assertThat(queryLong("SELECT count(*) FROM version_plan WHERE publie_le IS NOT NULL"))
                .isEqualTo(1);
        JsonPath etat = etat();
        assertThat(etat.getString("planifiee.etat")).isEqualTo("EN_ATTENTE");
        assertThat(etat.getString("fuseau")).isNotBlank();

        job.run(Instant.now().plus(Duration.ofHours(1)));
        assertThat(mailbox.getTotalMessagesSent()).isZero();
        assertThat(etat().getString("planifiee.etat")).isEqualTo("EN_ATTENTE");
    }

    @Test
    void theMessagesLeaveOnceTheHourHasCome() {
        planifier(inHours(3), 200);

        Instant due = Instant.now().plus(Duration.ofHours(4));
        job.run(due);

        assertThat(mailbox.getMailsSentTo(EMAIL_ALICE)).hasSize(1);
        assertThat(mailbox.getMailsSentTo(EMAIL_BRUNO)).hasSize(1);
        JsonPath etat = etat();
        assertThat(etat.getString("planifiee.etat")).isEqualTo("ENVOYEE");
        assertThat(etat.getInt("planifiee.envoyes")).isEqualTo(2);
        // The people are marked as told: the same hour twice writes to nobody again.
        job.run(due.plusSeconds(60));
        assertThat(mailbox.getTotalMessagesSent()).isEqualTo(2);
        assertThat(apercu().getInt("nombreConcernes")).isZero();
    }

    @Test
    void twoSweepsAtTheSameTimeSendEachMessageOnce() throws Exception {
        planifier(inHours(3), 200);
        Instant due = Instant.now().plus(Duration.ofHours(4));

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch go = new CountDownLatch(1);
        try {
            var first = pool.submit(() -> {
                go.await();
                return job.run(due);
            });
            var second = pool.submit(() -> {
                go.await();
                return job.run(due);
            });
            go.countDown();
            first.get();
            second.get();
        } finally {
            pool.shutdownNow();
        }

        assertThat(mailbox.getMailsSentTo(EMAIL_ALICE)).hasSize(1);
        assertThat(mailbox.getMailsSentTo(EMAIL_BRUNO)).hasSize(1);
    }

    @Test
    void republishingBeforeTheHourAnnouncesTheLatestVersionInOneMessage() {
        planifier(inHours(3), 200);
        persistPlan("PLN-B", "PLN-A");
        planifier(inHours(5), 200);

        assertThat(queryLong("SELECT count(*) FROM publication_planifiee")).isEqualTo(1);
        // The send moved with the second planning: not due at the first hour.
        job.run(Instant.now().plus(Duration.ofHours(4)));
        assertThat(mailbox.getTotalMessagesSent()).isZero();

        job.run(Instant.now().plus(Duration.ofHours(6)));
        assertThat(mailbox.getMailsSentTo(EMAIL_ALICE)).hasSize(1);
        assertThat(mailbox.getMailsSentTo(EMAIL_BRUNO)).hasSize(1);
        assertThat(mailbox.getMailsSentTo(EMAIL_ALICE).get(0).getText()).contains("Stand plan deux");
    }

    @Test
    void aSendOverdueByMoreThanTwelveHoursIsMissedAndNeverLeaves() {
        planifier(inHours(3), 200);

        job.run(Instant.now().plus(Duration.ofHours(3 + 13)));

        assertThat(mailbox.getTotalMessagesSent()).isZero();
        assertThat(etat().getString("planifiee.etat")).isEqualTo("MANQUEE");
    }

    @Test
    void aSendAlreadyBegunCarriesOnWhateverTheTimeThatPassed() {
        planifier(inHours(3), 200);
        // Cut short on the evening, found dead by the sweep long after the grace of a send never begun.
        update("UPDATE publication_planifiee SET etat = 'EN_COURS', etat_le = now() - interval '2 hours'");

        job.run(Instant.now().plus(Duration.ofHours(3 + 13)));

        assertThat(mailbox.getMailsSentTo(EMAIL_ALICE)).hasSize(1);
        assertThat(etat().getString("planifiee.etat")).isEqualTo("ENVOYEE");
    }

    @Test
    void aSendOverdueByLessThanTwelveHoursStillLeaves() {
        planifier(inHours(3), 200);

        job.run(Instant.now().plus(Duration.ofHours(3 + 10)));

        assertThat(mailbox.getTotalMessagesSent()).isEqualTo(2);
    }

    @Test
    void onAnInactiveEditionNothingLeavesAndTheSendIsClosedAsSuch() {
        planifier(inHours(3), 200);
        given().when().delete("/api/editions/E1/active").then().statusCode(204);

        job.run(Instant.now().plus(Duration.ofHours(4)));

        assertThat(mailbox.getTotalMessagesSent()).isZero();
        assertThat(queryString("SELECT etat FROM publication_planifiee")).isEqualTo("EDITION_INACTIVE");
    }

    @Test
    void aStaleClaimAndThePendingSendAreTakenOneAtATimeNeverStrandingTheOther() {
        planifier(inHours(3), 200);
        // A send a dead server left half-taken, two hours ago, beside the pending one.
        update("INSERT INTO publication_planifiee (edition_id, snapshot_id, envoyer_le, etat, etat_le) "
                + "SELECT edition_id, snapshot_id, now() - interval '3 hours', 'EN_COURS', now() - interval '2 hours' "
                + "FROM publication_planifiee");

        job.run(Instant.now().plus(Duration.ofHours(4)));
        assertThat(queryLong("SELECT count(*) FROM publication_planifiee WHERE etat = 'ENVOYEE'"))
                .isEqualTo(1);
        // The other one was not touched by that claim, so it is taken by the next sweep, not left frozen.
        assertThat(queryLong("SELECT count(*) FROM publication_planifiee WHERE etat = 'EN_COURS'"))
                .isEqualTo(1);

        job.run(Instant.now().plusSeconds(60));
        assertThat(queryString("SELECT string_agg(etat, ',' ORDER BY id) FROM publication_planifiee"))
                .isEqualTo("ENVOYEE,SANS_OBJET");
        assertThat(mailbox.getMailsSentTo(EMAIL_ALICE)).hasSize(1);
    }

    @Test
    void aClaimFrozenOnAnEditionThatBecameInactiveIsClosedToo() {
        planifier(inHours(3), 200);
        update("UPDATE publication_planifiee SET etat = 'EN_COURS', etat_le = now() - interval '2 hours'");
        given().when().delete("/api/editions/E1/active").then().statusCode(204);

        job.run(Instant.now());

        assertThat(queryString("SELECT etat FROM publication_planifiee")).isEqualTo("EDITION_INACTIVE");
        assertThat(mailbox.getTotalMessagesSent()).isZero();
    }

    @Test
    void aPendingSendCanBeWithdrawn() {
        planifier(inHours(3), 200);

        given().header("X-Edition-Id", "E1")
                .when()
                .delete("/api/planning/publication/planifiee")
                .then()
                .statusCode(200)
                .body("planifiee.etat", org.hamcrest.Matchers.equalTo("ANNULEE"));
        job.run(Instant.now().plus(Duration.ofHours(4)));

        assertThat(mailbox.getTotalMessagesSent()).isZero();
        given().header("X-Edition-Id", "E1")
                .when()
                .delete("/api/planning/publication/planifiee")
                .then()
                .statusCode(409);
    }

    @Test
    void aPendingSendCanBeBroughtForwardToNow() {
        planifier(inHours(3), 200);

        given().header("X-Edition-Id", "E1")
                .when()
                .post("/api/planning/publication/planifiee/envoi")
                .then()
                .statusCode(200)
                .body("planifiee.etat", org.hamcrest.Matchers.equalTo("ENVOYEE"));

        assertThat(mailbox.getTotalMessagesSent()).isEqualTo(2);
    }

    @Test
    void whoWasToldInBetweenIsNotWrittenToTwice() {
        planifier(inHours(3), 200);
        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body(Map.of())
                .when()
                .post("/api/planning/publication")
                .then()
                .statusCode(200);
        mailbox.clear();

        job.run(Instant.now().plus(Duration.ofHours(4)));

        assertThat(mailbox.getTotalMessagesSent()).isZero();
        assertThat(etat().getString("planifiee.etat")).isEqualTo("SANS_OBJET");
    }

    @Test
    void aPlannedSendTargetsOnlyTheChosenPeople() {
        planifier(inHours(3), List.of("PLN-A"), 200);

        job.run(Instant.now().plus(Duration.ofHours(4)));

        assertThat(mailbox.getMailsSentTo(EMAIL_ALICE)).hasSize(1);
        assertThat(mailbox.getMailsSentTo(EMAIL_BRUNO)).isEmpty();
    }

    @Test
    void theEspaceSaysThePlanHasChangedAndWhenTheMailFollows() {
        planifier(inHours(3), List.of("PLN-A"), 200);
        String sessionA = EspaceSessions.open(mailbox, tokenOf("PLN-A"), EMAIL_ALICE);
        String sessionB = EspaceSessions.open(mailbox, tokenOf("PLN-B"), EMAIL_BRUNO);

        given().header("X-Edition-Id", "E1")
                .cookie("planning-espace", sessionA)
                .when()
                .get("/api/espace-animateur/" + tokenOf("PLN-A"))
                .then()
                .statusCode(200)
                .body("mailAnnonce.fuseau", org.hamcrest.Matchers.equalTo(etat().getString("fuseau")))
                .body("mailAnnonce.le", org.hamcrest.Matchers.notNullValue())
                .body("postes.size()", org.hamcrest.Matchers.equalTo(1));
        // Not targeted: nothing is announced to them.
        given().header("X-Edition-Id", "E1")
                .cookie("planning-espace", sessionB)
                .when()
                .get("/api/espace-animateur/" + tokenOf("PLN-B"))
                .then()
                .statusCode(200)
                .body("mailAnnonce", org.hamcrest.Matchers.nullValue());

        job.run(Instant.now().plus(Duration.ofHours(4)));
        given().header("X-Edition-Id", "E1")
                .cookie("planning-espace", sessionA)
                .when()
                .get("/api/espace-animateur/" + tokenOf("PLN-A"))
                .then()
                .body("mailAnnonce", org.hamcrest.Matchers.nullValue());
    }

    @Test
    void theEspaceAnnouncesTheMailOnlyToThoseItWillReachAndNoLongerOnceTheyWereTold() {
        planifier(inHours(3), 200);
        String sessionA = EspaceSessions.open(mailbox, tokenOf("PLN-A"), EMAIL_ALICE);
        String sessionC = EspaceSessions.open(mailbox, tokenOf("PLN-C"), EMAIL_CHLOE);

        // Everybody is targeted, but Chloé holds no seat: nothing of the plan moved for her.
        espace(sessionA, "PLN-A").body("mailAnnonce.le", org.hamcrest.Matchers.notNullValue());
        espace(sessionC, "PLN-C").body("mailAnnonce", org.hamcrest.Matchers.nullValue());

        // An ordinary publication before the hour tells everybody: the pending send has nothing left to announce.
        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body(Map.of())
                .post("/api/planning/publication")
                .then()
                .statusCode(200);
        assertThat(etat().getString("planifiee.etat")).isEqualTo("EN_ATTENTE");
        espace(sessionA, "PLN-A").body("mailAnnonce", org.hamcrest.Matchers.nullValue());
    }

    @Test
    void theHourIsInTheFutureAndWithinSevenDays() {
        planifier(LocalDateTime.now(zone()).minusMinutes(5), 400);
        planifier(LocalDateTime.now(zone()).plusDays(8), 400);
        assertThat(queryLong("SELECT count(*) FROM publication_planifiee")).isZero();
    }

    @Test
    void anInactiveEditionRefusesToPlan() {
        given().when().delete("/api/editions/E1/active").then().statusCode(204);
        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body(Map.of("quand", inHours(3).toString()))
                .when()
                .post("/api/planning/publication/planifiee")
                .then()
                .statusCode(409)
                .body("code", containsString("EDITION_INACTIVE"));
    }

    @Test
    void aTimeThatDoesNotExistMovesForwardAndOneThatExistsTwiceIsTheFirst() {
        ZoneId paris = ZoneId.of("Europe/Paris");
        // Spring forward 2026-03-29: 02:30 does not exist, 03:30 does.
        assertThat(dev.sylvain.planning.service.publication.PublicationPlanifieeService.instantOf(
                        LocalDateTime.of(2026, 3, 29, 2, 30), paris))
                .isEqualTo(LocalDateTime.of(2026, 3, 29, 3, 30).atZone(paris).toInstant());
        // Fall back 2026-10-25: 02:30 happens twice, the first one is meant.
        assertThat(dev.sylvain.planning.service.publication.PublicationPlanifieeService.instantOf(
                        LocalDateTime.of(2026, 10, 25, 2, 30), paris))
                .isEqualTo(Instant.parse("2026-10-25T00:30:00Z"));
    }

    /* -------------------------------- Helpers ------------------------------ */

    private String tokenOf(String animateurId) {
        return referenceData.listAnimateurs().stream()
                .filter(candidat -> candidat.getId().equals(animateurId))
                .findFirst()
                .orElseThrow()
                .getAccessToken();
    }

    private io.restassured.response.ValidatableResponse espace(String session, String animateurId) {
        return given().header("X-Edition-Id", "E1")
                .cookie("planning-espace", session)
                .when()
                .get("/api/espace-animateur/" + tokenOf(animateurId))
                .then()
                .statusCode(200);
    }

    private ZoneId zone() {
        return ZoneId.of(etat().getString("fuseau"));
    }

    private LocalDateTime inHours(int hours) {
        return LocalDateTime.now(zone()).plusHours(hours).withSecond(0).withNano(0);
    }

    private void planifier(LocalDateTime quand, int status) {
        planifier(quand, null, status);
    }

    private void planifier(LocalDateTime quand, List<String> cibles, int status) {
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("quand", quand.toString());
        if (cibles != null) {
            body.put("cibles", cibles);
        }
        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body(body)
                .when()
                .post("/api/planning/publication/planifiee")
                .then()
                .statusCode(status);
    }

    private JsonPath etat() {
        return given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/planning/publication/planifiee")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath();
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

    private long queryLong(String sql) {
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement();
                ResultSet rs = statement.executeQuery(sql)) {
            rs.next();
            return rs.getLong(1);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to read " + sql, e);
        }
    }

    private String queryString(String sql) {
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement();
                ResultSet rs = statement.executeQuery(sql)) {
            rs.next();
            return rs.getString(1);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to read " + sql, e);
        }
    }

    private void update(String sql) {
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement()) {
            statement.executeUpdate(sql);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to run " + sql, e);
        }
    }

    private void reset() {
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement()) {
            statement.executeUpdate("DELETE FROM publication_planifiee");
            statement.executeUpdate("DELETE FROM version_plan");
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to clear the planned publications", e);
        }
    }

    private void persistPlan(String surStandUn, String surStandDeux) {
        Animateur alice = new Animateur("PLN-A", "Alice", "Martin", LocalDate.of(1990, 1, 1), false);
        Animateur bruno = new Animateur("PLN-B", "Bruno", "Petit", LocalDate.of(1992, 2, 2), false);
        Creneau creneau = new Creneau(9411L, 1, JOUR, LocalTime.of(14, 0), LocalTime.of(16, 0));
        PosteAffectation posteUn =
                new PosteAffectation("PLN-P1", new Stand("PLN-S1", "Stand plan un", Set.of(), 1, 1, false), creneau);
        posteUn.setAnimateur("PLN-A".equals(surStandUn) ? alice : bruno);
        PosteAffectation posteDeux =
                new PosteAffectation("PLN-P2", new Stand("PLN-S2", "Stand plan deux", Set.of(), 1, 1, false), creneau);
        posteDeux.setAnimateur("PLN-A".equals(surStandDeux) ? alice : bruno);
        Animateur chloe = new Animateur("PLN-C", "Chloé", "Durand", LocalDate.of(1995, 3, 3), false);
        persistence.persist(new PlanningEvenement(JOUR, List.of(alice, bruno, chloe), List.of(posteUn, posteDeux)));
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
