package dev.sylvain.planning.service.analyse;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class KpiHistoriqueServiceTest {

    @Test
    void aFailingNeedsAnalysisCostsTheRowItsCategoriesAndNothingElse() {
        assertThat(KpiHistoriqueService.categoriesOrNull(() -> {
                    throw new IllegalStateException("analysis down");
                }))
                .isNull();
    }

    @Test
    void aWorkingNeedsAnalysisKeepsItsCategories() {
        assertThat(KpiHistoriqueService.categoriesOrNull(List::of)).isEmpty();
    }
}
