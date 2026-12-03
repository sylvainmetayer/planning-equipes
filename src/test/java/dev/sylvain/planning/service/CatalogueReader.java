package dev.sylvain.planning.service;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Set;
import java.util.TreeSet;
import javax.sql.DataSource;

/**
 * The reading of the database catalogue the inventories share: {@code EditionDataInventoryTest}
 * (what an edition is made of) and {@code PersonDataInventoryTest} (what holds one person) both
 * start from {@code information_schema}, never from a list written by hand.
 */
public final class CatalogueReader {

    private CatalogueReader() {}

    /** The base tables of the {@code public} schema that have a column named exactly {@code column}. */
    public static Set<String> tablesCarrying(DataSource dataSource, String column) throws SQLException {
        Set<String> tables = new TreeSet<>();
        for (String entry : columnsMatching(dataSource, "^" + column + "$")) {
            tables.add(entry.substring(0, entry.indexOf('.')));
        }
        return tables;
    }

    /** Every {@code table.column} of a base table of the {@code public} schema whose column name matches {@code regex}. */
    public static Set<String> columnsMatching(DataSource dataSource, String regex) throws SQLException {
        Set<String> found = new TreeSet<>();
        try (Connection connection = dataSource.getConnection();
                Statement st = connection.createStatement();
                ResultSet rs = st.executeQuery("SELECT c.table_name, c.column_name FROM information_schema.columns c"
                        + " JOIN information_schema.tables t ON t.table_name = c.table_name AND t.table_schema = c.table_schema"
                        + " WHERE c.table_schema = 'public' AND t.table_type = 'BASE TABLE'"
                        + " AND c.column_name ~ '" + regex.replace("'", "''") + "'")) {
            while (rs.next()) {
                found.add(rs.getString(1) + "." + rs.getString(2));
            }
        }
        return found;
    }
}
