package dev.sylvain.planning.service.analyse;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.FenetreRepas;
import dev.sylvain.planning.domain.ParametresLegaux;
import dev.sylvain.planning.service.analyse.StaffingAnalyzer.ReferentielManquant;
import dev.sylvain.planning.service.analyse.StaffingAnalyzer.StaffingRules;
import dev.sylvain.planning.service.analyse.StaffingAnalyzer.StaffingSummary;
import dev.sylvain.planning.service.analyse.StaffingSimulator.Hypothesis;
import dev.sylvain.planning.service.analyse.StaffingSimulator.StaffingSimulation;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import dev.sylvain.planning.service.referentiel.TypologieItem;
import dev.sylvain.planning.service.solve.PlanningService;
import dev.sylvain.planning.service.solve.ProblemBuilder.Seats;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.concurrent.Semaphore;

/**
 * The staffing need of the current edition — what {@code GET /api/staffing}
 * and the MCP tool {@code consulter_besoin} both return, computed here once
 * so the two callers cannot drift (issue #416).
 *
 * <p>The seats come from the seat-only build, never from the problem a solve
 * would run on: that one refuses an edition without animateur, and the two
 * callers used to swallow the refusal and analyse an empty seat list, which
 * showed zero everywhere on a screen meant to be read before any animateur is
 * entered. Seats depend on the stands and the timeslots only; the animateurs
 * are what the bounds are then compared to, and their absence is reported by
 * name in {@link StaffingSummary#referentielsManquants()} rather than as a
 * zero.</p>
 */
@ApplicationScoped
public class StaffingService {

    private final PlanningService planningService;

    private final ReferenceDataService referenceDataService;

    private final StaffingAnalyzer staffingAnalyzer;

    @Inject
    public StaffingService(
            PlanningService planningService,
            ReferenceDataService referenceDataService,
            StaffingAnalyzer staffingAnalyzer) {
        this.planningService = planningService;
        this.referenceDataService = referenceDataService;
        this.staffingAnalyzer = staffingAnalyzer;
    }

    /** Never fails on an empty edition: this feeds read-only views a new user opens before entering anything. */
    public StaffingSummary analyzeEdition() {
        return analyze(planningService.buildSeatsFromReferenceData());
    }

    /** The same analysis on seats a caller has already built, so they are not built twice. */
    public StaffingSummary analyze(Seats seats) {
        List<Animateur> animateurs = referenceDataService.listAnimateurs();
        return staffingAnalyzer.analyze(
                seats.postes(),
                animateurs,
                referenceDataService.listTypologies(),
                rules(),
                StaffingAnalyzer.referentielsManquants(seats.stands(), seats.creneaux(), animateurs));
    }

    /**
     * The « Et si… » panel: the bounds under hypotheses, each alone and all
     * together, on copies of the seats and team — nothing is written, so it
     * answers while a solve runs.
     */
    public StaffingSimulation simulate(List<Hypothesis> hypotheses) {
        return StaffingSimulator.whileAlone(simulating, () -> simulateNow(hypotheses));
    }

    /** One simulation at a time on the instance (2 GB host): a second asker is turned away. */
    private final Semaphore simulating = new Semaphore(1);

    private StaffingSimulation simulateNow(List<Hypothesis> hypotheses) {
        Seats seats = planningService.buildSeatsFromReferenceData();
        List<TypologieItem> typologies = referenceDataService.listTypologies();
        StaffingRules rules = rules();
        List<Animateur> animateurs = referenceDataService.listAnimateurs();
        List<ReferentielManquant> manquants =
                StaffingAnalyzer.referentielsManquants(seats.stands(), seats.creneaux(), animateurs);
        return StaffingSimulator.simulate(
                seats,
                animateurs,
                hypotheses,
                inputs -> staffingAnalyzer.analyze(inputs.postes(), inputs.animateurs(), typologies, rules, manquants));
    }

    /**
     * The edition's rules the bounds are proved under. The cap on days in a
     * row counts only when it is held <b>hard</b>: a medium rule may be broken
     * by the solver, so it must not raise the number this screen tells the
     * organiser to recruit — the same reasoning as the meal windows below.
     */
    StaffingRules rules() {
        ParametresLegaux parametres = referenceDataService.getParametresLegaux();
        FeasibilityAnalyzer.ConsecutiveDaysRule jours = FeasibilityAnalyzer.ConsecutiveDaysRule.of(
                referenceDataService.getContraintesDesactivees(),
                referenceDataService.getNiveauxObligatoires(),
                referenceDataService.getParametresQualite());
        return new StaffingRules(
                parametres.getDureeHebdomadaireMaxMinutes(),
                parametres.dureePauseMinutes(false),
                parametres.getDureeHebdomadaireMaxMineurMinutes(),
                fenetresRepas(),
                jours != null && jours.hard() ? jours.cap() : null,
                !referenceDataService.getContraintesDesactivees().contains("plafondCreneauxParTypologie"),
                referenceDataService.getContraintesDesactivees().contains("reposQuotidienMinimal")
                        ? 0
                        : parametres.getReposQuotidienMinimalMinutes(),
                referenceDataService.getContraintesDesactivees().contains("travailContinuMax")
                        ? 0
                        : parametres.getDureeVacationMaxMinutes());
    }

    /**
     * The meal windows the floor must account for — none when
     * {@code coupureRepasObligatoire} is switched off for this edition. A rule
     * the solver is not asked to honour must not raise the number this screen
     * tells the organiser to recruit.
     */
    private List<FenetreRepas> fenetresRepas() {
        if (referenceDataService.getContraintesDesactivees().contains("coupureRepasObligatoire")) {
            return List.of();
        }
        return referenceDataService.fenetresRepas();
    }
}
