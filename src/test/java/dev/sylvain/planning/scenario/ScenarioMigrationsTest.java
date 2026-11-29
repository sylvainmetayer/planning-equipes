package dev.sylvain.planning.scenario;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ScenarioMigrationsTest {

    private static Map<String, Object> document() {
        Map<String, Object> document = new LinkedHashMap<>();
        document.put("festival", Map.of("dateDebut", "2026-07-08"));
        return document;
    }

    @Test
    void theChainEndsAtTheVersionTheWriterProduces() {
        List<ScenarioMigrations.Link> chain = ScenarioMigrations.CHAIN;
        for (int i = 0; i < chain.size(); i++) {
            assertThat(chain.get(i).from()).isEqualTo(i + ScenarioMigrations.OLDEST_READ);
        }
        assertThat(chain.size() + ScenarioMigrations.OLDEST_READ).isEqualTo(ScenarioBinder.SCHEMA_VERSION);
    }

    @Test
    void v5ToV6RenamesTheDayTemplatesSectionInPlace() {
        Map<String, Object> document = document();
        List<Object> section = List.of(Map.of("nom", "Jour normal", "vacations", List.of(), "dates", List.of()));
        document.put("journeesTypes", section);
        document.put("stands", List.of());
        List<String> warnings = new java.util.ArrayList<>();

        Map<String, Object> converted = ScenarioMigrations.v5ToV6(document, warnings);

        assertThat(converted).doesNotContainKey("journeesTypes").containsEntry("gabarits", section);
        assertThat(List.copyOf(converted.keySet())).containsExactly("festival", "gabarits", "stands");
        assertThat(warnings).isEmpty();
    }

    @Test
    void v5ToV6KeepsTheTemplatesOfAFileCarryingBothKeysAndSaysSo() {
        Map<String, Object> document = document();
        document.put("journeesTypes", List.of("ancien"));
        document.put("gabarits", List.of("nouveau"));
        List<String> warnings = new java.util.ArrayList<>();

        Map<String, Object> converted = ScenarioMigrations.v5ToV6(document, warnings);

        assertThat(converted).doesNotContainKey("journeesTypes").containsEntry("gabarits", List.of("nouveau"));
        assertThat(warnings).singleElement().asString().contains("journeesTypes");
    }

    @Test
    void v6ToV7DropsTheBreakCoverageFlagOfShiftsAndTemplatesAndSaysSoOnce() {
        Map<String, Object> document = document();
        document.put(
                "creneaux",
                List.of(
                        Map.of("id", "C1", "heureDebut", "12:00", "couverturePause", true),
                        Map.of("id", "C2", "heureDebut", "14:00", "couverturePause", false),
                        Map.of("id", "C3", "heureDebut", "16:00")));
        document.put(
                "gabarits",
                List.of(Map.of(
                        "nom", "Jour", "vacations", List.of(Map.of("heureDebut", "12:00", "couverturePause", true)))));
        List<String> warnings = new java.util.ArrayList<>();

        Map<String, Object> converted = ScenarioMigrations.v6ToV7(document, warnings);

        assertThat(converted.toString()).doesNotContain("couverturePause");
        assertThat(warnings)
                .singleElement()
                .asString()
                .contains("couverturePause")
                .contains("2 créneau");
    }

    @Test
    void v6ToV7LeavesADocumentWithoutTheFlagUntouchedAndSilent() {
        List<String> warnings = new java.util.ArrayList<>();

        assertThat(ScenarioMigrations.v6ToV7(document(), warnings)).isEqualTo(document());
        assertThat(warnings).isEmpty();
    }

    @Test
    void v2ToV3MovesTheParameterSectionsUnderParametresAndDropsTheBudgetSayingSo() {
        Map<String, Object> document = document();
        document.put("parametresLegaux", Map.of("dureePauseMinutes", 30));
        document.put("parametresQualite", Map.of("joursConsecutifsMax", 5));
        document.put("parametresSolveur", Map.of("dureeResolutionSecondes", 400));
        List<String> warnings = new java.util.ArrayList<>();

        Map<String, Object> converted = ScenarioParametresLink.convert(document, warnings);

        assertThat(converted)
                .doesNotContainKeys("parametresLegaux", "parametresQualite", "parametresSolveur")
                .containsEntry(
                        "parametres",
                        Map.of(
                                "legal", Map.of("dureePauseMinutes", 30),
                                "organisation", Map.of("joursConsecutifsMax", 5)));
        // The budget is the instance's now (ADR 0110): never lost in silence.
        assertThat(warnings)
                .singleElement()
                .asString()
                .contains("parametresSolveur")
                .contains("SOLVER_SECONDS_LIMIT");
    }

    @Test
    void v2ToV3KeepsASectionTheFileAlreadyCarriesAndSaysWhatItDropped() {
        Map<String, Object> document = document();
        document.put("parametres", Map.of("legal", Map.of("dureePauseMinutes", 20)));
        document.put("parametresLegaux", Map.of("dureePauseMinutes", 30));
        List<String> warnings = new java.util.ArrayList<>();

        Map<String, Object> converted = ScenarioParametresLink.convert(document, warnings);

        assertThat(converted)
                .doesNotContainKey("parametresLegaux")
                .containsEntry("parametres", Map.of("legal", Map.of("dureePauseMinutes", 20)));
        assertThat(warnings).singleElement().asString().contains("parametresLegaux", "parametres.legal");
    }

    @Test
    void v2ToV3LeavesADocumentWithoutParameterSectionsAlone() {
        assertThat(ScenarioParametresLink.convert(document(), new java.util.ArrayList<>()))
                .isEqualTo(document());
    }

    @Test
    void v3ToV4ChangesNothingAndAFileWithoutLevelsReadsAsTheCatalogue() {
        Map<String, Object> document = document();
        document.put("contraintes", Map.of("poids", Map.of("equilibrerCharge", 25)));

        assertThat(ScenarioMigrations.v3ToV4(document, new java.util.ArrayList<>()))
                .isEqualTo(document);
    }

    @Test
    void migrateStampsTheCurrentVersionAndLeavesTheInputUntouched() {
        Map<String, Object> input = document();

        ScenarioMigrations.Migrated migrated = ScenarioMigrations.migrate(input, ScenarioMigrations.OLDEST_READ);

        assertThat(migrated.document()).containsEntry("schemaVersion", ScenarioBinder.SCHEMA_VERSION);
        assertThat(migrated.document()).containsKey("festival");
        assertThat(input).doesNotContainKey("schemaVersion");
    }

    @Test
    void aDocumentAlreadyCurrentSkipsEveryLink() {
        assertThat(ScenarioMigrations.migrate(document(), ScenarioBinder.SCHEMA_VERSION)
                        .warnings())
                .isEmpty();
    }

    private static final String HEAD = """
            schemaVersion: 7
            festival:
              dateDebut: 2026-07-01
            creneaux:
            - {id: C1, jour: 1, date: 2026-07-01, heureDebut: "09:00", heureFin: "12:00"}
            stands: []
            animateurs:
            - {id: A1, prenom: Alice, nom: Un, dateNaissance: 1990-01-01}
            """;

    /**
     * What 4.x converted on reading whatever the version went with the v1
     * reader in 5.0: a rule name 4.0 merged is no longer renamed by the chain,
     * so the file reaches the mapper with it, which refuses an unknown rule.
     */
    @Test
    void aRuleNameMergedInFourIsNoLongerRenamed() {
        Map<String, Object> document = document();
        document.put("contraintes", Map.of("desactivees", List.of("dureeQuotidienneMaxMineur")));

        ScenarioMigrations.Migrated migrated = ScenarioMigrations.migrate(document, ScenarioMigrations.OLDEST_READ);

        assertThat(migrated.document().get("contraintes")).isEqualTo(document.get("contraintes"));
        assertThat(migrated.warnings()).isEmpty();
    }

    /** A lock of a type 4.0 withdrew is refused by the binding, which lists the three types left. */
    @Test
    void aPlanSectionLockOfARetiredTypeIsRefused() {
        assertThatThrownBy(() -> ScenarioBinder.bind(HEAD + """
                plan:
                  affectations: []
                  verrous:
                  - {type: ANIMATEUR, animateurId: A1}
                """))
                .isInstanceOf(ScenarioFormatException.class)
                .hasMessageContaining("ANIMATEUR_CRENEAU");
    }

    /** A forced exception is refused by the binding, which lists the three types left. */
    @Test
    void aForcedAdHocExceptionIsRefused() {
        assertThatThrownBy(() -> ScenarioBinder.bind(HEAD + """
                contraintesAdHoc:
                - {id: I1, type: INDISPONIBILITE_FORCEE, animateurs: [A1], creneauId: C1}
                """))
                .isInstanceOf(ScenarioFormatException.class)
                .hasMessageContaining("INCOMPATIBILITE");
    }

    /** The key 4.0 renamed is an unknown field of the current format, not an alias. */
    @Test
    void theNinjaKeyOfATypologyIsRefused() {
        assertThatThrownBy(() -> ScenarioBinder.bind(HEAD + """
                typologies:
                - {id: JOKER, label: Joker, ninja: true}
                """))
                .isInstanceOf(ScenarioFormatException.class)
                .hasMessageContaining("ninja");
    }
}
