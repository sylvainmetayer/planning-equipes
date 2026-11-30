package dev.sylvain.planning.api;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.NiveauCompetence;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.service.message.MessageEquipeService;
import dev.sylvain.planning.service.publication.MailService;
import dev.sylvain.planning.service.publication.PublicationPlanifieeJob;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import dev.sylvain.planning.service.referentiel.TypologieItem;
import dev.sylvain.planning.service.solve.PlanningPersistenceService;
import io.quarkus.arc.ClientProxy;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusMock;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The organisation's messages to the team: the scopes and their counts, the
 * confirmation of the count, one send per key, the report, what is written
 * down — and what is not — and the words kept on top of the espace.
 */
@QuarkusTest
class MessageEquipeTest {

    private static final LocalDate JOUR_UN = LocalDate.of(2026, 7, 11);
    private static final LocalDate JOUR_DEUX = LocalDate.of(2026, 7, 12);
    private static final String SECRET = "Apportez une piece d'identite — secret-du-message-42";
    private static final String EMAIL_A = "msg-alice@example.org";
    private static final String EMAIL_B = "msg-bruno@example.org";
    private static final String EMAIL_D = "msg-dora@example.org";

    @Inject
    PlanningPersistenceService persistence;

    @Inject
    ReferenceDataService referenceData;

    @Inject
    MockMailbox mailbox;

    @Inject
    DataSource dataSource;

    @Inject
    PublicationPlanifieeJob job;

    @Inject
    MessageEquipeService messages;

    @Inject
    MailService mailService;

    private String typologie;

    @BeforeEach
    void seed() {
        mailbox.clear();
        sql("DELETE FROM message_equipe");
        sql("DELETE FROM journal_action WHERE action = 'MESSAGE_EQUIPE_ENVOYE'");
        sql("DELETE FROM envoi_mail WHERE type = 'message-equipe'");
        sql("DELETE FROM version_plan");
        persistence.clearDatabase();
        dropTypologie();
        typologie = referenceData
                .createTypologie(new TypologieItem(null, "MSG-T", "Jeux de cartes", false, null, null, null))
                .id();
        Animateur alice = animateur("MSG-A", "Alice", "Martin");
        Animateur bruno = animateur("MSG-B", "Bruno", "Petit");
        Animateur chloe = animateur("MSG-C", "Chloé", "Durand");
        Animateur dora = animateur("MSG-D", "Dora", "Roux");
        Stand s1 = new Stand("MSG-S1", "Stand msg un", Set.of(), 1, 2, false);
        Stand s2 = new Stand("MSG-S2", "Stand msg deux", Set.of(), 1, 1, false);
        Creneau jourUn = new Creneau(9421L, 1, JOUR_UN, LocalTime.of(10, 0), LocalTime.of(12, 0));
        Creneau jourDeux = new Creneau(9422L, 2, JOUR_DEUX, LocalTime.of(10, 0), LocalTime.of(12, 0));
        PosteAffectation p1 = new PosteAffectation("MSG-P1", s1, jourUn);
        p1.setAnimateur(alice);
        PosteAffectation p2 = new PosteAffectation("MSG-P2", s2, jourUn);
        p2.setAnimateur(bruno);
        PosteAffectation p3 = new PosteAffectation("MSG-P3", s1, jourDeux);
        p3.setAnimateur(chloe);
        persistence.persist(new PlanningEvenement(JOUR_UN, List.of(alice, bruno, chloe, dora), List.of(p1, p2, p3)));
        withEmail("MSG-A", EMAIL_A, true);
        withEmail("MSG-B", EMAIL_B, true);
        withEmail("MSG-D", EMAIL_D, false);
        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body(Map.of())
                .post("/api/planning/publication")
                .then()
                .statusCode(200);
        mailbox.clear();
    }

    @AfterEach
    void cleanUp() {
        given().when().put("/api/editions/E1/active");
        sql("DELETE FROM message_equipe");
        sql("DELETE FROM version_plan");
        persistence.clearDatabase();
        dropTypologie();
    }

    private void dropTypologie() {
        referenceData.listTypologies().stream()
                .filter(item -> "MSG-T".equals(item.code()))
                .forEach(item -> referenceData.deleteTypologie(item.id()));
    }

    /* -------------------------------- Scopes ------------------------------- */

    @Test
    void thePreviewCountsEachScopeExactly() {
        assertThat(apercu("TOUS", null).getInt("nombre")).isEqualTo(4);
        assertThat(apercu("TOUS", null).getInt("sansEmail")).isEqualTo(1);
        assertThat(apercu("JOUR", JOUR_UN.toString()).getList("destinataires.animateurId"))
                .containsExactly("MSG-A", "MSG-B");
        assertThat(apercu("JOUR", JOUR_DEUX.toString()).getList("destinataires.animateurId"))
                .containsExactly("MSG-C");
        assertThat(apercu("STAND", "MSG-S1").getList("destinataires.animateurId"))
                .containsExactly("MSG-A", "MSG-C");
        assertThat(apercu("CATEGORIE", typologie).getList("destinataires.animateurId"))
                .containsExactly("MSG-A", "MSG-B");
        // Nobody confirmed yet: everybody holding a seat is silent, and Dora, with none, is not.
        assertThat(apercu("SILENCIEUX", null).getList("destinataires.animateurId"))
                .containsExactly("MSG-A", "MSG-B", "MSG-C");
    }

    @Test
    void aPersonWhoConfirmedIsNoLongerSilent() {
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/planning/publication/etat")
                .then()
                .statusCode(200);
        sql("INSERT INTO confirmation_planning (edition_id, animateur_id, statut, confirme_le) "
                + "VALUES ('E1', 'MSG-A', 'CONFIRME', now())");

        assertThat(apercu("SILENCIEUX", null).getList("destinataires.animateurId"))
                .containsExactly("MSG-B", "MSG-C");
    }

    @Test
    void anUnknownStandOrADayWithNobodyIsRefusedAtZero() {
        given().header("X-Edition-Id", "E1")
                .queryParam("perimetre", "STAND")
                .queryParam("valeur", "MSG-INCONNU")
                .get("/api/messages-equipe/destinataires")
                .then()
                .statusCode(400);
        sendMessage("JOUR", "2030-01-01", 0, UUID.randomUUID().toString(), null, 400);
        assertThat(mailbox.getTotalMessagesSent()).isZero();
    }

    /* --------------------------------- Send -------------------------------- */

    @Test
    void theMessageLeavesToTheScopeAndTheReportCountsWhoWasNotReached() {
        JsonPath rapport = sendMessage("STAND", "MSG-S1", 2, UUID.randomUUID().toString(), null, 200);

        assertThat(rapport.getInt("destinataires")).isEqualTo(2);
        assertThat(rapport.getInt("envoyes")).isEqualTo(1);
        assertThat(rapport.getList("sansEmail.animateurId")).containsExactly("MSG-C");
        assertThat(rapport.getList("echecs")).isEmpty();
        assertThat(mailbox.getMailsSentTo(EMAIL_A)).hasSize(1);
        assertThat(mailbox.getMailsSentTo(EMAIL_A).get(0).getText()).contains(SECRET);
        // Escaped in the HTML part, as typed in the text part.
        assertThat(mailbox.getMailsSentTo(EMAIL_A).get(0).getHtml()).contains("&lt;b&gt;");
        assertThat(mailbox.getTotalMessagesSent()).isEqualTo(1);
    }

    @Test
    void aMessageBiggerThanTheCeilingOfOneSendIsRefused() {
        // The test profile caps one send at 3 people: all four are too many.
        sendMessage("TOUS", null, 4, UUID.randomUUID().toString(), null, 400);
        assertThat(mailbox.getTotalMessagesSent()).isZero();
        assertThat(count("SELECT count(*) FROM message_equipe")).isZero();
    }

    @Test
    void theSendRefusesAnotherCountThanTheOneConfirmed() {
        // The preview said 2 for the day; somebody joined it since.
        sendMessage("JOUR", JOUR_UN.toString(), 1, UUID.randomUUID().toString(), null, 409);
        assertThat(mailbox.getTotalMessagesSent()).isZero();
    }

    @Test
    void aDoubleClickDoesNotSendTwice() {
        String cle = UUID.randomUUID().toString();
        sendMessage("STAND", "MSG-S1", 2, cle, null, 200);
        mailbox.clear();

        sendMessage("STAND", "MSG-S1", 2, cle, null, 409);

        assertThat(mailbox.getTotalMessagesSent()).isZero();
        assertThat(count("SELECT count(*) FROM message_equipe")).isEqualTo(1);
    }

    @Test
    void anInactiveEditionRefusesToSend() {
        given().when().delete("/api/editions/E1/active").then().statusCode(204);

        Map<String, Object> corps = demande("TOUS", null, 4, UUID.randomUUID().toString(), null);
        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body(corps)
                .post("/api/messages-equipe")
                .then()
                .statusCode(409)
                .body("code", containsString("EDITION_INACTIVE"));
        assertThat(mailbox.getTotalMessagesSent()).isZero();
    }

    @Test
    void aFailedMailIsReportedByPersonWithoutStoppingTheOthers() {
        QuarkusMock.installMockForType(new FailingFor("MSG-A", ClientProxy.unwrap(mailService)), MailService.class);

        JsonPath rapport =
                sendMessage("JOUR", JOUR_UN.toString(), 2, UUID.randomUUID().toString(), null, 200);

        assertThat(rapport.getInt("envoyes")).isEqualTo(1);
        assertThat(rapport.getList("echecs.animateurId")).containsExactly("MSG-A");
        assertThat(mailbox.getMailsSentTo(EMAIL_B)).hasSize(1);
        assertThat(count("SELECT echecs FROM message_equipe")).isEqualTo(1);
    }

    /** A MailService whose relay refuses one person. */
    private static final class FailingFor extends MailService {
        private final String animateurId;
        private final MailService real;

        FailingFor(String animateurId, MailService real) {
            super(null, null, null, null, null);
            this.animateurId = animateurId;
            this.real = real;
        }

        @Override
        public void sendTeamMessage(
                String id, String email, String prenom, String objet, String texte, String lienEspace) {
            if (animateurId.equals(id)) {
                throw new IllegalStateException("SMTP refuses " + email);
            }
            real.sendTeamMessage(id, email, prenom, objet, texte, lienEspace);
        }
    }

    /* ------------------------ What is written down ------------------------- */

    @Test
    void theTextIsWrittenNowhereButTheMail() {
        sendMessage("STAND", "MSG-S1", 2, UUID.randomUUID().toString(), null, 200);

        // Not in the history (scope and count only), not in the journal of sends, not in envoi_mail.
        assertThat(count("SELECT count(*) FROM journal_action WHERE champs::text LIKE '%secret-du-message%'"))
                .isZero();
        assertThat(count("SELECT count(*) FROM journal_action WHERE action = 'MESSAGE_EQUIPE_ENVOYE'"))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM message_equipe WHERE mot_texte IS NOT NULL"))
                .isZero();
        assertThat(count("SELECT count(*) FROM envoi_mail WHERE type = 'message-equipe'"))
                .isEqualTo(1);
        JsonPath journal = given().header("X-Edition-Id", "E1")
                .get("/api/messages-equipe")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath();
        assertThat(journal.getString("[0].perimetre")).isEqualTo("STAND");
        assertThat(journal.getInt("[0].envoyes")).isEqualTo(1);
        assertThat(journal.getInt("[0].sansEmail")).isEqualTo(1);
        assertThat(journal.prettify()).doesNotContain("secret-du-message");
    }

    /* ---------------------- The word of the organisation ------------------- */

    @Test
    void theWordStaysOnTopOfTheEspaceUntilItsDateThenGoesWithItsText() {
        sendMessage(
                "STAND",
                "MSG-S1",
                2,
                UUID.randomUUID().toString(),
                LocalDate.now().plusDays(7),
                200);
        String session = EspaceSessions.open(mailbox, tokenOf("MSG-A"), EMAIL_A);

        espace(session, "MSG-A").body("motOrganisation.objet", equalTo("Rappel important"));
        espace(session, "MSG-A").body("motOrganisation.texte", containsString("secret-du-message"));
        assertThat(count("SELECT count(*) FROM message_equipe WHERE mot_texte IS NOT NULL"))
                .isEqualTo(1);

        // Its last day passed: no longer shown, and the sweep empties what it said.
        sql("UPDATE message_equipe SET mot_jusqu_au = current_date - 1");
        espace(session, "MSG-A").body("motOrganisation", nullValue());
        job.run(Instant.now());
        assertThat(count("SELECT count(*) FROM message_equipe WHERE mot_texte IS NOT NULL"))
                .isZero();
        assertThat(count("SELECT count(*) FROM message_equipe")).isEqualTo(1);
    }

    @Test
    void withoutADateNothingIsShownInTheEspace() {
        sendMessage("STAND", "MSG-S1", 2, UUID.randomUUID().toString(), null, 200);
        String session = EspaceSessions.open(mailbox, tokenOf("MSG-A"), EMAIL_A);

        espace(session, "MSG-A").body("motOrganisation", nullValue());
    }

    @Test
    void theWordIsEscapedByTheScreenNotRewrittenByTheServer() {
        // The server keeps what was typed; the client renders text. Markup is just characters.
        sendMessage(
                "STAND",
                "MSG-S1",
                2,
                UUID.randomUUID().toString(),
                LocalDate.now().plusDays(1),
                200);
        String session = EspaceSessions.open(mailbox, tokenOf("MSG-A"), EMAIL_A);

        espace(session, "MSG-A").body("motOrganisation.texte", containsString("<b>gras</b>"));
    }

    @Test
    void aWordIsShownToItsRecipientsOnlyAndALaterMessageToFewDoesNotHideTheEarlierOne() {
        LocalDate fin = LocalDate.now().plusDays(7);
        // The first day: Alice and Bruno. Then, later, the first stand: Alice and Chloé.
        sendMessage("JOUR", JOUR_UN.toString(), 2, UUID.randomUUID().toString(), fin, 200);
        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body(demande("STAND", "MSG-S1", 2, UUID.randomUUID().toString(), fin, "Stand un seulement"))
                .post("/api/messages-equipe")
                .then()
                .statusCode(200);

        String alice = EspaceSessions.open(mailbox, tokenOf("MSG-A"), EMAIL_A);
        String bruno = EspaceSessions.open(mailbox, tokenOf("MSG-B"), EMAIL_B);
        String dora = EspaceSessions.open(mailbox, tokenOf("MSG-D"), EMAIL_D);
        espace(alice, "MSG-A").body("motOrganisation.objet", equalTo("Stand un seulement"));
        // Bruno is not on the first stand: he keeps the earlier word, which the later one used to hide.
        espace(bruno, "MSG-B").body("motOrganisation.objet", equalTo("Rappel important"));
        // Dora was written to by neither.
        espace(dora, "MSG-D").body("motOrganisation", nullValue());
        // Somebody with no address is still recorded as a recipient: the word is for those who lost the mail.
        assertThat(count("SELECT count(*) FROM message_equipe_destinataire WHERE animateur_id = 'MSG-C'"))
                .isEqualTo(1);
    }

    @Test
    void aWordOfAMessageNotAddressedToSomebodyNeverShowsThere() {
        sendMessage(
                "STAND",
                "MSG-S2",
                1,
                UUID.randomUUID().toString(),
                LocalDate.now().plusDays(3),
                200);
        String alice = EspaceSessions.open(mailbox, tokenOf("MSG-A"), EMAIL_A);
        String bruno = EspaceSessions.open(mailbox, tokenOf("MSG-B"), EMAIL_B);

        espace(alice, "MSG-A").body("motOrganisation", nullValue());
        espace(bruno, "MSG-B").body("motOrganisation.objet", equalTo("Rappel important"));
    }

    @Test
    void aScopeThatTakesNoValueDropsIt() {
        sendMessage("SILENCIEUX", "x".repeat(100), 3, UUID.randomUUID().toString(), null, 200);

        assertThat(count("SELECT count(*) FROM message_equipe WHERE valeur IS NOT NULL"))
                .isZero();
    }

    @Test
    void aValueLongerThanTheColumnIsRefusedAndTheStandValueIsStripped() {
        sendMessage("STAND", "x".repeat(65), 1, UUID.randomUUID().toString(), null, 400);
        assertThat(count("SELECT count(*) FROM message_equipe")).isZero();

        sendMessage("STAND", " MSG-S1 ", 2, UUID.randomUUID().toString(), null, 200);
        assertThat(count("SELECT count(*) FROM message_equipe WHERE valeur = 'MSG-S1'"))
                .isEqualTo(1);
    }

    /* -------------------------------- Helpers ------------------------------ */

    private io.restassured.response.ValidatableResponse espace(String session, String animateurId) {
        return given().header("X-Edition-Id", "E1")
                .cookie("planning-espace", session)
                .get("/api/espace-animateur/" + tokenOf(animateurId))
                .then()
                .statusCode(200);
    }

    private JsonPath apercu(String perimetre, String valeur) {
        var requete = given().header("X-Edition-Id", "E1").queryParam("perimetre", perimetre);
        if (valeur != null) {
            requete = requete.queryParam("valeur", valeur);
        }
        return requete.get("/api/messages-equipe/destinataires")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath();
    }

    private Map<String, Object> demande(
            String perimetre, String valeur, int attendu, String cle, LocalDate afficherJusquau) {
        return demande(perimetre, valeur, attendu, cle, afficherJusquau, "Rappel important");
    }

    private Map<String, Object> demande(
            String perimetre, String valeur, int attendu, String cle, LocalDate afficherJusquau, String objet) {
        Map<String, Object> corps = new HashMap<>();
        corps.put("cle", cle);
        corps.put("perimetre", perimetre);
        corps.put("valeur", valeur);
        corps.put("objet", objet);
        corps.put("texte", SECRET + "\n\n<b>gras</b>");
        corps.put("nombreAttendu", attendu);
        corps.put("afficherJusquau", afficherJusquau == null ? null : afficherJusquau.toString());
        return corps;
    }

    private JsonPath sendMessage(
            String perimetre, String valeur, int attendu, String cle, LocalDate afficherJusquau, int status) {
        return given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body(demande(perimetre, valeur, attendu, cle, afficherJusquau))
                .post("/api/messages-equipe")
                .then()
                .statusCode(status)
                .extract()
                .jsonPath();
    }

    private Animateur animateur(String id, String prenom, String nom) {
        Animateur animateur = new Animateur(id, prenom, nom, LocalDate.of(1990, 1, 1), false);
        if ("MSG-A".equals(id) || "MSG-B".equals(id)) {
            animateur.setCompetences(new HashMap<>(Map.of(typologie, NiveauCompetence.AUTONOME)));
        }
        return animateur;
    }

    private String tokenOf(String animateurId) {
        return referenceData.listAnimateurs().stream()
                .filter(candidat -> candidat.getId().equals(animateurId))
                .findFirst()
                .orElseThrow()
                .getAccessToken();
    }

    private void withEmail(String animateurId, String email, boolean keepCompetences) {
        Animateur animateur = referenceData.listAnimateurs().stream()
                .filter(candidat -> candidat.getId().equals(animateurId))
                .findFirst()
                .orElseThrow();
        animateur.setEmail(email);
        referenceData.updateAnimateur(animateurId, animateur);
    }

    private long count(String sql) {
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement();
                ResultSet rs = statement.executeQuery(sql)) {
            rs.next();
            return rs.getLong(1);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to read " + sql, e);
        }
    }

    private void sql(String sql) {
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement()) {
            statement.executeUpdate(sql);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to run " + sql, e);
        }
    }
}
