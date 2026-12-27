package dev.sylvain.planning.service.export;

import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.Emplacement;
import dev.sylvain.planning.domain.MinutesOfDay;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.SeatPlaces;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.service.referentiel.TypologieLibelles;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.awt.Color;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * The whole planning in one landscape PDF, for the organiser rather than for
 * the animateurs: a summary that links to everything, a grid of who holds
 * which stand on which day, then the same assignments read three ways.
 *
 * <p>Four questions are asked of this file in the field, and each is a part of
 * its own: « how is the event staffed » (the overview grid, stands × days),
 * « who is where right now » (by day, stand by stand and window by window),
 * « who keeps this stand running » (by stand, day by day) and « what does this
 * person work » (animateurs A to Z, hours per day). The seats nobody holds are
 * written in the accent colour rather than silently absent: an unstaffed stand
 * is exactly what the organiser opens this document to find.</p>
 *
 * <p>Written in HTML ({@code templates/pdf/planning-global.html}) and rendered
 * into a tagged PDF, like the individual booklet: this class computes every
 * sentence and figure, the template only lays out. The summary's entries, the
 * day chips, the stand names and the letters are <b>internal links</b>, and the
 * page each one opens on is the renderer's to print once it has laid the
 * document out.</p>
 */
@ApplicationScoped
public class GlobalPlanningPdf {
    private static final String BY_STAND = "Par stand";

    /** Section titles, shared by the summary, the headings and the PDF outline. */
    private static final String TITLE_OVERVIEW = "Vue d'ensemble";

    private static final String TITLE_BY_DAY = "Par journée";
    private static final String TITLE_ANIMATEURS = "Animateurs";
    private static final String TITLE_SUMMARY = "Sommaire";

    private static final String DEST_SOMMAIRE = "section-sommaire";
    private static final String DEST_ENSEMBLE = "section-ensemble";
    private static final String DEST_ANIMATEURS = "section-animateurs";

    /** What separates two items on one line. */
    private static final String DOT_SEPARATOR = "  ·  ";

    /** Beyond that many days, the overview grid is cut into several pages rather than shrunk to nothing. */
    private static final int JOURS_PAR_GRILLE = 24;

    /** Beyond that many distinct windows, a day reads as a list of lines rather than as a wide table. */
    private static final int FENETRES_MAX = 8;

    private static final DateTimeFormatter JOUR_COURT = DateTimeFormatter.ofPattern("EEE d", Locale.FRENCH);
    private static final DateTimeFormatter INITIALE = DateTimeFormatter.ofPattern("EEEEE", Locale.FRENCH);

    private final PdfTheme theme;
    private final TypologieLibelles typologies;

    @Inject
    public GlobalPlanningPdf(PdfTheme theme, TypologieLibelles typologies) {
        this.theme = theme;
        this.typologies = typologies;
    }

    byte[] construire(PlanningEvenement planning, ExportProvenance.Provenance provenance) {
        return HtmlPdf.render("planning-global", model(planning, provenance, Instant.now()));
    }

    /** What the template prints, every sentence and figure already written. */
    Map<String, Object> model(PlanningEvenement planning, ExportProvenance.Provenance provenance, Instant generatedAt) {
        List<LigneAffectation> lignes = lignesAffectation(planning);
        Map<String, Object> data = new HashMap<>();
        data.put("title", "Planning global — " + provenance.edition().nom());
        data.put("description", "Planning global, " + provenance.edition().nom());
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
        data.put("generated", theme.generatedLine("planning global généré", generatedAt));
        data.put("provenance", theme.provenanceText(provenance));
        PlanView plan = lignes.isEmpty() ? null : new PlanView(planning, lignes, TypologiePalette.of(typologies));
        boolean empty = plan == null || plan.dates.isEmpty();
        data.put("empty", empty);
        if (empty) {
            return data;
        }
        data.put("period", PdfTheme.formatPeriode(plan.dates.get(0), plan.dates.get(plan.dates.size() - 1)));
        data.put("figures", figures(plan));
        data.put("anchorSummary", DEST_SOMMAIRE);
        data.put("anchorOverview", DEST_ENSEMBLE);
        data.put("anchorAnimateurs", DEST_ANIMATEURS);
        data.put("titleSummary", TITLE_SUMMARY);
        data.put("titleOverview", TITLE_OVERVIEW);
        data.put("titleByDay", TITLE_BY_DAY);
        data.put("titleByStand", BY_STAND);
        data.put("titleAnimateurs", TITLE_ANIMATEURS);
        data.put("nav", nav(plan));
        data.put(
                "overviewIntro",
                "La grille des " + plan.tousLesStands().size() + " stands × " + plan.dates.size()
                        + " jours : combien d'animateurs, où et quand.");
        data.put("days", plan.dates.stream().map(date -> chip(plan, date)).toList());
        data.put("firstDayAnchor", destJour(plan.dates.get(0)));
        data.put("firstStandAnchor", destStand(plan.tousLesStands().get(0)));
        data.put("standGroups", standGroups(plan));
        data.put(
                "animateursIntro",
                plan.totauxParAnimateur.size() + " animateurs : heures, créneaux et jours de présence.");
        data.put("letters", letters(plan));
        data.put("legend", legend());
        data.put("grids", grids(plan));
        data.put(
                "daySections",
                plan.dates.stream().map(date -> daySection(plan, date)).toList());
        data.put("standBlocks", standBlocks(plan));
        data.put("animateurTables", animateurTables(plan));
        return data;
    }

    /**
     * One line per stand × vacation × open segment: the seats of a same stand
     * on a same window are one line holding every name, not one line each.
     * Mirrors how the calendars group them, and is what makes the document
     * readable at event scale (3 500 seats becoming ~2 000 lines).
     */
    private List<LigneAffectation> lignesAffectation(PlanningEvenement planning) {
        // The origin of a seat split on the day (ADR 0066) has a line of its
        // own — who held 09:00-09:20 — but no place: its continuation's line
        // counts it.
        // A planning that never carried seats has no line, rather than a
        // NullPointerException half-way through the document.
        List<PosteAffectation> tous = planning.getPostes() == null ? List.of() : planning.getPostes();
        Set<String> continues = SeatPlaces.continuedIds(tous);
        Map<String, List<PosteAffectation>> parCle = new LinkedHashMap<>();
        for (PosteAffectation poste : tous) {
            Creneau creneau = poste.getCreneau();
            Stand stand = poste.getStand();
            if (creneau == null || stand == null) {
                continue;
            }
            String key = stand.getId() + "@" + creneau.getId() + "#" + poste.heureDebutEffectif() + "-"
                    + poste.heureFinEffectif();
            parCle.computeIfAbsent(key, ignored -> new ArrayList<>()).add(poste);
        }
        // The document counts people by the name it prints: two homonyms carry their id, or they are one person.
        Map<String, Set<String>> idsByName = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        tous.stream()
                .map(PosteAffectation::getAnimateur)
                .filter(Objects::nonNull)
                .forEach(animateur -> idsByName
                        .computeIfAbsent(animateur.nomAffiche(), ignored -> new TreeSet<>())
                        .add(animateur.getId()));
        List<LigneAffectation> lignes = new ArrayList<>(parCle.size());
        for (List<PosteAffectation> postes : parCle.values()) {
            PosteAffectation premier = postes.get(0);
            List<String> animateurs = postes.stream()
                    .map(PosteAffectation::getAnimateur)
                    .filter(Objects::nonNull)
                    .map(animateur -> idsByName.get(animateur.nomAffiche()).size() > 1
                            ? animateur.nomWithId()
                            : animateur.nomAffiche())
                    .sorted(String::compareToIgnoreCase)
                    .toList();
            lignes.add(new LigneAffectation(
                    premier.getStand(),
                    premier.getCreneau(),
                    premier.heureDebutEffectif(),
                    premier.heureFinEffectif(),
                    animateurs,
                    postes.size(),
                    (int) postes.stream()
                            .filter(poste -> !continues.contains(poste.getId()))
                            .count(),
                    (int) postes.stream()
                            .filter(poste -> poste.getAnimateur() != null && !continues.contains(poste.getId()))
                            .count()));
        }
        return lignes;
    }

    /**
     * One stand × vacation line of the global export.
     *
     * @param sieges seats generated for that line
     * @param places the seats of the line counted as places: all of them but
     *               the origins of seats split on the day (ADR 0066)
     * @param placesTenues those places somebody holds
     */
    private record LigneAffectation(
            Stand stand,
            Creneau creneau,
            LocalTime debut,
            LocalTime fin,
            List<String> animateurs,
            int sieges,
            int places,
            int placesTenues) {

        boolean incomplete() {
            return animateurs.size() < sieges;
        }

        LocalDate date() {
            return creneau.getDate();
        }
    }

    /**
     * The plan arranged the way the document reads it: the days, the stands by
     * place, and the two counts every page of the overview is built on.
     */
    private static final class PlanView {

        private final List<LigneAffectation> lignes;
        private final TypologiePalette palette;
        private final List<LocalDate> dates = new ArrayList<>();
        private final Map<LocalDate, Integer> numeroDuJour = new LinkedHashMap<>();
        /** Stands by place, each list sorted by name: the reading order of the whole document. */
        private final Map<String, List<Stand>> standsByLieu = new LinkedHashMap<>();
        /** Distinct animateurs on a stand on a day, the figure the overview grid shows. */
        private final Map<String, Integer> effectifParStandEtJour = new LinkedHashMap<>();

        private final Map<LocalDate, Integer> presentsParJour = new LinkedHashMap<>();
        private final Map<String, Integer> minutesParAnimateurEtJour = new LinkedHashMap<>();
        private final Map<String, int[]> totauxParAnimateur = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        private final int sieges;
        private final int pourvus;
        private final int minutes;
        private final int animateursDuPlan;

        PlanView(PlanningEvenement planning, List<LigneAffectation> lignes, TypologiePalette palette) {
            this.lignes = lignes;
            this.palette = palette;
            this.animateursDuPlan = planning.getAnimateurs() == null
                    ? 0
                    : planning.getAnimateurs().size();

            Map<LocalDate, Set<String>> presents = new TreeMap<>();
            Map<String, Set<String>> parStandEtJour = new LinkedHashMap<>();
            Map<String, Stand> stands = new LinkedHashMap<>();
            int compteSieges = 0;
            int comptePourvus = 0;
            for (LigneAffectation ligne : lignes) {
                LocalDate date = ligne.date();
                if (date == null) {
                    continue;
                }
                numeroDuJour.putIfAbsent(date, ligne.creneau().getJour());
                stands.putIfAbsent(ligne.stand().getId(), ligne.stand());
                compteSieges += ligne.places();
                comptePourvus += ligne.placesTenues();
                int duree = minutes(ligne);
                for (String animateur : ligne.animateurs()) {
                    presents.computeIfAbsent(date, ignored -> new TreeSet<>()).add(animateur);
                    parStandEtJour
                            .computeIfAbsent(key(ligne.stand().getId(), date), ignored -> new TreeSet<>())
                            .add(animateur);
                    minutesParAnimateurEtJour.merge(key(animateur, date), duree, Integer::sum);
                    int[] totaux = totauxParAnimateur.computeIfAbsent(animateur, ignored -> new int[2]);
                    totaux[0] += duree;
                    totaux[1]++;
                }
            }
            this.sieges = compteSieges;
            this.pourvus = comptePourvus;
            this.minutes = totauxParAnimateur.values().stream()
                    .mapToInt(totaux -> totaux[0])
                    .sum();
            dates.addAll(new TreeSet<>(numeroDuJour.keySet()));
            presents.forEach((date, noms) -> presentsParJour.put(date, noms.size()));
            parStandEtJour.forEach((cle, noms) -> effectifParStandEtJour.put(cle, noms.size()));

            Map<String, List<Stand>> parLieu = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            for (Stand stand : stands.values()) {
                parLieu.computeIfAbsent(lieu(stand), ignored -> new ArrayList<>())
                        .add(stand);
            }
            parLieu.forEach((nom, liste) -> {
                liste.sort(Comparator.comparing(Stand::getNom, String.CASE_INSENSITIVE_ORDER));
                standsByLieu.put(nom, liste);
            });
        }

        static String key(String premier, LocalDate date) {
            return premier + "@" + date;
        }

        static int minutes(LigneAffectation ligne) {
            if (ligne.debut() == null || ligne.fin() == null) {
                return 0;
            }
            int[] interval = MinutesOfDay.interval(ligne.debut(), ligne.fin());
            return interval[1] - interval[0];
        }

        static String lieu(Stand stand) {
            Emplacement emplacement = stand.getEmplacement();
            return emplacement == null
                            || emplacement.getNom() == null
                            || emplacement.getNom().isBlank()
                    ? AnimateurPlanningView.LIEU_INCONNU
                    : emplacement.getNom();
        }

        List<Stand> tousLesStands() {
            List<Stand> tous = new ArrayList<>();
            standsByLieu.values().forEach(tous::addAll);
            return tous;
        }

        List<LigneAffectation> duJour(LocalDate date) {
            return lignes.stream()
                    .filter(ligne -> date.equals(ligne.date()))
                    .sorted(Comparator.comparing(LigneAffectation::debut)
                            .thenComparing(ligne -> ligne.stand().getNom(), String.CASE_INSENSITIVE_ORDER))
                    .toList();
        }

        List<LigneAffectation> duStand(Stand stand) {
            return lignes.stream()
                    .filter(ligne -> ligne.stand().getId().equals(stand.getId()))
                    .sorted(Comparator.comparing(LigneAffectation::date).thenComparing(LigneAffectation::debut))
                    .toList();
        }

        /** The distinct windows of a set of lines, in chronological order — the columns of a table. */
        static List<Fenetre> fenetres(List<LigneAffectation> lignes) {
            return lignes.stream()
                    .map(ligne -> new Fenetre(ligne.debut(), ligne.fin()))
                    .distinct()
                    .sorted(Comparator.comparing(Fenetre::debut).thenComparing(Fenetre::fin))
                    .toList();
        }
    }

    /** One opening window, as the column of a table: « 10:00–12:00 ». */
    private record Fenetre(LocalTime debut, LocalTime fin) {

        String libelle() {
            return PdfTheme.TIME_FORMAT.format(debut) + "–" + PdfTheme.TIME_FORMAT.format(fin);
        }
    }

    // --- What the template reads: public, so that the template engine reaches them ---

    public record Figure(String value, String label) {}

    public record NavItem(String label, String href) {}

    public record Chip(String href, String number, String day) {}

    public record Link(String label, String href) {}

    public record StandGroup(String place, int count, List<Link> stands) {}

    public record Swatch(String label, String background, String text) {}

    /** A cell holding a figure on the heat scale; {@code background} is {@code null} when the cell is empty. */
    public record Heat(String text, String background, String foreground) {}

    public record DayHead(String number, String href, String initial) {}

    public record GridRow(String name, String href, List<Heat> cells) {}

    public record GridGroup(String place, List<GridRow> rows) {}

    public record Grid(List<DayHead> heads, int span, List<GridGroup> groups, List<Heat> totals) {}

    /** What a window holds: the names, what it still owes, or that the stand is closed. */
    public record Window(boolean closed, String names, String shortfall) {}

    public record WindowRow(String label, String href, String detail, String hours, List<Window> cells) {}

    public record WindowGroup(String place, List<WindowRow> rows) {}

    public record WindowTable(boolean grid, List<String> columns, List<WindowGroup> groups) {}

    public record DaySection(String anchor, String title, String subtitle, WindowTable table) {}

    public record StandBlock(String anchor, String name, String subtitle, WindowTable table) {}

    public record AnimateurRow(String name, String anchor, String total, String count, List<Heat> cells) {}

    public record AnimateurTable(List<DayHead> heads, List<AnimateurRow> rows) {}

    private List<Figure> figures(PlanView plan) {
        return List.of(
                new Figure(String.valueOf(plan.dates.size()), plan.dates.size() > 1 ? "jours" : "jour"),
                new Figure(String.valueOf(plan.tousLesStands().size()), "stands"),
                new Figure(
                        String.valueOf(plan.sieges),
                        plan.sieges == plan.pourvus
                                ? "sièges, tous pourvus"
                                : "sièges, " + nonPourvus(plan.sieges - plan.pourvus)),
                new Figure(String.valueOf(plan.animateursDuPlan), "animateurs"),
                new Figure(AnimateurPlanningPdf.heures(plan.minutes) + " h", "travaillées"));
    }

    /** « 1 non pourvu », « 12 non pourvus » — a figure the organiser quotes out loud. */
    private static String nonPourvus(int manquants) {
        return manquants + (manquants > 1 ? " non pourvus" : " non pourvu");
    }

    /** Sommaire · Vue d'ensemble · Par journée · Par stand · Animateurs, at the head of every section. */
    private static List<NavItem> nav(PlanView plan) {
        return List.of(
                new NavItem(TITLE_SUMMARY, "#" + DEST_SOMMAIRE),
                new NavItem(TITLE_OVERVIEW, "#" + DEST_ENSEMBLE),
                new NavItem(TITLE_BY_DAY, "#" + destJour(plan.dates.get(0))),
                new NavItem(BY_STAND, "#" + destStand(plan.tousLesStands().get(0))),
                new NavItem(TITLE_ANIMATEURS, "#" + DEST_ANIMATEURS));
    }

    private static Chip chip(PlanView plan, LocalDate date) {
        return new Chip("#" + destJour(date), "J" + plan.numeroDuJour.get(date), JOUR_COURT.format(date));
    }

    private static List<StandGroup> standGroups(PlanView plan) {
        return plan.standsByLieu.entrySet().stream()
                .map(entree -> new StandGroup(
                        entree.getKey(),
                        entree.getValue().size(),
                        entree.getValue().stream()
                                .map(stand -> new Link(stand.getNom(), "#" + destStand(stand)))
                                .toList()))
                .toList();
    }

    private static List<Link> letters(PlanView plan) {
        return plan.totauxParAnimateur.keySet().stream()
                .map(GlobalPlanningPdf::lettre)
                .collect(Collectors.toCollection(TreeSet::new))
                .stream()
                .map(lettre -> new Link(lettre, "#" + destLettre(lettre)))
                .toList();
    }

    private static String lettre(String nom) {
        return nom.isEmpty() ? "?" : nom.substring(0, 1).toUpperCase(Locale.FRENCH);
    }

    private static String id(String raw) {
        return raw.replaceAll("[^A-Za-z0-9_-]", "_");
    }

    private static String destJour(LocalDate date) {
        return "jour-" + date;
    }

    private static String destStand(Stand stand) {
        return "stand-" + id(stand.getId());
    }

    private static String destLettre(String lettre) {
        return "lettre-" + id(lettre);
    }

    // --- Overview ---------------------------------------------------------------

    private List<Swatch> legend() {
        String[] paliers = {"1 – 2", "3 – 4", "5 – 8", "9 et +"};
        List<Swatch> swatches = new ArrayList<>();
        for (int niveau = 0; niveau < paliers.length; niveau++) {
            Heat heat = heat(paliers[niveau], niveau);
            swatches.add(new Swatch(paliers[niveau], heat.background(), heat.foreground()));
        }
        return swatches;
    }

    /** A figure on the heat scale: the background warmer as it grows, the text black or white, whichever reads. */
    private Heat heat(String text, int niveau) {
        Color fond = theme.chaleur(niveau);
        return new Heat(text, HtmlPdf.hex(fond), HtmlPdf.hex(PdfTheme.lisibleSur(fond)));
    }

    private static List<DayHead> heads(PlanView plan, List<LocalDate> dates) {
        return dates.stream()
                .map(date -> new DayHead(
                        String.valueOf(plan.numeroDuJour.get(date)),
                        "#" + destJour(date),
                        INITIALE.format(date).toUpperCase(Locale.FRENCH)))
                .toList();
    }

    private List<Grid> grids(PlanView plan) {
        List<Grid> grids = new ArrayList<>();
        List<LocalDate> dates = plan.dates;
        for (int depart = 0; depart < dates.size(); depart += JOURS_PAR_GRILLE) {
            List<LocalDate> tranche = dates.subList(depart, Math.min(dates.size(), depart + JOURS_PAR_GRILLE));
            List<GridGroup> groups = plan.standsByLieu.entrySet().stream()
                    .map(entree -> new GridGroup(
                            entree.getKey(),
                            entree.getValue().stream()
                                    .map(stand -> new GridRow(
                                            stand.getNom(),
                                            "#" + destStand(stand),
                                            tranche.stream()
                                                    .map(date -> {
                                                        Integer effectif = plan.effectifParStandEtJour.get(
                                                                PlanView.key(stand.getId(), date));
                                                        return effectif == null
                                                                ? new Heat("", null, null)
                                                                : heat(String.valueOf(effectif), palier(effectif));
                                                    })
                                                    .toList()))
                                    .toList()))
                    .toList();
            grids.add(new Grid(
                    heads(plan, tranche),
                    tranche.size() + 1,
                    groups,
                    tranche.stream()
                            .map(date ->
                                    new Heat(String.valueOf(plan.presentsParJour.getOrDefault(date, 0)), null, null))
                            .toList()));
        }
        return grids;
    }

    private static int palier(int effectif) {
        if (effectif <= 2) {
            return 0;
        }
        if (effectif <= 4) {
            return 1;
        }
        return effectif <= 8 ? 2 : 3;
    }

    // --- By day -------------------------------------------------------------------

    private DaySection daySection(PlanView plan, LocalDate date) {
        List<LigneAffectation> duJour = plan.duJour(date);
        int sieges = duJour.stream().mapToInt(LigneAffectation::sieges).sum();
        int pourvus =
                duJour.stream().mapToInt(ligne -> ligne.animateurs().size()).sum();
        String etat = sieges == pourvus ? "tous les sièges pourvus" : (sieges - pourvus) + " siège(s) non pourvu(s)";
        String numero = "Jour " + plan.numeroDuJour.get(date);
        return new DaySection(
                destJour(date),
                numero + " — " + PdfTheme.formatFrenchDayDate(date),
                standCount(duJour) + " stands · " + duJour.size() + " créneaux · "
                        + plan.presentsParJour.getOrDefault(date, 0) + " animateurs · " + etat,
                windowTable(plan, duJour, true, "Stand · " + numero));
    }

    private long standCount(List<LigneAffectation> lignes) {
        return lignes.stream().map(ligne -> ligne.stand().getId()).distinct().count();
    }

    /**
     * A day, or a stand, as a table of windows: one row per stand (or per day)
     * and one column per opening window, the names inside. « — » is a closed
     * window, which is a fact and not a hole.
     *
     * <p>Beyond {@link #FENETRES_MAX} distinct windows the table would be
     * unreadable, so the same lines are written one per row instead: a grid
     * nobody can read is worse than a long list.</p>
     *
     * <p>The first column's header names whose table it is (the day, or the
     * stand): the header repeats on every page the table runs onto, which is
     * what a page taken alone says it by.</p>
     */
    private WindowTable windowTable(PlanView plan, List<LigneAffectation> lignes, boolean parStand, String corner) {
        List<Fenetre> fenetres = PlanView.fenetres(lignes);
        if (fenetres.size() > FENETRES_MAX) {
            List<WindowRow> rows = lignes.stream()
                    .map(ligne -> new WindowRow(
                            parStand ? ligne.stand().getNom() : jourCourt(plan, ligne.date()),
                            parStand ? "#" + destStand(ligne.stand()) : null,
                            parStand ? plan.palette.libelleDuStand(ligne.stand()) : null,
                            new Fenetre(ligne.debut(), ligne.fin()).libelle(),
                            List.of(window(List.of(ligne)))))
                    .toList();
            return new WindowTable(
                    false, List.of("Horaires", corner, TITLE_ANIMATEURS), List.of(new WindowGroup(null, rows)));
        }
        List<String> columns = new ArrayList<>();
        columns.add(corner);
        fenetres.forEach(fenetre -> columns.add(fenetre.libelle()));
        List<WindowGroup> groups = new ArrayList<>();
        if (parStand) {
            Map<String, List<LigneAffectation>> parLieu = new LinkedHashMap<>();
            for (LigneAffectation ligne : lignes) {
                parLieu.computeIfAbsent(PlanView.lieu(ligne.stand()), ignored -> new ArrayList<>())
                        .add(ligne);
            }
            parLieu.forEach((lieu, deLieu) -> {
                Map<String, Stand> distincts = new LinkedHashMap<>();
                deLieu.forEach(ligne -> distincts.putIfAbsent(ligne.stand().getId(), ligne.stand()));
                groups.add(new WindowGroup(
                        lieu,
                        distincts.values().stream()
                                .sorted(Comparator.comparing(Stand::getNom, String.CASE_INSENSITIVE_ORDER))
                                .map(stand -> new WindowRow(
                                        stand.getNom(),
                                        "#" + destStand(stand),
                                        plan.palette.libelleDuStand(stand),
                                        null,
                                        windows(
                                                fenetres,
                                                deLieu.stream()
                                                        .filter(ligne -> ligne.stand()
                                                                .getId()
                                                                .equals(stand.getId()))
                                                        .toList())))
                                .toList()));
            });
        } else {
            List<LocalDate> dates = lignes.stream()
                    .map(LigneAffectation::date)
                    .filter(Objects::nonNull)
                    .distinct()
                    .sorted()
                    .toList();
            groups.add(new WindowGroup(
                    null,
                    dates.stream()
                            .map(date -> new WindowRow(
                                    jourCourt(plan, date),
                                    null,
                                    null,
                                    null,
                                    windows(
                                            fenetres,
                                            lignes.stream()
                                                    .filter(ligne -> date.equals(ligne.date()))
                                                    .toList())))
                            .toList()));
        }
        return new WindowTable(true, columns, groups);
    }

    private static String jourCourt(PlanView plan, LocalDate date) {
        return "J" + plan.numeroDuJour.get(date) + " " + JOUR_COURT.format(date);
    }

    private List<Window> windows(List<Fenetre> fenetres, List<LigneAffectation> lignes) {
        // Every line of that window, not the first: two créneaux of the same
        // day can carry the same hours, and the one dropped took its
        // animateurs — and its unfilled seats — out of the document.
        return fenetres.stream()
                .map(fenetre -> window(lignes.stream()
                        .filter(candidate -> new Fenetre(candidate.debut(), candidate.fin()).equals(fenetre))
                        .toList()))
                .toList();
    }

    /** Names on the line, « — » when the stand is closed, the shortfall spelled out apart. */
    private Window window(List<LigneAffectation> lignes) {
        if (lignes.isEmpty()) {
            return new Window(true, null, null);
        }
        List<String> animateurs = lignes.stream()
                .flatMap(ligne -> ligne.animateurs().stream())
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();
        int manquants = lignes.stream()
                .mapToInt(ligne -> ligne.sieges() - ligne.animateurs().size())
                .sum();
        if (animateurs.isEmpty()) {
            return new Window(false, null, "Aucun animateur affecté");
        }
        return new Window(false, String.join(", ", animateurs), manquants > 0 ? nonPourvus(manquants) : null);
    }

    // --- By stand -------------------------------------------------------------------

    private List<StandBlock> standBlocks(PlanView plan) {
        List<StandBlock> blocks = new ArrayList<>();
        for (Map.Entry<String, List<Stand>> entree : plan.standsByLieu.entrySet()) {
            for (Stand stand : entree.getValue()) {
                List<LigneAffectation> duStand = plan.duStand(stand);
                if (duStand.isEmpty()) {
                    continue;
                }
                long jours =
                        duStand.stream().map(LigneAffectation::date).distinct().count();
                long personnes = duStand.stream()
                        .flatMap(ligne -> ligne.animateurs().stream())
                        .distinct()
                        .count();
                blocks.add(new StandBlock(
                        destStand(stand),
                        stand.getNom(),
                        entree.getKey() + DOT_SEPARATOR + jours + (jours > 1 ? " jours · " : " jour · ")
                                + duStand.size() + " créneaux · " + personnes + " animateurs",
                        windowTable(plan, duStand, false, "Jour · " + stand.getNom())));
            }
        }
        return blocks;
    }

    // --- Animateurs, A to Z -----------------------------------------------------------

    private List<AnimateurTable> animateurTables(PlanView plan) {
        List<AnimateurTable> tables = new ArrayList<>();
        List<LocalDate> dates = plan.dates;
        for (int depart = 0; depart < dates.size(); depart += JOURS_PAR_GRILLE) {
            List<LocalDate> tranche = dates.subList(depart, Math.min(dates.size(), depart + JOURS_PAR_GRILLE));
            // The letter chips of the summary land on the first name they
            // name, so « S » opens where the S's start and not on page one
            // of the section.
            Set<String> lettresAncrees = new TreeSet<>();
            List<AnimateurRow> rows = new ArrayList<>();
            for (Map.Entry<String, int[]> animateur : plan.totauxParAnimateur.entrySet()) {
                String lettre = lettre(animateur.getKey());
                rows.add(new AnimateurRow(
                        animateur.getKey(),
                        lettresAncrees.add(lettre) ? destLettre(lettre) : null,
                        AnimateurPlanningPdf.heures(animateur.getValue()[0]) + " h",
                        String.valueOf(animateur.getValue()[1]),
                        tranche.stream()
                                .map(date -> {
                                    Integer minutes =
                                            plan.minutesParAnimateurEtJour.get(PlanView.key(animateur.getKey(), date));
                                    return minutes == null
                                            ? new Heat("", null, null)
                                            : heat(AnimateurPlanningPdf.heures(minutes), palierHeures(minutes));
                                })
                                .toList()));
            }
            tables.add(new AnimateurTable(heads(plan, tranche), rows));
        }
        return tables;
    }

    private static int palierHeures(int minutes) {
        if (minutes <= 180) {
            return 0;
        }
        if (minutes <= 300) {
            return 1;
        }
        return minutes <= 480 ? 2 : 3;
    }
}
