package dev.sylvain.planning.scenario;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import dev.sylvain.planning.scenario.dto.ScenarioDto;
import dev.sylvain.planning.service.scenario.ScenariosLivres;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The binder accepts every scenario the application ships, and refuses what
 * the hand-written parser used to swallow.
 */
class ScenarioBinderTest {

    @Test
    void everyBundledScenarioBinds() throws IOException {
        List<Path> scenarios = ScenariosLivres.all();
        assertThat(scenarios).as("les scénarios livrés doivent être trouvés").isNotEmpty();

        for (Path scenario : scenarios) {
            ScenarioDto dto = ScenarioBinder.bind(Files.readString(scenario));
            assertThat(dto.festival())
                    .as(scenario.getFileName() + " : section festival")
                    .isNotNull();
        }
    }

    /**
     * The shipped corpus is written in the current format, and the format of
     * 3.x it was once written in is refused: the same file without its
     * {@code schemaVersion}, or declaring 1, names the 4.x as the way through.
     */
    @Test
    void everyBundledScenarioIsCurrentAndRefusedAsTheFormatOfThreeX() throws IOException {
        String current = "\nschemaVersion: " + ScenarioBinder.SCHEMA_VERSION + "\n";
        for (Path scenario : ScenariosLivres.all()) {
            String file = "\n" + Files.readString(scenario);
            assertThat(file).as(scenario.getFileName() + " : format courant").contains(current);
            assertThat(ScenarioBinder.bindWithWarnings(file).warnings())
                    .as(scenario.getFileName().toString())
                    .isEmpty();

            for (String old : new String[] {"\n", "\nschemaVersion: 1\n"}) {
                assertThatThrownBy(() -> ScenarioBinder.bind(file.replace(current, old)))
                        .as(scenario.getFileName().toString())
                        .isInstanceOf(ScenarioFormatException.class)
                        .hasMessageContaining("format de la 3.x")
                        .hasMessageContaining("4.x");
            }
        }
    }

    /**
     * Stands and animateurs are asserted on the hand-written fixtures only: the
     * extreme cases shipped alongside them are degenerate on purpose — one has
     * no animateur at all, another no créneau — and that is what they test.
     */
    @Test
    void everyHandWrittenScenarioCarriesStandsAndAnimateurs() throws IOException {
        for (Path scenario : ScenariosLivres.references()) {
            ScenarioDto dto = ScenarioBinder.bind(Files.readString(scenario));
            assertThat(dto.animateurs())
                    .as(scenario.getFileName() + " : animateurs")
                    .isNotEmpty();
            assertThat(dto.stands()).as(scenario.getFileName() + " : stands").isNotEmpty();
        }
    }

    /**
     * The coercions of YAML 1.1, on the file that carries them: an unquoted
     * date resolves to a {@code java.util.Date} and an unquoted hour to a
     * sexagesimal number. Neither reaches a plain date deserialiser intact.
     */
    @Test
    void yamlOneOneScalarsAreAccepted() throws IOException {
        ScenarioDto dto = ScenarioBinder.bind(Files.readString(Path.of("src/main/resources/scenarios/scenario.yml")));

        assertThat(dto.festival().dateDebut()).isNotNull();
        assertThat(dto.creneaux().get(0).heureDebut()).isNotNull();
        assertThat(dto.animateurs().get(0).dateNaissance()).isNotNull();
    }

    /**
     * The behaviour change this unification carries: a mistyped key used to be
     * dropped in silence, so a scenario could pin {@code parametresSolveur} and
     * see the solve run on the database's values instead.
     */
    @Test
    void anUnknownKeyIsRefusedByName() throws IOException {
        String scenario = Files.readString(Path.of("src/main/resources/scenarios/scenario.yml"));

        assertThatThrownBy(() -> ScenarioBinder.bind(scenario + "\nparametresSolveurs: {}\n"))
                .isInstanceOf(ScenarioFormatException.class)
                .hasMessageContaining("parametresSolveurs")
                .hasMessageContaining("la racine du fichier");
    }

    @Test
    void anUnknownKeyDeepInTheFileNamesItsPath() throws IOException {
        String scenario = Files.readString(Path.of("src/main/resources/scenarios/scenario.yml"))
                .replaceFirst("(?m)^  - id: A1$", "  - id: A1\n    prenomm: coquille");

        assertThatThrownBy(() -> ScenarioBinder.bind(scenario))
                .isInstanceOf(ScenarioFormatException.class)
                .hasMessageContaining("prenomm")
                .hasMessageContaining("animateurs");
    }

    @Test
    void aDocumentThatIsNotAMappingSaysSo() {
        assertThatThrownBy(() -> ScenarioBinder.bind("- juste une liste\n"))
                .isInstanceOf(ScenarioFormatException.class)
                .hasMessageContaining("mapping attendu");
    }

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
                plages:
                  - date: 2026-07-08
                    mode: OUVERTURE
                    heureDebut: "10:00"
                    heureFin: "12:00"
            animateurs: []
            """;

    /**
     * A section written as a scalar names the section and the shape it
     * should have — the sentence the hand-written reader used to give, which
     * #452 had replaced by Jackson's « Cannot deserialize value of type
     * `java.util.ArrayList<…>` ».
     */
    @Test
    void aMalformedSectionNamesTheKeyAndTheExpectedShape() {
        String scalarCreneaux = MINIMAL.replaceFirst("(?s)creneaux:.*?stands:", "creneaux: pas-une-liste\nstands:");
        String scalarFestival = MINIMAL.replace("festival:\n  dateDebut: 2026-07-08", "festival: pas-un-bloc");

        assertThatThrownBy(() -> ScenarioBinder.bind(scalarCreneaux))
                .isInstanceOf(ScenarioFormatException.class)
                .hasMessageContaining("« creneaux » doit être une liste")
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain("java."));

        assertThatThrownBy(() -> ScenarioBinder.bind(scalarFestival))
                .isInstanceOf(ScenarioFormatException.class)
                .hasMessageContaining("« festival » doit être un bloc de champs");
    }

    /** An empty {@code heureFin} means « until closing », as the hand-written reader read it. */
    @Test
    void uneHeureDeFinVideVeutDireJusquALaFermeture() {
        ScenarioDto scenario = ScenarioBinder.bind(MINIMAL.replace("heureFin: \"12:00\"", "heureFin: \"\""));

        assertThat(scenario.stands().get(0).plages().get(0).heureFin()).isNull();
    }

    /** A bad hour deep in a stand says where it is: sixty-five stands is a lot to reread. */
    @Test
    void anInvalidHourNamesItsPath() {
        String badHour = MINIMAL.replace("heureFin: \"12:00\"", "heureFin: \"25:00\"");

        assertThatThrownBy(() -> ScenarioBinder.bind(badHour))
                .isInstanceOf(ScenarioFormatException.class)
                .hasMessageContaining("stands[0].plages[0].heureFin")
                .hasMessageContaining("25:00");
    }

    /**
     * A year typed where a date was expected is refused, not read as an epoch.
     *
     * <p>Binding through {@code convertValue} used to turn SnakeYAML's date
     * into a number of milliseconds, which made {@code dateNaissance: 1990}
     * indistinguishable from a date and bound it to <b>1970-01-01</b> — handing
     * the legal constraints a 56-year-old where a minor had been declared. The
     * hand-written reader refused it; the binder does now too.</p>
     */
    @Test
    void unEntierNEstPasUneDate() throws IOException {
        String scenario = Files.readString(Path.of("src/main/resources/scenarios/scenario.yml"))
                .replaceFirst("dateNaissance: [0-9-]+", "dateNaissance: 1990");

        assertThatThrownBy(() -> ScenarioBinder.bind(scenario))
                .isInstanceOf(ScenarioFormatException.class)
                .hasMessageContaining("2026-08-17");
    }

    /**
     * And the same for an hour, for the reason {@link ScenarioYaml} exists:
     * {@code 9:30} used to resolve to the number 570 and be read as 00:09:30.
     */
    @Test
    void uneHeureSurDeuxPartiesEstLueCommeElleEstEcrite() throws IOException {
        String scenario = Files.readString(Path.of("src/main/resources/scenarios/scenario.yml"))
                .replaceFirst("heureDebut: \"?[0-9:]+\"?", "heureDebut: 9:30");

        assertThat(ScenarioBinder.bind(scenario).creneaux().get(0).heureDebut())
                .isEqualTo(java.time.LocalTime.of(9, 30));
    }

    /**
     * The binder carries its own alias limit, and it is not the reader's: a
     * test that goes through the reader would leave this one uncovered, and
     * the two would drift apart on the day one is raised.
     */
    @Test
    void unDocumentAvecPlusDeCinquanteAliasSeLie() throws IOException {
        String scenario = Files.readString(Path.of("src/main/resources/scenarios/scenario.yml"));
        StringBuilder added = new StringBuilder();
        for (int i = 0; i < 60; i++) {
            added.append("  - id: ALIAS")
                    .append(i)
                    .append(System.lineSeparator())
                    .append("    email: alias")
                    .append(i)
                    .append("@example.test")
                    .append(System.lineSeparator())
                    .append("    prenom: Alias")
                    .append(System.lineSeparator())
                    .append("    nom: Test")
                    .append(System.lineSeparator())
                    .append("    dateNaissance: 2000-01-01")
                    .append(System.lineSeparator())
                    .append("    manager: false")
                    .append(System.lineSeparator())
                    .append("    competences:")
                    .append(System.lineSeparator())
                    .append("      STRATEGIE: AUTONOME")
                    .append(System.lineSeparator())
                    .append("    joursIndisponibles: ")
                    .append(i == 0 ? "&jours []" : "*jours")
                    .append(System.lineSeparator());
        }
        // Added at the head of the existing list: what SnakeYAML anchors and
        // then aliases is one shared list instance, not a count of animateurs.
        String withAliases = scenario.replace(
                "animateurs:" + System.lineSeparator(), "animateurs:" + System.lineSeparator() + added);

        assertThat(ScenarioBinder.bind(withAliases).animateurs()).hasSize(63);
    }

    /**
     * Seven nested lists of ten aliases each: 70 aliases, far under the alias
     * limit, standing for ten million nodes once resolved. Walked as a tree it
     * held six cores and the whole heap of a 2 GB instance for 25 seconds
     * before an OutOfMemoryError; it is refused before anything walks it.
     */
    @Test
    void anAliasExpansionBombIsRefusedBeforeBinding() {
        StringBuilder bomb = new StringBuilder("a0: &a0 [lol]\n");
        for (int i = 1; i <= 7; i++) {
            bomb.append("a").append(i).append(": &a").append(i).append(" [");
            for (int j = 0; j < 10; j++) {
                bomb.append(j == 0 ? "" : ", ").append("*a").append(i - 1);
            }
            bomb.append("]\n");
        }
        bomb.append("animateurs: *a7\n");

        assertTimeoutPreemptively(
                Duration.ofSeconds(10),
                () -> assertThatThrownBy(() -> ScenarioBinder.bind(bomb.toString()))
                        .isInstanceOf(ScenarioFormatException.class)
                        .hasMessageContaining("alias"));
    }

    /** A list that contains itself has no tree form at all: refused, not a stack overflow. */
    @Test
    void aSelfContainingAliasIsRefused() {
        assertThatThrownBy(() -> ScenarioBinder.bind("schemaVersion: 7\nanimateurs: &a [*a]\n"))
                .isInstanceOf(ScenarioFormatException.class)
                .hasMessageContaining("alias");
    }

    /**
     * The two sections the découpage owned are refused by name, whatever their
     * spelling, and the message says what to write instead. Ignoring them would
     * be worse than refusing: a grid of day-long opening amplitudes would
     * import as day-long vacations without a word.
     */
    @Test
    void lesSectionsDuDecoupageRetireSontRefuseesParLeurNom() throws IOException {
        String scenario = Files.readString(Path.of("src/main/resources/scenarios/scenario.yml"));
        assertThat(scenario).doesNotContain("decoupageAuto").doesNotContain("parametresDecoupage");

        for (String section : List.of(
                "\ndecoupageAuto: {}\n",
                "\ndecoupageAuto:\n",
                "\ndecoupageAuto: false\n",
                "\ndecoupageAuto:\n  groupeSourceNom: A\n")) {
            assertThatThrownBy(() -> ScenarioBinder.bind(scenario + section))
                    .as(section)
                    .isInstanceOf(ScenarioFormatException.class)
                    .hasMessageContaining("decoupageAuto")
                    .hasMessageContaining("gabarits");
        }
        assertThatThrownBy(() ->
                        ScenarioBinder.bind(scenario + "\nparametresDecoupage:\n  dureeVacationCibleMinutes: 240\n"))
                .isInstanceOf(ScenarioFormatException.class)
                .hasMessageContaining("parametresDecoupage")
                .hasMessageContaining("dureeVacationMaxMinutes");
    }

    /**
     * Criterion 8 of issue #32, and the same reason as the découpage: the four
     * pause keys ADR 0048 retires are refused <b>by name</b>, with what
     * replaces them. A file verified under a mode where the break had to be a
     * hole would otherwise be judged in silence under a rule that accepts a
     * relay, and its author would find out from the solver.
     */
    @Test
    void removedPauseKeysAreRefusedByNameWithTheirReplacement() throws IOException {
        String scenario = Files.readString(Path.of("src/main/resources/scenarios/scenario.yml"));
        assertThat(scenario).doesNotContain("pauseSurPoste").doesNotContain("pauseMinimaleEntreVacations");

        for (Map.Entry<String, String> cle : Map.of(
                        "pauseSurPoste: true", "dureePauseMinutes",
                        "pauseMinimaleEntreVacationsMinutes: 0", "pauseMinimaleEntreVacations",
                        "dureePauseMajeurMinutes: 30", "dureePauseMinutes",
                        "dureePauseMineurMinutes: 30", "L3162-3")
                .entrySet()) {
            String withRemovedKey = scenario + "\nparametres:\n  legal:\n    " + cle.getKey() + "\n";
            assertThatThrownBy(() -> ScenarioBinder.bind(withRemovedKey))
                    .as(cle.getKey())
                    .isInstanceOf(ScenarioFormatException.class)
                    .hasMessageContaining(cle.getKey().substring(0, cle.getKey().indexOf(':')))
                    .hasMessageContaining(cle.getValue());
        }

        // The key that stays is read, not refused.
        assertThat(ScenarioBinder.bind(scenario + "\nparametres:\n  legal:\n    dureePauseMinutes: 45\n")
                        .parametresLegaux()
                        .dureePauseMinutes())
                .isEqualTo(45);
    }

    private static String versioned(String version) {
        return MINIMAL.replace("schemaVersion: 7\n", version);
    }

    @Test
    void anOlderVersionStillReadIsConvertedToTheCurrentOne() {
        assertThat(MINIMAL).startsWith("schemaVersion: 7\n");
        for (int version = ScenarioMigrations.OLDEST_READ; version <= ScenarioBinder.SCHEMA_VERSION; version++) {
            ScenarioBinder.Bound bound = ScenarioBinder.bindWithWarnings(versioned("schemaVersion: " + version + "\n"));
            assertThat(bound.scenario().schemaVersion()).isEqualTo(ScenarioBinder.SCHEMA_VERSION);
            assertThat(bound.warnings()).isEmpty();
        }
    }

    /** The format of 3.x — no key, or 1 — was read through the 4.x and is refused since 5.0, with the way through. */
    @Test
    void theFormatOfThreeXIsRefusedWithTheWayToConvertIt() {
        for (String version : new String[] {"", "schemaVersion: 1\n", "schemaVersion: null\n"}) {
            assertThatThrownBy(() -> ScenarioBinder.bind(versioned(version)))
                    .as(version)
                    .isInstanceOf(ScenarioFormatException.class)
                    .hasMessageContaining("format de la 3.x")
                    .hasMessageContaining("Importez-le dans une 4.x")
                    .hasMessageContaining("schemaVersion: 7");
        }
    }

    @Test
    void aNewerSchemaVersionIsRefusedWithAClearMessage() {
        assertThatThrownBy(() -> ScenarioBinder.bind(versioned("schemaVersion: 8\nclefDuFutur: 1\n")))
                .isInstanceOf(ScenarioFormatException.class)
                .hasMessageContaining("plus récent")
                .hasMessageNotContaining("Champ inconnu");
    }

    @Test
    void aHugeSchemaVersionIsNewerNotAJacksonError() {
        assertThatThrownBy(() -> ScenarioBinder.bind(versioned("schemaVersion: 4294967297\n")))
                .isInstanceOf(ScenarioFormatException.class)
                .hasMessageContaining("plus récent");
    }

    @Test
    void anythingButAnIntegerUpToTheCurrentVersionIsRefused() {
        for (String value :
                new String[] {"\"2\"", "'99'", "1.9", "1.0", "0", "-5", "-18446744073709551615", "abc", "true"}) {
            assertThatThrownBy(() -> ScenarioBinder.bind(versioned("schemaVersion: " + value + "\n")))
                    .as(value)
                    .isInstanceOf(ScenarioFormatException.class)
                    .hasMessageContaining("« schemaVersion » doit être un entier entre 2 et 7");
        }
    }

    /**
     * A number past what its field holds names the field and the range, in
     * French — Jackson's « Numeric value (…) out of range of int » reached the
     * report as it was.
     */
    @Test
    void aNumberTooLargeForItsFieldNamesTheFieldAndTheRange() {
        assertThatThrownBy(() ->
                        ScenarioBinder.bind(MINIMAL.replace("effectifMin: 1", "effectifMin: 99999999999999999999999")))
                .isInstanceOf(ScenarioFormatException.class)
                .hasMessageContaining("stands[0].effectifMin")
                .hasMessageContaining("2147483647")
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain("Numeric value", "out of range"));
    }

    @Test
    void textWhereANumberIsExpectedSaysWhatWasWrittenAndWhatWasExpected() {
        assertThatThrownBy(() -> ScenarioBinder.bind(MINIMAL.replace("effectifMin: 1", "effectifMin: beaucoup")))
                .isInstanceOf(ScenarioFormatException.class)
                .hasMessageContaining("stands[0].effectifMin")
                .hasMessageContaining("« beaucoup » n'est pas un nombre")
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain("Cannot deserialize", "java."));
    }

    @Test
    void aBlockWhereATextIsExpectedSaysSo() {
        assertThatThrownBy(() -> ScenarioBinder.bind(MINIMAL.replace("nom: Stand 1", "nom: {a: b}")))
                .isInstanceOf(ScenarioFormatException.class)
                .hasMessageContaining("« stands[0].nom » doit être un texte");
    }

    /** A file the application writes always ends with a line break; a copy cut mid-line does not. */
    @Test
    void aFileWithoutAFinalLineBreakIsSaidPossiblyCut() {
        assertThat(ScenarioBinder.bindWithWarnings(MINIMAL).warnings()).isEmpty();

        assertThat(ScenarioBinder.bindWithWarnings(MINIMAL.stripTrailing()).warnings())
                .singleElement()
                .asString()
                .contains("retour à la ligne", "n° 20");
    }

    /** The last entry stops before keys every entry above it carries: the cut took them. */
    @Test
    void aLastEntryCutShortIsSaid() {
        String deux = MINIMAL.replace("animateurs: []\n", """
                animateurs:
                  - id: A1
                    prenom: Alice
                    nom: Durand
                    dateNaissance: 2000-01-01
                  - id: A2
                    prenom: Bob
                """);

        assertThat(ScenarioBinder.bindWithWarnings(deux).warnings())
                .singleElement()
                .asString()
                .contains("animateurs", "n° 2", "« nom »", "« dateNaissance »");
    }

    /** An entry that only lacks a key in the middle is a choice of its author, not a cut. */
    @Test
    void aLastEntryWithoutAMiddleKeyIsNotACut() {
        String deux = MINIMAL.replace("animateurs: []\n", """
                animateurs:
                  - id: A1
                    prenom: Alice
                    nom: Durand
                    dateNaissance: 2000-01-01
                  - id: A2
                    prenom: Bob
                    dateNaissance: 2001-01-01
                """);

        assertThat(ScenarioBinder.bindWithWarnings(deux).warnings()).isEmpty();
    }

    /**
     * No shipped scenario looks cut short; two hand-written ones simply end
     * without a line break, which is the one sign a reader may shrug off.
     */
    @Test
    void noBundledScenarioLooksCutShort() throws IOException {
        for (Path scenario : ScenariosLivres.all()) {
            assertThat(ScenarioBinder.bindWithWarnings(Files.readString(scenario))
                            .warnings())
                    .as(scenario.getFileName().toString())
                    .allSatisfy(warning -> assertThat(warning).contains("retour à la ligne"));
        }
    }
}
