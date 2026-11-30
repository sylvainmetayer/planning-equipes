package dev.sylvain.planning.service.solve;

import ai.timefold.solver.core.api.score.HardMediumSoftScore;
import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.ParametresLegaux;
import dev.sylvain.planning.domain.PastHorizon;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.VerrouillagePlanning;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.NaturalOrder;
import dev.sylvain.planning.service.analyse.PlanningDiagnosticService;
import dev.sylvain.planning.service.diagnostic.AffectationHypothesis;
import dev.sylvain.planning.service.diagnostic.ConstraintContribution;
import dev.sylvain.planning.service.diagnostic.ConstraintDiagnosticService;
import dev.sylvain.planning.service.diagnostic.MatchFacts;
import dev.sylvain.planning.service.diagnostic.PlanningAnalysis;
import dev.sylvain.planning.service.referentiel.ReferenceData;
import dev.sylvain.planning.solver.ConstraintCatalog;
import dev.sylvain.planning.solver.EligibleAnimateurMoveFilter;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * Everything the application answers <em>about</em> a plan without solving it
 * again: why an animateur holds a seat, what a swap would cost, which
 * repairs a broken seat accepts, who is available on a créneau, and the
 * échanges of the foire au planning (issue #165).
 *
 * <p>All of it works by re-analysing an already-solved planning through
 * {@link ConstraintDiagnosticService}, mutating a candidate assignment,
 * re-analysing, and putting the plan back as it was. Nothing here starts a
 * solve.</p>
 *
 * <p>Split out of {@link PlanningService}, which keeps the public entry points
 * as a façade. This class is still four responsibilities in a trench coat —
 * explanation, repair, échange, availability — and the audit (#392) asks for
 * them to be separated; that division is now an internal matter, with no
 * caller to touch.</p>
 */
public final class PlanningWhatIf {

    private final ConstraintDiagnosticService constraintDiagnosticService;
    private final ReferenceData referenceDataService;

    /** The persisted plan; {@code null} in the plain-Java harnesses that build {@link PlanningService} with {@code new}. */
    private final PlanningPersistenceService persistence;

    /**
     * {@code SolveRunner#prepareProblem}: the same preparation a solve runs
     * (ad hoc constraints, legal parameters, toggles, weights), so that a
     * what-if on a freshly loaded plan is comparable to a post-solve one.
     */
    private final Consumer<PlanningEvenement> preparation;

    /**
     * The moment the past is judged against (ADR 0044), read when a gesture
     * is asked: a seat of a timeslot already started is refused to every
     * manual write — the drag-and-drop, an échange, a repair — and to the
     * simulation that precedes it. {@code null} from the supplier is the
     * freeze switched off, and then nothing is refused.
     */
    private final Supplier<PastHorizon> horizon;

    PlanningWhatIf(
            ConstraintDiagnosticService constraintDiagnosticService,
            ReferenceData referenceDataService,
            PlanningPersistenceService persistence,
            Consumer<PlanningEvenement> preparation) {
        this(constraintDiagnosticService, referenceDataService, persistence, preparation, () -> null);
    }

    PlanningWhatIf(
            ConstraintDiagnosticService constraintDiagnosticService,
            ReferenceData referenceDataService,
            PlanningPersistenceService persistence,
            Consumer<PlanningEvenement> preparation,
            Supplier<PastHorizon> horizon) {
        this.constraintDiagnosticService = constraintDiagnosticService;
        this.referenceDataService = referenceDataService;
        this.persistence = persistence;
        this.preparation = preparation;
        this.horizon = horizon;
    }

    /**
     * « Le passé ne se modifie plus » (ADR 0044): refuses the gesture when
     * one of the seats it would rewrite belongs to a timeslot already
     * started. Read once per gesture, so the two seats of a swap are judged
     * against the same moment.
     */
    private void refuseIfPast(PosteAffectation... postes) {
        PastHorizon moment = horizon.get();
        for (PosteAffectation poste : postes) {
            if (poste != null) {
                FrozenPast.refuseIfPast(poste, moment);
            }
        }
    }

    /**
     * Per-assignment explainability ("Pourquoi lui ?"): every constraint match
     * of the already-solved {@code solved} planning whose justification facts
     * involve {@code posteId}, split into violated / not violated for that one
     * poste. "Respected" only means no violation was found for this poste, not
     * that the constraint is even applicable to it — the UI must present it as
     * such rather than as a positive endorsement.
     */
    public AffectationExplanation explainAffectation(PlanningEvenement solved, String posteId) {
        PosteAffectation poste = findPoste(solved, posteId);
        PlanningAnalysis analysis = constraintDiagnosticService.analyze(solved);
        String animateurId =
                poste.getAnimateur() == null ? null : poste.getAnimateur().getId();
        return new AffectationExplanation(
                posteId,
                animateurId,
                analysis.score(),
                impactsFor(analysis, poste, true),
                impactsFor(analysis, poste, false));
    }

    /**
     * The same explanation, on the <b>persisted</b> plan prepared as a solve
     * prepares it — what the Siège panel's « Pourquoi lui ? » and the MCP tool
     * {@code analyser_affectation} read. A plan read back from the database,
     * or posted by a screen, carries seats and no rules: explained bare, it
     * reproached the holder a constraint the operator switched off and weighed
     * the rest with the catalogue's defaults, not this edition's. Same care as
     * {@link #persistedSuggererReparations}, so the reasons « Pourquoi lui ? »
     * gives are the ones « Remplacer » and the write read.
     *
     * @throws BusinessError.Conflict when no solve has been persisted yet
     */
    public AffectationExplanation persistedExplainAffectation(String posteId) {
        PlanningEvenement persiste = persistence.loadPersistedPlanning();
        if (persiste == null
                || persiste.getPostes() == null
                || persiste.getPostes().isEmpty()) {
            throw new BusinessError.Conflict("Aucun planning persisté : lancez d'abord un calcul.");
        }
        preparation.accept(persiste);
        return explainAffectation(persiste, posteId);
    }

    /**
     * Simulates giving {@code posteId} to {@code animateurCandidatId} instead
     * of its current occupant, and reports the resulting score delta plus how
     * that poste's own violated constraints change. The candidate substitution
     * is applied to {@code solved} only for the duration of the second
     * {@code analyze} call and reverted immediately after (the caller's object
     * graph is a throwaway per-request payload, never shared/cached, so a
     * temporary in-place mutation is safe and avoids a full deep copy of a
     * planning that can hold thousands of postes).
     */
    public SwapSimulation simulateSwap(PlanningEvenement solved, String posteId, String animateurCandidatId) {
        PosteAffectation poste = findPoste(solved, posteId);
        Animateur candidat = findAnimateur(solved, animateurCandidatId);
        Animateur actuel = poste.getAnimateur();

        PlanningAnalysis avant = constraintDiagnosticService.analyze(solved);
        List<ContrainteImpact> violeesAvant = impactsFor(avant, poste, true);

        PlanningAnalysis apres;
        poste.setAnimateur(candidat);
        try {
            apres = constraintDiagnosticService.analyze(solved);
        } finally {
            poste.setAnimateur(actuel);
        }
        List<ContrainteImpact> violeesApres = impactsFor(apres, poste, true);

        HardMediumSoftScore scoreAvant = avant.score();
        HardMediumSoftScore scoreApres = apres.score();
        return new SwapSimulation(
                posteId,
                actuel == null ? null : actuel.getId(),
                animateurCandidatId,
                scoreAvant,
                scoreApres,
                scoreApres.subtract(scoreAvant),
                violeesAvant,
                violeesApres);
    }

    /**
     * How many candidates {@link #suggererReparations} simulates when the
     * caller names no plafond. Every candidate costs one full
     * {@link ConstraintDiagnosticService#analyze} over the whole planning, so
     * the endpoint's cost is linear in this number and in nothing else — the
     * eligible pool may well be the entire referential (~150 animateurs on the
     * reference scenario).
     */
    public static final int SUGGESTIONS_PLAFOND_DEFAUT = 20;

    /** Ceiling a caller may raise the plafond to, so no single request can pay 150 analyses. */
    public static final int SUGGESTIONS_PLAFOND_MAX = 100;

    /** {@link ConstraintCatalog.Niveau#HARD} as {@link ContrainteImpact} spells it. */
    private static final String DUR = ConstraintCatalog.Niveau.HARD.name();

    /**
     * Repair suggestions for one poste (issue #71): the loop that <b>looks for</b>
     * candidates, where {@link #simulateSwap} only scores the one it is handed.
     * Every eligible animateur is substituted in turn on {@code posteId},
     * candidates that would worsen the plan's hard score <b>or introduce a hard
     * violation on that very seat</b> are dropped, and what survives is returned
     * best impact first. Nothing is persisted — applying a suggestion is the
     * separate, explicit {@link #applyReparation}.
     *
     * <p><b>Bounded on purpose.</b> Only {@code plafond} eligible candidates
     * are simulated (see {@link #SUGGESTIONS_PLAFOND_DEFAUT}); the result
     * carries both counts so the caller can say "the 20 most promising of
     * 137" rather than pass a truncated list off as exhaustive. A caller that
     * found nobody among them asks again {@code depuis} where it stopped: the
     * eligible list is ranked the same way on every call, so the next batch
     * is the next candidates, never the same ones again.</p>
     *
     * @param plafondDemande {@code null} or non-positive falls back to the
     *                       default, anything above {@link #SUGGESTIONS_PLAFOND_MAX} is clamped
     * @param depuisDemande  the rank of the first eligible candidate to
     *                       simulate; {@code null} or negative means the first,
     *                       beyond the list means none
     */
    public SuggestionsReparation suggererReparations(
            PlanningEvenement solved, String posteId, Integer plafondDemande, Integer depuisDemande) {
        // A seat of a timeslot under way is looked at as the rest of it (ADR
        // 0066): split — or, empty, narrowed — here in the throwaway plan,
        // exactly as the write will, so the candidates are scored on what they
        // would hold. A seat already over has no candidate: nothing proposed
        // there could be applied (ADR 0044).
        PosteAffectation poste = seatAhead(solved, findPoste(solved, posteId), horizon.get(), null, new ArrayList<>());
        Animateur actuel = poste.getAnimateur();
        int plafond = effectiveCandidateCap(plafondDemande);

        PlanningAnalysis avant = constraintDiagnosticService.analyze(solved);
        HardMediumSoftScore scoreAvant = avant.score();
        List<ContrainteImpact> violeesAvant = impactsFor(avant, poste, true);
        Set<String> nomsAvant =
                violeesAvant.stream().map(ContrainteImpact::name).collect(Collectors.toSet());

        List<Animateur> eligibles = candidatsEligibles(solved, poste);
        int depuis = Math.min(depuisDemande == null ? 0 : Math.max(depuisDemande, 0), eligibles.size());
        List<Animateur> evalues = eligibles.subList(depuis, Math.min(depuis + plafond, eligibles.size()));

        BaselineState baseline = new BaselineState(scoreAvant, violeesAvant, nomsAvant);
        List<SuggestionReparation> suggestions = new ArrayList<>();
        for (Animateur candidat : evalues) {
            SuggestionReparation suggestion = suggestion(solved, poste, actuel, candidat, baseline);
            if (suggestion != null) {
                suggestions.add(suggestion);
            }
        }
        suggestions.sort(Comparator.comparing(
                        SuggestionReparation::delta,
                        Comparator.<HardMediumSoftScore>naturalOrder().reversed())
                .thenComparing(SuggestionReparation::animateurId, NaturalOrder.OF_IDS));
        return new SuggestionsReparation(
                posteId,
                actuel == null ? null : actuel.getId(),
                scoreAvant,
                violeesAvant,
                eligibles.size(),
                depuis,
                evalues.size(),
                plafond,
                List.copyOf(suggestions));
    }

    /** The first batch of {@link #suggererReparations(PlanningEvenement, String, Integer, Integer)}. */
    public SuggestionsReparation suggererReparations(PlanningEvenement solved, String posteId, Integer plafondDemande) {
        return suggererReparations(solved, posteId, plafondDemande, null);
    }

    /** The seat's state before any substitution, which every candidate is measured against. */
    private record BaselineState(HardMediumSoftScore score, List<ContrainteImpact> violees, Set<String> noms) {}

    /**
     * {@code candidat} simulated on {@code poste}, or {@code null} when it
     * worsens the plan's hard score or introduces a hard violation on the seat.
     */
    private SuggestionReparation suggestion(
            PlanningEvenement solved,
            PosteAffectation poste,
            Animateur actuel,
            Animateur candidat,
            BaselineState avant) {
        // Same throwaway in-place substitution as simulateSwap, reverted in
        // the finally: the planning is a per-request payload, never shared.
        PlanningAnalysis apres;
        poste.setAnimateur(candidat);
        try {
            apres = constraintDiagnosticService.analyze(solved);
        } finally {
            poste.setAnimateur(actuel);
        }
        HardMediumSoftScore scoreApres = apres.score();
        // The verdict is planning-wide, like simulateEchange's: moving this
        // seat can break a hard constraint on a poste it does not touch
        // (weekly hours, rest periods), which the poste's own matches would
        // never show.
        if (scoreApres.hardScore() < avant.score().hardScore()) {
            return null;
        }
        List<ContrainteImpact> violeesApres = impactsFor(apres, poste, true);
        Set<String> nomsApres =
                violeesApres.stream().map(ContrainteImpact::name).collect(Collectors.toSet());
        List<ContrainteImpact> introduites = violeesApres.stream()
                .filter(impact -> !avant.noms().contains(impact.name()))
                .toList();
        // The planning-wide test above is not enough on an empty seat: filling
        // it settles one hard point (posteDoitEtrePourvu) and can spend it on
        // another, leaving the global hard score flat while the candidate
        // plainly breaks a rule on this very poste — an animateur forced
        // unavailable on that timeslot being the case issue #297 walks into.
        // The invariant SuggestionReparation states is therefore enforced
        // here, not merely hoped for: a suggestion never introduces a hard
        // violation on the seat it repairs.
        if (introduites.stream().anyMatch(impact -> DUR.equals(impact.niveau()))) {
            return null;
        }
        return new SuggestionReparation(
                candidat.getId(),
                scoreApres,
                scoreApres.subtract(avant.score()),
                avant.violees().stream()
                        .filter(impact -> !nomsApres.contains(impact.name()))
                        .toList(),
                introduites);
    }

    private static int effectiveCandidateCap(Integer demande) {
        if (demande == null || demande <= 0) {
            return SUGGESTIONS_PLAFOND_DEFAUT;
        }
        return Math.min(demande, SUGGESTIONS_PLAFOND_MAX);
    }

    /**
     * Who may be simulated on {@code poste}, most promising first: every
     * animateur but its current occupant, keeping only those
     * {@link EligibleAnimateurMoveFilter#isEligible} accepts — reusing the
     * solver's own notion of a viable candidate rather than restating it, so
     * the two can never drift apart.
     *
     * <p>The order matters because the caller truncates, and on the day a
     * first batch with nobody viable in it helps no one. Ranked by what
     * makes a candidate likely to pass the simulation:</p>
     * <ol>
     * <li>free at that moment — handing them the seat cannot create the
     *     overlap that anyone already busy then would;</li>
     * <li>no seat at all on that day — the rest, opening-span and daily-hours
     *     rules then have nothing of theirs to break;</li>
     * <li>fewer minutes worked over the whole plan — the furthest from every
     *     weekly cap, and the fairest to ask;</li>
     * <li>natural id order, so the same call twice returns the same list.</li>
     * </ol>
     *
     * <p>One pass over the seats, whatever the size of the roster.</p>
     */
    static List<Animateur> candidatsEligibles(PlanningEvenement solved, PosteAffectation poste) {
        String actuelId =
                poste.getAnimateur() == null ? null : poste.getAnimateur().getId();
        LocalDateTime[] fenetre = SeatSplit.window(poste);
        LocalDate jour = poste.getCreneau() == null ? null : poste.getCreneau().getDate();
        Set<String> occupes = new HashSet<>();
        Set<String> deServiceCeJour = new HashSet<>();
        Map<String, Integer> minutes = new HashMap<>();
        for (PosteAffectation autre : solved.getPostes()) {
            if (autre == poste || autre.getAnimateur() == null) {
                continue;
            }
            String id = autre.getAnimateur().getId();
            minutes.merge(id, autre.getDureeEffectiveMinutes(), Integer::sum);
            if (jour != null
                    && autre.getCreneau() != null
                    && jour.equals(autre.getCreneau().getDate())) {
                deServiceCeJour.add(id);
            }
            LocalDateTime[] autreFenetre = fenetre == null ? null : SeatSplit.window(autre);
            if (autreFenetre != null && autreFenetre[0].isBefore(fenetre[1]) && autreFenetre[1].isAfter(fenetre[0])) {
                occupes.add(id);
            }
        }
        return solved.getAnimateurs().stream()
                .filter(animateur -> !animateur.getId().equals(actuelId))
                .filter(animateur ->
                        EligibleAnimateurMoveFilter.isEligible(poste, animateur, solved.parametresLegaux()))
                .sorted(Comparator.comparing((Animateur animateur) -> occupes.contains(animateur.getId()))
                        .thenComparing(animateur -> deServiceCeJour.contains(animateur.getId()))
                        .thenComparingInt(animateur -> minutes.getOrDefault(animateur.getId(), 0))
                        .thenComparing(Animateur::getId, NaturalOrder.OF_IDS))
                .toList();
    }

    /**
     * Ids of the animateurs already holding a seat whose effective window
     * overlaps {@code poste}'s — the very overlap {@code pasDeChevauchementHoraire}
     * penalises, compared on the calendar (a window crossing midnight ends the
     * next day, the remainder of an overnight seat split after midnight lies on
     * the next day).
     *
     * <p>Only used to <em>rank</em> candidates: being busy is not an exclusion,
     * since a busy candidate may still be the least bad repair and the
     * simulation is what decides.</p>
     */
    private static Set<String> animateursOccupesPendant(PlanningEvenement solved, PosteAffectation poste) {
        LocalDateTime[] fenetre = SeatSplit.window(poste);
        if (fenetre == null) {
            return Set.of();
        }
        Set<String> occupes = new HashSet<>();
        for (PosteAffectation autre : solved.getPostes()) {
            if (autre == poste || autre.getAnimateur() == null) {
                continue;
            }
            LocalDateTime[] autreFenetre = SeatSplit.window(autre);
            if (autreFenetre != null && autreFenetre[0].isBefore(fenetre[1]) && autreFenetre[1].isAfter(fenetre[0])) {
                occupes.add(autre.getAnimateur().getId());
            }
        }
        return occupes;
    }

    /**
     * The « banc de touche » of one créneau (issue #303): everyone <b>not</b>
     * on duty then, and — seat by seat — why they could not be.
     *
     * <p><b>Read-only, and derived, not restated.</b> Every reason returned is
     * the name of a constraint {@code PlanningConstraintProvider} actually
     * enforces, obtained one of the two ways this application already has of
     * asking the rules rather than repeating them:</p>
     * <ol>
     * <li>{@link EligibleAnimateurMoveFilter#motifs} for what the (poste,
     *     animateur) pair alone decides — the very predicate the solver's move
     *     filters and {@code candidatsEligibles} use, so an animateur this
     *     screen refuses is one the repair assistant never proposes;</li>
     * <li>{@link ConstraintDiagnosticService#hypotheses} for everything that
     *     depends on the rest of the plan (daily and weekly caps, rest,
     *     breaks, overlaps, adult supervision, appreciation): the seat is
     *     handed to each candidate in turn and the constraints are asked what
     *     changed. Nothing here knows what a cap is worth.</li>
     * </ol>
     *
     * <p><b>Both readings are measured against the seat being empty</b>, which
     * is what keeps them honest: against the current occupant, a candidate
     * breaking the very rule that occupant already breaks leaves the
     * per-constraint totals flat and comes back with nothing against them. See
     * {@link ConstraintDiagnosticService#hypotheses}.</p>
     *
     * <p>{@code AnimateurAvailability.disponible} is <b>stricter</b> than
     * {@link #suggererReparations}, and {@code CreneauAvailabilityCoherenceTest}
     * proves the implication that follows: anyone this screen shows as
     * available is a candidate the repair assistant proposes for the same seat.
     * See {@link AnimateurAvailability} for why the converse is deliberately
     * not claimed.</p>
     *
     * <p>All applicable reasons are listed, not the first one found: three
     * reasons and one reason are different situations for whoever has to fill
     * the seat, and only the full list says whether lifting one obstacle would
     * be enough.</p>
     *
     * @param standId optional — narrows which seat of the créneau is probed
     * @param posteId optional — names that seat outright; wins over {@code standId}
     */
    public CreneauAvailability creneauAvailability(
            PlanningEvenement solved, Long creneauId, String standId, String posteId) {
        List<CreneauSiege> creneauxAvecSieges = staffedCreneaux(solved);
        // No créneau asked for: answer on the first one that has something to
        // show, rather than making the screen guess an id it cannot know before
        // its first call. A screen that only ever offers staffed créneaux has
        // no way to pick a valid default on its own.
        Long cibleId = creneauId != null
                ? creneauId
                : creneauxAvecSieges.stream().map(CreneauSiege::id).findFirst().orElse(null);
        if (cibleId == null) {
            return new CreneauAvailability(
                    null, SeatStatus.NO_PLAN, null, null, null, false, 0, 0, creneauxAvecSieges, List.of());
        }
        List<PosteAffectation> postesDuCreneau = solved.getPostes().stream()
                .filter(poste -> poste.getCreneau() != null
                        && Objects.equals(poste.getCreneau().getId(), cibleId))
                .toList();
        PosteAffectation cible = targetSeat(solved, postesDuCreneau, cibleId, standId, posteId);
        if (cible == null) {
            return new CreneauAvailability(
                    cibleId,
                    solved.getPostes().isEmpty() ? SeatStatus.NO_PLAN : SeatStatus.NO_SEAT,
                    null,
                    null,
                    null,
                    false,
                    0,
                    0,
                    creneauxAvecSieges,
                    List.of());
        }

        Set<String> deja = postesDuCreneau.stream()
                .map(PosteAffectation::getAnimateur)
                .filter(Objects::nonNull)
                .map(Animateur::getId)
                .collect(Collectors.toSet());
        List<Animateur> banc = solved.getAnimateurs().stream()
                .filter(animateur -> !deja.contains(animateur.getId()))
                .sorted(Comparator.comparing(Animateur::getId, NaturalOrder.OF_IDS))
                .toList();

        // The occupant is probed alongside the bench, and for one reason: the
        // hypotheses are measured against the seat being EMPTY (the only
        // baseline a candidate cannot hide behind — see
        // ConstraintDiagnosticService#hypotheses), while « what would this cost
        // compared to today » is measured against the plan as it stands. Asking
        // what the occupant himself costs on his own seat is exactly that
        // reference, at the price of one more candidate.
        Animateur titulaire = cible.getAnimateur();
        List<Animateur> sondes = titulaire == null
                ? banc
                : Stream.concat(Stream.of(titulaire), banc.stream()).toList();
        Map<String, AffectationHypothesis> hypotheses =
                constraintDiagnosticService.hypotheses(solved, cible, sondes).stream()
                        .collect(Collectors.toMap(AffectationHypothesis::animateurId, Function.identity()));
        HardMediumSoftScore reference = titulaire == null || hypotheses.get(titulaire.getId()) == null
                ? HardMediumSoftScore.ZERO
                : hypotheses.get(titulaire.getId()).delta();

        // Available first: this screen is opened to find someone, and the
        // people who can take the seat without breaking anything are the
        // answer — the refusals are the explanation of why the list is short.
        List<AnimateurAvailability> lignes = banc.stream()
                .map(animateur -> availability(solved, cible, animateur, hypotheses.get(animateur.getId()), reference))
                .sorted(Comparator.comparing(AnimateurAvailability::disponible, Comparator.reverseOrder())
                        .thenComparing(AnimateurAvailability::degradeLePlan)
                        .thenComparing(AnimateurAvailability::animateurId, NaturalOrder.OF_IDS))
                .toList();
        int disponibles =
                (int) lignes.stream().filter(AnimateurAvailability::disponible).count();
        return new CreneauAvailability(
                cibleId,
                SeatStatus.EVALUATED,
                cible.getId(),
                cible.getStand() == null ? null : cible.getStand().getId(),
                cible.getAnimateur() == null ? null : cible.getAnimateur().getId(),
                FrozenPast.isPast(cible, horizon.get()),
                lignes.size(),
                disponibles,
                creneauxAvecSieges,
                List.copyOf(lignes));
    }

    /**
     * One animateur of the bench on {@code cible}: every reason that keeps
     * them off it — the move filter's and the hypothesis's — and what seating
     * them would cost against {@code reference}, the occupant's own cost.
     */
    private static AnimateurAvailability availability(
            PlanningEvenement solved,
            PosteAffectation cible,
            Animateur animateur,
            AffectationHypothesis hypothese,
            HardMediumSoftScore reference) {
        Set<String> contraintes =
                EligibleAnimateurMoveFilter.motifs(cible, animateur, solved.parametresLegaux()).stream()
                        .map(EligibleAnimateurMoveFilter.Motif::contrainte)
                        .collect(Collectors.toCollection(LinkedHashSet::new));
        if (hypothese != null) {
            contraintes.addAll(hypothese.contraintesAggravees());
        }
        List<MotifExclusion> motifs =
                contraintes.stream().map(PlanningWhatIf::motifExclusion).toList();
        boolean disponible = motifs.stream().noneMatch(PlanningWhatIf::isHardRule);
        HardMediumSoftScore delta = hypothese == null ? null : hypothese.delta().subtract(reference);
        boolean degradeLePlan = delta != null && delta.hardScore() < 0;
        return new AnimateurAvailability(animateur.getId(), disponible, degradeLePlan, delta, motifs);
    }

    /**
     * Same, on the last persisted plan — what the screen calls, with no payload
     * of its own. Prepared like a solve would prepare it (ad hoc constraints,
     * legal parameters, toggles, weights) so the hypotheses are scored against
     * the rules currently in force, not against defaults.
     *
     * <p>This is the <b>only</b> place that can tell an unknown créneau from a
     * créneau carrying no seat, because only here is the referential in reach:
     * the persisted plan holds seats, so a créneau nobody was scheduled on
     * simply does not appear in it. Getting that distinction wrong is what made
     * the screen open on « Créneau inconnu » for a perfectly real créneau on
     * which no stand happened to be open.</p>
     *
     * @throws BusinessError.NotFound when the créneau exists in no edition data
     *         at all — the one case that really is a bad request
     */
    public CreneauAvailability persistedCreneauAvailability(Long creneauId, String standId, String posteId) {
        if (creneauId != null
                && referenceDataService.listCreneaux().stream()
                        .noneMatch(creneau -> Objects.equals(creneau.getId(), creneauId))) {
            throw new BusinessError.NotFound("Créneau inconnu: " + creneauId);
        }
        PlanningEvenement persiste = persistence.loadPersistedPlanning();
        preparation.accept(persiste);
        return creneauAvailability(persiste, creneauId, standId, posteId);
    }

    /**
     * The seat the hypotheses are evaluated on: the one named, else the first
     * unfilled seat of the créneau (of {@code standId} when given), else its
     * first seat — probing an occupied seat is the « qui pourrait le
     * remplacer ? » question, which is exactly what
     * {@link #suggererReparations} answers on the same poste.
     *
     * <p>{@code null} when the plan holds no seat to probe: on this créneau at
     * all, or on the stand asked for. That is <b>an answer, not a refusal</b> —
     * a créneau on which no stand is open, or one added after the last solve,
     * legitimately carries none, and this screen exists precisely to say so.
     * Only a caller-supplied {@code posteId} can still be wrong enough to be
     * refused, and it is not something a user types.</p>
     *
     * <p>Ordered by id so the same request twice probes the same seat.</p>
     */
    private static PosteAffectation targetSeat(
            PlanningEvenement solved,
            List<PosteAffectation> postesDuCreneau,
            long creneauId,
            String standId,
            String posteId) {
        if (posteId != null && !posteId.isBlank()) {
            PosteAffectation poste = findPoste(solved, posteId);
            if (poste.getCreneau() == null || !Objects.equals(poste.getCreneau().getId(), creneauId)) {
                throw new BusinessError.Invalid(
                        "Le siège " + posteId + " n'appartient pas au créneau " + creneauId + ".");
            }
            return poste;
        }
        List<PosteAffectation> candidats = standId == null || standId.isBlank()
                ? postesDuCreneau
                : postesDuCreneau.stream()
                        .filter(poste -> poste.getStand() != null
                                && standId.equals(poste.getStand().getId()))
                        .toList();
        Comparator<PosteAffectation> byId = Comparator.comparing(PosteAffectation::getId, NaturalOrder.OF_IDS);
        return candidats.stream()
                .filter(poste -> poste.getAnimateur() == null)
                .min(byId)
                .or(() -> candidats.stream().min(byId))
                .orElse(null);
    }

    /**
     * The créneaux the saved plan holds at least one seat on, described rather
     * than merely named — they are what the screen's selector is built from.
     *
     * <p>Sending descriptors, and only these, is the point: the référentiel
     * holds every créneau of the edition (354 vacations on the reference
     * scenario), the plan covers a fraction of them, and a créneau nothing is
     * scheduled on has nothing to show. The screen used to pull the whole
     * référentiel and offer all of it, which is how a user landed on a créneau
     * the answer could only be empty for.</p>
     *
     * <p>Ordered as a day is read — date, then start time, then id — so the
     * selector needs no ordering rule of its own.</p>
     */
    private static List<CreneauSiege> staffedCreneaux(PlanningEvenement solved) {
        Map<Long, Creneau> parId = new LinkedHashMap<>();
        for (PosteAffectation poste : solved.getPostes()) {
            Creneau creneau = poste.getCreneau();
            if (creneau != null && creneau.getId() != null) {
                parId.putIfAbsent(creneau.getId(), creneau);
            }
        }
        return parId.values().stream()
                .sorted(Comparator.comparing(Creneau::getDate, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(Creneau::getHeureDebut, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(Creneau::getId))
                .map(creneau -> new CreneauSiege(
                        creneau.getId(),
                        creneau.getJour(),
                        creneau.getDate(),
                        creneau.getHeureDebut(),
                        creneau.getHeureFin()))
                .toList();
    }

    /** True for a reason the catalogue rates as a hard rule — the ones « disponible » may not hide. */
    private static boolean isHardRule(MotifExclusion motif) {
        return ConstraintCatalog.Niveau.HARD.name().equals(motif.niveau());
    }

    /** A constraint name dressed with the business wording {@link ConstraintCatalog} already holds for it. */
    private static MotifExclusion motifExclusion(String contrainte) {
        ConstraintCatalog.ConstraintDefinition definition = ConstraintCatalog.PAR_NOM.get(contrainte);
        return new MotifExclusion(
                contrainte,
                definition == null ? null : definition.niveau().name(),
                definition == null ? null : definition.categorie(),
                definition == null ? null : definition.description());
    }

    /**
     * The same search as {@link #suggererReparations}, on the <b>persisted</b>
     * plan rather than on one the caller uploads — and prepared exactly as
     * {@link #applyReparation} prepares it.
     *
     * <p>That symmetry is the whole point. A plan read back from the database
     * carries seats, not rules: no typologie quota, no disabled constraint, no
     * weight of this edition. Scored bare, the search offered candidates the
     * write then refused with a 400 — it proposed somebody over a typologie cap
     * and rejected them one click later. The two gestures now read the same
     * rules, so what the assistant lists is what the assistant can apply.</p>
     *
     * @throws BusinessError.Conflict when no solve has been persisted yet:
     *         there is no seat to repair, and « poste inconnu » would send the
     *         reader looking for an id that is not the problem
     */
    public SuggestionsReparation persistedSuggererReparations(
            String posteId, Integer plafondDemande, Integer depuisDemande) {
        PlanningEvenement persiste = persistence.loadPersistedPlanning();
        if (persiste == null
                || persiste.getPostes() == null
                || persiste.getPostes().isEmpty()) {
            throw new BusinessError.Conflict("Aucun planning persisté : lancez d'abord un calcul.");
        }
        preparation.accept(persiste);
        return suggererReparations(persiste, posteId, plafondDemande, depuisDemande);
    }

    /** One search at a time on the instance: a second asker is turned away, never queued (2 GB host). */
    private final Semaphore placementSearch = new Semaphore(1);

    /** Wall-clock budget of one placement search; what is left unevaluated is reported as truncated. */
    private static final long PLACEMENT_BUDGET_NANOS = Duration.ofSeconds(10).toNanos();

    /**
     * « Where could this person go? » (issue #791): the angle opposite to
     * {@link #suggererReparations}. Every empty seat the person may be handed
     * is scored by the very same simulation ({@link #suggestion}, one full
     * analyse each), so what is listed passes the hard rules and what is shown
     * as gain is what the seat's own panel will show. Nothing is persisted;
     * applying a line is the seat panel's existing gesture.
     *
     * <p>Bounded like the seat-side search: at most {@code plafondDemande}
     * seats are simulated (default {@link #SUGGESTIONS_PLAFOND_DEFAUT}, at most
     * {@link #SUGGESTIONS_PLAFOND_MAX}) and the work stops at a time budget. The
     * seats are taken in the order most likely to pass — free at that moment,
     * the lightest day first, then date — and the answer says how many were
     * eligible against how many were looked at. Seats already started, locked
     * (a frozen day included) or barred by a lock on the person are left out.</p>
     *
     * @throws BusinessError.NotFound  when the animateur is not in this edition
     * @throws BusinessError.Conflict  when another search is running
     */
    public PlacementSearch persistedPlacements(String animateurId, Integer plafondDemande) {
        if (referenceDataService.listAnimateurs().stream()
                .noneMatch(a -> a.getId().equals(animateurId))) {
            throw new BusinessError.NotFound("Animateur inconnu: " + animateurId);
        }
        int plafond = effectiveCandidateCap(plafondDemande);
        // The budget counts from the entry of the search: the plan load and the analysis before are part of it.
        long started = System.nanoTime();
        if (!placementSearch.tryAcquire()) {
            throw new BusinessError.Conflict(
                    "Une recherche de placement est déjà en cours, réessayez dans un instant.");
        }
        try {
            PlanningEvenement persiste = persistence.loadPersistedPlanning();
            if (persiste == null
                    || persiste.getPostes() == null
                    || persiste.getPostes().isEmpty()) {
                return PlacementSearch.empty(animateurId, plafond, PlacementSearch.NO_PLAN);
            }
            preparation.accept(persiste);
            return placements(persiste, animateurId, plafond, started, PLACEMENT_BUDGET_NANOS);
        } finally {
            placementSearch.release();
        }
    }

    public PlacementSearch placements(PlanningEvenement solved, String animateurId, int plafond) {
        return placements(solved, animateurId, plafond, System.nanoTime(), PLACEMENT_BUDGET_NANOS);
    }

    /** @param started the {@link System#nanoTime()} at which the search began, the load and the analysis included */
    PlacementSearch placements(
            PlanningEvenement solved, String animateurId, int plafond, long started, long budgetNanos) {
        Animateur person = solved.getAnimateurs().stream()
                .filter(a -> a.getId().equals(animateurId))
                .findFirst()
                .orElseThrow(() -> new BusinessError.NotFound("Animateur inconnu: " + animateurId));
        Set<LocalDate> dates = solved.getPostes().stream()
                .map(poste ->
                        poste.getCreneau() == null ? null : poste.getCreneau().getDate())
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (!dates.isEmpty() && dates.stream().allMatch(person::isIndisponibleOn)) {
            return PlacementSearch.empty(animateurId, plafond, PlacementSearch.UNAVAILABLE);
        }
        PastHorizon moment = horizon.get();
        List<VerrouillagePlanning> locks = referenceDataService.listVerrouillages();
        List<PosteAffectation> mine = solved.getPostes().stream()
                .filter(poste -> poste.getAnimateur() != null
                        && animateurId.equals(poste.getAnimateur().getId()))
                .toList();
        List<PosteAffectation> empty = solved.getPostes().stream()
                .filter(poste -> poste.getAnimateur() == null && !FrozenPast.isPast(poste, moment))
                .toList();
        List<PosteAffectation> eligible = empty.stream()
                .filter(poste -> EligibleAnimateurMoveFilter.isEligible(poste, person, solved.parametresLegaux()))
                .filter(poste -> locks.stream().noneMatch(lock -> lock.couvre(poste)))
                .filter(poste -> !receiverLocked(locks, animateurId, poste))
                .sorted(placementOrder(mine))
                .toList();
        List<PosteAffectation> looked = eligible.subList(0, Math.min(plafond, eligible.size()));
        PlanningAnalysis avant = constraintDiagnosticService.analyze(solved);
        List<PlacementOption> options = new ArrayList<>();
        int evaluated = 0;
        for (PosteAffectation poste : looked) {
            if (evaluated > 0 && System.nanoTime() - started > budgetNanos) {
                break;
            }
            evaluated++;
            List<ContrainteImpact> violeesAvant = impactsFor(avant, poste, true);
            BaselineState baseline = new BaselineState(
                    avant.score(),
                    violeesAvant,
                    violeesAvant.stream().map(ContrainteImpact::name).collect(Collectors.toSet()));
            SuggestionReparation suggestion = suggestion(solved, poste, null, person, baseline);
            if (suggestion != null) {
                options.add(new PlacementOption(
                        poste.getId(),
                        poste.getStand() == null ? null : poste.getStand().getId(),
                        poste.getCreneau().getDate(),
                        poste.heureDebutEffectif(),
                        poste.heureFinEffectif(),
                        dayMinutes(mine, poste),
                        suggestion.scoreApres(),
                        suggestion.delta(),
                        suggestion.violationsResolues(),
                        suggestion.violationsIntroduites()));
            }
        }
        options.sort(Comparator.comparing(
                        PlacementOption::delta,
                        Comparator.<HardMediumSoftScore>naturalOrder().reversed())
                .thenComparingInt(PlacementOption::dayMinutes)
                .thenComparing(PlacementOption::date)
                .thenComparing(PlacementOption::heureDebut, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(PlacementOption::posteId, NaturalOrder.OF_IDS));
        String reason = options.isEmpty()
                ? (empty.isEmpty() ? PlacementSearch.NO_EMPTY_SEAT : PlacementSearch.NO_SEAT_FITS)
                : null;
        return new PlacementSearch(
                animateurId,
                avant.score(),
                empty.size(),
                eligible.size(),
                evaluated,
                plafond,
                evaluated < eligible.size(),
                reason,
                List.copyOf(options));
    }

    /** Free at that moment first, then the lightest day for the person, then the calendar. */
    private static Comparator<PosteAffectation> placementOrder(List<PosteAffectation> mine) {
        return Comparator.comparing((PosteAffectation poste) -> overlapsAny(mine, poste))
                .thenComparingInt(poste -> dayMinutes(mine, poste))
                .thenComparing(poste -> poste.getCreneau().getDate())
                .thenComparing(PosteAffectation::heureDebutEffectif, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(PosteAffectation::getId, NaturalOrder.OF_IDS);
    }

    private static boolean overlapsAny(List<PosteAffectation> mine, PosteAffectation poste) {
        LocalDateTime[] fenetre = SeatSplit.window(poste);
        if (fenetre == null) {
            return false;
        }
        return mine.stream()
                .map(SeatSplit::window)
                .anyMatch(autre -> autre != null && autre[0].isBefore(fenetre[1]) && autre[1].isAfter(fenetre[0]));
    }

    /** Minutes the person already works on the date of {@code poste}. */
    private static int dayMinutes(List<PosteAffectation> mine, PosteAffectation poste) {
        LocalDate date = poste.getCreneau().getDate();
        return mine.stream()
                .filter(autre -> autre.getCreneau() != null
                        && date.equals(autre.getCreneau().getDate()))
                .mapToInt(PosteAffectation::getDureeEffectiveMinutes)
                .sum();
    }

    private static boolean receiverLocked(
            List<VerrouillagePlanning> locks, String animateurId, PosteAffectation poste) {
        try {
            refuseIfReceiverLocked(locks, animateurId, poste);
            return false;
        } catch (BusinessError.Invalid locked) {
            return true;
        }
    }

    /**
     * Applies one repair suggestion to the <b>persisted</b> plan (issue #71):
     * the seat changes hands and nothing else does, which is exactly the plan
     * {@link #suggererReparations} scored. A single surgical {@code UPDATE},
     * no solve, no rewrite of the rest of the plan.
     *
     * <p>Refused on a locked seat (issue #87): a verrouillage is the operator
     * saying "this one does not move", and a one-click assistant that quietly
     * overrode it would undo a decision the next solve is then told to
     * restore.</p>
     *
     * @param animateurId {@code null} empties the seat
     */
    public List<PosteAffectation> applyReparation(String posteId, String animateurId) {
        return applyReparation(posteId, animateurId, null);
    }

    /**
     * The same write, with a precondition on who holds the seat: the Siège
     * panel frees or hands over the seat of the person it shows, and a plan
     * read earlier can name somebody who has left it since — an échange, a
     * jour-J repair, another tab. Checked on the read, then held by the
     * {@code UPDATE} itself, so nothing lands in between.
     *
     * @param animateurId      {@code null} empties the seat
     * @param expectedHolderId who the caller believes holds the seat;
     *                         {@code null} or blank means no precondition
     * @throws BusinessError.Conflict when somebody else holds it
     */
    public List<PosteAffectation> applyReparation(String posteId, String animateurId, String expectedHolderId) {
        PlanningEvenement persiste = persistence.loadPersistedPlanning();
        // Prepared like a solve prepares it (ad hoc rules, toggles, weights):
        // the hard verdict below has to be read on the rules this edition runs
        // under, not on the catalogue's defaults — the same care
        // {@code DeplacementService} takes before scoring a drag-and-drop.
        preparation.accept(persiste);
        return writeSeating(
                        persiste,
                        List.of(posteId),
                        animateurId,
                        expectedHolderId == null || expectedHolderId.isBlank()
                                ? null
                                : SeatPrecondition.heldBy(expectedHolderId),
                        false)
                .sieges();
    }

    /**
     * The same write as {@link #applyReparation}, over several seats and over a
     * plan the caller already holds.
     *
     * <p>Reading the plan is what costs here — 1 800 seats resolved against the
     * whole referential — and {@code applyReparation} pays it per call. Freeing
     * the five seats of somebody absent for the rest of the day therefore paid
     * it five times, on the one screen (issue #297) whose reason to exist is
     * answering fast on a phone. Same checks, same single {@code UPDATE} per
     * seat, one read.</p>
     *
     * <p>Refused first of all while a solve holds the edition
     * ({@code SolverJobService.refuseIfSolving}): its landing would undo the
     * repair.</p>
     *
     * <p>Every seat is validated <b>before</b> the first write, so a lock on the
     * third one does not leave the first two reassigned. A seat of a timeslot
     * already started is refused the same way (ADR 0044): the past is not
     * repaired by hand either.</p>
     *
     * <p>And, when somebody is being seated, the gesture is <b>scored first</b>
     * — see {@link #refuseIfBreaksHardRules}. The screen this write serves
     * never offers a candidate breaking a hard rule, so the check costs it
     * nothing; {@code modifier_affectation} over MCP and
     * {@code POST /api/postes/{id}/affectation} accept any animateur, and used
     * to seat a minor on a night slot without a word. The plan handed here must
     * therefore be one a solve would recognise — {@code preparation}
     * applied — whenever {@code animateurId} names somebody.</p>
     *
     * @param animateurId {@code null} empties the seats, which no hard rule can
     *                    refuse: the seat costs its {@code posteDoitEtrePourvu}
     *                    point either way, and freeing somebody who has just
     *                    called in sick is the one gesture that must never be
     *                    blocked by the plan it is repairing
     */
    public List<PosteAffectation> applyReparations(
            PlanningEvenement persiste, List<String> posteIds, String animateurId) {
        return writeSeating(persiste, posteIds, animateurId, null, false).sieges();
    }

    /**
     * Seats somebody on a seat nobody holds (« Placer », from the Siège panel
     * of the Journée): the write {@code modifier_affectation} and the repair
     * assistant already make, under the same checks — a solve in progress, a
     * started timeslot, a lock, a hard rule the seating would break — and
     * answered in the terms of a move, scores before and after included, so the
     * caller can say what the placement cost on the medium and soft levels.
     *
     * <p>The seat must still be free: the panel shows a plan loaded earlier,
     * and without this a placement on a seat somebody filled in the meantime
     * would silently unseat them — the reason a move carries its
     * {@code occupant} precondition. Checked on the plan, then held by the
     * {@code UPDATE} itself ({@code animateur_id IS NULL}), which is what
     * closes the window between the read and the write. And the person must
     * not be under a lock forbidding them a new seat there, as for a move —
     * see {@link #refuseIfReceiverLocked}.</p>
     *
     * @param persiste the persisted plan, {@code preparation} applied
     */
    public DeplacementSimulation placeOnFreeSeat(PlanningEvenement persiste, String posteId, String animateurId) {
        findPoste(persiste, posteId);
        if (animateurId == null || animateurId.isBlank()) {
            throw new BusinessError.Invalid("Indiquez la personne à placer sur ce siège.");
        }
        SeatingScores scores = writeSeating(persiste, List.of(posteId), animateurId, SeatPrecondition.FREE, true);
        return new DeplacementSimulation(
                scores.sieges().getFirst().getId(),
                null,
                null,
                animateurId,
                scores.avant(),
                scores.apres(),
                scores.apres().subtract(scores.avant()),
                false,
                List.of());
    }

    /**
     * Who a single-seat write expects to find on the seat: nobody for a
     * placement ({@link #FREE}), the person shown for a release or a
     * replacement. Checked on the plan read first, for a readable refusal
     * before anything is scored, then enforced by the {@code UPDATE}.
     */
    private record SeatPrecondition(String holderId) {
        static final SeatPrecondition FREE = new SeatPrecondition(null);

        static SeatPrecondition heldBy(String holderId) {
            return new SeatPrecondition(holderId);
        }

        BusinessError.Conflict refusal() {
            return new BusinessError.Conflict(
                    holderId == null
                            ? "Ce siège n'est plus libre : le planning a changé depuis l'ouverture "
                                    + "de cette vue. Actualisez-la avant d'y placer quelqu'un."
                            : "Ce siège n'est plus tenu par la personne affichée : le planning a "
                                    + "changé depuis l'ouverture de cette vue. Actualisez-la avant de le modifier.");
        }
    }

    /**
     * The checks and the write shared by {@link #applyReparations},
     * {@link #applyReparation} and {@link #placeOnFreeSeat}.
     *
     * @param precondition      who each seat must hold, {@code null} for none
     * @param receiverLocksApply whether a lock on the person receiving the
     *                          seat refuses it, as it refuses a move
     * @return the plan's score before and after the seating, or {@code null}
     *         when the seats are being emptied — nothing is scored then
     */
    private SeatingScores writeSeating(
            PlanningEvenement persiste,
            List<String> posteIds,
            String animateurId,
            SeatPrecondition precondition,
            boolean receiverLocksApply) {
        SeatingWrite ecriture = prepareSeating(persiste, posteIds, animateurId, precondition, receiverLocksApply);
        if (ecriture.scissions().isEmpty() && ecriture.narrowings().isEmpty()) {
            for (PosteAffectation poste : ecriture.scores().sieges()) {
                if (precondition == null) {
                    persistence.reaffecterPoste(poste.getId(), animateurId);
                } else if (!persistence.reassignSeatIfHeldBy(poste.getId(), animateurId, precondition.holderId())) {
                    throw precondition.refusal();
                }
            }
        } else {
            persistence.splitAndReassign(
                    ecriture.scissions(),
                    ecriture.narrowings(),
                    ecriture.animateurParPoste(),
                    ecriture.expectedHolders(),
                    ecriture.refusal());
        }
        return ecriture.scores();
    }

    /**
     * {@link #applyReparations} on the caller's transaction: the seats are
     * written with whatever else the caller writes on {@code connection}, and
     * rolled back with it. Same checks, all made before the first write.
     */
    public List<PosteAffectation> applyReparations(
            Connection connection, PlanningEvenement persiste, List<String> posteIds, String animateurId)
            throws SQLException {
        SeatingWrite ecriture = prepareSeating(persiste, posteIds, animateurId, null, false);
        persistence.splitAndReassign(
                connection,
                ecriture.scissions(),
                ecriture.narrowings(),
                ecriture.animateurParPoste(),
                ecriture.expectedHolders(),
                ecriture.refusal());
        return ecriture.scores().sieges();
    }

    /**
     * A seating checked, scored and split in memory, not written yet: the
     * splits and the narrowings to lay down, who each seat goes to —
     * continuations and narrowed seats under their new ids —,
     * the seats whose write is conditional and on whom, and what a failed
     * precondition answers.
     */
    private record SeatingWrite(
            SeatingScores scores,
            List<PlanningPersistenceService.Scission> scissions,
            List<PlanningPersistenceService.Narrowing> narrowings,
            Map<String, String> animateurParPoste,
            Map<String, String> expectedHolders,
            Supplier<? extends RuntimeException> refusal) {}

    /** Everything {@link #writeSeating} does but the write. */
    private SeatingWrite prepareSeating(
            PlanningEvenement persiste,
            List<String> posteIds,
            String animateurId,
            SeatPrecondition precondition,
            boolean receiverLocksApply) {
        // First of the pre-checks: a solve holding the edition would bring the
        // seats back on landing, so nothing is looked up, scored or written.
        if (persistence != null) {
            persistence.refuseIfSolving();
        }
        List<PosteAffectation> demandes =
                posteIds.stream().map(id -> findPoste(persiste, id)).toList();
        if (precondition != null) {
            refuseIfHolderMoved(demandes, precondition);
        }
        Animateur repreneur = animateurId == null ? null : findAnimateur(persiste, animateurId);
        refuseIfLocked(demandes, animateurId, receiverLocksApply);
        // Read once, so every seat of the gesture is judged against the same
        // minute. A seat over is refused; a held seat under way is split at
        // « now » and the write lands on its remainder, an empty one is
        // narrowed to « now » when somebody is seated on it (ADR 0066).
        PastHorizon moment = horizon.get();
        List<PersistenceSplit> scissions = new ArrayList<>();
        List<PlanningPersistenceService.Narrowing> narrowings = new ArrayList<>();
        List<PosteAffectation> postes = demandes.stream()
                .map(poste -> seatAhead(persiste, poste, moment, scissions, animateurId == null ? null : narrowings))
                .toList();
        SeatingScores scores = refuseIfBreaksHardRules(persiste, postes, repreneur);
        // The split and its write land in one transaction, each split or
        // narrowing holding the before-image it was decided on, each other seat
        // the gesture's precondition: a plan read earlier cannot split a seat
        // somebody else already split, nor overwrite a holder that moved.
        Map<String, String> ecritures = new LinkedHashMap<>();
        Map<String, String> titulairesAttendus = new LinkedHashMap<>();
        Set<String> suites = new HashSet<>();
        scissions.forEach(scission -> suites.add(scission.suite().getId()));
        narrowings.forEach(narrowing -> suites.add(narrowing.newId()));
        for (PosteAffectation poste : postes) {
            ecritures.put(poste.getId(), animateurId);
            if (precondition != null && !suites.contains(poste.getId())) {
                titulairesAttendus.put(poste.getId(), precondition.holderId());
            }
        }
        return new SeatingWrite(
                new SeatingScores(
                        scores == null ? null : scores.avant(), scores == null ? null : scores.apres(), postes),
                scissions.stream()
                        .map(scission -> new PlanningPersistenceService.Scission(
                                scission.origine(),
                                scission.at(),
                                scission.suite(),
                                scission.finAvant(),
                                scission.titulaireAvant()))
                        .toList(),
                narrowings,
                ecritures,
                titulairesAttendus,
                precondition == null ? PlanningWhatIf::staleSplitRefusal : precondition::refusal);
    }

    /** Refuses the gesture when a seat no longer holds whom the view showed on it. */
    private static void refuseIfHolderMoved(List<PosteAffectation> demandes, SeatPrecondition precondition) {
        for (PosteAffectation poste : demandes) {
            String holder =
                    poste.getAnimateur() == null ? null : poste.getAnimateur().getId();
            if (!Objects.equals(holder, precondition.holderId())) {
                throw precondition.refusal();
            }
        }
    }

    /** Refuses a locked seat and, when {@code receiverLocksApply}, a seat the receiver's own locks forbid. */
    private void refuseIfLocked(List<PosteAffectation> demandes, String animateurId, boolean receiverLocksApply) {
        List<VerrouillagePlanning> verrouillages = referenceDataService.listVerrouillages();
        for (PosteAffectation poste : demandes) {
            if (verrouillages.stream().anyMatch(verrouillage -> verrouillage.couvre(poste))) {
                throw new BusinessError.Invalid(
                        "Ce siège est verrouillé : déverrouillez-le avant d'y appliquer une réparation.");
            }
            if (receiverLocksApply) {
                refuseIfReceiverLocked(verrouillages, animateurId, poste);
            }
        }
    }

    /**
     * What a split answers when the seat it was decided on has changed since
     * the plan was read — split by another gesture, or handed to somebody
     * else: writing it anyway would lay a second remainder over the first.
     */
    private static BusinessError.Conflict staleSplitRefusal() {
        return new BusinessError.Conflict(
                "Ce siège a changé depuis la lecture du planning : actualisez la vue " + "avant de le modifier.");
    }

    /**
     * A split decided by a gesture, written with it, and the seat as it was
     * read before the split — its own end ({@code null}: the timeslot's) and
     * its holder —, the precondition the write holds.
     */
    private record PersistenceSplit(
            String origine, LocalTime at, PosteAffectation suite, LocalTime finAvant, String titulaireAvant) {}

    /**
     * The seat a gesture really writes: {@code poste} itself when it is ahead,
     * or started this very minute; its remainder when it is held and its
     * timeslot is under way — split in {@code plan} at the current minute,
     * the continuation added to the plan and recorded in {@code scissions}
     * when the split is to be written; {@code poste} narrowed to the current
     * minute when it is empty and somebody is being seated on it, recorded in
     * {@code narrowings} ({@code null}: nobody is being seated, and an empty
     * seat is written as it is). A seat whose window is over is refused
     * (ADR 0044).
     *
     * <p>The seat returned is never marked past, whatever the preparation of
     * the plan said: it is the future part, and the score has to read what a
     * candidate would break on it.</p>
     */
    private static PosteAffectation seatAhead(
            PlanningEvenement plan,
            PosteAffectation poste,
            PastHorizon moment,
            List<PersistenceSplit> scissions,
            List<PlanningPersistenceService.Narrowing> narrowings) {
        if (moment == null || !FrozenPast.isPast(poste, moment)) {
            return poste;
        }
        if (SeatSplit.isOver(poste, moment)) {
            throw new BusinessError.Invalid(FrozenPast.PAST_SEAT_REFUSAL);
        }
        LocalTime at = SeatSplit.minute(moment);
        if (narrowings != null && SeatSplit.needsNarrowing(poste, moment)) {
            // Nobody held the minutes gone: they are dropped rather than kept
            // as an empty fragment, and the seat is written from « now ».
            String avant = poste.getId();
            LocalTime debutAvant = poste.getHeureDebutEffective();
            SeatSplit.narrow(poste, at);
            poste.setPasse(false);
            narrowings.add(new PlanningPersistenceService.Narrowing(avant, poste.getId(), at, debutAvant));
            return poste;
        }
        if (!SeatSplit.needsSplit(poste, moment)) {
            poste.setPasse(false);
            return poste;
        }
        // The before-image, read before the split cuts the seat short.
        LocalTime finAvant = poste.getHeureFinEffective();
        String titulaireAvant =
                poste.getAnimateur() == null ? null : poste.getAnimateur().getId();
        PosteAffectation suite = SeatSplit.split(poste, at);
        suite.setPasse(false);
        List<PosteAffectation> sieges = new ArrayList<>(plan.getPostes());
        sieges.add(suite);
        plan.setPostes(sieges);
        if (scissions != null) {
            scissions.add(new PersistenceSplit(poste.getId(), at, suite, finAvant, titulaireAvant));
        }
        return suite;
    }

    /**
     * A lock on the <b>person receiving</b> a seat is read on nothing when
     * they hold no seat on that timeslot — which is the rail gesture's and
     * « Placer »'s main case — so {@code couvre} cannot see it, and neither can
     * the score: the persisted plan carries no lock facts. Yet « the solver
     * may not give them an extra seat » is exactly what an ANIMATEUR_CRENEAU
     * lock says, and it is what an accepted échange posts to keep the freed
     * person free on that timeslot.
     */
    static void refuseIfReceiverLocked(
            List<VerrouillagePlanning> verrouillages, String receveur, PosteAffectation siege) {
        if (receveur == null) {
            return;
        }
        Long creneauId = siege.getCreneau() == null ? null : siege.getCreneau().getId();
        boolean verrouille = verrouillages.stream().anyMatch(verrouillage -> switch (verrouillage.getType()) {
            case ANIMATEUR_CRENEAU ->
                receveur.equals(verrouillage.getAnimateurId())
                        && creneauId != null
                        && creneauId.equals(verrouillage.getCreneauId());
            default -> false;
        });
        if (verrouille) {
            throw new BusinessError.Invalid("L'emploi du temps de cette personne est verrouillé : déverrouillez-le "
                    + "avant de lui donner ce siège.");
        }
    }

    /**
     * Scores the seating on the plan itself and refuses it when it would break
     * a hard rule, in the terms {@link #suggererReparations} already uses to
     * drop a candidate — and for the same two reasons, because one of them
     * alone lets the case through.
     *
     * <p>The plan-wide score catches what the seat cannot show: a weekly cap or
     * a rest period broken on a seat this write does not touch. The per-seat
     * check catches what the score hides: filling an empty seat settles one
     * hard point ({@code posteDoitEtrePourvu}) and can spend it on another, so
     * a minor seated on a night slot leaves the total flat while plainly
     * breaking a rule.</p>
     *
     * <p>Nothing to score when the seats are being emptied: see the caller.</p>
     *
     * @return the plan's score before and after, {@code null} when the seats
     *         are being emptied
     */
    private SeatingScores refuseIfBreaksHardRules(
            PlanningEvenement persiste, List<PosteAffectation> postes, Animateur repreneur) {
        if (repreneur == null) {
            return null;
        }
        PlanningAnalysis avant = constraintDiagnosticService.analyze(persiste);
        List<Animateur> occupants =
                postes.stream().map(PosteAffectation::getAnimateur).toList();
        PlanningAnalysis apres;
        postes.forEach(poste -> poste.setAnimateur(repreneur));
        try {
            apres = constraintDiagnosticService.analyze(persiste);
        } finally {
            for (int rang = 0; rang < postes.size(); rang++) {
                postes.get(rang).setAnimateur(occupants.get(rang));
            }
        }
        if (apres.score().hardScore() < avant.score().hardScore()) {
            throw new BusinessError.Invalid("Affectation refusée : elle casserait "
                    + describeHardViolations(extraHardViolations(avant, apres)));
        }
        for (PosteAffectation poste : postes) {
            Set<String> nomsAvant = impactsFor(avant, poste, true).stream()
                    .map(ContrainteImpact::name)
                    .collect(Collectors.toSet());
            List<ContrainteImpact> introduites = impactsFor(apres, poste, true).stream()
                    .filter(impact -> DUR.equals(impact.niveau()))
                    .filter(impact -> !nomsAvant.contains(impact.name()))
                    .toList();
            if (!introduites.isEmpty()) {
                throw new BusinessError.Invalid("Affectation refusée sur le siège " + poste.getId()
                        + " : elle casserait "
                        + introduites.stream()
                                .map(impact -> impact.description() == null ? impact.name() : impact.description())
                                .collect(Collectors.joining(" ; "))
                        + ".");
            }
        }
        return new SeatingScores(avant.score(), apres.score());
    }

    /**
     * The plan's score on either side of a seating the checks accepted —
     * {@code null} when seats are only emptied — and the seats actually
     * written: the remainders, for a seat that was split.
     */
    private record SeatingScores(HardMediumSoftScore avant, HardMediumSoftScore apres, List<PosteAffectation> sieges) {

        SeatingScores(HardMediumSoftScore avant, HardMediumSoftScore apres) {
            this(avant, apres, List.of());
        }
    }

    /**
     * The rules a refused gesture would break, as the sentence that names them.
     * Shared with {@link DeplacementService}: the drag-and-drop and the direct
     * write refuse for the same reason, and a reader who meets both should not
     * have to notice that the two wordings happen to match.
     */
    static String describeHardViolations(List<HardViolation> violations) {
        if (violations.isEmpty()) {
            return "une règle obligatoire du planning.";
        }
        return violations.stream()
                        .map(violation -> violation.description() + " (" + violation.matchesSupplementaires() + ")")
                        .collect(Collectors.joining(" ; "))
                + ".";
    }

    /**
     * Simulates a demande d'échange (issue #165) on an already-solved planning:
     * the demandeur's seat on ({@code creneauId}, {@code standId}) goes to
     * {@code cibleId}, and — when the target also works that créneau — their own
     * seat goes to the demandeur (échange croisé). Nothing is persisted; the
     * substitution lives only for the second {@code analyze} call, exactly like
     * {@link #simulateSwap}.
     *
     * <p>Unlike {@code simulateSwap}'s per-poste view, the verdict here is
     * planning-wide: a swap can break a hard constraint on a poste it does not
     * touch (weekly hours, rest periods…), so feasibility is judged on the
     * global hard score and the extra hard matches, not on the two seats
     * alone.</p>
     */
    public EchangeSimulation simulateEchange(
            PlanningEvenement solved, String demandeurId, String cibleId, long creneauId, String standId) {
        PosteAffectation posteDemandeur = solved.getPostes().stream()
                .filter(poste -> poste.getStand() != null
                        && standId.equals(poste.getStand().getId())
                        && poste.getCreneau() != null
                        && poste.getCreneau().getId() != null
                        && poste.getCreneau().getId() == creneauId
                        && poste.getAnimateur() != null
                        && demandeurId.equals(poste.getAnimateur().getId()))
                .findFirst()
                .orElseThrow(() -> new BusinessError.Invalid(
                        "Aucun siège de l'animateur " + demandeurId + " sur ce créneau et ce stand"));
        refuseIfPast(posteDemandeur);
        Animateur demandeur = posteDemandeur.getAnimateur();
        // Invalid and not NotFound, unlike the lookups of
        // explainAffectation/simulateSwap: there the id is the path of the
        // resource being asked for, so an unknown one means "no such thing
        // here" (404). Here it is a field of a submitted demande, so an
        // unknown one means "your form is wrong" (400) — the same answer as
        // the sibling check just above.
        Animateur target = solved.getAnimateurs().stream()
                .filter(animateur -> animateur.getId().equals(cibleId))
                .findFirst()
                .orElseThrow(() -> new BusinessError.Invalid("Animateur inconnu: " + cibleId));
        PosteAffectation posteCible = solved.getPostes().stream()
                .filter(poste -> poste != posteDemandeur
                        && poste.getCreneau() != null
                        && poste.getCreneau().getId() != null
                        && poste.getCreneau().getId() == creneauId
                        && poste.getAnimateur() != null
                        && cibleId.equals(poste.getAnimateur().getId()))
                .findFirst()
                .orElse(null);

        PlanningAnalysis avant = constraintDiagnosticService.analyze(solved);
        PlanningAnalysis apres;
        posteDemandeur.setAnimateur(target);
        if (posteCible != null) {
            posteCible.setAnimateur(demandeur);
        }
        try {
            apres = constraintDiagnosticService.analyze(solved);
        } finally {
            posteDemandeur.setAnimateur(demandeur);
            if (posteCible != null) {
                posteCible.setAnimateur(target);
            }
        }

        HardMediumSoftScore scoreAvant = avant.score();
        HardMediumSoftScore scoreApres = apres.score();
        return new EchangeSimulation(
                posteDemandeur.getId(),
                posteCible == null ? null : posteCible.getId(),
                posteCible != null,
                posteCible == null ? null : posteCible.getStand().getId(),
                scoreAvant,
                scoreApres,
                scoreApres.subtract(scoreAvant),
                scoreApres.hardScore() < scoreAvant.hardScore(),
                extraHardViolations(avant, apres));
    }

    /**
     * Simulates a seat changing hands by a gesture on a day view (issue #308),
     * on an already-solved planning, nothing persisted — the substitution lives
     * only for the second {@code analyze} call, like {@link #simulateSwap}.
     *
     * <p>One rule, three gestures. After the move, {@code posteSource} holds
     * {@code animateurCible} and {@code posteCible}, when there is one, holds
     * {@code animateurSource}:</p>
     * <ul>
     * <li>dropped on an <b>empty</b> seat: the animateur moves there and their
     * seat is left empty (the hole moves, the hard score does not);</li>
     * <li>dropped on a <b>held</b> seat: the two animateurs swap seats;</li>
     * <li>dropped on a <b>person</b> (the rail): that person takes the seat —
     * and when they already hold one on the same créneau, the two seats are
     * swapped rather than leaving them in two places at once.</li>
     * </ul>
     *
     * <p>The verdict is planning-wide, like {@link #simulateEchange}: moving a
     * seat can break a hard rule on a seat it does not touch (weekly hours,
     * rest), so feasibility is read on the global hard score and the extra
     * hard matches — never on the two seats alone.</p>
     *
     * @param posteCibleId    the seat dropped on, or {@code null} when a person was
     * @param animateurCibleId the person dropped on, ignored when a seat was given
     */
    private static boolean memePersonne(Animateur premier, Animateur second) {
        return premier != null && second != null && Objects.equals(premier.getId(), second.getId());
    }

    public DeplacementSimulation simulateDeplacement(
            PlanningEvenement solved, String posteSourceId, String posteCibleId, String animateurCibleId) {
        PosteAffectation source = findPoste(solved, posteSourceId);
        Animateur animateurSource = source.getAnimateur();
        if (animateurSource == null) {
            throw new BusinessError.Invalid("Le siège de départ est vide : rien à déplacer.");
        }
        PosteAffectation cible;
        Animateur animateurCible;
        if (posteCibleId != null) {
            cible = findPoste(solved, posteCibleId);
            if (cible == source) {
                throw new BusinessError.Invalid("Le siège d'arrivée est le siège de départ : rien à déplacer.");
            }
            animateurCible = cible.getAnimateur();
        } else {
            if (animateurCibleId == null) {
                throw new BusinessError.Invalid("Indiquez le siège ou la personne qui reçoit l'affectation.");
            }
            animateurCible = findAnimateur(solved, animateurCibleId);
            // By id, never by reference: a planning deserialised from a request
            // body carries one Animateur instance per poste, so == is false
            // even for the same person — the gesture would then be scored as
            // "nobody moves" while the write performs a swap.
            if (memePersonne(animateurCible, animateurSource)) {
                throw new BusinessError.Invalid("Cette personne tient déjà ce siège : rien à déplacer.");
            }
            // The receiver's own seat on that créneau, if any: two people
            // trading créneaux is a swap, not one of them in two places at once.
            cible = solved.getPostes().stream()
                    .filter(poste -> poste != source
                            && memePersonne(poste.getAnimateur(), animateurCible)
                            && poste.getCreneau() != null
                            && source.getCreneau() != null
                            && Objects.equals(
                                    poste.getCreneau().getId(),
                                    source.getCreneau().getId()))
                    .findFirst()
                    .orElse(null);
        }
        // Both ends of the gesture: a seat still ahead dropped on a past one
        // would rewrite the past just the same (ADR 0044).
        refuseIfPast(source, cible);

        PlanningAnalysis avant = constraintDiagnosticService.analyze(solved);
        PlanningAnalysis apres;
        source.setAnimateur(animateurCible);
        if (cible != null) {
            cible.setAnimateur(animateurSource);
        }
        try {
            apres = constraintDiagnosticService.analyze(solved);
        } finally {
            source.setAnimateur(animateurSource);
            if (cible != null) {
                cible.setAnimateur(animateurCible);
            }
        }
        HardMediumSoftScore scoreAvant = avant.score();
        HardMediumSoftScore scoreApres = apres.score();
        return new DeplacementSimulation(
                posteSourceId,
                cible == null ? null : cible.getId(),
                animateurSource.getId(),
                animateurCible == null ? null : animateurCible.getId(),
                scoreAvant,
                scoreApres,
                scoreApres.subtract(scoreAvant),
                scoreApres.hardScore() < scoreAvant.hardScore(),
                extraHardViolations(avant, apres));
    }

    /**
     * Directed variant of {@link #simulateEchange}: the demandeur's seat on
     * (créneau, stand) goes to the target, and the CIBLE'S seat on
     * (créneau target, stand target) goes to the demandeur — two different
     * créneaux, "I give you my Monday, I take your Tuesday". Both seats must
     * exist; feasibility is judged planning-wide like the plain variant.
     */
    public EchangeSimulation simulateDirectedEchange(
            PlanningEvenement solved,
            String demandeurId,
            String cibleId,
            long creneauId,
            String standId,
            long creneauCibleId,
            String standCibleId) {
        PosteAffectation posteDemandeur = posteOf(solved, demandeurId, creneauId, standId);
        PosteAffectation posteCible = posteOf(solved, cibleId, creneauCibleId, standCibleId);
        refuseIfPast(posteDemandeur, posteCible);
        Animateur demandeur = posteDemandeur.getAnimateur();
        Animateur target = posteCible.getAnimateur();

        PlanningAnalysis avant = constraintDiagnosticService.analyze(solved);
        PlanningAnalysis apres;
        posteDemandeur.setAnimateur(target);
        posteCible.setAnimateur(demandeur);
        try {
            apres = constraintDiagnosticService.analyze(solved);
        } finally {
            posteDemandeur.setAnimateur(demandeur);
            posteCible.setAnimateur(target);
        }

        HardMediumSoftScore scoreAvant = avant.score();
        HardMediumSoftScore scoreApres = apres.score();
        return new EchangeSimulation(
                posteDemandeur.getId(),
                posteCible.getId(),
                true,
                posteCible.getStand().getId(),
                scoreAvant,
                scoreApres,
                scoreApres.subtract(scoreAvant),
                scoreApres.hardScore() < scoreAvant.hardScore(),
                extraHardViolations(avant, apres));
    }

    /**
     * What an animateur could really do with a créneau they do not want (the
     * espace's « qui peut me remplacer ? »): the same search as
     * {@link #suggererReparations}, but for an <b>échange</b> — the demandeur
     * names only their own seat, and each way out is tried in turn, scored
     * exactly as {@link #simulateEchange} would score the one they had named
     * themselves.
     *
     * <p>Three ways out, because an échange is not only « quelqu'un prend ma
     * place » (see {@link NatureEchange}): being freed outright, trading seats
     * on that same créneau, or trading it against a colleague's seat on
     * <b>another day</b>. All three are enumerated and all three are scored
     * the same way, so the answer never silently omits a family.</p>
     *
     * <p>Options that would worsen the plan's hard score are dropped, so what
     * comes back is viable in the current planning, not merely plausible. The
     * verdict is planning-wide for the same reason as everywhere else here:
     * moving these seats can break a rule on a poste they do not touch (weekly
     * hours, rest), which the seats' own matches would never show.</p>
     *
     * <p>Nothing is persisted and no demande is created: the animateur still
     * picks one and submits, and the colleague still has to agree.</p>
     *
     * <p><b>Bounded like the repair assistant</b>, and for the same reason —
     * one full analyse per option. The three families are evaluated
     * <b>round-robin</b> rather than one after the other: a roster of 150 free
     * colleagues would otherwise spend the whole plafond on « on vous libère »
     * and never once ask whether a Tuesday could be traded for a Monday. The
     * result carries both counts so the caller can say « les 20 pistes les plus
     * prometteuses sur 400 » instead of passing a truncated list off as the
     * whole truth.</p>
     */
    public SuggestionsEchange suggererEchanges(
            PlanningEvenement solved, String demandeurId, long creneauId, String standId, Integer plafondDemande) {
        PosteAffectation posteDemandeur = posteOf(solved, demandeurId, creneauId, standId);
        Animateur demandeur = posteDemandeur.getAnimateur();
        int plafond = effectiveCandidateCap(plafondDemande);

        PlanningAnalysis avant = constraintDiagnosticService.analyze(solved);
        HardMediumSoftScore scoreAvant = avant.score();

        List<OptionEchange> eligibles = optionsEchange(solved, posteDemandeur);
        List<OptionEchange> evaluees = eligibles.size() > plafond ? eligibles.subList(0, plafond) : eligibles;

        List<SuggestionEchange> suggestions = new ArrayList<>();
        for (OptionEchange option : evaluees) {
            PosteAffectation siege = option.siege();
            // Same throwaway in-place substitution as simulateEchange, reverted
            // in the finally: the planning is a per-request payload.
            PlanningAnalysis apres;
            posteDemandeur.setAnimateur(option.animateur());
            if (siege != null) {
                siege.setAnimateur(demandeur);
            }
            try {
                apres = constraintDiagnosticService.analyze(solved);
            } finally {
                posteDemandeur.setAnimateur(demandeur);
                if (siege != null) {
                    siege.setAnimateur(option.animateur());
                }
            }
            HardMediumSoftScore scoreApres = apres.score();
            if (scoreApres.hardScore() < scoreAvant.hardScore()) {
                continue;
            }
            suggestions.add(new SuggestionEchange(
                    option.animateur().getId(),
                    option.nature(),
                    option.nature() == NatureEchange.DIRIGE ? siege.getCreneau().getId() : null,
                    siege == null ? null : siege.getStand().getId(),
                    scoreApres,
                    scoreApres.subtract(scoreAvant)));
        }
        // Grouped by family, which is how the espace lists them, then best
        // impact on the plan first and a stable id order to break ties.
        suggestions.sort(Comparator.comparing(SuggestionEchange::nature)
                .thenComparing(
                        SuggestionEchange::delta,
                        Comparator.<HardMediumSoftScore>naturalOrder().reversed())
                .thenComparing(SuggestionEchange::animateurId, NaturalOrder.OF_IDS));
        return new SuggestionsEchange(
                creneauId, standId, scoreAvant, eligibles.size(), evaluees.size(), plafond, List.copyOf(suggestions));
    }

    /**
     * One way out of a créneau, before it is scored: who takes it, and which
     * seat — if any — comes back in return.
     *
     * @param siege {@code null} for {@link NatureEchange#LIBERE}; the
     *              colleague's seat on the same créneau for
     *              {@link NatureEchange#CROISE}; one of their seats elsewhere
     *              for {@link NatureEchange#DIRIGE}
     */
    private record OptionEchange(Animateur animateur, PosteAffectation siege, NatureEchange nature) {}

    /**
     * How many seats of a single colleague are offered as a trade in return.
     * A colleague holding fifteen seats would otherwise eat the whole DIRIGE
     * share of the plafond on their own, and the animateur would be shown one
     * name where they wanted a choice of days.
     */
    private static final int SIEGES_DIRIGES_PAR_COLLEGUE = 2;

    /**
     * Every way out of {@code posteDemandeur}, the most promising of each
     * family first, then the three families interleaved.
     *
     * <p>Both halves of every trade go through the solver's own
     * {@link EligibleAnimateurMoveFilter}: the colleague must be eligible on
     * the demandeur's seat, and the demandeur on whatever seat comes back.
     * Filtering here rather than by the score keeps the plafond for options
     * that stand a chance.</p>
     *
     * <p>Within LIBERE, colleagues free at that hour come first — the only
     * ones who cannot create an overlap by taking the seat.</p>
     */
    private static List<OptionEchange> optionsEchange(PlanningEvenement solved, PosteAffectation posteDemandeur) {
        Animateur demandeur = posteDemandeur.getAnimateur();
        long creneauId = posteDemandeur.getCreneau().getId();
        Set<String> occupes = animateursOccupesPendant(solved, posteDemandeur);
        // Indexed once: the alternative rescans the whole poste list per
        // colleague, twice, on a planning that holds a couple of thousand.
        Map<String, List<PosteAffectation>> siegesParAnimateur = solved.getPostes().stream()
                .filter(poste -> poste.getAnimateur() != null
                        && poste.getStand() != null
                        && poste.getCreneau() != null
                        && poste.getCreneau().getId() != null)
                .collect(Collectors.groupingBy(poste -> poste.getAnimateur().getId()));

        List<OptionEchange> liberent = new ArrayList<>();
        List<OptionEchange> croises = new ArrayList<>();
        List<OptionEchange> diriges = new ArrayList<>();
        List<Animateur> collegues = solved.getAnimateurs().stream()
                .filter(collegue -> !collegue.getId().equals(demandeur.getId()))
                .filter(collegue ->
                        EligibleAnimateurMoveFilter.isEligible(posteDemandeur, collegue, solved.parametresLegaux()))
                .sorted(Comparator.comparing(Animateur::getId, NaturalOrder.OF_IDS))
                .toList();
        for (Animateur collegue : collegues) {
            List<PosteAffectation> sieges = siegesParAnimateur.getOrDefault(collegue.getId(), List.of());
            PosteAffectation memeCreneau = sieges.stream()
                    .filter(poste ->
                            poste != posteDemandeur && poste.getCreneau().getId() == creneauId)
                    .findFirst()
                    .orElse(null);
            if (memeCreneau == null) {
                liberent.add(new OptionEchange(collegue, null, NatureEchange.LIBERE));
            } else if (EligibleAnimateurMoveFilter.isEligible(memeCreneau, demandeur, solved.parametresLegaux())) {
                croises.add(new OptionEchange(collegue, memeCreneau, NatureEchange.CROISE));
            }
            for (PosteAffectation ailleurs : siegesAilleurs(sieges, creneauId, demandeur, solved.parametresLegaux())) {
                diriges.add(new OptionEchange(collegue, ailleurs, NatureEchange.DIRIGE));
            }
        }
        liberent.sort(Comparator.comparing((OptionEchange option) ->
                        occupes.contains(option.animateur().getId()))
                .thenComparing(option -> option.animateur().getId(), NaturalOrder.OF_IDS));
        return entrelacer(liberent, croises, diriges);
    }

    /**
     * The colleague's seats on <b>other</b> créneaux that the demandeur could
     * take in return, earliest first and capped per colleague — the « je te
     * laisse mon lundi, je prends ton mardi » family.
     */
    private static List<PosteAffectation> siegesAilleurs(
            List<PosteAffectation> sieges, long creneauId, Animateur demandeur, ParametresLegaux parametres) {
        return sieges.stream()
                .filter(poste -> poste.getCreneau().getId() != creneauId)
                .filter(poste -> EligibleAnimateurMoveFilter.isEligible(poste, demandeur, parametres))
                .sorted(Comparator.comparing(
                                (PosteAffectation poste) -> poste.getCreneau().getDate(),
                                Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(
                                PosteAffectation::heureDebutEffectif, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(PosteAffectation::getId, NaturalOrder.OF_IDS))
                .limit(SIEGES_DIRIGES_PAR_COLLEGUE)
                .toList();
    }

    /** Round-robin over the three families, so a truncation trims all of them evenly rather than erasing two. */
    @SafeVarargs
    private static List<OptionEchange> entrelacer(List<OptionEchange>... familles) {
        List<OptionEchange> entrelacees = new ArrayList<>();
        int plusLongue = Stream.of(familles).mapToInt(List::size).max().orElse(0);
        for (int rang = 0; rang < plusLongue; rang++) {
            for (List<OptionEchange> famille : familles) {
                if (rang < famille.size()) {
                    entrelacees.add(famille.get(rang));
                }
            }
        }
        return entrelacees;
    }

    /** The seat {@code animateurId} holds on (créneau, stand), or throws in business words. */
    private static PosteAffectation posteOf(
            PlanningEvenement solved, String animateurId, long creneauId, String standId) {
        return solved.getPostes().stream()
                .filter(poste -> poste.getStand() != null
                        && standId.equals(poste.getStand().getId())
                        && poste.getCreneau() != null
                        && poste.getCreneau().getId() != null
                        && poste.getCreneau().getId() == creneauId
                        && poste.getAnimateur() != null
                        && animateurId.equals(poste.getAnimateur().getId()))
                .findFirst()
                .orElseThrow(() -> new BusinessError.Invalid(
                        "Aucun siège de l'animateur " + animateurId + " sur ce créneau et ce stand"));
    }

    /**
     * The hard constraints with strictly more matches after the simulated swap
     * than before, each carried with its business description from the
     * {@link ConstraintCatalog} — what the animateur (and the admin) reads,
     * rather than a technical constraint dump.
     */
    private static List<HardViolation> extraHardViolations(PlanningAnalysis avant, PlanningAnalysis apres) {
        Map<String, Integer> matchesAvant = new HashMap<>();
        for (ConstraintContribution ca : avant.contributions()) {
            matchesAvant.put(ca.constraintName(), ca.matchCount());
        }
        List<HardViolation> violations = new ArrayList<>();
        for (ConstraintContribution ca : apres.contributions()) {
            String name = ca.constraintName();
            int supplement = ca.matchCount() - matchesAvant.getOrDefault(name, 0);
            if (ConstraintCatalog.isHardIn(name, ca.score()) && supplement > 0) {
                ConstraintCatalog.ConstraintDefinition definition = ConstraintCatalog.PAR_NOM.get(name);
                violations.add(
                        new HardViolation(name, definition == null ? name : definition.description(), supplement));
            }
        }
        return violations;
    }

    /** @return one {@link ContrainteImpact} per constraint that matches (violées) or does not (respectées) for {@code poste}. */
    private static List<ContrainteImpact> impactsFor(
            PlanningAnalysis analysis, PosteAffectation poste, boolean violees) {
        List<ContrainteImpact> impacts = new ArrayList<>();
        for (ConstraintContribution ca : analysis.contributions()) {
            List<MatchFacts> matches = ca.matches().stream()
                    .filter(match -> concerns(match, poste))
                    .toList();
            if (matches.isEmpty() == violees) {
                continue;
            }
            ConstraintCatalog.ConstraintDefinition definition = ConstraintCatalog.PAR_NOM.get(ca.constraintName());
            impacts.add(new ContrainteImpact(
                    ca.constraintName(),
                    definition == null ? null : definition.niveau().name(),
                    definition == null ? null : definition.categorie(),
                    definition == null ? null : definition.description(),
                    matches.size(),
                    PlanningDiagnosticService.formatViolations(matches)));
        }
        return impacts;
    }

    /** True when {@code poste} itself appears among a match's justification facts, flattening any collection fact. */
    private static boolean concerns(MatchFacts match, PosteAffectation poste) {
        return match.facts().stream().anyMatch(fact -> concernsFact(fact, poste));
    }

    private static boolean concernsFact(Object fact, PosteAffectation poste) {
        if (fact instanceof Collection<?> collection) {
            return collection.stream().anyMatch(element -> concernsFact(element, poste));
        }
        return fact == poste;
    }

    private static PosteAffectation findPoste(PlanningEvenement solved, String posteId) {
        // A plan sent by the caller may carry no seat list, or a seat without an id: that names nothing.
        return Objects.requireNonNullElse(solved.getPostes(), List.<PosteAffectation>of()).stream()
                .filter(poste -> poste != null && Objects.equals(poste.getId(), posteId))
                .findFirst()
                .orElseThrow(() -> new BusinessError.NotFound("Siège inconnu: " + posteId));
    }

    private static Animateur findAnimateur(PlanningEvenement solved, String animateurId) {
        return Objects.requireNonNullElse(solved.getAnimateurs(), List.<Animateur>of()).stream()
                .filter(animateur -> animateur != null && Objects.equals(animateur.getId(), animateurId))
                .findFirst()
                .orElseThrow(() -> new BusinessError.NotFound("Animateur inconnu: " + animateurId));
    }

    /**
     * One constraint's impact on a single poste: either one of the violations
     * it is party to (see {@link #explainAffectation}), or an entry meaning
     * this constraint had no match involving that poste.
     *
     * @param details one human-readable line per match (see {@link ViolationFormatter}), empty when not violated
     */
    public record ContrainteImpact(
            String name,
            @Schema(nullable = true) String niveau,
            @Schema(nullable = true) String categorie,
            @Schema(nullable = true) String description,
            int matchCount,
            List<String> details) {}

    /** @param animateurId the poste's current occupant, {@code null} when unassigned */
    public record AffectationExplanation(
            String posteId,
            @Schema(nullable = true) String animateurId,
            HardMediumSoftScore score,
            List<ContrainteImpact> contraintesViolees,
            List<ContrainteImpact> contraintesRespectees) {}

    /**
     * @param animateurActuelId    the poste's occupant before the simulation, {@code null} when unassigned
     * @param animateurCandidatId  the animateur substituted in for the simulation
     * @param delta                {@code scoreApres - scoreAvant}: positive/less-negative means the swap improves the score
     */
    public record SwapSimulation(
            String posteId,
            String animateurActuelId,
            String animateurCandidatId,
            HardMediumSoftScore scoreAvant,
            HardMediumSoftScore scoreApres,
            HardMediumSoftScore delta,
            List<ContrainteImpact> contraintesVioleesAvant,
            List<ContrainteImpact> contraintesVioleesApres) {}

    /**
     * One viable replacement for a poste (issue #71): who, what the whole plan
     * would then score, and which of that poste's violations the move settles
     * or raises. Only ever produced for a candidate that leaves the plan's hard
     * score no worse, so {@code violationsIntroduites} never holds a hard one.
     *
     * @param delta                 {@code scoreApres - scoreAvant}: the greater, the better the repair
     * @param violationsResolues    violated for the current occupant, not for this candidate
     * @param violationsIntroduites the mirror image
     */
    public record SuggestionReparation(
            String animateurId,
            HardMediumSoftScore scoreApres,
            HardMediumSoftScore delta,
            List<ContrainteImpact> violationsResolues,
            List<ContrainteImpact> violationsIntroduites) {}

    /**
     * Result of {@link #suggererReparations}, carrying the cost it actually
     * paid: {@code candidatsEvalues} of the {@code candidatsEligibles} were
     * simulated, one full analyse each. When the two differ the search stopped
     * at the plafond and the list is the best of what it saw, not an exhaustive
     * answer — the UI has to say so rather than imply completeness.
     *
     * @param animateurActuelId the poste's occupant before any repair, {@code null} when the seat is empty
     * @param depuis            the rank, in the eligible list, of the first
     *                          candidate this call simulated: a caller paging
     *                          through the list has now seen
     *                          {@code depuis + candidatsEvalues} of the
     *                          {@code candidatsEligibles}
     * @param candidatsEvalues  how many this call simulated
     */
    public record SuggestionsReparation(
            String posteId,
            @Schema(nullable = true) String animateurActuelId,
            HardMediumSoftScore scoreAvant,
            List<ContrainteImpact> contraintesVioleesAvant,
            int candidatsEligibles,
            int depuis,
            int candidatsEvalues,
            int plafond,
            List<SuggestionReparation> suggestions) {}

    /**
     * Result of {@link #persistedPlacements}: where one animateur could be put,
     * best gain first. {@code evaluatedSeats} of the {@code eligibleSeats} were
     * simulated; when {@code truncated} the list is the best of what was seen,
     * not exhaustive. {@code reason} says why the list is empty, else {@code null}.
     */
    public record PlacementSearch(
            String animateurId,
            @Schema(nullable = true) HardMediumSoftScore scoreBefore,
            int emptySeats,
            int eligibleSeats,
            int evaluatedSeats,
            int cap,
            boolean truncated,
            @Schema(nullable = true) String reason,
            List<PlacementOption> placements) {
        public static final String NO_PLAN = "NO_PLAN";
        public static final String UNAVAILABLE = "UNAVAILABLE_ALL_PERIOD";
        public static final String NO_EMPTY_SEAT = "NO_EMPTY_SEAT";
        public static final String NO_SEAT_FITS = "NO_SEAT_FITS";

        static PlacementSearch empty(String animateurId, int cap, String reason) {
            return new PlacementSearch(animateurId, null, 0, 0, 0, cap, false, reason, List.of());
        }
    }

    /**
     * One empty seat the person passes the hard rules on. {@code dayMinutes}
     * is what they already work that day, the tie-break after {@code delta}.
     */
    public record PlacementOption(
            String posteId,
            @Schema(nullable = true) String standId,
            LocalDate date,
            @Schema(nullable = true) LocalTime heureDebut,
            @Schema(nullable = true) LocalTime heureFin,
            int dayMinutes,
            HardMediumSoftScore scoreApres,
            HardMediumSoftScore delta,
            List<ContrainteImpact> violationsResolues,
            List<ContrainteImpact> violationsIntroduites) {}

    /**
     * One reason an animateur is not on this seat, named by the constraint
     * that says so and worded by {@link ConstraintCatalog}.
     *
     * <p>The name is the payload; {@code niveau}, {@code categorie} and
     * {@code description} are the catalogue's, copied here so a caller needs
     * one round trip instead of two. A reason with no catalogue entry keeps
     * its name and nulls the rest rather than inventing wording.</p>
     */
    public record MotifExclusion(
            String contrainte,
            @Schema(nullable = true) String niveau,
            @Schema(nullable = true) String categorie,
            @Schema(nullable = true) String description) {}

    /**
     * One line of the banc de touche, with <b>two</b> verdicts, because there
     * are genuinely two questions and they do not have the same answer.
     *
     * <p>{@code disponible} is the one the screen is named after: not a single
     * hard rule stands between this animateur and the seat, measured against
     * that seat being <b>empty</b>. {@code degradeLePlan} is the wider
     * question — would the plan's hard score actually get worse than it is
     * today. The two come apart on an occupied seat and on a full one: taking
     * over from someone who already breaks a rule can break another and leave
     * the plan no worse overall. « Il peut le prendre, mais il sera sur deux
     * stands à la fois » is a real answer; « il est disponible » would be a
     * false one.</p>
     *
     * <p><b>{@code disponible} is the strict one, and deliberately stricter
     * than {@link #suggererReparations}.</b> The repair assistant keeps a
     * candidate whose hard score comes out flat, reporting what they would
     * break as {@code violationsIntroduites}; this screen refuses to call that
     * person available. The guarantee that holds, and that
     * {@code CreneauAvailabilityCoherenceTest} proves, is the implication:
     * anyone shown as {@code disponible} <em>is</em> a candidate the assistant
     * proposes. The converse is false on purpose — see that test for why
     * pretending otherwise would mean re-implementing the assistant's per-seat
     * match analysis here, which is the duplication issue #303 exists to
     * avoid.</p>
     *
     * @param delta  what the plan's score would become minus what it is today,
     *               so a viable candidate can still be ranked by what they cost
     * @param motifs every applicable reason, not the most blocking one: the
     *               point of the screen is to tell « lever l'indisponibilité
     *               suffirait » apart from « il en resterait trois »
     */
    public record AnimateurAvailability(
            String animateurId,
            boolean disponible,
            boolean degradeLePlan,
            @Schema(nullable = true) HardMediumSoftScore delta,
            List<MotifExclusion> motifs) {}

    /**
     * Why the banc de touche has, or has not, anything to say about a créneau.
     *
     * <p>The two empty cases are answers, not failures, and the screen has to
     * word them differently — « lancez une résolution » and « choisissez un
     * autre créneau » are not the same advice. Returning a {@code 404} for
     * either of them, which this endpoint used to do for {@link #NO_SEAT}, made
     * the screen open on an error the user could not act on.</p>
     */
    public enum SeatStatus {
        /** Nothing is saved yet: there is no plan for anybody to be absent from. */
        NO_PLAN,
        /**
         * The saved plan holds seats, but none on this créneau — or none on the
         * stand asked for. No stand is open then, or the plan predates the
         * créneau (a découpage regenerated the grid after the last solve).
         */
        NO_SEAT,
        /** A seat was probed: {@code animateurs} is the answer. */
        EVALUATED
    }

    /**
     * Result of {@link #creneauAvailability}: who is off duty on a créneau, and why
     * the seat probed is or is not within their reach.
     *
     * @param statut             which of the three answers this is; the three
     *                           fields below are {@code null} and the lists
     *                           empty unless it is {@link SeatStatus#EVALUATED}
     * @param posteCibleId       the seat every reason is relative to
     * @param animateurCibleId   its current occupant, {@code null} when the seat
     *                           is free — when it is not, the question answered is
     *                           « qui pourrait le remplacer ? »
     * @param seatStarted        the seat's timeslot has started under the
     *                           frozen past (ADR 0044), read on the server's
     *                           clock: nobody can be seated on it by hand, so
     *                           the screen offers no « Placer » whatever the
     *                           rules say. Always {@code false} while the
     *                           freeze is off
     * @param disponibles        how many of {@code animateurs} could take the
     *                           seat without breaking a hard rule
     * @param creneauId          the créneau actually answered on: the one asked
     *                           for, or the first staffed one when none was —
     *                           {@code null} only when the plan staffs none
     * @param creneauxAvecSieges every créneau the saved plan holds a seat on,
     *                           and <b>the whole of what the selector offers</b>.
     *                           The référentiel holds more créneaux than the
     *                           plan does; offering those was how a user landed
     *                           on one the answer could only be empty for. Empty
     *                           here means nothing is staffed at all, which is
     *                           exactly {@link SeatStatus#NO_PLAN}
     */
    public record CreneauAvailability(
            @Schema(nullable = true) Long creneauId,
            SeatStatus statut,
            @Schema(nullable = true) String posteCibleId,
            @Schema(nullable = true) String standCibleId,
            @Schema(nullable = true) String animateurCibleId,
            boolean seatStarted,
            int total,
            int disponibles,
            List<CreneauSiege> creneauxAvecSieges,
            List<AnimateurAvailability> animateurs) {}

    /**
     * One créneau of the saved plan, with what it takes to label it in a
     * selector and nothing more.
     */
    public record CreneauSiege(Long id, int jour, LocalDate date, LocalTime heureDebut, LocalTime heureFin) {}

    /**
     * What an échange actually does for the animateur who asked — the three
     * distinct answers to « je ne veux pas de ce créneau », which the espace
     * lists apart because they are not interchangeable for the person reading.
     *
     * <p>Declaration order is display order: freed first, then the two trades
     * that keep them on duty.</p>
     */
    public enum NatureEchange {
        /** The colleague is free then and simply takes the seat: the demandeur is off. */
        LIBERE,
        /** The colleague works that same créneau: the two seats swap, the demandeur only changes stand. */
        CROISE,
        /** A seat on ANOTHER créneau comes back — « je te laisse mon lundi, je prends ton mardi ». */
        DIRIGE
    }

    /**
     * One viable way out of a créneau (the espace's « qui peut me remplacer ? »).
     * Only ever produced for an option that leaves the plan's hard score no
     * worse.
     *
     * @param creneauCibleId the créneau of the seat coming back, set for
     *                       {@link NatureEchange#DIRIGE} only — the two other
     *                       families play out on the demandeur's own créneau
     * @param standCibleId   the stand the demandeur would end up on, {@code null}
     *                       when the échange frees them
     * @param delta          {@code scoreApres - scoreAvant}: the greater, the better for the plan
     */
    public record SuggestionEchange(
            String animateurId,
            NatureEchange nature,
            Long creneauCibleId,
            String standCibleId,
            HardMediumSoftScore scoreApres,
            HardMediumSoftScore delta) {}

    /**
     * Result of {@link #suggererEchanges}, carrying the cost it actually paid,
     * like {@link SuggestionsReparation}: {@code optionsEvaluees} of the
     * {@code optionsEligibles} were simulated. When the two differ the search
     * stopped at the plafond and the list is the best of what it saw, not an
     * exhaustive answer.
     *
     * <p>Options, not colleagues: one colleague can hold several — take my
     * seat, or trade me your Tuesday, or your Thursday.</p>
     */
    public record SuggestionsEchange(
            long creneauId,
            String standId,
            HardMediumSoftScore scoreAvant,
            int optionsEligibles,
            int optionsEvaluees,
            int plafond,
            List<SuggestionEchange> suggestions) {}

    /**
     * Result of {@link #simulateEchange}: what a demande d'échange would do to
     * the persisted planning, without persisting anything.
     *
     * @param posteCibleId  the target's own seat on the same créneau, {@code null}
     *                      when the target is free there (simple takeover)
     * @param echangeCroise true when both seats swap occupants
     * @param standCibleId  stand of {@code posteCibleId}, {@code null} on takeover
     * @param casseContrainteDure true when the swap makes the global hard score
     *                      worse — the prevalidation verdict shown to the animateur
     */
    public record EchangeSimulation(
            String posteDemandeurId,
            String posteCibleId,
            boolean echangeCroise,
            String standCibleId,
            HardMediumSoftScore scoreAvant,
            HardMediumSoftScore scoreApres,
            HardMediumSoftScore delta,
            boolean casseContrainteDure,
            List<HardViolation> nouvellesViolationsDures) {}

    /** One hard constraint the simulated échange would newly violate, in business words. */
    public record HardViolation(String name, String description, int matchesSupplementaires) {}

    /**
     * What a seat movement (issue #308) would do, and whether it may. After it,
     * {@code posteSourceId} holds {@code animateurCibleId} (possibly nobody) and
     * {@code posteCibleId}, when set, holds {@code animateurSourceId}.
     *
     * @param posteCibleId       the seat receiving the moved animateur; {@code null}
     *                           when a person received the seat instead
     * @param animateurCibleId   who ends up on the source seat: the receiver, or
     *                           {@code null} when the seat is left empty
     * @param casseContrainteDure true when the plan's hard score gets worse — the
     *                           gesture is then refused, never applied
     */
    public record DeplacementSimulation(
            String posteSourceId,
            @Schema(nullable = true) String posteCibleId,
            @Schema(nullable = true) String animateurSourceId,
            @Schema(nullable = true) String animateurCibleId,
            HardMediumSoftScore scoreAvant,
            HardMediumSoftScore scoreApres,
            HardMediumSoftScore delta,
            boolean casseContrainteDure,
            List<HardViolation> nouvellesViolationsDures) {}
}
