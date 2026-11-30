package dev.sylvain.planning.service.analyse;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.analyse.StaffingAnalyzer.StaffingSummary;
import dev.sylvain.planning.service.solve.ProblemBuilder.Seats;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * The « Et si… » panel of the Besoin screen: the same bounds as
 * {@link StaffingAnalyzer}, recomputed on seats and animateurs changed by
 * hypotheses — each alone, then all of them together. Nothing is written and
 * nothing is solved: the hypotheses change copies of the lists, never the
 * referential, so the answer is a reading like {@code GET /api/staffing}.
 *
 * <p>The bounds say what is impossible, never what is feasible: a simulated
 * floor met is no promise that a plan exists.</p>
 *
 * <p>Pure and static, so its tests need no database.</p>
 */
public final class StaffingSimulator {

    /** Hypotheses one request may carry: each one costs an analysis of its own. */
    public static final int MAX_HYPOTHESES = 20;

    /** A team change larger than this is no « et si » about one person. */
    static final int MAX_TEAM_CHANGE = 50;

    private StaffingSimulator() {}

    /**
     * Runs {@code work} only when {@code permit} is free: the instance simulates
     * one « Et si… » at a time (it is one service, so an in-memory permit is
     * enough), and a second asker is turned away, never queued.
     */
    public static <T> T whileAlone(Semaphore permit, Supplier<T> work) {
        if (!permit.tryAcquire()) {
            throw new BusinessError.Conflict("Une simulation est déjà en cours, réessayez dans un instant.");
        }
        try {
            return work.get();
        } finally {
            permit.release();
        }
    }

    /** What a hypothesis changes. */
    public enum HypothesisKind {
        /** {@code nombre} adults more (or fewer, negative). */
        MAJEURS,
        /** {@code nombre} minors more (or fewer, negative), sixteen on the first day. */
        MINEURS,
        /** The stand {@code standId} closed on {@code date}. */
        STAND_FERME,
        /** One seat fewer on each timeslot of {@code standId} on {@code date}, within {@code debut}–{@code fin} when given. */
        SIEGE_RETIRE,
        /** The timeslots {@code creneauId} and {@code creneauSuivantId}, consecutive, held as one. */
        CRENEAUX_FUSIONNES
    }

    /** One hypothesis; which fields it reads depends on its {@code type}. */
    @Schema(requiredProperties = {"type"})
    public record Hypothesis(
            HypothesisKind type,
            @Schema(nullable = true) Integer nombre,
            @Schema(nullable = true) String standId,
            @Schema(nullable = true) LocalDate date,
            @Schema(nullable = true) LocalTime debut,
            @Schema(nullable = true) LocalTime fin,
            @Schema(nullable = true) Long creneauId,
            @Schema(nullable = true) Long creneauSuivantId) {}

    /**
     * The bounds the panel compares, and the margins it reads them against.
     *
     * @param effectif     the animateurs known
     * @param marge        {@code effectif − minimumTotal}
     * @param majeurs      the known animateurs adult on the first day
     * @param margeMajeurs {@code majeurs − majeursMin}
     */
    public record SimulatedBounds(
            int picSimultane,
            int picAvecPause,
            int picRepas,
            int chargeTotal,
            int rotationTotal,
            int enchainementTotal,
            int minimumTotal,
            int majeursMin,
            int effectif,
            int marge,
            int majeurs,
            int margeMajeurs) {

        static SimulatedBounds of(StaffingSummary summary, List<Animateur> animateurs, LocalDate firstDay) {
            int majeurs = (int) animateurs.stream()
                    .filter(animateur -> animateur.isMajeurOn(firstDay))
                    .count();
            return new SimulatedBounds(
                    summary.picSimultane(),
                    summary.picAvecPause(),
                    summary.picRepas(),
                    summary.chargeTotal(),
                    summary.rotationTotal(),
                    summary.enchainementTotal(),
                    summary.minimumTotal(),
                    summary.majeursMin(),
                    animateurs.size(),
                    animateurs.size() - summary.minimumTotal(),
                    majeurs,
                    majeurs - summary.majeursMin());
        }

        SimulatedBounds minus(SimulatedBounds other) {
            return new SimulatedBounds(
                    picSimultane - other.picSimultane,
                    picAvecPause - other.picAvecPause,
                    picRepas - other.picRepas,
                    chargeTotal - other.chargeTotal,
                    rotationTotal - other.rotationTotal,
                    enchainementTotal - other.enchainementTotal,
                    minimumTotal - other.minimumTotal,
                    majeursMin - other.majeursMin,
                    effectif - other.effectif,
                    marge - other.marge,
                    majeurs - other.majeurs,
                    margeMajeurs - other.margeMajeurs);
        }
    }

    /** One hypothesis applied alone: the bounds it gives and their gap to the edition's. */
    public record HypothesisEffect(Hypothesis hypothese, SimulatedBounds bornes, SimulatedBounds ecart) {}

    /**
     * @param avant        the edition as it stands
     * @param apres        every hypothesis applied together
     * @param ecart        {@code apres − avant}
     * @param parHypothese each hypothesis applied alone, in the order asked
     */
    public record StaffingSimulation(
            SimulatedBounds avant, SimulatedBounds apres, SimulatedBounds ecart, List<HypothesisEffect> parHypothese) {}

    /** The seats and the team a hypothesis changes, as copies. */
    record Inputs(List<PosteAffectation> postes, List<Animateur> animateurs) {}

    /**
     * @param analyze the analysis of the edition's rules and game categories
     *                on changed seats and team — {@code StaffingAnalyzer#analyze}
     *                bound by the caller
     */
    public static StaffingSimulation simulate(
            Seats seats,
            List<Animateur> animateurs,
            List<Hypothesis> hypotheses,
            Function<Inputs, StaffingSummary> analyze) {
        List<Hypothesis> asked = hypotheses == null ? List.of() : hypotheses;
        if (asked.size() > MAX_HYPOTHESES) {
            throw new BusinessError.Invalid("Au plus " + MAX_HYPOTHESES + " hypothèses à la fois");
        }
        Map<Long, Creneau> creneaux = new LinkedHashMap<>();
        seats.creneaux().forEach(creneau -> creneaux.put(creneau.getId(), creneau));
        Set<String> stands = seats.stands().stream().map(Stand::getId).collect(Collectors.toSet());
        LocalDate firstDay = seats.creneaux().stream()
                .map(Creneau::getDate)
                .filter(Objects::nonNull)
                .min(Comparator.naturalOrder())
                .orElse(LocalDate.EPOCH);
        asked.forEach(hypothesis -> check(hypothesis, stands, creneaux));

        Inputs base = new Inputs(List.copyOf(seats.postes()), List.copyOf(animateurs));
        SimulatedBounds avant = SimulatedBounds.of(analyze.apply(base), base.animateurs(), firstDay);
        List<HypothesisEffect> effets = new ArrayList<>();
        Inputs cumul = base;
        for (int i = 0; i < asked.size(); i++) {
            Hypothesis hypothesis = asked.get(i);
            Inputs seule = apply(base, hypothesis, creneaux, firstDay, i);
            SimulatedBounds bornes = SimulatedBounds.of(analyze.apply(seule), seule.animateurs(), firstDay);
            effets.add(new HypothesisEffect(hypothesis, bornes, bornes.minus(avant)));
            cumul = apply(cumul, hypothesis, creneaux, firstDay, i);
        }
        SimulatedBounds apres =
                asked.isEmpty() ? avant : SimulatedBounds.of(analyze.apply(cumul), cumul.animateurs(), firstDay);
        return new StaffingSimulation(avant, apres, apres.minus(avant), List.copyOf(effets));
    }

    private static void check(Hypothesis hypothesis, Set<String> stands, Map<Long, Creneau> creneaux) {
        if (hypothesis == null || hypothesis.type() == null) {
            throw new BusinessError.Invalid("Une hypothèse sans type");
        }
        switch (hypothesis.type()) {
            case MAJEURS, MINEURS -> {
                Integer nombre = hypothesis.nombre();
                if (nombre == null || nombre == 0 || Math.abs(nombre) > MAX_TEAM_CHANGE) {
                    throw new BusinessError.Invalid(
                            "nombre : un entier non nul, entre -" + MAX_TEAM_CHANGE + " et " + MAX_TEAM_CHANGE);
                }
            }
            case STAND_FERME, SIEGE_RETIRE -> {
                if (hypothesis.standId() == null || !stands.contains(hypothesis.standId())) {
                    throw new BusinessError.Invalid("Stand inconnu : " + hypothesis.standId());
                }
                if (hypothesis.date() == null) {
                    throw new BusinessError.Invalid("date manquante");
                }
                if ((hypothesis.debut() == null) != (hypothesis.fin() == null)
                        || (hypothesis.debut() != null && !hypothesis.debut().isBefore(hypothesis.fin()))) {
                    throw new BusinessError.Invalid("Fenêtre : debut et fin ensemble, debut avant fin");
                }
            }
            case CRENEAUX_FUSIONNES -> checkMerge(hypothesis, creneaux);
        }
    }

    private static void checkMerge(Hypothesis hypothesis, Map<Long, Creneau> creneaux) {
        Creneau premier = creneaux.get(hypothesis.creneauId());
        Creneau suivant = creneaux.get(hypothesis.creneauSuivantId());
        if (premier == null || suivant == null) {
            throw new BusinessError.Invalid(
                    "Créneau inconnu : " + (premier == null ? hypothesis.creneauId() : hypothesis.creneauSuivantId()));
        }
        boolean consecutifs = premier != suivant
                && Objects.equals(premier.getDate(), suivant.getDate())
                && premier.getHeureDebut() != null
                && premier.getHeureFin() != null
                && suivant.getHeureDebut() != null
                && premier.getHeureDebut().isBefore(premier.getHeureFin())
                && premier.getHeureDebut().isBefore(suivant.getHeureDebut())
                && !suivant.getHeureDebut().isAfter(premier.getHeureFin());
        if (!consecutifs) {
            throw new BusinessError.Invalid("Les deux créneaux ne se suivent pas le même jour");
        }
    }

    private static Inputs apply(
            Inputs inputs, Hypothesis hypothesis, Map<Long, Creneau> creneaux, LocalDate firstDay, int rank) {
        return switch (hypothesis.type()) {
            case MAJEURS ->
                new Inputs(inputs.postes(), changeTeam(inputs.animateurs(), hypothesis.nombre(), true, firstDay, rank));
            case MINEURS ->
                new Inputs(
                        inputs.postes(), changeTeam(inputs.animateurs(), hypothesis.nombre(), false, firstDay, rank));
            case STAND_FERME ->
                new Inputs(
                        inputs.postes().stream()
                                .filter(poste -> !(isOn(poste, hypothesis.standId(), hypothesis.date())))
                                .toList(),
                        inputs.animateurs());
            case SIEGE_RETIRE -> new Inputs(removeOneSeat(inputs.postes(), hypothesis), inputs.animateurs());
            case CRENEAUX_FUSIONNES ->
                new Inputs(
                        merge(
                                inputs.postes(),
                                creneaux.get(hypothesis.creneauId()),
                                creneaux.get(hypothesis.creneauSuivantId())),
                        inputs.animateurs());
        };
    }

    /**
     * The team with {@code nombre} more, or fewer, adults or minors. Someone
     * added declares no competence and no day off; someone taken out is, when
     * possible, one declaring no competence, so the hypothesis moves the team
     * and not a game category's pool.
     */
    private static List<Animateur> changeTeam(
            List<Animateur> animateurs, int nombre, boolean majeur, LocalDate firstDay, int rank) {
        List<Animateur> equipe = new ArrayList<>(animateurs);
        for (int i = 0; i < nombre; i++) {
            LocalDate naissance = firstDay.minusYears(majeur ? 30 : 16);
            equipe.add(new Animateur("simulation-" + rank + "-" + i, null, null, naissance, false));
        }
        for (int i = 0; i < -nombre; i++) {
            Animateur retire = equipe.stream()
                    .filter(animateur -> majeur ? animateur.isMajeurOn(firstDay) : animateur.isMineurOn(firstDay))
                    .min(Comparator.comparing((Animateur animateur) -> animateur.getCompetences() == null
                                    || animateur.getCompetences().isEmpty()
                            ? 0
                            : 1))
                    .orElseThrow(() -> new BusinessError.Invalid(
                            "Pas assez de " + (majeur ? "majeurs" : "mineurs") + " pour en retirer " + (-nombre)));
            equipe.remove(retire);
        }
        return equipe;
    }

    private static boolean isOn(PosteAffectation poste, String standId, LocalDate date) {
        return poste.getStand() != null
                && standId.equals(poste.getStand().getId())
                && poste.getCreneau() != null
                && date.equals(poste.getCreneau().getDate());
    }

    /** One seat fewer on each timeslot of the stand that day, within the window when given. */
    private static List<PosteAffectation> removeOneSeat(List<PosteAffectation> postes, Hypothesis hypothesis) {
        Map<Long, PosteAffectation> retires = new LinkedHashMap<>();
        for (PosteAffectation poste : postes) {
            if (isOn(poste, hypothesis.standId(), hypothesis.date()) && inWindow(poste, hypothesis)) {
                // The last seat of each timeslot: the one a lower effectif drops.
                retires.put(poste.getCreneau().getId(), poste);
            }
        }
        return postes.stream().filter(poste -> !retires.containsValue(poste)).toList();
    }

    // shortcut: compares times of day, so a window does not reach past midnight; enough for one day's window.
    private static boolean inWindow(PosteAffectation poste, Hypothesis hypothesis) {
        if (hypothesis.debut() == null) {
            return true;
        }
        LocalTime debut = poste.heureDebutEffectif();
        LocalTime fin = poste.heureFinEffectif();
        return debut != null
                && fin != null
                && debut.isBefore(hypothesis.fin())
                && (hypothesis.debut().isBefore(fin) || !fin.isAfter(debut));
    }

    /**
     * The two timeslots held as one: on each stand, a seat of the first and a
     * seat of the second become one seat spanning both, as many as the
     * smaller of the two counts; what is left of the larger stays as it was.
     */
    private static List<PosteAffectation> merge(List<PosteAffectation> postes, Creneau premier, Creneau suivant) {
        Map<String, List<PosteAffectation>> premiers = new LinkedHashMap<>();
        Map<String, List<PosteAffectation>> suivants = new LinkedHashMap<>();
        for (PosteAffectation poste : postes) {
            if (poste.getStand() == null) {
                continue;
            }
            if (poste.getCreneau() == premier) {
                premiers.computeIfAbsent(poste.getStand().getId(), id -> new ArrayList<>())
                        .add(poste);
            } else if (poste.getCreneau() == suivant) {
                suivants.computeIfAbsent(poste.getStand().getId(), id -> new ArrayList<>())
                        .add(poste);
            }
        }
        List<PosteAffectation> fusionnes = new ArrayList<>();
        List<PosteAffectation> absorbes = new ArrayList<>();
        premiers.forEach((stand, avant) -> {
            List<PosteAffectation> apres = suivants.getOrDefault(stand, List.of());
            for (int i = 0; i < Math.min(avant.size(), apres.size()); i++) {
                PosteAffectation a = avant.get(i);
                PosteAffectation b = apres.get(i);
                PosteAffectation un = new PosteAffectation(a.getId() + "+" + b.getId(), a.getStand(), premier);
                un.setHeureDebutEffective(a.heureDebutEffectif());
                un.setHeureFinEffective(b.heureFinEffectif());
                fusionnes.add(un);
                absorbes.add(a);
                absorbes.add(b);
            }
        });
        List<PosteAffectation> resultat = new ArrayList<>(
                postes.stream().filter(poste -> !absorbes.contains(poste)).toList());
        resultat.addAll(fusionnes);
        return resultat;
    }
}
