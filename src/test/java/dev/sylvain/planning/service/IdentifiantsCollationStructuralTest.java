package dev.sylvain.planning.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;

/**
 * Every identifier column compares byte by byte ({@code COLLATE "C"}, V186),
 * so a key never depends on the glibc of the postgres image: a new image that
 * sorted differently would leave its indexes inconsistent, silently, until a
 * {@code REINDEX}. Read on the migrated schema rather than on the migration
 * files, with the rule V186 applied: a textual column named like an identifier
 * ({@code id}, {@code *_id}, {@code code}, {@code cle}, {@code *token*},
 * {@code *_hash}) or belonging to a primary key, a unique constraint or a
 * foreign key. A new one is declared {@code VARCHAR(64) COLLATE "C"}.
 */
@QuarkusTest
class IdentifiantsCollationStructuralTest {

    /**
     * Columns the rule catches that are labels a human reads, and so keep the
     * database collation. Each one with its reason; none today.
     */
    private static final Set<String> LABELS_SHAPED_LIKE_IDENTIFIERS = Set.of();

    @Inject
    DataSource dataSource;

    @Test
    void everyIdentifierColumnIsInCollationC() throws SQLException {
        assertThat(identifierColumns("a.attcollation <> 'pg_catalog.\"C\"'::regcollation"))
                .as("identifier columns outside COLLATE \"C\": declare them VARCHAR(64) COLLATE \"C\"")
                .isEmpty();
    }

    /** The rule must still catch the keys it was written for, or the test above proves nothing. */
    @Test
    void theRuleSeesTheKeysItWasWrittenFor() throws SQLException {
        assertThat(identifierColumns("TRUE"))
                .contains(
                        "animateur.id",
                        "animateur.edition_id",
                        "animateur.access_token",
                        "stand.code",
                        "stand_typologie.typologie",
                        "notification_planifiee.cle")
                .doesNotContain("animateur.nom", "animateur.prenom", "typologie.label");
    }

    private List<String> identifierColumns(String condition) throws SQLException {
        String sql = """
                SELECT c.relname || '.' || a.attname
                FROM pg_attribute a
                JOIN pg_class c ON c.oid = a.attrelid
                WHERE c.relnamespace = current_schema()::regnamespace
                  AND c.relkind IN ('r', 'p')
                  AND c.relname <> 'flyway_schema_history'
                  AND a.attnum > 0 AND NOT a.attisdropped AND a.attcollation <> 0
                  AND (a.attname = 'id' OR a.attname LIKE '%\\_id' OR a.attname IN ('code', 'cle')
                       OR a.attname LIKE '%token%' OR a.attname LIKE '%\\_hash'
                       OR EXISTS (SELECT 1 FROM pg_constraint k
                                  WHERE k.conrelid = a.attrelid AND k.contype IN ('p', 'u', 'f')
                                    AND a.attnum = ANY (k.conkey)))
                  AND\s""" + condition + " ORDER BY 1";
        List<String> columns = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement();
                ResultSet rs = statement.executeQuery(sql)) {
            while (rs.next()) {
                if (!LABELS_SHAPED_LIKE_IDENTIFIERS.contains(rs.getString(1))) {
                    columns.add(rs.getString(1));
                }
            }
        }
        return columns;
    }
}
