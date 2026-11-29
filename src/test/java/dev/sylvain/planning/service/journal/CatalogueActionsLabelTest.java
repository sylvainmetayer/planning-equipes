package dev.sylvain.planning.service.journal;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** What a journal line says on screen, including for an action 5.0 can no longer write. */
class CatalogueActionsLabelTest {

    @Test
    void aCurrentActionSaysItsLabel() {
        assertThat(CatalogueActions.label("PHASE_CHANGEE")).isEqualTo("Phase de l'édition changée");
    }

    @Test
    void aRetiredActionKeepsItsLabelAndLeavesTheInventory() {
        assertThat(CatalogueActions.label("GEL_POSE")).isEqualTo("Gel du référentiel posé");
        assertThat(CatalogueActions.actions()).doesNotContainKey("GEL_POSE");
    }

    @Test
    void anUnknownCodeIsShownAsIs() {
        assertThat(CatalogueActions.label("JAMAIS_VU")).isEqualTo("JAMAIS_VU");
    }
}
