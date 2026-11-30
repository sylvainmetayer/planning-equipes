package dev.sylvain.planning.service.export;

import dev.sylvain.planning.service.analyse.RealisedVsPlanned;
import dev.sylvain.planning.service.analyse.RealisedVsPlanned.GapCounts;
import dev.sylvain.planning.service.analyse.RealisedVsPlanned.GapTotal;
import dev.sylvain.planning.service.espace.EchangeStatistics;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfWriter;

/**
 * The end-of-event summary: two A4 pages for the organisation, in French,
 * with the instance's logo and no figure in euros. Page one is the event in
 * numbers, page two says where the published plan and the event part ways,
 * day by day and for the stands that lost the most.
 *
 * <p>It is limited to the published plan and says so: the realised is the
 * declared one, and an event with no absence entered reads as the plan it
 * announced. Built on {@link PdfTheme}; it names no person.</p>
 */
@ApplicationScoped
public class BilanEvenementPdf {

    /** More rows than this would push the second page onto a third: the rest is counted, not listed. */
    static final int MAX_STANDS = 8;

    /** Same for the days: a season of a hundred days lists the ones that lost the most. */
    static final int MAX_DAYS = 16;

    /** Game categories listed on page two: the ones holding the most seats, the rest counted. */
    static final int MAX_CATEGORIES = 8;

    private final PdfTheme theme;

    @Inject
    public BilanEvenementPdf(PdfTheme theme) {
        this.theme = theme;
    }

    public byte[] render(BilanEvenement bilan) {
        RealisedVsPlanned report = bilan.report();
        GapCounts event = report.event();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4, 40, 40, 36, 50);
        PdfWriter writer = PdfWriter.getInstance(document, output);
        String edition = bilan.provenance().editionNom();
        PdfTheme.describe(document, writer, "Bilan de fin d'événement — " + edition);
        writer.setPageEvent(theme.footerEvent("bilan généré", bilan.generatedAt(), bilan.provenance()));
        document.open();

        document.add(theme.brandHeader(
                document,
                400f,
                "BILAN DE FIN D'ÉVÉNEMENT",
                edition,
                bilan.provenance().edition().periode(),
                14f));

        document.add(plan(report, bilan));
        document.add(figures(bilan, event));
        document.add(new Paragraph(
                event.absences() == 0
                        ? "Aucune absence n'a été saisie : ce bilan s'en tient au planning publié, "
                                + "tel que les animateurs l'ont reçu."
                        : "Les absences sont celles saisies dans l'application (jours d'indisponibilité des fiches) : "
                                + "le bilan les compare au planning publié.",
                theme.editionFont()));

        document.newPage();
        section(document, "Jour par jour");
        List<GapTotal> days = report.byDay().stream()
                .sorted(Comparator.comparingInt((GapTotal t) -> t.counts().lostMinutes())
                        .reversed()
                        .thenComparing(GapTotal::key))
                .limit(MAX_DAYS)
                .sorted(Comparator.comparing(GapTotal::key))
                .toList();
        document.add(table(days, "Jour", false));
        if (report.byDay().size() > MAX_DAYS) {
            document.add(new Paragraph(
                    "Les " + MAX_DAYS + " journées qui ont perdu le plus d'heures sur "
                            + report.byDay().size() + " mesurées.",
                    theme.editionFont()));
        }
        section(document, "Couverture par catégorie de jeu");
        List<BilanEvenement.Coverage> coverage = bilan.coverage().stream()
                .sorted(Comparator.comparingInt(BilanEvenement.Coverage::seats)
                        .reversed()
                        .thenComparing(BilanEvenement.Coverage::label, String.CASE_INSENSITIVE_ORDER))
                .toList();
        document.add(coverageTable(coverage.stream().limit(MAX_CATEGORIES).toList()));
        if (coverage.size() > MAX_CATEGORIES) {
            document.add(new Paragraph(
                    (coverage.size() - MAX_CATEGORIES) + " autre(s) catégorie(s) de jeu, moins tenues.",
                    theme.editionFont()));
        }
        section(document, "Stands les plus touchés");
        List<GapTotal> worst = report.byStand().stream()
                .filter(t -> t.counts().lostMinutes() > 0)
                .sorted(Comparator.comparingInt((GapTotal t) -> t.counts().lostMinutes())
                        .reversed()
                        .thenComparing(GapTotal::label, String.CASE_INSENSITIVE_ORDER))
                .toList();
        if (worst.isEmpty()) {
            document.add(new Paragraph("Aucun stand n'a perdu d'heures publiées.", theme.tableBodyFont()));
        } else {
            document.add(table(worst.stream().limit(MAX_STANDS).toList(), "Stand", true));
            if (worst.size() > MAX_STANDS) {
                document.add(new Paragraph(
                        (worst.size() - MAX_STANDS) + " autre(s) stand(s) ont aussi perdu des heures publiées.",
                        theme.editionFont()));
            }
        }
        document.close();
        return output.toByteArray();
    }

    private Paragraph plan(RealisedVsPlanned report, BilanEvenement bilan) {
        long counted = report.days().stream().filter(d -> d.counted()).count();
        Paragraph p = new Paragraph(
                "Plan publié le "
                        + PdfTheme.GENERATED_AT_FORMAT.format(
                                bilan.provenance().date().atZone(theme.zone()))
                        + " — " + counted + " journée(s) sur " + report.days().size()
                        + " mesurée(s) contre la publication en vigueur à leur début.",
                theme.editionFont());
        p.setSpacingAfter(10f);
        return p;
    }

    /** The key figures, four to a row. */
    private PdfPTable figures(BilanEvenement bilan, GapCounts e) {
        PdfPTable table = new PdfPTable(4);
        table.setWidthPercentage(100f);
        table.setSpacingAfter(10f);
        figure(table, String.valueOf(bilan.animateurs()), "animateurs planifiés");
        figure(table, String.valueOf(e.publishedSeats()), "sièges publiés");
        figure(table, String.valueOf(e.keptSeats()), "sièges tenus");
        figure(table, hours(e.publishedMinutes()), "heures annoncées");
        figure(table, hours(e.realisedMinutes()), "heures tenues");
        figure(table, String.valueOf(e.absences()), "absences");
        figure(table, String.valueOf(e.replacements()), "remplacements");
        figure(table, String.valueOf(e.emptySeats()), "sièges restés vides");
        figure(table, percent(e.absenceRate()), "taux d'absence");
        figure(table, percent(e.replacementRate()), "taux de remplacement");
        EchangeStatistics x = bilan.exchanges();
        figure(table, String.valueOf(x.creees()), "échanges demandés");
        figure(table, String.valueOf(x.acceptees()), "échanges acceptés");
        if (bilan.hours() != null) {
            table.addCell(span(
                    "Heures par animateur : médiane " + h(bilan.hours().mediane()) + " h, de "
                            + h(bilan.hours().min()) + " h à " + h(bilan.hours().max()) + " h.",
                    theme.tableBodyFont()));
        }
        return table;
    }

    private void figure(PdfPTable table, String value, String label) {
        PdfPCell cell = new PdfPCell();
        cell.setBackgroundColor(theme.pill());
        cell.setPadding(8f);
        cell.setBorderWidth(3f);
        cell.setBorderColor(java.awt.Color.WHITE);
        cell.addElement(new Paragraph(value, theme.chiffreFont()));
        cell.addElement(new Paragraph(label, theme.chiffreLabelFont()));
        table.addCell(cell);
    }

    private PdfPCell span(String text, Font font) {
        PdfPCell cell = cell(text, font, Element.ALIGN_LEFT);
        cell.setColspan(4);
        cell.setPaddingTop(8f);
        return cell;
    }

    private PdfPTable table(List<GapTotal> rows, String firstColumn, boolean byStand) {
        PdfPTable table = new PdfPTable(new float[] {26f, 12f, 12f, 14f, 12f, 12f, 12f});
        table.setWidthPercentage(100f);
        table.setHeaderRows(1);
        for (String title : new String[] {
            firstColumn, "Sièges publiés", "Absences", "Remplacements", "Vides", "Heures annoncées", "Heures tenues"
        }) {
            PdfPCell cell = cell(title, theme.tableHeaderFont(), Element.ALIGN_LEFT);
            cell.setBackgroundColor(theme.pill());
            table.addCell(cell);
        }
        for (GapTotal row : rows) {
            GapCounts c = row.counts();
            table.addCell(cell(byStand ? row.label() : day(row.key()), theme.tableBodyFont(), Element.ALIGN_LEFT));
            for (int n : new int[] {c.publishedSeats(), c.absences(), c.replacements(), c.emptySeats()}) {
                table.addCell(cell(String.valueOf(n), theme.tableBodyFont(), Element.ALIGN_RIGHT));
            }
            table.addCell(cell(hours(c.publishedMinutes()), theme.tableBodyFont(), Element.ALIGN_RIGHT));
            table.addCell(cell(hours(c.realisedMinutes()), theme.tableBodyFont(), Element.ALIGN_RIGHT));
        }
        return table;
    }

    private PdfPTable coverageTable(List<BilanEvenement.Coverage> rows) {
        PdfPTable table = new PdfPTable(new float[] {50f, 25f, 25f});
        table.setWidthPercentage(100f);
        table.setHeaderRows(1);
        for (String title : new String[] {"Catégorie de jeu", "Sièges tenus par le plan", "Heures"}) {
            PdfPCell cell = cell(title, theme.tableHeaderFont(), Element.ALIGN_LEFT);
            cell.setBackgroundColor(theme.pill());
            table.addCell(cell);
        }
        for (BilanEvenement.Coverage row : rows) {
            table.addCell(cell(row.label(), theme.tableBodyFont(), Element.ALIGN_LEFT));
            table.addCell(cell(String.valueOf(row.seats()), theme.tableBodyFont(), Element.ALIGN_RIGHT));
            table.addCell(cell(h(row.hours()) + " h", theme.tableBodyFont(), Element.ALIGN_RIGHT));
        }
        return table;
    }

    private static String percent(Double rate) {
        return rate == null ? "—" : String.format(Locale.FRANCE, "%.1f %%", rate * 100);
    }

    private void section(Document document, String title) {
        Paragraph p = new Paragraph(title, theme.sectionFont());
        p.setSpacingBefore(10f);
        p.setSpacingAfter(4f);
        document.add(p);
    }

    private static PdfPCell cell(String text, Font font, int align) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font));
        cell.setBorder(Rectangle.BOTTOM);
        cell.setPadding(3f);
        cell.setHorizontalAlignment(align);
        return cell;
    }

    private static String day(String isoDate) {
        return PdfTheme.FRENCH_DAY_DATE_FORMAT.format(LocalDate.parse(isoDate));
    }

    private static String hours(int minutes) {
        return h(minutes / 60.0) + " h";
    }

    private static String h(double hours) {
        return String.format(Locale.FRANCE, "%.1f", hours);
    }
}
