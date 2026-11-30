package dev.sylvain.planning.service.referentiel;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.service.referentiel.WarningTarget.TargetScreen;
import java.util.List;
import org.junit.jupiter.api.Test;

class WarningTargetTest {

    @Test
    void everyWarningTypeLeadsSomewhereAndCarriesItsRows() {
        for (TypeAvertissement type : TypeAvertissement.values()) {
            Avertissement avertissement = Avertissement.of(type, "x", List.of("7"));
            assertThat(avertissement.targets()).as(type.name()).isNotEmpty();
            assertThat(avertissement.targets())
                    .as(type.name())
                    .anyMatch(target -> target.ids().contains("7"));
        }
    }

    @Test
    void aMinorLeadsToTheAdultsOnlyStandsAndToTheirLocks() {
        Avertissement avertissement = Avertissement.of(TypeAvertissement.MINEUR_PENDANT_EVENEMENT, "x", List.of("A1"));

        assertThat(avertissement.targets())
                .extracting(WarningTarget::screen)
                .contains(TargetScreen.STANDS_RESERVE_MAJEURS, TargetScreen.VERROUILLAGES_ANIMATEURS);
        assertThat(avertissement.targets())
                .filteredOn(t -> t.screen() == TargetScreen.VERROUILLAGES_ANIMATEURS)
                .singleElement()
                .satisfies(t -> assertThat(t.ids()).containsExactly("A1"));
    }
}
