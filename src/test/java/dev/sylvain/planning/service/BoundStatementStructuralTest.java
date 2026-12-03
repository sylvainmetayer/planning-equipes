package dev.sylvain.planning.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Nobody counts a placeholder by hand: every statement of the backend is a
 * {@link BoundStatement}, whose cursor does it.
 */
class BoundStatementStructuralTest {

    private static final Path SOURCES = Path.of("src/main/java");

    private static final Pattern RAW_STATEMENT = Pattern.compile("\\.prepareStatement\\(");
    private static final Pattern LITERAL_INDEX = Pattern.compile(
            "\\.set(?!Scale\\b)[A-Z]\\w*\\(\\s*(?:\\d+|\\w*[iI]ndex\\w*(?:\\s*\\+\\s*\\d+|\\+\\+)?)\\s*,");

    @Test
    void noStatementIsPreparedOrIndexedByHand() throws IOException {
        List<String> found = new ArrayList<>();
        int bound = 0;
        try (Stream<Path> files = Files.walk(SOURCES)) {
            for (Path file :
                    files.filter(f -> f.toString().endsWith(".java")).sorted().toList()) {
                if (file.endsWith("BoundStatement.java")) {
                    continue;
                }
                List<String> lines = Files.readAllLines(file);
                for (int i = 0; i < lines.size(); i++) {
                    String line = lines.get(i);
                    if (line.contains("BoundStatement ")) {
                        bound++;
                    }
                    for (Pattern pattern : List.of(RAW_STATEMENT, LITERAL_INDEX)) {
                        Matcher matcher = pattern.matcher(line);
                        if (matcher.find()) {
                            found.add(file.getFileName() + ":" + (i + 1) + " " + line.trim());
                        }
                    }
                }
            }
        }

        assertThat(bound)
                .as("BoundStatement declarations read — a scan that reads nothing proves nothing")
                .isGreaterThan(300);
        assertThat(found)
                .as("a statement prepared outside BoundStatement, or a placeholder bound by a written index: "
                        + "use scope.prepare(…) or BoundStatement.prepare(…) and bind in the order of the SQL")
                .isEmpty();
    }

    @Test
    void placeholdersAreBoundInTheOrderWrittenAndABatchStartsOverAfterTheEdition() throws SQLException {
        List<String> calls = new ArrayList<>();
        PreparedStatement ps = (PreparedStatement) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PreparedStatement.class}, (proxy, method, args) -> {
                    if (method.getName().startsWith("set")) {
                        calls.add(args[0] + "=" + args[1]);
                    }
                    return null;
                });
        Connection connection = (Connection) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {Connection.class}, (proxy, method, args) -> ps);

        try (BoundStatement scoped = BoundStatement.prepare(connection, "…", "edition")) {
            scoped.setString("a").setInt(7);
            scoped.addBatch();
            scoped.setString("b").setNull(java.sql.Types.INTEGER);
        }
        try (BoundStatement plain = BoundStatement.prepare(connection, "…")) {
            plain.setLong(3L);
            plain.addBatch();
            plain.setLong(4L);
        }

        assertThat(calls).containsExactly("1=edition", "2=a", "3=7", "2=b", "3=4", "1=3", "1=4");
    }

    @Test
    void aRowBoundShortOfTheFirstOneIsRefused() throws SQLException {
        PreparedStatement ps = (PreparedStatement) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PreparedStatement.class}, (proxy, method, args) -> null);
        Connection connection = (Connection) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {Connection.class}, (proxy, method, args) -> ps);

        try (BoundStatement statement = BoundStatement.prepare(connection, "…", "edition")) {
            statement.setString("jour").setString("a");
            statement.addBatch();
            statement.setString("b");
            assertThatThrownBy(statement::addBatch).isInstanceOf(IllegalStateException.class);
        }
    }
}
