package dev.sylvain.planning.api;

import static dev.sylvain.planning.OidcTests.token;
import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.sylvain.planning.OidcTests;
import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.Edition;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.service.EditionContext;
import dev.sylvain.planning.service.compte.Compte;
import dev.sylvain.planning.service.compte.CompteService;
import dev.sylvain.planning.service.compte.RoleHabilitation;
import dev.sylvain.planning.service.edition.EditionService;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import dev.sylvain.planning.service.solve.SolverJobService;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;

/**
 * The canary net of the lecteur right (ADR 0099): a lecteur of {@code E1} calls
 * every route the published contract lists. No write gets through (403 on every
 * non-{@code GET}, but the PDF and ICS renders), no raw export either, and the
 * instance's routes stay closed — whoever wrote the route and however it
 * answers, which is what no per-route test promises for the next one.
 */
@QuarkusTest
@TestProfile(OidcTests.Profil.class)
class LecteurCanariTest {

    /** Routes answered to anybody (a token is their credential) or to another role's prefix: not this net's. */
    private static final List<String> HORS_PERIMETRE = List.of(
            "/api/auth/",
            "/api/espace-animateur/",
            "/api/abonnements/",
            "/api/mural/",
            "/api/config",
            "/api/branding",
            "/api/mentions-legales",
            "/api/responsable/",
            "/api/rh/",
            "/api/mon-compte/",
            "/api/jobs/stream");

    /** The renders the lecteur is allowed to ask for (the only open non-GET). */
    private static final String RENDUS = "/api/planning/export/";

    @Inject
    CompteService comptes;

    @Inject
    EditionService editions;

    @Inject
    EditionContext editionContext;

    @Inject
    ReferenceDataService referenceData;

    /**
     * An animateur of E1 holding an espace token and a phone number, neither of which any response read by a
     * lecteur may carry: the number is the administrator's and the organiser's to read, no one else's.
     */
    private record Tokened(String id, String token) {}

    private static final String TELEPHONE = "+33 6 98 76 54 31";

    private static final String EMAIL = "canari.lecteur@example.org";

    /** A birth date no other fixture uses, so finding it anywhere is finding this animateur's. */
    private static final LocalDate NAISSANCE = LocalDate.of(1987, 3, 29);

    /** What a lecteur never reads of an animateur, by what it is (the label of the failure). */
    private static final Map<String, String> IDENTITE =
            Map.of("téléphone", TELEPHONE, "e-mail", EMAIL, "date de naissance", NAISSANCE.toString());

    private Tokened tokenedAnimateur() {
        return editionContext.executeIn("E1", () -> {
            Animateur fiche = new Animateur(null, "Jeton", "Lecteur", NAISSANCE, false);
            fiche.setTelephone(TELEPHONE);
            fiche.setEmail(EMAIL);
            Animateur animateur = referenceData.createAnimateur(fiche);
            return new Tokened(animateur.getId(), referenceData.regenerateAnimateurToken(animateur.getId()));
        });
    }

    private String bearerOf(String email) {
        return token("s-" + UUID.randomUUID(), email, true);
    }

    private String bearer(RoleHabilitation role, String editionId) {
        String email = "lecteur-" + UUID.randomUUID() + "@example.org";
        Compte compte = comptes.create(email, null);
        comptes.grant(compte.id(), role, editionId, null);
        return bearerOf(email);
    }

    @Test
    void aLecteurReadsButNothingElseGetsThrough() throws Exception {
        String lecteur = bearer(RoleHabilitation.LECTEUR, "E1");
        Tokened tokened = tokenedAnimateur();
        try {
            sweep(lecteur, tokened);
        } finally {
            editionContext.executeIn("E1", () -> referenceData.deleteAnimateur(tokened.id()));
        }
    }

    @Inject
    dev.sylvain.planning.service.espace.StandClosureService closures;

    @Inject
    dev.sylvain.planning.service.espace.JourJClock clock;

    @Inject
    dev.sylvain.planning.service.solve.PlanningPersistenceService persistence;

    /**
     * The people a closure frees are listed with their number to the organiser, and without it to a lecteur:
     * the sweep above sees no closure in its data, so one is made here.
     */
    @Test
    void aClosureListsThePhoneOfTheFreedToTheOrganiserOnly() throws Exception {
        io.quarkus.test.junit.QuarkusMock.installMockForType(
                new dev.sylvain.planning.config.DevMode() {
                    @Override
                    public boolean isActive() {
                        return true;
                    }
                },
                dev.sylvain.planning.config.DevMode.class);
        LocalDate jour = LocalDate.of(2031, 5, 6);
        Tokened tokened = tokenedAnimateur();
        String lecteur = bearer(RoleHabilitation.LECTEUR, "E1");
        String organisateur = bearer(RoleHabilitation.ORGANISATEUR, "E1");
        try {
            editionContext.executeIn("E1", () -> {
                var stand = new Stand("LEC-S1", "Stand lecteur", Set.of(), 1, 1, false);
                var creneau = new Creneau(9731L, 1, jour, LocalTime.of(14, 0), LocalTime.of(18, 0));
                var animateur = referenceData.listAnimateurs().stream()
                        .filter(a -> a.getId().equals(tokened.id()))
                        .findFirst()
                        .orElseThrow();
                var poste = new PosteAffectation("LEC-P1", stand, creneau);
                poste.setAnimateur(animateur);
                persistence.persist(new PlanningEvenement(jour, List.of(animateur), List.of(poste)));
                clock.setMocked(jour, LocalTime.of(13, 0));
                closures.close(new dev.sylvain.planning.service.espace.StandClosureService.ClosureRequest(
                        List.of("LEC-S1"), "Orage"));
                return null;
            });

            String lu = given().header("X-Edition-Id", "E1")
                    .header("Authorization", lecteur)
                    .get("/api/jour-j/fermetures")
                    .then()
                    .statusCode(200)
                    .extract()
                    .asString();
            assertThat(lu).contains(tokened.id()).doesNotContain(TELEPHONE);
            assertThat(given().header("X-Edition-Id", "E1")
                            .header("Authorization", organisateur)
                            .get("/api/jour-j/fermetures")
                            .asString())
                    .contains(TELEPHONE);
            // With a plan in place, every read again: the closures and Aujourd'hui name people.
            sweep(lecteur, tokened);
        } finally {
            clock.setMocked(null, null);
            editionContext.executeIn("E1", () -> {
                persistence.persist(new PlanningEvenement(jour, List.of(), List.of()));
                referenceData.deleteStand("LEC-S1");
                referenceData.deleteCreneaux(List.of(9731L));
                referenceData.deleteAnimateur(tokened.id());
                return null;
            });
        }
    }

    /**
     * The home screen reads the coherence checklist inside the edition state: it is worded for each
     * caller, so a lecteur's never carries the line counting the fiches without a phone, while the
     * organiser's does, and each caller's counts are those of its own lines.
     */
    @Test
    void theChecklistInTheEditionStateIsWordedForEachCaller() {
        Tokened tokened = tokenedAnimateur();
        String sansTelephone = editionContext.executeIn(
                "E1",
                () -> referenceData
                        .createAnimateur(new Animateur(null, "Sans", "Telephone", NAISSANCE, false))
                        .getId());
        String lecteur = bearer(RoleHabilitation.LECTEUR, "E1");
        String organisateur = bearer(RoleHabilitation.ORGANISATEUR, "E1");
        try {
            JsonNode deLecteur = coherenceOf(lecteur);
            JsonNode dOrganisateur = coherenceOf(organisateur);

            assertThat(codes(dOrganisateur)).contains("ANIMATEURS_SANS_TELEPHONE");
            assertThat(codes(deLecteur)).doesNotContain("ANIMATEURS_SANS_TELEPHONE");
            for (JsonNode coherence : List.of(deLecteur, dOrganisateur)) {
                for (String count : List.of("bloquants", "aVerifier", "informations")) {
                    assertThat(coherence.get(count).asInt())
                            .as(count)
                            .isEqualTo(coherence.get("report").get(count).asInt());
                }
            }
        } finally {
            editionContext.executeIn("E1", () -> {
                referenceData.deleteAnimateur(sansTelephone);
                referenceData.deleteAnimateur(tokened.id());
                return null;
            });
        }
    }

    private static JsonNode coherenceOf(String bearer) {
        String body = given().header("X-Edition-Id", "E1")
                .header("Authorization", bearer)
                .get("/api/editions/courant/etat")
                .then()
                .statusCode(200)
                .extract()
                .asString();
        try {
            return new ObjectMapper().readTree(body).get("coherence");
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<String> codes(JsonNode coherence) {
        List<String> codes = new ArrayList<>();
        coherence
                .get("report")
                .get("anomalies")
                .forEach(issue -> codes.add(issue.get("code").asText()));
        return codes;
    }

    /** A lecteur key is swept by the very net of the lecteur account (ADR 0136): the same routes, the same refusals. */
    @Inject
    dev.sylvain.planning.service.apikey.ApiKeyService apiKeys;

    @Test
    void aLecteurKeyIsSweptLikeALecteurAccount() throws Exception {
        String key = apiKeys.create("balayage", "LECTEUR", List.of("E1"), null).valeur();
        Tokened tokened = tokenedAnimateur();
        try {
            sweep(request -> request.header("X-Api-Key", key), tokened);
        } finally {
            editionContext.executeIn("E1", () -> referenceData.deleteAnimateur(tokened.id()));
        }
    }

    private void sweep(String lecteur, Tokened tokened) throws Exception {
        sweep(request -> request.header("Authorization", lecteur), tokened);
    }

    private void sweep(
            java.util.function.UnaryOperator<io.restassured.specification.RequestSpecification> as, Tokened tokened)
            throws Exception {
        List<String> fuites = new ArrayList<>();
        Map<String, List<String>> identites = new java.util.TreeMap<>();
        JsonNode paths = new ObjectMapper()
                .readTree(Files.readString(Path.of("docs/schema/openapi.json")))
                .get("paths");
        List<String> ecritures = new ArrayList<>();
        int refusees = 0;
        int lues = 0;
        for (var it = paths.fields(); it.hasNext(); ) {
            var route = it.next();
            String chemin = route.getKey();
            if (HORS_PERIMETRE.stream().anyMatch(chemin::startsWith)) {
                continue;
            }
            String url = chemin.replaceAll("\\{[^}]+}", "1");
            for (var verbs = route.getValue().fieldNames(); verbs.hasNext(); ) {
                String verb = verbs.next();
                if (!Set.of("post", "put", "patch", "delete").contains(verb)) {
                    continue;
                }
                Response reponse = as.apply(given().header("X-Edition-Id", "E1"))
                        .contentType("application/json")
                        .body("{}")
                        .request(verb.toUpperCase(), url);
                int code = reponse.statusCode();
                // 415 / 404: the router refused before the route was reached (a multipart body, an id
                // that is no number) — nothing ran either way.
                if (code == 403) {
                    refusees++;
                } else if (!chemin.startsWith(RENDUS) && code != 415 && code != 404) {
                    ecritures.add(verb + " " + chemin + " -> " + code);
                }
            }
            if (route.getValue().has("get") && !chemin.equals("/api/jobs/stream")) {
                String lu = as.apply(given().header("X-Edition-Id", "E1"))
                        .get(chemin.replace("{id}", tokened.id()).replaceAll("\\{[^}]+}", "1"))
                        .asString();
                if (lu.contains(tokened.token())) {
                    fuites.add(chemin);
                }
                IDENTITE.forEach((quoi, valeur) -> {
                    if (lu.contains(valeur)) {
                        identites.computeIfAbsent(quoi, k -> new ArrayList<>()).add(chemin);
                    }
                });
                lues++;
            }
        }
        assertThat(fuites)
                .as("réponses lues par un lecteur qui portent un jeton d'espace")
                .isEmpty();
        assertThat(identites)
                .as(
                        "réponses lues par un lecteur qui portent le téléphone, l'e-mail ou la date de naissance d'un animateur")
                .isEmpty();
        // The same reads by an organiser still carry them: the mask is the lecteur's, not everyone's.
        String organisateur = bearer(RoleHabilitation.ORGANISATEUR, "E1");
        assertThat(given().header("X-Edition-Id", "E1")
                        .header("Authorization", organisateur)
                        .get("/api/animateurs")
                        .asString())
                .contains(tokened.token())
                .contains(IDENTITE.values());
        assertThat(given().header("X-Edition-Id", "E1")
                        .header("Authorization", organisateur)
                        .get("/api/jour-j")
                        .asString())
                .contains(TELEPHONE);
        assertThat(ecritures).as("routes d'écriture que le lecteur atteint").isEmpty();
        assertThat(refusees).as("écritures refusées en 403").isGreaterThan(100);
        assertThat(lues).as("routes lues").isGreaterThan(50);
    }

    /** The PDFs of an archive, as the text of their pages, in one string. */
    private static String pdfTexts(byte[] zip) throws Exception {
        StringBuilder texts = new StringBuilder();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (ZipEntry entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                if (entry.getName().endsWith(".pdf")) {
                    // PDFBox reads the text of the tagged HTML documents.
                    try (PDDocument pdf = Loader.loadPDF(in.readAllBytes())) {
                        texts.append(new PDFTextStripper().getText(pdf)).append('\n');
                    }
                }
            }
        }
        return texts.toString();
    }

    @Test
    void theArchivesRenderedForALecteurCarryNoEspaceLink() throws Exception {
        Tokened tokened = tokenedAnimateur();
        try {
            String lecteur = bearer(RoleHabilitation.LECTEUR, "E1");
            String organisateur = bearer(RoleHabilitation.ORGANISATEUR, "E1");
            for (String archive : List.of("/api/planning/export/pdf/all", "/api/planning/export/bundle/all")) {
                byte[] pourLecteur = given().header("X-Edition-Id", "E1")
                        .header("Authorization", lecteur)
                        .get(archive)
                        .then()
                        .statusCode(200)
                        .extract()
                        .asByteArray();
                String texteLecteur = pdfTexts(pourLecteur);
                assertThat(texteLecteur).as(archive).contains("Jeton");
                assertThat(texteLecteur).as(archive).doesNotContain(tokened.token());
                assertThat(new String(pourLecteur, java.nio.charset.StandardCharsets.ISO_8859_1))
                        .as(archive)
                        .doesNotContain(tokened.token());

                byte[] pourOrganisateur = given().header("X-Edition-Id", "E1")
                        .header("Authorization", organisateur)
                        .get(archive)
                        .then()
                        .statusCode(200)
                        .extract()
                        .asByteArray();
                assertThat(pdfTexts(pourOrganisateur)).as(archive).contains(tokened.token());
            }
        } finally {
            editionContext.executeIn("E1", () -> referenceData.deleteAnimateur(tokened.id()));
        }
    }

    @Test
    void theReadsAndTheRendersStayOpenAndTheRawExportsAreClosed() {
        String lecteur = bearer(RoleHabilitation.LECTEUR, "E1");
        for (String ouverte : List.of("/api/stands", "/api/animateurs", "/api/planning/persisted", "/api/historique")) {
            assertThat(given().header("X-Edition-Id", "E1")
                            .header("Authorization", lecteur)
                            .get(ouverte)
                            .statusCode())
                    .as(ouverte)
                    .isLessThan(300);
        }
        for (String fermee : List.of(
                "/api/planning/equite/export",
                "/api/exports/archive-evenement",
                "/api/planning/export-scenario",
                "/api/reference-data/export-csv",
                "/api/planning/hours/export",
                "/api/comptes")) {
            assertThat(given().header("X-Edition-Id", "E1")
                            .header("Authorization", lecteur)
                            .get(fermee)
                            .statusCode())
                    .as(fermee)
                    .isEqualTo(403);
        }
        // The archives of Diffuser › Documents, rendered from the persisted plan, are PDF too.
        for (String archive : List.of("/api/planning/export/bundle/all", "/api/planning/export/pdf/all")) {
            assertThat(given().header("X-Edition-Id", "E1")
                            .header("Authorization", lecteur)
                            .get(archive)
                            .statusCode())
                    .as(archive)
                    .isNotEqualTo(403);
        }
        // A render passes the filter (it answers 400: no body to render, not 403).
        assertThat(given().header("X-Edition-Id", "E1")
                        .header("Authorization", lecteur)
                        .contentType("application/json")
                        .post("/api/planning/export/ics/all")
                        .statusCode())
                .isNotEqualTo(403);
    }

    @Inject
    SolverJobService solverJobs;

    /**
     * A job and an indicators row are reached by their id, whatever edition the header names: writing in one's
     * own edition must not open those of the edition one only reads.
     */
    @Test
    void aHeaderNamingAnotherEditionDoesNotOpenTheRowsOfTheOneRead() {
        String autre = editions.create(new Edition(null, "LECTEUR-" + UUID.randomUUID(), false, null))
                .getId();
        try {
            Awaitility.await()
                    .atMost(Duration.ofSeconds(60))
                    .until(() -> solverJobs.findActive().isEmpty());
            var poste = new PosteAffectation(
                    "LEC-P2",
                    new Stand("LEC-S2", "Stand lu", Set.of(), 1, 1, false),
                    new Creneau(9732L, 1, LocalDate.of(2031, 5, 7), LocalTime.of(9, 0), LocalTime.of(12, 0)));
            var probleme = new PlanningEvenement(
                    LocalDate.of(2031, 5, 7),
                    List.of(new Animateur("LEC-A2", "P", "N", NAISSANCE, false)),
                    List.of(poste));
            String jobId = editionContext
                    .executeIn("E1", () -> solverJobs.submitSolve(probleme, 1L))
                    .getId();
            Awaitility.await()
                    .atMost(Duration.ofSeconds(60))
                    .until(() -> solverJobs.findActive().isEmpty());

            String email = "mixte-" + UUID.randomUUID() + "@example.org";
            Compte compte = comptes.create(email, null);
            comptes.grant(compte.id(), RoleHabilitation.LECTEUR, "E1", null);
            comptes.grant(compte.id(), RoleHabilitation.ORGANISATEUR, autre, null);
            String mixte = bearerOf(email);
            var lignes = given().header("X-Edition-Id", autre)
                    .header("Authorization", mixte)
                    .get("/api/mesures-edition/indicateurs")
                    .jsonPath();
            // Read, by right: the row of the solve just run in E1.
            long ligne = lignes.getLong("find { it.editionId == 'E1' }.id");

            for (var refus : Map.of(
                            "/api/jobs/" + jobId + "/cancel", "POST",
                            "/api/jobs/" + jobId, "DELETE",
                            "/api/mesures-edition/indicateurs/" + ligne, "DELETE")
                    .entrySet()) {
                assertThat(given().header("X-Edition-Id", autre)
                                .header("Authorization", mixte)
                                .request(refus.getValue(), refus.getKey())
                                .statusCode())
                        .as(refus.getValue() + " " + refus.getKey())
                        .isEqualTo(404);
            }

            // Still there, and the organiser of E1 does remove them.
            String organisateur = bearer(RoleHabilitation.ORGANISATEUR, "E1");
            for (String route : List.of("/api/jobs/" + jobId, "/api/mesures-edition/indicateurs/" + ligne)) {
                assertThat(given().header("X-Edition-Id", "E1")
                                .header("Authorization", organisateur)
                                .delete(route)
                                .statusCode())
                        .as(route)
                        .isEqualTo(204);
            }
        } finally {
            editions.delete(autre);
        }
    }

    /** One account, two rights: the lecteur's refusal stops at the edition it reads. */
    @Test
    void aLecteurOfOneEditionIsAnOrganiserOfAnotherAndOnlyThereWrites() {
        String autre = editions.create(new Edition(null, "LECTEUR-" + UUID.randomUUID(), false, null))
                .getId();
        try {
            String email = "mixte-" + UUID.randomUUID() + "@example.org";
            Compte compte = comptes.create(email, null);
            comptes.grant(compte.id(), RoleHabilitation.LECTEUR, "E1", null);
            comptes.grant(compte.id(), RoleHabilitation.ORGANISATEUR, autre, null);
            String bearer = bearerOf(email);

            assertThat(given().header("X-Edition-Id", "E1")
                            .header("Authorization", bearer)
                            .delete("/api/stands/inconnu")
                            .statusCode())
                    .isEqualTo(403);
            assertThat(given().header("X-Edition-Id", autre)
                            .header("Authorization", bearer)
                            .delete("/api/stands/inconnu")
                            .statusCode())
                    .isNotEqualTo(403);
            // Both are read; a third one is neither read nor written.
            assertThat(given().header("X-Edition-Id", "E1")
                            .header("Authorization", bearer)
                            .get("/api/stands")
                            .statusCode())
                    .isEqualTo(200);
            // No edition designated: judged on the rights that cover every edition, and this one has none.
            assertThat(given().header("Authorization", bearer)
                            .delete("/api/stands/inconnu")
                            .statusCode())
                    .isEqualTo(403);
            // The session says it per edition, which is what the screen's read-only follows.
            assertThat(given().header("X-Edition-Id", "E1")
                            .header("Authorization", bearer)
                            .get("/api/auth/me")
                            .jsonPath()
                            .getBoolean("lectureSeule"))
                    .isTrue();
            assertThat(given().header("X-Edition-Id", autre)
                            .header("Authorization", bearer)
                            .get("/api/auth/me")
                            .jsonPath()
                            .getBoolean("lectureSeule"))
                    .isFalse();
            // No edition outside the account's rights is ever named to it.
            assertThat(given().header("X-Edition-Id", autre)
                            .header("Authorization", bearer)
                            .get("/api/editions")
                            .jsonPath()
                            .getList("id", String.class))
                    .containsExactlyInAnyOrder("E1", autre);
        } finally {
            editions.delete(autre);
        }
    }

    /** The other doors keep their own rules: a lecteur logs out, and its RH right still writes the contacts. */
    @Test
    void theLecteurRefusalStaysOnTheOrganisersDoor() {
        String email = "lecteur-rh-" + UUID.randomUUID() + "@example.org";
        Compte compte = comptes.create(email, null);
        comptes.grant(compte.id(), RoleHabilitation.LECTEUR, "E1", null);
        comptes.grant(compte.id(), RoleHabilitation.RH, "E1", null);
        String bearer = bearerOf(email);

        assertThat(given().header("X-Edition-Id", "E1")
                        .header("Authorization", bearer)
                        .contentType("application/json")
                        .body("{}")
                        .put("/api/rh/editions/E1/contacts/inconnu")
                        .statusCode())
                .as("contacts written by the RH right")
                .isNotEqualTo(403);
        assertThat(given().header("Authorization", bearer)
                        .post("/api/auth/logout")
                        .statusCode())
                .as("logout")
                .isLessThan(300);
    }

    /** A lecteur right names an edition: « all of them » is refused when granted. */
    @Test
    void aLecteurRightNamesAnEdition() {
        String email = "sans-" + UUID.randomUUID() + "@example.org";
        Compte compte = comptes.create(email, null);
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> comptes.grant(compte.id(), RoleHabilitation.LECTEUR, null, null))
                .hasMessageContaining("porte une édition");
    }
}
