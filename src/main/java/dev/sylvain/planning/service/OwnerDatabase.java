package dev.sylvain.planning.service;

import dev.sylvain.planning.config.DefaultSecrets;
import io.quarkus.flyway.FlywayConfigurationCustomizer;
import io.quarkus.runtime.LaunchMode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Optional;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.flywaydb.core.api.configuration.FluentConfiguration;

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
public class OwnerDatabase implements FlywayConfigurationCustomizer {

    /**
     * Optional, all three: with dev services the datasource is configured at runtime, and a required
     * injection would fail the boot of every test before this class ran.
     */
    private final Optional<String> jdbcUrl;

    private final Optional<String> username;

    private final Optional<String> password;

    private final boolean demoInstance;

    @Inject
    public OwnerDatabase(
            @ConfigProperty(name = "quarkus.datasource.jdbc.url") Optional<String> jdbcUrl,
            @ConfigProperty(name = "quarkus.flyway.username") Optional<String> username,
            @ConfigProperty(name = "quarkus.flyway.password") Optional<String> password,
            @ConfigProperty(name = "planning.demo-instance", defaultValue = "false") boolean demoInstance) {
        this.jdbcUrl = jdbcUrl;
        this.username = username;
        this.password = password;
        this.demoInstance = demoInstance;
    }

    /**
     * Refuses a production boot without the owner account, before Flyway runs:
     * left unset, Flyway would quietly fall back to the limited account and fail
     * on a « permission denied » that names neither variable.
     */
    @Override
    public void customize(FluentConfiguration configuration) {
        if (LaunchMode.current().isProduction()) {
            checkOwner(username.orElse(null), password.orElse(null), demoInstance);
        }
    }

    /** Package-private and static so the rule is unit-tested without a production boot. */
    static void checkOwner(String username, String password, boolean demoInstance) {
        if (username == null || username.isBlank()) {
            throw new IllegalStateException("DB_OWNER_USER n'est pas renseigné : depuis la 7.0, les migrations et la"
                    + " sauvegarde passent par le compte propriétaire de la base, distinct du compte de l'application"
                    + " (DB_USER). Renseignez DB_OWNER_USER et DB_OWNER_PASSWORD avec le compte propriétaire"
                    + " (voir « Retrouver une variable d'environnement » dans la documentation d'installation).");
        }
        DefaultSecrets.checkOwnerPassword(password, demoInstance);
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
            return inTransaction(connection, statement);
        } catch (SQLException e) {
            throw new IllegalStateException(failure, e);
        }
    }

    private static <T> T inTransaction(Connection connection, JdbcEditionScope.Query<T> statement) throws SQLException {
        connection.setAutoCommit(false);
        try {
            T result = statement.execute(connection);
            connection.commit();
            return result;
        } catch (SQLException | RuntimeException e) {
            connection.rollback();
            throw e;
        }
    }
}
