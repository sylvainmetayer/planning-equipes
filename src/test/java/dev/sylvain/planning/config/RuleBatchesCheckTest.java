package dev.sylvain.planning.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import org.junit.jupiter.api.Test;

class RuleBatchesCheckTest {

    @Test
    void settingsKeptForNamesTheCatalogueDoesNotKnowAreNamedWithoutAssumingABatch() {
        String warning = RuleBatchesCheck.orphanWarning(
                Set.of("regleRetiree", "posteDoitEtrePourvu"), Set.of("posteDoitEtrePourvu"));

        assertThat(warning)
                .contains("regleRetiree", "que le catalogue ne connaît pas", "si elles viennent d'un lot")
                .doesNotContain("posteDoitEtrePourvu");
    }

    @Test
    void noOrphanNoWarning() {
        assertThat(RuleBatchesCheck.orphanWarning(Set.of("a"), Set.of("a", "b")))
                .isNull();
        assertThat(RuleBatchesCheck.orphanWarning(Set.of(), Set.of())).isNull();
    }
}
