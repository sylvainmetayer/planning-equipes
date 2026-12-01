package dev.sylvain.planning;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Every {@code @Tag("scenario-lent")} class or method is run by a {@code -Dtest}
 * list of {@code .github/workflows/scenario-tests.yml}, or its absence is argued
 * here.
 *
 * <p>The tag takes a test out of the Tests workflow, and that workflow names
 * its classes by hand: a test tagged and never added there runs nowhere, and
 * nothing says so. Thirteen of twenty were in that state, four of them asserting
 * something (the full-size differential of the two engines among them).</p>
 *
 * <p>The {@code scenario-extreme} tests are not held here: no workflow plays
 * them, by design — one class at a time, by hand, with a heap to match (the
 * {@code heavy-tests} skill).</p>
 */
class ScenarioTestsWorkflowStructuralTest {

    private static final Path TESTS = Path.of("src/test/java");

    private static final Path WORKFLOW = Path.of(".github/workflows/scenario-tests.yml");

    private static final String LENT = "@Tag(\"scenario-lent\")";

    /**
     * Class or {@code Class#method} → why no workflow runs it. Each one is a
     * bench that measures rather than validates and skips itself without its
     * system property: named in a list, it would run nothing.
     */
    private static final Map<String, String> ARGUED_ABSENT = Map.of(
            "SolverBenchTest", "bench: skipped without -Dbench.scenario",
            "RuleBenchTest", "bench: skipped without -Dbench.off or -Dbench.level",
            "ComfortRulesBenchTest", "bench: skipped without -Dbench.scenario",
            "ConsecutiveRunsBenchTest", "bench: skipped without -Dbench.scenario",
            "MealRulesBenchTest", "bench: skipped without -Dbench.scenario",
            "PlaceRulesBenchTest", "bench: skipped without -Dbench.scenario",
            "HandSearchFuzzTest", "hunt for a disagreement: skipped without -Dfuzz.scenario",
            "HandSearchThroughputTest", "measure: skipped without -Dthroughput.scenario",
            "TerminationReplayTest", "replays a recorded curve: skipped without -Dreplay.curve");

    private static final Pattern DTEST = Pattern.compile("-Dtest='([^']*)'");
    private static final Pattern CLASS = Pattern.compile("\\bclass\\s+\\w+");
    private static final Pattern METHOD = Pattern.compile("\\bvoid\\s+(\\w+)\\s*\\(");

    @Test
    void everySlowTestIsRunByTheScenarioWorkflowOrArguedAbsent() throws IOException {
        Map<String, String> tagged = taggedEntries();
        Set<String> listed = workflowEntries();
        assertThat(tagged)
                .as("no " + LENT + " found: the scan no longer recognises anything")
                .isNotEmpty();
        assertThat(listed).as("no -Dtest='…' list read in " + WORKFLOW).isNotEmpty();

        Set<String> runNowhere = new TreeSet<>();
        tagged.forEach((entry, owner) -> {
            if (!listed.contains(entry) && !listed.contains(owner) && !ARGUED_ABSENT.containsKey(entry)) {
                runNowhere.add(entry);
            }
        });
        assertThat(runNowhere).as("""
                        scenario-lent tests no workflow runs: add each one (Class, or Class#method when the \
                        class mixes default and slow cases) to the -Dtest list of the job that owns it in %s, \
                        or argue its absence in ARGUED_ABSENT of this test""", WORKFLOW).isEmpty();
    }

    @Test
    void everyWorkflowEntryNamesASlowTest() throws IOException {
        Set<String> stale = new TreeSet<>(workflowEntries());
        stale.removeAll(taggedEntries().keySet());
        assertThat(stale).as("""
                        -Dtest entries of %s naming no scenario-lent class or method (renamed, deleted, or \
                        untagged and already run by the Tests workflow): fix or remove them""", WORKFLOW).isEmpty();
    }

    @Test
    void everyArguedAbsenceIsStillNeeded() throws IOException {
        Map<String, String> tagged = taggedEntries();
        Set<String> listed = workflowEntries();
        Set<String> useless = new TreeSet<>();
        for (String entry : ARGUED_ABSENT.keySet()) {
            if (!tagged.containsKey(entry) || listed.contains(entry)) {
                useless.add(entry);
            } else if (!Files.readString(source(entry), StandardCharsets.UTF_8).contains("assumeTrue(")) {
                // The argument is « it skips itself »: a test that no longer does is a real one parked here.
                useless.add(entry + " (no longer skips itself)");
            }
        }
        assertThat(useless).as("""
                        ARGUED_ABSENT entries no longer needed (renamed, untagged, now run by %s, or no longer \
                        skipping themselves): remove them here, and list a test that asserts in the workflow""", WORKFLOW).isEmpty();
    }

    /** {@code Class} or {@code Class#method} carrying the tag → its class. */
    private static Map<String, String> taggedEntries() throws IOException {
        Map<String, String> entries = new TreeMap<>();
        try (Stream<Path> files = Files.walk(TESTS)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                String owner = file.getFileName().toString().replace(".java", "");
                List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
                for (int i = 0; i < lines.size(); i++) {
                    if (!lines.get(i).trim().equals(LENT)) {
                        continue;
                    }
                    for (int j = i + 1; j < lines.size(); j++) {
                        String line = lines.get(j);
                        Matcher method = METHOD.matcher(line);
                        if (CLASS.matcher(line).find()) {
                            entries.put(owner, owner);
                            break;
                        } else if (method.find()) {
                            entries.put(owner + "#" + method.group(1), owner);
                            break;
                        }
                    }
                }
            }
        }
        return entries;
    }

    private static Set<String> workflowEntries() throws IOException {
        Set<String> entries = new TreeSet<>();
        Matcher list = DTEST.matcher(Files.readString(WORKFLOW, StandardCharsets.UTF_8));
        while (list.find()) {
            for (String entry : list.group(1).split(",")) {
                entries.add(entry.trim());
            }
        }
        return entries;
    }

    private static Path source(String entry) throws IOException {
        String file = entry.split("#")[0] + ".java";
        try (Stream<Path> files = Files.walk(TESTS)) {
            return files.filter(p -> p.getFileName().toString().equals(file))
                    .findFirst()
                    .orElseThrow();
        }
    }
}
