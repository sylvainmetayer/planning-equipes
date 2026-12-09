package dev.sylvain.planning.service;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Optional;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/**
 * Connections of the database <b>owner</b> ({@code DB_OWNER_USER}), the account
 * that migrates the schema and that the row policies of V194 do not narrow: it
 * sees every edition at once. The application itself runs as a limited account
 * and must never need this one, so the door is narrow and listed: the only
 * classes allowed to inject it are in {@code OwnerDatabaseStructuralTest}
 * (today the SQL dump tooling, which is enabled on {@code %test} and {@code %dev}
 * alone, and the test helper that prepares and cleans the data).
 *
 * <p>Plain connections, opened per call and closed by the caller, with no pool:
 * the two uses are rare, and a pool of the owner's connections would keep an
 * unrestricted session open for the life of the application.</p>
 */
@ApplicationScoped
public class OwnerDatabase {

    /**
     * Optional, all three: with dev services the datasource is configured at runtime, and a required
     * injection would fail the boot of every test before this class ran.
     */
    private final Optional<String> jdbcUrl;

    private final Optional<String> username;

    private final Optional<String> password;

    @Inject
    public OwnerDatabase(
            @ConfigProperty(name = "quarkus.datasource.jdbc.url") Optional<String> jdbcUrl,
            @ConfigProperty(name = "quarkus.flyway.username") Optional<String> username,
            @ConfigProperty(name = "quarkus.flyway.password") Optional<String> password) {
        this.jdbcUrl = jdbcUrl;
        this.username = username;
        this.password = password;
    }

    /** A new connection as the owner; the caller closes it. */
    public Connection open() throws SQLException {
        return DriverManager.getConnection(
                jdbcUrl.orElseThrow(() -> new IllegalStateException("No datasource URL is configured")),
                username.orElseThrow(() -> new IllegalStateException("DB_OWNER_USER is not configured")),
                password.orElse(""));
    }

    /** Work on a connection of the owner that yields a result, outside any transaction. */
    public <T> T read(String failure, JdbcEditionScope.Query<T> statement) {
        try (Connection connection = open()) {
            return statement.execute(connection);
        } catch (SQLException e) {
            throw new IllegalStateException(failure, e);
        }
    }

    /** Work on a connection of the owner, in one transaction: committed on success, rolled back on any failure. */
    public <T> T write(String failure, JdbcEditionScope.Query<T> statement) {
        try (Connection connection = open()) {
            connection.setAutoCommit(false);
            try {
                T result = statement.execute(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new IllegalStateException(failure, e);
        }
    }
}
