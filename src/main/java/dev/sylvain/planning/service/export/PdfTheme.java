package dev.sylvain.planning.service.export;

import dev.sylvain.planning.config.ConfigBranding;
import dev.sylvain.planning.service.ProductName;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.awt.Color;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/**
 * The visual identity of the PDFs: the palette, the images and the
 * date and period wording of the HTML documents.
 *
 * <p>Kept apart from the three documents because it changes for other reasons
 * than they do: a colour or a font weight moves when the theme moves, never
 * when the way of planning changes. The global PDF and the individual one both
 * use it — which is what makes them look alike.</p>
 *
 * <p>It is a bean rather than a bag of constants because the theme belongs to
 * the <b>deployment</b>: one instance per customer, each with its own name,
 * images and colours ({@link ConfigBranding}). What does not depend on the
 * customer — the date formats — stays
 * static.</p>
 */
@ApplicationScoped
public class PdfTheme {

    /** Every time a document prints is read in the instance's zone, never the server's: the screen does the same. */
    private final ZoneId zone;

    static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ISO_LOCAL_DATE;
    static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");
    static final DateTimeFormatter FRENCH_DAY_DATE_FORMAT = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRENCH);
    /** The first date of a period, shorn of the month the second one carries. */
    static final DateTimeFormatter JOUR_SANS_MOIS = DateTimeFormatter.ofPattern("EEEE d", Locale.FRENCH);

    static final DateTimeFormatter GENERATED_AT_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy 'à' HH:mm");

    /** Prefix marking an image bundled in the application rather than mounted next to it. */
    private static final String CLASSPATH_PREFIX = "classpath:";

    private final String productName;
    private final String organisation;
    private final String logoResource;
    private final String stripResource;

    // --- Palette: five colours, all deployment-configurable, neutral grey-blue by default ---
    private final Color headline;
    private final Color muted;
    private final Color accent;
    private final Color highlight;
    private final Color pill;

    @Inject
    PdfTheme(
            ConfigBranding branding,
            ProductName productName,
            @ConfigProperty(name = "planning.notifications.zone") String zone) {
        this(
                ZoneId.of(zone),
                productName.value(),
                branding.organisation().orElse(""),
                new Couleurs(
                        branding.pdf().palette().headline(),
                        branding.pdf().palette().muted(),
                        branding.pdf().palette().accent(),
                        branding.pdf().palette().highlight(),
                        branding.pdf().palette().pill()),
                branding.pdf().logo().orElse(""),
                branding.pdf().strip().orElse(""));
    }

    /**
     * Neutral defaults, for the callers that live outside CDI — the export
     * tests, which assert on content and not on a customer's colours.
     */
    PdfTheme() {
        this(ZoneId.of("Europe/Paris"));
    }

    /** Neutral defaults in another zone: the export tests of an instance that is not on Paris time. */
    PdfTheme(ZoneId zone) {
        this(
                zone,
                ProductName.neutral().value(),
                "",
                new Couleurs("#1f2933", "#6b7280", "#3a6ea5", "#e4eaf1", "#f1f4f8"),
                "",
                "");
    }

    /** The five colours of the palette, as {@code #rrggbb} text. */
    private record Couleurs(String headline, String muted, String accent, String highlight, String pill) {}

    private PdfTheme(
            ZoneId zone,
            String productName,
            String organisation,
            Couleurs couleurs,
            String logoResource,
            String stripResource) {
        this.zone = zone;
        this.productName = productName.trim();
        this.organisation = organisation.trim();
        this.logoResource = logoResource.trim();
        this.stripResource = stripResource.trim();
        this.headline = parseColor(couleurs.headline());
        this.muted = parseColor(couleurs.muted());
        this.accent = parseColor(couleurs.accent());
        this.highlight = parseColor(couleurs.highlight());
        this.pill = parseColor(couleurs.pill());
    }

    String productName() {
        return productName;
    }

    /**
     * Who this document belongs to, as printed at the foot of every page: the
     * customer when the deployment named one, the product otherwise — never a
     * event nobody here has heard of.
     */
    String footerOwner() {
        return organisation.isEmpty() ? productName : organisation;
    }

    Color headline() {
        return headline;
    }

    Color muted() {
        return muted;
    }

    Color accent() {
        return accent;
    }

    Color highlight() {
        return highlight;
    }

    Color pill() {
        return pill;
    }

    /**
     * The four steps of the organiser's heat scale, from the lightest to the
     * strongest: the deployment's accent diluted in white rather than a fixed
     * yellow, so a white-labelled document keeps reading as its own.
     *
     * @param niveau 0 to 3; anything outside is clamped
     */
    Color chaleur(int niveau) {
        float[] parts = {0.14f, 0.34f, 0.62f, 0.9f};
        float part = parts[Math.clamp(niveau, 0, parts.length - 1)];
        return melange(accent, Color.WHITE, part);
    }

    /** The background of a day band, a section header or a rest row: the accent, barely there. */
    Color voile() {
        return melange(accent, Color.WHITE, 0.07f);
    }

    /** {@code part} of {@code couleur} over {@code fond} — no alpha in a PDF fill, so the blend is computed. */
    static Color melange(Color couleur, Color fond, float part) {
        float reste = 1f - part;
        return new Color(
                Math.round(couleur.getRed() * part + fond.getRed() * reste),
                Math.round(couleur.getGreen() * part + fond.getGreen() * reste),
                Math.round(couleur.getBlue() * part + fond.getBlue() * reste));
    }

    /** Whether white text reads on that fill, by relative luminance — a legend nobody can read is worse than no colour. */
    static Color lisibleSur(Color fond) {
        double luminance = (0.2126 * fond.getRed() + 0.7152 * fond.getGreen() + 0.0722 * fond.getBlue()) / 255.0;
        return luminance > 0.62 ? Color.BLACK : Color.WHITE;
    }

    ZoneId zone() {
        return zone;
    }

    /** The first line of the foot of every page: whose document, what it is, when it was generated. */
    String generatedLine(String what, Instant generatedAt) {
        return footerOwner() + " · " + what + " le " + GENERATED_AT_FORMAT.format(generatedAt.atZone(zone));
    }

    /**
     * « Version publiée le 28/11 à 14 h » (« Plan calculé le » for the working plan), under the name of an individual
     * document, or {@code null} when the plan has no date: the line that
     * tells a stale paper from a current one without hunting for the footer.
     */
    String versionLine(ExportProvenance.Provenance provenance) {
        if (provenance.date() == null) {
            return null;
        }
        var date = provenance.date().atZone(zone);
        boolean publiee = provenance.nature() == ExportProvenance.Nature.PUBLICATION;
        return (publiee ? "Version publiée le " : "Plan calculé le ")
                + date.format(DateTimeFormatter.ofPattern("dd/MM")) + " à " + heureParlee(date.toLocalTime());
    }

    /**
     * How the plan's date is said, which depends on which plan the document
     * carries: an animateur's PDF renders the published plan, so it is dated by
     * its publication — saying « résolue le » there would name a version they
     * do not hold (issue #245).
     */
    private String datation(ExportProvenance.Provenance provenance) {
        boolean publiee = provenance.nature() == ExportProvenance.Nature.PUBLICATION;
        if (provenance.date() == null) {
            return publiee ? ", jamais publiée" : ", jamais résolue";
        }
        return (publiee ? ", publiée le " : ", résolue le ")
                + GENERATED_AT_FORMAT.format(provenance.date().atZone(zone));
    }

    String provenanceText(ExportProvenance.Provenance provenance) {
        String edition =
                provenance.editionNom() == null || provenance.editionNom().isBlank()
                        ? "à partir des données de l'édition courante"
                        : "à partir des données de l'édition « " + provenance.editionNom() + " »";
        return edition + datation(provenance);
    }

    /** The deployment's logo as a {@code data:} URI for a document written in HTML, or {@code null} without one. */
    String logoDataUri() {
        return HtmlPdf.dataUri(loadOptionalBytes(logoResource));
    }

    /** The decorative band as a {@code data:} URI, or {@code null} when the deployment configured none. */
    String stripDataUri() {
        return HtmlPdf.dataUri(loadOptionalBytes(stripResource));
    }

    /**
     * « Du lundi 14 au mardi 29 septembre 2026 » — the month and the year said
     * once when both dates share them, which is the ordinary case of an
     * édition and the form a reader expects on a cover.
     */
    static String formatPeriode(LocalDate premier, LocalDate dernier) {
        if (premier == null || dernier == null) {
            return "";
        }
        if (premier.equals(dernier)) {
            return formatFrenchDayDate(premier) + " " + premier.getYear();
        }
        boolean memeMois = premier.getMonthValue() == dernier.getMonthValue() && premier.getYear() == dernier.getYear();
        String debut = memeMois ? JOUR_SANS_MOIS.format(premier) : FRENCH_DAY_DATE_FORMAT.format(premier);
        return "Du " + debut + " au " + FRENCH_DAY_DATE_FORMAT.format(dernier) + " " + dernier.getYear();
    }

    /** « 14 h », « 14 h 30 » — the hour as people say it, for a sentence rather than a table. */
    static String heureParlee(LocalTime heure) {
        return heure.getMinute() == 0
                ? heure.getHour() + " h"
                : heure.getHour() + " h " + "%02d".formatted(heure.getMinute());
    }

    static String formatFrenchDayDate(LocalDate date) {
        String raw = FRENCH_DAY_DATE_FORMAT.format(date);
        return raw.substring(0, 1).toUpperCase(Locale.FRENCH) + raw.substring(1);
    }

    /**
     * Reads {@code #rrggbb} (the {@code #} optional), the shape an operator
     * copies out of a brand guide. Anything else is a configuration mistake and
     * must be loud: a silently ignored colour would ship a customer's documents
     * in the wrong palette.
     */
    private static Color parseColor(String value) {
        String hex = value.trim();
        if (hex.startsWith("#")) {
            hex = hex.substring(1);
        }
        if (hex.length() != 6) {
            throw new IllegalArgumentException("Invalid branding colour '" + value + "': expected #rrggbb");
        }
        try {
            return new Color(Integer.parseInt(hex, 16));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid branding colour '" + value + "': expected #rrggbb", e);
        }
    }

    private static byte[] loadOptionalBytes(String resource) {
        if (resource == null || resource.isEmpty()) {
            return null;
        }
        try {
            return resource.startsWith(CLASSPATH_PREFIX)
                    ? readClasspath(resource.substring(CLASSPATH_PREFIX.length()))
                    : Files.readAllBytes(Path.of(resource));
        } catch (IOException e) {
            throw new IllegalStateException("Unable to load branding image " + resource, e);
        }
    }

    private static byte[] readClasspath(String path) throws IOException {
        try (InputStream in = PdfTheme.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IOException("Missing classpath resource: " + path);
            }
            return in.readAllBytes();
        }
    }

    /**
     * One mark on a day's timeline: a shift drawn as a filled bar, or a break
     * drawn as a dashed outline — the animateur owes themselves the second one,
     * so it must not read as a third stand.
     *
     * @param libelle what is written inside the bar, dropped when the bar is too narrow for it
     */
    record Barre(int debutMinutes, int finMinutes, Color couleur, String libelle, boolean pause) {}
}
