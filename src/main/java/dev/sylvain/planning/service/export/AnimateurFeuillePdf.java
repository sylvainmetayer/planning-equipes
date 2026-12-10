package dev.sylvain.planning.service.export;

import dev.sylvain.planning.service.referentiel.TypologieLibelles;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The same planning as {@link AnimateurPlanningPdf}, laid on <b>one</b>
 * landscape sheet printed on both sides: a calendar on the front, the teams and
 * the places on the back.
 *
 * <p>The booklet is more comfortable to read; this one
 * costs the organisation one print per person instead of five. Both render the
 * same {@link AnimateurPlanningView}, so neither can say something the other
 * does not, and both are written in HTML into a tagged PDF ({@link HtmlPdf}):
 * the booklet's model supplies what the two share, this class adds the
 * calendar and the back.</p>
 */
@ApplicationScoped
public class AnimateurFeuillePdf implements DocumentAnimateur {

    /** 21 mm: the least a code scans from on a home printer's output. */
    static final float QR_COTE = 60f;

    /**
     * How many team-mates the back lists, the most frequent first: what two
     * columns hold beside the stands, so that the sheet stays two-sided.
     */
    // shortcut: a count calibrated on a 15-day, 150-colleague rendering, not a measure; measure it if the back
    // overflows
    static final int MAX_TEAMMATES = 20;

    private static final List<String> JOURS_SEMAINE =
            List.of("lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi", "dimanche");

    private final PdfTheme theme;
    private final AnimateurPlanningPdf booklet;
    private final TypologieLibelles typologies;

    @Inject
    public AnimateurFeuillePdf(PdfTheme theme, TypologieLibelles typologies) {
        this.theme = theme;
        this.typologies = typologies;
        this.booklet = new AnimateurPlanningPdf(theme, typologies);
    }

    @Override
    public byte[] render(
            DocumentAnimateur.Contenu contenu, String lienEspaceAnimateur, ExportProvenance.Provenance provenance) {
        return render(contenu.view(TypologiePalette.of(typologies)), lienEspaceAnimateur, provenance);
    }

    byte[] render(AnimateurPlanningView view, String lienEspaceAnimateur, ExportProvenance.Provenance provenance) {
        return HtmlPdf.render("feuille", model(view, lienEspaceAnimateur, provenance, Instant.now()));
    }

    /** What the template prints, every sentence and figure already written. */
    Map<String, Object> model(
            AnimateurPlanningView view,
            String lienEspaceAnimateur,
            ExportProvenance.Provenance provenance,
            Instant generatedAt) {
        Map<String, Object> data = booklet.model(view, lienEspaceAnimateur, provenance, generatedAt);
        data.put("qrSide", QR_COTE + "pt");
        data.put("nameSize", view.nom().length() > 20 ? "18pt" : "24pt");
        if (view.vide()) {
            return data;
        }
        data.put("weekdays", JOURS_SEMAINE);
        data.put("weeks", weeks(view));
        data.put(
                "scaleNote",
                "La barre couvre " + (view.amplitudeDebutMinutes() / 60 % 24) + "h – "
                        + (view.amplitudeFinMinutes() / 60 % 24) + "h ; un segment est un créneau.");
        data.put("consignes", consignes(view));
        data.put("backTitle", view.aucunLieuConnu() ? "Avec qui" : "Avec qui, et où");
        data.put("backSubtitle", view.nom() + " · " + view.periode());
        // The team-mates run down two columns rather than one, so a roster of
        // thirty still leaves the sheet two-sided.
        List<AnimateurPlanningPdf.Teammate> teammates = view.coequipiers().stream()
                .limit(MAX_TEAMMATES)
                .map(c -> new AnimateurPlanningPdf.Teammate(c.fois() + "×", c.nom(), String.join(" · ", c.moments())))
                .toList();
        int others = view.coequipiers().size() - teammates.size();
        data.put(
                "othersLine",
                others > 0
                        ? "et " + others + (others > 1 ? " autres" : " autre")
                                + " : liste complète dans le livret et dans votre espace en ligne"
                        : null);
        int half = (teammates.size() + 1) / 2;
        data.put("teammatesLeft", teammates.subList(0, half));
        data.put("teammatesRight", teammates.subList(half, teammates.size()));
        data.put(
                "crowdsSubtitle",
                "Au-delà de " + AnimateurPlanningView.SEUIL_NOMS + " personnes, l'effectif remplace les noms");
        data.put(
                "crowds",
                view.equipesNombreuses().stream()
                        .map(e -> new AnimateurPlanningPdf.Crowd(
                                String.valueOf(e.effectif()),
                                e.standNom(),
                                AnimateurPlanningView.jourCourt(e.date()) + " · " + heureCompacte(e.debut()) + " → "
                                        + heureCompacte(e.fin()) + " · personnes présentes"))
                        .toList());
        boolean lieux = !view.aucunLieuConnu();
        data.put("placesTitle", lieux ? "Vos stands et vos lieux" : "Vos stands");
        data.put("standsCount", view.standsDistincts() + (view.standsDistincts() > 1 ? " stands" : " stand"));
        data.put(
                "standLines",
                view.lieux().stream()
                        .map(lieu -> new PlaceStands(
                                lieux ? lieu.nom() : null,
                                lieu.stands().stream()
                                        .map(stand -> new StandUse(
                                                stand.nom(),
                                                (stand.typologieLibelle() == null
                                                                ? ""
                                                                : stand.typologieLibelle() + " · ")
                                                        + stand.creneaux() + " × · "
                                                        + AnimateurPlanningPdf.heures(stand.minutes()) + " h"))
                                        .toList()))
                        .toList());
        data.put(
                "daysByPlace",
                lieux
                        ? view.daysByLieu().stream()
                                .map(lieu -> lieu.nom() + " : " + lieu.dates().size()
                                        + (lieu.dates().size() > 1 ? " jours" : " jour"))
                                .toList()
                        : List.of());
        return data;
    }

    /**
     * A week per row, Monday to Sunday: the shape the animateur already has in
     * their head, and the one that shows at a glance which week-end is taken.
     */
    private List<Week> weeks(AnimateurPlanningView view) {
        Map<LocalDate, AnimateurPlanningView.Jour> parDate = new LinkedHashMap<>();
        for (AnimateurPlanningView.Jour jour : view.jours()) {
            parDate.put(jour.date(), jour);
        }
        LocalDate premierLundi = view.premierJour().with(DayOfWeek.MONDAY);
        LocalDate dernierDimanche = view.dernierJour().with(DayOfWeek.SUNDAY);
        int semaines = (int) (ChronoUnit.WEEKS.between(premierLundi, dernierDimanche) + 1);
        // A minimum, never a ceiling: the weeks line up on the light days, and
        // a day with three shifts makes its own row taller.
        String height = String.format(Locale.ROOT, "%.1fpt", Math.clamp(300f / semaines, 52f, 120f));
        List<Week> weeks = new ArrayList<>();
        for (int semaine = 0; semaine < semaines; semaine++) {
            List<Cell> cells = new ArrayList<>();
            for (int index = 0; index < 7; index++) {
                LocalDate date = premierLundi.plusWeeks(semaine).plusDays(index);
                cells.add(cell(parDate.get(date), date, view));
            }
            weeks.add(new Week(height, cells));
        }
        return weeks;
    }

    private Cell cell(AnimateurPlanningView.Jour jour, LocalDate date, AnimateurPlanningView view) {
        if (jour == null) {
            // A day outside the event: the box exists so the weeks line up, and says nothing.
            return new Cell("hors", String.valueOf(date.getDayOfMonth()), null, null, null, List.of(), List.of());
        }
        String number = "J" + jour.numero();
        String label = AnimateurPlanningView.jourCourt(jour.date());
        if (jour.repos()) {
            return new Cell("repos", null, number, label, null, List.of(), List.of());
        }
        int debut = view.amplitudeDebutMinutes();
        double span = Math.max(1, view.amplitudeFinMinutes() - debut);
        List<Segment> segments = jour.vacations().stream()
                .map(v -> new Segment(
                        percent((v.debutMinutes() - debut) / span),
                        percent((v.finMinutes() - v.debutMinutes()) / span),
                        HtmlPdf.hex(v.couleur())))
                .toList();
        List<Line> lines = jour.vacations().stream()
                .map(v -> new Line(heureCompacte(v.debut()) + "–" + heureCompacte(v.fin()), v.standNom()))
                .toList();
        return new Cell(
                jour.sousConsigne() ? "consigne" : "",
                null,
                number,
                label,
                AnimateurPlanningPdf.heures(jour.minutesTravaillees()) + " h",
                segments,
                lines);
    }

    private static String percent(double part) {
        return String.format(Locale.ROOT, "%.3f", part * 100);
    }

    /** « 10h », « 10h30 » — the form a note pinned on a fridge is written in. */
    static String heureCompacte(LocalTime heure) {
        if (heure == null) {
            return "";
        }
        return heure.getMinute() == 0
                ? heure.getHour() + "h"
                : heure.getHour() + "h" + String.format("%02d", heure.getMinute());
    }

    /** « 22, 23, 24 sept. : Horaires modifiés — … », one line per consigne of the period. */
    private List<String> consignes(AnimateurPlanningView view) {
        Map<String, List<String>> parNote = new LinkedHashMap<>();
        for (AnimateurPlanningView.Jour jour : view.jours()) {
            if (jour.sousConsigne()) {
                parNote.computeIfAbsent(jour.note(), ignored -> new ArrayList<>())
                        .add(AnimateurPlanningView.jourCourt(jour.date()));
            }
        }
        List<String> lignes = new ArrayList<>();
        parNote.forEach((note, dates) -> lignes.add(String.join(", ", dates) + " : " + note));
        return lignes;
    }

    // --- What the template reads: public, so that the template engine reaches them ---

    public record Segment(String left, String width, String color) {}

    public record Line(String hours, String stand) {}

    /** One day of the calendar: outside the event, a rest day, or a worked one (its total and shifts). */
    public record Cell(
            String css,
            String dayOfMonth,
            String number,
            String label,
            String total,
            List<Segment> segments,
            List<Line> lines) {}

    public record Week(String height, List<Cell> cells) {}

    public record StandUse(String name, String detail) {}

    public record PlaceStands(String name, List<StandUse> stands) {}
}
