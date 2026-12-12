package dev.sylvain.planning.service.scenario;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.sylvain.planning.scenario.dto.ContraintesDto;
import dev.sylvain.planning.service.BusinessError;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * A {@code contraintes} section names the rules of the catalogue and nothing
 * else: the 3.x hard run form and the names 4.0 merged or retired, read as
 * aliases through the 4.x, are refused since 5.0 like any unknown rule —
 * wherever the section names them.
 */
class RetiredRuleNamesMappingTest {

    private static final String RULE = "maxJoursConsecutifsTravailles";

    @ParameterizedTest
    @ValueSource(
            strings = {
                "maxJoursConsecutifsTravaillesDur",
                "dureeQuotidienneMaxMineur",
                "reposHebdomadaireMineur",
                "affectationForcee"
            })
    void aNameMergedOrRetiredInFourIsRefusedWhereverItIsWritten(String old) {
        for (ContraintesDto section : List.of(
                new ContraintesDto(List.of(old), List.of(), Map.of(), null),
                new ContraintesDto(List.of(), List.of(old), Map.of(), null),
                new ContraintesDto(List.of(), List.of(), Map.of(old, 3), null),
                new ContraintesDto(List.of(), List.of(), Map.of(), Map.of(old, "OBLIGATOIRE")))) {
            assertThatThrownBy(() -> ScenarioDomainMapper.contraintes(section))
                    .isInstanceOf(BusinessError.Invalid.class)
                    .hasMessageContaining(old)
                    .hasMessageContaining("n'est pas une contrainte du catalogue")
                    .hasMessageContaining("RULE_BATCHES_DIR");
        }
    }

    @org.junit.jupiter.api.Test
    void theRunOfDaysIsMadeObligatoireByItsLevel() {
        assertThat(ScenarioDomainMapper.contraintes(
                                new ContraintesDto(List.of(), List.of(RULE), Map.of(), Map.of(RULE, "OBLIGATOIRE")))
                        .orElseThrow()
                        .obligatoires())
                .containsEntry(RULE, true);
    }
}
