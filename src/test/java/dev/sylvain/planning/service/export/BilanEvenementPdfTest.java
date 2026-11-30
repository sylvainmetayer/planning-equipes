package dev.sylvain.planning.service.export;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.service.analyse.EquiteService.SyntheseColonne;
import dev.sylvain.planning.service.analyse.RealisedSource.RealisedNature;
import dev.sylvain.planning.service.analyse.RealisedVsPlanned;
import dev.sylvain.planning.service.analyse.RealisedVsPlanned.GapCounts;
import dev.sylvain.planning.service.analyse.RealisedVsPlanned.GapTotal;
import dev.sylvain.planning.service.analyse.RealisedVsPlanned.RealisedDay;
import dev.sylvain.planning.service.edition.EtiquetteEdition;
import dev.sylvain.planning.service.espace.EchangeStatisticsService;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

/** What the end-of-event summary says, read back as text, and that it stays on two pages. */
class BilanEvenementPdfTest {

    private static final EtiquetteEdition EDITION =
            new EtiquetteEdition("Festival test", LocalDate.parse("2026-07-10"), LocalDate.parse("2026-07-12"));
    private static final ExportProvenance.Provenance PROVENANCE = new ExportProvenance.Provenance(
            EDITION, Instant.parse("2026-06-28T17:00:00Z"), ExportProvenance.Nature.PUBLICATION);

    private final BilanEvenementPdf pdf = new BilanEvenementPdf(new PdfTheme());

    private static GapCounts counts(int published, int absences, int replacements, int empty, int lost) {
        return GapCounts.of(
                published, absences, replacements, empty, 0, 0, published * 60, (published - empty) * 60, lost);
    }

    private static RealisedVsPlanned report(int days, int stands, int absences) {
        List<RealisedDay> realisedDays = new ArrayList<>();
        List<GapTotal> byDay = new ArrayList<>();
        for (int i = 0; i < days; i++) {
            LocalDate date = LocalDate.parse("2026-07-01").plusDays(i);
            realisedDays.add(new RealisedDay(date, true, Instant.parse("2026-06-28T17:00:00Z"), false));
            byDay.add(new GapTotal(date.toString(), date.toString(), counts(20, absences, absences, absences, i)));
        }
        List<GapTotal> byStand = new ArrayList<>();
        for (int i = 0; i < stands; i++) {
            byStand.add(new GapTotal("S" + i, "Stand " + i, counts(10, absences, absences, absences, 60 + i)));
        }
        return new RealisedVsPlanned(
                true,
                RealisedNature.DECLARED,
                true,
                LocalDate.parse("2026-12-01"),
                realisedDays,
                List.of(),
                byStand,
                byDay,
                List.of(),
                counts(20 * days, absences, absences, absences, 120));
    }

    private byte[] render(RealisedVsPlanned report) {
        return pdf.render(new BilanEvenement(
                PROVENANCE,
                report,
                42,
                new SyntheseColonne(12.0, 4.0, 30.0, 3.0),
                EchangeStatisticsService.compute(
                        List.of(), null, null, false, ZoneId.of("Europe/Paris"), Map.of(), Map.of()),
                List.of(new BilanEvenement.Coverage("Jeux de plateau", 12, 40.0)),
                Instant.parse("2026-12-01T09:00:00Z")));
    }

    private static String text(byte[] bytes) throws IOException {
        PdfReader reader = new PdfReader(bytes);
        try {
            PdfTextExtractor extractor = new PdfTextExtractor(reader);
            StringBuilder text = new StringBuilder();
            for (int page = 1; page <= reader.getNumberOfPages(); page++) {
                text.append(extractor.getTextFromPage(page)).append('\n');
            }
            return text.toString();
        } finally {
            reader.close();
        }
    }

    @Test
    void withoutAnyEnteredAbsenceItSaysItStaysOnThePublishedPlan() throws IOException {
        String text = text(render(report(3, 4, 0)));

        assertThat(text)
                .contains("BILAN DE FIN D'ÉVÉNEMENT", "Festival test", "42", "animateurs planifiés")
                .contains("Aucune absence n'a été saisie", "s'en tient au planning publié")
                .contains(
                        "Jour par jour",
                        "Couverture par catégorie de jeu",
                        "Jeux de plateau",
                        "Stands les plus touchés",
                        "Heures par animateur : médiane 12,0 h")
                .doesNotContain("€");
    }

    @Test
    void withAbsencesItSaysWhereTheyComeFrom() throws IOException {
        assertThat(text(render(report(3, 4, 2)))).contains("Les absences sont celles saisies");
    }

    @Test
    void aSeasonOfAHundredAndTwentyDaysAndFourHundredStandsStaysOnTwoPages() throws IOException {
        byte[] bytes = render(report(120, 400, 3));

        assertThat(new PdfReader(bytes).getNumberOfPages()).isEqualTo(2);
        assertThat(text(bytes)).contains("392 autre(s) stand(s)", "sur 120");
    }
}
