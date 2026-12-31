package dev.sylvain.planning.service.scenario;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** What the « Valider un scénario » report says, without a database: the stages of an import that write nothing. */
class ScenarioCheckTest {

    private static final String MINIMAL = """
            schemaVersion: 7
            festival:
              dateDebut: 2026-07-08
            creneaux:
              - id: J1
                date: 2026-07-08
                heureDebut: "09:00"
                heureFin: "13:00"
            stands:
              - id: S1
                nom: Stand 1
                typologiesProposees: [STRATEGIE]
                effectifMin: 1
                effectifMax: 2
            animateurs:
              - id: A1
                prenom: Alice
                nom: Durand
                dateNaissance: 2000-01-01
                competences:
                  STRATEGIE: AUTONOME
            """;

    @Test
    void aWellFormedFileIsValidWithoutWarning() {
        ScenarioCheck.Report report = ScenarioCheck.check(MINIMAL);

        assertThat(report.erreurs()).isEmpty();
        assertThat(report.avertissements()).isEmpty();
    }

    /** A seat naming a stand the file does not define: the import refused it, the report now says so too. */
    @Test
    void aBrokenReferenceIsAnErrorAsAtTheImport() {
        ScenarioCheck.Report report = ScenarioCheck.check(MINIMAL + """
                postes:
                  - id: P1
                    standId: S-ABSENT
                    creneauId: J1
                """);

        assertThat(report.erreurs()).singleElement().asString().contains("S-ABSENT");
    }

    /** A file that stops before its last mandatory sections: refused, and said likely cut. */
    @Test
    void aFileStoppingBeforeItsMandatorySectionsIsSaidTruncated() {
        ScenarioCheck.Report report = ScenarioCheck.check(MINIMAL.substring(0, MINIMAL.indexOf("stands:")));

        assertThat(report.erreurs())
                .contains("stands: obligatoire, absent du fichier.", "animateurs: obligatoire, absent du fichier.");
        assertThat(report.avertissements())
                .singleElement()
                .asString()
                .contains("après la section « creneaux »", "« stands », « animateurs »", "tronqué");
    }

    @Test
    void anEmptyFileSaysSo() {
        assertThat(ScenarioCheck.check("  ").erreurs()).containsExactly("Le fichier est vide.");
    }

    /**
     * What the screen calls valid, the import accepts: every shipped scenario passes the whole report,
     * and names no rule the catalogue does not know — the import leaves such a name out with a
     * warning only, so a typo in a shipped file would otherwise go unnoticed.
     */
    @Test
    void everyBundledScenarioPassesTheWholeCheck() throws IOException {
        for (Path scenario : ScenariosLivres.all()) {
            ScenarioCheck.Report report = ScenarioCheck.check(Files.readString(scenario));
            assertThat(report.erreurs()).as(scenario.getFileName().toString()).isEmpty();
            assertThat(report.avertissements())
                    .as(scenario.getFileName().toString())
                    .noneMatch(warning -> warning.startsWith(ScenarioDomainMapper.UNKNOWN_RULES));
        }
    }

    @Test
    void aRuleTheCatalogueDoesNotKnowIsWarnedAbout() {
        ScenarioCheck.Report report = ScenarioCheck.check(MINIMAL + """
                contraintes:
                  desactivees: [regleInconnue]
                """);

        assertThat(report.erreurs()).isEmpty();
        assertThat(report.avertissements())
                .singleElement()
                .asString()
                .startsWith(ScenarioDomainMapper.UNKNOWN_RULES)
                .contains("regleInconnue");
    }

    /** A code given to two rows of a coded referential used to fail on the unique index: refused by name now. */
    @Test
    void aCodeGivenToTwoEmplacementsIsRefused() {
        assertDuplicateCode("""
                emplacements:
                  - {id: E1, nom: Nord, code: PLACE}
                  - {id: E2, nom: Sud, code: PLACE}
                """, "PLACE", "E1", "E2");
    }

    @Test
    void aCodeGivenToTwoStandsIsRefused() {
        String stands = MINIMAL.replace("    nom: Stand 1\n", "    nom: Stand 1\n    code: ST\n");
        String second = """
                  - id: S2
                    nom: Stand 2
                    code: ST
                    typologiesProposees: [STRATEGIE]
                    effectifMin: 1
                    effectifMax: 2
                animateurs:
                """;
        ScenarioCheck.Report report = ScenarioCheck.check(stands.replace("animateurs:\n", second));

        assertThat(report.erreurs()).singleElement().asString().contains("ST", "S1", "S2");
    }

    @Test
    void aCodeGivenToTwoTypologiesIsRefused() {
        assertDuplicateCode("""
                typologies:
                  - {id: T1, label: Un, code: CODE}
                  - {id: T2, label: Deux, code: CODE}
                """, "CODE", "T1", "T2");
    }

    private static void assertDuplicateCode(String section, String code, String first, String second) {
        ScenarioCheck.Report report = ScenarioCheck.check(MINIMAL + section);

        assertThat(report.erreurs()).singleElement().asString().contains(code, first, second);
    }

    /** A shipped file without its final line break would warn « dernière ligne » once imported as a file. */
    @Test
    void everyBundledScenarioEndsWithALineBreak() throws IOException {
        for (Path scenario : ScenariosLivres.all()) {
            assertThat(Files.readString(scenario))
                    .as(scenario.getFileName().toString())
                    .endsWith("\n");
        }
    }
}
