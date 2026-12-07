package dev.sylvain.planning.service.solve;

import ai.timefold.solver.core.api.score.HardMediumSoftScore;
import ai.timefold.solver.core.api.solver.SolutionManager;
import ai.timefold.solver.core.api.solver.Solver;
import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.ParametresQualite;
import dev.sylvain.planning.domain.PastHorizon;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.scenario.dto.PlanDto;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.analyse.Dosage;
import dev.sylvain.planning.service.analyse.FeasibilityAnalyzer;
import dev.sylvain.planning.service.analyse.PlanningDiagnosticService;
import dev.sylvain.planning.service.espace.JourJClock;
import dev.sylvain.planning.service.notification.Notification;
import dev.sylvain.planning.service.referentiel.HoraireStandResolver;
import dev.sylvain.planning.service.referentiel.ReferenceData;
import dev.sylvain.planning.service.scenario.ScenarioYamlReader;
import dev.sylvain.planning.service.scenario.ScenarioYamlWriter;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.eclipse.microprofile.config.Config;
import org.eclipse.microprofile.config.inject.ConfigProperty;

@ApplicationScoped
public class PlanningService {

    /** How this deployment configures a solve: factory, termination, weights. */
    private final SolverConfiguration solverConfiguration;

    /** The solve itself, and the server-side preparation that precedes it. */
    private final SolveRunner solveRunner;

    private final ReferenceData referenceDataService;

    /** Everything that turns the edition's reference data into a problem to solve. */
    private final ProblemBuilder problemBuilder;

    /** Everything the application answers about a plan without solving it again. */
    private final PlanningWhatIf whatIf;

    /** The business-facing reading of a solved or persisted plan. */
    private final PlanningDiagnosticService diagnosticService;

    /** The moment the past is judged against (ADR 0044); {@code null} from the supplier when the freeze is off. */
    private final Supplier<PastHorizon> horizon;

    /** {@code null} in the plain (non-CDI) tests. */
    private final jakarta.enterprise.event.Event<Notification> notifications;

    /**
     * The plain-Java constructor: no clock, so the past is never frozen — the
     * scenario harnesses solve fixtures dated wherever the file says, and a
     * freeze read off the machine's date would turn last year's fixture into
     * a plan nothing may touch.
     */
    public PlanningService(
            Long secondsLimit,
            Long unimprovedSecondsLimit,
            Integer maxEmplacementsParJour,
            ReferenceData referenceDataService,
            FeasibilityAnalyzer feasibilityAnalyzer,
            PlanningPersistenceService planningPersistenceService,
            PlanSnapshotService snapshotService,
            Config config) {
        this(
                secondsLimit,
                unimprovedSecondsLimit,
                maxEmplacementsParJour,
                referenceDataService,
                feasibilityAnalyzer,
                planningPersistenceService,
                snapshotService,
                config,
                null,
                false);
    }

    public PlanningService(
            Long secondsLimit,
            Long unimprovedSecondsLimit,
            Integer maxEmplacementsParJour,
            ReferenceData referenceDataService,
            FeasibilityAnalyzer feasibilityAnalyzer,
            PlanningPersistenceService planningPersistenceService,
            PlanSnapshotService snapshotService,
            Config config,
            JourJClock jourJClock,
            boolean passeFige) {
        this(
                secondsLimit,
                unimprovedSecondsLimit,
                maxEmplacementsParJour,
                referenceDataService,
                feasibilityAnalyzer,
                planningPersistenceService,
                snapshotService,
                config,
                jourJClock,
                passeFige,
                null);
    }

    /**
     * @param jourJClock the server's notion of today (ADR 0044): the machine's
     *                   clock in production, the date frozen from Paramètres ›
     *                   Instance where the simulated clock is allowed
     * @param passeFige  {@code planning.solver.passe-fige} — the kill-switch
     *                   of the freeze, off under {@code %test} so the fixtures
     *                   dated in the past keep solving
     */
    @Inject
    public PlanningService(
            @ConfigProperty(name = "planning.solver.seconds-limit", defaultValue = "120") Long secondsLimit,
            @ConfigProperty(name = "planning.solver.unimproved-seconds-limit", defaultValue = "30")
                    Long unimprovedSecondsLimit,
            @ConfigProperty(
                            name = "planning.contraintes.max-emplacements-par-jour",
                            defaultValue = "" + ParametresQualite.EMPLACEMENTS_DISTINCTS_PAR_JOUR_MAX_PAR_DEFAUT)
                    Integer maxEmplacementsParJour,
            ReferenceData referenceDataService,
            FeasibilityAnalyzer feasibilityAnalyzer,
            PlanningPersistenceService planningPersistenceService,
            PlanSnapshotService snapshotService,
            Config config,
            JourJClock jourJClock,
            @ConfigProperty(name = "planning.solver.passe-fige", defaultValue = "true") boolean passeFige,
            jakarta.enterprise.event.Event<Notification> notifications) {
        this.notifications = notifications;
        this.solverConfiguration = new SolverConfiguration(
                secondsLimit, unimprovedSecondsLimit, maxEmplacementsParJour, referenceDataService, config);
        this.referenceDataService = referenceDataService;
        // planningPersistenceService and snapshotService (the published plan,
        // for stabiliteDuPlanPublie) are null in the plain (non-CDI) tests,
        // which never exercise the locks: ProblemBuilder#applyVerrouillages
        // guards on it. Constructor-injected, so the collaborators built below
        // receive the bean itself rather than a field CDI would fill later.
        // Read at each build, never cached: a queued job builds its problem
        // when its turn comes, and a frozen date set meanwhile must be seen.
        this.horizon = passeFige && jourJClock != null ? () -> PastHorizon.of(jourJClock.dateTime()) : () -> null;
        this.solveRunner = new SolveRunner(solverConfiguration, referenceDataService, snapshotService, horizon);
        this.problemBuilder = new ProblemBuilder(referenceDataService, planningPersistenceService, horizon);
        this.whatIf = new PlanningWhatIf(
                solverConfiguration.diagnosticService(),
                referenceDataService,
                planningPersistenceService,
                solveRunner::prepareProblem,
                horizon);
        this.diagnosticService = new PlanningDiagnosticService(
                solverConfiguration.diagnosticService(),
                feasibilityAnalyzer,
                // A lambda, not a method reference: the plain tests pass null,
                // which a method reference would dereference right here.
                () -> planningPersistenceService.loadPersistedPlanning(),
                solveRunner::prepareProblem);
    }

    public PlanningEvenement buildExample() {
        return buildExample(ScenarioYamlReader.DEFAULT_SCENARIO);
    }

    /**
     * The moment the past is judged against right now (ADR 0044): what a
     * service outside this package asks before it rewrites seats by hand —
     * the jour-J screen, which must leave a seat already started as it is.
     * {@code null} when the freeze is off.
     */
    public PastHorizon pastHorizon() {
        return horizon.get();
    }

    /**
     * Loads a named scenario from the {@link ScenarioYamlReader#SCENARIOS_DIR} folder. The name is
     * a bare file name (e.g. {@code scenario-complet.yaml}); any path component
     * is rejected so callers cannot escape the scenarios folder.
     *
     * <p>The problem built here is the file's <b>nominal</b> grid: a
     * {@code consignes:} section it may carry is not applied to the seats. A
     * consigne's plages are written on the stands when the file is imported
     * (ADR 0125), so a file's consignes take effect once the file is
     * <em>imported</em>, never when it is solved
     * straight from disk.</p>
     */
    public PlanningEvenement buildExample(String scenarioName) {
        try {
            return ScenarioYamlReader.buildPlanning(
                    ScenarioYamlReader.readScenario(ScenarioYamlReader.scenarioPath(scenarioName)),
                    referenceDataService::getParametresLegaux);
        } catch (IOException e) {
            throw new RuntimeException("Erreur lors du chargement du scénario YAML", e);
        }
    }

    /**
     * Small, self-contained scenario used as a fast nominal case (a handful of
     * postes) so the hard-constraint invariant can be checked in seconds. The
     * large {@code scenario-complet.yaml} is the complex performance target
     * solved by {@link #buildExample()}.
     */
    public PlanningEvenement buildSimpleExample() {
        try {
            return ScenarioYamlReader.buildPlanning(
                    ScenarioYamlReader.readScenario(ScenarioYamlReader.SCENARIOS_DIR + "/scenario.yml"),
                    referenceDataService::getParametresLegaux);
        } catch (IOException e) {
            throw new RuntimeException("Erreur lors du chargement du scénario YAML", e);
        }
    }

    // --- Solver configuration: façade over SolverConfiguration --------------

    /** @see SolverConfiguration#effectiveConstraintWeights() */
    public Map<String, Integer> effectiveConstraintWeights() {
        return solverConfiguration.effectiveConstraintWeights();
    }

    /** @see SolverConfiguration#effectiveConstraintWeights(Map) */
    public Map<String, Integer> effectiveConstraintWeights(Map<String, Integer> scenario) {
        return solverConfiguration.effectiveConstraintWeights(scenario);
    }

    /** @see SolverConfiguration#effectiveLevels(Map) */
    public Map<String, Boolean> effectiveLevels() {
        return solverConfiguration.effectiveLevels(null);
    }

    // --- Problem building: façade over ProblemBuilder -----------------------

    /** @see ProblemBuilder#buildFromReferenceData() */
    public PlanningEvenement buildFromReferenceData() {
        return problemBuilder.buildFromReferenceData();
    }

    /** @see ProblemBuilder#buildSeatsFromReferenceData() */
    public ProblemBuilder.Seats buildSeatsFromReferenceData() {
        return problemBuilder.buildSeatsFromReferenceData();
    }

    /** @see ProblemBuilder#buildFromReferenceData(Reamorcage) */
    public ProblemBuilder.ProblemeReamorce buildFromReferenceData(Reamorcage reamorcage) {
        return problemBuilder.buildFromReferenceData(reamorcage);
    }

    /** @see ProblemBuilder#buildIncrementalFromReferenceData(ReplanificationScope) */
    public ProblemBuilder.ProblemeIncremental buildIncrementalFromReferenceData(ReplanificationScope scope) {
        return problemBuilder.buildIncrementalFromReferenceData(scope);
    }

    /** @see ProblemBuilder#buildIncrementalFromReferenceData(ReplanificationScope, Set) */
    public ProblemBuilder.ProblemeIncremental buildIncrementalFromReferenceData(
            ReplanificationScope scope, Set<String> confirmed) {
        return problemBuilder.buildIncrementalFromReferenceData(scope, confirmed);
    }

    /**
     * Serializes the current reference data — through {@link ScenarioYamlWriter}
     * — into the same YAML shape read by {@link ScenarioYamlReader#buildPlanning}, so the
     * result can be dropped into the
     * {@link ScenarioYamlReader#SCENARIOS_DIR} folder and reloaded as-is.
     *
     * <p>Everything that shapes a solve is written, not only the entities:
     * {@code typologies}, {@code emplacements} and {@code parametresLegaux} —
     * re-importing the file therefore reproduces the very same problem, which
     * is the whole point of exporting it. A file missing those sections
     * silently fell back to the importing instance's own settings (its legal
     * ceilings), so the "same" scenario
     * replayed elsewhere solved a different problem.</p>
     *
     * <p><b>The créneaux are always written as they are, and the seat list is
     * not.</b> Absent, the {@code postes} section is regenerated on import from
     * the stands and créneaux — by the very builder a solve uses — so the file
     * loses nothing. Written, it repeated what {@code effectifMin} and the
     * opening windows already said, ten thousand lines of it on a real edition,
     * and froze the grid against any later change of a stand: a file carrying
     * its seats describes a problem it no longer states. An edition cannot
     * produce a seat list that departs from the rule anyway, which is the only
     * case the section exists for.</p>
     */
    public String exportScenarioYaml() {
        return scenarioYaml(true, null);
    }

    /**
     * {@link #exportScenarioYaml()} without its refusal: an edition missing
     * its animateurs, stands or timeslots is written all the same, the format
     * reads such a file back. What the backup taken before a wipe
     * ({@link WipeBackupService}) needs — an edition half built is still
     * something to lose — and, with it, the plan as a last section.
     */
    String scenarioYaml(PlanDto plan) {
        return scenarioYaml(false, plan);
    }

    private String scenarioYaml(boolean refuseIncomplete, PlanDto plan) {
        List<Animateur> animateurs = referenceDataService.listAnimateurs();
        // Raw stands, so the file gets the recurring horaires as rules rather
        // than the few hundred dated windows they expand to — the resolution
        // still runs, because the seat list does depend on it.
        List<Stand> stands = referenceDataService.listStands();
        List<Creneau> creneaux = referenceDataService.listCreneaux();
        if (refuseIncomplete && (animateurs.isEmpty() || stands.isEmpty() || creneaux.isEmpty())) {
            throw new BusinessError.Conflict(
                    "Aucune donnée de référence à exporter. Créez des stands, des animateurs et des créneaux d'abord.");
        }
        // Own hours: a consigne's plages leave the file, the consigne section carries them (ADR 0125).
        HoraireStandResolver.applyOwnHours(stands);

        // The edition's créneaux are exported as-is: they are its vacations,
        // and a file that reads them back gets the same grid. No seat list:
        // absent, the import rebuilds it from the stands and créneaux with the
        // same builder a solve uses, so writing it only repeated the stands and
        // pinned the grid against their next change.
        ScenarioYamlWriter.ScenarioExport export = new ScenarioYamlWriter.ScenarioExport(
                animateurs,
                stands,
                creneaux,
                null,
                referenceDataService.listTypologies(),
                referenceDataService.listEmplacements(),
                referenceDataService.getParametresLegaux(),
                referenceDataService.getParametresQualite(),
                referenceDataService.getEtatsContraintes(),
                referenceDataService.getConstraintWeights(),
                referenceDataService.snapshotContraintes(),
                referenceDataService.listGabarits(),
                referenceDataService.calendrierGabarits(),
                referenceDataService.listConsignes(),
                referenceDataService.listPrereglagesConsigne(),
                referenceDataService.getNiveauxObligatoires());
        return plan == null
                ? ScenarioYamlWriter.buildScenarioYaml(export)
                : ScenarioYamlWriter.buildScenarioYaml(export, plan);
    }

    // --- Scenario reading: façade over ScenarioYamlReader -------------------
    //
    // The parsing itself lives in ScenarioYamlReader, which is static and needs
    // no database. What stays here is the one thing it cannot know on its own:
    // the edition's ParametresLegaux, the fallback for a file that pins none.

    /** @see ScenarioYamlReader#listScenarios() */
    public List<String> listScenarios() {
        return ScenarioYamlReader.listScenarios();
    }

    /** @see ScenarioYamlReader#buildFromScenarioText */
    public ScenarioYamlReader.ScenarioImporte buildFromScenarioText(String yamlContent) {
        return ScenarioYamlReader.buildFromScenarioText(yamlContent, referenceDataService::getParametresLegaux);
    }

    /** @see ScenarioYamlReader#loadScenarioSections */
    public ScenarioYamlReader.ScenarioSections loadScenarioSections(String scenarioName) {
        return ScenarioYamlReader.loadScenarioSections(scenarioName);
    }

    /** @see ScenarioYamlReader#loadReferenceScenario(String) */
    ScenarioYamlReader.ReferenceScenario loadReferenceScenario(String scenarioName) throws IOException {
        return ScenarioYamlReader.loadReferenceScenario(scenarioName);
    }

    // --- What-if: façade over PlanningWhatIf --------------------------------

    /** @see PlanningWhatIf#SUGGESTIONS_PLAFOND_DEFAUT */
    public static final int SUGGESTIONS_PLAFOND_DEFAUT = PlanningWhatIf.SUGGESTIONS_PLAFOND_DEFAUT;

    /** @see PlanningWhatIf#SUGGESTIONS_PLAFOND_MAX */
    public static final int SUGGESTIONS_PLAFOND_MAX = PlanningWhatIf.SUGGESTIONS_PLAFOND_MAX;

    /** @see PlanningWhatIf#persistedExplainAffectation */
    public PlanningWhatIf.AffectationExplanation persistedExplainAffectation(String posteId) {
        return whatIf.persistedExplainAffectation(posteId);
    }

    /** @see PlanningWhatIf#simulateSwap */
    public PlanningWhatIf.SwapSimulation simulateSwap(
            PlanningEvenement solved, String posteId, String animateurCandidatId) {
        return whatIf.simulateSwap(solved, posteId, animateurCandidatId);
    }

    /** @see PlanningWhatIf#suggererReparations */
    public PlanningWhatIf.SuggestionsReparation suggererReparations(
            PlanningEvenement solved, String posteId, Integer plafondDemande) {
        return whatIf.suggererReparations(solved, posteId, plafondDemande);
    }

    /** @see PlanningWhatIf#persistedPlacements */
    public PlanningWhatIf.PlacementSearch persistedPlacements(String animateurId, Integer plafond) {
        return whatIf.persistedPlacements(animateurId, plafond);
    }

    /** @see PlanningWhatIf#placements */
    public PlanningWhatIf.PlacementSearch placements(PlanningEvenement solved, String animateurId, Integer plafond) {
        return whatIf.placements(solved, animateurId, effectivePlacementCap(plafond));
    }

    private static int effectivePlacementCap(Integer plafond) {
        return plafond == null || plafond <= 0
                ? SUGGESTIONS_PLAFOND_DEFAUT
                : Math.min(plafond, SUGGESTIONS_PLAFOND_MAX);
    }

    /** @see PlanningWhatIf#creneauAvailability */
    public PlanningWhatIf.CreneauAvailability creneauAvailability(
            PlanningEvenement solved, Long creneauId, String standId, String posteId) {
        return whatIf.creneauAvailability(solved, creneauId, standId, posteId);
    }

    /** @see PlanningWhatIf#persistedSuggererReparations */
    public PlanningWhatIf.SuggestionsReparation persistedSuggererReparations(
            String posteId, Integer plafondDemande, Integer depuis) {
        return whatIf.persistedSuggererReparations(posteId, plafondDemande, depuis);
    }

    /** @see PlanningWhatIf#persistedCreneauAvailability */
    public PlanningWhatIf.CreneauAvailability persistedCreneauAvailability(
            Long creneauId, String standId, String posteId) {
        return whatIf.persistedCreneauAvailability(creneauId, standId, posteId);
    }

    /** @see PlanningWhatIf#applyReparation(String, String) */
    public void applyReparation(String posteId, String animateurId) {
        announceReplacement(whatIf.applyReparation(posteId, animateurId), animateurId);
    }

    /** @see PlanningWhatIf#applyReparation(String, String, String) */
    public void applyReparation(String posteId, String animateurId, String expectedHolderId) {
        announceReplacement(whatIf.applyReparation(posteId, animateurId, expectedHolderId), animateurId);
    }

    /**
     * A seat handed to somebody is a fact for the webhooks (the seat and its day,
     * never the person); emptying a seat is not a replacement.
     */
    private void announceReplacement(List<PosteAffectation> seats, String animateurId) {
        if (notifications == null || animateurId == null) {
            return;
        }
        for (PosteAffectation seat : seats) {
            if (seat.getCreneau() == null || seat.getStand() == null) {
                continue;
            }
            notifications.fire(new Notification.ReplacementApplied(
                    seat.getCreneau().getDate(),
                    seat.getStand().getNom() + " " + seat.heureDebutEffectif() + "-" + seat.heureFinEffectif()));
        }
    }

    /** @see PlanningWhatIf#placeOnFreeSeat */
    public PlanningWhatIf.DeplacementSimulation placeOnFreeSeat(
            PlanningEvenement persiste, String posteId, String animateurId) {
        return whatIf.placeOnFreeSeat(persiste, posteId, animateurId);
    }

    /** @see PlanningWhatIf#applyReparations */
    public List<PosteAffectation> applyReparations(
            PlanningEvenement persiste, List<String> posteIds, String animateurId) {
        return whatIf.applyReparations(persiste, posteIds, animateurId);
    }

    /** @see PlanningWhatIf#applyReparations(Connection, PlanningEvenement, List, String) */
    public List<PosteAffectation> applyReparations(
            Connection connection, PlanningEvenement persiste, List<String> posteIds, String animateurId)
            throws SQLException {
        return whatIf.applyReparations(connection, persiste, posteIds, animateurId);
    }

    /** @see PlanningWhatIf#simulateEchange */
    public PlanningWhatIf.EchangeSimulation simulateEchange(
            PlanningEvenement solved, String demandeurId, String cibleId, long creneauId, String standId) {
        return whatIf.simulateEchange(solved, demandeurId, cibleId, creneauId, standId);
    }

    /** @see PlanningWhatIf#simulateDeplacement */
    public PlanningWhatIf.DeplacementSimulation simulateDeplacement(
            PlanningEvenement solved, String posteSourceId, String posteCibleId, String animateurCibleId) {
        return whatIf.simulateDeplacement(solved, posteSourceId, posteCibleId, animateurCibleId);
    }

    /** @see PlanningWhatIf#simulateDirectedEchange */
    public PlanningWhatIf.EchangeSimulation simulateDirectedEchange(
            PlanningEvenement solved,
            String demandeurId,
            String cibleId,
            long creneauId,
            String standId,
            long creneauCibleId,
            String standCibleId) {
        return whatIf.simulateDirectedEchange(
                solved, demandeurId, cibleId, creneauId, standId, creneauCibleId, standCibleId);
    }

    /** @see PlanningWhatIf#suggererEchanges */
    public PlanningWhatIf.SuggestionsEchange suggererEchanges(
            PlanningEvenement solved, String demandeurId, long creneauId, String standId, Integer plafondDemande) {
        return whatIf.suggererEchanges(solved, demandeurId, creneauId, standId, plafondDemande);
    }

    // --- Solve: façade over SolveRunner -------------------------------------

    /** @see SolveRunner#solve(PlanningEvenement) */
    public PlanningEvenement solve(PlanningEvenement problem) {
        return solveRunner.solve(problem);
    }

    /** @see SolveRunner#solve(PlanningEvenement, Long) */
    public PlanningEvenement solve(PlanningEvenement problem, Long secondsLimitOverride) {
        return solveRunner.solve(problem, secondsLimitOverride);
    }

    /** @see SolveRunner#solve(PlanningEvenement, Long, Consumer) */
    public PlanningEvenement solve(
            PlanningEvenement problem, Long secondsLimitOverride, Consumer<Solver<PlanningEvenement>> onSolverReady) {
        return solveRunner.solve(problem, secondsLimitOverride, onSolverReady);
    }

    /** @see SolveRunner#solve(PlanningEvenement, SolveBudget, Consumer) */
    public PlanningEvenement solve(
            PlanningEvenement problem, SolveBudget budget, Consumer<Solver<PlanningEvenement>> onSolverReady) {
        return solveRunner.solve(problem, budget, onSolverReady);
    }

    /** @see SolveRunner#prepareToSolve */
    void prepareToSolve(PlanningEvenement problem, Consumer<Solver<PlanningEvenement>> onSolverReady) {
        solveRunner.prepareToSolve(problem, onSolverReady);
    }

    /** @see SolverConfiguration#searchSettings */
    SolverConfiguration.SearchSettings searchSettings(SolveBudget budget) {
        return solverConfiguration.searchSettings(budget);
    }

    /** The manager a plan come back from a worker is scored with, before it is believed. */
    SolutionManager<PlanningEvenement, HardMediumSoftScore> solutionManager() {
        return solverConfiguration.solutionManager();
    }

    /** @see SolverConfiguration#dosageOf(PlanningEvenement) */
    public Dosage dosageOf(PlanningEvenement ranWith) {
        return solverConfiguration.dosageOf(ranWith);
    }

    /** @see SolveRunner#solveUntilFeasible */
    public PlanningEvenement solveUntilFeasible(PlanningEvenement problem, long secondsLimitSecurite) {
        return solveRunner.solveUntilFeasible(problem, secondsLimitSecurite);
    }

    /** @see SolveRunner#prepareHypothetical */
    public void prepareHypothetical(PlanningEvenement problem) {
        solveRunner.prepareHypothetical(problem);
    }

    /** @see SolveRunner#solvePreparedUntilFeasible */
    public PlanningEvenement solvePreparedUntilFeasible(PlanningEvenement problem, long secondsLimitSecurite) {
        return solveRunner.solvePreparedUntilFeasible(problem, secondsLimitSecurite, solver -> {});
    }

    /** @see SolveRunner#solveCheck */
    public PlanningEvenement solveCheck(
            PlanningEvenement problem, long seconds, Consumer<Solver<PlanningEvenement>> onSolverReady) {
        return solveRunner.solveCheck(problem, seconds, onSolverReady);
    }

    /** @see SolveRunner#solvePreparedUntilFeasible */
    public PlanningEvenement solvePreparedUntilFeasible(
            PlanningEvenement problem, long secondsLimitSecurite, Consumer<Solver<PlanningEvenement>> onSolverReady) {
        return solveRunner.solvePreparedUntilFeasible(problem, secondsLimitSecurite, onSolverReady);
    }

    /** @see SolveRunner#prepareForAnalysis */
    void prepareForAnalysis(PlanningEvenement planning) {
        solveRunner.prepareForAnalysis(planning);
    }

    // --- Diagnostic: façade over PlanningDiagnosticService ------------------

    /** @see PlanningDiagnosticService#diagnosePersistedPlan() */
    public PlanningDiagnosticService.PlanningDiagnostic diagnosePersistedPlan() {
        return diagnosticService.diagnosePersistedPlan();
    }

    /** @see PlanningDiagnosticService#diagnose(PlanningEvenement) */
    public PlanningDiagnosticService.PlanningDiagnostic diagnose(PlanningEvenement solved) {
        return diagnosticService.diagnose(solved);
    }

    /**
     * The plan scored by the rules as they are written, with no preparation: no toggle, no weight — what a
     * report of the law needs, whatever the organiser switched off for the solver.
     */
    public dev.sylvain.planning.service.diagnostic.PlanningAnalysis analyze(PlanningEvenement plan) {
        return solverConfiguration.diagnosticService().analyze(plan);
    }
}
