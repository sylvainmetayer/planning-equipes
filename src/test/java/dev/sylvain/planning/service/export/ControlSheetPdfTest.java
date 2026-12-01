package dev.sylvain.planning.service.export;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.service.edition.EtiquetteEdition;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

/** The control sheet prints the number and the notice, on every page, and a day of event size fits. */
class ControlSheetPdfTest {

    private static final LocalDate DAY = LocalDate.of(2026, 7, 11);
    private final ControlSheetPdf pdf = new ControlSheetPdf(new PdfTheme());
    private final ExportProvenance.Provenance provenance =
            new ExportProvenance.Provenance(EtiquetteEdition.INCONNUE, null, ExportProvenance.Nature.RESOLUTION);

    private static String page(byte[] bytes, int page) throws Exception {
        PdfReader reader = new PdfReader(bytes);
        try {
            return new PdfTextExtractor(reader).getTextFromPage(page);
        } finally {
            reader.close();
        }
    }

    private static int pages(byte[] bytes) throws Exception {
        PdfReader reader = new PdfReader(bytes);
        try {
            return reader.getNumberOfPages();
        } finally {
            reader.close();
        }
    }

    @Test
    void printsTheNumberTheGapAndTheNotice() throws Exception {
        byte[] bytes = pdf.render(
                DAY,
                List.of(
                        new ControlSheetPdf.Line(
                                "Buvette",
                                "Hall",
                                LocalTime.of(10, 0),
                                LocalTime.of(12, 0),
                                "Ada Lovelace",
                                "06 99 88 77 66",
                                null),
                        new ControlSheetPdf.Line(
                                "Buvette", "Hall", LocalTime.of(10, 0), LocalTime.of(12, 0), null, null, null)),
                provenance,
                Instant.parse("2026-07-10T18:30:00Z"));

        String text = page(bytes, 1);
        assertThat(text)
                .contains("Ada Lovelace")
                .contains("06 99 88 77 66")
                .contains("À POURVOIR")
                .contains("DONNÉES PERSONNELLES — À DÉTRUIRE APRÈS L'ÉVÉNEMENT")
                .contains("édité le 10/07/2026 à 20:30");
    }

    @Test
    void marksAStandClosedInTheDay() throws Exception {
        byte[] bytes = pdf.render(
                DAY,
                List.of(new ControlSheetPdf.Line(
                        "Buvette",
                        null,
                        LocalTime.of(10, 0),
                        LocalTime.of(12, 0),
                        "Ada Lovelace",
                        null,
                        "fermé depuis 15 h 00 — Orage")),
                provenance,
                Instant.now());

        assertThat(page(bytes, 1).replace("\n", "")).contains("Buvette — fermé depuis 15 h 00 — Orage");
    }

    @Test
    void aDayOfEventSizeFitsAndEveryPageCarriesTheNotice() throws Exception {
        List<ControlSheetPdf.Line> lines = new ArrayList<>();
        for (int stand = 0; stand < 65; stand++) {
            for (int person = 0; person < 4; person++) {
                lines.add(new ControlSheetPdf.Line(
                        "Stand " + stand,
                        "Zone " + stand % 5,
                        LocalTime.of(9 + person * 3, 0),
                        LocalTime.of(12 + person * 3, 0),
                        "Personne " + stand + "-" + person,
                        "06 00 00 " + (10 + person) + " " + (10 + stand),
                        null));
            }
        }
        byte[] bytes = pdf.render(DAY, lines, provenance, Instant.now());

        int count = pages(bytes);
        assertThat(count).isBetween(2, 30);
        for (int p = 1; p <= count; p++) {
            assertThat(page(bytes, p)).contains("À DÉTRUIRE APRÈS L'ÉVÉNEMENT");
        }
    }
}
