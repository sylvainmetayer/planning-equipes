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
 * wherever the section names them. Any other unknown name — the rule of a
 * batch whose jar is not loaded (ADR 0152) — is left out with a warning.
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
                    .hasMessageContaining("n'est pas une contrainte du catalogue");
        }
    }

    @org.junit.jupiter.api.Test
    void anUnknownNameIsLeftOutWithAWarningWhereverItIsWritten() {
        String unknown = "eviterJourneeIsolee";
        for (ContraintesDto section : List.of(
                new ContraintesDto(List.of(unknown, RULE), List.of(), Map.of(), null),
                new ContraintesDto(List.of(), List.of(unknown), Map.of(), null),
                new ContraintesDto(List.of(), List.of(), Map.of(unknown, 3), null),
                new ContraintesDto(List.of(), List.of(), Map.of(), Map.of(unknown, "OBLIGATOIRE")))) {
            ScenarioYamlReader.ContraintesScenario read =
                    ScenarioDomainMapper.contraintes(section).orElseThrow();
            assertThat(read.desactivees()).doesNotContain(unknown);
            assertThat(read.activees()).isEmpty();
            assertThat(read.poids()).isEmpty();
            assertThat(read.obligatoires()).isEmpty();
            assertThat(ScenarioDomainMapper.unknownRulesWarning(section))
                    .hasValueSatisfying(warning -> assertThat(warning)
                            .contains("« " + unknown + " »", "n'est pas importé", "RULE_BATCHES_DIR")
                            .doesNotContain(RULE));
        }
        assertThat(ScenarioDomainMapper.unknownRulesWarning(new ContraintesDto(List.of(RULE), null, null, null)))
                .isEmpty();
    }

    @org.junit.jupiter.api.Test
    void aFileNamingAnUnknownRuleChecksWithAWarningInsteadOfAnError() {
        ScenarioCheck.Report report = ScenarioCheck.check("""
                schemaVersion: 7
                contraintes:
                  poids:
                    eviterJourneeIsolee: 4
                """);

        assertThat(report.erreurs()).noneMatch(e -> e.contains("eviterJourneeIsolee"));
        assertThat(report.avertissements()).anyMatch(a -> a.contains("« eviterJourneeIsolee »"));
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
