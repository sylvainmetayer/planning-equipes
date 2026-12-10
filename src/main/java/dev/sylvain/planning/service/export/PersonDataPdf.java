package dev.sylvain.planning.service.export;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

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
        return HtmlPdf.render("donnees-personnelles", model(parts, at));
    }

    /**
     * What the template prints. The title and the subject name nobody: the properties of a file
     * travel further than its pages.
     */
    Map<String, Object> model(List<Part> parts, Instant at) {
        Map<String, Object> data = new HashMap<>();
        data.put("headline", HtmlPdf.hex(theme.headline()));
        data.put("muted", HtmlPdf.hex(theme.muted()));
        data.put("font", HtmlPdf.FONT_FAMILY);
        data.put(
                "notice",
                "Édité le " + PdfTheme.GENERATED_AT_FORMAT.format(at.atZone(theme.zone()))
                        + " — DONNÉES PERSONNELLES, À CONSERVER AVEC SOIN");
        data.put(
                "parts",
                parts.stream()
                        .map(part -> new PartView(
                                part.edition() + " — fiche " + part.animateurId(),
                                part.blocks().stream().map(PersonDataPdf::view).toList()))
                        .toList());
        return data;
    }

    /** One edition of the export, its title already written. */
    public record PartView(String title, List<BlockView> blocks) {}

    /**
     * One table of the export: a table of its own, or, when too wide to fit across, one small
     * table per row ({@code records}) whose labels head their rows.
     */
    public record BlockView(
            String title, boolean wide, List<String> headers, List<List<String>> rows, List<RecordView> records) {}

    /** One row of a wide table, printed as a list of labelled values. */
    public record RecordView(List<FieldView> fields) {}

    /** A label and its value. */
    public record FieldView(String label, String value) {}

    private static BlockView view(Block block) {
        List<String> headers =
                block.colonnes().stream().map(PersonDataPdf::label).toList();
        if (headers.size() > MAX_TABLE_COLUMNS) {
            List<RecordView> records = block.lignes().stream()
                    .map(ligne -> new RecordView(IntStream.range(0, Math.min(ligne.size(), headers.size()))
                            .mapToObj(i -> new FieldView(headers.get(i), shown(ligne.get(i))))
                            .toList()))
                    .toList();
            return new BlockView(block.titre(), true, headers, List.of(), records);
        }
        // Every row as wide as the header, so that the table stays a rectangle.
        List<List<String>> rows = block.lignes().stream()
                .map(ligne -> IntStream.range(0, headers.size())
                        .mapToObj(i -> i < ligne.size() ? shown(ligne.get(i)) : "")
                        .toList())
                .toList();
        return new BlockView(block.titre(), false, headers, rows, List.of());
    }

    private static String shown(String text) {
        return text.length() > MAX_CELL ? text.substring(0, MAX_CELL) + "…" : text;
    }

    /** {@code date_naissance} → {@code Date naissance}. */
    static String label(String column) {
        String words = column.replace('_', ' ');
        return words.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + words.substring(1);
    }
}
