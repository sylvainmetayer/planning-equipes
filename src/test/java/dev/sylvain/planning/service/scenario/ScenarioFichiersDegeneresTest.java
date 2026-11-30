package dev.sylvain.planning.service.scenario;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.domain.ParametresLegaux;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.referentiel.CsvParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * The file readers fed what no author writes on purpose: a truncated file, a value of the wrong
 * type, an anchor that calls itself, a version number out of range, a file of several megabytes.
 * Whatever the file, the reader answers with a business refusal (a sentence meant to be shown) or
 * with a scenario — never a raw exception, a stack overflow or a run that does not end. The inputs
 * are drawn with a fixed seed, so a failure replays.
 */
class ScenarioFichiersDegeneresTest {

    private static final long SEED = 20261201L;

    private static String shipped() throws IOException {
        return Files.readString(Path.of("src/main/resources/scenarios/scenario.yml"), StandardCharsets.UTF_8);
    }

    private static void readOrRefuse(String label, String yaml) {
        try {
            var dto = ScenarioYamlReader.parseScenarioText(yaml);
            ScenarioYamlReader.fromDto(dto, ParametresLegaux::new);
        } catch (BusinessError.Invalid refused) {
            assertThat(refused.getMessage()).as(label).isNotBlank();
        } catch (Throwable raw) {
            throw new AssertionError(label + " -> " + raw, raw);
        }
    }

    @Test
    void handWrittenDegenerateDocumentsAreRefusedOrRead() {
        List<String> documents = new ArrayList<>(List.of(
                "",
                "   \n\t",
                "\uFEFF",
                "\uFEFFschemaVersion: 7\n",
                "null",
                "~",
                "[]",
                "- a\n- b",
                "just a string",
                "42",
                "{",
                "schemaVersion: [",
                "schemaVersion: 7\nanimateurs: [",
                "schemaVersion: 7\nanimateurs: \"x\"",
                "schemaVersion: 7\nanimateurs: 5",
                "schemaVersion: 7\nanimateurs:\n  - null",
                "schemaVersion: 7\nanimateurs:\n  - []",
                "schemaVersion: 7\nstands: {a: b}",
                "schemaVersion: 7\nunknownKey: 1",
                "schemaVersion: 7\nunknownKey: 1\nstands: []\n",
                "schemaVersion: 0",
                "schemaVersion: -1",
                "schemaVersion: 1",
                "schemaVersion: 8",
                "schemaVersion: 99999999999999999999",
                "schemaVersion: 7.5",
                "schemaVersion: seven",
                "schemaVersion: null",
                "schemaVersion: [7]",
                "schemaVersion: {a: 1}",
                "schemaVersion: 1e999",
                "schemaVersion: .inf",
                "schemaVersion: .nan",
                "schemaVersion: 0x7",
                "schemaVersion: 1:30",
                "? [a]\n: b",
                "? {a: b}\n: c",
                "!!python/object/apply:os.system [echo]",
                "!!java.lang.Runtime {}",
                "a: &a [*a]",
                "a: &a {b: *a}",
                "schemaVersion: 7\nanimateurs: &a\n  - *a",
                "<<: {a: 1}",
                "<<: 5",
                "a: !!binary |\n  AAAA",
                "a: 2027-13-45",
                "a: 99999-01-01",
                "---\na: 1\n---\nb: 2\n",
                "...",
                "%YAML 9.9\n---\na: 1",
                "a: \"\\u0000\"",
                "a: \u0000",
                "\u0000\u0000",
                "a:\tb",
                "a: |\n" + "x\n".repeat(1000),
                "stands:\n  - id: " + "x".repeat(100_000),
                "stands: " + "[".repeat(10_000),
                "stands: " + "{a: ".repeat(10_000),
                "- ".repeat(10_000) + "x"));
        documents.add(billionLaughs(10));
        documents.add(billionLaughs(30));
        for (String yaml : documents) {
            String label = yaml.length() > 80 ? yaml.substring(0, 80) + "…(" + yaml.length() + ")" : yaml;
            org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(
                    Duration.ofSeconds(20), () -> readOrRefuse(label, yaml), label);
        }
    }

    /** Aliases that expand to the power of {@code depth}: the guard must stop them, not the heap. */
    private static String billionLaughs(int depth) {
        StringBuilder y = new StringBuilder("a0: &a0 [x, x, x, x, x, x, x, x, x, x]\n");
        for (int i = 1; i < depth; i++) {
            y.append("a").append(i).append(": &a").append(i).append(" [");
            y.append(("*a" + (i - 1) + ", ").repeat(9))
                    .append("*a")
                    .append(i - 1)
                    .append("]\n");
        }
        return y.toString();
    }

    @Test
    void theShippedScenarioCutAnywhereIsRefusedOrRead() throws IOException {
        String yaml = shipped();
        Random random = new Random(SEED);
        for (int i = 0; i < 80; i++) {
            int cut = random.nextInt(yaml.length());
            String truncated = yaml.substring(0, cut);
            org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(
                    Duration.ofSeconds(20), () -> readOrRefuse("cut at " + cut, truncated), "cut at " + cut);
        }
    }

    @Test
    void theShippedScenarioWithOneLineBroken() throws IOException {
        List<String> lines = List.of(shipped().split("\n", -1));
        Random random = new Random(SEED + 1);
        List<String> breaks = List.of("", "[", "~", "- x", "{}", "\"", "9999999999999999999", "!!str", "&a [*a]", "\t");
        for (int i = 0; i < 150; i++) {
            int at = random.nextInt(lines.size());
            String line = lines.get(at);
            int colon = line.indexOf(':');
            String replacement = colon >= 0
                    ? line.substring(0, colon + 1) + " " + breaks.get(random.nextInt(breaks.size()))
                    : breaks.get(random.nextInt(breaks.size()));
            List<String> copy = new ArrayList<>(lines);
            copy.set(at, replacement);
            String yaml = String.join("\n", copy);
            org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(
                    Duration.ofSeconds(20), () -> readOrRefuse("line " + at + ": " + replacement, yaml));
        }
    }

    @Test
    void aFileOfSeveralMegabytesIsReadOrRefusedInBoundedTime() {
        String big = "schemaVersion: 7\nanimateurs:\n"
                + "  - {id: A, nom: N, prenom: P, dateNaissance: 1990-01-01}\n".repeat(60_000);
        org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(
                Duration.ofSeconds(60), () -> readOrRefuse("big", big), "big");
    }

    @Test
    void theCsvParserNeverThrowsAnythingButARefusal() {
        Random random = new Random(SEED + 2);
        String alphabet = "ab,;\t\"'\n\r\u0000\uFEFF é😀\uD800=+-@|\\";
        List<String> inputs = new ArrayList<>(List.of(
                "",
                "\"",
                "\"\"\"",
                "a,\"b\nc",
                "\uFEFF",
                "\n\n\n",
                ",,,,\n,,,,",
                "\"".repeat(100_001),
                "a\n".repeat(200_000),
                "a,".repeat(200_000),
                "x".repeat(2_000_000)));
        for (int i = 0; i < 300; i++) {
            StringBuilder sb = new StringBuilder();
            int length = random.nextInt(200);
            for (int c = 0; c < length; c++) {
                sb.append(alphabet.charAt(random.nextInt(alphabet.length())));
            }
            inputs.add(sb.toString());
        }
        for (String text : inputs) {
            try {
                CsvParser.parse(text);
            } catch (BusinessError.Invalid refused) {
                assertThat(refused.getMessage()).isNotBlank();
            } catch (Throwable raw) {
                throw new AssertionError("csv " + text.length() + " chars -> " + raw, raw);
            }
        }
    }
}
