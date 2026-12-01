package dev.sylvain.planning.domain;

import dev.sylvain.planning.domain.Creneau.SegmentOuvert;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * When, inside one créneau, a stand is open, and with how many seats: the
 * intersection of a {@link Creneau} and a {@link Stand}'s effective schedule.
 *
 * <p>This used to be the middle third of {@code Creneau} — 290 lines of
 * window geometry inside a planning fact whose own business is a date and
 * two hours (issue #392, A10). A fact that knows {@code Stand},
 * {@code PlageStand}, {@code PlageStand} and the arithmetic of
 * a day crossing midnight is not a fact any more; it is this value object,
 * which {@code Creneau} now delegates to. Nothing on the scoring path calls
 * it: seats carry their effective window on {@code PosteAffectation}, so
 * this runs at problem building and in the analyses, never per move.</p>
 *
 * <p>A stand's day is in exactly one of three states — see
 * {@link PlageStand}'s javadoc:</p>
 * <ul>
 * <li><b>No {@link PlageStand} that day.</b> Open-by-default: the whole
 * créneau, unless an {@link PlageStand} that day carves out closed
 * stretches (nothing left if it closes the slot entirely, several segments if
 * it sits strictly inside the slot).</li>
 * <li><b>At least one {@link PlageStand} that day.</b> Closed-by-default:
 * the segments are exactly the (possibly merged) opening windows clamped to
 * the créneau — none if none of them overlap it. Any
 * {@link PlageStand} for that same day is ignored (the two are
 * mutually exclusive per day; {@code ReferenceDataService} enforces it at
 * write time — this class has no other way to arbitrate a conflict).</li>
 * </ul>
 *
 * <p>A window counts against the créneau only when its {@code date} is the
 * créneau's start date or — <b>for a créneau that actually crosses midnight</b>
 * — the following calendar day, which covers a window falling after midnight
 * inside such a slot (a 20:00-02:00 slot closed 00:30-01:30 on the next day).
 * Each of those two days is read in its own mode: the part before midnight in
 * the start day's, the part after in the next day's.
 * A window that isn't {@code hasValidRange()} is ignored defensively — a
 * window may not itself cross midnight. A window with a {@code null}
 * {@code heureFin} runs to the end of the créneau: "open from 14:00 until
 * closing", whichever hour this particular day closes at.</p>
 *
 * <p>The windows read are the <b>effective</b> ones
 * ({@link Stand#getOuverturesEffectives()}): the dated exceptions plus
 * whatever {@link HoraireStand} rules expand to, when a resolution has run.</p>
 */
public final class ProfilOuverture {

    private static final int SECONDES_PAR_JOUR = 24 * 3600;

    private final List<SegmentOuvert> segments;

    private ProfilOuverture(List<SegmentOuvert> segments) {
        this.segments = List.copyOf(segments);
    }

    /** The open segments of {@code creneau} for {@code stand}, each with its resolved headcount. */
    public static ProfilOuverture of(Creneau creneau, Stand stand) {
        return new ProfilOuverture(segmentsOuverts(creneau, stand));
    }

    /**
     * Open sub-intervals in minutes from the créneau's start, each carrying
     * the headcount that applies to it. A slot spanning two windows of
     * different effectifs comes back as <b>two</b> segments, and poste
     * generation emits the right number of seats on each. Where two opening
     * windows overlap, the overlap takes the <b>higher</b> effectif — two
     * statements of a need over the same minutes, and satisfying the larger
     * satisfies both. Adjacent stretches of equal effectif are merged back.
     */
    public List<SegmentOuvert> segments() {
        return segments;
    }

    /**
     * The same intervals as pure opening geometry: two segments that touch
     * and differ only by their effectif are one continuous opening here, so a
     * caller that only asks "when is this stand open" gets the answer it got
     * before windows carried a headcount.
     */
    public List<int[]> segmentsMinutes() {
        List<int[]> minutes = new ArrayList<>();
        for (SegmentOuvert segment : segments) {
            int[] dernier = minutes.isEmpty() ? null : minutes.get(minutes.size() - 1);
            if (dernier != null && dernier[1] == segment.debutMinutes()) {
                dernier[1] = segment.finMinutes();
            } else {
                minutes.add(new int[] {segment.debutMinutes(), segment.finMinutes()});
            }
        }
        return minutes;
    }

    /** True when the stand is open for at least part of the créneau. */
    public boolean ouvert() {
        return !segments.isEmpty();
    }

    /* ------------------------------ geometry ------------------------------ */

    private static List<SegmentOuvert> segmentsOuverts(Creneau creneau, Stand stand) {
        int dureeMinutes = creneau.getDureeMinutes();
        if (dureeMinutes <= 0) {
            return List.of();
        }
        int dureeSecondes = dureeMinutes * 60;
        int effectifStand = stand == null ? 0 : stand.getEffectifMin();
        // The stand's plages span the whole event while only two days can bear
        // on this timeslot: picked once here, every reading below walks a
        // handful of plages instead of filtering all of them again.
        List<PlageStand> openings = new ArrayList<>();
        List<PlageStand> closings = new ArrayList<>();
        bearingPlages(creneau, stand, openings, closings);
        boolean ouvertureJour = creneau.getDate() != null && hasOpeningOn(openings, creneau.getDate());
        boolean ouvertureLendemain = creneau.getDate() != null
                && traverseMinuit(creneau)
                && hasOpeningOn(openings, creneau.getDate().plusDays(1));
        if (ouvertureJour != ouvertureLendemain) {
            return mixedDays(creneau, stand, openings, closings, dureeSecondes, ouvertureJour);
        }
        if (ouvertureJour) {
            // The day has at least one PlageStand: closed-by-default. This
            // slot's open segments are exactly whichever of that day's opening
            // windows overlap it — possibly none at all, i.e. this slot is
            // fully closed even though the stand does open elsewhere that day.
            List<int[]> ouverturesSecondes = ouverturesInSeconds(creneau, stand, openings, dureeSecondes);
            return ouverturesSecondes.isEmpty() ? List.of() : profilEffectif(ouverturesSecondes);
        }
        List<int[]> fermeturesSecondes = closingsInSeconds(creneau, closings, dureeSecondes);
        if (fermeturesSecondes.isEmpty()) {
            return List.of(new SegmentOuvert(0, dureeMinutes, effectifStand));
        }
        List<SegmentOuvert> ouverts = new ArrayList<>();
        for (int[] reste : subtract(0, dureeSecondes, fermeturesSecondes)) {
            ouverts.add(new SegmentOuvert(reste[0] / 60, reste[1] / 60, effectifStand));
        }
        return ouverts;
    }

    /**
     * The stand's effective plages dated the timeslot's day or the next one —
     * the only two {@link #decalageJourFenetre} and {@link #hasOpeningOn} can
     * accept — split by mode, in their order. Nothing for a stand or a date
     * that is {@code null}.
     */
    private static void bearingPlages(
            Creneau creneau, Stand stand, List<PlageStand> openings, List<PlageStand> closings) {
        LocalDate day = creneau.getDate();
        if (stand == null || day == null) {
            return;
        }
        LocalDate nextDay = day.plusDays(1);
        for (PlageStand plage : stand.getPlagesEffectives()) {
            LocalDate date = plage.getDate();
            if (!day.equals(date) && !nextDay.equals(date)) {
                continue;
            }
            if (plage.getMode() == ModeHoraire.OUVERTURE) {
                openings.add(plage);
            } else if (plage.getMode() == ModeHoraire.FERMETURE) {
                closings.add(plage);
            }
        }
    }

    /**
     * A timeslot crossing midnight whose two days are not in the same mode:
     * each day is read in its own. The day in opening mode contributes its
     * openings — an open-ended one still runs to the timeslot's end, which is
     * what "until closing" means — and the other day its own part of the
     * timeslot minus its own closures, at the stand's effectif; where both
     * cover a minute, the higher effectif wins, as for two overlapping openings.
     * Reading the whole timeslot in one mode let an opening dated the next day
     * shut the evening of a day open by default (a consigne on the next day
     * rewrites it as openings), and the reverse left the night after a
     * bounded opening closed although nothing closes it.
     */
    private static List<SegmentOuvert> mixedDays(
            Creneau creneau,
            Stand stand,
            List<PlageStand> openings,
            List<PlageStand> closings,
            int dureeSecondes,
            boolean ouvertureJour) {
        int debutSlotSecondes = creneau.getHeureDebut().toSecondOfDay();
        int minuit = Math.min(dureeSecondes, SECONDES_PAR_JOUR - debutSlotSecondes);
        int decalageDefaut = ouvertureJour ? SECONDES_PAR_JOUR : 0;
        List<int[]> fermetures = new ArrayList<>();
        for (PlageStand fermeture : closings) {
            if (fermeture.hasValidRange() && decalageJourFenetre(creneau, fermeture.getDate()) == decalageDefaut) {
                int[] fenetre = clampedInSeconds(creneau, fermeture, debutSlotSecondes, dureeSecondes, 2);
                if (fenetre.length > 0) {
                    fermetures.add(fenetre);
                }
            }
        }
        // Only the opening-mode day has openings: that is what its mode means.
        List<int[]> fenetres = new ArrayList<>(ouverturesInSeconds(creneau, stand, openings, dureeSecondes));
        int debutDefaut = ouvertureJour ? minuit : 0;
        int finDefaut = ouvertureJour ? dureeSecondes : minuit;
        for (int[] reste : subtract(debutDefaut, finDefaut, fermetures)) {
            fenetres.add(new int[] {reste[0], reste[1], stand.getEffectifMin()});
        }
        return fenetres.isEmpty() ? List.of() : profilEffectif(fenetres);
    }

    /** {@code [debut, fin)} minus {@code fermetures}, in seconds: the stretches left open, in order. */
    private static List<int[]> subtract(int debut, int fin, List<int[]> fermetures) {
        List<int[]> triees = new ArrayList<>(fermetures);
        triees.sort(Comparator.comparingInt(f -> f[0]));
        List<int[]> restes = new ArrayList<>();
        int curseur = debut;
        for (int[] fermeture : triees) {
            int borne = Math.min(fin, Math.max(curseur, fermeture[0]));
            if (borne > curseur) {
                restes.add(new int[] {curseur, borne});
            }
            curseur = Math.min(fin, Math.max(curseur, fermeture[1]));
        }
        if (curseur < fin) {
            restes.add(new int[] {curseur, fin});
        }
        return restes;
    }

    /** Closure windows of {@code stand} overlapping the créneau, clamped to {@code [0, dureeSecondes]}, in seconds since its start. */
    private static List<int[]> closingsInSeconds(Creneau creneau, List<PlageStand> closings, int dureeSecondes) {
        if (closings.isEmpty() || creneau.getHeureDebut() == null || creneau.getDate() == null) {
            return List.of();
        }
        int debutSlotSecondes = creneau.getHeureDebut().toSecondOfDay();
        List<int[]> fermetures = new ArrayList<>();
        for (PlageStand indispo : closings) {
            int[] fermeture = clampedInSeconds(creneau, indispo, debutSlotSecondes, dureeSecondes, 2);
            if (fermeture.length > 0) {
                fermetures.add(fermeture);
            }
        }
        return fermetures;
    }

    private static final int[] NO_WINDOW = new int[0];

    /**
     * A dated window of the stand on the créneau's timeline, clamped to
     * {@code [0, dureeSecondes]}: an array of {@code size} cells whose first
     * two hold its start and end in seconds since the créneau's start, the
     * others left for the caller. Empty when the window is invalid, bears on
     * another day, or does not overlap the créneau.
     */
    private static int[] clampedInSeconds(
            Creneau creneau, PlageStand fenetre, int debutSlotSecondes, int dureeSecondes, int size) {
        int decalageJour = fenetre.hasValidRange() ? decalageJourFenetre(creneau, fenetre.getDate()) : -1;
        if (decalageJour < 0) {
            return NO_WINDOW;
        }
        int debut = Math.max(0, decalageJour + fenetre.getHeureDebut().toSecondOfDay() - debutSlotSecondes);
        int fin = fenetreEndInSeconds(fenetre.getHeureFin(), decalageJour, debutSlotSecondes, dureeSecondes);
        if (fin <= debut) {
            return NO_WINDOW;
        }
        int[] clamped = new int[size];
        clamped[0] = debut;
        clamped[1] = fin;
        return clamped;
    }

    /**
     * Offset in seconds to add to a window dated {@code dateFenetre} to place
     * it on the créneau's timeline, or {@code -1} when that date has no bearing
     * on it: {@code 0} for the créneau's own date, one day for the next one —
     * <b>only</b> when the créneau really crosses midnight, since a window
     * dated the day after a 10:00-20:00 slot cannot possibly overlap it.
     */
    private static int decalageJourFenetre(Creneau creneau, LocalDate dateFenetre) {
        if (dateFenetre.equals(creneau.getDate())) {
            return 0;
        }
        if (traverseMinuit(creneau) && dateFenetre.equals(creneau.getDate().plusDays(1))) {
            return SECONDES_PAR_JOUR;
        }
        return -1;
    }

    /**
     * End of a window on the créneau's timeline, clamped to it: a {@code null}
     * {@code heureFin} means "until closing time" and therefore lands exactly
     * on the créneau's end, whatever hour that is.
     */
    private static int fenetreEndInSeconds(
            LocalTime heureFin, int decalageJour, int debutSlotSecondes, int dureeSecondes) {
        if (heureFin == null) {
            return dureeSecondes;
        }
        return Math.min(dureeSecondes, decalageJour + heureFin.toSecondOfDay() - debutSlotSecondes);
    }

    /** True when the créneau runs past midnight, i.e. its end is at or before its start. */
    private static boolean traverseMinuit(Creneau creneau) {
        return creneau.getHeureDebut() != null
                && creneau.getHeureFin() != null
                && !creneau.getHeureFin().isAfter(creneau.getHeureDebut());
    }

    /**
     * True when {@code stand} has at least one valid opening dated {@code date}:
     * that day is closed-by-default. Asked of each day a timeslot covers — its
     * own, and the next one only for a timeslot that genuinely crosses
     * midnight — so an opening dated the day <i>after</i> a 10:00-20:00 slot
     * cannot flip that slot to closed-by-default. Deciding on this alone
     * (rather than on whether {@link #ouverturesInSeconds} came back non-empty)
     * is what makes a slot falling entirely outside every opening of its day
     * come out fully closed, instead of falling back to open-by-default.
     */
    private static boolean hasOpeningOn(List<PlageStand> openings, LocalDate date) {
        for (PlageStand ouverture : openings) {
            if (ouverture.hasValidRange() && date.equals(ouverture.getDate())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Opening windows of {@code stand} overlapping the créneau, clamped to
     * {@code [0, dureeSecondes]} and expressed in seconds since its start, as
     * {@code {debut, fin, effectif}} — the effectif already resolved against
     * {@link Stand#getEffectifMin()} for a window that names none.
     */
    private static List<int[]> ouverturesInSeconds(
            Creneau creneau, Stand stand, List<PlageStand> openings, int dureeSecondes) {
        if (openings.isEmpty() || creneau.getHeureDebut() == null || creneau.getDate() == null) {
            return List.of();
        }
        int debutSlotSecondes = creneau.getHeureDebut().toSecondOfDay();
        List<int[]> ouvertures = new ArrayList<>();
        for (PlageStand ouverture : openings) {
            int[] fenetre = clampedInSeconds(creneau, ouverture, debutSlotSecondes, dureeSecondes, 3);
            if (fenetre.length > 0) {
                Integer effectif = ouverture.getEffectif();
                fenetre[2] = effectif != null ? effectif : stand.getEffectifMin();
                ouvertures.add(fenetre);
            }
        }
        return ouvertures;
    }

    /**
     * Turns overlapping/touching second-granularity windows into the staffing
     * profile they describe: a sweep over every window boundary, each resulting
     * stretch taking the highest effectif among the windows covering it, then
     * touching stretches of equal effectif merged back and converted to minutes.
     *
     * <p>Uncovered stretches between two windows are dropped, which is what
     * makes a gap between two openings stay closed. With every window carrying
     * the same effectif — the case whenever nobody sets one — this collapses to
     * the plain interval merge it replaces.</p>
     */
    private static List<SegmentOuvert> profilEffectif(List<int[]> fenetresSecondes) {
        List<Integer> bornes = new ArrayList<>();
        for (int[] fenetre : fenetresSecondes) {
            bornes.add(fenetre[0]);
            bornes.add(fenetre[1]);
        }
        bornes.sort(Comparator.naturalOrder());
        List<SegmentOuvert> segments = new ArrayList<>();
        for (int i = 1; i < bornes.size(); i++) {
            int debut = bornes.get(i - 1);
            int fin = bornes.get(i);
            int effectif = fin > debut ? highestEffectifCovering(fenetresSecondes, debut, fin) : Integer.MIN_VALUE;
            if (effectif != Integer.MIN_VALUE) {
                appendSegment(segments, debut, fin, effectif);
            }
        }
        return segments;
    }

    /** The highest effectif among the windows covering {@code [debut, fin]}; {@code Integer.MIN_VALUE} when none does. */
    private static int highestEffectifCovering(List<int[]> fenetresSecondes, int debut, int fin) {
        int effectif = Integer.MIN_VALUE;
        for (int[] fenetre : fenetresSecondes) {
            if (fenetre[0] <= debut && fenetre[1] >= fin) {
                effectif = Math.max(effectif, fenetre[2]);
            }
        }
        return effectif;
    }

    /** A stretch in seconds, merged into the last segment when it touches it with the same effectif. */
    private static void appendSegment(List<SegmentOuvert> segments, int debut, int fin, int effectif) {
        SegmentOuvert dernier = segments.isEmpty() ? null : segments.get(segments.size() - 1);
        if (dernier != null && dernier.finMinutes() == debut / 60 && dernier.effectif() == effectif) {
            segments.set(segments.size() - 1, new SegmentOuvert(dernier.debutMinutes(), fin / 60, effectif));
        } else {
            segments.add(new SegmentOuvert(debut / 60, fin / 60, effectif));
        }
    }
}
