package dev.sylvain.planning.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.sylvain.planning.service.edition.EditionRepository;
import dev.sylvain.planning.service.referentiel.AnimateurRepository;
import dev.sylvain.planning.service.schema.DatabaseBarrierGuard;
import dev.sylvain.planning.testing.OwnerSql;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The second barrier of the edition partition (V194), played against the real
 * database as the application sees it: a limited account, subject to the row
 * policies, one edition at a time and none unless one is bound. The owner
 * ({@link OwnerSql}) sees everything and is the oracle.
 */
@QuarkusTest
class CloisonnementBaseTest {

    private static final String A = "E-CLOIS-A";
    private static final String B = "E-CLOIS-B";

    @Inject
    DataSource dataSource;

    @Inject
    EditionContext editionContext;

    @Inject
    EditionRepository editionRepository;

    @Inject
    AnimateurRepository animateurs;

    @Inject
    OwnerSql owner;

    @ConfigProperty(name = "quarkus.datasource.jdbc.url")
    String jdbcUrl;

    @BeforeEach
    void twoEditionsWithOneCounterEach() {
        cleanUp();
        owner.update("INSERT INTO edition (id, nom) VALUES (?, 'A'), (?, 'B')", A, B);
        owner.update("INSERT INTO compteur_identifiant (edition_id, entite, dernier) VALUES (?, 'STAND', 11)", A);
        owner.update("INSERT INTO compteur_identifiant (edition_id, entite, dernier) VALUES (?, 'STAND', 22)", B);
    }

    @AfterEach
    void cleanUp() {
        owner.update("DELETE FROM edition WHERE id IN (?, ?)", A, B);
        editionContext.invaliderCache();
    }

    private long countAs(String bound, String sql) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            EditionSession.bind(connection, bound, false);
            try (Statement statement = connection.createStatement();
                    ResultSet rs = statement.executeQuery(sql)) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    @Test
    void noEditionBoundShowsNoRowAtAll() throws SQLException {
        assertThat(owner.count("SELECT count(*) FROM compteur_identifiant WHERE edition_id IN (?, ?)", A, B))
                .isEqualTo(2);

        assertThat(countAs(null, "SELECT count(*) FROM compteur_identifiant")).isZero();
        assertThat(countAs(null, "SELECT count(*) FROM stand")).isZero();
        assertThat(countAs(null, "SELECT count(*) FROM animateur")).isZero();
    }

    @Test
    void aBoundEditionShowsItsRowsOnly() throws SQLException {
        assertThat(countAs(A, "SELECT count(*) FROM compteur_identifiant")).isEqualTo(1);
        assertThat(countAs(A, "SELECT count(*) FROM compteur_identifiant WHERE edition_id = '" + B + "'"))
                .isZero();
        assertThat(countAs(B, "SELECT dernier FROM compteur_identifiant")).isEqualTo(22);
    }

    @Test
    void aStatementWithNoEditionPredicateStillSeesOneEditionOnly() throws SQLException {
        // The whole point: a forgotten « WHERE edition_id = ? » is no longer a leak.
        assertThat(countAs(A, "SELECT sum(dernier) FROM compteur_identifiant")).isEqualTo(11);
    }

    @Test
    void writingInAnotherEditionIsRefused() throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            EditionSession.bind(connection, A, false);
            try (Statement statement = connection.createStatement()) {
                assertThatThrownBy(() ->
                                statement.executeUpdate("INSERT INTO compteur_identifiant (edition_id, entite, dernier)"
                                        + " VALUES ('" + B + "', 'ANIMATEUR', 1)"))
                        .isInstanceOf(SQLException.class)
                        .hasMessageContaining("row-level security");
                // A read-side policy hides the rows of the other edition: nothing to update, no error.
                assertThat(statement.executeUpdate(
                                "UPDATE compteur_identifiant SET dernier = 99 WHERE edition_id = '" + B + "'"))
                        .isZero();
            }
        }
        assertThat(owner.count("SELECT dernier FROM compteur_identifiant WHERE edition_id = ?", B))
                .isEqualTo(22);
    }

    @Test
    void thePoolBindsTheEditionOfExecuteInOnEveryBorrow() {
        long inA = editionContext.executeIn(A, () -> hookedCount());
        long inB = editionContext.executeIn(B, () -> hookedCount());
        long inA2 = editionContext.executeIn(A, () -> hookedCount());

        assertThat(inA).isEqualTo(11);
        assertThat(inB).isEqualTo(22);
        assertThat(inA2).isEqualTo(11);
    }

    /** Borrows a connection and reads without binding anything: only the pool's hook can have done it. */
    private long hookedCount() {
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement();
                ResultSet rs = statement.executeQuery("SELECT dernier FROM compteur_identifiant")) {
            return rs.next() ? rs.getLong(1) : -1;
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void aThreadOutsideAnyRequestAndAnyExecuteInIsBoundToNothingAndNeverThrows() throws Exception {
        // The request context does not follow to another thread: editionIdCourant() throws there,
        // editionIdIfAny answers empty, and the connection the pool lends it sees no row.
        var other = java.util.concurrent.Executors.newSingleThreadExecutor();
        try {
            assertThat(other.submit(() -> editionContext.editionIdIfAny(null)).get())
                    .isEmpty();
            assertThat(other.submit(() -> hookedCount()).get()).isEqualTo(-1L);
            assertThat(other.submit(() -> editionContext.executeIn(B, () -> hookedCount()))
                            .get())
                    .isEqualTo(22L);
        } finally {
            other.shutdownNow();
        }
    }

    @Test
    void theActiveEditionFallbackDoesNotLoopThroughThePool() throws SQLException {
        // The suite's active edition is handed back afterwards: the classes after this one rely on it.
        List<Map<String, Object>> wasActive = owner.rows("SELECT id FROM edition WHERE active");
        owner.update("UPDATE edition SET active = FALSE WHERE active");
        owner.update("UPDATE edition SET active = TRUE WHERE id = ?", A);
        editionContext.invaliderCache(); // the next borrow reads the active edition through a borrow of its own
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement();
                ResultSet rs = statement.executeQuery("SELECT current_setting('app.edition_id', true)")) {
            rs.next();
            assertThat(rs.getString(1)).isEqualTo(A);
        } finally {
            owner.update("UPDATE edition SET active = FALSE WHERE id = ?", A);
            wasActive.forEach(row -> owner.update("UPDATE edition SET active = TRUE WHERE id = ?", row.get("id")));
            editionContext.invaliderCache();
        }
    }

    @Test
    void deletingAnEditionCascadesWholeThroughThePolicies() {
        owner.update("INSERT INTO typologie (edition_id, id, code, label) VALUES (?, 'T1', 'T1', 'Une')", A);
        assertThat(owner.count("SELECT count(*) FROM compteur_identifiant WHERE edition_id = ?", A))
                .isEqualTo(1);

        // The application's own path: the cascade runs as the table owner, which the policies do not narrow.
        editionRepository.delete(A);

        assertThat(owner.count("SELECT count(*) FROM compteur_identifiant WHERE edition_id = ?", A))
                .isZero();
        assertThat(owner.count("SELECT count(*) FROM typologie WHERE edition_id = ?", A))
                .isZero();
        assertThat(owner.count("SELECT count(*) FROM compteur_identifiant WHERE edition_id = ?", B))
                .isEqualTo(1);
    }

    @Test
    void duplicatingAnEditionReadsTheSourceThenWritesTheTargetInOneTransaction() {
        String c = "E-CLOIS-C";
        try {
            owner.update("INSERT INTO edition (id, nom) VALUES (?, 'C')", c);
            owner.update("INSERT INTO typologie (edition_id, id, code, label) VALUES (?, 'T1', 'T1', 'Une')", A);
            owner.update(
                    "INSERT INTO creneau (edition_id, date_creneau, heure_debut, heure_fin)"
                            + " VALUES (?, DATE '2026-07-01', TIME '09:00', TIME '12:00')",
                    A);
            owner.update("INSERT INTO emplacement (edition_id, id, code, nom) VALUES (?, 'L1', 'L1', 'Halle')", A);

            // The application's own path, as the limited account: no row of A is visible while C is written.
            editionContext.executeIn(c, () -> {
                editionRepository.duplicate(A, c, true);
            });

            assertThat(owner.count("SELECT count(*) FROM typologie WHERE edition_id = ?", c))
                    .isEqualTo(1);
            assertThat(owner.count("SELECT count(*) FROM emplacement WHERE edition_id = ?", c))
                    .isEqualTo(1);
            assertThat(owner.count("SELECT dernier FROM compteur_identifiant WHERE edition_id = ?", c))
                    .isEqualTo(11);
            assertThat(owner.rows("SELECT id FROM creneau WHERE edition_id IN (?, ?) ORDER BY edition_id", A, c))
                    .hasSize(2);
            // The source is untouched, and the copy stayed in its own edition.
            assertThat(owner.count("SELECT count(*) FROM typologie WHERE edition_id = ?", A))
                    .isEqualTo(1);
        } finally {
            owner.update("DELETE FROM edition WHERE id = ?", c);
        }
    }

    @Test
    void theTokenFunctionsFindAnOwnerWhateverTheBoundEdition() throws SQLException {
        owner.update(
                "INSERT INTO animateur (edition_id, id, prenom, nom, date_naissance, access_token,"
                        + " abonnement_token) VALUES (?, 'A1', 'Ada', 'Test', DATE '1990-01-01', 'tok-clois', 'abo-clois')",
                B);

        // Bound to the other edition, or to none: the function answers all the same, and only the two facts.
        TokenOwner viaEspace = editionContext.executeIn(A, () -> animateurs.resolveAnimateurToken("tok-clois"));
        TokenOwner viaAbonnement = animateurs.resolveAbonnementToken("abo-clois");

        assertThat(viaEspace.editionId()).isEqualTo(B);
        assertThat(viaEspace.animateurId()).isEqualTo("A1");
        assertThat(viaAbonnement.editionId()).isEqualTo(B);
        assertThat(animateurs.resolveAnimateurToken("inconnu")).isNull();
        assertThat(countAs(A, "SELECT count(*) FROM animateur")).isZero();
    }

    @Test
    void theBootCheckRefusesASuperuserAndAcceptsTheApplicationAccount() throws SQLException {
        try (Connection asOwner = owner.open()) {
            assertThat(DatabaseBarrierGuard.problemsOf(asOwner))
                    .anyMatch(problem -> problem.contains("super-utilisateur"))
                    .anyMatch(problem -> problem.contains("possède des tables"));
            assertThatThrownBy(() -> DatabaseBarrierGuard.check(asOwner))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("CREATE ROLE planning_app");
        }
        try (Connection asApplication = dataSource.getConnection()) {
            assertThat(DatabaseBarrierGuard.problemsOf(asApplication)).isEmpty();
        }
    }

    @Test
    void theBootCheckRefusesAMemberThatDoesNotInheritTheGroupRights() throws SQLException {
        String login = "planning_noinherit";
        String secret = java.util.UUID.randomUUID().toString();
        owner.update("DROP ROLE IF EXISTS " + login);
        // DDL takes no bind parameter: the name is a constant, the password a throwaway UUID.
        owner.update(
                "CREATE ROLE " + login + " LOGIN NOINHERIT PASSWORD '" + secret + "' IN ROLE planning_application");
        try (Connection connection = java.sql.DriverManager.getConnection(jdbcUrl, login, secret)) {
            assertThat(DatabaseBarrierGuard.problemsOf(connection))
                    .anyMatch(problem -> problem.contains("n'est pas membre du rôle") && problem.contains("NOINHERIT"));
        } finally {
            owner.update("DROP ROLE IF EXISTS " + login);
        }
    }

    @Test
    void theBootCheckRefusesAnExtraPermissivePolicyAndAWeakenedOne() throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            owner.update("CREATE POLICY ouverte ON typologie USING (true)");
            try {
                assertThat(DatabaseBarrierGuard.problemsOf(connection))
                        .anyMatch(problem -> problem.contains("typologie") && problem.contains("edition_courante"));
            } finally {
                owner.update("DROP POLICY ouverte ON typologie");
            }
            owner.update("ALTER POLICY edition_courante ON typologie USING (true) WITH CHECK (true)");
            try {
                assertThat(DatabaseBarrierGuard.problemsOf(connection))
                        .anyMatch(problem -> problem.contains("typologie") && problem.contains("edition_courante"));
            } finally {
                owner.update("ALTER POLICY edition_courante ON typologie"
                        + " USING (edition_id = current_setting('app.edition_id', true))"
                        + " WITH CHECK (edition_id = current_setting('app.edition_id', true))");
            }
            assertThat(DatabaseBarrierGuard.problemsOf(connection)).isEmpty();
        }
    }

    @Test
    void pgDumpRunsAsTheOwnerBecauseTheLimitedAccountCannotDumpUnderThePolicies() throws SQLException {
        // pg_dump sets row_security = off: under a policy the limited account is refused, not given a partial dump.
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement()) {
            statement.execute("SET row_security = off");
            try {
                assertThatThrownBy(() -> statement.executeQuery("SELECT count(*) FROM compteur_identifiant"))
                        .isInstanceOf(SQLException.class)
                        .hasMessageContaining("row-level security");
            } finally {
                statement.execute("RESET row_security"); // a pooled connection keeps its session settings
            }
        }
        // The owner reads every edition at once, which is what a backup needs.
        assertThat(owner.count("SELECT count(*) FROM compteur_identifiant WHERE edition_id IN (?, ?)", A, B))
                .isEqualTo(2);
    }
}
