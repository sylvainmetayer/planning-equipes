package dev.sylvain.planning.service.export;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.service.edition.EtiquetteEdition;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.junit.jupiter.api.Test;

class StandAffichettePdfTest {

    private static final ExportProvenance.Provenance PROVENANCE = new ExportProvenance.Provenance(
            new EtiquetteEdition("Édition de test", LocalDate.parse("2026-07-10"), LocalDate.parse("2026-07-12")),
            Instant.parse("2026-06-28T17:00:00Z"),
            ExportProvenance.Nature.PUBLICATION);

    private static final LocalDate JOUR = LocalDate.parse("2026-07-11");

    private final StandAffichettePdf pdf = new StandAffichettePdf(new PdfTheme());

    private static List<StandAffichettePdf.Vacation> vacations() {
        return List.of(
                new StandAffichettePdf.Vacation(
                        LocalDateTime.parse("2026-07-11T10:00:00"),
                        LocalDateTime.parse("2026-07-11T14:00:00"),
                        2,
                        0,
                        List.of("Alice Martin", "Bruno Petit")),
                new StandAffichettePdf.Vacation(
                        LocalDateTime.parse("2026-07-11T14:00:00"),
                        LocalDateTime.parse("2026-07-11T18:00:00"),
                        1,
                        1,
                        List.of("Alice Martin")));
    }

    private static String pageText(byte[] bytes, int page) throws Exception {
        return ReadingOrder.of(bytes).stream()
                .filter(line -> line.page() == page)
                .map(ReadingOrder.Line::toString)
                .collect(java.util.stream.Collectors.joining("\n"));
    }

    @Test
    void aDayIsOnePageWithTheEmptySeatsSaid() throws Exception {
        byte[] bytes = pdf.render(new StandAffichettePdf.Contenu("Buvette", null, true, JOUR, vacations()), PROVENANCE);
        Files.write(Path.of("target/affichette-jour.pdf"), bytes);

        try (PDDocument document = Loader.loadPDF(bytes)) {
            assertThat(document.getNumberOfPages()).isEqualTo(1);
        }
        assertThat(pageText(bytes, 1))
                .contains("Samedi 11 juillet", "10:00", "Complet", "1 place à pourvoir", "Alice Martin");
    }

    @Test
    void withoutNamesTheStaffingIsTheOnlyThingSaid() throws Exception {
        byte[] bytes =
                pdf.render(new StandAffichettePdf.Contenu("Buvette", null, false, JOUR, vacations()), PROVENANCE);
        Files.write(Path.of("target/affichette-sans-noms.pdf"), bytes);

        assertThat(pageText(bytes, 1)).contains("Complet", "1 place à pourvoir").doesNotContain("Alice", "Bruno");
    }

    @Test
    void theWholeEventIsOneTablePerDayInTheTree() throws Exception {
        byte[] bytes =
                pdf.render(new StandAffichettePdf.Contenu("Buvette", "Hall", true, null, vacations()), PROVENANCE);
        Files.write(Path.of("target/affichette-evenement.pdf"), bytes);

        assertThat(ReadingOrder.isTagged(bytes)).isTrue();
        assertThat(ReadingOrder.of(bytes).stream().map(ReadingOrder.Line::toString))
                .contains("H1 Buvette", "H2 Samedi 11 juillet", "TH 10:00 – 14:00", "TD Alice Martin, Bruno Petit");
    }

    @Test
    void anEmptyEventSaysSo() throws Exception {
        byte[] bytes = pdf.render(new StandAffichettePdf.Contenu("Buvette", null, true, null, List.of()), PROVENANCE);

        assertThat(pageText(bytes, 1)).contains("Aucune affectation pour cet événement.");
    }

    @Test
    void theFileIsNamedAfterTheStand() {
        assertThat(StandAffichettePdf.fileName("Café des jeux", JOUR))
                .isEqualTo("affichette-Cafe-des-jeux-2026-07-11.pdf");
        assertThat(StandAffichettePdf.fileName("Théâtre", null)).isEqualTo("affichette-Theatre.pdf");
        assertThat(StandAffichettePdf.fileName("Buvette", null)).isEqualTo("affichette-Buvette.pdf");
    }
}
