package dev.sylvain.planning.service.referentiel;

import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.MinutesOfDay;
import dev.sylvain.planning.domain.ModeHoraire;
import dev.sylvain.planning.domain.PlageStand;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.analyse.OuvertureStandsAnalyzer;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IntSummaryStatistics;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * The opening schedule of a stand written the way the organiser's own
 * spreadsheet writes it: one integer per créneau, empty for closed — and
 * turned back into the plages the rest of the application reads.
 *
 * <p>The grid is the whole schedule of a stand: a save replaces its plages in
 * full, so what the grid shows after a save is exactly what was typed, and
 * typing the same grid twice writes the same thing twice. The conversion
 * writes one dated window per run of créneaux open at one headcount.</p>
 *
 * <p><b>The grid never destroys what it cannot show.</b> A cell holds one
 * integer, but a stand may be open on part of a créneau only, or at two
 * headcounts during it (4 people from 14:00 to 19:00, then 2 until 20:00 —
 * the shape the reference workbook cuts its columns on). Such a cell reads as
 * its highest headcount and is flagged partial. Saving it <em>unchanged</em>
 * keeps the underlying segments as they are; only a cell whose value was
 * typed differently is rewritten to the whole créneau at that value. Flattening
 * every partial cell onto its créneau is a separate, explicit request
 * ({@code aplatir}), never the side effect of saving a neighbour.</p>
 *
 * <p>The stand's bounds follow the cells: {@code effectifMin} is the smallest
 * headcount typed, {@code effectifMax} the largest, which is what the source
 * workbook already did for every stand of the reference event. A window then
 * names its headcount only when it differs from the minimum — the shape the
 * form and the exports treat as the common case.</p>
 *
 * <p>Pure and static: the persistence is {@code StandService}'s business. The
 * stand handed in must carry its <em>effective</em> windows
 * ({@link Stand#getOuverturesEffectives()}): the segments a partial cell
 * keeps are read off them before anything is rewritten.</p>
 */
public final class GrilleHorairesStands {

    private GrilleHorairesStands() {}

    /**
     * One stand of a submitted grid: its cells, one per créneau of the edition.
     *
     * @param modifieLe the stand's {@code modifie_le} as the grid read it, sent
     *                  back as the write's precondition (issue #362). This
     *                  screen rewrites a stand's whole schedule, so it is the
     *                  gesture that overwrites the most — it is checked like a
     *                  fiche, and {@code null} means "no precondition" here too.
     * @param aplatir   {@code true} to rewrite every cell onto its whole
     *                  créneau at the typed headcount, partial ones included —
     *                  the explicit "align the windows on the créneaux"
     *                  gesture. Absent or {@code false}, a partial cell saved
     *                  unchanged keeps its segments.
     */
    public record SaisieStand(
            String standId,
            @Schema(nullable = true) Instant modifieLe,
            List<SaisieCellule> cellules,
            boolean aplatir) {}

    /**
     * The headcount typed under one column; {@code null} or absent means
     * closed. A column is a créneau, or a tranche of it: {@code heureDebut}
     * and {@code heureFin} bound the tranche inside the créneau, both absent
     * for the créneau in one piece. The minutes of a créneau no cell of the
     * stand covers keep what the stand already had there.
     */
    @Schema(requiredProperties = {"creneauId"})
    public record SaisieCellule(
            long creneauId,
            LocalTime heureDebut,
            LocalTime heureFin,
            @Schema(nullable = true) Integer effectif) {

        /** The créneau in one piece. */
        public SaisieCellule(long creneauId, Integer effectif) {
            this(creneauId, null, null, effectif);
        }
    }

    /** What the conversion did to one stand: the plages it wrote and the bounds it derived. {@code regles} and {@code compacte} are always zero and false since 4.0. */
    public record LigneGrille(
            String standId,
            int regles,
            int exceptions,
            int effectifMin,
            int effectifMax,
            boolean compacte,
            @Schema(nullable = true) String raison) {}

    /**
     * Rewrites {@code stand}'s schedule from {@code cellules}, in place, a
     * partial cell saved unchanged keeping its segments.
     *
     * @throws BusinessError.Invalid on a créneau id the edition does not have, or a headcount below one
     */
    public static LigneGrille apply(Stand stand, List<Creneau> creneaux, List<SaisieCellule> cellules) {
        return apply(stand, creneaux, cellules, false);
    }

    /**
     * Rewrites {@code stand}'s schedule from {@code cellules}, in place.
     *
     * @param aplatir {@code true} to write every cell onto its whole créneau at
     *                the typed headcount, even one the server reported partial
     *                and whose value did not change
     * @throws BusinessError.Invalid on a créneau id the edition does not have, or a headcount below one
     */
    public static LigneGrille apply(
            Stand stand, List<Creneau> creneaux, List<SaisieCellule> cellules, boolean aplatir) {
        Map<Long, Creneau> connus = knownTimeslots(creneaux);
        Map<Long, List<int[]>> parCreneau = typedCells(stand, connus, cellules);

        // What each créneau becomes, in minutes from its day's midnight: each
        // typed cell as the whole column at its headcount — or, for a partial
        // cell whose value did not change, the segments the stand already had
        // there — and the minutes no cell covers as they were. Read before the
        // rewrite below empties the effective windows.
        Map<Long, List<int[]>> segmentsParCreneau = new HashMap<>();
        parCreneau.forEach((creneauId, cases) -> {
            List<int[]> segments = timeslotSegments(stand, connus.get(creneauId), cases, aplatir);
            if (!segments.isEmpty()) {
                segmentsParCreneau.put(creneauId, segments);
            }
        });

        IntSummaryStatistics effectifs = segmentsParCreneau.values().stream()
                .flatMap(List::stream)
                .mapToInt(segment -> segment[2])
                .summaryStatistics();
        int effectifMin = effectifs.getCount() > 0 ? effectifs.getMin() : stand.getEffectifMin();
        int effectifMax = effectifs.getCount() > 0 ? effectifs.getMax() : stand.getEffectifMax();
        stand.setEffectifMin(effectifMin);
        stand.setEffectifMax(effectifMax);

        rewriteSchedule(stand, connus, segmentsParCreneau, effectifMin);

        return new LigneGrille(stand.getId(), 0, stand.getPlages().size(), effectifMin, effectifMax, false, null);
    }

    /** The créneaux a cell may name: those with an id, a date and both hours. */
    private static Map<Long, Creneau> knownTimeslots(List<Creneau> creneaux) {
        Map<Long, Creneau> connus = new HashMap<>();
        for (Creneau creneau : creneaux) {
            if (creneau.getId() != null
                    && creneau.getDate() != null
                    && creneau.getHeureDebut() != null
                    && creneau.getHeureFin() != null) {
                connus.put(creneau.getId(), creneau);
            }
        }
        return connus;
    }

    /**
     * The typed cells, as {debut, fin, effectif} in minutes from their
     * créneau's start (-1 for closed), grouped by créneau.
     */
    private static Map<Long, List<int[]>> typedCells(
            Stand stand, Map<Long, Creneau> connus, List<SaisieCellule> cellules) {
        Map<Long, List<int[]>> parCreneau = new HashMap<>();
        for (SaisieCellule cellule : cellules) {
            Creneau creneau = connus.get(cellule.creneauId());
            if (creneau == null) {
                throw new BusinessError.Invalid("Créneau inconnu dans la grille du stand "
                        + CoherenceAnalyzer.standLabel(stand) + " : " + cellule.creneauId());
            }
            if (cellule.effectif() != null && cellule.effectif() < 1) {
                throw new BusinessError.Invalid(
                        "Effectif " + cellule.effectif() + " sur le stand " + CoherenceAnalyzer.standLabel(stand)
                                + " : laissez la case vide pour fermer le stand sur ce créneau");
            }
            int[] bornes = cellBounds(stand, creneau, cellule);
            List<int[]> duCreneau = parCreneau.computeIfAbsent(creneau.getId(), key -> new ArrayList<>());
            for (int[] autre : duCreneau) {
                if (bornes[0] < autre[1] && autre[0] < bornes[1]) {
                    throw new BusinessError.Invalid("Deux cases du stand " + CoherenceAnalyzer.standLabel(stand)
                            + " se recouvrent sur le " + "créneau " + creneauLabel(creneau) + ".");
                }
            }
            duCreneau.add(new int[] {bornes[0], bornes[1], cellule.effectif() == null ? -1 : cellule.effectif()});
        }
        return parCreneau;
    }

    /** What one créneau becomes from its typed cells, in minutes from its day's midnight. */
    private static List<int[]> timeslotSegments(Stand stand, Creneau creneau, List<int[]> cases, boolean aplatir) {
        int debutCreneau = creneau.getHeureDebut().toSecondOfDay() / 60;
        List<Creneau.SegmentOuvert> actuels = creneau.segmentsOuverts(stand);
        List<int[]> segments = new ArrayList<>();
        cases.sort(Comparator.comparingInt(borne -> borne[0]));
        int curseur = 0;
        for (int[] borne : cases) {
            if (borne[0] > curseur) {
                segments.addAll(clipped(actuels, curseur, borne[0], debutCreneau));
            }
            curseur = borne[1];
            if (borne[2] >= 0) {
                segments.addAll(typedSegments(actuels, borne, debutCreneau, aplatir));
            }
        }
        if (curseur < creneau.getDureeMinutes()) {
            segments.addAll(clipped(actuels, curseur, creneau.getDureeMinutes(), debutCreneau));
        }
        return segments;
    }

    /** One open typed cell: its current segments when kept, else the whole cell at its headcount. */
    private static List<int[]> typedSegments(
            List<Creneau.SegmentOuvert> actuels, int[] borne, int debutCreneau, boolean aplatir) {
        List<int[]> dedans = clipped(actuels, borne[0], borne[1], debutCreneau);
        if (!aplatir && conserve(dedans, borne[0] + debutCreneau, borne[1] + debutCreneau, borne[2])) {
            return dedans;
        }
        return List.<int[]>of(new int[] {debutCreneau + borne[0], debutCreneau + borne[1], borne[2]});
    }

    /** Replaces the stand's rules, openings and closures with its windows, day by day. */
    private static void rewriteSchedule(
            Stand stand, Map<Long, Creneau> connus, Map<Long, List<int[]>> segmentsParCreneau, int effectifMin) {
        Map<LocalDate, List<Creneau>> parJour = new TreeMap<>();
        connus.values()
                .forEach(creneau -> parJour.computeIfAbsent(creneau.getDate(), key -> new ArrayList<>())
                        .add(creneau));
        List<PlageStand> ouvertures = new ArrayList<>();
        List<PlageStand> fermetures = new ArrayList<>();
        // A day under consigne keeps its plages as stored (ADR 0125): the grid reads it with the band, and
        // rewriting it would turn the consigne's plages into typed ones that its lift could no longer remove.
        Set<LocalDate> sousConsigne = new HashSet<>();
        stand.getPlages().stream().filter(PlageStand::isConsigne).forEach(p -> sousConsigne.add(p.getDate()));
        parJour.keySet().removeAll(sousConsigne);
        parJour.forEach((date, duJour) -> {
            List<Fenetre> fenetres = dayWindows(duJour, segmentsParCreneau);
            if (fenetres.isEmpty()) {
                // Nothing stated about a day means open all day: a closed day
                // must say so. It says it here whatever the rest of the grid
                // holds, so the stand means the same thing at every step.
                fermetures.add(PlageStand.fermeture(null, date, LocalTime.MIDNIGHT, null, null));
                return;
            }
            for (Fenetre fenetre : fenetres) {
                Integer effectif = fenetre.effectif == effectifMin ? null : fenetre.effectif;
                ouvertures.add(PlageStand.ouverture(null, date, fenetre.debut, fenetre.fin, null, effectif));
            }
        });
        // A plage the grid leaves as it was keeps its origin: only what the grid changes becomes typed.
        List<PlageStand> before = new ArrayList<>(stand.getPlages());
        PlageStand.carryOrigins(before, ouvertures);
        PlageStand.carryOrigins(before, fermetures);
        for (PlageStand gardee : before) {
            if (sousConsigne.contains(gardee.getDate())) {
                (gardee.getMode() == ModeHoraire.OUVERTURE ? ouvertures : fermetures).add(gardee);
            }
        }
        stand.setOuvertures(ouvertures);
        stand.setIndisponibilites(fermetures);
        stand.setPlagesEffectives(null);
    }

    /** A timeslot as a reader finds it on the grid: its day and its hours, not its database id. */
    private static String creneauLabel(Creneau creneau) {
        return "du " + creneau.getDate() + " " + creneau.getHeureDebut() + "-" + creneau.getHeureFin();
    }

    /** A cell's bounds in minutes from its créneau's start: the whole créneau when it names none. */
    private static int[] cellBounds(Stand stand, Creneau creneau, SaisieCellule cellule) {
        int duree = creneau.getDureeMinutes();
        if (cellule.heureDebut() == null && cellule.heureFin() == null) {
            return new int[] {0, duree};
        }
        if (cellule.heureDebut() == null || cellule.heureFin() == null) {
            throw new BusinessError.Invalid(
                    "Une case du stand " + CoherenceAnalyzer.standLabel(stand) + " nomme une heure de début "
                            + "sans fin, ou l'inverse, sur le créneau " + creneauLabel(creneau) + ".");
        }
        int[] bornes = OuvertureStandsAnalyzer.boundsWithin(creneau, cellule.heureDebut(), cellule.heureFin());
        if (bornes[0] < 0 || bornes[1] > duree || bornes[0] >= bornes[1]) {
            throw new BusinessError.Invalid("La case " + cellule.heureDebut() + "-" + cellule.heureFin() + " du stand "
                    + CoherenceAnalyzer.standLabel(stand) + " sort du créneau " + creneauLabel(creneau) + ".");
        }
        return bornes;
    }

    /** The stand's current segments clipped to {@code [debut, fin)} of the créneau, in minutes from the day's midnight. */
    private static List<int[]> clipped(List<Creneau.SegmentOuvert> actuels, int debut, int fin, int debutCreneau) {
        List<int[]> dedans = new ArrayList<>();
        for (Creneau.SegmentOuvert segment : actuels) {
            int lo = Math.max(debut, segment.debutMinutes());
            int hi = Math.min(fin, segment.finMinutes());
            if (lo < hi) {
                dedans.add(new int[] {debutCreneau + lo, debutCreneau + hi, segment.effectif()});
            }
        }
        return dedans;
    }

    /**
     * Whether a typed cell leaves the stand's current segments alone: the cell
     * is partial — open on part of the column, or at more than one headcount
     * — and the value typed is the one the grid showed for it, its highest
     * headcount. Typing that same number back is not a decision to flatten;
     * {@code aplatir} is. Bounds and segments in minutes from the day's
     * midnight.
     */
    private static boolean conserve(List<int[]> dedans, int debut, int fin, int effectif) {
        if (dedans.isEmpty()) {
            return false;
        }
        boolean entier = dedans.size() == 1 && dedans.get(0)[0] == debut && dedans.get(0)[1] == fin;
        int affiche = dedans.stream().mapToInt(segment -> segment[2]).max().orElse(0);
        return !entier && affiche == effectif;
    }

    /** A run of créneaux open at one headcount; {@code fin} is {@code null} for "until closing". */
    private record Fenetre(LocalTime debut, LocalTime fin, int effectif) {}

    /**
     * The open windows of one day: consecutive segments at the same headcount
     * merge into one window, a change of headcount cuts a new one — exactly
     * where the workbook cuts its own. A window reaching the day's last end,
     * midnight included, is left open-ended: that is how one rule serves a day
     * closing at 20:00 and a day closing at midnight alike.
     */
    private static List<Fenetre> dayWindows(List<Creneau> duJour, Map<Long, List<int[]>> segmentsParCreneau) {
        List<Creneau> tries = new ArrayList<>(duJour);
        tries.sort(Comparator.comparing(Creneau::getHeureDebut).thenComparing(Creneau::getId));
        int finJournee =
                tries.stream().mapToInt(GrilleHorairesStands::finMinutes).max().orElse(0);
        List<int[]> courses = new ArrayList<>();
        for (Creneau creneau : tries) {
            for (int[] segment : segmentsParCreneau.getOrDefault(creneau.getId(), List.of())) {
                int[] derniere = courses.isEmpty() ? null : courses.get(courses.size() - 1);
                if (derniere != null && derniere[2] == segment[2] && segment[0] <= derniere[1]) {
                    derniere[1] = Math.max(derniere[1], segment[1]);
                } else {
                    courses.add(new int[] {segment[0], segment[1], segment[2]});
                }
            }
        }
        List<Fenetre> fenetres = new ArrayList<>();
        for (int[] course : courses) {
            LocalTime debut = LocalTime.ofSecondOfDay(course[0] * 60L);
            LocalTime fin =
                    course[1] >= finJournee || course[1] >= 24 * 60 ? null : LocalTime.ofSecondOfDay(course[1] * 60L);
            fenetres.add(new Fenetre(debut, fin, course[2]));
        }
        return fenetres;
    }

    /** A créneau's end in minutes since its day's midnight; {@code 00:00} counts as 24:00. */
    private static int finMinutes(Creneau creneau) {
        return MinutesOfDay.interval(creneau.getHeureDebut(), creneau.getHeureFin())[1];
    }
}
