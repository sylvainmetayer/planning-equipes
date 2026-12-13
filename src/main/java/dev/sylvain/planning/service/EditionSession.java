package dev.sylvain.planning.service;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * The database side of the edition: the session setting the row policies of
 * V194 read ({@code app.edition_id}). Every business table shows a connection
 * the rows of that edition and none when it is empty, so what a connection
 * sees is decided here and by {@link EditionConnectionHook}, which sets it each
 * time the pool lends one.
 */
public final class EditionSession {

    /** The name of the setting, as the policies of V194 write it. */
    public static final String SETTING = "app.edition_id";

    private EditionSession() {}

    /**
     * Binds {@code editionId} to {@code connection} — empty when {@code null}, which shows no row at all.
     *
     * @param local {@code true} for the current transaction only (it reverts to the session's value at the
     *              commit or the rollback), {@code false} for the whole session
     */
    public static void bind(Connection connection, String editionId, boolean local) throws SQLException {
        try (BoundStatement ps = BoundStatement.prepare(connection, "SELECT set_config('app.edition_id', ?, ?)")) {
            ps.setString(editionId == null ? "" : editionId);
            ps.setBoolean(local);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
            }
        }
    }
}
