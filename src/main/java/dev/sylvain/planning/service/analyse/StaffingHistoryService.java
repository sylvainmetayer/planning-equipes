package dev.sylvain.planning.service.analyse;

import dev.sylvain.planning.service.EditionContext;
import dev.sylvain.planning.service.analyse.StaffingAnalyzer.StaffingSummary;
import dev.sylvain.planning.service.analyse.StaffingHistoryAnalyzer.StaffingHistory;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/**
 * The Besoin screen against the past editions — see
 * {@link StaffingHistoryAnalyzer}. Reads {@code mesure_edition} only: the
 * indicators each finished calcul left.
 */
@ApplicationScoped
public class StaffingHistoryService {

    private final StaffingService staffingService;

    private final KpiHistoriqueService kpiHistoriqueService;

    private final EditionContext editionContext;

    @Inject
    public StaffingHistoryService(
            StaffingService staffingService, KpiHistoriqueService kpiHistoriqueService, EditionContext editionContext) {
        this.staffingService = staffingService;
        this.kpiHistoriqueService = kpiHistoriqueService;
        this.editionContext = editionContext;
    }

    public StaffingHistory history() {
        return history(staffingService.analyzeEdition());
    }

    /** On a need the caller has already computed, so it is not computed twice. */
    public StaffingHistory history(StaffingSummary summary) {
        return StaffingHistoryAnalyzer.analyze(
                summary, editionContext.editionIdCourant(), kpiHistoriqueService.pastCategories());
    }
}
