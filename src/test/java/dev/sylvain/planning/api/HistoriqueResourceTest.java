package dev.sylvain.planning.api;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

import dev.sylvain.planning.service.EditionContext;
import dev.sylvain.planning.service.journal.Acteur;
import dev.sylvain.planning.service.journal.EntreeJournal;
import dev.sylvain.planning.service.journal.JournalActionRepository;
import dev.sylvain.planning.service.journal.JournalActionService;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

/**
 * The history end to end (issue #406): an action leaves a line, a line says
 * which fields moved, and nothing nominative reaches the table.
 */
@QuarkusTest
class HistoriqueResourceTest {

    @Inject
    EditionContext editions;

    @Inject
    JournalActionService journal;

    @Inject
    JournalActionRepository repository;

    @Inject
    Flyway flyway;

    @Inject
    dev.sylvain.planning.service.apikey.ApiKeyService apiKeys;

    @Test
    void aWriteLeavesALineNamingWhatItTouched() {
        String id = given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body("""
                        {"prenom":"Alice","nom":"Martin","dateNaissance":"1990-01-01"}""")
                .when()
                .post("/api/animateurs")
                .then()
                .statusCode(200)
                .extract()
                .path("animateur.id");

        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body("""
                        {"prenom":"Alice","nom":"Durand","dateNaissance":"1990-01-01",
                         "email":"alice@example.org"}""")
                .when()
                .put("/api/animateurs/" + id)
                .then()
                .statusCode(200);

        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/historique")
                .then()
                .statusCode(200)
                // The creation and the edit, newest first.
                .body("find { it.action == 'ANIMATEUR_MODIFIE' }.entiteId", equalTo(id))
                .body("find { it.action == 'ANIMATEUR_MODIFIE' }.libelle", equalTo("Fiche animateur modifiée"))
                .body("find { it.action == 'ANIMATEUR_MODIFIE' }.resultat", equalTo("SUCCES"))
                .body("find { it.action == 'ANIMATEUR_MODIFIE' }.champs", hasItem("nom"))
                .body("find { it.action == 'ANIMATEUR_MODIFIE' }.champs", hasItem("email"))
                // Untouched fields stay out: the screen re-sends the whole fiche.
                .body("find { it.action == 'ANIMATEUR_MODIFIE' }.champs", not(hasItem("prenom")))
                .body("find { it.action == 'ANIMATEUR_CREE' }.entiteId", equalTo(id));

        given().header("X-Edition-Id", "E1")
                .when()
                .delete("/api/animateurs/" + id)
                .then()
                .statusCode(204);
    }

    /**
     * The rule the whole table is built on: a line carries identifiers, and the
     * identity is joined when it is read. So a fiche deleted since leaves a
     * line that still says what happened and no longer says to whom.
     */
    @Test
    void nothingNominativeIsStoredAndTheNameIsJoinedOnRead() {
        String id = given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body("""
                        {"prenom":"Bérénice","nom":"Dupont","dateNaissance":"1990-01-01"}""")
                .when()
                .post("/api/animateurs")
                .then()
                .statusCode(200)
                .extract()
                .path("animateur.id");

        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/historique")
                .then()
                .statusCode(200)
                .body("find { it.entiteId == '" + id + "' }.entiteNom", equalTo("Bérénice Dupont"));

        given().header("X-Edition-Id", "E1")
                .when()
                .delete("/api/animateurs/" + id)
                .then()
                .statusCode(204);

        // The line survives; the name does not.
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/historique")
                .then()
                .statusCode(200)
                .body(
                        "find { it.action == 'ANIMATEUR_SUPPRIME' && it.entiteId == '" + id + "' }.entiteNom",
                        equalTo(null));
    }

    /** A refused action is a fact worth keeping — often the one being looked for. */
    @Test
    void aRefusedActionIsRecordedAsRefused() {
        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body("""
                        {"id":"HIST-INCONNU","prenom":"X","nom":"Y","dateNaissance":"1990-01-01"}""")
                .when()
                .put("/api/animateurs/HIST-INCONNU")
                .then()
                .statusCode(404)
                // The contract of a refusal: a status and one sentence, the one
                // the screen shows. A 404 used to come back empty (#447).
                .body("message", equalTo("Animateur inconnu : HIST-INCONNU"));

        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/historique")
                .then()
                .statusCode(200)
                .body("find { it.entiteId == 'HIST-INCONNU' }.resultat", equalTo("REFUS"))
                .body("find { it.entiteId == 'HIST-INCONNU' }.statut", equalTo(404));
    }

    /** A read changes nothing and leaves nothing: the history is not an access log. */
    @Test
    void plainReadsLeaveNoTrace() {
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/historique")
                .then()
                .statusCode(200);
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/animateurs")
                .then()
                .statusCode(200);

        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/historique")
                .then()
                .statusCode(200)
                .body("findAll { it.action == 'ANIMATEURS_LUS' }", empty());
    }

    /**
     * One route, two actions. The catalogue keys on the method, so without the
     * resource stating the direction the journal would record « Contrainte
     * activée » for a deactivation — asserting the opposite of what happened.
     */
    @Test
    void aToggleRecordsTheDirectionItWentIn() {
        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body("{\"actif\":false}")
                .when()
                .put("/api/constraints/equilibrerCharge")
                .then()
                .statusCode(200);

        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/historique")
                .then()
                .statusCode(200)
                .body("find { it.entiteId == 'equilibrerCharge' }.action", equalTo("CONTRAINTE_DESACTIVEE"))
                .body("find { it.entiteId == 'equilibrerCharge' }.libelle", equalTo("Contrainte désactivée"));

        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body("{\"actif\":true}")
                .when()
                .put("/api/constraints/equilibrerCharge")
                .then()
                .statusCode(200);

        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/historique")
                .then()
                .statusCode(200)
                .body("find { it.entiteId == 'equilibrerCharge' }.action", equalTo("CONTRAINTE_ACTIVEE"));
    }

    /**
     * The summary the solver screen shows under « des données de référence ont
     * été modifiées depuis cette résolution » : how much moved, of what kind,
     * and the last lines — everything before {@code depuis} left out, and so is
     * everything that changes no data.
     */
    @Test
    void theChangesSinceAMomentAreCountedPerFamilyAndDated() {
        String avant = Instant.now().toString();

        String id = given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body("""
                        {"prenom":"Chloé","nom":"Bernard","dateNaissance":"1990-01-01"}""")
                .when()
                .post("/api/animateurs")
                .then()
                .statusCode(200)
                .extract()
                .path("animateur.id");
        // Reading changes nothing, and an export leaves with a copy of the plan
        // without moving it: neither belongs in this summary.
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/animateurs")
                .then()
                .statusCode(200);

        given().header("X-Edition-Id", "E1")
                .queryParam("depuis", avant)
                .when()
                .get("/api/historique/changements")
                .then()
                .statusCode(200)
                .body("total", greaterThan(0))
                .body("parEntite.find { it.entite == 'ANIMATEUR' }.nombre", greaterThan(0))
                .body("dernieres.find { it.entiteId == '" + id + "' }.libelle", equalTo("Animateur ajouté"))
                .body("dernieres.find { it.entiteId == '" + id + "' }.entiteNom", equalTo("Chloé Bernard"))
                .body("dernieres.action", everyItem(not(equalTo("ANIMATEURS_LUS"))));

        // Asked from now on, the same creation is behind us.
        given().header("X-Edition-Id", "E1")
                .queryParam("depuis", Instant.now().toString())
                .when()
                .get("/api/historique/changements")
                .then()
                .statusCode(200)
                .body("total", equalTo(0))
                .body("parEntite", empty())
                .body("dernieres", empty());

        given().header("X-Edition-Id", "E1")
                .when()
                .delete("/api/animateurs/" + id)
                .then()
                .statusCode(204);
    }

    /**
     * Every download that leaves with people's data writes a line (« qui a
     * sorti la liste des bénévoles, et quand ? »): the admin's, with the
     * status it ended on — and none of them counts as a change since the
     * résolution, since a copy leaving moves nothing a solve is given.
     */
    @Test
    void everyAdminDownloadLeavesAnExportLineThatChangesNoData() {
        // The scenario export refuses an empty edition, and a class run
        // before this one may have cleared it: bring the referential along
        // rather than depend on the order the suite runs in.
        given().header("X-Edition-Id", "E1")
                .when()
                .post("/api/reference-data/import-scenario?name=scenario.yml")
                .then()
                .statusCode(200);
        String avant = Instant.now().toString();
        Map<String, String> telechargements = new LinkedHashMap<>();
        telechargements.put("/api/reference-data/export-csv?typologies=true&animateurs=true", "EXPORT_REFERENTIELS");
        telechargements.put("/api/planning/export-scenario", "EXPORT_SCENARIO");
        telechargements.put("/api/planning/export/pdf/global", "EXPORT_PDF_GLOBAL");
        telechargements.put("/api/planning/equite/export", "EXPORT_EQUITE");
        telechargements.put("/api/planning/hours/export?source=persiste", "EXPORT_HEURES");
        telechargements.put("/api/planning/publication/export", "EXPORT_RELECTURE");
        telechargements.put("/api/pauses/intendance/export", "EXPORT_INTENDANCE");
        telechargements.put("/api/formation/export", "EXPORT_FORMATION");
        telechargements.put("/api/database/export", "EXPORT_BASE");

        Map<String, Integer> statuts = new LinkedHashMap<>();
        telechargements.forEach((chemin, action) -> statuts.put(
                action,
                given().header("X-Edition-Id", "E1")
                        .when()
                        .get(chemin)
                        .then()
                        .extract()
                        .statusCode()));
        assertThat(statuts)
                .as("les téléchargements eux-mêmes")
                .allSatisfy((action, statut) -> assertThat(statut).as(action).isEqualTo(200));

        JsonPath historique = given().header("X-Edition-Id", "E1")
                .queryParam("limite", 500)
                .when()
                .get("/api/historique")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath();
        statuts.forEach((action, statut) -> {
            // Newest first: the first line of that action is the one just written.
            Map<String, Object> ligne = historique.getMap("find { it.action == '" + action + "' }");
            assertThat(ligne)
                    .as("ligne d'historique de %s", action)
                    .isNotNull()
                    .as(action)
                    .containsEntry("acteur", "ADMIN")
                    .containsEntry("resultat", "SUCCES")
                    .containsEntry("statut", statut);
            // What left, and when — never what was in it. The referentials'
            // archive names which ones it carried, the others name nothing.
            assertThat((List<?>) ligne.get("champs"))
                    .as(action)
                    .isEqualTo(action.equals("EXPORT_REFERENTIELS") ? List.of("typologies", "animateurs") : List.of());
        });

        given().header("X-Edition-Id", "E1")
                .queryParam("depuis", avant)
                .when()
                .get("/api/historique/changements")
                .then()
                .statusCode(200)
                .body("total", equalTo(0))
                .body("dernieres", empty());
    }

    /**
     * The two journals leave as CSV, an export is itself a line carrying the
     * period and nothing of the file, and neither file names a person or
     * writes a whole address.
     */
    @Test
    void theJournalsLeaveAsCsvAndTheExportIsItselfJournalled() {
        String depuis = Instant.now().minusSeconds(3600).toString();
        String actions = given().header("X-Edition-Id", "E1")
                .queryParam("depuis", depuis)
                .when()
                .get("/api/historique/export")
                .then()
                .statusCode(200)
                .contentType("text/csv")
                .header("Content-Disposition", org.hamcrest.Matchers.containsString("historique-des-actions.csv"))
                .extract()
                .asString();
        assertThat(actions).startsWith("\uFEFFid;survenu_le;acteur;acteur_id;action;libelle;entite;entite_id;");
        String connexions = given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/historique/connexions/export")
                .then()
                .statusCode(200)
                .contentType("text/csv")
                .extract()
                .asString();
        assertThat(connexions).startsWith("\uFEFFid;survenu_le;evenement;adresse\n");
        assertThat(connexions.lines().skip(1).map(l -> l.split(";", -1)[3]))
                .allSatisfy(adresse -> assertThat(adresse).doesNotMatch(".*\\.[1-9]\\d*$"));

        JsonPath historique = given().header("X-Edition-Id", "E1")
                .queryParam("limite", 50)
                .when()
                .get("/api/historique")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath();
        assertThat((List<String>) historique
                        .getMap("find { it.action == 'EXPORT_JOURNAL_ACTIONS' }")
                        .get("champs"))
                .containsExactly("depuis=" + depuis, "jusqua=");
        assertThat(historique.getMap("find { it.action == 'EXPORT_JOURNAL_CONNEXIONS' }"))
                .isNotNull();
        given().header("X-Edition-Id", "E1")
                .queryParam("depuis", "2026-02-01T00:00:00Z")
                .queryParam("jusqua", "2026-01-01T00:00:00Z")
                .when()
                .get("/api/historique/export")
                .then()
                .statusCode(400);
    }

    /**
     * The list the Animateurs screen builds in the browser never reaches the
     * server: the screen announces it first, and that call alone writes the
     * export line — naming nothing of what left, changing no data.
     */
    @Test
    void theBrowserBuiltAnimateurListLeavesAnExportLine() {
        String avant = Instant.now().toString();
        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .when()
                .post("/api/animateurs/export-liste")
                .then()
                .statusCode(204);

        given().header("X-Edition-Id", "E1")
                .queryParam("nature", "exports")
                .when()
                .get("/api/historique")
                .then()
                .statusCode(200)
                .body("find { it.action == 'EXPORT_LISTE_ANIMATEURS' }.acteur", equalTo("ADMIN"))
                .body("find { it.action == 'EXPORT_LISTE_ANIMATEURS' }.resultat", equalTo("SUCCES"))
                .body("find { it.action == 'EXPORT_LISTE_ANIMATEURS' }.statut", equalTo(204))
                .body("find { it.action == 'EXPORT_LISTE_ANIMATEURS' }.champs", empty());
        given().header("X-Edition-Id", "E1")
                .queryParam("depuis", avant)
                .when()
                .get("/api/historique/changements")
                .then()
                .statusCode(200)
                .body("total", equalTo(0));
    }

    /** A refused export is written too, as refused: asking for nothing is a 400. */
    @Test
    void aRefusedExportIsRecordedAsRefused() {
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/reference-data/export-csv")
                .then()
                .statusCode(400);

        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/historique")
                .then()
                .statusCode(200)
                .body("find { it.action == 'EXPORT_REFERENTIELS' }.resultat", equalTo("REFUS"))
                .body("find { it.action == 'EXPORT_REFERENTIELS' }.statut", equalTo(400));
    }

    /**
     * The « Exports » filter is applied by the server, over the whole
     * retention: an export buried under more recent edits than one page holds
     * is still found, and nothing but exports comes back.
     */
    @Test
    void theExportsFilterSearchesTheDatabaseNotTheLastPage() {
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/reference-data/export-csv?stands=true")
                .then()
                .statusCode(200);
        // More recent lines than the page asked for below, none of them an export.
        List<String> crees = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            given().header("X-Edition-Id", "E1")
                    .when()
                    .get("/api/reference-data/export-csv")
                    .then()
                    .statusCode(400);
            crees.add(given().header("X-Edition-Id", "E1")
                    .contentType(ContentType.JSON)
                    .body("{\"prenom\":\"X" + i + "\",\"nom\":\"Y\",\"dateNaissance\":\"1990-01-01\"}")
                    .when()
                    .post("/api/animateurs")
                    .then()
                    .statusCode(200)
                    .extract()
                    .path("animateur.id"));
        }

        List<String> exportCodes = given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/historique/actions")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath()
                .getList("findAll { it.export }.code", String.class);
        List<Map<String, Object>> page = given().header("X-Edition-Id", "E1")
                .queryParam("nature", "exports")
                .queryParam("limite", 4)
                .when()
                .get("/api/historique")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath()
                .getList("$");
        assertThat(page)
                .hasSize(4)
                .allSatisfy(ligne -> assertThat(exportCodes).contains((String) ligne.get("action")))
                .as("l'export réussi, derrière des lignes plus récentes que la page")
                .anySatisfy(ligne -> assertThat(ligne).containsEntry("champs", List.of("stands")));

        for (String id : crees) {
            given().header("X-Edition-Id", "E1")
                    .when()
                    .delete("/api/animateurs/" + id)
                    .then()
                    .statusCode(204);
        }
    }

    /**
     * A period is selected by the server, bounds as {@code /changements}
     * reads them: « depuis » exclusive, « jusqua » inclusive — and nothing
     * outside them comes back, whatever the page size.
     */
    @Test
    void aPeriodKeepsOnlyTheLinesBetweenItsBounds() {
        String avantA = Instant.now().toString();
        String a = createAnimateur("PeriodeA");
        String apresA = Instant.now().toString();
        String b = createAnimateur("PeriodeB");
        String apresB = Instant.now().toString();
        String c = createAnimateur("PeriodeC");

        List<String> entites = given().header("X-Edition-Id", "E1")
                .queryParam("depuis", apresA)
                .queryParam("jusqua", apresB)
                .when()
                .get("/api/historique")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath()
                .getList("entiteId", String.class);
        assertThat(entites).contains(b).doesNotContain(a, c);

        List<String> depuisA = given().header("X-Edition-Id", "E1")
                .queryParam("depuis", avantA)
                .when()
                .get("/api/historique")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath()
                .getList("entiteId", String.class);
        assertThat(depuisA).as("sans fin, jusqu'à maintenant").contains(a, b, c);

        deleteAnimateurs(a, b, c);
    }

    /**
     * The solver screen's « N modifications depuis la dernière résolution »
     * opens {@code nature=donnees&depuis=<the solve>}: the list must hold
     * exactly the lines the count counted — no refusal, no export, no read.
     */
    @Test
    void theDataChangesSinceAMomentAreExactlyTheLinesTheCountCounts() {
        String depuis = Instant.now().toString();
        String a = createAnimateur("DonneesA");
        String b = createAnimateur("DonneesB");
        // A refused write and an export: lines of the history, changes of nothing.
        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body("""
                        {"id":"DONNEES-INCONNU","prenom":"X","nom":"Y","dateNaissance":"1990-01-01"}""")
                .when()
                .put("/api/animateurs/DONNEES-INCONNU")
                .then()
                .statusCode(404);
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/reference-data/export-csv?stands=true")
                .then()
                .statusCode(200);

        int total = given().header("X-Edition-Id", "E1")
                .queryParam("depuis", depuis)
                .when()
                .get("/api/historique/changements")
                .then()
                .statusCode(200)
                .extract()
                .path("total");
        List<Map<String, Object>> lignes = given().header("X-Edition-Id", "E1")
                .queryParam("depuis", depuis)
                .queryParam("nature", "donnees")
                .when()
                .get("/api/historique")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath()
                .getList("$");

        assertThat(total).isGreaterThanOrEqualTo(2);
        assertThat(lignes)
                .hasSize(total)
                .allSatisfy(ligne -> assertThat(ligne).containsEntry("resultat", "SUCCES"))
                .noneSatisfy(ligne -> assertThat(ligne.get("entiteId")).isEqualTo("DONNEES-INCONNU"))
                .noneSatisfy(ligne -> assertThat(ligne.get("action")).isEqualTo("EXPORT_REFERENTIELS"));
        assertThat(lignes).extracting(ligne -> ligne.get("entiteId")).contains(a, b);

        deleteAnimateurs(a, b);
    }

    /**
     * Paged by a keyset cursor: the next page starts after the last id shown,
     * the pages never overlap, and together they are the whole period.
     */
    @Test
    void thePagesFollowOneAnotherByCursorWithoutOverlap() {
        String depuis = Instant.now().toString();
        String a = createAnimateur("PageA");
        String b = createAnimateur("PageB");
        String c = createAnimateur("PageC");

        List<Integer> tout = idsOfPage(depuis, null, 500);
        List<Integer> premiere = idsOfPage(depuis, null, 2);
        List<Integer> seconde = idsOfPage(depuis, premiere.get(1), 500);

        assertThat(tout).hasSizeGreaterThanOrEqualTo(3);
        assertThat(premiere).containsExactlyElementsOf(tout.subList(0, 2));
        assertThat(seconde).containsExactlyElementsOf(tout.subList(2, tout.size()));
        // A cursor naming no line of the edition — one the purge took — ends the list.
        assertThat(idsOfPage(depuis, Integer.MAX_VALUE, 500)).isEmpty();

        deleteAnimateurs(a, b, c);
    }

    @Test
    void aPeriodThatEndsBeforeItStartsOrCannotBeReadIsRefused() {
        given().header("X-Edition-Id", "E1")
                .queryParam("depuis", "2026-09-02T10:00:00Z")
                .queryParam("jusqua", "2026-09-01T10:00:00Z")
                .when()
                .get("/api/historique")
                .then()
                .statusCode(400);
        given().header("X-Edition-Id", "E1")
                .queryParam("jusqua", "demain")
                .when()
                .get("/api/historique")
                .then()
                .statusCode(400);
    }

    private static List<Integer> idsOfPage(String depuis, Integer avant, int limite) {
        var requete = given().header("X-Edition-Id", "E1")
                .queryParam("depuis", depuis)
                .queryParam("limite", limite);
        if (avant != null) {
            requete = requete.queryParam("avant", avant);
        }
        return requete.when()
                .get("/api/historique")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath()
                .getList("id", Integer.class);
    }

    /** A timeslot reads as its day and hours, a location by its name; a deleted one reads as nobody. */
    @Test
    void aTimeslotAndALocationFicheAreNamedReadably() {
        String depuis = Instant.now().toString();
        String creneau = String.valueOf((Object) given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body("{\"date\":\"2098-07-16\",\"heureDebut\":\"12:30:00\",\"heureFin\":\"15:30:00\"}")
                .when()
                .post("/api/creneaux")
                .then()
                .statusCode(200)
                .extract()
                .path("creneau.id"));
        String emplacement = given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body("{\"nom\":\"Zone historique\"}")
                .when()
                .post("/api/emplacements")
                .then()
                .statusCode(200)
                .extract()
                .path("id");
        String typologie = given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body("{\"code\":\"HISTO-T\",\"label\":\"Typologie historique\",\"polyvalent\":false}")
                .when()
                .post("/api/typologies")
                .then()
                .statusCode(200)
                .extract()
                .path("id");
        String premier = createAnimateur("AdHocA");
        String second = createAnimateur("AdHocB");
        String adHoc = String.valueOf((Object) given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body("{\"type\":\"INCOMPATIBILITE\",\"raison\":\"Histo AdHocA brouillé\","
                        + "\"animateursConcernes\":[{\"id\":\"" + premier + "\"},{\"id\":\"" + second + "\"}]}")
                .when()
                .post("/api/contraintes-ad-hoc")
                .then()
                .statusCode(200)
                .extract()
                .path("contrainte.id"));
        JsonPath json = given().header("X-Edition-Id", "E1")
                .queryParam("depuis", depuis)
                .when()
                .get("/api/historique/fiches")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath();
        assertThat(json.getString("fiches.find { it.entiteId == '" + creneau + "' }.entiteNom"))
                .endsWith("12:30-15:30");
        assertThat(json.getString("fiches.find { it.entiteId == '" + emplacement + "' }.entiteNom"))
                .isEqualTo("Zone historique");
        assertThat(json.getString("fiches.find { it.entiteId == '" + typologie + "' }.entiteNom"))
                .isEqualTo("Typologie historique");
        // The exception is named by its type alone (the screen words it, adds the id): its free-text reason never
        // travels.
        assertThat(json.getString("fiches.find { it.entite == 'AJUSTEMENT' }.entiteNom"))
                .isEqualTo("INCOMPATIBILITE");
        given().header("X-Edition-Id", "E1")
                .when()
                .delete("/api/creneaux/" + creneau)
                .then()
                .statusCode(204);
        given().header("X-Edition-Id", "E1")
                .queryParam("depuis", depuis)
                .when()
                .get("/api/historique/fiches")
                .then()
                .body("fiches.find { it.entiteId == '" + creneau + "' }.entiteNom", nullValue());
    }

    private static String createAnimateur(String nom) {
        return given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body("{\"prenom\":\"Histo\",\"nom\":\"" + nom + "\",\"dateNaissance\":\"1990-01-01\"}")
                .when()
                .post("/api/animateurs")
                .then()
                .statusCode(200)
                .extract()
                .path("animateur.id");
    }

    private static void deleteAnimateurs(String... ids) {
        for (String id : ids) {
            given().header("X-Edition-Id", "E1")
                    .when()
                    .delete("/api/animateurs/" + id)
                    .then()
                    .statusCode(204);
        }
    }

    /**
     * The per-fiche view: a fiche touched three times is one row, the field
     * names are the union, the name is joined on read, another edition's
     * changes never show, and a period older than the retention (or open) says
     * the answer may be incomplete.
     */
    @Test
    void theChangesAreGroupedByFicheInTheDatabaseAndSayWhenTheyMayBeIncomplete() {
        String depuis = Instant.now().toString();
        String a = createAnimateur("GroupeA");
        String b = createAnimateur("GroupeB");
        for (String email : List.of("a1@example.org", "a2@example.org")) {
            given().header("X-Edition-Id", "E1")
                    .contentType(ContentType.JSON)
                    .body("{\"prenom\":\"Histo\",\"nom\":\"GroupeA\",\"dateNaissance\":\"1990-01-01\"," + "\"email\":\""
                            + email + "\"}")
                    .when()
                    .put("/api/animateurs/" + a)
                    .then()
                    .statusCode(200);
        }
        String autreEdition = given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body("{\"nom\":\"Autre édition fiches\"}")
                .when()
                .post("/api/editions")
                .then()
                .statusCode(200)
                .extract()
                .path("id");
        String ailleurs = given().header("X-Edition-Id", autreEdition)
                .contentType(ContentType.JSON)
                .body("{\"prenom\":\"Histo\",\"nom\":\"Ailleurs\",\"dateNaissance\":\"1990-01-01\"}")
                .when()
                .post("/api/animateurs")
                .then()
                .statusCode(200)
                .extract()
                .path("animateur.id");

        JsonPath json = given().header("X-Edition-Id", "E1")
                .queryParam("depuis", depuis)
                .when()
                .get("/api/historique/fiches")
                .then()
                .statusCode(200)
                .body("incomplet", equalTo(false))
                .body("conserveDepuis", notNullValue())
                .body("tronque", equalTo(false))
                .extract()
                .jsonPath();
        assertThat(json.getList("fiches.entiteId", String.class)).contains(a, b).doesNotContain(ailleurs);
        assertThat(json.getInt("fiches.find { it.entiteId == '" + a + "' }.nombre"))
                .as("created once, edited twice")
                .isEqualTo(3);
        assertThat(json.getString("fiches.find { it.entiteId == '" + a + "' }.entiteNom"))
                .isEqualTo("Histo GroupeA");
        assertThat(json.getList("fiches.find { it.entiteId == '" + a + "' }.champs", String.class))
                .contains("email")
                .doesNotHaveDuplicates();
        assertThat(json.getInt("fiches.find { it.entiteId == '" + b + "' }.nombre"))
                .isEqualTo(1);
        // Newest first: a was edited after b was created.
        assertThat(json.getList("fiches.entiteId", String.class).indexOf(a))
                .isLessThan(json.getList("fiches.entiteId", String.class).indexOf(b));

        // A bound past the end leaves nothing; an open or too old start may be incomplete.
        given().header("X-Edition-Id", "E1")
                .queryParam("depuis", Instant.now().toString())
                .when()
                .get("/api/historique/fiches")
                .then()
                .statusCode(200)
                .body("fiches", empty());
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/historique/fiches")
                .then()
                .statusCode(200)
                .body("incomplet", equalTo(true));
        given().header("X-Edition-Id", "E1")
                .queryParam(
                        "depuis",
                        Instant.now().minus(java.time.Duration.ofDays(400)).toString())
                .when()
                .get("/api/historique/fiches")
                .then()
                .statusCode(200)
                .body("incomplet", equalTo(true));
        given().header("X-Edition-Id", "E1")
                .queryParam("depuis", Instant.now().toString())
                .queryParam("jusqua", depuis)
                .when()
                .get("/api/historique/fiches")
                .then()
                .statusCode(400);

        // A fiche deleted since reads as nobody.
        deleteAnimateurs(b);
        given().header("X-Edition-Id", "E1")
                .queryParam("depuis", depuis)
                .when()
                .get("/api/historique/fiches")
                .then()
                .statusCode(200)
                .body("fiches.find { it.entiteId == '" + b + "' }.entiteNom", nullValue());
        deleteAnimateurs(a);
        given().header("X-Edition-Id", autreEdition).when().delete("/api/animateurs/" + ailleurs);
    }

    @Test
    void anUnknownNatureIsRefused() {
        given().header("X-Edition-Id", "E1")
                .queryParam("nature", "toutes")
                .when()
                .get("/api/historique")
                .then()
                .statusCode(400);
    }

    @Test
    void theChangesRefuseAMomentTheyCannotRead() {
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/historique/changements")
                .then()
                .statusCode(400);
        given().header("X-Edition-Id", "E1")
                .queryParam("depuis", "hier")
                .when()
                .get("/api/historique/changements")
                .then()
                .statusCode(400);
    }

    @Test
    void theActionInventoryIsServedForTheScreensFilter() {
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/historique/actions")
                .then()
                .statusCode(200)
                .body("size()", greaterThan(50))
                .body("libelle", everyItem(not(empty())))
                .body("find { it.code == 'ANIMATEUR_CREE' }.libelle", equalTo("Animateur ajouté"))
                .body("find { it.code == 'ANIMATEUR_CREE' }.export", equalTo(false))
                .body("find { it.code == 'EXPORT_REFERENTIELS' }.export", equalTo(true))
                .body("find { it.code == 'TELECHARGEMENT_ESPACE_PDF' }.export", equalTo(true))
                .body("find { it.code == 'EXPORT_EQUITE' }.entite", equalTo("PLANNING"));
    }

    @Test
    void theAuthorFilterSelectsInTheDatabaseAndAnswersAnUnknownAuthorWithNothing() {
        editions.executeIn("E1", () -> journal.recordSystemAction("NOTIFICATIONS_ENVOYEES", null));

        given().header("X-Edition-Id", "E1")
                .queryParam("auteur", "systeme")
                .when()
                .get("/api/historique")
                .then()
                .statusCode(200)
                .body("size()", greaterThan(0))
                .body("acteur", everyItem(equalTo("SYSTEME")));
        given().header("X-Edition-Id", "E1")
                .queryParam("auteur", "personne-de-ce-nom")
                .when()
                .get("/api/historique")
                .then()
                // Not a 400: a refusal would tell which account ids exist elsewhere.
                .statusCode(200)
                .body("size()", equalTo(0));
        // A known identity with no line in this edition is an empty answer, not a refusal.
        given().header("X-Edition-Id", "E1")
                .queryParam("auteur", "mcp")
                .queryParam("nature", "exports")
                .when()
                .get("/api/historique")
                .then()
                .statusCode(200)
                .body("acteur", everyItem(equalTo("ASSISTANT")));
    }

    @Test
    void theFicheFilterSelectsOneRecordsLinesInTheDatabaseAndRefusesAnUnknownEntity() {
        String id = given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body("""
                        {"prenom":"Fiche","nom":"Seule","dateNaissance":"1990-01-01"}""")
                .when()
                .post("/api/animateurs")
                .then()
                .statusCode(200)
                .extract()
                .path("animateur.id");
        given().header("X-Edition-Id", "E1")
                .contentType(ContentType.JSON)
                .body("""
                        {"prenom":"Fiche","nom":"Seule","dateNaissance":"1990-01-01","email":"seule@example.org"}""")
                .when()
                .put("/api/animateurs/" + id)
                .then()
                .statusCode(200);

        given().header("X-Edition-Id", "E1")
                .queryParam("entite", "ANIMATEUR")
                .queryParam("entiteId", id)
                .queryParam("limite", 1)
                .when()
                .get("/api/historique")
                .then()
                .statusCode(200)
                // Newest first: the edit, named by its fields, whatever else the edition holds.
                .body("action", contains("ANIMATEUR_MODIFIE"))
                .body("[0].champs", contains("email"));
        given().header("X-Edition-Id", "E1")
                .queryParam("entite", "ANIMATEUR")
                .queryParam("entiteId", id)
                .when()
                .get("/api/historique")
                .then()
                .statusCode(200)
                .body("size()", equalTo(2))
                .body("entiteId", everyItem(equalTo(id)));
        given().header("X-Edition-Id", "E1")
                .queryParam("entite", "PERSONNE")
                .when()
                .get("/api/historique")
                .then()
                .statusCode(400);

        given().header("X-Edition-Id", "E1").when().delete("/api/animateurs/" + id);
    }

    @Test
    void theAuthorsAreListedAndTheReliableDateOnlyWhenALineIsOlder() {
        editions.executeIn("E1", () -> journal.recordSystemAction("NOTIFICATIONS_ENVOYEES", null));

        // Every line of this database postdates V130: nothing is doubtful, nothing to warn about.
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/historique/auteurs")
                .then()
                .statusCode(200)
                .body("auteurs.valeur", hasItem("systeme"))
                .body("fiableDepuis", nullValue());

        Instant v130 = Arrays.stream(flyway.info().applied())
                .filter(m -> m.getVersion() != null && m.getVersion().isAtLeast("130"))
                .findFirst()
                .orElseThrow()
                .getInstalledOn()
                .toInstant();
        editions.executeIn(
                "E1",
                () -> repository.append(new EntreeJournal(
                        0,
                        v130.minusSeconds(60),
                        Acteur.ADMIN,
                        "admin",
                        "NOTIFICATIONS_ENVOYEES",
                        null,
                        null,
                        List.of(),
                        EntreeJournal.Resultat.SUCCES,
                        null)));

        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/historique/auteurs")
                .then()
                .statusCode(200)
                .body("fiableDepuis", notNullValue());
    }

    /** The name of a key is joined on read, like an account's: never stored, kept after a revocation. */
    @Test
    void aGestureOfANamedKeyCarriesTheKeyNameEvenRevokedAndAnUnknownKeyStaysAnId() {
        var key = apiKeys.create("Assistant bureau", "LECTEUR", List.of("E1"), null)
                .cle();
        String principal = "cle:" + key.id();
        editions.executeIn("E1", () -> {
            for (String id : List.of(principal, "cle:disparue")) {
                repository.append(new EntreeJournal(
                        0,
                        Instant.now(),
                        Acteur.ASSISTANT,
                        id,
                        "NOTIFICATIONS_ENVOYEES",
                        null,
                        null,
                        List.of(),
                        EntreeJournal.Resultat.SUCCES,
                        null));
            }
        });

        for (int pass = 0; pass < 2; pass++) {
            given().header("X-Edition-Id", "E1")
                    .when()
                    .get("/api/historique")
                    .then()
                    .statusCode(200)
                    .body("find { it.acteurId == '" + principal + "' }.acteurNom", equalTo("Assistant bureau"))
                    .body("find { it.acteurId == 'cle:disparue' }.acteurNom", nullValue());
            given().header("X-Edition-Id", "E1")
                    .when()
                    .get("/api/historique/auteurs")
                    .then()
                    .statusCode(200)
                    .body("auteurs.find { it.valeur == '" + principal + "' }.nom", equalTo("Assistant bureau"));
            apiKeys.revoke(key.id());
        }
    }
}
