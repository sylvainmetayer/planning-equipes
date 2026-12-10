package dev.sylvain.planning.service.export;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The sheet a responsable de stand prints for their stand: its published shifts
 * day by day, the seats still empty, and the names only when the content says
 * so — it is given the same decision the screen is, never one of its own.
 */
@ApplicationScoped
public class StandAffichettePdf {

    private final PdfTheme theme;

    @Inject
    public StandAffichettePdf(PdfTheme theme) {
        this.theme = theme;
    }

    /**
     * @param personnes first and last names, empty unless the stand is shown by name
     */
    public record Vacation(LocalDateTime debut, LocalDateTime fin, int pourvus, int vides, List<String> personnes) {}

    /**
     * @param jour the one day the sheet is about, {@code null} for the whole event
     */
    public record Contenu(
            String standNom, String emplacementNom, boolean nominatif, LocalDate jour, List<Vacation> vacations) {}

    /** {@code affichette-Buvette.pdf}, then {@code -2026-07-11} for a day: one file per stand, never one for all, in plain ASCII so a header carries it. */
    public static String fileName(String standNom, LocalDate jour) {
        String nom = PlanningExportService.asciiSlug(standNom);
        return "affichette-" + (nom.isEmpty() ? "stand" : nom) + (jour == null ? "" : "-" + jour) + ".pdf";
    }

    public byte[] render(Contenu contenu, ExportProvenance.Provenance provenance) {
        return HtmlPdf.render("affichette-stand", model(contenu, provenance, Instant.now()));
    }

    /** What the template prints, every sentence already written: the template lays out. */
    Map<String, Object> model(Contenu contenu, ExportProvenance.Provenance provenance, Instant generatedAt) {
        boolean oneDay = contenu.jour() != null;
        Map<String, Object> data = new HashMap<>();
        data.put("title", "Affichette — " + contenu.standNom());
        data.put("description", "Affichette du stand " + contenu.standNom() + ", " + provenance.editionNom());
        data.put("headline", HtmlPdf.hex(theme.headline()));
        data.put("muted", HtmlPdf.hex(theme.muted()));
        data.put("accent", HtmlPdf.hex(theme.accent()));
        data.put("font", HtmlPdf.FONT_FAMILY);
        data.put("generated", theme.generatedLine("affichette de stand générée", generatedAt));
        data.put("provenance", theme.provenanceText(provenance));
        data.put("name", contenu.standNom());
        data.put("location", contenu.emplacementNom());
        data.put("edition", provenance.editionNom());
        data.put("big", oneDay);
        data.put("named", contenu.nominatif());
        data.put("emptyText", oneDay ? "Aucune vacation ce jour-là." : "Aucune affectation pour cet événement.");
        List<Day> days = new ArrayList<>();
        if (oneDay) {
            days.add(day(contenu.jour(), contenu.vacations(), contenu.nominatif(), true));
        } else {
            Map<LocalDate, List<Vacation>> parJour = new TreeMap<>();
            contenu.vacations()
                    .forEach(v -> parJour.computeIfAbsent(v.debut().toLocalDate(), ignore -> new ArrayList<>())
                            .add(v));
            parJour.forEach((jour, vacations) -> days.add(day(jour, vacations, contenu.nominatif(), false)));
        }
        data.put("days", days);
        return data;
    }

    /** One day of the sheet: its date and a row per shift. */
    public record Day(String title, List<Row> rows) {}

    /**
     * @param people the names, one line each on a one-day sheet, empty unless the stand is shown by name
     * @param peopleText the same names on one line, for the table of the whole event
     * @param alert whether seats are left to fill
     */
    public record Row(String hours, String staffing, List<String> people, String peopleText, boolean alert) {}

    private static Day day(LocalDate jour, List<Vacation> vacations, boolean nominatif, boolean big) {
        return new Day(
                PdfTheme.formatFrenchDayDate(jour),
                vacations.stream()
                        .map(v -> {
                            List<String> people = nominatif ? v.personnes() : List.of();
                            int places = v.pourvus() + v.vides();
                            return new Row(
                                    PdfTheme.TIME_FORMAT.format(v.debut()) + " – "
                                            + PdfTheme.TIME_FORMAT.format(v.fin()),
                                    big
                                            ? effectif(v)
                                            : places
                                                    + (places > 1 ? " places" : " place")
                                                    + (v.vides() > 0 ? " — " + v.vides() + " à pourvoir" : ""),
                                    people,
                                    String.join(", ", people),
                                    v.vides() > 0);
                        })
                        .toList());
    }

    /** « Complet » or « 1 place à pourvoir »: what is left to do, said the same on every sheet. */
    static String effectif(Vacation v) {
        return v.vides() == 0 ? "Complet" : v.vides() + (v.vides() > 1 ? " places" : " place") + " à pourvoir";
    }
}
