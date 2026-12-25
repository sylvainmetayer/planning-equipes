package dev.sylvain.planning.service.schema;

import dev.sylvain.planning.service.BoundStatement;
import io.quarkus.runtime.StartupEvent;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import jakarta.interceptor.Interceptor;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import javax.sql.DataSource;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/**
 * Refuses to boot when the database is not the second barrier of the edition
 * partition (V194): the account the application connects with must be subject
 * to the row policies, and every table carrying an {@code edition_id} must
 * hold its policy. Without this a missing {@code CREATE ROLE} or a superuser
 * left in {@code DB_USER} would boot silently on a database that protects
 * nothing — the very state the 6.x series was in.
 *
 * <p>The form is that of {@link SchemaCompatibilityGuard}: an
 * {@link IllegalStateException} whose message says what is wrong and what to do,
 * in every launch mode (the test suite runs under the barrier as well). It
 * reads the catalogs through the application's own connection, so it judges the
 * account actually in use.</p>
 */
@ApplicationScoped
public class DatabaseBarrierGuard {

    /** The group role the migration V194 creates and grants; the application's account must belong to it. */
    public static final String GROUP_ROLE = "planning_application";

    /**
     * The tables that carry an {@code edition_id} and deliberately no row policy: instance tables that name an
     * edition (a scope, a target, a trace that outlives it) without being partitioned by it, which the
     * {@code TABLES_HORS_EDITION} list of {@code IsolationEditionStructurelleTest} argues one by one.
     * {@code CloisonnementBaseTest} holds the two lists to each other.
     */
    public static final Set<String> INSTANCE_TABLES_WITH_EDITION_ID =
            Set.of("cle_api_edition", "habilitation", "mesure_edition", "solver_job");

    private final DataSource dataSource;

    private final Optional<Integer> maxPoolSize;

    @Inject
    public DatabaseBarrierGuard(
            DataSource dataSource,
            @ConfigProperty(name = "quarkus.datasource.jdbc.max-size") Optional<Integer> maxPoolSize) {
        this.dataSource = dataSource;
        this.maxPoolSize = maxPoolSize;
    }

    void checkAtStartup(@Observes @Priority(Interceptor.Priority.LIBRARY_BEFORE) StartupEvent startup) {
        checkPoolSize(maxPoolSize.orElse(Integer.MAX_VALUE));
        try (Connection connection = dataSource.getConnection()) {
            check(connection);
        } catch (SQLException e) {
            // Typically the limited account does not exist yet: the way out is the same.
            throw new IllegalStateException(
                    "Impossible de se connecter avec le compte de l'application (DB_USER) pour le vérifier : " + e
                            + ". " + WAY_OUT,
                    e);
        }
    }

    /**
     * A code path that holds a connection and reads the cached edition ids or the active edition while that cache
     * is cold borrows a second one: a pool of one connection cannot even load them.
     *
     * @throws IllegalStateException when the pool holds fewer than two connections
     */
    public static void checkPoolSize(int maxSize) {
        if (maxSize < 2) {
            throw new IllegalStateException(
                    "QUARKUS_DATASOURCE_JDBC_MAX_SIZE vaut " + maxSize
                            + " : le pool de connexions doit en compter au moins 2, car lire la liste des éditions à froid, "
                            + "connexion en main, en emprunte une seconde. Retirez la variable (20 par défaut) ou donnez-lui une valeur d'au moins 2.");
        }
    }

    /**
     * Judges the account {@code connection} is opened as.
     *
     * @throws IllegalStateException with every problem found and the way out
     */
    public static void check(Connection connection) throws SQLException {
        List<String> problems = problemsOf(connection);
        if (!problems.isEmpty()) {
            throw new IllegalStateException(describe(problems));
        }
    }

    public static List<String> problemsOf(Connection connection) throws SQLException {
        List<String> problems = new ArrayList<>();
        try (BoundStatement ps = BoundStatement.prepare(
                        connection, "SELECT rolsuper, rolbypassrls FROM pg_roles WHERE rolname = current_user");
                ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                if (rs.getBoolean("rolsuper")) {
                    problems.add("le compte est super-utilisateur, donc ignore toute politique de ligne");
                }
                if (rs.getBoolean("rolbypassrls")) {
                    problems.add("le compte a l'attribut BYPASSRLS, donc ignore toute politique de ligne");
                }
            }
        }
        try (BoundStatement ps = BoundStatement.prepare(connection, """
                        SELECT CASE WHEN EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'planning_application')
                               THEN pg_has_role(current_user, 'planning_application', 'USAGE') ELSE FALSE END""");
                ResultSet rs = ps.executeQuery()) {
            if (rs.next() && !rs.getBoolean(1)) {
                problems.add("le compte n'est pas membre du rôle " + GROUP_ROLE
                        + " (qui porte les droits), ou n'en hérite pas (NOINHERIT)");
            }
        }
        try (BoundStatement ps = BoundStatement.prepare(
                        connection,
                        "SELECT string_agg(tablename::text, ', ' ORDER BY tablename) FROM pg_tables"
                                + " WHERE schemaname = current_schema() AND tableowner = current_user");
                ResultSet rs = ps.executeQuery()) {
            if (rs.next() && rs.getString(1) != null) {
                problems.add("le compte possède des tables (" + rs.getString(1)
                        + "), donc ignore leurs politiques de ligne : elles appartiennent au propriétaire");
            }
        }
        try (BoundStatement ps = BoundStatement.prepare(connection, """
                        SELECT string_agg(c.relname::text, ', ' ORDER BY c.relname)
                        FROM pg_class c
                        WHERE c.relkind = 'r' AND c.relnamespace = current_schema()::regnamespace
                          AND EXISTS (SELECT 1 FROM pg_attribute a
                                      WHERE a.attrelid = c.oid AND a.attname = 'edition_id' AND NOT a.attisdropped)
                          AND (NOT c.relrowsecurity
                               OR NOT EXISTS (SELECT 1 FROM pg_policy p
                                              WHERE p.polrelid = c.oid AND p.polname = 'edition_courante'
                                                AND p.polpermissive AND p.polcmd = '*' AND p.polroles = '{0}'::oid[]
                                                AND pg_get_expr(p.polqual, p.polrelid) LIKE '%app.edition_id%'
                                                AND pg_get_expr(p.polwithcheck, p.polrelid) LIKE '%app.edition_id%')
                               OR EXISTS (SELECT 1 FROM pg_policy p
                                          WHERE p.polrelid = c.oid AND p.polpermissive
                                            AND p.polname <> 'edition_courante'))""");
                ResultSet rs = ps.executeQuery()) {
            if (rs.next() && rs.getString(1) != null) {
                List<String> unprotected =
                        new ArrayList<>(List.of(rs.getString(1).split(", ")));
                unprotected.removeAll(INSTANCE_TABLES_WITH_EDITION_ID);
                if (!unprotected.isEmpty()) {
                    problems.add(
                            "des tables par édition n'ont pas la seule politique de ligne edition_courante, sur app.edition_id ("
                                    + String.join(", ", unprotected) + ") : la migration V194 ne s'est pas appliquée");
                }
            }
        }
        return problems;
    }

    /**
     * In the order an operator types it, as the owner. Flyway has run by now, so the group V194 creates exists:
     * creating the login is enough, and an existing login only lacks the membership.
     */
    private static final String WAY_OUT = "À faire, en tant que propriétaire des tables : créer le compte limité avec "
            + "« CREATE ROLE planning_app LOGIN PASSWORD '…' IN ROLE planning_application; » (le rôle "
            + "planning_application vient de la migration V194), ou, si le compte existe déjà, « GRANT "
            + "planning_application TO planning_app; » ; le donner à l'application par DB_USER et DB_PASSWORD, et "
            + "laisser le compte propriétaire des tables dans DB_OWNER_USER et DB_OWNER_PASSWORD (migrations et "
            + "sauvegarde). Voir le guide « Passer à la 7.0 ».";

    private static String describe(List<String> problems) {
        return "La base de données ne cloisonne pas les éditions : " + String.join(" ; ", problems) + ". " + WAY_OUT;
    }
}
