package dev.sylvain.planning.service.export;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.ContactOrganisation;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.Emplacement;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.service.ProductName;
import dev.sylvain.planning.service.edition.EtiquetteEdition;
import dev.sylvain.planning.service.espace.ApplicationLinks;
import dev.sylvain.planning.service.referentiel.TypologieLibelles;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TimeZone;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

/**
 * What the PDFs <b>say</b>, and not merely that they start with {@code %PDF}.
 *
 * <p>The exports used to be covered by "the file is not empty and its header is
 * correct": a card gone missing, a name displayed blank, a day off that no
 * longer prints all passed green. This test reads the rendered text page by
 * page, which is also the net under the splits of
 * {@code PlanningExportService} — the rendering must survive a move of code
 * without a word changing.</p>
 *
 * <p>The extracted text is written to {@code target/sample-exports/}: two runs
 * framing a refactoring can then be compared with {@code diff}.</p>
 */
class PlanningPdfContenuTest {

    /** The édition the documents are about, named and dated as the espace names it (issue #608). */
    private static final EtiquetteEdition EDITION =
            new EtiquetteEdition("Édition de test", LocalDate.parse("2026-07-10"), LocalDate.parse("2026-07-12"));

    /**
     * A fixed provenance: these tests read the documents, not the database.
     * The two plans are dated apart on purpose — a document must carry the date
     * of the plan it renders, not of the other one (issue #245).
     */
    private static final ExportProvenance PROVENANCE = new ExportProvenance() {
        @Override
        public Provenance courante() {
            return new Provenance(EDITION, Instant.parse("2026-07-01T08:30:00Z"), Nature.RESOLUTION);
        }

        @Override
        public Provenance publiee() {
            return new Provenance(EDITION, Instant.parse("2026-06-28T17:00:00Z"), Nature.PUBLICATION);
        }
    };

    /** The typologie vocabulary the documents translate stand ids against. */
    private static final TypologieLibelles TYPOLOGIES = () -> Map.of(
            "STRATEGIE", "Jeux de stratégie",
            "AMBIANCE", "Jeux d'ambiance");

    private final PlanningExportService service = new PlanningExportService(
            new ApplicationLinks(Optional.empty()),
            new AnimateurPlanningPdf(new PdfTheme(), TYPOLOGIES),
            new AnimateurFeuillePdf(new PdfTheme(), TYPOLOGIES),
            new GlobalPlanningPdf(new PdfTheme(), TYPOLOGIES),
            new PlanningIcs(),
            PROVENANCE,
            null);

    @Test
    void theIndividualPdfNamesTheAnimateurTheirStandsAndRestDays() throws IOException {
        PlanningEvenement planning = planning();

        String text = textOf(service.exportAnimateurPdf(planning, "A-ADA"));

        assertThat(text)
                .contains("PLANNING")
                .contains("Ada Lovelace")
                .contains("Stratèges Associés")
                .contains("Éditeur Vedette")
                .contains("Kiosque Central")
                .contains("09:00")
                .contains("Repos")
                .doesNotContain("null");
        write("contenu-animateur.txt", text);
    }

    /**
     * A day the band closed for the whole person prints « Repos » — and the
     * motif under its date, or the document reads as if the planner had
     * simply left them out. The note reaches the rest card, not only the
     * assignment card.
     */
    @Test
    void aRestDayUnderConsignePrintsTheMotifUnderItsDate() throws IOException {
        PlanningEvenement planning = planning();
        List<PosteAffectation> postesAda = planning.getPostes().stream()
                .filter(poste -> poste.getAnimateur() != null
                        && "A-ADA".equals(poste.getAnimateur().getId()))
                .toList();
        List<PlanningExportService.JourRepos> repos = PlanningExportService.daysOff(planning, "A-ADA");
        assertThat(repos).extracting(PlanningExportService.JourRepos::date).containsExactly(LocalDate.of(2026, 8, 15));

        byte[] pdf = new AnimateurPlanningPdf(new PdfTheme(), TYPOLOGIES)
                .render(
                        new DocumentAnimateur.Contenu(
                                "Ada Lovelace",
                                postesAda,
                                Map.of(),
                                repos,
                                List.of(),
                                List.of(),
                                Map.of(LocalDate.of(2026, 8, 15), "Horaires modifiés — Canicule")),
                        null,
                        PROVENANCE.publiee());

        String text = textOf(pdf);
        assertThat(text).contains("Repos");
        assertThat(text.lines().map(String::strip).toList())
                .containsSubsequence("Samedi 15 août", "Horaires modifiés — Canicule");
    }

    /** A seat entirely lost to a closure leaves the day without a shift: the day still says why. */
    @Test
    void aSeatLostToAClosureIsSaidUnderItsDay() throws IOException {
        PlanningEvenement planning = planning();
        List<PosteAffectation> postesAda = planning.getPostes().stream()
                .filter(poste -> poste.getAnimateur() != null
                        && "A-ADA".equals(poste.getAnimateur().getId()))
                .toList();
        String sentence = "Stand 09 fermé depuis 15 h 00 — Orage : votre poste de 14 h 00 à 18 h 00 n'a plus lieu";

        byte[] pdf = new AnimateurPlanningPdf(new PdfTheme(), TYPOLOGIES)
                .render(
                        new DocumentAnimateur.Contenu(
                                "Ada Lovelace",
                                postesAda,
                                Map.of(),
                                PlanningExportService.daysOff(planning, "A-ADA"),
                                List.of(),
                                List.of(),
                                Map.of(LocalDate.of(2026, 8, 15), sentence)),
                        null,
                        PROVENANCE.publiee());

        assertThat(textOf(pdf).replaceAll("\\s+", " ")).contains("votre poste de 14 h 00 à 18 h 00 n'a plus lieu");
    }

    @Test
    void lePdfIndividuelAnnonceLaPauseSousLaVacationQuiLaDoit() throws IOException {
        // 13:00-20:00 on one stand with a colleague: the break is owed at 19:00
        // and the relay is on the stand. The same day alone on the stand says so.
        Stand stand = new Stand("STAND-P", "Stand des Pauses", Set.of("STRATEGIE"), 2, 2, false);
        Creneau releve = new Creneau(11L, 1, LocalDate.of(2026, 8, 14), LocalTime.of(13, 0), LocalTime.of(14, 0));
        Creneau aprem = new Creneau(12L, 1, LocalDate.of(2026, 8, 14), LocalTime.of(14, 0), LocalTime.of(20, 0));
        Animateur ada = new Animateur("A-ADA", "Ada", "Lovelace", LocalDate.of(1990, 1, 1), false);
        Animateur alan = new Animateur("A-ALAN", "Alan", "Turing", LocalDate.of(1992, 2, 2), false);
        List<PosteAffectation> postes = new ArrayList<>(List.of(
                poste("p1", stand, releve, ada), poste("p2", stand, aprem, ada), poste("p3", stand, aprem, alan)));
        PlanningEvenement planning =
                new PlanningEvenement(LocalDate.of(2026, 8, 14), new ArrayList<>(List.of(ada, alan)), postes);

        String text = textOf(service.exportAnimateurPdf(planning, "A-ADA"));
        assertThat(text).contains("Pause de 19:00 à 19:30 (30 min)").contains("en relais avec l'équipe du stand");
        // Alan's six hours end at 20:00 exactly: nothing owed, nothing printed.
        assertThat(textOf(service.exportAnimateurPdf(planning, "A-ALAN"))).doesNotContain("Pause de");

        postes.remove(2);
        String seule = textOf(service.exportAnimateurPdf(planning, "A-ADA"));
        assertThat(seule).contains("Pause de 19:00 à 19:30 (30 min)").contains("personne d'autre sur le stand");
    }

    /**
     * The phone number is for the organisation on the day, never for paper:
     * set on everybody, it appears in no individual layout — teammates
     * included — nor in the global document, nor in the calendar.
     */
    @Test
    void noDocumentPrintsAPhoneNumber() throws IOException {
        PlanningEvenement planning = planning();
        planning.getAnimateurs().forEach(animateur -> animateur.setTelephone("06 99 88 77 66"));

        for (FormatPlanning format : FormatPlanning.values()) {
            assertThat(textOf(service.exportAnimateurPdf(planning, "A-ADA", format)))
                    .doesNotContain("06 99 88 77 66")
                    .doesNotContain("0699887766");
        }
        assertThat(textOf(service.exportGlobalPdf(planning))).doesNotContain("06 99 88 77 66");
        assertThat(service.exportAnimateurIcs(planning, "A-ADA")).doesNotContain("06 99 88 77 66");
    }

    /**
     * « Où dois-je aller » is answered by the overview and not by the
     * chronological pages: the stands are grouped by place, each with its
     * typologie and how much it weighs — « 1 × · 4 h ».
     */
    @Test
    void theOverviewGroupsTheStandsByPlaceWithTheirCategories() throws IOException {
        String text = textOf(service.exportAnimateurPdf(planning(), "A-ADA"));

        assertThat(text.lines().map(String::strip).toList())
                .containsSubsequence(
                        "Vos 2 stands, par lieu",
                        "Kiosque Central",
                        "Éditeur Vedette",
                        "Jeux d'ambiance",
                        "1 × · 4 h",
                        "Lieu non précisé",
                        "Stratèges Associés",
                        "Jeux de stratégie",
                        "1 × · 4 h");
    }

    /**
     * The booklet is three parts in one order — overview, days, teams and
     * places — and every page says which one it is out of how many. A reader
     * holding page four of five knows something is missing; one holding an
     * unnumbered sheet does not.
     */
    @Test
    void theBookletChainsOverviewThenDaysThenTeams() throws IOException {
        List<String> lignes = textOf(service.exportAnimateurPdf(planning(), "A-ADA"))
                .lines()
                .map(String::strip)
                .toList();

        assertThat(lignes)
                .containsSubsequence(
                        "PLANNING INDIVIDUEL",
                        "Vos 2 jours en un coup d'œil",
                        "1 / 2",
                        "Vos journées",
                        "Avec qui, et où",
                        "2 / 2")
                // The four figures of the overview, hours first: what the animateur
                // checks against what they agreed to.
                .containsSubsequence("8", "heures travaillées", "1", "créneaux", "2", "stands")
                .contains("Du vendredi 14 au samedi 15 août 2026 · 2 jours, dont 1 de repos");
    }

    /**
     * The team-mates are gathered at the end, most frequent first: met twice,
     * Alan comes before Grace met once — which no chronological page can say
     * however many times it prints the names.
     */
    @Test
    void lesCoequipiersSontRassemblesEtTriesParFrequence() throws IOException {
        List<String> lignes = textOf(service.exportAnimateurPdf(planningFestival(), "A-ADA"))
                .lines()
                .map(String::strip)
                .toList();

        assertThat(lignes)
                .containsSubsequence("Vos coéquipiers sur les stands", "2×", "Alan Turing", "1×", "Grace Hopper");
    }

    /**
     * The set-up gathers a hundred people: the document says how many and not
     * who. Printing the nominal list, as the former layout did, is a page
     * nobody reads.
     */
    @Test
    void aCrowdedSeatShowsAHeadcountAndNoNames() throws IOException {
        String text = textOf(service.exportAnimateurPdf(planningFestival(), "A-ADA"));

        assertThat(text)
                .contains("personnes présentes")
                .contains("Les vacations en nombre")
                .contains("Montage")
                .doesNotContain("Renfort 5");
    }

    /** A worked day a consigne governs carries the sentence under its date, banner and all. */
    @Test
    void aWorkedDayUnderConsigneCarriesItsBanner() throws IOException {
        PlanningEvenement planning = planning();
        List<PosteAffectation> postesAda = planning.getPostes().stream()
                .filter(poste -> poste.getAnimateur() != null
                        && "A-ADA".equals(poste.getAnimateur().getId()))
                .toList();

        byte[] pdf = new AnimateurPlanningPdf(new PdfTheme(), TYPOLOGIES)
                .render(
                        new DocumentAnimateur.Contenu(
                                "Ada Lovelace",
                                postesAda,
                                Map.of(),
                                PlanningExportService.daysOff(planning, "A-ADA"),
                                List.of(),
                                List.of(),
                                Map.of(LocalDate.of(2026, 8, 14), "Horaires modifiés — arrêté préfectoral · canicule")),
                        null,
                        PROVENANCE.publiee());

        assertThat(textOf(pdf).lines().map(String::strip).toList())
                .containsSubsequence("Vendredi 14 août", "Horaires modifiés — arrêté préfectoral · canicule", "09:00");
        // The sun is also drawn for a stand closed in the day: the key must not say « consigne » alone.
        assertThat(textOf(pdf).replaceAll("\\s+", " ")).contains("consigne ou par la fermeture d'un stand");
    }

    /**
     * The espace band closes the overview when the overview leaves room for
     * it. The link stays written under the QR code: a photocopy too pale to
     * scan, and a reader who wants to see where the code leads, both need it.
     */
    @Test
    void theEspaceBandClosesTheFirstPageWhenItFits() throws IOException {
        PlanningEvenement planning = planning();
        byte[] pdf = new AnimateurPlanningPdf(new PdfTheme(), TYPOLOGIES)
                .render(
                        new DocumentAnimateur.Contenu(
                                "Ada Lovelace",
                                planning.getPostes().stream()
                                        .filter(poste -> poste.getAnimateur() != null
                                                && "A-ADA"
                                                        .equals(poste.getAnimateur()
                                                                .getId()))
                                        .toList(),
                                Map.of(),
                                PlanningExportService.daysOff(planning, "A-ADA"),
                                List.of(),
                                List.of(),
                                Map.of()),
                        "https://planning.example.org/animateur/jeton-1",
                        PROVENANCE.publiee());

        assertThat(pageTextOf(pdf, 1))
                .contains("VOTRE ESPACE EN LIGNE")
                .contains("https://planning.example.org/animateur/jeton-1");
    }

    /**
     * RGAA 13.3 and PDF/UA-1, the tagged booklet: a screen reader hears a
     * title, headings it can jump between, a table whose rows say their
     * hour, a link and a code that say where they lead — and every font is
     * embedded, which the norm requires. The full norm is checked by veraPDF
     * on the file this test leaves in {@code target/apercu/}, outside the suite.
     */
    @Test
    void theBookletIsTaggedForAScreenReader() throws IOException {
        PlanningEvenement planning = planning();
        byte[] pdf = new AnimateurPlanningPdf(new PdfTheme(), TYPOLOGIES)
                .render(
                        new DocumentAnimateur.Contenu(
                                "Ada Lovelace",
                                planning.getPostes().stream()
                                        .filter(poste -> poste.getAnimateur() != null
                                                && "A-ADA"
                                                        .equals(poste.getAnimateur()
                                                                .getId()))
                                        .toList(),
                                Map.of(),
                                PlanningExportService.daysOff(planning, "A-ADA"),
                                List.of(),
                                List.of(),
                                Map.of()),
                        "https://planning.example.org/animateur/jeton-1",
                        PROVENANCE.publiee());
        // Left where veraPDF and a screen reader can be pointed at it.
        Files.createDirectories(Path.of("target", "apercu"));
        Files.write(Path.of("target", "apercu", "livret-balise.pdf"), pdf);

        assertThat(ReadingOrder.of(pdf).stream().map(ReadingOrder.Line::toString))
                .containsSubsequence(
                        "H1 Ada Lovelace",
                        "H2 Vos 2 jours en un coup d'œil",
                        "TH J1 ven. 14",
                        "H2 Vos 2 stands, par lieu",
                        "Link https://planning.example.org/animateur/jeton-1",
                        "H2 Vos journées",
                        "H3 Vendredi 14 août",
                        "P 09:00",
                        "H2 Avec qui, et où");
        try (PDDocument document = Loader.loadPDF(pdf)) {
            var catalog = document.getDocumentCatalog();
            assertThat(catalog.getMarkInfo().isMarked()).isTrue();
            assertThat(catalog.getViewerPreferences().displayDocTitle()).isTrue();
            assertThat(new String(catalog.getMetadata().toByteArray(), StandardCharsets.UTF_8))
                    .contains("pdfuaid");
            for (var page : document.getPages()) {
                for (var name : page.getResources().getFontNames()) {
                    assertThat(page.getResources().getFont(name).isEmbedded())
                            .as("font %s", name)
                            .isTrue();
                }
            }
            List<String> alternatives = new ArrayList<>();
            collectAlternatives(catalog.getStructureTreeRoot(), alternatives);
            assertThat(alternatives).contains("QR code vers votre espace en ligne");
        }
    }

    private static void collectAlternatives(
            org.apache.pdfbox.pdmodel.documentinterchange.logicalstructure.PDStructureNode node,
            List<String> alternatives) {
        for (Object kid : node.getKids()) {
            if (kid
                    instanceof
                    org.apache.pdfbox.pdmodel.documentinterchange.logicalstructure.PDStructureElement element) {
                if (element.getAlternateDescription() != null) {
                    alternatives.add(element.getAlternateDescription());
                }
                collectAlternatives(element, alternatives);
            }
        }
    }

    /**
     * The double-sided sheet says the same things as the booklet on two sides: a
     * calendar week by week, then the teams and the places.
     */
    @Test
    void theDoubleSidedSheetSaysTheSameThingOnTwoPages() throws IOException {
        byte[] pdf = service.exportAnimateurPdf(planningFestival(), "A-ADA", FormatPlanning.FEUILLE);

        String text = textOf(pdf);
        assertThat(pagesOf(pdf)).isEqualTo(2);
        assertThat(text)
                .contains("Ada Lovelace")
                .contains("lundi")
                .contains("dimanche")
                .contains("Repères")
                // No stand of this plan sits at a known place: the back says nothing of places.
                .contains("Avec qui")
                .doesNotContain("Avec qui, et où")
                .doesNotContain("Lieu non précisé")
                .contains("Vos coéquipiers sur les stands")
                .contains("personnes présentes")
                .doesNotContain("null");
    }

    /** The team-mates on the same row are named, the animateur themselves is not. */
    @Test
    void lePdfIndividuelNommeLesCoequipiersDeLaMemeLigne() throws IOException {
        PlanningEvenement planning = planning();

        String text = textOf(service.exportAnimateurPdf(planning, "A-ADA"));

        assertThat(text).contains("Alan Turing");
    }

    /**
     * The double-sided sheet says everything the booklet says, however loaded the
     * day: the calendar boxes hold the hours and the stand of every shift, and the
     * team-mates are named on the back, never cut on the front.
     */
    @Test
    void aLoadedDayIsNotCutOffInTheSheet() throws IOException {
        PlanningEvenement planning = planningJourneesChargees();

        byte[] feuille = service.exportAnimateurPdf(planning, "A-ADA", FormatPlanning.FEUILLE);
        String livret = textOf(service.exportAnimateurPdf(planning, "A-ADA", FormatPlanning.LIVRET));

        // The calendar carries the shifts only; the back names every team-mate.
        String calendrier = pageTextOf(feuille, 1);
        String verso = pageTextOf(feuille, 2);
        assertThat(calendrier).contains("Stand du soir").doesNotContain("Avec ");
        for (String coequipier : List.of("Alan Turing", "Grace Hopper", "Ada Byron")) {
            assertThat(verso).as("le verso nomme " + coequipier).contains(coequipier);
            assertThat(livret).as("le livret nomme " + coequipier).contains(coequipier);
        }
    }

    /**
     * Two créneaux of one day can carry the same hours on the same stand —
     * nothing in the referential forbids it. The grid cell of that window then
     * holds both, names and unfilled seats alike: the line it dropped took its
     * animateurs out of the document.
     */
    @Test
    void deuxCreneauxDeMemesHorairesTiennentDansLaMemeCaseDuGlobal() throws IOException {
        Stand stand = new Stand("STAND-1", "Stratèges Associés", Set.of("STRATEGIE"), 1, 2, false);
        Creneau premier = new Creneau(1L, 1, LocalDate.of(2026, 8, 14), LocalTime.of(9, 0), LocalTime.of(13, 0));
        Creneau second = new Creneau(2L, 1, LocalDate.of(2026, 8, 14), LocalTime.of(9, 0), LocalTime.of(13, 0));
        Animateur ada = new Animateur("A-ADA", "Ada", "Lovelace", LocalDate.of(1990, 1, 1), false);
        Animateur alan = new Animateur("A-ALAN", "Alan", "Turing", LocalDate.of(1992, 2, 2), false);
        PosteAffectation vide = new PosteAffectation("p3", stand, second);
        PlanningEvenement planning = new PlanningEvenement(
                LocalDate.of(2026, 8, 14),
                new ArrayList<>(List.of(ada, alan)),
                new ArrayList<>(List.of(poste("p1", stand, premier, ada), poste("p2", stand, second, alan), vide)));

        byte[] global = service.exportGlobalPdf(planning);

        // The « Par journée » page, and not the whole file: « Par stand » and
        // « Animateurs de A à Z » name everybody anyway, so a line dropped from
        // the grid went unseen by a search over the document.
        String journee = pageContaining(global, "Jour 1 —");
        assertThat(journee).contains("Ada Lovelace").contains("Alan Turing").contains("non pourvu");
    }

    /** Beyond eight distinct windows a day is written one line per window, its columns still announced. */
    @Test
    void aDayWithManyWindowsIsWrittenOneLinePerWindow() throws IOException {
        Stand stand = new Stand("STAND-1", "Stratèges Associés", Set.of("STRATEGIE"), 1, 2, false);
        Animateur ada = new Animateur("A-ADA", "Ada", "Lovelace", LocalDate.of(1990, 1, 1), false);
        List<PosteAffectation> postes = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            Creneau creneau =
                    new Creneau(i + 1L, 1, LocalDate.of(2026, 8, 14), LocalTime.of(8 + i, 0), LocalTime.of(9 + i, 0));
            postes.add(poste("p" + i, stand, creneau, ada));
        }
        PlanningEvenement planning =
                new PlanningEvenement(LocalDate.of(2026, 8, 14), new ArrayList<>(List.of(ada)), postes);

        String journee = pageContaining(service.exportGlobalPdf(planning), "Jour 1 —");

        assertThat(journee.lines().map(String::strip).toList())
                .containsSubsequence("Horaires", "Stand · Jour 1", "Animateurs", "08:00–09:00", "Stratèges Associés");
        assertThat(journee).contains("16:00–17:00");
    }

    /**
     * The organiser's document is a summary and four sections: the overview
     * grid, then the same assignments by day, by stand and by person. The
     * seats nobody holds are written in plain sight.
     */
    @Test
    void theGlobalPdfChainsContentsOverviewDayStandAndAnimateurs() throws IOException {
        PlanningEvenement planning = planning();

        String text = textOf(service.exportGlobalPdf(planning));
        write("contenu-global.txt", text);

        // Each entry of the summary carries the page it opens on, which the
        // renderer prints once the document is laid out.
        assertThat(text.lines().map(String::strip).toList())
                .containsSubsequence(
                        "PLANNING GLOBAL · TOUTES LES AFFECTATIONS",
                        "Vue d'ensemble",
                        "p.",
                        "2",
                        "Par journée",
                        "p.",
                        "3",
                        "Par stand",
                        "p.",
                        "5",
                        "Animateurs de A à Z",
                        "p.",
                        "6");
        assertThat(text)
                .contains("Qui tient quel stand, chaque jour")
                .contains("Animateurs présents")
                .contains("Jour 1 — Vendredi 14 août")
                .contains("Stratèges Associés")
                .contains("Ada Lovelace")
                .contains("Alan Turing")
                .contains("Aucun animateur affecté")
                .doesNotContain("null");
    }

    /** An animateur with neither prenom nor nom shows by id, never as "null null" nor blank. */
    @Test
    void unAnimateurSansNomSAfficheParSonId() throws IOException {
        PlanningEvenement planning = planning();
        Animateur anonyme = new Animateur("A-VIDE", null, null, LocalDate.of(1990, 1, 1), false);
        planning.getAnimateurs().add(anonyme);
        PosteAffectation poste = new PosteAffectation(
                "p-vide",
                planning.getPostes().get(0).getStand(),
                planning.getPostes().get(0).getCreneau());
        poste.setAnimateur(anonyme);
        planning.getPostes().add(poste);

        assertThat(textOf(service.exportGlobalPdf(planning))).contains("A-VIDE");
    }

    /** Two people of the same name keep one row each, told apart by their id; the others print their name alone. */
    @Test
    void twoHomonymsAreNotAddedTogetherInTheGlobalPdf() throws IOException {
        PlanningEvenement planning = planning();
        Animateur homonym = new Animateur("A-ADA2", "Ada", "Lovelace", LocalDate.of(1995, 5, 5), false);
        planning.getAnimateurs().add(homonym);
        planning.getPostes().get(4).setAnimateur(homonym);

        assertThat(flat(service.exportGlobalPdf(planning)))
                .contains("Ada Lovelace (A-ADA)")
                .contains("Ada Lovelace (A-ADA2)")
                .contains("Alan Turing")
                .doesNotContain("Alan Turing (");
    }

    /**
     * The footer is what tells two downloads of the same planning apart. The
     * generation date only dates the click; a printed copy is stale or current
     * according to the solve date, so both PDFs must carry it.
     */
    @Test
    void lesDeuxPdfDatentLEditionEtSaResolution() throws IOException {
        PlanningEvenement planning = planning();

        for (byte[] pdf : List.of(service.exportAnimateurPdf(planning, "A-ADA"), service.exportGlobalPdf(planning))) {
            assertThat(textOf(pdf))
                    .contains("généré le")
                    .contains("à partir des données de l'édition « Édition de test »")
                    .contains("résolue le 01/07/2026");
        }
    }

    /**
     * The name of the édition, in the header rather than in the small print of
     * the footer (issue #608): somebody holding last year's PDF and this year's
     * tells them apart at a glance, not by reading the bottom of the page.
     */
    @Test
    void lePdfIndividuelNommeSonEditionSousLeNomDeLAnimateur() throws IOException {
        // Its name alone, because the line under it already spells the span
        // out — the full label « nom — du … au … » would date the cover twice.
        // Both layouts say it: an animateur holds one or the other, never both.
        for (FormatPlanning format : FormatPlanning.values()) {
            String couverture = pageTextOf(service.exportAnimateurPdf(planning(), "A-ADA", format), 1);
            assertThat(couverture)
                    .as("la couverture " + format + " nomme l'édition")
                    .contains("Édition de test")
                    .contains("Du vendredi 14 au samedi 15 août 2026");
        }
    }

    /** The hour of a PDF is the one the screen shows, whatever zone the server runs in. */
    @Test
    void lHeureDUnPdfEstCelleDeLEvenementQuelQueSoitLeFuseauDuServeur() throws IOException {
        TimeZone serveur = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Kiritimati")); // UTC+14: 17:00Z is the 29th there
            for (FormatPlanning format : FormatPlanning.values()) {
                String pdf = textOf(service.exportAnimateurPdfPublie(planning(), "A-ADA", format));
                assertThat(pdf).contains("publiée le 28/06/2026 à 19:00").contains("Version publiée le 28/06 à 19 h");
            }
            assertThat(textOf(service.exportGlobalPdf(planning()))).contains("résolue le 01/07/2026 à 10:30");
        } finally {
            TimeZone.setDefault(serveur);
        }
    }

    /** An instance set to another zone prints its times in that zone: 17:00Z is 02:00 the next day in Tokyo. */
    @Test
    void anInstanceZoneOtherThanParisMovesTheHourOfAPdfAndOfTheFeed() throws IOException {
        var zone = java.time.ZoneId.of("Asia/Tokyo");
        var tokyo = new PlanningExportService(
                new ApplicationLinks(Optional.empty()),
                new AnimateurPlanningPdf(new PdfTheme(zone), TYPOLOGIES),
                new AnimateurFeuillePdf(new PdfTheme(zone), TYPOLOGIES),
                new GlobalPlanningPdf(new PdfTheme(zone), TYPOLOGIES),
                new PlanningIcs(ProductName.neutral(), "Asia/Tokyo"),
                PROVENANCE,
                null);

        for (FormatPlanning format : FormatPlanning.values()) {
            assertThat(textOf(tokyo.exportAnimateurPdfPublie(planning(), "A-ADA", format)))
                    .contains("publiée le 29/06/2026 à 02:00")
                    .contains("Version publiée le 29/06 à 2 h");
        }
        assertThat(textOf(tokyo.exportGlobalPdf(planning()))).contains("résolue le 01/07/2026 à 17:30");
        assertThat(tokyo.exportAnimateurIcs(planning(), "A-ADA")).contains("TZID=Asia/Tokyo");
    }

    /** Whom to warn and where to start are on page one of the booklet and on the sheet, from the same view. */
    @Test
    void lePapierDitQuiPrevenirEtPuisParOuCommencer() throws IOException {
        PlanningExportService avecContact = withContact(new ContactOrganisation("06 11 22 33 44", "orga@exemple.org"));

        for (FormatPlanning format : FormatPlanning.values()) {
            String texte = flat(avecContact.exportAnimateurPdf(planning(), "A-ADA", format));
            assertThat(texte)
                    .as(format.toString())
                    .contains("Un empêchement ? Prévenez l'organisation (06 11 22 33 44, orga@exemple.org), puis "
                            + "proposez un échange depuis votre espace.")
                    .contains("Premier jour : vendredi 14 août, 9 h, Stratèges Associés, avec Alan Turing");
            // Nothing about the person that the document did not already print.
            assertThat(texte).doesNotContain("1990");
        }
        // An édition that set no contact still says what to do.
        assertThat(flat(service.exportAnimateurPdf(planning(), "A-ADA")))
                .contains("Un empêchement ? Prévenez l'organisation, puis proposez un échange depuis votre espace.");
    }

    /** A young person's papers carry what protects their breaks — in plain words, never the word that says why. */
    @Test
    void lePapierDUnJeuneDitSesPausesSansLeNommer() throws IOException {
        PlanningEvenement planning = planning();
        planning.getAnimateurs().stream()
                .filter(animateur -> "A-ADA".equals(animateur.getId()))
                .forEach(animateur -> animateur.setDateNaissance(LocalDate.of(2010, 1, 1)));

        for (FormatPlanning format : FormatPlanning.values()) {
            String texte = flat(service.exportAnimateurPdf(planning, "A-ADA", format));
            assertThat(texte)
                    .as(format.toString())
                    .contains("Vos pauses : une pause d'au moins 30 minutes après 4 h 30 de travail d'affilée")
                    .contains("12 heures de repos")
                    .containsIgnoringCase("8 heures de travail au plus")
                    .doesNotContainIgnoringCase("mineur");
            assertThat(textOf(service.exportAnimateurPdf(planning(), "A-ADA", format)))
                    .as("an adult's " + format)
                    .doesNotContain("Vos pauses :");
        }
    }

    /** « Lieu non précisé » says nothing: with no known place, no place is named, in either layout. */
    @Test
    void sansLieuConnuLePapierNeParleDAucunLieu() throws IOException {
        for (FormatPlanning format : FormatPlanning.values()) {
            assertThat(textOf(service.exportAnimateurPdf(planningFestival(), "A-ADA", format)))
                    .as(format.toString())
                    .doesNotContain("Lieu non précisé")
                    .doesNotContain("par lieu")
                    .doesNotContain("Vos lieux");
        }
    }

    /** The administrator's download is found by the person and the édition, not by an identifier. */
    @Test
    void leTelechargementDeLAdministrationPorteLaPersonneEtLEdition() {
        assertThat(service.animateurPdfFileName(planning(), "A-ADA", FormatPlanning.LIVRET))
                .isEqualTo("planning-Ada-Lovelace-Edition-de-test.pdf");
        assertThat(service.animateurPdfFileName(planning(), "A-ADA", FormatPlanning.FEUILLE))
                .isEqualTo("planning-Ada-Lovelace-Edition-de-test-feuille.pdf");
    }

    /** The name travels in a header that carries ASCII only, and the frontend reads it back from there. */
    @Test
    void leNomDuFichierEstEnLettresLatinesSansAccent() {
        assertThat(PlanningExportService.planningFileName("Łukasz Żółć", "pdf")).isEqualTo("planning-Lukasz-Zolc.pdf");
        assertThat(PlanningExportService.planningFileName("Éléonore Müller", "pdf"))
                .isEqualTo("planning-Eleonore-Muller.pdf");
        assertThat(PlanningExportService.asciiSlug("Дмитрий")).isEmpty();
        // Nothing Latin left: the identifier names the file instead.
        Animateur cyrillique = new Animateur("A-DM", "Дмитрий", "Иванов", LocalDate.of(1990, 1, 1), false);
        assertThat(service.animateurPdfFileName(
                        new PlanningEvenement(LocalDate.of(2026, 7, 1), List.of(cyrillique), List.of()),
                        "A-DM",
                        FormatPlanning.LIVRET))
                .contains("A-DM")
                .matches("[A-Za-z0-9._-]+");
    }

    /** The sheet's code is 21 mm at least: what a home printer's output can still be scanned from. */
    @Test
    void leQrCodeDeLaFeuilleFaitVingtEtUnMillimetresAuMoins() {
        assertThat(AnimateurFeuillePdf.QR_COTE).isGreaterThanOrEqualTo(21f / 25.4f * 72f);
    }

    /** An édition never solved says so rather than leaving the reader to guess. */
    @Test
    void uneEditionJamaisResolueLeDitDansLePied() throws IOException {
        assertThat(textOf(withoutDate().exportAnimateurPdf(planning(), "A-ADA")))
                .contains("« Édition de test », jamais résolue");
    }

    /** Same for an édition whose plan was never communicated. */
    @Test
    void uneEditionJamaisPublieeLeDitDansLePied() throws IOException {
        assertThat(textOf(withoutDate().exportAnimateurPdfPublie(planning(), "A-ADA")))
                .contains("« Édition de test », jamais publiée");
    }

    /**
     * The bug this split exists to remove: a solve run after the publication
     * moved the footer's date without moving a single line of the document.
     * An animateur's PDF renders the published plan, so it is dated by its
     * publication — the later solve must not show through.
     */
    @Test
    void lePdfDUnAnimateurEstDateParSaPublicationPasParUnSolvePosterieur() throws IOException {
        assertThat(textOf(service.exportAnimateurPdfPublie(planning(), "A-ADA")))
                .contains("publiée le 28/06/2026")
                .doesNotContain("résolue le");
    }

    /** The administration's own export still renders — and dates — the working plan. */
    @Test
    void lExportDeLAdministrationResteDateParLaResolution() throws IOException {
        assertThat(textOf(service.exportAnimateurPdf(planning(), "A-ADA")))
                .contains("résolue le 01/07/2026")
                .doesNotContain("publiée le");
    }

    /**
     * RGAA 13.3: a reader's software announces the document by its title and
     * reads it in its language — on the three documents, the two individual
     * layouts included. And none claims a structure it does not have: the
     * three documents, written in HTML, are tagged (PDF/UA, the booklet's
     * tree checked by {@link #theBookletIsTaggedForAScreenReader}). A document
     * must never carry a « tagged » flag over an empty tree, which would make
     * it read as blank.
     */
    @Test
    void everyPdfCarriesATitleALanguageAndOnlyTheStructureItHas() throws IOException {
        PlanningEvenement planning = planning();
        record Expected(String title, byte[] pdf, boolean tagged) {}
        List<Expected> documents = List.of(
                new Expected("Planning individuel — Ada Lovelace", service.exportAnimateurPdf(planning, "A-ADA"), true),
                new Expected(
                        "Planning individuel — Ada Lovelace",
                        service.exportAnimateurPdf(planning, "A-ADA", FormatPlanning.FEUILLE),
                        true),
                new Expected("Planning global — Édition de test", service.exportGlobalPdf(planning), true));

        for (Expected document : documents) {
            try (PDDocument pdf = Loader.loadPDF(document.pdf())) {
                assertThat(pdf.getDocumentInformation().getTitle()).isEqualTo(document.title());
                assertThat(pdf.getDocumentCatalog().getLanguage()).isEqualTo("fr-FR");
                assertThat(pdf.getDocumentCatalog().getStructureTreeRoot() != null)
                        .isEqualTo(document.tagged());
                assertThat(pdf.getDocumentCatalog().getMarkInfo() != null
                                && pdf.getDocumentCatalog().getMarkInfo().isMarked())
                        .isEqualTo(document.tagged());
            }
        }
    }

    /** Opquast 241: each document opens with an outline mirroring its headings, days and stands under their section. */
    @Test
    void everyPdfCarriesAnOutlineOfItsHeadings() throws IOException {
        PlanningEvenement planning = planning();

        assertThat(outlineOf(service.exportAnimateurPdf(planning, "A-ADA")))
                .contains("Vos journées", "Avec qui, et où")
                .anyMatch(titre -> titre.contains("14 août"));
        assertThat(outlineOf(service.exportAnimateurPdf(planning, "A-ADA", FormatPlanning.FEUILLE)))
                .containsExactly("Calendrier", "Avec qui, et où");
        assertThat(outlineOf(service.exportGlobalPdf(planning)))
                .contains("Sommaire", "Par journée", "Par stand", "Animateurs", "Stratèges Associés")
                .anyMatch(titre -> titre.startsWith("Jour 1 — "));
    }

    /** Every bookmark title of the document, children after their parent. */
    private static List<String> outlineOf(byte[] pdf) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            List<String> titles = new ArrayList<>();
            collect(document.getDocumentCatalog().getDocumentOutline(), titles);
            return titles;
        }
    }

    private static void collect(PDOutlineNode node, List<String> titles) {
        if (node == null) {
            return;
        }
        node.children().forEach(item -> {
            titles.add(item.getTitle());
            collect(item, titles);
        });
    }

    private static PlanningExportService withContact(ContactOrganisation contact) {
        ExportProvenance avecContact = new ExportProvenance() {
            @Override
            public ContactOrganisation contact() {
                return contact;
            }

            @Override
            public Provenance courante() {
                return PROVENANCE.courante();
            }

            @Override
            public Provenance publiee() {
                return PROVENANCE.publiee();
            }
        };
        return new PlanningExportService(
                new ApplicationLinks(Optional.empty()),
                new AnimateurPlanningPdf(new PdfTheme(), TYPOLOGIES),
                new AnimateurFeuillePdf(new PdfTheme(), TYPOLOGIES),
                new GlobalPlanningPdf(new PdfTheme(), TYPOLOGIES),
                new PlanningIcs(),
                avecContact,
                null);
    }

    /** A provenance carrying no date at all, whichever plan is asked for. */
    private static PlanningExportService withoutDate() {
        return new PlanningExportService(
                new ApplicationLinks(Optional.empty()),
                new AnimateurPlanningPdf(new PdfTheme(), TYPOLOGIES),
                new AnimateurFeuillePdf(new PdfTheme(), TYPOLOGIES),
                new GlobalPlanningPdf(new PdfTheme(), TYPOLOGIES),
                new PlanningIcs(),
                new ExportProvenance() {
                    @Override
                    public Provenance courante() {
                        return new Provenance(EDITION, null, Nature.RESOLUTION);
                    }

                    @Override
                    public Provenance publiee() {
                        return new Provenance(EDITION, null, Nature.PUBLICATION);
                    }
                },
                null);
    }

    private static String pageTextOf(byte[] pdf, int page) throws IOException {
        if (ReadingOrder.isTagged(pdf)) {
            return readText(pdf, page);
        }
        try (PDDocument document = Loader.loadPDF(pdf)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setStartPage(page);
            stripper.setEndPage(page);
            return stripper.getText(document);
        }
    }

    /** The text of the single page carrying that marker — a section is a page here. */
    private static String pageContaining(byte[] pdf, String marker) throws IOException {
        for (int page = 1; page <= pagesOf(pdf); page++) {
            String text = pageTextOf(pdf, page);
            if (text.contains(marker)) {
                return text;
            }
        }
        throw new AssertionError("aucune page ne porte « " + marker + " »");
    }

    private static int pagesOf(byte[] pdf) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            return document.getNumberOfPages();
        }
    }

    /** The text with every line break read as a space: a sentence wraps wherever the page does. */
    private static String flat(byte[] pdf) throws IOException {
        return textOf(pdf).replaceAll("\\s+", " ");
    }

    /**
     * What the document says: a tagged one as a screen reader reads it, one
     * line per element of its structure (see {@link ReadingOrder}); the others
     * as their text is written on the page.
     */
    private static String textOf(byte[] pdf) throws IOException {
        if (ReadingOrder.isTagged(pdf)) {
            return readText(pdf, 0);
        }
        try (PDDocument document = Loader.loadPDF(pdf)) {
            return new PDFTextStripper().getText(document);
        }
    }

    /**
     * The reading order's lines, then the page furniture a reader skips (the
     * foot of the page), of one page or of all of them ({@code 0}).
     */
    private static String readText(byte[] pdf, int page) throws IOException {
        List<ReadingOrder.Line> read = ReadingOrder.of(pdf);
        List<ReadingOrder.Line> furniture = ReadingOrder.furniture(pdf);
        StringBuilder text = new StringBuilder();
        for (int number = 1; number <= pagesOf(pdf); number++) {
            if (page != 0 && number != page) {
                continue;
            }
            for (List<ReadingOrder.Line> lines : List.of(read, furniture)) {
                for (ReadingOrder.Line line : lines) {
                    if (line.page() == number) {
                        text.append(line.text()).append('\n');
                    }
                }
            }
        }
        return text.toString();
    }

    private static void write(String nom, String text) throws IOException {
        Path dossier = Path.of("target", "sample-exports");
        Files.createDirectories(dossier);
        Files.writeString(dossier.resolve(nom), text, StandardCharsets.UTF_8);
    }

    /** Two animateurs on one stand, a geocoded stand, and a day with no seat for Ada. */
    private static PlanningEvenement planning() {
        Stand strategie = new Stand("STAND-1", "Stratèges Associés", Set.of("STRATEGIE"), 1, 2, false);
        Stand vedette = new Stand("STAND-2", "Éditeur Vedette", Set.of("AMBIANCE"), 1, 2, false);
        vedette.setEmplacement(new Emplacement("EMP-1", "Kiosque Central", 48.8566, 2.3522));

        Creneau matinJ1 = new Creneau(1L, 1, LocalDate.of(2026, 8, 14), LocalTime.of(9, 0), LocalTime.of(13, 0));
        Creneau matinJ2 = new Creneau(2L, 2, LocalDate.of(2026, 8, 15), LocalTime.of(9, 0), LocalTime.of(13, 0));

        Animateur ada = new Animateur("A-ADA", "Ada", "Lovelace", LocalDate.of(1990, 1, 1), false);
        Animateur alan = new Animateur("A-ALAN", "Alan", "Turing", LocalDate.of(1992, 2, 2), false);

        List<PosteAffectation> postes = new ArrayList<>();
        postes.add(poste("p1", strategie, matinJ1, ada));
        postes.add(poste("p2", strategie, matinJ1, alan));
        postes.add(poste("p3", vedette, matinJ1, ada));
        postes.add(poste("p4", strategie, matinJ2, alan));
        postes.add(poste("p5", vedette, matinJ2, null));

        return new PlanningEvenement(
                LocalDate.of(2026, 8, 14), new ArrayList<>(List.of(ada, alan)), new ArrayList<>(postes));
    }

    /**
     * Three shifts a day for four weeks — the shape that used to be cut: the
     * more weeks the calendar holds, the shorter its rows, and a fixed height
     * dropped whatever came last in the box.
     */
    private static PlanningEvenement planningJourneesChargees() {
        Stand matinal = new Stand("STAND-M", "Stand du matin", Set.of("STRATEGIE"), 1, 4, false);
        Stand midi = new Stand("STAND-D", "Stand de midi", Set.of("AMBIANCE"), 1, 4, false);
        Stand soir = new Stand("STAND-S", "Stand du soir", Set.of("STRATEGIE"), 1, 4, false);

        Animateur ada = new Animateur("A-ADA", "Ada", "Lovelace", LocalDate.of(1990, 1, 1), false);
        Animateur alan = new Animateur("A-ALAN", "Alan", "Turing", LocalDate.of(1992, 2, 2), false);
        Animateur grace = new Animateur("A-GRACE", "Grace", "Hopper", LocalDate.of(1991, 3, 3), false);
        Animateur byron = new Animateur("A-BYRON", "Ada", "Byron", LocalDate.of(1993, 4, 4), false);

        List<PosteAffectation> postes = new ArrayList<>();
        long creneauId = 1;
        for (int jour = 1; jour <= 28; jour++) {
            LocalDate date = LocalDate.of(2026, 8, 3).plusDays(jour - 1L);
            Creneau matin = new Creneau(creneauId++, jour, date, LocalTime.of(9, 0), LocalTime.of(12, 0));
            Creneau apresMidi = new Creneau(creneauId++, jour, date, LocalTime.of(13, 0), LocalTime.of(16, 0));
            Creneau soiree = new Creneau(creneauId++, jour, date, LocalTime.of(17, 0), LocalTime.of(20, 0));
            postes.add(poste("m-" + jour, matinal, matin, ada));
            postes.add(poste("m2-" + jour, matinal, matin, alan));
            postes.add(poste("d-" + jour, midi, apresMidi, ada));
            postes.add(poste("d2-" + jour, midi, apresMidi, grace));
            postes.add(poste("s-" + jour, soir, soiree, ada));
            postes.add(poste("s2-" + jour, soir, soiree, byron));
        }
        return new PlanningEvenement(
                LocalDate.of(2026, 8, 3), new ArrayList<>(List.of(ada, alan, grace, byron)), postes);
    }

    /**
     * A wider planning: the same stand met twice with the same person, a
     * hundred-strong set-up, and a day off — what the gathered team-mates and
     * the « effectif rather than names » rule need to be read on.
     */
    private static PlanningEvenement planningFestival() {
        Stand strategie = new Stand("STAND-1", "Stratèges Associés", Set.of("STRATEGIE"), 1, 4, false);
        Stand montage = new Stand("STAND-M", "Montage du festival", Set.of("AMBIANCE"), 1, 20, false);

        Animateur ada = new Animateur("A-ADA", "Ada", "Lovelace", LocalDate.of(1990, 1, 1), false);
        Animateur alan = new Animateur("A-ALAN", "Alan", "Turing", LocalDate.of(1992, 2, 2), false);
        Animateur grace = new Animateur("A-GRACE", "Grace", "Hopper", LocalDate.of(1991, 3, 3), false);
        List<Animateur> animateurs = new ArrayList<>(List.of(ada, alan, grace));

        Creneau montageCreneau =
                new Creneau(1L, 1, LocalDate.of(2026, 8, 14), LocalTime.of(13, 0), LocalTime.of(16, 0));
        Creneau j2 = new Creneau(2L, 2, LocalDate.of(2026, 8, 15), LocalTime.of(9, 0), LocalTime.of(13, 0));
        Creneau j3 = new Creneau(3L, 3, LocalDate.of(2026, 8, 16), LocalTime.of(9, 0), LocalTime.of(13, 0));
        Creneau j4 = new Creneau(4L, 4, LocalDate.of(2026, 8, 17), LocalTime.of(9, 0), LocalTime.of(13, 0));

        List<PosteAffectation> postes = new ArrayList<>();
        postes.add(poste("m-ada", montage, montageCreneau, ada));
        for (int i = 1; i <= 9; i++) {
            Animateur renfort = new Animateur("A-R" + i, "Renfort", String.valueOf(i), LocalDate.of(1990, 1, 1), false);
            animateurs.add(renfort);
            postes.add(poste("m-" + i, montage, montageCreneau, renfort));
        }
        postes.add(poste("p1", strategie, j2, ada));
        postes.add(poste("p2", strategie, j2, alan));
        postes.add(poste("p3", strategie, j3, ada));
        postes.add(poste("p4", strategie, j3, alan));
        postes.add(poste("p5", strategie, j4, ada));
        postes.add(poste("p6", strategie, j4, grace));
        // A day of the event Ada holds no seat on: her rest day.
        postes.add(poste(
                "p7",
                strategie,
                new Creneau(5L, 5, LocalDate.of(2026, 8, 18), LocalTime.of(9, 0), LocalTime.of(13, 0)),
                alan));

        return new PlanningEvenement(LocalDate.of(2026, 8, 14), animateurs, postes);
    }

    private static PosteAffectation poste(String id, Stand stand, Creneau creneau, Animateur animateur) {
        PosteAffectation poste = new PosteAffectation(id, stand, creneau);
        poste.setAnimateur(animateur);
        return poste;
    }
}
