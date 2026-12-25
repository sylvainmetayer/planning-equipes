package dev.sylvain.planning.api;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.service.EditionContext;
import dev.sylvain.planning.service.publication.OngoingPublication;
import dev.sylvain.planning.service.publication.PlanPublicationService;
import dev.sylvain.planning.service.publication.PublicationPlanifieeJob;
import dev.sylvain.planning.service.publication.PublicationPlanifieeRepository;
import dev.sylvain.planning.service.publication.PublicationPlanifieeRepository.Claimed;
import dev.sylvain.planning.service.publication.PublicationPlanifieeRepository.Etat;
import dev.sylvain.planning.service.publication.PublicationPlanifieeRepository.Planifiee;
import dev.sylvain.planning.service.publication.PublicationPlanifieeService;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import dev.sylvain.planning.service.solve.PlanningPersistenceService;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * An instance with a mail cadence: the publication answers at once, the mails leave in the
 * background, a restart resumes without writing to anybody twice, and one publication at a time holds.
 */
@QuarkusTest
@TestProfile(PublicationCadenceTest.Cadence.class)
class PublicationCadenceTest {

    /** Fast enough for a test (one mail every 20 ms), a limit all the same. */
    public static class Cadence implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("planning.mail.max-per-minute", "3000");
        }
    }

    private static final String EMAIL_ALICE = "alice-cadence@example.org";
    private static final String EMAIL_BRUNO = "bruno-cadence@example.org";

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

    @Inject
    PlanPublicationService publication;

    @Inject
    OngoingPublication enCours;

    @Inject
    EditionContext editionContext;

    @Inject
    PublicationPlanifieeService planification;

    @Inject
    PublicationPlanifieeRepository planifiees;

    @BeforeEach
    void seed() {
        mailbox.clear();
        update("DELETE FROM publication_planifiee");
        update("DELETE FROM version_plan");
        persistence.clearDatabase();
        LocalDate jour = LocalDate.of(2026, 7, 11);
        Animateur alice = new Animateur("CAD-A", "Alice", "Martin", LocalDate.of(1990, 1, 1), false);
        Animateur bruno = new Animateur("CAD-B", "Bruno", "Petit", LocalDate.of(1992, 2, 2), false);
        Creneau creneau = new Creneau(9421L, 1, jour, LocalTime.of(14, 0), LocalTime.of(16, 0));
        PosteAffectation un =
                new PosteAffectation("CAD-P1", new Stand("CAD-S1", "Stand un", Set.of(), 1, 1, false), creneau);
        un.setAnimateur(alice);
        PosteAffectation deux =
                new PosteAffectation("CAD-P2", new Stand("CAD-S2", "Stand deux", Set.of(), 1, 1, false), creneau);
        deux.setAnimateur(bruno);
        persistence.persist(new PlanningEvenement(jour, List.of(alice, bruno), List.of(un, deux)));
        withEmail("CAD-A", EMAIL_ALICE);
        withEmail("CAD-B", EMAIL_BRUNO);
    }

    @AfterEach
    void cleanUp() {
        update("DELETE FROM publication_planifiee");
        update("DELETE FROM version_plan");
        given().when().put("/api/editions/E1/active");
    }

    @Test
    void theAnswerIsImmediateAndTheMailsLeaveInTheBackground() {
        JsonPath rapport = publish();

        assertThat(rapport.getBoolean("envoiLance")).isTrue();
        assertThat(rapport.getInt("envoyes")).isZero();
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            assertThat(mailbox.getMailsSentTo(EMAIL_ALICE)).hasSize(1);
            assertThat(mailbox.getMailsSentTo(EMAIL_BRUNO)).hasSize(1);
            assertThat(queryString("SELECT etat FROM publication_planifiee")).isEqualTo("ENVOYEE");
        });
        assertThat(queryString("SELECT envoyes FROM publication_planifiee")).isEqualTo("2");
        assertThat(progress().getBoolean("enCours")).isFalse();
    }

    @Test
    void aRestartInTheMiddleResumesWithoutWritingToAnybodyTwice() {
        // The plan is captured and the send is due, as a publication leaves it in the background.
        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body(Map.of("quand", inAnHour()))
                .post("/api/planning/publication/planifiee")
                .then()
                .statusCode(200);
        // Alice was written to before the server stopped; the row was left under way.
        Planifiee alone =
                new Planifiee(0L, 0L, Instant.now(), List.of("CAD-A"), Etat.EN_COURS, null, null, Instant.now());
        editionContext.executeIn("E1", () -> publication.carryOut(alone));
        assertThat(mailbox.getMailsSentTo(EMAIL_ALICE)).hasSize(1);
        mailbox.clear();
        // A background send, begun 20 hours ago: past the grace of a planned send, it carries on all the same.
        update("UPDATE publication_planifiee SET etat = 'EN_COURS', fond = TRUE,"
                + " envoyer_le = now() - interval '20 hours'");

        job.resume();

        await().atMost(Duration.ofSeconds(20))
                .untilAsserted(() -> assertThat(queryString("SELECT etat FROM publication_planifiee"))
                        .isEqualTo("ENVOYEE"));
        assertThat(mailbox.getMailsSentTo(EMAIL_BRUNO)).hasSize(1);
        assertThat(mailbox.getMailsSentTo(EMAIL_ALICE)).isEmpty();
    }

    @Test
    void twoSimultaneousClaimsNeverTakeTheSameSend() throws Exception {
        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body(Map.of("quand", inAnHour()))
                .post("/api/planning/publication/planifiee")
                .then()
                .statusCode(200);
        // A second send of the edition, left under way by a server that died: both rows can be claimed.
        update("INSERT INTO publication_planifiee (edition_id, snapshot_id, envoyer_le, etat, etat_le)"
                + " SELECT edition_id, snapshot_id, now() - interval '5 hours', 'EN_COURS', now() - interval '5 hours'"
                + " FROM publication_planifiee");
        Instant now = Instant.now().plus(Duration.ofHours(2));
        Instant staleBefore = Instant.now().minus(Duration.ofHours(1));
        ExecutorService threads = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < 10; round++) {
                update("UPDATE publication_planifiee SET etat = 'EN_COURS', etat_le = now() - interval '5 hours'"
                        + " WHERE envoyer_le < now()");
                update("UPDATE publication_planifiee SET etat = 'EN_ATTENTE', etat_le = now()"
                        + " WHERE envoyer_le >= now()");
                CyclicBarrier together = new CyclicBarrier(2);
                List<Future<java.util.Optional<Claimed>>> claims = new ArrayList<>();
                for (int i = 0; i < 2; i++) {
                    claims.add(threads.submit(() -> {
                        together.await();
                        return editionContext.executeIn("E1", () -> planifiees.claim(now, false, staleBefore));
                    }));
                }
                List<Long> taken = new ArrayList<>();
                for (Future<java.util.Optional<Claimed>> claim : claims) {
                    claim.get().ifPresent(claimed -> taken.add(claimed.row().id()));
                }
                // What the race may leave behind is taken afterwards, one at a time: each send is claimed once.
                for (java.util.Optional<Claimed> next;
                        (next = editionContext.executeIn("E1", () -> planifiees.claim(now, false, staleBefore)))
                                .isPresent(); ) {
                    taken.add(next.get().row().id());
                }
                assertThat(taken).as("round %d", round).hasSize(2).doesNotHaveDuplicates();
            }
        } finally {
            threads.shutdownNow();
        }
    }

    @Test
    void aBackgroundPublicationLeavesThePlannedSendAsItWas() {
        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body(Map.of("quand", inAnHour()))
                .post("/api/planning/publication/planifiee")
                .then()
                .statusCode(200);

        // « Prévenir Alice » while the send planned for everybody still waits.
        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body(Map.of("cibles", List.of("CAD-A")))
                .post("/api/planning/publication")
                .then()
                .statusCode(200);

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            assertThat(mailbox.getMailsSentTo(EMAIL_ALICE)).hasSize(1);
            assertThat(queryString("SELECT etat FROM publication_planifiee WHERE fond"))
                    .isEqualTo("ENVOYEE");
        });
        assertThat(queryString("SELECT etat FROM publication_planifiee WHERE NOT fond"))
                .isEqualTo("EN_ATTENTE");
        assertThat(queryString("SELECT cibles FROM publication_planifiee WHERE NOT fond"))
                .isNull();
        // The screen reads the planned send, never the background one.
        given().header("X-Edition-Id", "E1")
                .get("/api/planning/publication/planifiee")
                .then()
                .statusCode(200)
                .body("planifiee.etat", org.hamcrest.Matchers.equalTo("EN_ATTENTE"));

        // At its hour the planned send writes to whoever is still to be told: Bruno only.
        job.run(Instant.now().plus(Duration.ofHours(2)));
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            assertThat(mailbox.getMailsSentTo(EMAIL_BRUNO)).hasSize(1);
            assertThat(queryString("SELECT etat FROM publication_planifiee WHERE NOT fond"))
                    .isEqualTo("ENVOYEE");
        });
        assertThat(mailbox.getMailsSentTo(EMAIL_ALICE)).hasSize(1);
    }

    @Test
    void aBackgroundSendStopsWhenItsEditionIsNoLongerActive() {
        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body(Map.of("quand", inAnHour()))
                .post("/api/planning/publication/planifiee")
                .then()
                .statusCode(200);
        update("UPDATE publication_planifiee SET etat = 'EN_COURS', fond = TRUE");
        given().when().delete("/api/editions/E1/active").then().statusCode(204);
        long id = Long.parseLong(queryString("SELECT id FROM publication_planifiee"));
        Planifiee under = new Planifiee(id, 0L, Instant.now(), null, Etat.EN_COURS, null, null, Instant.now());

        editionContext.executeIn("E1", () -> publication.carryOutInBackground(under));
        await().atMost(Duration.ofSeconds(20))
                .untilAsserted(() -> assertThat(queryString("SELECT etat FROM publication_planifiee"))
                        .isEqualTo("EDITION_INACTIVE"));

        assertThat(mailbox.getTotalMessagesSent()).isZero();
        assertThat(progress().getBoolean("enCours")).isFalse();
    }

    @Test
    void aSecondPublicationIsRefusedWhileOneIsSending() {
        OngoingPublication.Claim claim = enCours.begin("E1");
        try {
            given().header("X-Edition-Id", "E1")
                    .contentType(ContentType.JSON)
                    .body(Map.of())
                    .post("/api/planning/publication")
                    .then()
                    .statusCode(409);
            assertThat(mailbox.getTotalMessagesSent()).isZero();
        } finally {
            enCours.end("E1", claim);
        }
    }

    /** An hour from now on the instance's wall clock, the one a planned send is read in. */
    private String inAnHour() {
        return LocalDateTime.now(planification.zoneId()).plusHours(1).toString();
    }

    private JsonPath publish() {
        return given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body(Map.of())
                .post("/api/planning/publication")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath();
    }

    private JsonPath progress() {
        return given().header("X-Edition-Id", "E1")
                .get("/api/planning/publication/progression")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath();
    }

    private String queryString(String sql) {
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement();
                ResultSet rs = statement.executeQuery(sql)) {
            return rs.next() ? rs.getString(1) : null;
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

    private void withEmail(String animateurId, String email) {
        Animateur animateur = referenceData.listAnimateurs().stream()
                .filter(candidat -> candidat.getId().equals(animateurId))
                .findFirst()
                .orElseThrow();
        animateur.setEmail(email);
        referenceData.updateAnimateur(animateurId, animateur);
    }
}
