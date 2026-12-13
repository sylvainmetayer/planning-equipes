package dev.sylvain.planning.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * The owner account sees every edition at once: the application must not
 * reach for it. {@code OwnerDatabase} is injected by the SQL dump tooling
 * alone (a route that answers 404 outside {@code %test} and {@code %dev}) and
 * by nothing else of the production code; the test helper over it lives under
 * {@code src/test}. {@code PgDump} and Flyway take the owner's credentials from
 * the configuration, not from this bean.
 */
class OwnerDatabaseStructuralTest {

    private static final Path MAIN = Path.of("src/main/java/dev/sylvain/planning");

    private static final Set<String> ALLOWED =
            Set.of("service/OwnerDatabase.java", "service/export/DatabaseDumpService.java");

    @Test
    void onlyTheDumpToolingMayUseTheOwnerDatabase() throws IOException {
        Pattern use = Pattern.compile("\\bOwnerDatabase\\b");
        Set<String> users = new TreeSet<>();
        try (Stream<Path> files = Files.walk(MAIN)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                if (use.matcher(Files.readString(file)).find()) {
                    users.add(MAIN.relativize(file).toString());
                }
            }
        }

        assertThat(users).isEqualTo(ALLOWED);
    }

    @Test
    void theOwnerCredentialsAreReadByNobodyElse() throws IOException {
        Pattern owner = Pattern.compile("quarkus\\.flyway\\.(username|password)");
        Set<String> readers = new TreeSet<>();
        try (Stream<Path> files = Files.walk(MAIN)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                if (owner.matcher(Files.readString(file)).find()) {
                    readers.add(MAIN.relativize(file).toString());
                }
            }
        }

        assertThat(readers).containsExactlyInAnyOrder("service/OwnerDatabase.java", "service/backup/PgDump.java");
    }
}
