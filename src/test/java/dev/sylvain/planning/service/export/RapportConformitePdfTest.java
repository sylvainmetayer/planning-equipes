package dev.sylvain.planning.service.export;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.service.analyse.RapportConformite;
import dev.sylvain.planning.service.rh.AutorisationsMineur;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The compliance report is read through its structure: tables with headers, a section per question. */
class RapportConformitePdfTest {

    private final RapportConformitePdf pdf = new RapportConformitePdf(new PdfTheme());

    private static RapportConformite.Personne person(String nom, boolean mineur, List<String> weeks) {
        return new RapportConformite.Personne(
                nom,
                nom,
                mineur,
                Map.of(),
                30.5,
                mineur ? 35 : 44,
                weeks,
                2,
                0,
                1.5,
                mineur ? 12.0 : null,
                weeks.isEmpty() ? List.of() : List.of(new RapportConformite.Breach("R", "Semaine", "44 h dépassées")));
    }

    private static RapportConformite report(List<RapportConformite.Personne> people) {
        return new RapportConformite(
                "e1",
                "Édition de test",
                Instant.parse("2026-06-28T17:00:00Z"),
                Instant.parse("2026-07-01T09:00:00Z"),
                new RapportConformite.Plafonds(44, 35, 10, 11, List.of("repos quotidien : 12 h au lieu de 11 h")),
                new RapportConformite.Synthese(people.size(), 1, 1, 1, 61, 4, 0, 3),
                List.of("2026-W28"),
                List.of(new RapportConformite.Regle("R", "Plafond hebdomadaire", false, 1)),
                people,
                List.of(new RapportConformite.MinorWithoutRepresentative("b", "Bruno Petit")),
                List.of(new RapportConformite.MissingAuthorisation(
                        "b",
                        "Bruno Petit",
                        AutorisationsMineur.Type.INSPECTION_TRAVAIL,
                        AutorisationsMineur.Etat.DEMANDEE,
                        LocalDate.parse("2026-03-12"))));
    }

    @Test
    void theReportIsTaggedWithItsTablesAndSections() throws Exception {
        byte[] bytes = pdf.render(report(
                List.of(person("Alice Martin", false, List.of("2026-W28")), person("Bruno Petit", true, List.of()))));
        Files.createDirectories(Path.of("target/apercu"));
        Files.write(Path.of("target/apercu/rapport-conformite.pdf"), bytes);

        assertThat(ReadingOrder.isTagged(bytes)).isTrue();
        List<String> lines =
                ReadingOrder.of(bytes).stream().map(ReadingOrder.Line::toString).toList();
        assertThat(lines)
                .contains(
                        "H1 Édition de test",
                        "H2 Synthèse",
                        "H2 Personnes",
                        "H2 Mineurs",
                        "H2 Détail des écarts",
                        "TH Alice Martin",
                        "TD 30,50",
                        "TH Bruno Petit")
                .anyMatch(l -> l.contains("Valeur modifiée : repos quotidien : 12 h au lieu de 11 h"))
                .anyMatch(l -> l.contains("Aucun écart relevé"))
                .anyMatch(l -> l.contains("Représentant légal non renseigné : Bruno Petit."))
                .anyMatch(l ->
                        l.contains("Bruno Petit : autorisation de l'inspection du travail : demandée le 12/03/2026"));
        assertThat(lines.stream().filter(l -> l.startsWith("TH ")).filter(l -> l.contains("Alice")))
                .hasSize(2);
    }

    @Test
    void anEditionWithoutMinorsSaysSo() throws Exception {
        byte[] bytes = pdf.render(report(List.of(person("Alice Martin", false, List.of()))));

        assertThat(ReadingOrder.of(bytes).stream().map(ReadingOrder.Line::toString))
                .anyMatch(l -> l.contains("Aucun mineur n'est planifié dans cette édition."))
                .noneMatch(l -> l.equals("H2 Détail des écarts"));
    }
}
