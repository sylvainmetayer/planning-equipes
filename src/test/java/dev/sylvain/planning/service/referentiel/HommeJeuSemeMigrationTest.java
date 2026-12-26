package dev.sylvain.planning.service.referentiel;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import org.eclipse.microprofile.config.Config;
import org.eclipse.microprofile.config.ConfigProvider;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * V195 removes the "Homme-jeu" stand V26 seeded, only from an edition where nothing was
 * entered. Played on the database as V194 leaves it (the seed still in), each case in a
 * transaction rolled back afterwards.
 */
@QuarkusTest
class HommeJeuSemeMigrationTest {

    private static final String SCHEMA = "migration_v195";
    private static final String V195 = "db/migration/V195__installation_neuve_sans_stand_seme.sql";

    @BeforeAll
    static void migrateUpToV194() throws SQLException {
        drop();
        Config config = ConfigProvider.getConfig();
        Flyway.configure()
                .dataSource(
                        config.getValue("quarkus.datasource.jdbc.url", String.class),
                        config.getValue("quarkus.flyway.username", String.class),
                        config.getValue("quarkus.flyway.password", String.class))
                .schemas(SCHEMA)
                .createSchemas(true)
                .locations("classpath:db/migration")
                .target("194")
                .load()
                .migrate();
    }

    @AfterAll
    static void dropSchema() throws SQLException {
        drop();
    }

    @Test
    void aNewInstallLosesTheSeededStandAndKeepsTheLocations() throws Exception {
        afterMigration(sql -> {}, sql -> {
            assertThat(count(sql, "stand")).isZero();
            assertThat(count(sql, "stand_typologie")).isZero();
            // The home page's isEmptyEdition: no stand, no staff member, no timeslot.
            assertThat(count(sql, "animateur")).isZero();
            assertThat(count(sql, "creneau")).isZero();
            // Seeded locations and typologies stay: they do not stop a first use.
            assertThat(count(sql, "emplacement")).isEqualTo(5);
            assertThat(count(sql, "typologie")).isGreaterThan(1);
        });
    }

    @Test
    void aSingleEnteredStaffMemberKeepsTheStand() throws Exception {
        afterMigration(
                sql -> sql.execute("INSERT INTO animateur (edition_id, id, prenom, nom, date_naissance)"
                        + " SELECT id, 'A1', 'P', 'N', DATE '1990-01-01' FROM edition"),
                sql -> assertThat(count(sql, "stand")).isEqualTo(1));
    }

    @Test
    void aSingleEnteredTimeslotKeepsTheStand() throws Exception {
        afterMigration(
                sql -> sql.execute("INSERT INTO creneau (edition_id, date_creneau, heure_debut, heure_fin)"
                        + " SELECT id, DATE '2026-07-01', TIME '09:00', TIME '12:00' FROM edition"),
                sql -> assertThat(count(sql, "stand")).isEqualTo(1));
    }

    @Test
    void anotherStandKeepsBothStands() throws Exception {
        afterMigration(
                sql -> sql.execute("INSERT INTO stand (edition_id, id, nom, effectif_min, effectif_max)"
                        + " SELECT id, 'S2', 'Autre', 1, 2 FROM edition"),
                sql -> assertThat(count(sql, "stand")).isEqualTo(2));
    }

    @Test
    void aModifiedStandStays() throws Exception {
        afterMigration(
                sql -> sql.execute("UPDATE stand SET effectif_max = 2"),
                sql -> assertThat(count(sql, "stand")).isEqualTo(1));
        afterMigration(
                sql -> sql.execute("UPDATE stand SET nom = 'Homme-jeu du centre'"),
                sql -> assertThat(count(sql, "stand")).isEqualTo(1));
        afterMigration(
                sql -> sql.execute(
                        "UPDATE stand SET emplacement_id = (SELECT id FROM emplacement WHERE code = 'MAIRIE')"),
                sql -> assertThat(count(sql, "stand")).isEqualTo(1));
        afterMigration(
                sql -> sql.execute("INSERT INTO stand_typologie (edition_id, stand_id, typologie)"
                        + " SELECT edition_id, 'S1', id FROM typologie WHERE code = 'ENFANT'"),
                sql -> assertThat(count(sql, "stand_typologie")).isEqualTo(2));
    }

    @Test
    void aUsedStandStays() throws Exception {
        afterMigration(
                sql -> sql.execute("INSERT INTO verrouillage_planning (edition_id, id, type, stand_id, jour)"
                        + " SELECT edition_id, 'V1', 'STAND_JOUR', 'S1', DATE '2026-07-01' FROM stand"),
                sql -> assertThat(count(sql, "stand")).isEqualTo(1));
    }

    @Test
    void anEditionPastPreparationKeepsItsStand() throws Exception {
        afterMigration(
                sql -> sql.execute("UPDATE edition SET phase = 'CALCUL'"),
                sql -> assertThat(count(sql, "stand")).isEqualTo(1));
    }

    private interface Step {
        void run(Statement sql) throws SQLException;
    }

    private static void afterMigration(Step arrange, Step check) throws Exception {
        try (Connection connection = connect()) {
            connection.setAutoCommit(false);
            try (Statement sql = connection.createStatement()) {
                sql.execute("SET LOCAL search_path TO " + SCHEMA);
                assertThat(count(sql, "stand")).as("the seed V26 left").isEqualTo(1);
                arrange.run(sql);
                try (InputStream file =
                        Thread.currentThread().getContextClassLoader().getResourceAsStream(V195)) {
                    assertThat(file).as(V195).isNotNull();
                    sql.execute(new String(file.readAllBytes(), StandardCharsets.UTF_8));
                }
                check.run(sql);
            } finally {
                connection.rollback();
            }
        }
    }

    private static long count(Statement sql, String table) throws SQLException {
        try (ResultSet rs = sql.executeQuery("SELECT count(*) FROM " + table)) {
            rs.next();
            return rs.getLong(1);
        }
    }

    private static Connection connect() throws SQLException {
        Config config = ConfigProvider.getConfig();
        return DriverManager.getConnection(
                config.getValue("quarkus.datasource.jdbc.url", String.class),
                config.getValue("quarkus.flyway.username", String.class),
                config.getValue("quarkus.flyway.password", String.class));
    }

    private static void drop() throws SQLException {
        try (Connection connection = connect();
                Statement statement = connection.createStatement()) {
            statement.execute("DROP SCHEMA IF EXISTS " + SCHEMA + " CASCADE");
        }
    }
}
