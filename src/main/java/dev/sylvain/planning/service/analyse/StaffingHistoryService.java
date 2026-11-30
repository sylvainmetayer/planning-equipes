package dev.sylvain.planning.service.analyse;

import dev.sylvain.planning.service.EditionContext;
import dev.sylvain.planning.service.analyse.StaffingAnalyzer.StaffingSummary;
import dev.sylvain.planning.service.analyse.StaffingHistoryAnalyzer.PastAbsence;
import dev.sylvain.planning.service.analyse.StaffingHistoryAnalyzer.StaffingHistory;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;

/**
 * The Besoin screen against the past editions — see
 * {@link StaffingHistoryAnalyzer}. Reads {@code mesure_edition} only: the
 * indicators each finished calcul left, and the realised each finished
 * edition froze. An edition outside the caller's rights is neither a
 * reference nor named: both lists are narrowed to the editions it may see.
 */
@ApplicationScoped
public class StaffingHistoryService {

    private final StaffingService staffingService;

    private final KpiHistoriqueService kpiHistoriqueService;

    private final RealisedHistoryRepository realisedHistory;

    private final EditionContext editionContext;

    @Inject
    public StaffingHistoryService(
            StaffingService staffingService,
            KpiHistoriqueService kpiHistoriqueService,
            RealisedHistoryRepository realisedHistory,
            EditionContext editionContext) {
        this.staffingService = staffingService;
        this.kpiHistoriqueService = kpiHistoriqueService;
        this.realisedHistory = realisedHistory;
        this.editionContext = editionContext;
    }

    public StaffingHistory history() {
        return history(staffingService.analyzeEdition());
    }

    /** On a need the caller has already computed, so it is not computed twice. */
    public StaffingHistory history(StaffingSummary summary) {
        List<PastAbsence> absences = realisedHistory.pastAbsences().stream()
                .filter(absence -> editionContext.visibleToCaller(absence.editionId()))
                .toList();
        return StaffingHistoryAnalyzer.analyze(
                summary, editionContext.editionIdCourant(), kpiHistoriqueService.pastCategories(), absences);
    }
}
