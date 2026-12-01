package dev.sylvain.planning.service.export;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.ColumnText;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfPageEventHelper;
import org.openpdf.text.pdf.PdfWriter;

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
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4, 30, 30, 62, 50);
        PdfWriter writer = PdfWriter.getInstance(document, output);
        PdfTheme.describe(document, writer, "Feuille de régie — " + PdfTheme.formatFrenchDayDate(jour));
        String edited = "édité le " + PdfTheme.GENERATED_AT_FORMAT.format(editedAt.atZone(theme.zone()));
        writer.setPageEvent(new WarningEvent(
                WARNING + " · " + edited, new Font(Font.HELVETICA, 9f, Font.BOLD, theme.accent()), theme.accent()));
        writer.setPageEvent(theme.footerEvent("feuille de régie", editedAt, provenance));
        document.open();

        Paragraph title =
                new Paragraph("FEUILLE DE RÉGIE — " + PdfTheme.formatFrenchDayDate(jour), theme.jourTitreFont());
        title.setSpacingAfter(2f);
        document.add(title);
        document.add(new Paragraph(provenance.editionNom(), theme.editionFont()));
        if (lines.isEmpty()) {
            document.add(theme.emptyState());
            document.close();
            return output.toByteArray();
        }

        Font head = new Font(Font.HELVETICA, 9f, Font.BOLD, theme.headline());
        Font body = new Font(Font.HELVETICA, 10.5f, Font.NORMAL, theme.headline());
        Font bold = new Font(Font.HELVETICA, 10.5f, Font.BOLD, theme.headline());
        Font gap = new Font(Font.HELVETICA, 10.5f, Font.BOLD, theme.accent());
        PdfPTable table = new PdfPTable(new float[] {27f, 15f, 33f, 25f});
        table.setWidthPercentage(100f);
        table.setSpacingBefore(10f);
        for (String label : List.of("Stand", "Horaire", "Personne", "Téléphone")) {
            table.addCell(cell(label, head, true));
        }
        table.setHeaderRows(1);
        String previous = null;
        for (Line line : lines) {
            String stand = line.standNom()
                    + (line.placeNom() == null ? "" : " (" + line.placeNom() + ")")
                    + (line.closure() == null ? "" : " — " + line.closure());
            boolean first = !stand.equals(previous);
            previous = stand;
            // The stand is repeated on every row so a page break never leaves a row without it.
            table.addCell(cell(stand, first ? bold : body, false));
            table.addCell(cell(
                    PdfTheme.TIME_FORMAT.format(line.debut()) + " – " + PdfTheme.TIME_FORMAT.format(line.fin()),
                    body,
                    false));
            table.addCell(line.person() == null ? cell("À POURVOIR", gap, false) : cell(line.person(), body, false));
            table.addCell(cell(line.telephone() == null ? "—" : line.telephone(), bold, false));
        }
        document.add(table);
        document.close();
        return output.toByteArray();
    }

    private static PdfPCell cell(String text, Font font, boolean header) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font));
        cell.setBorder(Rectangle.BOTTOM);
        cell.setBorderWidth(header ? 1f : 0.4f);
        cell.setPadding(4f);
        return cell;
    }

    /** The notice and the edit time, in the top margin of every page. */
    private static final class WarningEvent extends PdfPageEventHelper {
        private final String text;
        private final Font font;
        private final java.awt.Color color;

        WarningEvent(String text, Font font, java.awt.Color color) {
            this.text = text;
            this.font = font;
            this.color = color;
        }

        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            Rectangle page = document.getPageSize();
            float y = page.getHeight() - 28f;
            var canvas = writer.getDirectContent();
            canvas.saveState();
            canvas.setColorStroke(color);
            canvas.setLineWidth(1f);
            canvas.rectangle(
                    document.leftMargin(),
                    y - 6f,
                    page.getWidth() - document.leftMargin() - document.rightMargin(),
                    20f);
            canvas.stroke();
            canvas.restoreState();
            ColumnText.showTextAligned(canvas, Element.ALIGN_CENTER, new Phrase(text, font), page.getWidth() / 2, y, 0);
        }
    }
}
