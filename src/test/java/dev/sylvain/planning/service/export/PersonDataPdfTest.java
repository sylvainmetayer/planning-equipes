package dev.sylvain.planning.service.export;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The export of a person's data is tagged, and names nobody in the properties of the file. */
class PersonDataPdfTest {

    private final PersonDataPdf pdf = new PersonDataPdf(new PdfTheme());

    private static PersonDataPdf.Part part() {
        return new PersonDataPdf.Part(
                "Édition de test",
                "A1",
                List.of(
                        new PersonDataPdf.Block(
                                "animateur",
                                List.of("nom", "prenom"),
                                List.of(List.of("Martin", "Alice"), List.of("Petit"))),
                        new PersonDataPdf.Block(
                                "animateur_contact",
                                List.of("email", "telephone", "urgence", "note", "adresse", "ville"),
                                List.of(List.of("alice@example.org", "0600000000", "Bob", "RAS", "1 rue X", "Lyon")))));
    }

    @Test
    void everyTableOfThePersonIsInTheStructureTree() throws Exception {
        byte[] bytes = pdf.render(List.of(part()), Instant.parse("2026-07-01T09:00:00Z"));
        Files.createDirectories(Path.of("target/apercu"));
        Files.write(Path.of("target/apercu/donnees-personnelles.pdf"), bytes);

        assertThat(ReadingOrder.isTagged(bytes)).isTrue();
        List<String> lines =
                ReadingOrder.of(bytes).stream().map(ReadingOrder.Line::toString).toList();
        assertThat(lines)
                .contains(
                        "H1 Vos données personnelles",
                        "H2 Édition de test — fiche A1",
                        "TH Nom",
                        "TD Martin",
                        "TD Alice",
                        "TH Email",
                        "TD alice@example.org",
                        "TH Ville",
                        "TD Lyon")
                .anyMatch(l -> l.contains("DONNÉES PERSONNELLES, À CONSERVER AVEC SOIN"));
    }

    @Test
    void theFileNamesNobodyInItsProperties() throws Exception {
        byte[] bytes = pdf.render(List.of(part()), Instant.now());

        try (var document = org.apache.pdfbox.Loader.loadPDF(bytes)) {
            var info = document.getDocumentInformation();
            assertThat(info.getTitle() + info.getSubject() + info.getAuthor() + info.getKeywords())
                    .doesNotContain("Martin", "Alice", "A1");
        }
    }
}
