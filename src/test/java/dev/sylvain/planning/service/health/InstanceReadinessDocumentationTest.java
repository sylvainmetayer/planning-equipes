package dev.sylvain.planning.service.health;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.service.health.InstanceReadiness.Check;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * The list of checks has one source: the « Une semaine avant » table of the
 * operations guide carries every check of {@link InstanceReadiness}, worded
 * the same and pointing at the same guide — in both languages.
 */
class InstanceReadinessDocumentationTest {

    private static final Path FR = Path.of("site/src/docs/installer/exploitation.md");
    private static final Path EN = Path.of("site/src/docs-en/install/run-the-instance.md");

    @Test
    void theFrenchTableCarriesEveryCheckWordedAsTheCardDoes() throws IOException {
        List<String> rows = tableRows(FR);

        for (Check check : Check.values()) {
            assertThat(rows).as("la ligne de %s", check).anySatisfy(row -> {
                assertThat(cells(row).get(0)).isEqualTo(check.label());
                assertThat(cells(row).get(2)).contains("(" + check.guide());
            });
        }
    }

    @Test
    void theEnglishTwinPointsEveryCheckAtTheSameGuide() throws IOException {
        List<String> en = tableRows(EN);
        List<String> fr = tableRows(FR);

        assertThat(en).hasSameSizeAs(fr);
        for (Check check : Check.values()) {
            int at = IntStream.range(0, fr.size())
                    .filter(i -> cells(fr.get(i)).get(0).equals(check.label()))
                    .findFirst()
                    .orElseThrow();
            assertThat(targets(cells(en.get(at)).get(2)))
                    .as("le jumeau de %s", check)
                    .isEqualTo(targets(cells(fr.get(at)).get(2)));
        }
    }

    private static String targets(String cell) {
        return cell.replaceAll("\\[[^\\]]*\\]", "");
    }

    /** The rows of the « Une semaine avant » table, header and separator left out. */
    private static List<String> tableRows(Path page) throws IOException {
        List<String> lines = Files.readAllLines(page);
        int start = lines.indexOf(lines.stream()
                .filter(l -> l.startsWith("## ") && (l.contains("Une semaine avant") || l.contains("One week before")))
                .findFirst()
                .orElseThrow());
        return lines.stream()
                .skip(start + 1)
                .takeWhile(l -> !l.startsWith("## "))
                .filter(l -> l.startsWith("|"))
                .skip(2)
                .toList();
    }

    private static List<String> cells(String row) {
        return Arrays.stream(row.substring(1, row.length() - 1).split("\\|"))
                .map(String::strip)
                .toList();
    }
}
