package dev.sylvain.planning.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.Emplacement;
import dev.sylvain.planning.mcp.AnimateurMcpTools.AnimateurView;
import dev.sylvain.planning.mcp.CreneauMcpTools.CreneauView;
import dev.sylvain.planning.mcp.StandMcpTools.StandView;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.ReferenceDataChangeTracker;
import dev.sylvain.planning.service.journal.EntreeJournal;
import dev.sylvain.planning.service.journal.JournalActionService;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import dev.sylvain.planning.service.referentiel.TypologieItem;
import io.quarkiverse.mcp.server.ToolCallException;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * End-to-end coverage of the referential mutations opened up by the follow-up
 * comment of issue #107 ("all les endpoints peuvent être implémentés via
 * MCP"), against the real database.
 *
 * <p>The privacy-critical assertion here is
 * {@link #updatingAnAnimateurDoesNotDestroyItsPersonalData}: MCP edits an
 * animateur without ever seeing nom/prénom/date de naissance, so the merge
 * semantics of {@code modifier_animateur} are the only thing standing between
 * an innocuous "rends A-MCP-1 manager" and a silent wipe of the fields that
 * drive the legal constraints.
 */
@QuarkusTest
class ReferentielMcpToolsTest {

    @Inject
    AnimateurMcpTools animateurTools;

    @Inject
    StandMcpTools standTools;

    @Inject
    CreneauMcpTools creneauTools;

    @Inject
    GenerateurCreneauxMcpTools generateurTools;

    @Inject
    ReferenceDataService referenceDataService;

    @Inject
    ReferenceDataChangeTracker changeTracker;

    @Inject
    JournalActionService journal;

    @Test
    void editingAnAnimateurKeepsTheirPersonalData() {
        Animateur existant = new Animateur(null, "Ada", "Lovelace", LocalDate.of(2010, 6, 1), false);
        String animateurId = referenceDataService.createAnimateur(existant).getId();
        String typologie = standTools
                .createTypologie("Jeux de stratégie", "TYPO-MCP-1", "E1")
                .id();

        AnimateurView modifie = animateurTools
                .updateAnimateur(
                        animateurId,
                        true,
                        Map.of(typologie, "REFERENT"),
                        List.of(typologie),
                        List.of("2026-07-18"),
                        null,
                        "E1")
                .animateur();

        assertThat(modifie.manager()).isTrue();
        assertThat(modifie.souhaits()).containsExactly(typologie);
        assertThat(modifie.joursIndisponibles()).containsExactly(LocalDate.of(2026, 7, 18));

        Animateur relu = referenceDataService.listAnimateurs().stream()
                .filter(animateur -> animateur.getId().equals(animateurId))
                .findFirst()
                .orElseThrow();
        assertThat(relu.getPrenom()).isEqualTo("Ada");
        assertThat(relu.getNom()).isEqualTo("Lovelace");
        assertThat(relu.getDateNaissance()).isEqualTo(LocalDate.of(2010, 6, 1));

        animateurTools.deleteAnimateur(animateurId, "E1");
        standTools.deleteTypologie(typologie, "E1");
    }

    /**
     * Issue #392's A6: the tools used to call the bare {@code update*}, so an
     * assistant's edit wrote a history line with an empty « champs » column and
     * came back without the warnings the same edit raises on a screen. Both
     * doors now go through {@code write*}; this pins what an assistant gets
     * and what the history keeps.
     */
    @Test
    void anMcpEditNamesItsFieldsInTheJournalAndReturnsItsWarnings() {
        String animateurId = referenceDataService
                .createAnimateur(new Animateur(null, "Grace", "Hopper", LocalDate.of(1990, 12, 9), false))
                .getId();
        CreneauView creneau =
                creneauTools.createCreneau("2026-07-18", "09:00", "13:00", "E1").creneau();
        try {
            // An off day years outside the event: the one warning a screen
            // would show, and that the assistant used to be denied.
            AnimateurMcpTools.WrittenAnimateurView ecrit =
                    animateurTools.updateAnimateur(animateurId, true, null, null, List.of("2031-01-01"), null, "E1");

            assertThat(ecrit.animateur().manager()).isTrue();
            assertThat(ecrit.avertissements()).contains("INDISPONIBILITE_HORS_EVENEMENT");

            EntreeJournal ligne = journal.list(20).stream()
                    .filter(entree -> animateurId.equals(entree.entiteId()))
                    .findFirst()
                    .orElseThrow();
            assertThat(ligne.acteur()).hasToString("ASSISTANT");
            assertThat(ligne.champs()).contains("manager", "joursIndisponibles");
        } finally {
            animateurTools.deleteAnimateur(animateurId, "E1");
            creneauTools.deleteCreneaux(List.of(creneau.id()), null, null, null, null, "E1");
        }
    }

    /**
     * The same refusal as {@code POST /api/animateurs}, from the same service
     * check: an assistant that omits the date de naissance gets a 400-class
     * error naming it, and no fiche is written — a nameless or dateless
     * animateur used to reach the database and die on its {@code NOT NULL}.
     */
    @Test
    void creatingAnAnimateurWithoutBirthDateIsRefusedNamingTheDate() {
        int avant = referenceDataService.listAnimateurs().size();
        assertThatThrownBy(() -> animateurTools.createAnimateur(null, "Ada", "Lovelace", null, null, null, null, "E1"))
                .isInstanceOf(ToolCallException.class)
                .hasCauseInstanceOf(BusinessError.Invalid.class)
                .hasMessageContaining("date de naissance");

        assertThat(referenceDataService.listAnimateurs()).hasSize(avant);
    }

    @Test
    void creatingAnAnimateurWithBlankNamesIsRefusedOnceNamingEveryMissingField() {
        assertThatThrownBy(() -> animateurTools.createAnimateur("1990-01-01", " ", "", null, null, null, null, "E1"))
                .isInstanceOf(ToolCallException.class)
                .hasCauseInstanceOf(BusinessError.Invalid.class)
                .hasMessageContaining("prénom")
                .hasMessageContaining("nom")
                .hasMessageNotContaining("date de naissance");
    }

    /**
     * {@code modifier_animateur} takes no prénom/nom at all — MCP cannot read
     * them, so it cannot send them back — and the merge keeps the stored ones:
     * the identity check the edit goes through sees a complete fiche.
     */
    @Test
    void editingThroughMcpKeepsTheStoredIdentityAndPassesTheCheck() {
        String animateurId = referenceDataService
                .createAnimateur(new Animateur(null, "Grace", "Hopper", LocalDate.of(1990, 12, 9), false))
                .getId();
        try {
            AnimateurView modifie = animateurTools
                    .updateAnimateur(animateurId, true, null, null, null, null, "E1")
                    .animateur();

            assertThat(modifie.manager()).isTrue();
        } finally {
            animateurTools.deleteAnimateur(animateurId, "E1");
        }
    }

    @Test
    void createThenEditThenDeleteAStand() {
        String typologie =
                standTools.createTypologie("Jeux d'adresse", "TYPO-MCP-2", "E1").id();
        StandView cree = standTools
                .createStand(
                        "Tir à l'arc",
                        "STAND-MCP-1",
                        List.of("TYPO-MCP-2"),
                        2,
                        4,
                        true,
                        false,
                        "EPUISANT",
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        "E1")
                .stand();
        String stand = cree.id();

        assertThat(cree.code()).isEqualTo("STAND-MCP-1");
        assertThat(cree.typologiesProposees())
                .as("a typologie named by its code is stored by its id")
                .containsExactly(typologie);

        assertThat(cree.effectifMin()).isEqualTo(2);
        assertThat(cree.niveauEffort().name()).isEqualTo("EPUISANT");

        StandView modifie = standTools
                .updateStand(stand, "Tir à l'arc (grand)", null, null, null, 6, null, null, null, null, null, "E1")
                .stand();

        assertThat(modifie.nom()).isEqualTo("Tir à l'arc (grand)");
        assertThat(modifie.effectifMax()).isEqualTo(6);
        // Untouched arguments keep their persisted value rather than resetting.
        assertThat(modifie.effectifMin()).isEqualTo(2);
        assertThat(modifie.reserveMajeurs()).isTrue();
        assertThat(modifie.typologiesProposees()).containsExactly(typologie);

        StandView withClosing = standTools
                .createStandHoraire(
                        stand,
                        "plage",
                        "FERMETURE",
                        "2026-07-18",
                        "12:00",
                        "14:00",
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        "Pause repas",
                        "E1")
                .stand();
        assertThat(fermetures(withClosing)).hasSize(1);

        assertThat(fermetures(standTools
                        .deleteStandHoraire(stand, "plage", null, "2026-07-18", "E1")
                        .stand()))
                .isEmpty();

        assertThat(standTools.deleteStand(stand, "E1").supprime()).isTrue();
        standTools.deleteTypologie(typologie, "E1");
    }

    @Test
    void createAndUpdateACreneau() {
        CreneauView creneau =
                creneauTools.createCreneau("2026-07-18", "09:00", "13:00", "E1").creneau();

        CreneauView modifie = creneauTools
                .updateCreneau(creneau.id(), null, "10:00", null, null, "E1")
                .creneau();
        assertThat(modifie.heureDebut()).hasToString("10:00");
        assertThat(modifie.heureFin()).hasToString("13:00");

        creneauTools.deleteCreneaux(List.of(creneau.id()), null, null, null, null, "E1");
    }

    @Test
    void creatingACompleteStandCreatesItsDependenciesAndListsThem() {
        // The horaires of the stand are laid down as plages on the days of the edition's créneaux.
        dev.sylvain.planning.domain.Creneau jour =
                referenceDataService.createCreneau(new dev.sylvain.planning.domain.Creneau(
                        null,
                        1,
                        LocalDate.of(2026, 7, 18),
                        java.time.LocalTime.of(9, 0),
                        java.time.LocalTime.of(20, 0)));
        StandMcpTools.CreationStandComplet creation = standTools.createStand(
                "Stand complet",
                "STAND-COMPLET-1",
                List.of("TYPO-COMPLET-1"),
                2,
                4,
                null,
                null,
                null,
                "EMP-COMPLET-1",
                true,
                "Kiosque du test",
                46.6,
                -0.2,
                "10:00-12:00,14:00-",
                null,
                null,
                null,
                null,
                null,
                "E1");

        String typologie = creation.typologiesCreees().getFirst();
        String emplacement = creation.emplacementCree();
        assertThat(creation.typologiesCreees()).hasSize(1);
        assertThat(referenceDataService.listTypologies())
                .filteredOn(item -> item.id().equals(typologie))
                .singleElement()
                .extracting(TypologieItem::code)
                .as("a typologie created along the way keeps the value it was cited by as its code")
                .isEqualTo("TYPO-COMPLET-1");
        assertThat(creation.stand().emplacementId()).isEqualTo(emplacement);
        assertThat(referenceDataService.listEmplacements())
                .filteredOn(item -> item.getId().equals(emplacement))
                .singleElement()
                .extracting(Emplacement::getCode)
                .isEqualTo("EMP-COMPLET-1");
        assertThat(creation.stand().typologiesProposees()).containsExactly(typologie);
        assertThat(creation.stand().effectifMin()).isEqualTo(2);
        assertThat(ouvertures(creation.stand()))
                .filteredOn(plage -> LocalDate.of(2026, 7, 18).equals(plage.date()))
                .extracting(StandMcpTools.PlageView::heureDebut, StandMcpTools.PlageView::heureFin)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple(
                                java.time.LocalTime.of(10, 0), java.time.LocalTime.of(12, 0)),
                        org.assertj.core.groups.Tuple.tuple(java.time.LocalTime.of(14, 0), null));

        referenceDataService.deleteCreneau(jour.getId());
        standTools.deleteStand(creation.stand().id(), "E1");
        standTools.deleteEmplacement(emplacement, "E1");
        standTools.deleteTypologie(typologie, "E1");
    }

    /**
     * Issue #392's A5: the tool used to write the typologies, the emplacement
     * and the stand in three transactions, and a stand refused on its own
     * validation left the first two behind — created, and never enumerated,
     * since the answer that lists them never came.
     */
    @Test
    void aRefusedCompleteStandLeavesNothingBehind() {
        Instant marqueAvant = changeTracker.lastModifiedAt();
        // effectifMin above effectifMax: refused by StandValidator, after the
        // typologie and the emplacement would already have been written.
        List<String> typologies = List.of("TYPO-ATOMIQUE");
        assertThatThrownBy(() -> standTools.createStand(
                        "Stand refusé",
                        "STAND-ATOMIQUE",
                        typologies,
                        5,
                        2,
                        null,
                        null,
                        null,
                        "EMP-ATOMIQUE",
                        true,
                        "Kiosque fantôme",
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        "E1"))
                .isInstanceOf(ToolCallException.class)
                .hasMessageContaining("effectifMin");

        assertThat(referenceDataService.listTypologies())
                .extracting(TypologieItem::code)
                .doesNotContain("TYPO-ATOMIQUE");
        assertThat(referenceDataService.listEmplacements())
                .extracting(Emplacement::getCode)
                .doesNotContain("EMP-ATOMIQUE");
        // And nothing in memory either: a rolled-back write used to mark the
        // referential modified, and the Solveur screen then warned about
        // reference data that had not moved.
        assertThat(changeTracker.lastModifiedAt()).isEqualTo(marqueAvant);
    }

    @Test
    void aCompleteStandRefusesAnUnknownTypologieWithoutTheCreationOption() {
        List<String> typologies = List.of("TYPO-INEXISTANTE");
        assertThatThrownBy(() -> standTools.createStand(
                        "Stand complet",
                        "STAND-COMPLET-2",
                        typologies,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        "E1"))
                .isInstanceOf(ToolCallException.class)
                .hasMessageContaining("TYPO-INEXISTANTE");
    }

    @Test
    void creatingRecurringCreneauxSkipsTheWeekEndAndChecksTheGrid() {
        // Starts from an empty grid so the counts are deterministic; the class leaves it
        // empty on the way out, that is, in the state of a fresh test database.
        creneauTools.deleteCreneaux(null, null, null, null, true, "E1");

        GenerateurCreneauxMcpTools.GenerationView apercu = generateurTools.previewGeneration(
                "recurrence",
                "09:00-12:00,14:00-18:00",
                "JOURS_SEMAINE",
                "2026-07-06",
                "2026-07-12",
                List.of("MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY"),
                null,
                null,
                null,
                null,
                null,
                "E1");

        assertThat(apercu.nombreGeneres()).isEqualTo(10);
        assertThat(referenceDataService.listCreneaux()).isEmpty(); // la prévisualisation n'écrit rien

        GenerateurCreneauxMcpTools.GenerationView creation = generateurTools.applyGeneration(
                "recurrence",
                "09:00-12:00,14:00-18:00",
                "JOURS_SEMAINE",
                "2026-07-06",
                "2026-07-12",
                List.of("MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY"),
                null,
                null,
                null,
                null,
                null,
                "E1");

        assertThat(creation.nombreGeneres()).isEqualTo(10);
        assertThat(referenceDataService.listCreneaux()).hasSize(10);
        // The day is never stored: it is derived back from the dates when read.
        assertThat(referenceDataService.listCreneaux())
                .extracting(dev.sylvain.planning.domain.Creneau::getJour)
                .containsOnly(1, 2, 3, 4, 5);
        // The midday break leaves 12:00-14:00 uncovered: reported as a warning, without blocking.
        assertThat(creation.controle().hasNoBlockingAnomaly()).isTrue();
        assertThat(creation.controle().anomalies())
                .extracting(anomalie -> anomalie.type().name())
                .contains("TROU_DANS_LA_JOURNEE");

        assertThat(creneauTools
                        .deleteCreneaux(null, null, null, "14:00", null, "E1")
                        .supprimes())
                .isEqualTo(5);
        assertThat(creneauTools
                        .deleteCreneaux(null, null, null, null, true, "E1")
                        .restants())
                .isZero();
    }

    @Test
    void derivingTheGridFromTheStandsPreviewsWithoutWritingThenWrites() {
        creneauTools.deleteCreneaux(null, null, null, null, true, "E1");
        dev.sylvain.planning.domain.Stand stand = new dev.sylvain.planning.domain.Stand(
                "DERIV-MCP", "Dérivé", java.util.Set.of("STRATEGIE"), 1, 1, false);
        for (LocalDate date : List.of(LocalDate.of(2026, 7, 6), LocalDate.of(2026, 7, 7))) {
            stand.getPlages()
                    .add(dev.sylvain.planning.domain.PlageStand.ouverture(
                            null, date, java.time.LocalTime.of(10, 0), java.time.LocalTime.of(12, 0), null));
            stand.getPlages()
                    .add(dev.sylvain.planning.domain.PlageStand.ouverture(
                            null, date, java.time.LocalTime.of(14, 0), null, null));
        }
        referenceDataService.createStand(stand);

        GenerateurCreneauxMcpTools.GenerationView apercu = generateurTools.previewGeneration(
                "stands", null, null, "2026-07-06", "2026-07-07", null, null, null, "20:00", null, null, "E1");
        assertThat(apercu.nombreGeneres()).isEqualTo(4);
        assertThat(referenceDataService.listCreneaux()).isEmpty();

        GenerateurCreneauxMcpTools.GenerationView ecrit = generateurTools.applyGeneration(
                "stands", null, null, "2026-07-06", "2026-07-07", null, null, null, "20:00", null, null, "E1");
        assertThat(ecrit.nombreGeneres()).isEqualTo(4);
        assertThat(referenceDataService.listCreneaux()).hasSize(4);

        creneauTools.deleteCreneaux(null, null, null, null, true, "E1");
        referenceDataService.deleteStand("DERIV-MCP");
    }

    @Test
    void deletingCreneauxWithoutAFilterIsRefused() {
        assertThatThrownBy(() -> creneauTools.deleteCreneaux(null, null, null, null, null, "E1"))
                .isInstanceOf(ToolCallException.class)
                .hasMessageContaining("all=true");
    }

    /**
     * There is one reading of a grid left, so the check takes no mode: two
     * vacations of the same day that overlap are a staggered handover, never a
     * duplicate entry.
     */
    @Test
    void theGridCheckNoLongerAsksForAMode() {
        assertThat(creneauTools.diagnoseCreneaux("controle", "E1").controle().nombreCreneaux())
                .isEqualTo(referenceDataService.listCreneaux().size());
    }

    @Test
    void aMalformedDateReportsAnActionableMessage() {
        assertThatThrownBy(() -> creneauTools.createCreneau("18/07/2026", "09:00", "13:00", "E1"))
                .isInstanceOf(ToolCallException.class)
                .hasMessageContaining("AAAA-MM-JJ");
    }

    @Test
    void anUnknownEffortLevelListsThePossibleValues() {
        assertThatThrownBy(() -> standTools.createStand(
                        "Stand",
                        "STAND-MCP-2",
                        null,
                        1,
                        1,
                        null,
                        null,
                        "TRANQUILLE",
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        "E1"))
                .isInstanceOf(ToolCallException.class)
                .hasMessageContaining("NORMAL");
    }

    @Test
    void aScheduleWindowAndAnOpeningCarryTheirHeadcountOverMcp() {
        // The rule is laid down on the days of the edition's créneaux: one on the 19th, the opening goes on the 18th.
        dev.sylvain.planning.domain.Creneau jour =
                referenceDataService.createCreneau(new dev.sylvain.planning.domain.Creneau(
                        null,
                        1,
                        LocalDate.of(2026, 7, 19),
                        java.time.LocalTime.of(9, 0),
                        java.time.LocalTime.of(20, 0)));
        String stand = standTools
                .createStand(
                        "Village",
                        null,
                        List.of("STRATEGIE"),
                        1,
                        4,
                        false,
                        false,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        "E1")
                .stand()
                .id();
        try {
            StandView avecRegle = standTools
                    .createStandHoraire(
                            stand,
                            "modele",
                            "OUVERTURE",
                            null,
                            null,
                            null,
                            null,
                            "10:00-12:00@2, 14:00-@4",
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            "E1")
                    .stand();

            assertThat(ouvertures(avecRegle))
                    .extracting(StandMcpTools.PlageView::effectif)
                    .containsExactly(2, 4);
            assertThat(ouvertures(avecRegle).get(1).heureFin()).isNull();

            StandView avecOuverture = standTools
                    .createStandHoraire(
                            stand,
                            "plage",
                            "OUVERTURE",
                            "2026-07-18",
                            "14:00",
                            "20:00",
                            3,
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            "Tournoi",
                            "E1")
                    .stand();
            assertThat(ouvertures(avecOuverture)).hasSize(3);
            assertThat(ouvertures(avecOuverture).getLast().effectif()).isEqualTo(3);

            // Without the suffix, the window inherits the stand's minimum: nothing named.
            StandView sansEffectif = standTools
                    .createStandHoraire(
                            stand,
                            "plage",
                            "OUVERTURE",
                            "2026-07-20",
                            "14:00",
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            "E1")
                    .stand();
            assertThat(ouvertures(sansEffectif).getLast().effectif()).isNull();
            assertThat(fermetures(sansEffectif)).isEmpty();
        } finally {
            referenceDataService.deleteCreneau(jour.getId());
            standTools.deleteStand(stand, "E1");
        }
    }

    @Test
    void theModelIsShownAddedOnceAndClearedWithWhatItUnfoldedButNotTheHandMadePlages() {
        dev.sylvain.planning.domain.Creneau jour =
                referenceDataService.createCreneau(new dev.sylvain.planning.domain.Creneau(
                        null,
                        1,
                        LocalDate.of(2026, 7, 19),
                        java.time.LocalTime.of(9, 0),
                        java.time.LocalTime.of(20, 0)));
        String stand = standTools
                .createStand(
                        "Modèle",
                        null,
                        List.of("STRATEGIE"),
                        1,
                        4,
                        false,
                        false,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        "E1")
                .stand()
                .id();
        try {
            standTools.createStandHoraire(
                    stand,
                    "plage",
                    "OUVERTURE",
                    "2026-07-20",
                    "14:00",
                    "16:00",
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    "Main",
                    "E1");
            standTools.createStandHoraire(
                    stand,
                    "modele",
                    "OUVERTURE",
                    null,
                    null,
                    null,
                    null,
                    "10:00-12:00@2",
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    "E1");
            // The same rule again: the model keeps one rule, nothing else moves.
            StandView deux = standTools
                    .createStandHoraire(
                            stand,
                            "modele",
                            "OUVERTURE",
                            null,
                            null,
                            null,
                            null,
                            "10:00-12:00@2",
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            "E1")
                    .stand();
            assertThat(deux.horaires()).hasSize(1);
            assertThat(deux.horaires().getFirst().fenetres()).containsExactly("10:00-12:00@2");
            assertThat(standTools
                            .listStands(stand, null, "E1")
                            .stands()
                            .getFirst()
                            .horaires())
                    .hasSize(1);
            assertThat(ouvertures(deux)).hasSize(2);

            StandView efface = standTools
                    .deleteStandHoraire(stand, "modele", null, null, "E1")
                    .stand();
            assertThat(efface.horaires()).isEmpty();
            assertThat(ouvertures(efface))
                    .extracting(StandMcpTools.PlageView::motif)
                    .containsExactly("Main");
            // Idempotent.
            assertThat(ouvertures(standTools
                            .deleteStandHoraire(stand, "modele", null, null, "E1")
                            .stand()))
                    .hasSize(1);
        } finally {
            referenceDataService.deleteCreneau(jour.getId());
            standTools.deleteStand(stand, "E1");
        }
    }

    @Test
    void aZeroOrMalformedWindowHeadcountIsRefused() {
        String stand = standTools
                .createStand(
                        "Village",
                        null,
                        List.of("STRATEGIE"),
                        1,
                        4,
                        false,
                        false,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        "E1")
                .stand()
                .id();
        try {
            assertThatThrownBy(() -> standTools.createStandHoraire(
                            stand,
                            "modele",
                            "OUVERTURE",
                            null,
                            null,
                            null,
                            null,
                            "10:00-12:00@0",
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            "E1"))
                    .isInstanceOf(ToolCallException.class)
                    .hasMessageContaining("au moins 1");
            assertThatThrownBy(() -> standTools.createStandHoraire(
                            stand,
                            "modele",
                            "OUVERTURE",
                            null,
                            null,
                            null,
                            null,
                            "10:00-12:00@deux",
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            "E1"))
                    .isInstanceOf(ToolCallException.class)
                    .hasMessageContaining("@N");
            assertThatThrownBy(() -> standTools.createStandHoraire(
                            stand,
                            "plage",
                            "OUVERTURE",
                            "2026-07-18",
                            "14:00",
                            null,
                            0,
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            "E1"))
                    .isInstanceOf(ToolCallException.class)
                    .hasMessageContaining("au moins 1");
            // Nothing was written by the refused calls.
            assertThat(ouvertures(
                            standTools.listStands(stand, null, "E1").stands().getFirst()))
                    .isEmpty();
        } finally {
            standTools.deleteStand(stand, "E1");
        }
    }

    private static List<StandMcpTools.PlageView> ouvertures(StandView stand) {
        return stand.plages().stream()
                .filter(plage -> plage.mode() == dev.sylvain.planning.domain.ModeHoraire.OUVERTURE)
                .toList();
    }

    private static List<StandMcpTools.PlageView> fermetures(StandView stand) {
        return stand.plages().stream()
                .filter(plage -> plage.mode() == dev.sylvain.planning.domain.ModeHoraire.FERMETURE)
                .toList();
    }
}
