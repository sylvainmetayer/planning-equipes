package dev.sylvain.planning.api;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.startsWith;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.ConsigneEdition;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.service.consigne.ConsigneRepository;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import dev.sylvain.planning.service.solve.PlanningPersistenceService;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The timeslot endpoint's refusals — what it answers to a request it cannot
 * write, and what it must keep accepting.
 */
@QuarkusTest
class CreneauResourceTest {

    @Inject
    ConsigneRepository consignes;

    @Inject
    ReferenceDataService referenceData;

    @Inject
    PlanningPersistenceService persistence;

    private static int countCreneaux() {
        return given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/creneaux")
                .then()
                .statusCode(200)
                .extract()
                .path("size()");
    }

    /**
     * A missing hour used to reach the {@code NOT NULL} column and come back as
     * a 500 with a Sentry alert: a bug's treatment for a bad request.
     */
    @Test
    void unCreneauSansHeureDeFinEstRefuseSansRienEcrire() {
        int avant = countCreneaux();

        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body("""
                        {
                          "date":"2030-01-03",
                          "heureDebut":"18:00:00"
                        }
                        """)
                .when()
                .post("/api/creneaux")
                .then()
                .statusCode(400)
                .body("message", containsString("heure de fin"));

        assertThat(countCreneaux()).isEqualTo(avant);
    }

    @Test
    void unCreneauSansDateEstRefuse() {
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body("""
                        {
                          "heureDebut":"18:00:00",
                          "heureFin":"22:00:00"
                        }
                        """)
                .when()
                .post("/api/creneaux")
                .then()
                .statusCode(400);
    }

    @Test
    void viderUnCreneauExistantParUnePutEstRefuse() {
        Object id = createCreneauNuit();
        try {
            given().header("X-Edition-Id", "E1")
                    .contentType("application/json")
                    .body("""
                            {
                              "heureDebut":"20:00:00",
                              "heureFin":"00:00:00"
                            }
                            """)
                    .when()
                    .put("/api/creneaux/" + id)
                    .then()
                    .statusCode(400);
        } finally {
            given().header("X-Edition-Id", "E1")
                    .when()
                    .delete("/api/creneaux/" + id)
                    .then()
                    .statusCode(204);
        }
    }

    /**
     * The case the validation must never catch: an end at or before the start is
     * how the domain writes a timeslot running past midnight — 20:00→00:00 is
     * 240 minutes, not an empty interval.
     */
    @Test
    void unCreneauDeNuitEstAccepteEtReluTelQuel() {
        Object id = createCreneauNuit();
        try {
            given().header("X-Edition-Id", "E1")
                    .when()
                    .get("/api/creneaux")
                    .then()
                    .statusCode(200)
                    .body("find { it.id == " + id + " }.heureDebut", startsWith("20:00"))
                    .body("find { it.id == " + id + " }.heureFin", startsWith("00:00"))
                    .body("find { it.id == " + id + " }.date", equalTo("2030-01-04"));
        } finally {
            given().header("X-Edition-Id", "E1")
                    .when()
                    .delete("/api/creneaux/" + id)
                    .then()
                    .statusCode(204);
        }
    }

    /**
     * Deleting a timeslot a persisted plan still occupies used to come back as
     * a 500: {@code poste_affectation} is the one table referencing
     * {@code creneau} whose foreign key neither cascades nor nulls out, so the
     * database refused the delete and nobody caught it.
     *
     * <p>It bit the test suite before it bit a user — a class wiping the grid
     * to start from a deterministic state failed whenever an earlier test had
     * left a plan behind — but the endpoint was just as broken for anyone
     * clearing a grid after a solve.</p>
     */
    @Test
    void supprimerUnCreneauEmporteLesPostesQuiLOccupaient() {
        long creneauId = 9401L;
        Creneau creneau = new Creneau(creneauId, 1, LocalDate.of(2030, 6, 1), LocalTime.of(9, 0), LocalTime.of(12, 0));
        Stand stand = new Stand("CRN-S1", "Stand du test", Set.of(), 1, 1, false);
        Animateur animateur = new Animateur("CRN-A1", "Alice", "Martin", LocalDate.of(1990, 1, 1), false);
        PosteAffectation poste = new PosteAffectation("CRN-P1", stand, creneau);
        poste.setAnimateur(animateur);
        try {
            persistence.persist(new PlanningEvenement(creneau.getDate(), List.of(animateur), List.of(poste)));
            assertThat(persistence.loadPersistedPlanning().getPostes())
                    .anyMatch(p -> p.getCreneau() != null && p.getCreneau().getId() == creneauId);

            assertThat(referenceData.deleteCreneaux(List.of(creneauId))).isEqualTo(1);

            assertThat(referenceData.listCreneaux()).noneMatch(c -> c.getId() == creneauId);
            // The seat goes with the slot it was scheduled on, and only it.
            assertThat(persistence.loadPersistedPlanning().getPostes())
                    .noneMatch(p -> p.getCreneau() != null && p.getCreneau().getId() == creneauId);
        } finally {
            // The plan goes first, and unconditionally: should the delete under
            // test fail, its seat would still reference the stand and the
            // cleanup would throw in turn, reporting "Failed to delete CRN-S1"
            // over the real cause.
            persistence.persist(new PlanningEvenement(creneau.getDate(), List.of(), List.of()));
            referenceData.deleteCreneaux(List.of(creneauId));
            referenceData.deleteStand("CRN-S1");
            referenceData.deleteAnimateur("CRN-A1");
        }
    }

    private static Object createCreneauNuit() {
        return given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body("""
                        {
                          "date":"2030-01-04",
                          "heureDebut":"20:00:00",
                          "heureFin":"00:00:00"
                        }
                        """)
                .when()
                .post("/api/creneaux")
                .then()
                .statusCode(200)
                .body("creneau.id", notNullValue())
                .body("avertissements", notNullValue())
                .extract()
                .path("creneau.id");
    }

    /* ------------------------ The grid as a whole ------------------------ */

    private static final String REGLE_SEMAINE = """
            {
              "jours":"JOURS_SEMAINE",
              "dateDebut":"2031-03-03",
              "dateFin":"2031-03-09",
              "joursSemaine":["MONDAY","TUESDAY","WEDNESDAY","THURSDAY","FRIDAY"],
              "fenetres":[{"heureDebut":"09:00:00","heureFin":"12:00:00"},{"heureDebut":"14:00:00","heureFin":"18:00:00"}]
            }
            """;

    /** The preview is the whole point of a rule that writes dozens of rows at once: it must write none. */
    @Test
    void lApercuDUneRecurrenceNEcritRien() {
        int avant = countCreneaux();

        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(generation("recurrence", REGLE_SEMAINE))
                .when()
                .post("/api/generateur-creneaux/apercu")
                .then()
                .statusCode(200)
                .body("nombreGeneres", equalTo(10))
                .body("creneaux.size()", equalTo(10))
                .body("controle.anomalies.type", org.hamcrest.Matchers.hasItem("TROU_DANS_LA_JOURNEE"));

        assertThat(countCreneaux()).isEqualTo(avant);
    }

    @Test
    void uneRecurrenceAjouteSesCreneauxEtUneRepetitionEstSignaleeEnDoublon() {
        int avant = countCreneaux();

        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(generation("recurrence", REGLE_SEMAINE))
                .when()
                .post("/api/generateur-creneaux/application")
                .then()
                .statusCode(200)
                .body("nombreGeneres", equalTo(10))
                .body("creneaux[0].id", notNullValue());
        assertThat(countCreneaux()).isEqualTo(avant + 10);

        // Added, never replaced: the same rule again doubles the rows, and the verdict says so.
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(generation("recurrence", REGLE_SEMAINE))
                .when()
                .post("/api/generateur-creneaux/application")
                .then()
                .statusCode(200)
                .body("controle.anomalies.find { it.type == 'DOUBLON' }.severite", equalTo("ERREUR"));

        // Cleaned up so the other tests of the class keep their counts.
        List<Integer> ids = given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/creneaux")
                .then()
                .extract()
                .jsonPath()
                .getList("findAll { it.date.startsWith('2031-03') }.id", Integer.class);
        for (Integer id : ids) {
            given().header("X-Edition-Id", "E1")
                    .when()
                    .delete("/api/creneaux/" + id)
                    .then()
                    .statusCode(204);
        }
    }

    @Test
    void uneRecurrenceMalFormeeEstRefusee() {
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(generation("recurrence", """
                        {"jours":"DATES","dates":[],"fenetres":[{"heureDebut":"09:00:00","heureFin":"12:00:00"}]}
                        """))
                .when()
                .post("/api/generateur-creneaux/apercu")
                .then()
                .statusCode(400)
                .body("message", containsString("DATES"));
    }

    /**
     * The verdict takes no mode: there is one reading of a grid left, so the
     * endpoint that used to demand AMPLITUDES or VACATIONS simply reports.
     */
    @Test
    void leControleRendUnVerdictSansQuAucunModeSoitDemande() {
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/creneaux/controle")
                .then()
                .statusCode(200)
                .body("nombreCreneaux", notNullValue())
                .body("$", not(hasKey("mode")));
    }

    @Test
    void leDiagnosticDecritLaGrilleSansTrancher() {
        given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/creneaux/diagnostic")
                .then()
                .statusCode(200)
                .body("nombreCreneaux", notNullValue())
                .body("explication", notNullValue());
    }

    /* ------------------------ Derived from the stands ------------------------ */

    private static final String DERIVATION = """
            {"dateDebut":"2032-05-03","dateFin":"2032-05-04","heureFermeture":"20:00:00","remplacer":false}
            """;

    /** Creates a stand open on {@code fenetres} on each day of {@link #DERIVATION}, and returns the id the application gave it. */
    private String standOuvertSur(String nom, String fenetres) {
        String ouvertures = java.util.stream.Stream.of("2032-05-03", "2032-05-04")
                .map(jour -> fenetres.replace("{", "{\"mode\":\"OUVERTURE\",\"date\":\"" + jour + "\","))
                .collect(java.util.stream.Collectors.joining(","));
        return given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body("""
                        {"nom":"%s","typologiesProposees":["STRATEGIE"],"effectifMin":1,"effectifMax":1,
                         "reserveMajeurs":false,
                         "plages":[%s]}
                        """.formatted(nom, ouvertures))
                .when()
                .post("/api/stands")
                .then()
                .statusCode(200)
                .extract()
                .path("stand.id");
    }

    @Test
    void theDerivationPreviewWritesNothingAndNamesTheBreaks() {
        String standId = standOuvertSur(
                "DERIV-A", "{\"heureDebut\":\"10:00:00\",\"heureFin\":\"12:00:00\"},{\"heureDebut\":\"14:00:00\"}");
        int avant = countCreneaux();

        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(generation("derivation", DERIVATION))
                .when()
                .post("/api/generateur-creneaux/apercu")
                .then()
                .statusCode(200)
                .body("nombreGeneres", equalTo(4))
                .body("creneaux[0].heureDebut", startsWith("10:00"))
                .body("creneaux[1].heureFin", startsWith("20:00"))
                .body("coupures[0].standIds", org.hamcrest.Matchers.hasItem(standId))
                .body("joursSansFenetre", org.hamcrest.Matchers.empty())
                .body("controle.nombreCreneaux", notNullValue());

        assertThat(countCreneaux()).isEqualTo(avant);
        given().header("X-Edition-Id", "E1")
                .when()
                .delete("/api/stands/" + standId)
                .then()
                .statusCode(204);
    }

    @Test
    void theDerivationAddsTimeslotsOrReplacesTheGrid() {
        String standId = standOuvertSur("DERIV-B", "{\"heureDebut\":\"10:00:00\"}");
        int avant = countCreneaux();

        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(generation("derivation", DERIVATION))
                .when()
                .post("/api/generateur-creneaux/application")
                .then()
                .statusCode(200)
                .body("nombreGeneres", equalTo(2));
        assertThat(countCreneaux()).isEqualTo(avant + 2);

        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(generation("derivation", DERIVATION.replace("\"remplacer\":false", "\"remplacer\":true")))
                .when()
                .post("/api/generateur-creneaux/application")
                .then()
                .statusCode(200);
        // The whole grid is now the derived one: two days, one créneau each.
        assertThat(countCreneaux()).isEqualTo(2);

        given().header("X-Edition-Id", "E1")
                .when()
                .delete("/api/stands/" + standId)
                .then()
                .statusCode(204);
        for (Integer id : given().header("X-Edition-Id", "E1")
                .when()
                .get("/api/creneaux")
                .then()
                .extract()
                .jsonPath()
                .getList("id", Integer.class)) {
            given().header("X-Edition-Id", "E1")
                    .when()
                    .delete("/api/creneaux/" + id)
                    .then()
                    .statusCode(204);
        }
    }

    /** The créneaux a consigne added belong to it: replacing the grid would drop them under its openings. */
    @Test
    void aGridUnderAConsigneIsNotReplaced() {
        String standId = standOuvertSur("DERIV-C", "{\"heureDebut\":\"10:00:00\"}");
        LocalDate jour = LocalDate.of(2032, 5, 3);
        int avant = countCreneaux();
        consignes.save(new ConsigneEdition(
                jour,
                LocalTime.of(12, 0),
                LocalTime.of(16, 0),
                "Arrêté préfectoral",
                null,
                List.of(),
                List.of(),
                List.of(),
                null,
                null,
                null));
        try {
            given().header("X-Edition-Id", "E1")
                    .contentType("application/json")
                    .body(generation("derivation", DERIVATION.replace("\"remplacer\":false", "\"remplacer\":true")))
                    .when()
                    .post("/api/generateur-creneaux/application")
                    .then()
                    .statusCode(400)
                    .body("message", containsString("2032-05-03"));
            assertThat(countCreneaux()).isEqualTo(avant);
        } finally {
            consignes.delete(jour);
            referenceData.deleteStand(standId);
        }
    }

    @Test
    void sansAucuneFenetreLaDerivationEstRefusee() {
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(generation("derivation", DERIVATION))
                .when()
                .post("/api/generateur-creneaux/application")
                .then()
                .statusCode(400)
                .body("message", containsString("rien à dériver"));
    }

    /** A rule or a derivation as the generator takes it: under its source. */
    private static String generation(String part, String json) {
        return "{\"source\":\"" + ("recurrence".equals(part) ? "RECURRENCE" : "STANDS") + "\",\"" + part + "\":" + json
                + "}";
    }
}
