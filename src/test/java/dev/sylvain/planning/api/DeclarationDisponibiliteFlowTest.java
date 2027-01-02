package dev.sylvain.planning.api;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.Edition;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.service.ReferenceDataChangeTracker;
import dev.sylvain.planning.service.edition.EditionService;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import dev.sylvain.planning.service.referentiel.TypologieItem;
import dev.sylvain.planning.service.solve.PlanningPersistenceService;
import dev.sylvain.planning.service.solve.SolverJobService;
import io.quarkus.arc.Arc;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import io.restassured.builder.RequestSpecBuilder;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * End-to-end self-service declaration (issue #291) against the real PostgreSQL
 * container: the collection window the admin opens, the declaration an
 * animateur sends from their espace, the replacement of a pending one, and the
 * two admin decisions.
 *
 * <p>The heart of the feature is what does <b>not</b> happen: as long as no
 * admin has applied anything, the fiche keeps saying what it said. Half of
 * these assertions are about the referential staying still.</p>
 */
@QuarkusTest
class DeclarationDisponibiliteFlowTest {

    private static final LocalDate JOUR_UN = LocalDate.of(2026, 7, 10);
    private static final LocalDate JOUR_DEUX = LocalDate.of(2026, 7, 11);
    private static final String EMAIL_ALICE = "dec-alice@example.org";

    @Inject
    ReferenceDataService referenceData;

    @Inject
    ReferenceDataChangeTracker changeTracker;

    @Inject
    MockMailbox mailbox;

    @Inject
    PlanningPersistenceService persistence;

    @Inject
    SolverJobService solverJobs;

    private String session;

    /** Ids drawn by the application (ADR 0050), captured when the fixture is created. */
    private String aliceId;

    private String typologieUn;
    private String typologieDeux;

    /** Database-generated: the créneau ids are only known once inserted. */
    private final List<Long> creneauxCrees = new ArrayList<>();

    @BeforeEach
    void seedReferential() {
        RestAssured.requestSpecification = null;
        removeFixture();
        typologieUn = referenceData
                .createTypologie(new TypologieItem(null, "DEC-T1", "Jeux de plateau", false, null, null, null))
                .id();
        typologieDeux = referenceData
                .createTypologie(new TypologieItem(null, "DEC-T2", "Jeux d'ambiance", false, null, null, null))
                .id();
        creneauxCrees.add(referenceData
                .createCreneau(new Creneau(null, 1, JOUR_UN, LocalTime.of(10, 0), LocalTime.of(12, 0)))
                .getId());
        creneauxCrees.add(referenceData
                .createCreneau(new Creneau(null, 2, JOUR_DEUX, LocalTime.of(10, 0), LocalTime.of(12, 0)))
                .getId());

        Animateur alice = new Animateur(null, "Alice", "Martin", LocalDate.of(1990, 1, 1), false);
        alice.setEmail(EMAIL_ALICE);
        aliceId = referenceData.createAnimateur(alice).getId();

        mailbox.clear();
        session = EspaceSessions.open(mailbox, aliceToken(), EMAIL_ALICE);
        RestAssured.requestSpecification =
                new RequestSpecBuilder().addCookie("planning-espace", session).build();
        closeWindow();
    }

    @AfterEach
    void cleanUp() {
        RestAssured.requestSpecification = null;
        closeWindow();
        removeFixture();
    }

    @Test
    void outsideTheWindowADeclarationIsRefusedAndNothingIsStored() {
        // Nobody ever opened the window: it is closed, unlike the foire au
        // planning, which is open until somebody closes it.
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/espace-animateur/" + aliceToken() + "/disponibilites")
                .then()
                .statusCode(200)
                .body("collecteOuverte", is(false))
                // Contains, not equals: the suite shares one database, so the
                // event days are whatever every fixture of the run left there.
                .body("joursEvenement", hasItems("2026-07-10", "2026-07-11"));

        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body("{\"joursIndisponibles\":[\"2026-07-10\"],\"souhaits\":[\"" + typologieUn + "\"]}")
                .when()
                .post("/api/espace-animateur/" + aliceToken() + "/disponibilites")
                .then()
                .statusCode(400);

        assertThat(storedDeclarations()).isEmpty();
    }

    @Test
    void aDayOutsideTheCollectionRangeIsRefusedToo() {
        // The window is open as a switch but bounded to days already past: a
        // date range that does not cover today collects nothing.
        openWindow(LocalDate.now().minusDays(10), LocalDate.now().minusDays(5), false);

        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body("{\"joursIndisponibles\":[],\"souhaits\":[]}")
                .when()
                .post("/api/espace-animateur/" + aliceToken() + "/disponibilites")
                .then()
                .statusCode(400);
    }

    /** The espace offers the declaration and covoiturage pages only while the collection is open. */
    @Test
    void theEspaceViewSaysWhenTheCollectionIsOpen() {
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/espace-animateur/" + aliceToken())
                .then()
                .statusCode(200)
                .body("collecteOuverte", is(false));
        openWindow(null, null, false);

        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/espace-animateur/" + aliceToken())
                .then()
                .statusCode(200)
                .body("collecteOuverte", is(true));
    }

    @Test
    void aDeclarationStaysPendingAndLeavesTheReferentialUntouched() {
        openWindow(null, null, false);

        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body("{\"joursIndisponibles\":[\"2026-07-10\"],\"souhaits\":[\"" + typologieUn + "\"],"
                        + "\"commentaire\":\"je pars dimanche midi\"}")
                .when()
                .post("/api/espace-animateur/" + aliceToken() + "/disponibilites")
                .then()
                .statusCode(200)
                .body("enAttente.statut", equalTo("EN_ATTENTE"))
                .body("enAttente.joursIndisponibles", hasSize(1))
                .body("enAttente.souhaitsLabels[0]", equalTo("Jeux de plateau"));

        // The whole point: the fiche has not moved.
        Animateur alice = alice();
        assertThat(alice.getJoursIndisponibles()).isEmpty();
        assertThat(alice.getSouhaits()).isEmpty();

        // The admin was told, and the mail names no day.
        assertThat(mailsToAdmin())
                .anySatisfy(mail -> assertThat(mail.getSubject()).contains("Déclaration de disponibilités"));
    }

    @Test
    void aResubmissionReplacesThePendingOne() {
        openWindow(null, null, false);

        String premiereId = declarer("[\"2026-07-10\"]", souhaits(typologieUn));
        String secondeId = declarer("[\"2026-07-11\"]", souhaits(typologieDeux));

        assertThat(secondeId).isNotEqualTo(premiereId);
        // One row, not two: the admin never arbitrates two contradictory
        // versions of the same person.
        assertThat(storedDeclarations()).hasSize(1);
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/disponibilites")
                .then()
                .statusCode(200)
                .body("find { it.animateurId == '" + aliceId + "' }.id", equalTo(secondeId))
                .body("find { it.animateurId == '" + aliceId + "' }.joursIndisponibles[0]", equalTo("2026-07-11"));

        // And a single notification: five corrections in a row are one item on
        // the desk, so they are one mail.
        assertThat(mailsToAdmin()).hasSize(1);
    }

    @Test
    void applyingWritesTheFicheAndMarksTheDataStale() {
        openWindow(null, null, false);
        String id = declarer("[\"2026-07-10\",\"2026-07-11\"]", souhaits(typologieUn, typologieDeux));
        Instant avantApplication = changeTracker.lastModifiedAt();

        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .when()
                .post("/api/disponibilites/" + id + "/application")
                .then()
                .statusCode(200)
                .body("statut", equalTo("APPLIQUEE"));

        Animateur alice = alice();
        assertThat(alice.getJoursIndisponibles()).containsExactlyInAnyOrder(JOUR_UN, JOUR_DEUX);
        assertThat(alice.getSouhaits()).containsExactlyInAnyOrder(typologieUn, typologieDeux);

        // Applied through the façade like the screen does, so the marker the
        // staleness indicator reads really moved…
        assertThat(changeTracker.lastModifiedAt()).isAfter(avantApplication);
        // …and the history says which fields: the bare write left « champs » empty.
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/historique")
                .then()
                .statusCode(200)
                .body(
                        "find { it.action == 'DECLARATION_APPLIQUEE' && it.entiteId == '" + id + "' }.champs",
                        hasItems("joursIndisponibles", "souhaits"));

        // A decided declaration cannot be decided twice.
        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body("{}")
                .when()
                .post("/api/disponibilites/" + id + "/refus")
                .then()
                .statusCode(400);
    }

    @Test
    void aRefusalLeavesTheReferentialAloneAndOpensTheWayToACorrection() {
        openWindow(null, null, false);
        String id = declarer("[\"2026-07-10\"]", "[]");

        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body("{\"commentaire\":\"le 10 est le jour du montage\"}")
                .when()
                .post("/api/disponibilites/" + id + "/refus")
                .then()
                .statusCode(200)
                .body("statut", equalTo("REFUSEE"))
                .body("commentaireAdmin", equalTo("le 10 est le jour du montage"));

        assertThat(alice().getJoursIndisponibles()).isEmpty();

        // The refusal is visible in the espace, and a corrected version goes
        // through: the refused one moved to the history.
        String corrigee = declarer("[\"2026-07-11\"]", "[]");
        assertThat(corrigee).isNotEqualTo(id);
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/espace-animateur/" + aliceToken() + "/disponibilites")
                .then()
                .statusCode(200)
                .body("enAttente.id", equalTo(corrigee))
                .body("historique[0].commentaireAdmin", equalTo("le 10 est le jour du montage"));
    }

    @Test
    void aDayForeignToTheEventAndAnUnknownGameCategoryAreRefused() {
        openWindow(null, null, false);

        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body("{\"joursIndisponibles\":[\"2030-01-01\"],\"souhaits\":[]}")
                .when()
                .post("/api/espace-animateur/" + aliceToken() + "/disponibilites")
                .then()
                .statusCode(400);

        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body("{\"joursIndisponibles\":[],\"souhaits\":[\"DEC-INCONNUE\"]}")
                .when()
                .post("/api/espace-animateur/" + aliceToken() + "/disponibilites")
                .then()
                .statusCode(400);

        assertThat(storedDeclarations()).isEmpty();
    }

    @Test
    void lOuvertureNInviteQueSiOnLuiDemande() {
        openWindow(null, null, false);
        assertThat(mailsTo("dec-alice@example.org")).isEmpty();

        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body("{\"collecteOuverte\":true,\"prevenirAnimateurs\":true}")
                .when()
                .put("/api/disponibilites/configuration")
                .then()
                .statusCode(200)
                .body("collecteOuverte", is(true))
                // At least Alice: the shared referential may also hold
                // animateurs seeded by another class, and they are invited too.
                .body("invitation.envoyes", greaterThanOrEqualTo(1));

        assertThat(mailsTo("dec-alice@example.org"))
                .anySatisfy(mail ->
                        assertThat(mail.getText()).contains("/animateur/").contains("/disponibilites"));
    }

    @Test
    void sendLinksIsRefusedWhileTheWindowIsClosed() {
        mailbox.clear();
        postLinks("NOT_YET_INVITED").then().statusCode(409);
        assertThat(mailsTo(EMAIL_ALICE)).isEmpty();
    }

    @Test
    void sendLinksSkipsWhoWasAlreadyInvited() {
        openWindow(null, null, false);

        postLinks("NOT_YET_INVITED").then().statusCode(200).body("envoyes", greaterThanOrEqualTo(1));
        assertThat(mailsTo(EMAIL_ALICE)).hasSize(1);

        // Second press: Alice, reached by the first, is not written to again.
        postLinks("NOT_YET_INVITED").then().statusCode(200);
        assertThat(mailsTo(EMAIL_ALICE)).hasSize(1);
    }

    @Test
    void sendLinksToTheUndeclaredWritesToInvitedAndUninvitedAlikeUntilTheyDeclare() {
        openWindow(null, null, true);
        mailbox.clear();

        // Invited at the opening, nothing declared yet: still a recipient.
        postLinks("NOT_YET_DECLARED").then().statusCode(200);
        assertThat(mailsTo(EMAIL_ALICE)).hasSize(1);

        declarer("[\"2026-07-10\"]", souhaits(typologieUn));
        mailbox.clear();
        postLinks("NOT_YET_DECLARED").then().statusCode(200);
        assertThat(mailsTo(EMAIL_ALICE)).isEmpty();
    }

    @Test
    void sendLinksIsRefusedFromAnInactiveEdition() {
        EditionService editions = Arc.container().instance(EditionService.class).get();
        String inactive = editions.create(new Edition(null, "Liens inactive", false, null))
                .getId();
        try {
            given().header("X-Edition-Id", inactive)
                    .contentType(ContentType.JSON)
                    .body("{}")
                    .when()
                    .post("/api/disponibilites/invitations")
                    .then()
                    .statusCode(409);
        } finally {
            editions.delete(inactive);
        }
    }

    private io.restassured.response.Response postLinks(String recipients) {
        return given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body("{\"destinataires\":\"" + recipients + "\"}")
                .when()
                .post("/api/disponibilites/invitations");
    }

    @Test
    void aConcurrentRefusalStillNeverWritesTheFiche() {
        openWindow(null, null, false);
        String id = declarer("[\"2026-07-10\"]", souhaits(typologieUn));

        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body("{\"commentaire\":\"pas ce jour-là\"}")
                .when()
                .post("/api/disponibilites/" + id + "/refus")
                .then()
                .statusCode(200);

        // An admin applying the very declaration another just refused: the
        // decision is claimed before the fiche is written, so this is a plain
        // refusal — not a write followed by « déjà traitée ».
        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .when()
                .post("/api/disponibilites/" + id + "/application")
                .then()
                .statusCode(400);

        assertThat(alice().getJoursIndisponibles())
                .as("a refused declaration must never have touched the fiche")
                .isEmpty();
        assertThat(alice().getSouhaits()).isEmpty();
    }

    /** A solve holds the edition: the application is refused before the decision is claimed, not halfway. */
    @Test
    void applyingWhileASolveRunsIsRefusedAndTheDeclarationStaysPending() {
        openWindow(null, null, false);
        String id = declarer("[\"2026-07-10\"]", souhaits(typologieUn));
        Creneau creneau = new Creneau(9811L, 1, JOUR_UN, LocalTime.of(14, 0), LocalTime.of(16, 0));
        Stand stand = new Stand("DEC-S1", "Stand DEC-S1", Set.of(), 1, 1, false);
        Animateur occupant = new Animateur("DEC-SOLVE", "Prenom", "Nom", LocalDate.of(1990, 1, 1), false);
        PosteAffectation poste = new PosteAffectation("DEC-P1", stand, creneau);
        poste.setAnimateur(occupant);
        PlanningEvenement probleme = new PlanningEvenement(JOUR_UN, List.of(occupant), List.of(poste));
        String jobId = null;
        try {
            persistence.persist(probleme);
            waitForFreeSolver();
            jobId = solverJobs.submitSolve(probleme, 60L).getId();

            given().header("X-Edition-Id", "E1")
                    .contentType(ContentType.JSON)
                    .when()
                    .post("/api/disponibilites/" + id + "/application")
                    .then()
                    .statusCode(409)
                    .body("id", equalTo(jobId));

            given().header("X-Edition-Id", "E1")
                    .when()
                    .get("/api/disponibilites")
                    .then()
                    .statusCode(200)
                    .body("find { it.id == '" + id + "' }.statut", equalTo("EN_ATTENTE"));
            assertThat(alice().getJoursIndisponibles()).isEmpty();
        } finally {
            if (jobId != null) {
                solverJobs.cancel(jobId);
            }
            waitForFreeSolver();
            persistence.persist(new PlanningEvenement(JOUR_UN, List.of(), List.of()));
            referenceData.deleteStand("DEC-S1");
            referenceData.deleteAnimateur("DEC-SOLVE");
            referenceData.deleteCreneaux(List.of(9811L));
        }
    }

    private void waitForFreeSolver() {
        await().atMost(Duration.ofSeconds(120))
                .pollInterval(Duration.ofMillis(500))
                .until(() -> solverJobs.findActive().isEmpty());
    }

    @Test
    void twoSimultaneousSubmissionsLeaveASingleProposal() throws Exception {
        openWindow(null, null, false);
        String corps = "{\"joursIndisponibles\":[\"2026-07-10\"],\"souhaits\":[]}";
        String url = "/api/espace-animateur/" + aliceToken() + "/disponibilites";

        // Two tabs, or one retried request: the espace's own « envoi en cours »
        // guard is per component and stops neither. The pair used to break the
        // partial unique index and answer 500, right where the feature promises
        // that resending corrects.
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<Integer>> envois = pool.invokeAll(List.of(
                    () -> given().header("X-Edition-Id", "E1")
                            .contentType(ContentType.JSON)
                            .body(corps)
                            .when()
                            .post(url)
                            .then()
                            .extract()
                            .statusCode(),
                    () -> given().header("X-Edition-Id", "E1")
                            .contentType(ContentType.JSON)
                            .body(corps)
                            .when()
                            .post(url)
                            .then()
                            .extract()
                            .statusCode()));
            for (Future<Integer> envoi : envois) {
                assertThat(envoi.get()).as("neither submission may fail").isEqualTo(200);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(storedDeclarations()).hasSize(1);
    }

    /* -------------------------------- Helpers -------------------------------- */

    private String declarer(String jours, String souhaits) {
        return given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body("{\"joursIndisponibles\":" + jours + ",\"souhaits\":" + souhaits + "}")
                .when()
                .post("/api/espace-animateur/" + aliceToken() + "/disponibilites")
                .then()
                .statusCode(200)
                .extract()
                .path("enAttente.id");
    }

    /** A JSON array of typologie ids, as the espace sends its wishes. */
    private static String souhaits(String... typologieIds) {
        return "[\"" + String.join("\",\"", typologieIds) + "\"]";
    }

    private void openWindow(LocalDate debut, LocalDate fin, boolean prevenir) {
        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body("{\"collecteOuverte\":true"
                        + (debut == null ? "" : ",\"debut\":\"" + debut + "\"")
                        + (fin == null ? "" : ",\"fin\":\"" + fin + "\"")
                        + ",\"prevenirAnimateurs\":" + prevenir + "}")
                .when()
                .put("/api/disponibilites/configuration")
                .then()
                .statusCode(200);
        mailbox.clear();
    }

    private static void closeWindow() {
        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body("{\"collecteOuverte\":false}")
                .when()
                .put("/api/disponibilites/configuration")
                .then()
                .statusCode(200);
    }

    /** Only Alice's rows: the suite shares one database with every other class. */
    private List<String> storedDeclarations() {
        return given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/disponibilites")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath()
                .getList("findAll { it.animateurId == '" + aliceId + "' }.id", String.class);
    }

    private List<Mail> mailsToAdmin() {
        return mailbox.getMailsSentTo("admin@example.org");
    }

    private List<Mail> mailsTo(String address) {
        return mailbox.getMailsSentTo(address);
    }

    private Animateur alice() {
        return referenceData.listAnimateurs().stream()
                .filter(candidat -> candidat.getId().equals(aliceId))
                .findFirst()
                .orElseThrow();
    }

    private String aliceToken() {
        return alice().getAccessToken();
    }

    /**
     * Leaves the shared database as it was found. The ids are drawn by the
     * application, so the fixture is found by what the test chose: Alice's
     * address and the typologies' {@code DEC-} codes — which also sweeps what
     * an interrupted earlier run left behind.
     */
    private void removeFixture() {
        referenceData.listAnimateurs().stream()
                .filter(candidat -> EMAIL_ALICE.equals(candidat.getEmail()))
                .map(Animateur::getId)
                .forEach(referenceData::deleteAnimateur);
        creneauxCrees.forEach(referenceData::deleteCreneau);
        creneauxCrees.clear();
        referenceData.listTypologies().stream()
                .filter(typologie ->
                        typologie.code() != null && typologie.code().startsWith("DEC-"))
                .map(TypologieItem::id)
                .forEach(referenceData::deleteTypologie);
    }
}
