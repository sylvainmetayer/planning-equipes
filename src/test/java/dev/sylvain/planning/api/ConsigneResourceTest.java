package dev.sylvain.planning.api;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;

import dev.sylvain.planning.config.DevMode;
import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.ConsigneEdition;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.PrereglageConsigne;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.service.consigne.ConsigneRepository;
import dev.sylvain.planning.service.referentiel.ParametresService;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import dev.sylvain.planning.service.solve.PlanningPersistenceService;
import io.quarkus.arc.ClientProxy;
import io.quarkus.test.junit.QuarkusMock;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.path.json.JsonPath;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A consigne over the API (issue #4): what it refuses, what it writes, what it
 * adds to the grid, and what lifting takes back.
 *
 * <p>The sample scenario is one day (2026-07-08) with two créneaux, 09h-13h
 * and 14h-18h, on two stands — the second one open 14h-16h only, by a dated
 * window. The clock is frozen a week before, since a consigne is only laid on
 * a day to come.</p>
 */
@QuarkusTest
class ConsigneResourceTest {

    private static final String JOUR = "2026-07-08";
    private static final String VEILLE = "2026-07-01";
    private static final String NOM_COPIE = "Copie consignes";

    /** The ids the import gave the two stands of the sample scenario, found by their code (ADR 0050). */
    private String standStrat;

    private String hommeJeu;

    @Inject
    ReferenceDataService referenceData;

    @Inject
    ConsigneRepository consigneRepository;

    @Inject
    PlanningPersistenceService persistence;

    @Inject
    ParametresService parametres;

    /** A server launched with {@code quarkus:dev}, as far as the guard can tell. */
    private static final class DevModeActif extends DevMode {
        @Override
        public boolean isActive() {
            return true;
        }
    }

    @BeforeEach
    void aPersistedPlanOnAFrozenClock() {
        QuarkusMock.installMockForType(new DevModeActif(), DevMode.class);
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body("{\"dateDuJour\":\"" + VEILLE + "\"}")
                .when()
                .put("/api/horloge")
                .then()
                .statusCode(200);
        given().header("X-Edition-Id", "E1")
                .when()
                .post("/api/reference-data/import-scenario?name=scenario.yml")
                .then()
                .statusCode(200);
        standStrat = standIdOfCode("STAND-STRAT");
        hommeJeu = standIdOfCode("HOMME-JEU");
    }

    private static String standIdOfCode(String code) {
        String id = given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/stands")
                .then()
                .statusCode(200)
                .extract()
                .path("find { it.code == '" + code + "' }.id");
        assertThat(id).as("stand of code %s", code).isNotNull();
        return id;
    }

    private static String defaultEditionId() {
        return given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/editions")
                .then()
                .statusCode(200)
                .extract()
                .path("find { it.active == true }.id");
    }

    /** By name, since the duplicate's id is drawn: gone whether its test reached its own cleanup or not. */
    private static void dropTheDuplicate() {
        List<String> ids = given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/editions")
                .then()
                .statusCode(200)
                .extract()
                .path("findAll { it.nom == '" + NOM_COPIE + "' }.id");
        ids.forEach(id -> given().header("X-Edition-Id", "E1").when().delete("/api/editions/" + id));
    }

    @AfterEach
    void handTheClockBack() {
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body("{\"dateDuJour\":null}")
                .when()
                .put("/api/horloge")
                .then()
                .statusCode(200);
        given().header("X-Edition-Id", "E1")
                .when()
                .post("/api/planning/reset")
                .then()
                .statusCode(200);
        dropTheDuplicate();
    }

    private static Map<String, Object> demande(List<Map<String, Object>> ouvertures) {
        Map<String, Object> corps = new HashMap<>();
        corps.put("dates", List.of(JOUR));
        corps.put("fermetureDebut", "12:00");
        corps.put("fermetureFin", "16:00");
        corps.put("motif", "Arrêté préfectoral canicule");
        corps.put("fenetres", List.of(Map.of("debut", "18:00", "fin", "20:00")));
        corps.put("ouvertures", ouvertures);
        return corps;
    }

    private static Map<String, Object> ouverture(String standId) {
        Map<String, Object> ouverture = new HashMap<>();
        ouverture.put("standId", standId);
        ouverture.put("debut", "18:00");
        ouverture.put("fin", "20:00");
        return ouverture;
    }

    private static JsonPath creneaux() {
        return given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/creneaux")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath();
    }

    @Test
    void aStaleConsigneWriteIsRefusedAndTheFreshStampGoesThrough() {
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(demande(List.of(ouverture(standStrat))))
                .when()
                .post("/api/consignes")
                .then()
                .statusCode(200);
        String modifieLe = given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/consignes")
                .then()
                .statusCode(200)
                .extract()
                .path("consignes[0].modifieLe");
        // Other hours: laying them down creates a créneau before the stale row is met.
        Map<String, Object> autreOuverture = ouverture(standStrat);
        autreOuverture.put("debut", "20:00");
        autreOuverture.put("fin", "22:00");
        Map<String, Object> corps = demande(List.of(autreOuverture));
        corps.put("fenetres", List.of(Map.of("debut", "20:00", "fin", "22:00")));

        corps.put("modifieLe", Map.of(JOUR, "2020-01-01T00:00:00Z"));
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(corps)
                .when()
                .post("/api/consignes")
                .then()
                .statusCode(409)
                .body("code", equalTo(StaleWriteError.STALE_WRITE_CODE))
                .body("message", containsString("par une autre session"))
                .body("modifieLe", notNullValue());
        // The refusal rolled the whole laying down back: the créneau it had created is gone, the consigne unchanged.
        assertThat(creneaux().getList("id")).hasSize(3);
        assertThat(given().header("X-Edition-Id", "E1")
                        .when()
                        .get("/api/consignes")
                        .then()
                        .statusCode(200)
                        .extract()
                        .<String>path("consignes[0].fenetres[0].debut"))
                .startsWith("18:00");

        corps.put("modifieLe", Map.of("2026-07-09", modifieLe));
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(corps)
                .when()
                .post("/api/consignes")
                .then()
                .statusCode(400);
        corps.put("modifieLe", Map.of(JOUR, "pas un horodatage"));
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(corps)
                .when()
                .post("/api/consignes")
                .then()
                .statusCode(400);

        corps.put("modifieLe", Map.of(JOUR, modifieLe));
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(corps)
                .when()
                .post("/api/consignes")
                .then()
                .statusCode(200);
    }

    @Test
    void aStalePresetWriteIsRefusedAndTheFreshStampGoesThrough() {
        Map<String, Object> corps = new HashMap<>(
                Map.of("nom", "Plan stale", "fermetureDebut", "12:00", "fermetureFin", "16:00", "motif", "Arrêté"));
        JsonPath cree = given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(corps)
                .when()
                .post("/api/consignes/prereglages")
                .then()
                .statusCode(200)
                .body("modifieLe", notNullValue())
                .extract()
                .jsonPath();
        String id = cree.getString("id");
        try {
            corps.put("modifieLe", "2020-01-01T00:00:00Z");
            given().header("X-Edition-Id", "E1")
                    .contentType("application/json")
                    .body(corps)
                    .when()
                    .put("/api/consignes/prereglages/" + id)
                    .then()
                    .statusCode(409)
                    .body("code", equalTo(StaleWriteError.STALE_WRITE_CODE))
                    .body("modifieLe", notNullValue());

            corps.put("modifieLe", cree.getString("modifieLe"));
            given().header("X-Edition-Id", "E1")
                    .contentType("application/json")
                    .body(corps)
                    .when()
                    .put("/api/consignes/prereglages/" + id)
                    .then()
                    .statusCode(200);
        } finally {
            given().header("X-Edition-Id", "E1").when().delete("/api/consignes/prereglages/" + id);
        }
    }

    @Test
    void thePreselectionSaysWhatTheBandTakesFromEachStand() {
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(Map.of("date", JOUR, "fermetureDebut", "12:00", "fermetureFin", "16:00"))
                .when()
                .post("/api/consignes/preselection")
                .then()
                .statusCode(200)
                .body("creneauxDuJour", is(2))
                .body("stands", hasSize(2))
                // Homme-jeu first by name: its whole 14h-16h dated window is in the band.
                .body("stands[0].standId", equalTo(hommeJeu))
                .body("stands[0].minutesPerdues", is(120))
                .body("stands[0].exceptionDatee", is(true))
                .body("stands[0].preCoche", is(false))
                // 12h-13h on the morning créneau, 14h-16h on the afternoon one.
                .body("stands[1].minutesPerdues", is(180))
                .body("stands[1].effectifHerite", is(1))
                .body("stands[1].preCoche", is(true))
                .body("stands[1].exceptionDatee", is(false));
    }

    @Test
    void thePreviewCountsSeatsBeforeAndAfterWithoutWriting() {
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(demande(List.of(ouverture(standStrat))))
                .when()
                .post("/api/consignes/apercu")
                .then()
                .statusCode(200)
                .body("size()", is(1))
                .body("[0].date", equalTo(JOUR))
                .body("[0].dejaSousConsigne", is(false))
                .body("[0].creneauxDuJour", is(2))
                // STAND-STRAT on both créneaux, HOMME-JEU on the afternoon one (14h-16h).
                .body("[0].siegesAvant", is(3))
                // STAND-STRAT keeps 09h-12h and 16h-18h and gains 18h-20h; HOMME-JEU loses its seat.
                .body("[0].siegesApres", is(3))
                .body("[0].minutesAvant", is(240 + 240 + 120))
                .body("[0].minutesApres", is(180 + 120 + 120))
                .body("[0].creneauxAAjouter", hasSize(1))
                .body("[0].creneauxAAjouter[0].debut", equalTo("18:00:00"))
                .body("[0].vacationsSansSiege", hasSize(0))
                .body("[0].standsOuverts", is(1))
                .body("[0].standsEntrants", equalTo(List.of(standStrat)))
                .body("[0].standsExceptionCoches", hasSize(0))
                .body("[0].validationRetiree", is(false))
                // No plan persisted: nobody is seated in the band yet.
                .body("[0].animateursDansLaBande", is(0));

        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/consignes")
                .then()
                .statusCode(200)
                .body("consignes", hasSize(0));
        assertThat(creneaux().getList("id")).hasSize(2);
    }

    @Inject
    dev.sylvain.planning.testing.NotificationSpy spy;

    @Test
    void layingAndLiftingAConsigneAnnounceTheirDatesToTheWebhooks() {
        spy.clear();
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(demande(List.of(ouverture(standStrat))))
                .when()
                .post("/api/consignes")
                .then()
                .statusCode(200);
        assertThat(spy.of(dev.sylvain.planning.service.notification.Notification.ConsigneChanged.class))
                .containsExactly(new dev.sylvain.planning.service.notification.Notification.ConsigneChanged(
                        List.of(LocalDate.parse(JOUR)), true));

        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(Map.of("dates", List.of(JOUR)))
                .when()
                .post("/api/consignes/levee")
                .then()
                .statusCode(204);
        assertThat(spy.of(dev.sylvain.planning.service.notification.Notification.ConsigneChanged.class))
                .hasSize(2)
                .last()
                .isEqualTo(new dev.sylvain.planning.service.notification.Notification.ConsigneChanged(
                        List.of(LocalDate.parse(JOUR)), false));
    }

    /**
     * Two dates lifted in one gesture, the second failing: the webhook announces the first only, never the date
     * that is still under consigne.
     */
    @Test
    void aFailedLiftIsNotAnnouncedForTheDatesThatStayUnderConsigne() {
        LocalDate jour = LocalDate.parse(JOUR);
        referenceData.createCreneau(new Creneau(null, 0, jour.plusDays(1), LocalTime.of(9, 0), LocalTime.of(13, 0)));
        Map<String, Object> pose = demande(List.of(ouverture(standStrat)));
        pose.put("dates", List.of(JOUR, jour.plusDays(1).toString()));
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(pose)
                .when()
                .post("/api/consignes")
                .then()
                .statusCode(200);
        spy.clear();
        FailingOnThirdSave failing = new FailingOnThirdSave(ClientProxy.unwrap(consigneRepository));
        failing.failingDelete = 2;
        QuarkusMock.installMockForType(failing, ConsigneRepository.class);

        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(Map.of("dates", List.of(JOUR, jour.plusDays(1).toString())))
                .when()
                .post("/api/consignes/levee")
                .then()
                .statusCode(500);

        assertThat(spy.of(dev.sylvain.planning.service.notification.Notification.ConsigneChanged.class))
                .containsExactly(new dev.sylvain.planning.service.notification.Notification.ConsigneChanged(
                        List.of(jour), false));
    }

    @Test
    void layingDownWritesTheConsigneAndAddsTheEveningCreneau() {
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(demande(List.of(ouverture(standStrat))))
                .when()
                .post("/api/consignes")
                .then()
                .statusCode(200)
                .body("[0].siegesApres", is(3));

        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/consignes")
                .then()
                .statusCode(200)
                .body("aujourdhui", equalTo(VEILLE))
                .body("consignes", hasSize(1))
                .body("consignes[0].date", equalTo(JOUR))
                .body("consignes[0].motif", equalTo("Arrêté préfectoral canicule"))
                .body("consignes[0].ouvertures", hasSize(1))
                // An inherited headcount reads back as absent, never as zero:
                // sent back as is, the row would be refused as « not positive ».
                .body("consignes[0].ouvertures[0].effectif", equalTo(null))
                .body("consignes[0].creneauxAjoutes", hasSize(1));

        JsonPath grille = creneaux();
        assertThat(grille.getList("heureDebut")).containsExactlyInAnyOrder("09:00:00", "14:00:00", "18:00:00");
    }

    @Test
    void aBatchChangeLaysOnlyTheFieldsGivenAndRefusesAStaleOrUnknownDate() {
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(demande(List.of(ouverture(standStrat))))
                .when()
                .post("/api/consignes")
                .then()
                .statusCode(200);

        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(Map.of("dates", List.of(JOUR), "motif", "Vigilance orange"))
                .when()
                .post("/api/consignes/lot/apercu")
                .then()
                .statusCode(200)
                .body("[0].dejaSousConsigne", is(true));
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(Map.of("dates", List.of(JOUR), "motif", "Vigilance orange"))
                .when()
                .post("/api/consignes/lot")
                .then()
                .statusCode(200);

        // The motif alone moved: the band, the openings and the evening timeslot stay.
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/consignes")
                .then()
                .statusCode(200)
                .body("consignes[0].motif", equalTo("Vigilance orange"))
                .body("consignes[0].fermetureDebut", equalTo("12:00:00"))
                .body("consignes[0].ouvertures", hasSize(1))
                .body("consignes[0].creneauxAjoutes", hasSize(1));

        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(Map.of(
                        "dates", List.of(JOUR),
                        "motif", "Trop tard",
                        "modifieLe", Map.of(JOUR, "2020-01-01T00:00:00Z")))
                .when()
                .post("/api/consignes/lot")
                .then()
                .statusCode(409);
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(Map.of("dates", List.of("2026-07-09"), "motif", "Sans consigne"))
                .when()
                .post("/api/consignes/lot")
                .then()
                .statusCode(400);
    }

    @Test
    void changingADateKeepsTheCreneauItsWindowsStillNeedAndDropsTheOthers() {
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(demande(List.of(ouverture(standStrat))))
                .when()
                .post("/api/consignes")
                .then()
                .statusCode(200);
        Object soir =
                creneaux().getList("findAll { it.heureDebut == '18:00:00' }.id").get(0);

        // Same windows, one more stand: the evening créneau stays, id included.
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(demande(List.of(ouverture(standStrat), ouverture(hommeJeu))))
                .when()
                .post("/api/consignes/apercu")
                .then()
                .statusCode(200)
                .body("[0].dejaSousConsigne", is(true))
                .body("[0].creneauxAAjouter", hasSize(0))
                .body("[0].standsEntrants", equalTo(List.of(hommeJeu)))
                .body("[0].standsSortants", hasSize(0));
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(demande(List.of(ouverture(standStrat), ouverture(hommeJeu))))
                .when()
                .post("/api/consignes")
                .then()
                .statusCode(200);
        assertThat(creneaux().getList("findAll { it.heureDebut == '18:00:00' }.id"))
                .containsExactly(soir);

        // No opening at all: the evening créneau has no reason to exist.
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(demande(List.of()))
                .when()
                .post("/api/consignes")
                .then()
                .statusCode(200)
                .body("[0].creneauxARetirer", hasSize(1))
                .body("[0].standsSortants", hasSize(2));
        assertThat(creneaux().getList("heureDebut")).containsExactlyInAnyOrder("09:00:00", "14:00:00");
    }

    @Test
    void liftingRemovesTheConsigneAndTheCreneauItAdded() {
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(demande(List.of(ouverture(standStrat))))
                .when()
                .post("/api/consignes")
                .then()
                .statusCode(200);

        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(Map.of("dates", List.of(JOUR)))
                .when()
                .post("/api/consignes/levee/apercu")
                .then()
                .statusCode(200)
                .body("[0].sousConsigne", is(true))
                .body("[0].creneauxARetirer", hasSize(1))
                // nothing locked, nothing past: no week is frozen full
                .body("[0].animateursSansJourLibre", is(0))
                .body("[0].joursADeverrouiller", hasSize(0));
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(Map.of("dates", List.of(JOUR)))
                .when()
                .post("/api/consignes/levee")
                .then()
                .statusCode(204);

        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/consignes")
                .then()
                .statusCode(200)
                .body("consignes", hasSize(0));
        assertThat(creneaux().getList("heureDebut")).containsExactlyInAnyOrder("09:00:00", "14:00:00");
    }

    /** One stand as the API serves it. */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> stand(String id) {
        return given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/stands")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath()
                .getMap("find { it.id == '" + id + "' }");
    }

    /**
     * The plages of a stand of one mode ({@code ouvertures} or {@code indisponibilites}, the names the
     * assertions kept) as « date heureDebut-heureFin consigne », one entry per plage.
     */
    @SuppressWarnings("unchecked")
    private static List<String> plages(Map<String, Object> stand, String key) {
        String mode = "ouvertures".equals(key) ? "OUVERTURE" : "FERMETURE";
        return ((List<Map<String, Object>>) stand.get("plages"))
                .stream()
                        .filter(plage -> mode.equals(plage.get("mode")))
                        .map(plage -> plage.get("date") + " " + plage.get("heureDebut") + "-" + plage.get("heureFin")
                                + " " + plage.get("consigne"))
                        .toList();
    }

    /** ADR 0125: a consigne is plages written on the stands, and lifting it removes exactly those. */
    @Test
    @SuppressWarnings("unchecked")
    void liftingRemovesExactlyThePlagesTheConsigneWroteAndKeepsWhatWasEditedByHand() {
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(demande(List.of(ouverture(standStrat))))
                .when()
                .post("/api/consignes")
                .then()
                .statusCode(200);

        // The band on every stand, the evening créneau it added closed to the stand it does not open.
        Map<String, Object> strat = stand(standStrat);
        assertThat(plages(strat, "indisponibilites"))
                .containsExactlyInAnyOrder(JOUR + " 12:00:00-16:00:00 true", JOUR + " 18:00:00-20:00:00 true");
        assertThat(plages(strat, "ouvertures")).containsExactly(JOUR + " 18:00:00-20:00:00 true");
        Map<String, Object> homme = stand(hommeJeu);
        assertThat(plages(homme, "ouvertures")).containsExactly(JOUR + " 14:00:00-16:00:00 false");
        assertThat(plages(homme, "indisponibilites"))
                .containsExactlyInAnyOrder(JOUR + " 12:00:00-16:00:00 true", JOUR + " 18:00:00-20:00:00 true");

        // The band shortened by hand on one stand: that plage is no longer the consigne's.
        for (Map<String, Object> plage : (List<Map<String, Object>>) strat.get("plages")) {
            if ("12:00:00".equals(plage.get("heureDebut")) && !"OUVERTURE".equals(plage.get("mode"))) {
                plage.put("heureFin", "15:00:00");
            }
        }
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(strat)
                .when()
                .put("/api/stands/" + standStrat)
                .then()
                .statusCode(200);
        assertThat(plages(stand(standStrat), "indisponibilites"))
                .containsExactlyInAnyOrder(JOUR + " 12:00:00-15:00:00 false", JOUR + " 18:00:00-20:00:00 true");

        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(Map.of("dates", List.of(JOUR)))
                .when()
                .post("/api/consignes/levee")
                .then()
                .statusCode(204);

        assertThat(plages(stand(standStrat), "indisponibilites")).containsExactly(JOUR + " 12:00:00-15:00:00 false");
        assertThat(plages(stand(standStrat), "ouvertures")).isEmpty();
        assertThat(plages(stand(hommeJeu), "ouvertures")).containsExactly(JOUR + " 14:00:00-16:00:00 false");
        assertThat(plages(stand(hommeJeu), "indisponibilites")).isEmpty();
    }

    /** The band closes every stand, a stand created after the consigne was laid included. */
    @Test
    void aStandCreatedUnderAConsigneGetsItsBand() {
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(demande(List.of(ouverture(standStrat))))
                .when()
                .post("/api/consignes")
                .then()
                .statusCode(200);
        Map<String, Object> nouveau = new HashMap<>();
        nouveau.put("nom", "Stand tardif");
        nouveau.put("typologiesProposees", stand(standStrat).get("typologiesProposees"));
        nouveau.put("effectifMin", 1);
        nouveau.put("effectifMax", 1);
        String id = given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(nouveau)
                .when()
                .post("/api/stands")
                .then()
                .statusCode(200)
                .extract()
                .path("stand.id");

        assertThat(plages(stand(id), "indisponibilites"))
                .containsExactlyInAnyOrder(JOUR + " 12:00:00-16:00:00 true", JOUR + " 18:00:00-20:00:00 true");
    }

    /** A form opened before the consigne is laid would write the day back without it: its stamp is refused. */
    @Test
    void aStandFormOpenedBeforeTheConsigneIsRefused() {
        Map<String, Object> avant = stand(standStrat);
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(demande(List.of(ouverture(standStrat))))
                .when()
                .post("/api/consignes")
                .then()
                .statusCode(200);
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(avant)
                .when()
                .put("/api/stands/" + standStrat)
                .then()
                .statusCode(409);
    }

    /**
     * « Écraser quand même » sends the stale form again without its stamp: the consigne laid meanwhile keeps
     * its plages on the stand, and the ones of a consigne lifted meanwhile do not come back as typed by hand.
     */
    @Test
    void aBlindStandWriteLeavesTheConsignePlagesAsStored() {
        Map<String, Object> avant = new HashMap<>(stand(standStrat));
        avant.put("modifieLe", null);
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(demande(List.of(ouverture(standStrat))))
                .when()
                .post("/api/consignes")
                .then()
                .statusCode(200);
        Map<String, Object> sous = new HashMap<>(stand(standStrat));
        sous.put("modifieLe", null);

        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(avant)
                .when()
                .put("/api/stands/" + standStrat)
                .then()
                .statusCode(200);
        assertThat(plages(stand(standStrat), "indisponibilites"))
                .containsExactlyInAnyOrder(JOUR + " 12:00:00-16:00:00 true", JOUR + " 18:00:00-20:00:00 true");
        assertThat(plages(stand(standStrat), "ouvertures")).containsExactly(JOUR + " 18:00:00-20:00:00 true");

        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(Map.of("dates", List.of(JOUR)))
                .when()
                .post("/api/consignes/levee")
                .then()
                .statusCode(204);
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(sous)
                .when()
                .put("/api/stands/" + standStrat)
                .then()
                .statusCode(200);
        assertThat(plages(stand(standStrat), "indisponibilites")).isEmpty();
        assertThat(plages(stand(standStrat), "ouvertures")).isEmpty();
    }

    @Test
    void liftingUnderAWeekLockedFullCountsWhoIsOutOfDaysAndNamesTheDayToReopen() {
        // Somebody seated on the six other days of the ISO week (Mon 6 to Sun 12 July), every one JOUR-locked.
        Animateur plein = new Animateur("FIG-A", "Prénom", "Semaine", LocalDate.of(1990, 1, 1), false);
        Stand stand = new Stand("FIG-S", "Stand de la semaine", Set.of(), 1, 1, false);
        List<PosteAffectation> postes = new ArrayList<>();
        for (int d = 0; d < 7; d++) {
            LocalDate day = LocalDate.of(2026, 7, 6).plusDays(d);
            if (!day.toString().equals(JOUR)) {
                PosteAffectation poste = new PosteAffectation(
                        "FIG-P" + d, stand, new Creneau(9800L + d, 0, day, LocalTime.of(9, 0), LocalTime.of(12, 0)));
                poste.setAnimateur(plein);
                postes.add(poste);
                given().header("X-Edition-Id", "E1")
                        .contentType("application/json")
                        .body(Map.of("type", "JOUR", "jour", day.toString(), "raison", "semaine figée"))
                        .when()
                        .post("/api/verrouillages")
                        .then()
                        .statusCode(200);
            }
        }
        persistence.persist(new PlanningEvenement(LocalDate.of(2026, 7, 6), List.of(plein), postes));
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(demande(List.of(ouverture(standStrat))))
                .when()
                .post("/api/consignes")
                .then()
                .statusCode(200);

        // the lift gives the afternoon back: the one person out of days, freed by the nearest locked day
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(Map.of("dates", List.of(JOUR)))
                .when()
                .post("/api/consignes/levee/apercu")
                .then()
                .statusCode(200)
                .body("[0].animateursSansJourLibre", is(1))
                .body("[0].animateursLiberes", is(1))
                .body("[0].joursADeverrouiller", equalTo(List.of("2026-07-07")));

        // the weekly rule switched off, the week no longer holds anybody
        parametres.setContrainteActive("maxJoursTravaillesParSemaine", false);
        try {
            given().header("X-Edition-Id", "E1")
                    .contentType("application/json")
                    .body(Map.of("dates", List.of(JOUR)))
                    .when()
                    .post("/api/consignes/levee/apercu")
                    .then()
                    .statusCode(200)
                    .body("[0].animateursSansJourLibre", is(0))
                    .body("[0].joursADeverrouiller", hasSize(0));
        } finally {
            parametres.setContrainteActive("maxJoursTravaillesParSemaine", true);
        }
    }

    @Test
    void layingDownWithdrawsTheDaysReading() {
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(Map.of("etat", "RELUE"))
                .when()
                .put("/api/etats-journee/" + JOUR)
                .then()
                .statusCode(200);

        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(demande(List.of()))
                .when()
                .post("/api/consignes/apercu")
                .then()
                .statusCode(200)
                .body("[0].validationRetiree", is(true));
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(demande(List.of()))
                .when()
                .post("/api/consignes")
                .then()
                .statusCode(200);

        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/etats-journee")
                .then()
                .statusCode(200)
                .body("find { it.jour == '" + JOUR + "' }.etat", equalTo("A_RELIRE"));
    }

    @Test
    void aDayAlreadyBegunIsRefused() {
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body("{\"dateDuJour\":\"" + JOUR + "\"}")
                .when()
                .put("/api/horloge")
                .then()
                .statusCode(200);

        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(demande(List.of()))
                .when()
                .post("/api/consignes")
                .then()
                .statusCode(400)
                .body("message", containsString("en cours"));
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(Map.of("dates", List.of(JOUR)))
                .when()
                .post("/api/consignes/levee")
                .then()
                .statusCode(400);
    }

    @Test
    void fourRefusalsWriteNothing() {
        Map<String, Object> inconnu = demande(List.of(ouverture("AUTRES-BOURSE")));
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(inconnu)
                .when()
                .post("/api/consignes/apercu")
                .then()
                .statusCode(400)
                .body("message", containsString("Stand inconnu"));

        Map<String, Object> sansMotif = demande(List.of());
        sansMotif.put("motif", " ");
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(sansMotif)
                .when()
                .post("/api/consignes")
                .then()
                .statusCode(400)
                .body("message", containsString("motif"));

        Map<String, Object> aLEnvers = demande(List.of());
        aLEnvers.put("fermetureFin", "11:00");
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(aLEnvers)
                .when()
                .post("/api/consignes")
                .then()
                .statusCode(400)
                .body("message", containsString("finir après"));

        Map<String, Object> dansLaBande = demande(List.of());
        dansLaBande.put("fenetres", List.of(Map.of("debut", "13:00", "fin", "15:00")));
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(dansLaBande)
                .when()
                .post("/api/consignes")
                .then()
                .statusCode(400)
                .body("message", containsString("entièrement dans la bande"));

        Map<String, Object> sansGrille = demande(List.of());
        sansGrille.put("dates", List.of("2026-07-09"));
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(sansGrille)
                .when()
                .post("/api/consignes")
                .then()
                .statusCode(400)
                .body("message", containsString("Aucun créneau"));

        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/consignes")
                .then()
                .statusCode(200)
                .body("consignes", hasSize(0));
    }

    /**
     * A consigne may restate the meal windows of its own date (issue #4): the
     * evening compensation is where lunch already happened, and the rule of
     * the edition must not be edited by hand and put back at the lifting.
     */
    @Test
    void aConsigneMayRestateTheMealWindowsOfItsDayWithAReason() {
        Map<String, Object> corps = demande(List.of(ouverture(standStrat)));
        Map<String, Object> repas = new HashMap<>();
        repas.put("soirDebut", "18:00");
        repas.put("soirFin", "20:00");
        corps.put("repas", repas);
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(corps)
                .when()
                .post("/api/consignes")
                .then()
                .statusCode(400)
                .body("message", containsString("justification"));

        repas.put("justification", "Les équipes mangent pendant la fermeture de midi");
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(corps)
                .when()
                .post("/api/consignes")
                .then()
                .statusCode(200);
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/consignes")
                .then()
                .statusCode(200)
                .body("consignes[0].repas.soirDebut", equalTo("18:00:00"))
                .body("consignes[0].repas.soirFin", equalTo("20:00:00"))
                .body("consignes[0].repas.midiDebut", equalTo(null))
                .body("consignes[0].repas.justification", containsString("mangent"));

        // The edition's own parameters have not moved.
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/parametres/legal")
                .then()
                .statusCode(200)
                .body("coupureRepasSoirDebut", equalTo("19:00:00"));

        // Lifting takes the override away with the consigne: nothing to put back.
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(Map.of("dates", List.of(JOUR)))
                .when()
                .post("/api/consignes/levee")
                .then()
                .statusCode(204);
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/consignes")
                .then()
                .statusCode(200)
                .body("consignes", hasSize(0));
    }

    /**
     * « Jusqu'à minuit » is typed {@code 00:00} as readily as left empty, and
     * the tables only know the empty form: both must land, and read back the
     * same. Before this, {@code 00:00} passed the service and died on the
     * {@code debut < fin} check of the table — a 500 from the screen.
     */
    @Test
    void midnightAsAnEndIsStoredAsAnOpenEnd() {
        Map<String, Object> corps = demande(List.of());
        corps.put("fermetureFin", "00:00");
        corps.put("fenetres", List.of(Map.of("debut", "08:00", "fin", "10:00")));
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(corps)
                .when()
                .post("/api/consignes")
                .then()
                .statusCode(200);
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/consignes")
                .then()
                .statusCode(200)
                .body("consignes[0].fermetureFin", equalTo(null));

        Map<String, Object> ouverture = ouverture(standStrat);
        ouverture.put("fin", "00:00");
        corps = demande(List.of(ouverture));
        corps.put("fenetres", List.of(Map.of("debut", "18:00", "fin", "00:00")));
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(corps)
                .when()
                .post("/api/consignes")
                .then()
                .statusCode(200)
                .body("[0].creneauxAAjouter", hasSize(1))
                .body("[0].creneauxAAjouter[0].fin", equalTo(null));
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/consignes")
                .then()
                .statusCode(200)
                .body("consignes[0].fermetureFin", equalTo("16:00:00"))
                .body("consignes[0].fenetres[0].fin", equalTo(null))
                .body("consignes[0].ouvertures[0].fin", equalTo(null));
        // The créneau the opening needed runs to midnight, as any créneau crossing it does.
        assertThat(creneaux().getList("heureDebut")).contains("18:00:00");

        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(Map.of(
                        "nom", "Journée entière",
                        "fermetureDebut", "12:00",
                        "fermetureFin", "00:00",
                        "motif", "Fermeture totale",
                        "fenetres", List.of(Map.of("debut", "14:00", "fin", "00:00"))))
                .when()
                .post("/api/consignes/prereglages")
                .then()
                .statusCode(400)
                .body("message", containsString("entièrement dans la bande"));
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(Map.of(
                        "nom", "Journée entière",
                        "fermetureDebut", "12:00",
                        "fermetureFin", "00:00",
                        "motif", "Fermeture totale",
                        "fenetres", List.of(Map.of("debut", "08:00", "fin", "10:00"))))
                .when()
                .post("/api/consignes/prereglages")
                .then()
                .statusCode(200)
                .body("fermetureFin", equalTo(null))
                .body("fenetres[0].fin", equalTo("10:00:00"));
    }

    /** A meal window the break does not fit in would leave the date with no rule at all: refused. */
    @Test
    void aRestatedMealWindowShorterThanTheBreakIsRefused() {
        Map<String, Object> corps = demande(List.of(ouverture(standStrat)));
        Map<String, Object> repas = new HashMap<>();
        repas.put("soirDebut", "19:00");
        repas.put("soirFin", "19:30");
        repas.put("justification", "Les équipes mangent pendant la fermeture");
        corps.put("repas", repas);
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(corps)
                .when()
                .post("/api/consignes")
                .then()
                .statusCode(400)
                .body("message", containsString("plus courte que la coupure"));
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/consignes")
                .then()
                .statusCode(200)
                .body("consignes", hasSize(0));
    }

    /**
     * Five dates in one gesture, the third refused by the database: the
     * créneaux and rows of the first two must not survive the failure — the
     * screen would otherwise show two dates under consigne out of a request
     * that reported none.
     */
    @Test
    void aFailureOnTheThirdOfFiveDatesLeavesNothingBehind() {
        LocalDate jour = LocalDate.parse(JOUR);
        for (int i = 1; i <= 4; i++) {
            referenceData.createCreneau(
                    new Creneau(null, 0, jour.plusDays(i), LocalTime.of(9, 0), LocalTime.of(13, 0)));
        }
        int creneauxAvant = creneaux().getList("id").size();
        ConsigneRepository real = ClientProxy.unwrap(consigneRepository);
        QuarkusMock.installMockForType(new FailingOnThirdSave(real), ConsigneRepository.class);

        Map<String, Object> corps = demande(List.of(ouverture(standStrat)));
        corps.put(
                "dates",
                List.of(
                        JOUR,
                        jour.plusDays(1).toString(),
                        jour.plusDays(2).toString(),
                        jour.plusDays(3).toString(),
                        jour.plusDays(4).toString()));
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(corps)
                .when()
                .post("/api/consignes")
                .then()
                .statusCode(500);

        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/consignes")
                .then()
                .statusCode(200)
                .body("consignes", hasSize(0));
        assertThat(creneaux().getList("id")).hasSize(creneauxAvant);
        assertThat(creneaux().getList("heureDebut")).doesNotContain("18:00:00");
    }

    /** The real repository, except that the third consigne written in a transaction fails. */
    private static final class FailingOnThirdSave extends ConsigneRepository {
        private final ConsigneRepository real;
        private int saves;
        private int deletes;
        /** The delete (in a transaction) that fails, counted from 1; 0 for none. */
        private int failingDelete;

        FailingOnThirdSave(ConsigneRepository real) {
            super(null);
            this.real = real;
        }

        @Override
        public void save(Connection connection, ConsigneEdition consigne) throws SQLException {
            if (++saves == 3) {
                throw new IllegalStateException("the third date fails");
            }
            real.save(connection, consigne);
        }

        @Override
        public void save(ConsigneEdition consigne) {
            real.save(consigne);
        }

        @Override
        public List<ConsigneEdition> list() {
            return real.list();
        }

        @Override
        public Optional<ConsigneEdition> find(LocalDate date) {
            return real.find(date);
        }

        @Override
        public Set<Long> creneauxAjoutes() {
            return real.creneauxAjoutes();
        }

        @Override
        public boolean delete(LocalDate date) {
            return real.delete(date);
        }

        @Override
        public boolean delete(Connection connection, LocalDate date) throws SQLException {
            if (failingDelete > 0 && ++deletes == failingDelete) {
                throw new IllegalStateException("the lift of " + date + " fails");
            }
            return real.delete(connection, date);
        }

        @Override
        public List<PrereglageConsigne> listPrereglages() {
            return real.listPrereglages();
        }

        @Override
        public void savePrereglage(PrereglageConsigne prereglage) {
            real.savePrereglage(prereglage);
        }

        @Override
        public boolean deletePrereglage(String id) {
            return real.deletePrereglage(id);
        }
    }

    @Test
    void presetsAreKeptOnTheEditionAndTravelWithADuplicate() {
        String id = given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(Map.of(
                        "nom", "Plan canicule",
                        "fermetureDebut", "12:00",
                        "fermetureFin", "18:00",
                        "motif", "Arrêté préfectoral canicule",
                        "fenetres", List.of(Map.of("debut", "18:00", "fin", "22:00")),
                        "repas",
                                Map.of(
                                        "soirDebut", "18:00",
                                        "soirFin", "22:00",
                                        "justification", "Les équipes mangent pendant la fermeture")))
                .when()
                .post("/api/consignes/prereglages")
                .then()
                .statusCode(200)
                .body("nom", equalTo("Plan canicule"))
                .body("fenetres", hasSize(1))
                .body("repas.soirDebut", equalTo("18:00:00"))
                .extract()
                .jsonPath()
                .getString("id");

        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(Map.of("nom", "plan CANICULE", "fermetureDebut", "12:00", "motif", "x"))
                .when()
                .post("/api/consignes/prereglages")
                .then()
                .statusCode(400)
                .body("message", containsString("existe déjà"));

        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(Map.of(
                        "nom", "Plan canicule",
                        "fermetureDebut", "13:00",
                        "fermetureFin", "18:00",
                        "motif", "Arrêté préfectoral canicule",
                        "fenetres", List.of(),
                        "repas",
                                Map.of(
                                        "soirDebut", "18:00",
                                        "soirFin", "22:00",
                                        "justification", "Les équipes mangent pendant la fermeture")))
                .when()
                .put("/api/consignes/prereglages/" + id)
                .then()
                .statusCode(200)
                .body("fermetureDebut", equalTo("13:00:00"))
                .body("fenetres", hasSize(0));

        // A consigne made from the preset remembers it by name.
        Map<String, Object> corps = demande(List.of());
        corps.put("prereglage", "Plan canicule");
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(corps)
                .when()
                .post("/api/consignes")
                .then()
                .statusCode(200);
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/consignes")
                .then()
                .statusCode(200)
                .body("consignes[0].prereglage", equalTo("Plan canicule"));

        // The duplicate carries the preset, not the consigne.
        String copie = given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(Map.of("nom", NOM_COPIE))
                .when()
                .post("/api/editions/" + defaultEditionId() + "/dupliquer")
                .then()
                .statusCode(200)
                .extract()
                .path("id");
        given().header("X-Edition-Id", copie)
                .when()
                .get("/api/consignes")
                .then()
                .statusCode(200)
                .body("prereglages", hasSize(1))
                .body("prereglages[0].nom", equalTo("Plan canicule"))
                .body("prereglages[0].repas.soirFin", equalTo("22:00:00"))
                .body("consignes", hasSize(0));
        // Nor the plages the consigne wrote on the stands (ADR 0125).
        given().header("X-Edition-Id", copie)
                .when()
                .get("/api/stands")
                .then()
                .statusCode(200)
                .body("collectMany { it.plages }.findAll { it.consigne }", hasSize(0))
                .body("collectMany { it.plages }.findAll { it.mode == 'OUVERTURE' }", hasSize(1));
        given().header("X-Edition-Id", "E1")
                .when()
                .delete("/api/editions/" + copie)
                .then()
                .statusCode(204);

        given().header("X-Edition-Id", "E1")
                .when()
                .delete("/api/consignes/prereglages/" + id)
                .then()
                .statusCode(204);
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/consignes/prereglages")
                .then()
                .statusCode(200)
                .body("size()", is(0));
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/consignes")
                .then()
                .statusCode(200)
                .body("consignes[0].prereglage", equalTo("Plan canicule"));
    }
}
