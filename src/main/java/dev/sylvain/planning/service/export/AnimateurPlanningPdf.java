package dev.sylvain.planning.service.export;

import dev.sylvain.planning.service.referentiel.TypologieLibelles;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The planning of one animateur as an A4 booklet: an <b>overview</b> first,
 * then the days one by one, then who they work with and where.
 *
 * <p>The former layout was a list — one card per seat, chronologically — and
 * three questions an animateur asks their own planning had no short answer in
 * it: what does my festival look like, where do I have to go, who am I with.
 * Each is now a part of its own: a timeline of every day of the event on page
 * one, the stands grouped by place beside it, and the team-mates gathered at
 * the end instead of repeated shift by shift. What the document <b>says</b> is
 * unchanged — breaks, meal breaks, rest days, a consigne's sentence: this is a
 * layout, not a new content.</p>
 *
 * <p>The colour of a bar carries the stand's <b>typologie</b>
 * ({@link TypologiePalette}), never the stand: twelve stands over six
 * categories give a legend that fits under the timeline.</p>
 *
 * @see AnimateurFeuillePdf the same view on one landscape sheet
 */
@ApplicationScoped
public class AnimateurPlanningPdf implements DocumentAnimateur {
    private static final String WITH_WHOM = "Avec qui, et où";
    private static final String WITH_WHOM_ONLY = "Avec qui";

    /** How many rows the overview may hold and still leave the espace band room on page one. */
    private static final int OVERVIEW_ROWS_WITH_ESPACE = 30;

    private final PdfTheme theme;
    private final TypologieLibelles typologies;

    @Inject
    public AnimateurPlanningPdf(PdfTheme theme, TypologieLibelles typologies) {
        this.theme = theme;
        this.typologies = typologies;
    }

    @Override
    public byte[] render(
            DocumentAnimateur.Contenu contenu, String lienEspaceAnimateur, ExportProvenance.Provenance provenance) {
        // The days a consigne governs, and what to print under their date —
        // handed down rather than kept on the bean, which is shared by every
        // build running at once.
        return render(contenu.view(TypologiePalette.of(typologies)), lienEspaceAnimateur, provenance);
    }

    byte[] render(AnimateurPlanningView view, String lienEspaceAnimateur, ExportProvenance.Provenance provenance) {
        return HtmlPdf.render("planning-individuel", model(view, lienEspaceAnimateur, provenance, Instant.now()));
    }

    /**
     * What the template prints, every sentence and figure already written:
     * the template lays out, it never decides.
     */
    Map<String, Object> model(
            AnimateurPlanningView view,
            String lienEspaceAnimateur,
            ExportProvenance.Provenance provenance,
            Instant generatedAt) {
        Map<String, Object> data = new HashMap<>();
        data.put("title", "Planning individuel — " + view.nom());
        data.put(
                "description",
                "Planning individuel de " + view.nom() + ", "
                        + provenance.edition().nom());
        data.put("headline", HtmlPdf.hex(theme.headline()));
        data.put("muted", HtmlPdf.hex(theme.muted()));
        data.put("accent", HtmlPdf.hex(theme.accent()));
        data.put("highlight", HtmlPdf.hex(theme.highlight()));
        data.put("pill", HtmlPdf.hex(theme.pill()));
        data.put("voile", HtmlPdf.hex(theme.voile()));
        data.put("font", HtmlPdf.FONT_FAMILY);
        data.put("logo", theme.logoDataUri());
        data.put("logoAlt", theme.footerOwner());
        data.put("strip", theme.stripDataUri());
        data.put("name", view.nom());
        data.put("edition", provenance.edition().nom());
        data.put("period", view.periode());
        data.put("version", theme.versionLine(provenance));
        data.put("generated", theme.generatedLine("planning individuel généré", generatedAt));
        data.put("provenance", theme.provenanceText(provenance));
        data.put("empty", view.vide());
        data.put("espace", lienEspaceAnimateur == null ? null : espace(lienEspaceAnimateur));
        if (view.vide()) {
            return data;
        }
        data.put("firstDay", view.premierJourTexte());
        data.put("whomToWarn", view.empechement());
        data.put("protectedBreaks", view.pausesProtegees());
        data.put(
                "figures",
                List.of(
                        new Figure(heures(view.minutesTravaillees()), "heures travaillées"),
                        new Figure(String.valueOf(view.creneaux()), "créneaux"),
                        new Figure(String.valueOf(view.standsDistincts()), "stands"),
                        new Figure(String.valueOf(view.joursTravailles()), "jours travaillés")));
        data.put("timelineTitle", "Vos " + view.joursTotal() + " jours en un coup d'œil");
        data.put("timeline", timeline(view));
        data.put(
                "legend",
                view.legende().stream()
                        .map(entree -> new Swatch(entree.libelle(), HtmlPdf.hex(entree.couleur())))
                        .toList());
        data.put(
                "standsTitle",
                "Vos " + view.standsDistincts() + (view.aucunLieuConnu() ? " stands" : " stands, par lieu"));
        data.put("places", places(view));
        data.put("espaceInOverview", overviewLeavesRoom(view));
        data.put("days", view.jours().stream().map(this::day).toList());
        data.put("withWhom", view.aucunLieuConnu() ? WITH_WHOM_ONLY : WITH_WHOM);
        data.put(
                "withWhomSubtitle",
                view.aucunLieuConnu()
                        ? "Les personnes de votre édition"
                        : "Les personnes et les lieux de votre édition");
        data.put("teammatesSubtitle", sousTitreCoequipiers(view));
        data.put(
                "teammates",
                view.coequipiers().stream()
                        .map(c -> new Teammate(c.fois() + "×", c.nom(), String.join(" · ", c.moments())))
                        .toList());
        data.put(
                "crowdsSubtitle",
                "Au-delà de " + AnimateurPlanningView.SEUIL_NOMS
                        + " personnes sur un même stand, l'effectif remplace la liste des noms");
        data.put(
                "crowds",
                view.equipesNombreuses().stream()
                        .map(e -> new Crowd(
                                String.valueOf(e.effectif()),
                                e.standNom(),
                                AnimateurPlanningView.jourCourt(e.date()) + " · "
                                        + e.debut().format(PdfTheme.TIME_FORMAT) + " → "
                                        + e.fin().format(PdfTheme.TIME_FORMAT) + " · personnes présentes"))
                        .toList());
        data.put(
                "placesByDay",
                view.aucunLieuConnu()
                        ? List.of()
                        : view.daysByLieu().stream()
                                .map(lieu -> new PlaceDays(
                                        lieu.nom(),
                                        lieu.dates().size()
                                                + (lieu.dates().size() > 1 ? " jours · " : " jour · ")
                                                + String.join(
                                                        ", ",
                                                        lieu.dates().stream()
                                                                .map(AnimateurPlanningView::jourCourt)
                                                                .toList())))
                                .toList());
        return data;
    }

    /** The espace's link, written out and as a QR code: nobody types a long credential off a printed sheet. */
    private Espace espace(String lien) {
        String qr = HtmlPdf.qrDataUri(lien, theme.headline());
        return new Espace(lien, qr, qr == null ? null : QrCodeEspace.INVITATION);
    }

    /**
     * Whether the espace band still fits on page one under the overview, or
     * closes the document instead: a band pushed alone onto a page of its own
     * would cost a sheet to say one sentence. Counted in rows of the overview,
     * the measure the layout can no longer be asked for once it is HTML.
     */
    // shortcut: a row count calibrated on PdfApercuTest's fixtures, not a measure; measure it if a band ever sits alone
    static boolean overviewLeavesRoom(AnimateurPlanningView view) {
        int placeHeaders = view.aucunLieuConnu() ? 0 : view.lieux().size();
        int rows = view.joursTotal()
                + view.standsDistincts()
                + placeHeaders
                + (view.legende().size() + 3) / 4;
        return rows <= OVERVIEW_ROWS_WITH_ESPACE;
    }

    private Timeline timeline(AnimateurPlanningView view) {
        int debut = view.amplitudeDebutMinutes();
        int fin = view.amplitudeFinMinutes();
        int pas = pasHoraire(debut, fin);
        double span = Math.max(1, fin - debut);
        List<Tick> ticks = new ArrayList<>();
        for (int minute = (debut + pas - 1) / pas * pas; minute <= fin; minute += pas) {
            ticks.add(new Tick(percent((minute - debut) / span), (minute / 60) % 24 + "h"));
        }
        List<TimelineDay> days = view.jours().stream()
                .map(jour -> new TimelineDay(
                        "J" + jour.numero(),
                        AnimateurPlanningView.jourCourt(jour.date()),
                        jour.repos(),
                        jour.sousConsigne(),
                        jour.vacations().stream()
                                .map(v -> new Bar(
                                        percent((v.debutMinutes() - debut) / span),
                                        percent((v.finMinutes() - v.debutMinutes()) / span),
                                        HtmlPdf.hex(v.couleur()),
                                        HtmlPdf.hex(PdfTheme.lisibleSur(v.couleur())),
                                        v.standNom(),
                                        v.debut().format(PdfTheme.TIME_FORMAT) + " à "
                                                + v.fin().format(PdfTheme.TIME_FORMAT)))
                                .toList(),
                        jour.repos() ? "—" : heures(jour.minutesTravaillees()) + " h"))
                .toList();
        return new Timeline(ticks, days);
    }

    private static String percent(double part) {
        return String.format(Locale.ROOT, "%.3f", part * 100);
    }

    private List<Place> places(AnimateurPlanningView view) {
        return view.lieux().stream()
                .map(lieu -> new Place(
                        view.aucunLieuConnu() ? null : lieu.nom(),
                        lieu.stands().stream()
                                .map(stand -> new StandLine(
                                        stand.nom(),
                                        HtmlPdf.hex(stand.couleur()),
                                        stand.typologieLibelle() == null ? "" : stand.typologieLibelle(),
                                        stand.creneaux() + " × · " + heures(stand.minutes()) + " h"))
                                .toList()))
                .toList();
    }

    private Day day(AnimateurPlanningView.Jour jour) {
        return new Day(
                "jour-" + jour.numero(),
                PdfTheme.formatFrenchDayDate(jour.date()),
                "Jour " + jour.numero(),
                jour.repos(),
                jour.repos() ? "" : heures(jour.minutesTravaillees()) + " h",
                jour.sousConsigne() ? jour.note() : null,
                jour.vacations().stream().map(this::shift).toList());
    }

    private Shift shift(AnimateurPlanningView.Vacation vacation) {
        boolean lieuConnu = !AnimateurPlanningView.LIEU_INCONNU.equals(vacation.lieu());
        return new Shift(
                vacation.debut().format(PdfTheme.TIME_FORMAT),
                "→ " + vacation.fin().format(PdfTheme.TIME_FORMAT),
                HtmlPdf.hex(vacation.couleur()),
                vacation.standNom(),
                vacation.typologieLibelle(),
                lieuConnu ? vacation.lieu() : null,
                lieuConnu ? vacation.urlLieu() : null,
                vacation.equipeTexte(),
                heures(vacation.dureeMinutes()) + " h",
                vacation.notes());
    }

    /** An axis tick every hour, or every two or three when the event's days are long. */
    private static int pasHoraire(int debut, int fin) {
        int heures = Math.max(1, (fin - debut) / 60);
        if (heures <= 13) {
            return 60;
        }
        return heures <= 24 ? 120 : 180;
    }

    /** « 24 personnes · les plus fréquents d'abord », or that there is nobody. */
    static String sousTitreCoequipiers(AnimateurPlanningView view) {
        int nombre = view.coequipiers().size();
        if (nombre == 0) {
            return "Personne d'autre sur vos stands";
        }
        return nombre + (nombre > 1 ? " personnes" : " personne") + " · les plus fréquents d'abord";
    }

    // --- What the template reads: public, so that the template engine reaches them ---

    public record Figure(String value, String label) {}

    public record Swatch(String label, String color) {}

    public record Espace(String url, String qr, String invitation) {}

    public record Tick(String left, String label) {}

    /**
     * One shift on the timeline. Its hours are written after the stand's
     * name, where a narrow bar cuts them off the page but not off what a
     * screen reader reads.
     */
    public record Bar(String left, String width, String color, String textColor, String stand, String hours) {}

    public record TimelineDay(
            String number, String label, boolean rest, boolean consigne, List<Bar> bars, String total) {}

    public record Timeline(List<Tick> ticks, List<TimelineDay> days) {}

    public record StandLine(String name, String color, String category, String count) {}

    public record Place(String name, List<StandLine> stands) {}

    public record Shift(
            String start,
            String end,
            String color,
            String stand,
            String category,
            String place,
            String placeUrl,
            String team,
            String duration,
            List<String> notes) {}

    public record Day(
            String anchor,
            String date,
            String number,
            boolean rest,
            String total,
            String consigne,
            List<Shift> shifts) {}

    public record Teammate(String times, String name, String moments) {}

    public record Crowd(String size, String stand, String when) {}

    public record PlaceDays(String name, String dates) {}

    /** « 7,5 » rather than « 7.5 », and « 7 » rather than « 7,0 ». */
    static String heures(int minutes) {
        double heures = minutes / 60.0;
        return heures == Math.rint(heures)
                ? String.valueOf((int) heures)
                : String.format(Locale.FRENCH, "%.1f", heures);
    }
}
