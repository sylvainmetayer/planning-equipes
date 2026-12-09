package dev.sylvain.planning.testing;

import dev.sylvain.planning.service.OwnerDatabase;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Raw SQL for a test, run as the database <b>owner</b>: the account the row
 * policies of V194 do not narrow, so it sees and writes every edition at once.
 *
 * <p>The application under test runs as the limited account, which shows a
 * connection one edition at a time and none by default; a test that prepares
 * or cleans data across editions ({@code DELETE FROM version_plan}, a count
 * over all of them) goes through here, and what the application itself reads
 * or writes goes through the application, as it does in production. Each call
 * opens its own autocommit connection.</p>
 */
@ApplicationScoped
public class OwnerSql {

    private final OwnerDatabase owner;

    @Inject
    public OwnerSql(OwnerDatabase owner) {
        this.owner = owner;
    }

    /** Runs an INSERT, UPDATE or DELETE; returns the number of rows touched. */
    public int update(String sql, Object... parameters) {
        return run(sql, parameters, PreparedStatement::executeUpdate);
    }

    /** The first column of the first row as a number, 0 when the query returns nothing. */
    public long count(String sql, Object... parameters) {
        return run(sql, parameters, ps -> {
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0L;
            }
        });
    }

    /** Every row as a column-name to value map, in column order. */
    public List<Map<String, Object>> rows(String sql, Object... parameters) {
        return run(sql, parameters, ps -> {
            try (ResultSet rs = ps.executeQuery()) {
                ResultSetMetaData meta = rs.getMetaData();
                List<Map<String, Object>> rows = new ArrayList<>();
                while (rs.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    for (int i = 1; i <= meta.getColumnCount(); i++) {
                        row.put(meta.getColumnLabel(i), rs.getObject(i));
                    }
                    rows.add(row);
                }
                return rows;
            }
        });
    }

    /** The owner's connection itself, for a test that needs a transaction; the caller closes it. */
    public Connection open() throws SQLException {
        return owner.open();
    }

    private interface Work<T> {
        T run(PreparedStatement ps) throws SQLException;
    }

    private <T> T run(String sql, Object[] parameters, Work<T> work) {
        return owner.read("Owner SQL failed: " + sql, connection -> {
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                for (int i = 0; i < parameters.length; i++) {
                    ps.setObject(i + 1, parameters[i]);
                }
                return work.run(ps);
            }
        });
    }
}
