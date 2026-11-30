package dev.sylvain.planning.service.analyse;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.ParametresLegaux;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.NaturalOrder;
import dev.sylvain.planning.service.analyse.FragiliteAnalyzer.Interval;
import dev.sylvain.planning.service.analyse.FragiliteAnalyzer.SeatGroup;
import dev.sylvain.planning.solver.EligibleAnimateurMoveFilter;
import jakarta.enterprise.context.ApplicationScoped;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.TreeSet;
import java.util.concurrent.Semaphore;
import java.util.function.Supplier;

/**
 * How the persisted plan holds up when a share of the team does not come:
 * {@code draws} random draws, each one marking every animateur absent on each
 * day with probability {@code rate}, then filling the seats they leave with
 * whoever is there and free — and counting, stand × timeslot × window, how
 * often a group ends up below its effectif floor.
 *
 * <p><b>No solve and no write.</b> The groups, the windows and who may stand
 * in are {@link FragiliteAnalyzer}'s: competent (a specialist or a
 * polyvalent), not declared unavailable, adult where the stand requires it,
 * not busy elsewhere at that moment — plus the minors' hard rules of
 * {@link EligibleAnimateurMoveFilter}, the very judgement the bench shows. No
 * rule is written a third time. Like the fragility, the answer stays
 * optimistic: rest, weekly hours and ad hoc exceptions are not checked.</p>
 *
 * <p>A draw is per person and per day: somebody who does not come misses the
 * day, and cannot stand in elsewhere either. A substitute takes one window at
 * a time, so a polyvalent is never counted twice in one draw. Substitutes are
 * handed out greedily, in the order of the day, specialists before
 * polyvalents. A locked seat's holder is taken as certain to come on that day
 * and is neither drawn nor moved; days before the instance's today are left
 * out; a group the plan already leaves short is not simulated — it is the
 * fragility's to report, and a 0 % rate must flag nothing.</p>
 *
 * <p>Bounded for a 2 GB host: at most {@link #MAX_DRAWS} draws, at most
 * {@link #WORK_BUDGET} group-draws (a deterministic cap, so a large plan stays
 * reproducible), and {@link #TIME_LIMIT} of wall time. Memory is one counter
 * per group and one absence grid (animateurs × days), whatever the number of
 * draws. The same seed, rate and plan give the same answer, unless the time
 * limit cut the run — which the result says.</p>
 */
@ApplicationScoped
public class WithdrawalSimulator {

    public static final int MAX_DRAWS = 2000;

    /** Draws × simulated groups: past it, fewer draws are made. */
    public static final long WORK_BUDGET = 4_000_000L;

    public static final Duration TIME_LIMIT = Duration.ofSeconds(10);

    static final int MAX_EXPOSED = 20;

    /** Which bound, if any, made the run shorter than asked. */
    public enum Bound {
        NONE,
        /** The plan is too large for the draws asked within {@link #WORK_BUDGET}. */
        SIZE,
        /** {@link #TIME_LIMIT} ran out. */
        TIME
    }

    /**
     * One stand × timeslot × window that fell short in at least one draw.
     *
     * @param probability                   draws in which it fell short, over the draws made
     * @param probabilityWithReinforcement  the same with one more person able
     *                                      and free to stand in there — who
     *                                      may be absent too, with the same rate
     */
    public record ExposedSlot(
            String standId,
            String standName,
            long creneauId,
            LocalDate date,
            int jour,
            LocalTime start,
            LocalTime end,
            int seats,
            double probability,
            double probabilityWithReinforcement) {}

    /**
     * @param simulatedSlots     groups the plan staffs in full on a day not past
     * @param alreadyShortSlots  groups not past the plan already leaves short, left out
     * @param pastDaysExcluded   days before the instance's today, left out
     * @param probabilityAnyShort draws in which at least one group fell short, over the draws made
     * @param meanShortSlots     groups short per draw, on average
     * @param margin             half-width of the 95 % interval of a probability, worst case
     * @param solveRunning       a solve of this edition is running: the persisted plan read here is about to change
     */
    public record WithdrawalSimulation(
            double rate,
            long seed,
            int drawsRequested,
            int drawsDone,
            Bound bound,
            int simulatedSlots,
            int alreadyShortSlots,
            int pastDaysExcluded,
            int exposedSlots,
            double probabilityAnyShort,
            double meanShortSlots,
            double margin,
            boolean solveRunning,
            List<ExposedSlot> mostExposed) {}

    /** One group to simulate, laid flat. */
    @SuppressWarnings("java:S6218") // arrays kept for the draw loop; a Slot is never compared nor printed
    private record Slot(SeatGroup group, int day, Interval window, int[] holders, int[] seatsHeld, int[] competent) {}

    /** One simulation at a time on the instance: a second asker is turned away, never queued (2 GB host). */
    private final Semaphore alone = new Semaphore(1);

    /**
     * Loads the plan and simulates, but only when no other simulation runs:
     * the load is part of the cost, so it sits behind the same permit.
     */
    public WithdrawalSimulation simulateAlone(
            Supplier<PlanningEvenement> planning,
            LocalDate today,
            Double rate,
            long seed,
            int draws,
            boolean solveRunning) {
        if (!alone.tryAcquire()) {
            throw new BusinessError.Conflict("Une simulation est déjà en cours, réessayez dans un instant.");
        }
        try {
            return simulate(planning.get(), today, rate, seed, draws, solveRunning);
        } finally {
            alone.release();
        }
    }

    public WithdrawalSimulation simulate(
            PlanningEvenement planning, LocalDate today, Double rate, long seed, int draws, boolean solveRunning) {
        return simulate(planning, today, rate, seed, draws, solveRunning, TIME_LIMIT);
    }

    WithdrawalSimulation simulate(
            PlanningEvenement planning,
            LocalDate today,
            Double rate,
            long seed,
            int draws,
            boolean solveRunning,
            Duration timeLimit) {
        if (rate == null || !(rate >= 0 && rate <= 1)) {
            throw new BusinessError.Invalid("Saisissez un taux d'absence entre 0 et 100 %.");
        }
        if (draws < 1 || draws > MAX_DRAWS) {
            throw new BusinessError.Invalid("Le nombre de tirages va de 1 à " + MAX_DRAWS + ".");
        }
        long started = System.nanoTime();
        List<Animateur> animateurs = planning == null || planning.getAnimateurs() == null
                ? List.of()
                : planning.getAnimateurs().stream()
                        .sorted(Comparator.comparing(Animateur::getId, NaturalOrder.OF_IDS))
                        .toList();
        List<PosteAffectation> postes =
                planning == null || planning.getPostes() == null ? List.of() : planning.getPostes();
        ParametresLegaux parametres = planning == null ? new ParametresLegaux() : planning.parametresLegaux();
        Map<String, Integer> index = new HashMap<>();
        for (int i = 0; i < animateurs.size(); i++) {
            index.put(animateurs.get(i).getId(), i);
        }

        TreeSet<LocalDate> pastDays = new TreeSet<>();
        TreeSet<LocalDate> days = new TreeSet<>();
        List<SeatGroup> kept = new ArrayList<>();
        int alreadyShort = 0;
        for (SeatGroup group : FragiliteAnalyzer.groupSeats(postes).values()) {
            LocalDate date = group.creneau.getDate();
            if (date == null || date.isBefore(today)) {
                if (date != null) {
                    pastDays.add(date);
                }
            } else if (group.pourvus < group.sieges) {
                alreadyShort++;
            } else if (FragiliteAnalyzer.window(date, group.debut, group.fin) != null) {
                days.add(date);
                kept.add(group);
            }
        }
        List<LocalDate> dayList = List.copyOf(days);
        Map<LocalDate, Integer> dayIndex = new HashMap<>();
        for (LocalDate day : dayList) {
            dayIndex.put(day, dayIndex.size());
        }
        List<Slot> slots = new ArrayList<>();
        // One list per stand, not per group: memory stays stands × animateurs.
        Map<String, int[]> competentByStand = new HashMap<>();
        for (SeatGroup group : kept) {
            int[] holders = new int[group.occupants.size()];
            int[] seatsHeld = new int[holders.length];
            int i = 0;
            for (Map.Entry<String, Integer> occupant : group.occupants.entrySet()) {
                holders[i] = index.getOrDefault(occupant.getKey(), -1);
                seatsHeld[i++] = occupant.getValue();
            }
            slots.add(new Slot(
                    group,
                    dayIndex.get(group.creneau.getDate()),
                    FragiliteAnalyzer.window(group.creneau.getDate(), group.debut, group.fin),
                    holders,
                    seatsHeld,
                    competentByStand.computeIfAbsent(group.stand.getId(), ignored -> competent(animateurs, group))));
        }
        // In the order of the day, so a substitute goes to the earliest hole first.
        slots.sort(Comparator.comparingLong((Slot slot) -> slot.window().debut())
                .thenComparing(slot -> slot.group().stand.getId())
                .thenComparingLong(slot -> slot.group().creneau.getId()));

        boolean[][] locked = new boolean[animateurs.size()][dayList.size()];
        for (PosteAffectation poste : postes) {
            Integer holder = poste.getAnimateur() == null
                    ? null
                    : index.get(poste.getAnimateur().getId());
            Integer day = poste.getCreneau() == null
                    ? null
                    : dayIndex.get(poste.getCreneau().getDate());
            if (poste.isVerrouille() && holder != null && day != null) {
                locked[holder][day] = true;
            }
        }
        Map<String, List<Interval>> busy = FragiliteAnalyzer.busyIntervals(postes);

        int target = slots.isEmpty() ? 0 : (int) Math.min(draws, Math.max(1, WORK_BUDGET / slots.size()));
        Bound bound = target < draws && !slots.isEmpty() ? Bound.SIZE : Bound.NONE;
        int[] fails = new int[slots.size()];
        double[] failsWithReinforcement = new double[slots.size()];
        int drawsWithShort = 0;
        long totalShort = 0;
        boolean[][] absent = new boolean[animateurs.size()][dayList.size()];
        @SuppressWarnings("unchecked")
        List<Interval>[] standingIn = new List[animateurs.size()];
        SplittableRandom random = new SplittableRandom(seed);
        int done = 0;
        while (done < target) {
            for (int day = 0; day < dayList.size(); day++) {
                for (int a = 0; a < animateurs.size(); a++) {
                    absent[a][day] = !locked[a][day] && random.nextDouble() < rate;
                }
            }
            Arrays.fill(standingIn, null);
            int shortSlots = 0;
            for (int s = 0; s < slots.size(); s++) {
                Slot slot = slots.get(s);
                int deficit = 0;
                for (int h = 0; h < slot.holders().length; h++) {
                    int holder = slot.holders()[h];
                    // A holder gone from the referential since the plan was saved is not drawn.
                    if (holder >= 0 && absent[holder][slot.day()]) {
                        deficit += slot.seatsHeld()[h];
                    }
                }
                if (deficit == 0) {
                    continue;
                }
                deficit = standIn(slot, deficit, animateurs, absent, locked, busy, standingIn, parametres);
                if (deficit > 0) {
                    fails[s]++;
                    shortSlots++;
                }
                failsWithReinforcement[s] += deficit >= 2 ? 1 : deficit == 1 ? rate : 0;
            }
            done++;
            totalShort += shortSlots;
            if (shortSlots > 0) {
                drawsWithShort++;
            }
            if (done < target && System.nanoTime() - started > timeLimit.toNanos()) {
                bound = Bound.TIME;
                break;
            }
        }

        List<ExposedSlot> exposed = new ArrayList<>();
        for (int s = 0; s < slots.size(); s++) {
            if (fails[s] > 0) {
                SeatGroup group = slots.get(s).group();
                exposed.add(new ExposedSlot(
                        group.stand.getId(),
                        group.stand.getNom(),
                        group.creneau.getId(),
                        group.creneau.getDate(),
                        group.creneau.getJour(),
                        group.debut,
                        group.fin,
                        group.sieges,
                        (double) fails[s] / done,
                        failsWithReinforcement[s] / done));
            }
        }
        exposed.sort(Comparator.comparingDouble(ExposedSlot::probability)
                .reversed()
                .thenComparing(ExposedSlot::date)
                .thenComparing(ExposedSlot::start, Comparator.nullsFirst(Comparator.naturalOrder()))
                .thenComparing(ExposedSlot::standId));
        return new WithdrawalSimulation(
                rate,
                seed,
                draws,
                done,
                bound,
                slots.size(),
                alreadyShort,
                pastDays.size(),
                exposed.size(),
                done == 0 ? 0 : (double) drawsWithShort / done,
                done == 0 ? 0 : (double) totalShort / done,
                done == 0 ? 0 : 1.96 * Math.sqrt(0.25 / done),
                solveRunning,
                List.copyOf(exposed.subList(0, Math.min(MAX_EXPOSED, exposed.size()))));
    }

    /**
     * Fills what it can of {@code deficit} with whoever is there, able and
     * free, specialists first; returns what is left. A substitute taken here
     * is busy for this window for the rest of the draw.
     */
    private static int standIn(
            Slot slot,
            int deficit,
            List<Animateur> animateurs,
            boolean[][] absent,
            boolean[][] locked,
            Map<String, List<Interval>> busy,
            List<Interval>[] standingIn,
            ParametresLegaux parametres) {
        SeatGroup group = slot.group();
        for (int i = 0; i < slot.competent().length && deficit > 0; i++) {
            int a = slot.competent()[i];
            Animateur candidate = animateurs.get(a);
            if (absent[a][slot.day()]
                    || locked[a][slot.day()]
                    || FragiliteAnalyzer.isBusy(standingIn[a], slot.window())
                    || group.occupants.containsKey(candidate.getId())
                    || !FragiliteAnalyzer.available(candidate, group)
                    || FragiliteAnalyzer.isBusy(busy.get(candidate.getId()), slot.window())
                    || !EligibleAnimateurMoveFilter.isEligible(group.premier, candidate, parametres)) {
                continue;
            }
            if (standingIn[a] == null) {
                standingIn[a] = new ArrayList<>();
            }
            standingIn[a].add(slot.window());
            deficit--;
        }
        return deficit;
    }

    /** Who is competent for the group's stand, specialists first, then the polyvalents. */
    private static int[] competent(List<Animateur> animateurs, SeatGroup group) {
        List<Integer> specialists = new ArrayList<>();
        List<Integer> polyvalents = new ArrayList<>();
        for (int a = 0; a < animateurs.size(); a++) {
            Animateur animateur = animateurs.get(a);
            if (animateur.hasCompetenceFor(group.stand)) {
                (animateur.isPolyvalent() ? polyvalents : specialists).add(a);
            }
        }
        specialists.addAll(polyvalents);
        return specialists.stream().mapToInt(Integer::intValue).toArray();
    }
}
