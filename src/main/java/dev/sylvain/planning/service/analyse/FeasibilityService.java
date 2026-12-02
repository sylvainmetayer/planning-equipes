package dev.sylvain.planning.service.analyse;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.ContrainteAdHoc;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.PastHorizon;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.service.EditionReadCache;
import dev.sylvain.planning.service.analyse.FeasibilityAnalyzer.FeasibilityReport;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import dev.sylvain.planning.service.solve.PlanningPersistenceService;
import dev.sylvain.planning.service.solve.PlanningService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Objects;

/**
 * The pre-solve feasibility check of the current edition, on the referential
 * as it stands — what {@code GET /api/feasibility}, the home screen and the
 * MCP diagnostic read — kept by {@link EditionReadCache} while nothing it reads
 * has moved.
 *
 * <p>Créneaux are read from the active group only, like a solve builds its
 * problem; stands come resolved, since the check decides which are open on a
 * timeslot; the ad hoc constraints and the locks come along for the deadlocks
 * they can make. The seats of the persisted plan are read only when a lock
 * exists, with the horizon of the frozen past (ADR 0044) alongside them.</p>
 */
@ApplicationScoped
public class FeasibilityService {

    private final ReferenceDataService referenceDataService;

    private final FeasibilityAnalyzer analyzer;

    private final PlanningPersistenceService persistence;

    /** For {@code pastHorizon()} alone; no solve is started here. */
    private final PlanningService planningService;

    private final EditionReadCache cache;

    @Inject
    public FeasibilityService(
            ReferenceDataService referenceDataService,
            FeasibilityAnalyzer analyzer,
            PlanningPersistenceService persistence,
            PlanningService planningService,
            EditionReadCache cache) {
        this.referenceDataService = referenceDataService;
        this.analyzer = analyzer;
        this.persistence = persistence;
        this.planningService = planningService;
        this.cache = cache;
    }

    /** The check of the current edition, every source read now (or kept). */
    public FeasibilityReport report() {
        EditionReadCache.State state = cache.state();
        List<Creneau> creneaux = referenceDataService.listCreneaux();
        PastHorizon horizon = planningService.pastHorizon();
        return cache.get(
                "feasibility",
                state,
                horizonKey(horizon, creneaux),
                () -> analyze(
                        referenceDataService.listAnimateurs(),
                        referenceDataService.listSolvedStands(),
                        creneaux,
                        referenceDataService.listContraintesAdHoc(),
                        horizon));
    }

    /**
     * The same check on lists the caller already read, after taking {@code state}.
     *
     * @param state read before every list
     */
    public FeasibilityReport report(
            EditionReadCache.State state,
            List<Animateur> animateurs,
            List<Stand> stands,
            List<Creneau> creneaux,
            List<ContrainteAdHoc> contraintes) {
        PastHorizon horizon = planningService.pastHorizon();
        return cache.get(
                "feasibility",
                state,
                horizonKey(horizon, creneaux),
                () -> analyze(animateurs, stands, creneaux, contraintes, horizon));
    }

    /**
     * What of the horizon the check depends on: whether a timeslot has started
     * is decided by its date alone, unless it is dated today — only then does
     * the time of day matter. Keying on the full horizon whatever the grid
     * would keep a result for one second at most.
     */
    static Object horizonKey(PastHorizon horizon, List<Creneau> creneaux) {
        if (horizon == null) {
            return null;
        }
        boolean today = creneaux.stream().anyMatch(creneau -> Objects.equals(creneau.getDate(), horizon.today()));
        return today ? horizon : horizon.today();
    }

    private FeasibilityReport analyze(
            List<Animateur> animateurs,
            List<Stand> stands,
            List<Creneau> creneaux,
            List<ContrainteAdHoc> contraintes,
            PastHorizon horizon) {
        return analyzer.analyze(
                animateurs,
                stands,
                creneaux,
                contraintes,
                FeasibilityAnalyzer.encadrementMineursActif(referenceDataService.getContraintesDesactivees()),
                FeasibilityAnalyzer.ConsecutiveDaysRule.of(
                        referenceDataService.getContraintesDesactivees(),
                        referenceDataService.getNiveauxObligatoires(),
                        referenceDataService.getParametresQualite()),
                new FeasibilityAnalyzer.PlanContext(horizon, persistence::loadEmployedByDay));
    }
}
