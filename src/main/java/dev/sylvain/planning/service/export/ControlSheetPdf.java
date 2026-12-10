package dev.sylvain.planning.service.export;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The control-room sheet of one day, printed the evening before in case the network fails: every
 * stand, its hours, who holds each seat and the number to call.
 *
 * <p>The <b>one</b> document that prints a phone number (ADR 0144): it is built for one day, on
 * request, for the organiser and the administrator, and carries on every page the notice that it
 * holds personal data and must be destroyed. No bulk export, archive or tool calls it.</p>
 */
@ApplicationScoped
public class ControlSheetPdf {

    /** The notice printed at the top of every page. */
    static final String WARNING = "DONNÉES PERSONNELLES — À DÉTRUIRE APRÈS L'ÉVÉNEMENT";

    private final PdfTheme theme;

    @Inject
    public ControlSheetPdf(PdfTheme theme) {
        this.theme = theme;
    }

    /**
     * One seat of the day.
     *
     * @param person    {@code null} for a seat nobody holds
     * @param telephone {@code null} when the fiche has no number
     * @param closure   « fermé depuis 15 h 00 — Orage », {@code null} when the stand was not closed in the day
     */
    public record Line(
            String standNom,
            String placeNom,
            LocalTime debut,
            LocalTime fin,
            String person,
            String telephone,
            String closure) {}

    public static String fileName(LocalDate jour) {
        return "feuille-de-regie-" + jour + ".pdf";
    }

    public byte[] render(LocalDate jour, List<Line> lines, ExportProvenance.Provenance provenance, Instant editedAt) {
        return HtmlPdf.render("feuille-de-regie", model(jour, lines, provenance, editedAt));
    }

    /** What the template prints, every sentence already written: the template lays out. */
    Map<String, Object> model(
            LocalDate jour, List<Line> lines, ExportProvenance.Provenance provenance, Instant editedAt) {
        String day = PdfTheme.formatFrenchDayDate(jour);
        String edited = "édité le " + PdfTheme.GENERATED_AT_FORMAT.format(editedAt.atZone(theme.zone()));
        Map<String, Object> data = new HashMap<>();
        data.put("title", "Feuille de régie — " + day);
        data.put("description", "Feuille de régie du " + day + ", " + provenance.editionNom() + ". " + WARNING);
        data.put("headline", HtmlPdf.hex(theme.headline()));
        data.put("muted", HtmlPdf.hex(theme.muted()));
        data.put("accent", HtmlPdf.hex(theme.accent()));
        data.put("font", HtmlPdf.FONT_FAMILY);
        data.put("generated", theme.generatedLine("feuille de régie", editedAt));
        data.put("provenance", theme.provenanceText(provenance));
        data.put("notice", WARNING + " · " + edited);
        data.put("heading", "FEUILLE DE RÉGIE — " + day);
        data.put("edition", provenance.editionNom());
        List<Row> rows = new ArrayList<>();
        String previous = null;
        for (Line line : lines) {
            String stand = line.standNom()
                    + (line.placeNom() == null ? "" : " (" + line.placeNom() + ")")
                    + (line.closure() == null ? "" : " — " + line.closure());
            // The stand is repeated on every row so a page break never leaves a row without it.
            rows.add(new Row(
                    stand,
                    !stand.equals(previous),
                    PdfTheme.TIME_FORMAT.format(line.debut()) + " – " + PdfTheme.TIME_FORMAT.format(line.fin()),
                    line.person() == null ? "À POURVOIR" : line.person(),
                    line.person() == null,
                    line.telephone() == null ? "—" : line.telephone()));
            previous = stand;
        }
        data.put("rows", rows);
        return data;
    }

    /** One row of the table; {@code first} is whether it opens a stand, which is then set in bold. */
    public record Row(String stand, boolean first, String hours, String person, boolean gap, String phone) {}
}
