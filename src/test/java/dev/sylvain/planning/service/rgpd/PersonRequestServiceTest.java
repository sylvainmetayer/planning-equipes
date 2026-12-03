package dev.sylvain.planning.service.rgpd;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.EditionContext;
import dev.sylvain.planning.service.edition.EditionService;
import dev.sylvain.planning.service.journal.ConservationJournalRepository;
import dev.sylvain.planning.service.journal.ConservationJournalRepository.Line;
import dev.sylvain.planning.service.rgpd.PersonRequestRepository.Section;
import dev.sylvain.planning.service.rgpd.PersonRequestService.Document;
import dev.sylvain.planning.service.rgpd.PersonRequestService.EditionOutcome;
import dev.sylvain.planning.service.rgpd.PersonRequestService.FicheRef;
import dev.sylvain.planning.service.rgpd.PersonRequestService.IdentityCheck;
import dev.sylvain.planning.service.rgpd.PersonRequestService.PersonCandidate;
import dev.sylvain.planning.service.rgpd.PersonRequestService.PersonOutcome;
import dev.sylvain.planning.service.rgpd.PersonRequestService.PersonPreview;
import dev.sylvain.planning.service.rgpd.PersonRequestService.PersonRequest;
import dev.sylvain.planning.service.rgpd.PersonRequestService.RequesterKind;
import dev.sylvain.planning.service.solve.SolverJobService;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

/**
 * The requests of one person, end to end on a real database (ADR 0146): the search, the preview of
 * both outcomes, the export, the anonymisation and the deletion, on a person present in two
 * editions and seeded in every table that carries them.
 */
@QuarkusTest
class PersonRequestServiceTest {

    /** Unique to the fixture, so that a scan for them cannot hit anybody else. */
    private static final String PRENOM = "Zébulon";

    private static final String NOM = "Quarkenstein";

    private static final String EMAIL = "zebulon.quarkenstein@example.org";

    private static final String TELEPHONE = "0611223344";

    private static final String URGENCE = "Contact Urgence Xylophone";

    private static final String NOTE = "Je pars dimanche chez Xylophone";

    @Inject
    PersonRequestService service;

    @Inject
    PersonRequestRepository repository;

    @Inject
    EditionService editions;

    @Inject
    EditionContext editionContext;

    @Inject
    DataSource dataSource;

    @Inject
    ConservationJournalRepository journal;

    @Inject
    SolverJobService solverJobs;

    private String edition;

    private String other;

    @BeforeEach
    void seedTwoEditions() throws Exception {
        edition = importEdition("Demande personne A " + UUID.randomUUID());
        other = importEdition("Demande personne B " + UUID.randomUUID());
        seed(edition);
    }

    @AfterEach
    void dropTheEditions() {
        attendreSolveurLibre();
        for (String id : List.of(edition, other)) {
            if (id != null) {
                editions.delete(id);
            }
        }
    }

    /* ------------------------------ the search ------------------------------ */

    @Test
    void theSearchProposesTheFichesOfEveryEditionAndNothingMore() {
        List<PersonCandidate> found = service.findCandidates("QUARKENSTEIN  zébulon");

        assertThat(found).extracting(PersonCandidate::editionId).containsExactlyInAnyOrder(edition, other);
        assertThat(found).allSatisfy(candidate -> {
            assertThat(candidate.animateurId()).isEqualTo("A1");
            assertThat(candidate.email()).isEqualTo(EMAIL);
        });
        // An accent and a case do not hide the person; an address finds them too.
        assertThat(service.findCandidates("zebulon.quarkenstein@EXAMPLE.org")).hasSize(2);
        assertThat(service.findCandidates("quarkenstein-inconnu")).isEmpty();
        assertThatThrownBy(() -> service.findCandidates("zé")).isInstanceOf(BusinessError.Invalid.class);
    }

    @Test
    void theSearchReadsEveryEditionThroughItsOwnContextAndAsksWhatTheCallerMaySee() throws IOException {
        String source =
                Files.readString(Path.of("src/main/java/dev/sylvain/planning/service/rgpd/PersonRequestService.java"));
        // Rights first, edition by edition: no query ever runs without an edition designated.
        assertThat(source).contains("editionContext.visibleToCaller(edition.getId())");
        assertThat(source).contains("editionContext.executeIn(edition.getId(), repository::listFiches)");
    }

    /* ------------------------------ the preview ------------------------------ */

    @Test
    void thePreviewShowsBothOutcomesPerEditionAndTheCopiesThatWouldGo() {
        PersonPreview preview = service.preview(List.of(ref(edition), ref(other)));

        assertThat(preview.fiches()).hasSize(2);
        var here = preview.fiches().stream()
                .filter(fiche -> fiche.editionId().equals(edition))
                .findFirst()
                .orElseThrow();
        var seats = here.lines().stream()
                .filter(line -> line.table().equals("poste_affectation"))
                .findFirst()
                .orElseThrow();
        assertThat(seats.lignes()).isEqualTo(2);
        assertThat(seats.anonymisation()).isEqualTo(PersonDataCatalogue.RowFate.KEPT);
        assertThat(seats.suppression()).isEqualTo(PersonDataCatalogue.RowFate.EMPTIED);
        assertThat(here.lines())
                .extracting(PersonRequestService.PreviewLine::table)
                .contains("animateur", "animateur_contact", "verrouillage_planning", "version_plan", "journal_action");
        // The copy holding the person, not the one that does not.
        assertThat(preview.copies()).hasSize(1);
        assertThat(preview.copies().getFirst().editionId()).isEqualTo(edition);
        assertThat(preview.notes())
                .extracting(PersonRequestService.PreviewNote::code)
                .contains("BIRTH_DATE_KEPT", "NIGHTLY_DUMPS", "DOWNLOADED_PAPERS", "FREE_TEXT_NOT_ATTRIBUTABLE");
        // Seeing is changing nothing.
        assertThat(count("animateur_contact", edition)).isEqualTo(1);
    }

    /* -------------------------------- the export -------------------------------- */

    @Test
    void theExportIsOnePdfCoveringEveryTableThePersonIsIn() throws Exception {
        Document document = service.exportData(request(ref(edition), ref(other)), "admin");

        assertThat(document.fileName()).endsWith(".pdf");
        PdfReader reader = new PdfReader(document.content());
        StringBuilder text = new StringBuilder();
        for (int page = 1; page <= reader.getNumberOfPages(); page++) {
            text.append(new PdfTextExtractor(reader).getTextFromPage(page));
        }
        assertThat(text.toString()).contains(PRENOM, NOM, EMAIL, TELEPHONE, URGENCE, NOTE);

        // Each table seeded for the person has its section, and the credentials are not printed.
        Set<String> sections = editionContext.executeIn(
                edition,
                () -> repository.sections("A1", identity()).stream()
                        .map(Section::table)
                        .collect(Collectors.toSet()));
        assertThat(sections)
                .containsAll(List.of(
                        "animateur",
                        "animateur_contact",
                        "poste_affectation",
                        "verrouillage_planning",
                        "demande_echange",
                        "declaration_disponibilite",
                        "declaration_coequipier",
                        "envoi_mail",
                        "confirmation_planning",
                        "espace_acces",
                        "espace_session",
                        "notification_planifiee",
                        "publication_destinataire",
                        "version_plan",
                        "journal_action",
                        "sauvegarde_avant_vidage"));
        assertThat(text.toString()).doesNotContain("code-secret-hash", "session-secret-hash");
        // One line per edition, naming nobody.
        List<Line> lines = journalLines("EXPORT_PERSONNE");
        assertThat(lines).hasSize(2);
        assertNothingIdentifying(lines);
    }

    @Test
    void anExportWithoutTheIdentityCheckIsRefusedAndWritesNothing() {
        long before = journalLines("EXPORT_PERSONNE").size();

        assertThatThrownBy(() -> service.exportData(
                        new PersonRequest(List.of(ref(edition)), RequesterKind.PERSONNE, null), "admin"))
                .isInstanceOf(BusinessError.Invalid.class);

        assertThat(journalLines("EXPORT_PERSONNE")).hasSize((int) before);
    }

    /* ----------------------------- the anonymisation ----------------------------- */

    @Test
    void anonymisationKeepsTheHoursAndLeavesNothingThatIdentifiesThePerson() throws Exception {
        LocalDate born = LocalDate.parse(
                value("SELECT date_naissance::text FROM animateur WHERE edition_id = ? AND id = 'A1'", edition));
        String tokenBefore = value("SELECT access_token FROM animateur WHERE edition_id = ? AND id = 'A1'", edition);
        int seats = count("poste_affectation WHERE animateur_id = 'A1' AND true", edition);
        int competences = count("animateur_competence WHERE animateur_id = 'A1' AND true", edition);

        PersonOutcome outcome = service.anonymise(request(ref(edition)), "admin");

        assertThat(outcome.copiesSupprimees()).isEqualTo(1);
        // What the plan and the equity statistics read stays: the fiche, its hours, its birth date.
        assertThat(value("SELECT prenom || ' ' || nom FROM animateur WHERE edition_id = ? AND id = 'A1'", edition))
                .isEqualTo("Personne A1");
        assertThat(LocalDate.parse(value(
                        "SELECT date_naissance::text FROM animateur WHERE edition_id = ? AND id = 'A1'", edition)))
                .isEqualTo(born);
        assertThat(count("poste_affectation WHERE animateur_id = 'A1' AND true", edition))
                .isEqualTo(seats);
        assertThat(count("animateur_competence WHERE animateur_id = 'A1' AND true", edition))
                .isEqualTo(competences);
        assertThat(count("verrouillage_planning WHERE animateur_id = 'A1' AND true", edition))
                .isEqualTo(1);
        // What names or reaches them goes.
        assertThat(value(
                        "SELECT coalesce(email, '') || coalesce(telephone, '') FROM animateur WHERE edition_id = ? AND id = 'A1'",
                        edition))
                .isEmpty();
        assertThat(value("SELECT access_token FROM animateur WHERE edition_id = ? AND id = 'A1'", edition))
                .isNotEqualTo(tokenBefore);
        assertThat(count("animateur_contact", edition)).isZero();
        assertThat(count("espace_acces", edition)).isZero();
        assertThat(count("espace_session", edition)).isZero();
        assertThat(count("notification_planifiee WHERE animateur_id = 'A1' AND true", edition))
                .isZero();
        // The copy that held them is deleted, the unrelated one stays.
        assertThat(count("sauvegarde_avant_vidage", edition)).isEqualTo(1);
        // Not one value of any table of the edition — snapshots, journal included — still carries them.
        assertNoValueAnywhere(edition, PRENOM, NOM, EMAIL, TELEPHONE, URGENCE, NOTE);
        // The other fiche, not confirmed, is untouched.
        assertThat(value("SELECT nom FROM animateur WHERE edition_id = ? AND id = 'A1'", other))
                .isEqualTo(NOM);
        assertNothingIdentifying(journalLines("ANONYMISATION_PERSONNE"));
        assertThat(journalLines("ANONYMISATION_PERSONNE")).hasSize(1);
    }

    /* ------------------------------- the deletion ------------------------------- */

    @Test
    void deletionLeavesThePlanCoherentAndTakesThePersonOutOfEverySnapshotAndCopy() throws Exception {
        int seatsBefore = count("poste_affectation", edition);
        int othersSeats = count("poste_affectation WHERE animateur_id = 'A2' AND true", edition);

        PersonOutcome outcome = service.erase(request(ref(edition)), "admin");

        assertThat(outcome.copiesSupprimees()).isEqualTo(1);
        assertThat(count("animateur WHERE id = 'A1' AND true", edition)).isZero();
        // The seat is emptied, never removed; the lock is lifted; somebody else's seat is not touched.
        assertThat(count("poste_affectation", edition)).isEqualTo(seatsBefore);
        assertThat(count("poste_affectation WHERE animateur_id = 'A1' AND true", edition))
                .isZero();
        assertThat(count("poste_affectation WHERE animateur_id = 'A2' AND true", edition))
                .isEqualTo(othersSeats);
        assertThat(count("verrouillage_planning WHERE animateur_id = 'A1' AND true", edition))
                .isZero();
        // An adjustment left with one person means nothing and goes; the others lose their reason text.
        assertThat(count("contrainte_animateur WHERE animateur_id = 'A1' AND true", edition))
                .isZero();
        // The published and the saved versions, and the recipients, do not keep them.
        assertThat(count("version_plan WHERE contenu @> '[{\"animateurId\": \"A1\"}]'::jsonb AND true", edition))
                .isZero();
        assertThat(count("version_plan", edition)).isEqualTo(1);
        assertThat(count("publication_destinataire", edition)).isEqualTo(1);
        // The list of teammates another person gave no longer names them.
        assertThat(value(
                        "SELECT coequipiers FROM declaration_coequipier WHERE edition_id = ? AND animateur_id = 'A2'",
                        edition))
                .isEqualTo("A3");
        assertThat(count("sauvegarde_avant_vidage", edition)).isEqualTo(1);
        assertNoValueAnywhere(edition, PRENOM, NOM, EMAIL, TELEPHONE, URGENCE, NOTE);
        // Nothing left in the inventory, but the copy-free fiche of the other edition.
        assertThat(editionContext
                        .executeIn(edition, () -> repository.inventory("A1", identity()))
                        .total())
                .isZero();
        assertThat(count("animateur WHERE id = 'A1' AND true", other)).isEqualTo(1);
        assertNothingIdentifying(journalLines("SUPPRESSION_PERSONNE"));
    }

    @Test
    void anErasureWithoutTheIdentityCheckIsRefusedAndTouchesNothing() {
        assertThatThrownBy(() -> service.erase(
                        new PersonRequest(List.of(ref(edition)), null, IdentityCheck.PIECE_IDENTITE), "admin"))
                .isInstanceOf(BusinessError.Invalid.class);

        assertThat(count("animateur WHERE id = 'A1' AND true", edition)).isEqualTo(1);
    }

    @Test
    void aFicheThatIsGoneOrAnEditionThatIsUnknownIsRefusedWithoutNamingAnybody() {
        assertThatThrownBy(() -> service.preview(List.of(new FicheRef(edition, "A-INCONNU"))))
                .isInstanceOf(BusinessError.NotFound.class)
                .hasMessageNotContaining(NOM);
        assertThatThrownBy(() -> service.preview(List.of(new FicheRef("E-INCONNUE", "A1"))))
                .isInstanceOf(BusinessError.NotFound.class);
        assertThatThrownBy(() -> service.preview(List.of())).isInstanceOf(BusinessError.Invalid.class);
    }

    @Test
    void aSolveHoldingAnEditionRefusesTheErasureBeforeAnythingIsWritten() {
        String jobId = editionContext.executeIn(edition, () -> {
            Animateur animateur = new Animateur("SOLVE-A", "Prenom", "Nom", LocalDate.of(1990, 1, 1), false);
            Stand stand = new Stand("SOLVE-S", "Stand", Set.of(), 1, 1, false);
            Creneau creneau = new Creneau(9701L, 1, LocalDate.of(2030, 8, 3), LocalTime.of(9, 0), LocalTime.of(12, 0));
            PosteAffectation poste = new PosteAffectation("SOLVE-P", stand, creneau);
            poste.setAnimateur(animateur);
            return solverJobs
                    .submitSolve(
                            new PlanningEvenement(LocalDate.of(2030, 8, 3), List.of(animateur), List.of(poste)), 60L)
                    .getId();
        });
        try {
            assertThat(solverJobs.findActive()).isPresent();

            assertThatThrownBy(() -> service.erase(request(ref(edition)), "admin"))
                    .isInstanceOf(SolverJobService.SolverBusyException.class);
            // Refused whichever edition of the request is held: the second one is the busy one here.
            assertThatThrownBy(() -> service.anonymise(request(ref(other), ref(edition)), "admin"))
                    .isInstanceOf(SolverJobService.SolverBusyException.class);

            assertThat(count("animateur WHERE id = 'A1' AND true", edition)).isEqualTo(1);
            assertThat(count("animateur WHERE id = 'A1' AND true", other)).isEqualTo(1);
            // Reading stays open: a preview is not a write.
            assertThat(service.preview(List.of(ref(edition))).fiches()).hasSize(1);
        } finally {
            solverJobs.cancel(jobId);
            attendreSolveurLibre();
        }
    }

    @Test
    void aQueryMatchingTooManyFichesIsRefusedRatherThanCutShort() {
        exec(
                "INSERT INTO animateur (edition_id, id, prenom, nom, date_naissance) SELECT ?, 'Z' || g, 'Zzcommun',"
                        + " 'N' || g, DATE '1990-01-01' FROM generate_series(1, "
                        + (PersonRequestService.MAX_CANDIDATES + 1)
                        + ") g",
                edition);

        assertThatThrownBy(() -> service.findCandidates("zzcommun"))
                .isInstanceOf(BusinessError.Invalid.class)
                .hasMessageContaining("affinez");
    }

    @Test
    void aFailureInOneEditionIsSaidPerEditionAndTheRetryFinishesWithoutFailing() {
        exec("INSERT INTO animateur_contact (edition_id, animateur_id, urgence_nom) VALUES (?, 'A1', 'Autre')", other);
        exec("CREATE OR REPLACE FUNCTION test_refuse_effacement() RETURNS trigger AS $$ BEGIN RAISE EXCEPTION 'refus';"
                + " END $$ LANGUAGE plpgsql");
        exec("CREATE TRIGGER test_refuse BEFORE DELETE ON animateur_contact FOR EACH ROW" + " WHEN (OLD.edition_id = '"
                + other + "') EXECUTE FUNCTION test_refuse_effacement()");
        try {
            PersonOutcome partial = service.erase(request(ref(edition), ref(other)), "admin");

            assertThat(partial.editions())
                    .extracting(EditionOutcome::etat)
                    .containsExactly(PersonRequestService.OutcomeState.DONE, PersonRequestService.OutcomeState.FAILED);
            assertThat(partial.editions().get(1).refus()).isNotBlank().doesNotContain(NOM);
            assertThat(count("animateur WHERE id = 'A1' AND true", edition)).isZero();
            assertThat(count("animateur WHERE id = 'A1' AND true", other)).isEqualTo(1);
        } finally {
            exec("DROP TRIGGER test_refuse ON animateur_contact");
        }

        PersonOutcome retry = service.erase(request(ref(edition), ref(other)), "admin");

        assertThat(retry.editions())
                .extracting(EditionOutcome::etat)
                .containsExactly(
                        PersonRequestService.OutcomeState.ALREADY_DONE, PersonRequestService.OutcomeState.DONE);
        assertThat(count("animateur WHERE id = 'A1' AND true", other)).isZero();
        // Anonymising a fiche that is gone is the same: nothing left to do.
        assertThat(service.anonymise(request(ref(edition)), "admin").editions())
                .extracting(EditionOutcome::etat)
                .containsExactly(PersonRequestService.OutcomeState.ALREADY_DONE);
    }

    /* -------------------------------- fixture -------------------------------- */

    private static FicheRef ref(String editionId) {
        return new FicheRef(editionId, "A1");
    }

    private static PersonRequest request(FicheRef... fiches) {
        return new PersonRequest(List.of(fiches), RequesterKind.REPRESENTANT_LEGAL, IdentityCheck.PIECE_IDENTITE);
    }

    private PersonRequestRepository.Identity identity() {
        return new PersonRequestRepository.Identity(
                "A1",
                Set.of(PersonRequestRepository.Identity.nameKey(PRENOM, NOM)),
                Set.of(EMAIL.toLowerCase(java.util.Locale.ROOT)));
    }

    /** The shipped scenario, with its first animateur turned into the person of this test. */
    private static String scenario(String nom) throws IOException {
        String yaml = Files.readString(Path.of("src/main/resources/scenarios/scenario-complet.yaml"));
        String first = "email: A1@example.org\n    prenom: Nina\n    nom: Blanc\n";
        assertThat(yaml).as("the first animateur of the shipped scenario").contains(first);
        return yaml.replace(first, "email: " + EMAIL + "\n    prenom: " + PRENOM + "\n    nom: " + NOM + "\n")
                .replace("schemaVersion: 7\n", "schemaVersion: 7\nedition:\n  nom: " + nom + "\n");
    }

    private String importEdition(String nom) throws IOException {
        return given().header("X-Edition-Id", "E1")
                .contentType("application/x-yaml; charset=UTF-8")
                .body(scenario(nom).getBytes(StandardCharsets.UTF_8))
                .when()
                .post("/api/reference-data/import-scenario-fichier")
                .then()
                .statusCode(200)
                .extract()
                .path("editionId");
    }

    /** One row of every table that carries the person, in {@code ed}, and a few that carry somebody else. */
    private void seed(String ed) throws Exception {
        String stand = value("SELECT id FROM stand WHERE edition_id = ? ORDER BY id LIMIT 1", ed);
        String creneau = value("SELECT id FROM creneau WHERE edition_id = ? ORDER BY id LIMIT 1", ed);
        String date = value("SELECT date_creneau::text FROM creneau WHERE edition_id = ? ORDER BY id LIMIT 1", ed);
        String debut = value("SELECT heure_debut::text FROM creneau WHERE edition_id = ? ORDER BY id LIMIT 1", ed);
        String fin = value("SELECT heure_fin::text FROM creneau WHERE edition_id = ? ORDER BY id LIMIT 1", ed);
        assertThat(value("SELECT nom FROM animateur WHERE edition_id = ? AND id = 'A1'", ed))
                .isEqualTo(NOM);
        exec("UPDATE animateur SET telephone = '" + TELEPHONE + "' WHERE edition_id = ? AND id = 'A1'", ed);
        for (String id : List.of("PT1", "PT2")) {
            exec(
                    "INSERT INTO poste_affectation (edition_id, id, stand_id, creneau_id, animateur_id) VALUES (?, '"
                            + id + "', '" + stand + "', " + creneau + ", 'A1')",
                    ed);
        }
        exec(
                "INSERT INTO poste_affectation (edition_id, id, stand_id, creneau_id, animateur_id) VALUES (?, 'PT3', '"
                        + stand + "', " + creneau + ", 'A2')",
                ed);
        exec(
                "INSERT INTO verrouillage_planning (edition_id, id, type, animateur_id, creneau_date, creneau_heure_debut,"
                        + " creneau_heure_fin) VALUES (?, 'VT1', 'ANIMATEUR_CRENEAU', 'A1', DATE '" + date + "', TIME '"
                        + debut
                        + "', TIME '" + fin + "')",
                ed);
        exec(
                "INSERT INTO animateur_contact (edition_id, animateur_id, urgence_nom, urgence_telephone) VALUES (?, 'A1', '"
                        + URGENCE + "', '0699999999')",
                ed);
        exec(
                "INSERT INTO declaration_disponibilite (edition_id, id, animateur_id, commentaire, commentaire_admin, statut)"
                        + " VALUES (?, 'D1', 'A1', '" + NOTE + "', '" + NOTE + "', 'EN_ATTENTE')",
                ed);
        exec(
                "INSERT INTO demande_echange (edition_id, id, demandeur_id, cible_id, creneau_id, stand_id, motif)"
                        + " VALUES (?, 'X1', 'A1', 'A2', " + creneau + ", '" + stand + "', '" + NOTE + "')",
                ed);
        exec(
                "INSERT INTO declaration_coequipier (edition_id, id, animateur_id, nature, coequipiers)"
                        + " VALUES (?, 'C1', 'A2', 'COVOITURAGE', E'A1\\nA3')",
                ed);
        exec(
                "INSERT INTO envoi_mail (edition_id, animateur_id, type, statut) VALUES (?, 'A1', 'PLANNING', 'ENVOYE')",
                ed);
        exec("INSERT INTO confirmation_planning (edition_id, animateur_id, statut) VALUES (?, 'A1', 'CONFIRME')", ed);
        exec(
                "INSERT INTO espace_acces (edition_id, animateur_id, code_hash, expire_le, tentatives_restantes)"
                        + " VALUES (?, 'A1', 'code-secret-hash', now() + interval '1 day', 3)",
                ed);
        exec(
                "INSERT INTO espace_session (session_hash, edition_id, animateur_id, expire_le)"
                        + " VALUES ('session-secret-hash', ?, 'A1', now() + interval '1 day')",
                ed);
        exec(
                "INSERT INTO notification_planifiee (edition_id, type, cle, animateur_id, libelle)"
                        + " VALUES (?, 'RELANCE', 'cle-1', 'A1', 'Alerte')",
                ed);
        long snapshot = Long.parseLong(value(
                "INSERT INTO version_plan (edition_id, libelle, contenu) VALUES (?, 'Une version',"
                        + " '[{\"posteId\": \"PT1\", \"standId\": \"" + stand + "\", \"animateurId\": \"A1\"},"
                        + " {\"posteId\": \"PT3\", \"standId\": \"" + stand
                        + "\", \"animateurId\": \"A2\"}]'::jsonb) RETURNING id",
                ed));
        // The blobs of a recipient: the organisation's free comment is the one place a name could sit.
        exec(
                "INSERT INTO publication_destinataire (edition_id, snapshot_id, animateur_id, nom_affiche, email, statut,"
                        + " changements, demandes) VALUES (?, " + snapshot + ", 'A1', '" + PRENOM + " " + NOM + "', '"
                        + EMAIL
                        + "', 'ENVOYE', '[\"Samedi : un stand\"]'::jsonb, '[\"Commentaire : " + NOTE + "\"]'::jsonb)",
                ed);
        exec(
                "INSERT INTO publication_destinataire (edition_id, snapshot_id, animateur_id, nom_affiche, statut,"
                        + " changements, demandes) VALUES (?, " + snapshot + ", 'A2', 'Autre Personne', 'ENVOYE',"
                        + " '[\"Dimanche : un autre stand\"]'::jsonb, '[]'::jsonb)",
                ed);
        exec(
                "INSERT INTO journal_action (edition_id, acteur, acteur_id, action, entite, entite_id, resultat)"
                        + " VALUES (?, 'ADMIN', 'admin', 'ANIMATEUR_MODIFIE', 'ANIMATEUR', 'A1', 'OK')",
                ed);
        // A copy that holds the person, as a wipe would have stored it, and one that does not.
        exec(
                "INSERT INTO sauvegarde_avant_vidage (edition_id, origine, contenu) VALUES (?, 'RESET', ?)",
                ed,
                scenario("Copie de " + ed));
        exec(
                "INSERT INTO sauvegarde_avant_vidage (edition_id, origine, contenu) VALUES (?, 'IMPORT', ?)",
                ed,
                "schemaVersion: 7\nanimateurs: []\n");
    }

    /** Every table carrying the edition: no value of the rows of {@code ed} contains any of the needles. */
    private void assertNoValueAnywhere(String ed, String... needles) throws SQLException {
        List<String> holders = new ArrayList<>();
        try (Connection c = dataSource.getConnection();
                ResultSet tables = c.createStatement()
                        .executeQuery("SELECT table_name FROM information_schema.columns"
                                + " WHERE table_schema = 'public' AND column_name = 'edition_id'")) {
            while (tables.next()) {
                String table = tables.getString(1);
                try (PreparedStatement ps =
                        c.prepareStatement("SELECT t::text FROM " + table + " t WHERE t.edition_id::text = ?")) {
                    ps.setString(1, ed);
                    try (ResultSet rows = ps.executeQuery()) {
                        while (rows.next()) {
                            String row = rows.getString(1);
                            for (String needle : needles) {
                                if (row.contains(needle)) {
                                    holders.add(table + " holds " + needle);
                                }
                            }
                        }
                    }
                }
            }
        }
        assertThat(holders)
                .as("values that still identify the person, by table")
                .isEmpty();
    }

    private void assertNothingIdentifying(List<Line> lines) {
        assertThat(lines).isNotEmpty();
        for (Line line : lines) {
            String all = line.nature() + line.objetId() + line.detail() + line.compteId();
            assertThat(all).doesNotContain(PRENOM, NOM, EMAIL, TELEPHONE, URGENCE, "@");
            assertThat(line.nombreObjets()).isPositive();
            assertThat(line.detail()).contains("PIECE_IDENTITE").contains("demandeur");
        }
    }

    private List<Line> journalLines(String nature) {
        return journal.recent(200).stream()
                .filter(line -> line.nature().equals(nature)
                        && (edition.equals(line.objetId()) || other.equals(line.objetId())))
                .toList();
    }

    private int count(String fromWhere, String ed) {
        String sql = fromWhere.contains(" WHERE ")
                ? "SELECT COUNT(*) FROM " + fromWhere.replace(" AND true", "") + " AND edition_id = ?"
                : "SELECT COUNT(*) FROM " + fromWhere + " WHERE edition_id = ?";
        return Integer.parseInt(value(sql, ed));
    }

    private String value(String sql, String ed) {
        try {
            try (Connection c = dataSource.getConnection();
                    PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setString(1, ed);
                if (sql.startsWith("INSERT")) {
                    try (ResultSet rs = ps.executeQuery()) {
                        rs.next();
                        return rs.getString(1);
                    }
                }
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getString(1) : null;
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private void exec(String sql, String... params) {
        try {
            try (Connection c = dataSource.getConnection();
                    PreparedStatement ps = c.prepareStatement(sql)) {
                for (int i = 0; i < params.length; i++) {
                    ps.setString(i + 1, params[i]);
                }
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private void attendreSolveurLibre() {
        await().atMost(Duration.ofSeconds(120))
                .pollInterval(Duration.ofMillis(500))
                .until(() -> solverJobs.findActive().isEmpty());
    }
}
