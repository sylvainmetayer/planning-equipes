package dev.sylvain.planning.service;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.service.edition.EditionService;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;

/**
 * The shared inventory of what an edition's data is made of and how each table
 * leaves with it (ADR 0145) — read by the retention purge, which deletes an
 * edition whole, and meant to be read by whatever must forget one person.
 *
 * <p>The database is the source: every table carrying an {@code edition_id}
 * column is found in the catalogue, then must leave in one of three ways —
 * <b>cascade</b> (a chain of {@code ON DELETE CASCADE} keys from {@code
 * edition}, direct or through its parent row), <b>explicit</b> (a service
 * deletes it after the edition: {@link #DELETED_BY_THE_SERVICE}), or
 * <b>survive</b> on purpose ({@link #SURVIVORS}), each argued. A new table with
 * an {@code edition_id} that is none of these fails here, by name, and
 * {@link IsolationEditionStructurelleTest#TABLES_METIER} — the partitioned
 * tables the SQL scan knows — has to agree with what the catalogue finds.</p>
 *
 * <p>The behavioural half then deletes a real edition filled from a shipped
 * scenario and looks for a row of it in every table carrying the column.</p>
 */
@QuarkusTest
class EditionDataInventoryTest {

    /**
     * Left in place by the deletion, on purpose, and why.
     */
    static final Map<String, String> SURVIVORS = Map.of(
            "mesure_edition",
                    "The indicators and the realised measure of an edition (ADR 0092), figures only, kept so the next"
                            + " edition reads them and two editions can be compared. No person in them; the column"
                            + " carries no key, which is what lets the row outlive its edition.",
            "habilitation",
                    "A right is withdrawn (dated, attributed to the system), never deleted: the history answers « who"
                            + " could open what, and when » for an edition gone. It names an account and a role, no"
                            + " data of the edition.");

    /**
     * Deleted by code right after the edition, since no key can: the column
     * carries no foreign key by design.
     */
    static final Map<String, String> DELETED_BY_THE_SERVICE = Map.of(
            "cle_api_edition",
            "The editions a named API key may see: a scope, not a partition. ApiKeyService.withdrawForEdition runs in"
                    + " EditionService.delete.");

    // #486 plugs in here: the inventory of what holds one PERSON (which tables, which column, and how each one
    // leaves on an access or erasure request) belongs next to this one, built on the same catalogue query.

    @Inject
    DataSource dataSource;

    @Inject
    EditionService editionService;

    @Test
    void everyTableCarryingAnEditionIsCascadedOrArgued() throws SQLException {
        Set<String> carriers = carriers();
        Set<String> cascaded = cascadedFromEdition();

        Set<String> unclassified = new TreeSet<>(carriers);
        unclassified.removeAll(cascaded);
        unclassified.removeAll(SURVIVORS.keySet());
        unclassified.removeAll(DELETED_BY_THE_SERVICE.keySet());

        assertThat(unclassified)
                .as("tables with an edition_id that the deletion of an edition forgets: cascade them from edition"
                        + " (ON DELETE CASCADE, directly or through the parent row), or argue them in SURVIVORS or"
                        + " DELETED_BY_THE_SERVICE")
                .isEmpty();
    }

    @Test
    void theArguedListsNameRealTablesThatTheCascadeDoesNotReach() throws SQLException {
        Set<String> carriers = carriers();
        Set<String> cascaded = cascadedFromEdition();

        for (String table : union(SURVIVORS.keySet(), DELETED_BY_THE_SERVICE.keySet())) {
            assertThat(carriers)
                    .as("%s is argued but carries no edition_id", table)
                    .contains(table);
            assertThat(cascaded)
                    .as("%s is argued as not cascaded, but it is: remove it from the list", table)
                    .doesNotContain(table);
        }
    }

    @Test
    void thePartitionedTablesOfTheSqlScanAreTheTablesTheCatalogueFinds() throws SQLException {
        Set<String> carriers = carriers();
        Set<String> known = new TreeSet<>(IsolationEditionStructurelleTest.TABLES_METIER);
        known.addAll(IsolationEditionStructurelleTest.TABLES_HORS_EDITION);

        assertThat(carriers)
                .as("a table with an edition_id that IsolationEditionStructurelleTest does not classify")
                .isSubsetOf(known);
        // Every partitioned table leaves with its edition, one way or another.
        Set<String> leaving = cascadedFromEdition();
        leaving.addAll(DELETED_BY_THE_SERVICE.keySet());
        assertThat(IsolationEditionStructurelleTest.TABLES_METIER)
                .as("a partitioned table the deletion of an edition does not take")
                .allSatisfy(table ->
                        assertThat(leaving).as("%s is in TABLES_METIER", table).contains(table));
    }

    @Test
    void deletingARealEditionLeavesNoRowCarryingItsId() throws Exception {
        String id = given().header("X-Edition-Id", "E1")
                .contentType("application/x-yaml; charset=UTF-8")
                .body(scenario())
                .when()
                .post("/api/reference-data/import-scenario-fichier")
                .then()
                .statusCode(200)
                .extract()
                .path("editionId");
        try {
            assertThat(rowsCarrying(id)).as("the imported edition holds data").isNotEmpty();
        } finally {
            editionService.delete(id);
        }

        Map<String, Integer> left = rowsCarrying(id);
        left.keySet().removeAll(SURVIVORS.keySet());
        assertThat(left).as("rows an edition leaves behind it, by table").isEmpty();
    }

    /** A shipped scenario, naming the edition it lands in so that the import makes one. */
    private static byte[] scenario() throws IOException {
        String yaml = Files.readString(Path.of("src/main/resources/scenarios/scenario-complet.yaml"));
        return yaml.replace("schemaVersion: 7\n", "schemaVersion: 7\nedition:\n  nom: Inventaire de suppression\n")
                .getBytes(StandardCharsets.UTF_8);
    }

    /** The tables holding an {@code edition_id} column, from the catalogue. */
    private Set<String> carriers() throws SQLException {
        return column("SELECT c.table_name FROM information_schema.columns c"
                + " JOIN information_schema.tables t ON t.table_name = c.table_name AND t.table_schema = c.table_schema"
                + " WHERE c.column_name = 'edition_id' AND c.table_schema = 'public'"
                + " AND t.table_type = 'BASE TABLE'");
    }

    /**
     * Every table reached from {@code edition} by foreign keys {@code ON DELETE
     * CASCADE}, however many rows deep: a child keyed on its parent's composite
     * key (edition_id, id) goes with the parent, which goes with the edition.
     */
    private Set<String> cascadedFromEdition() throws SQLException {
        Map<String, Set<String>> childrenOf = new HashMap<>();
        try (Connection connection = dataSource.getConnection();
                Statement st = connection.createStatement();
                ResultSet rs = st.executeQuery("SELECT parent.relname, child.relname FROM pg_constraint co"
                        + " JOIN pg_class child ON child.oid = co.conrelid"
                        + " JOIN pg_class parent ON parent.oid = co.confrelid"
                        + " WHERE co.contype = 'f' AND co.confdeltype = 'c'")) {
            while (rs.next()) {
                childrenOf
                        .computeIfAbsent(rs.getString(1), k -> new TreeSet<>())
                        .add(rs.getString(2));
            }
        }
        Set<String> reached = new TreeSet<>();
        ArrayDeque<String> queue = new ArrayDeque<>(List.of("edition"));
        while (!queue.isEmpty()) {
            for (String child : childrenOf.getOrDefault(queue.poll(), Set.of())) {
                if (reached.add(child)) {
                    queue.add(child);
                }
            }
        }
        return reached;
    }

    /** The tables where at least one row carries {@code editionId}, with how many. */
    private Map<String, Integer> rowsCarrying(String editionId) throws SQLException {
        Map<String, Integer> found = new HashMap<>();
        for (String table : carriers()) {
            // The names come from the catalogue just read, never from a caller.
            try (Connection connection = dataSource.getConnection();
                    BoundStatement ps = BoundStatement.prepare(
                            connection, "SELECT COUNT(*) FROM " + table + " WHERE edition_id = ?")) {
                ps.setString(editionId);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    if (rs.getInt(1) > 0) {
                        found.put(table, rs.getInt(1));
                    }
                }
            }
        }
        return found;
    }

    private Set<String> column(String sql) throws SQLException {
        Set<String> values = new TreeSet<>();
        try (Connection connection = dataSource.getConnection();
                Statement st = connection.createStatement();
                ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                values.add(rs.getString(1));
            }
        }
        return values;
    }

    private static Set<String> union(Set<String> a, Set<String> b) {
        Set<String> all = new TreeSet<>(a);
        all.addAll(b);
        return all;
    }
}
