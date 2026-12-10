package dev.sylvain.planning.service.export;

import dev.sylvain.planning.service.analyse.RapportConformite;
import dev.sylvain.planning.service.analyse.RapportConformite.Personne;
import dev.sylvain.planning.service.edition.EtiquetteEdition;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The compliance report as the document handed to a labour inspector: the
 * ceilings it was checked against, the breaches of each legal rule, one line
 * per animateur and an explicit section for the minors. Built on
 * {@link PdfTheme}, like every other document of the application.
 *
 * <p>It carries a name and the status of minor — never a date of birth, an
 * address or a contact: it is a document that leaves the organisation.</p>
 */
@ApplicationScoped
public class RapportConformitePdf {
    private static final String PERSON = "Personne";

    private final PdfTheme theme;

    @Inject
    public RapportConformitePdf(PdfTheme theme) {
        this.theme = theme;
    }

    public byte[] render(RapportConformite rapport) {
        return HtmlPdf.render("rapport-conformite", model(rapport));
    }

    /** What the template prints, every sentence and figure already written: the template lays out. */
    Map<String, Object> model(RapportConformite rapport) {
        String edition = rapport.editionNom() == null ? "" : rapport.editionNom();
        ExportProvenance.Provenance provenance = new ExportProvenance.Provenance(
                new EtiquetteEdition(rapport.editionNom(), null, null),
                rapport.publieLe(),
                ExportProvenance.Nature.PUBLICATION);
        Map<String, Object> data = new HashMap<>();
        data.put("title", "Rapport de conformité — " + edition);
        data.put("description", "Rapport de conformité de l'édition " + edition);
        data.put("headline", HtmlPdf.hex(theme.headline()));
        data.put("muted", HtmlPdf.hex(theme.muted()));
        data.put("accent", HtmlPdf.hex(theme.accent()));
        data.put("pill", HtmlPdf.hex(theme.pill()));
        data.put("font", HtmlPdf.FONT_FAMILY);
        data.put("generated", theme.generatedLine("rapport de conformité généré", rapport.genereLe()));
        data.put("provenance", theme.provenanceText(provenance));
        data.put("name", edition);
        data.put(
                "intro",
                "Plan publié le "
                        + PdfTheme.GENERATED_AT_FORMAT.format(rapport.publieLe().atZone(theme.zone()))
                        + " — travail effectif ; dimanche, jours fériés et nuit comptés en amplitude.");
        data.put(
                "ceilingsTitle",
                "Plafonds en vigueur au "
                        + PdfTheme.GENERATED_AT_FORMAT.format(rapport.genereLe().atZone(theme.zone())));
        data.put(
                "ceilingsNote",
                "Les paramètres légaux de l'édition tels qu'ils sont à cette date, qui peuvent différer de ceux "
                        + "du jour de la publication.");
        data.put("ceilings", ceilings(rapport));
        data.put(
                "changedValues",
                rapport.plafonds().ecartsAuxDefauts().stream()
                        .map(ecart -> "Valeur modifiée : " + ecart)
                        .toList());
        RapportConformite.Synthese s = rapport.synthese();
        data.put(
                "summary",
                s.personnes() + " personne(s) planifiée(s), dont " + s.mineurs() + " mineur(s). " + s.ecarts()
                        + " écart(s) aux règles légales, " + s.semainesEnDepassement()
                        + " semaine(s) au-dessus du plafond hebdomadaire. Travail effectif : " + h(s.heuresTravail())
                        + " h ; dimanche : " + h(s.heuresDimanche()) + " h ; jours fériés : " + h(s.heuresFerie())
                        + " h ; nuit après 22 h : " + h(s.heuresNuit()) + " h.");
        data.put("rules", rules(rapport));
        data.put("people", people(rapport.personnes()));
        // The template is strict about keys: what is absent is declared absent.
        data.put("minors", null);
        data.put("noRepresentative", null);
        data.put("authorisations", null);
        data.put("authorisationsTitle", null);
        data.put("breaches", null);
        List<Personne> mineurs =
                rapport.personnes().stream().filter(Personne::mineur).toList();
        if (!mineurs.isEmpty()) {
            data.put("minors", minors(mineurs));
            data.put(
                    "noRepresentative",
                    rapport.mineursSansRepresentant().isEmpty()
                            ? null
                            : "Représentant légal non renseigné : "
                                    + rapport.mineursSansRepresentant().stream()
                                            .map(RapportConformite.MinorWithoutRepresentative::nom)
                                            .collect(Collectors.joining(", "))
                                    + ".");
            data.put(
                    "authorisations",
                    rapport.autorisationsManquantes().stream()
                            .map(a -> a.nom() + " : " + a.label())
                            .toList());
            data.put("authorisationsTitle", "Autorisations manquantes (Code du travail, art. L4153-3 et D4153-5) :");
        }
        List<Personne> avecEcarts = rapport.personnes().stream()
                .filter(p -> !p.ecartsDetail().isEmpty())
                .toList();
        if (!avecEcarts.isEmpty()) {
            List<Row> rows = new ArrayList<>();
            for (Personne p : avecEcarts) {
                p.ecartsDetail()
                        .forEach(e -> rows.add(row(plain(p.nom()), plain(e.libelle()), alert(e.texte(), true))));
            }
            data.put("breaches", new Table(List.of(PERSON, "Règle", "Constat"), rows, true));
        }
        return data;
    }

    /** A table of the report: its column headers, and whether the first cell of a row names it. */
    public record Table(List<String> headers, List<Row> rows, boolean rowHeader) {}

    /** One row of a {@link Table}, as many cells as the table has headers. */
    public record Row(List<Cell> cells) {}

    /** One cell: its text, in the alert style when the figure is a breach. */
    public record Cell(String text, boolean alert) {}

    private static Cell plain(String text) {
        return alert(text, false);
    }

    private static Cell alert(String text, boolean alert) {
        return new Cell(text, alert);
    }

    private static Row row(Cell... cells) {
        return new Row(List.of(cells));
    }

    private Table ceilings(RapportConformite rapport) {
        var p = rapport.plafonds();
        return new Table(
                List.of("Semaine (majeur)", "Semaine (mineur)", "Vacation", "Repos quotidien minimal"),
                List.of(row(
                        plain(RapportConformite.hoursLabel(p.hebdomadaireMajeurHeures())),
                        plain(RapportConformite.hoursLabel(p.hebdomadaireMineurHeures())),
                        plain(RapportConformite.hoursLabel(p.vacationHeures())),
                        plain(RapportConformite.hoursLabel(p.reposQuotidienHeures())))),
                false);
    }

    private Table rules(RapportConformite rapport) {
        return new Table(
                List.of("Règle légale", "Écarts"),
                rapport.regles().stream()
                        .map(r -> row(plain(r.libelle()), alert(String.valueOf(r.ecarts()), r.ecarts() > 0)))
                        .toList(),
                false);
    }

    private Table people(List<Personne> personnes) {
        List<Row> rows = new ArrayList<>();
        for (Personne p : personnes) {
            boolean depasse = !p.semainesEnDepassement().isEmpty();
            rows.add(row(
                    plain(p.nom()),
                    plain(p.mineur() ? "oui" : "non"),
                    plain(h(p.heuresTotal())),
                    plain(h(p.plafondHebdomadaire())),
                    alert(depasse ? String.join(", ", p.semainesEnDepassement()) : "—", depasse),
                    plain(h(p.heuresDimanche())),
                    plain(h(p.heuresFerie())),
                    plain(h(p.heuresNuit())),
                    plain(p.reposQuotidienMinHeures() == null ? "—" : h(p.reposQuotidienMinHeures()))));
        }
        return new Table(
                List.of(
                        PERSON,
                        "Mineur",
                        "Total (h)",
                        "Plafond (h/sem.)",
                        "Semaines au-dessus",
                        "Dim. (h)",
                        "Fériés (h)",
                        "Nuit (h)",
                        "Repos min. (h)"),
                rows,
                true);
    }

    /** Each minor: either the explicit confirmation, or the breaches. */
    private Table minors(List<Personne> mineurs) {
        List<Row> rows = new ArrayList<>();
        for (Personne p : mineurs) {
            if (p.ecartsDetail().isEmpty() && p.semainesEnDepassement().isEmpty()) {
                rows.add(row(
                        plain(p.nom()),
                        plain("Aucun écart relevé : pas de poste de nuit ni de jour férié, durées quotidienne et "
                                + "hebdomadaire sous les plafonds, repos respectés.")));
            } else {
                StringBuilder constat = new StringBuilder();
                p.semainesEnDepassement()
                        .forEach(w -> constat.append("Semaine ")
                                .append(w)
                                .append(" au-dessus du plafond de ")
                                .append(h(p.plafondHebdomadaire()))
                                .append(" h. "));
                p.ecartsDetail()
                        .forEach(e -> constat.append(e.libelle())
                                .append(" : ")
                                .append(e.texte())
                                .append(". "));
                rows.add(row(plain(p.nom()), alert(constat.toString().trim(), true)));
            }
        }
        return new Table(List.of(PERSON, "Constat"), rows, true);
    }

    private static String h(double heures) {
        return String.format(Locale.FRANCE, "%.2f", heures);
    }
}
