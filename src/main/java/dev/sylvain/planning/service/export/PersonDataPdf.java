package dev.sylvain.planning.service.export;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.util.List;
import org.openpdf.text.Document;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfWriter;

/**
 * The paper a person receives when they ask what the application holds of them (GDPR article 15,
 * ADR 0146): one readable file, every edition they are in one after the other, every table that
 * carries them, as the application stores it. It carries on its first page the notice that it
 * holds personal data, like the control sheet.
 *
 * <p>Built from already-read text: it knows no table and queries nothing. A credential never
 * reaches it.</p>
 */
@ApplicationScoped
public class PersonDataPdf {

    /** A table of the export: its title, its columns and its rows, all as text. */
    public record Block(String titre, List<String> colonnes, List<List<String>> lignes) {}

    /** One edition's fiche and everything that hangs off it. */
    public record Part(String edition, String animateurId, List<Block> blocks) {}

    /** Past this many columns a row is printed as a list, not a table row: it would not fit across. */
    private static final int MAX_TABLE_COLUMNS = 5;

    private static final int MAX_CELL = 400;

    private final PdfTheme theme;

    @Inject
    public PersonDataPdf(PdfTheme theme) {
        this.theme = theme;
    }

    public static String fileName(Instant at) {
        return "donnees-personnelles-" + at.toString().substring(0, 10) + ".pdf";
    }

    public byte[] render(List<Part> parts, Instant at) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4, 36, 36, 50, 50);
        PdfWriter writer = PdfWriter.getInstance(document, output);
        PdfTheme.describe(document, writer, "Données personnelles");
        document.open();
        document.add(new Paragraph("Vos données personnelles", theme.jourTitreFont()));
        document.add(new Paragraph(
                "Édité le " + PdfTheme.GENERATED_AT_FORMAT.format(at.atZone(theme.zone()))
                        + " — DONNÉES PERSONNELLES, À CONSERVER AVEC SOIN",
                theme.editionFont()));
        for (Part part : parts) {
            Paragraph title = new Paragraph(part.edition() + " — fiche " + part.animateurId(), theme.sectionFont());
            title.setSpacingBefore(16f);
            document.add(title);
            for (Block block : part.blocks()) {
                Paragraph heading = new Paragraph(block.titre(), theme.sousTitreFont());
                heading.setSpacingBefore(10f);
                heading.setSpacingAfter(4f);
                document.add(heading);
                document.add(table(block));
            }
        }
        document.close();
        return output.toByteArray();
    }

    private PdfPTable table(Block block) {
        Font head = theme.tableHeaderFont();
        Font body = theme.tableBodyFont();
        if (block.colonnes().size() > MAX_TABLE_COLUMNS) {
            PdfPTable list = new PdfPTable(new float[] {35f, 65f});
            list.setWidthPercentage(100f);
            for (List<String> ligne : block.lignes()) {
                for (int i = 0; i < ligne.size(); i++) {
                    list.addCell(cell(label(block.colonnes().get(i)), head));
                    list.addCell(cell(ligne.get(i), body));
                }
                PdfPCell gap = cell("", body);
                gap.setColspan(2);
                list.addCell(gap);
            }
            return list;
        }
        PdfPTable table = new PdfPTable(block.colonnes().size());
        table.setWidthPercentage(100f);
        block.colonnes().forEach(column -> table.addCell(cell(label(column), head)));
        table.setHeaderRows(1);
        block.lignes().forEach(ligne -> ligne.forEach(value -> table.addCell(cell(value, body))));
        return table;
    }

    private static PdfPCell cell(String text, Font font) {
        String shown = text.length() > MAX_CELL ? text.substring(0, MAX_CELL) + "…" : text;
        PdfPCell cell = new PdfPCell(new Phrase(shown, font));
        cell.setBorder(Rectangle.BOTTOM);
        cell.setBorderWidth(0.4f);
        cell.setPadding(3f);
        return cell;
    }

    /** {@code date_naissance} → {@code Date naissance}. */
    static String label(String column) {
        String words = column.replace('_', ' ');
        return words.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + words.substring(1);
    }
}
