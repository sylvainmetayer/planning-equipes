package dev.sylvain.planning.domain;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * One meal window of the event day, as a problem fact: the hours during which
 * a meal break may be taken, and how long that break lasts.
 *
 * <p>The meal break is <b>not</b> the legal break of art. L3121-16, which is
 * twenty minutes owed at the sixth hour and is carried by
 * {@code travailContinuMax}. It is the organiser's own rule — the
 * staffing workbook's midday and evening rotations — and the two are distinct objects:
 * declaring the legal break taken on the post
 * ({@link ParametresLegaux#isPauseSurPoste()}) says nothing about lunch, which
 * is precisely how a ten-hour unbroken day used to pass unnoticed (issue #438).
 *
 * <p>One fact per window rather than a single object carrying both: a rule
 * joins the window it is judging, so a day straddling midday <i>and</i> evening
 * produces one violation per window, each naming its own hours.</p>
 *
 * <p>The values are the ones the organiser enters with the legal parameters
 * ({@link ParametresLegaux}), where the meal break lives since it became a
 * rule of the event rather than a slicing hint. {@link #from(ParametresLegaux)}
 * turns them into facts the solver reads, whatever the
 * {@link ModeGrilleCreneaux} — a grid entered as vacations is never sliced,
 * and used to escape the rule entirely (issue #438).</p>
 *
 * @param libelle       « midi » / « soir », for the violation lines and the
 *                      Pauses screen; never a key, only a label
 * @param debut         first instant a meal break may start
 * @param fin           instant it must have ended by
 * @param dureeMinutes  how long the break must last, uninterrupted
 * @param date          the one day this window governs, {@code null} for
 *                      every day of the edition. A consigne (issue #4) may
 *                      carry its own meal windows — the band closed at noon,
 *                      people ate then — and those come dated: they replace
 *                      the edition's windows of the same {@code libelle} on
 *                      that date and nowhere else, so lifting the consigne
 *                      leaves the parameters exactly as they were
 * @param datesExclues  for an undated window, the dates a dated one of the
 *                      same {@code libelle} replaces it on; empty otherwise
 * @param auPlusTard    which end of the window the break is preferred at:
 *                      {@code true} for midday, where the organiser wants 13-14
 *                      rather than 12-13 — the stands have just opened —
 *                      {@code false} for the evening, eaten early so the stands
 *                      reopen. The direction lives on the window rather than in
 *                      a setting of its own: the fact already knows which
 *                      service it is, and nobody has shown a use for an
 *                      organiser who wants the other way round (issue #596).
 *                      The edition's {@link PlacementRepas} setting can override
 *                      it for every window ({@link #withPlacement})
 * @param sansPlacement when {@code true}, no end is preferred and the soft
 *                      placement term is silent ({@link PlacementRepas#AUCUN})
 */
public record FenetreRepas(
        String libelle,
        LocalTime debut,
        LocalTime fin,
        int dureeMinutes,
        boolean auPlusTard,
        boolean sansPlacement,
        @Schema(nullable = true) LocalDate date,
        Set<LocalDate> datesExclues) {

    public static final String MIDI = "midi";
    public static final String SOIR = "soir";

    public FenetreRepas {
        datesExclues = datesExclues == null ? Set.of() : Set.copyOf(datesExclues);
    }

    /** A window with the placement of its own service, dated or not. */
    public FenetreRepas(
            String libelle,
            LocalTime debut,
            LocalTime fin,
            int dureeMinutes,
            boolean auPlusTard,
            LocalDate date,
            Set<LocalDate> datesExclues) {
        this(libelle, debut, fin, dureeMinutes, auPlusTard, false, date, datesExclues);
    }

    /** A window of every day of the edition. */
    public FenetreRepas(String libelle, LocalTime debut, LocalTime fin, int dureeMinutes, boolean auPlusTard) {
        this(libelle, debut, fin, dureeMinutes, auPlusTard, false, null, Set.of());
    }

    /**
     * The same window with the edition's placement setting applied: the shipped
     * value keeps each window's own direction, the others set one for all.
     */
    public FenetreRepas withPlacement(PlacementRepas placement) {
        return switch (placement) {
            case FIN_MIDI_DEBUT_SOIR -> this;
            case DEBUT -> placed(false, false);
            case FIN -> placed(true, false);
            case AUCUN -> placed(auPlusTard, true);
        };
    }

    private FenetreRepas placed(boolean tard, boolean aucun) {
        return new FenetreRepas(libelle, debut, fin, dureeMinutes, tard, aucun, date, datesExclues);
    }

    /** The windows with the edition's placement setting applied to each. */
    public static List<FenetreRepas> withPlacement(List<FenetreRepas> fenetres, PlacementRepas placement) {
        return fenetres.stream()
                .map(fenetre -> fenetre.withPlacement(placement))
                .toList();
    }

    /** True when this window governs {@code jour}: its own day, or every day it is not replaced on. */
    public boolean appliesTo(LocalDate jour) {
        return date != null ? date.equals(jour) : !datesExclues.contains(jour);
    }

    /**
     * The edition's windows with, on every date under a consigne that states
     * its own meal windows, those windows instead: a dated fact per service
     * the consigne overrides, and the edition's fact excluded on that date.
     * A consigne stating nothing about meals changes nothing here.
     */
    public static List<FenetreRepas> from(ParametresLegaux parametres, Collection<ConsigneEdition> consignes) {
        List<FenetreRepas> generales = from(parametres);
        if (consignes == null || consignes.isEmpty()) {
            return generales;
        }
        Map<String, Set<LocalDate>> exclusions = new LinkedHashMap<>();
        List<FenetreRepas> datees = new ArrayList<>();
        for (ConsigneEdition consigne : consignes) {
            ConsigneEdition.RepasConsigne repas = consigne.repas();
            if (repas != null && consigne.date() != null) {
                addDated(datees, exclusions, repas, parametres, consigne.date());
            }
        }
        if (datees.isEmpty() && exclusions.isEmpty()) {
            return generales;
        }
        return Stream.concat(
                        generales.stream()
                                .map(generale -> new FenetreRepas(
                                        generale.libelle(),
                                        generale.debut(),
                                        generale.fin(),
                                        generale.dureeMinutes(),
                                        generale.auPlusTard(),
                                        generale.sansPlacement(),
                                        null,
                                        exclusions.getOrDefault(generale.libelle(), Set.of()))),
                        datees.stream())
                .toList();
    }

    /**
     * The dated windows one consigne restates on {@code date}, each recorded
     * as an exclusion of the edition's window of the same service.
     *
     * <p>The edition's window steps aside only for a dated one that holds up:
     * a restated window the break does not fit in (refused at entry, but a row
     * may predate the rule) must not leave the date with no rule at all.</p>
     */
    private static void addDated(
            List<FenetreRepas> datees,
            Map<String, Set<LocalDate>> exclusions,
            ConsigneEdition.RepasConsigne repas,
            ParametresLegaux parametres,
            LocalDate date) {
        int duree = dureeCoupure(repas, parametres);
        if (repas.midiDebut() != null || repas.midiFin() != null || repas.coupureMinutes() != null) {
            LocalTime debut = statedOrEdition(repas.midiDebut(), parametres, true, true);
            LocalTime fin = statedOrEdition(repas.midiFin(), parametres, true, false);
            if (add(datees, MIDI, debut, fin, duree, true, date)) {
                exclusions.computeIfAbsent(MIDI, k -> new LinkedHashSet<>()).add(date);
            }
        }
        if (repas.soirDebut() != null || repas.soirFin() != null || repas.coupureMinutes() != null) {
            LocalTime debut = statedOrEdition(repas.soirDebut(), parametres, false, true);
            LocalTime fin = statedOrEdition(repas.soirFin(), parametres, false, false);
            if (add(datees, SOIR, debut, fin, duree, false, date)) {
                exclusions.computeIfAbsent(SOIR, k -> new LinkedHashSet<>()).add(date);
            }
        }
    }

    /** The bound the consigne states, else the edition's. */
    private static LocalTime statedOrEdition(
            LocalTime stated, ParametresLegaux parametres, boolean midi, boolean debut) {
        return stated != null ? stated : coalesce(parametres, midi, debut);
    }

    /** The break the consigne states, else the edition's, else none. */
    private static int dureeCoupure(ConsigneEdition.RepasConsigne repas, ParametresLegaux parametres) {
        if (repas.coupureMinutes() != null) {
            return repas.coupureMinutes();
        }
        return parametres == null ? 0 : parametres.getCoupureRepasMinutes();
    }

    private static LocalTime coalesce(ParametresLegaux parametres, boolean midi, boolean debut) {
        if (parametres == null) {
            return null;
        }
        if (midi) {
            return debut ? parametres.getCoupureRepasMidiDebut() : parametres.getCoupureRepasMidiFin();
        }
        return debut ? parametres.getCoupureRepasSoirDebut() : parametres.getCoupureRepasSoirFin();
    }

    /**
     * The windows of this edition that can actually be honoured, midday first.
     *
     * <p>A window is dropped when it cannot found a rule: a missing bound, an
     * empty or reversed range, a non-positive duration, or a window
     * <i>shorter than the break it requires</i> — nobody could ever satisfy
     * that last one, and a rule no assignment can satisfy would put an edition
     * permanently above zero hard for a reason that is a data entry mistake,
     * not a planning one.</p>
     */
    public static List<FenetreRepas> from(ParametresLegaux parametres) {
        if (parametres == null) {
            return List.of();
        }
        List<FenetreRepas> fenetres = new ArrayList<>(2);
        add(
                fenetres,
                MIDI,
                parametres.getCoupureRepasMidiDebut(),
                parametres.getCoupureRepasMidiFin(),
                parametres.getCoupureRepasMinutes(),
                true);
        add(
                fenetres,
                SOIR,
                parametres.getCoupureRepasSoirDebut(),
                parametres.getCoupureRepasSoirFin(),
                parametres.getCoupureRepasMinutes(),
                false);
        return List.copyOf(fenetres);
    }

    private static void add(
            List<FenetreRepas> fenetres,
            String libelle,
            LocalTime debut,
            LocalTime fin,
            int dureeMinutes,
            boolean auPlusTard) {
        add(fenetres, libelle, debut, fin, dureeMinutes, auPlusTard, null);
    }

    /** Adds the window when it can be honoured; says whether it was. */
    private static boolean add(
            List<FenetreRepas> fenetres,
            String libelle,
            LocalTime debut,
            LocalTime fin,
            int dureeMinutes,
            boolean auPlusTard,
            LocalDate date) {
        if (debut == null || fin == null || !fin.isAfter(debut) || dureeMinutes <= 0) {
            return false;
        }
        if (fin.toSecondOfDay() - debut.toSecondOfDay() < dureeMinutes * 60) {
            return false;
        }
        fenetres.add(new FenetreRepas(libelle, debut, fin, dureeMinutes, auPlusTard, false, date, Set.of()));
        return true;
    }

    /** Minutes from midnight of {@link #debut()} — the unit every window computation works in. */
    public int debutMinutes() {
        return debut.toSecondOfDay() / 60;
    }

    /** Minutes from midnight of {@link #fin()}. */
    public int finMinutes() {
        return fin.toSecondOfDay() / 60;
    }
}
