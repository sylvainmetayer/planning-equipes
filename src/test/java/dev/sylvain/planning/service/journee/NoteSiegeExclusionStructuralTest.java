package dev.sylvain.planning.service.journee;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * The note of a seat stays inside the organisation: it is free text, and may name somebody.
 * It reaches no mail, no espace, no PDF, no calendar feed, no wall display and no « Mon stand »
 * — held by exclusion, so that a new output cannot read it by accident: nothing outside the
 * note's own classes (and the two pieces that must know it: the journal catalogue and the
 * dump) may name it.
 */
class NoteSiegeExclusionStructuralTest {

    private static final Path SOURCES = Path.of("src/main/java/dev/sylvain/planning");

    private static final Pattern NOTE = Pattern.compile("NoteSiege|note_siege|notes-sieges|notesSieges");

    /** The only files that may name the note, each with the reason. */
    private static final List<String> ALLOWED = List.of(
            "service/journee/NoteSiegeRepository.java",
            "service/journee/NoteSiegeService.java",
            "api/NoteSiegeResource.java",
            // Its two journal lines, which carry the field name and never the value.
            "service/journal/CatalogueActions.java",
            // The wording of its stale-write refusal.
            "service/ConcurrentModificationGuard.java",
            // The SQL dump restores it with the edition.
            "service/export/DatabaseDumpService.java",
            // Comments only: they say why an edition copy and a plan landing leave the notes alone.
            "service/edition/EditionRepository.java",
            "service/solve/PlanningPersistenceService.java");

    @Test
    void noOutputReachesTheNotes() throws IOException {
        List<String> readers = new ArrayList<>();
        try (Stream<Path> files = Files.walk(SOURCES)) {
            for (Path file :
                    files.filter(path -> path.toString().endsWith(".java")).toList()) {
                String relative = SOURCES.relativize(file).toString();
                if (!ALLOWED.contains(relative)
                        && NOTE.matcher(Files.readString(file)).find()) {
                    readers.add(relative);
                }
            }
        }
        assertThat(readers)
                .as("a note is read by its own classes only: never by a mail, the espace, a PDF, the ICS feed, "
                        + "the wall display or « Mon stand »")
                .isEmpty();
    }

    @Test
    void theMailTemplatesAndTheOutputsNeverNameIt() throws IOException {
        try (Stream<Path> files = Files.walk(Path.of("src/main/resources/templates"))) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                assertThat(NOTE.matcher(Files.readString(file)).find())
                        .as(file.toString())
                        .isFalse();
            }
        }
    }
}
