package dev.sylvain.planning.service.schema;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import org.eclipse.microprofile.config.Config;
import org.eclipse.microprofile.config.ConfigProvider;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * V171 drops what 4.x kept "until 5.0": the {@code …_avant_4_0} archives, the
 * tables {@code gel_referentiel} and {@code machine_calcul}, and the backups a
 * 3.x release stored before a wipe, with the {@code plan} column they alone
 * filled. Played on the schema as 4.x left it (the migrations up to V170, in a
 * schema of their own), every dropped table holding a row, then the V171 file
 * itself in a transaction rolled back afterwards.
 */
@QuarkusTest
class ArchivesRemovalMigrationTest {

    private static final String SCHEMA = "migration_v171";
    private static final String V171 = "db/migration/V171__retrait_des_archives_de_la_4_x.sql";

    private static final List<String> DROPPED = List.of(
            "declaration_coequipier_avant_4_0",
            "solve_budget_avant_4_0",
            "kpi_historique_avant_4_0",
            "kpi_realise_avant_4_0",
            "ponderation_contrainte_historique_avant_4_0",
            "exclusion_publication_avant_4_0",
            "contrainte_ad_hoc_avant_4_0",
            "journee_type_avant_4_0",
            "gel_referentiel",
            "machine_calcul");

    @BeforeAll
    static void migrateUpToV170() throws SQLException {
        drop();
        Config config = ConfigProvider.getConfig();
        Flyway.configure()
                .dataSource(
                        config.getValue("quarkus.datasource.jdbc.url", String.class),
                        config.getValue("quarkus.datasource.username", String.class),
                        config.getValue("quarkus.datasource.password", String.class))
                .schemas(SCHEMA)
                .createSchemas(true)
                .locations("classpath:db/migration")
                .target("170")
                .load()
                .migrate();
    }

    @AfterAll
    static void dropSchema() throws SQLException {
        drop();
    }

    @Test
    void theArchivesGoEvenWhenTheyHoldRows() throws Exception {
        try (Connection connection = connect()) {
            connection.setAutoCommit(false);
            try (Statement sql = connection.createStatement()) {
                sql.execute("SET LOCAL search_path TO " + SCHEMA);
                fillTheDroppedTables(sql);
                for (String table : DROPPED) {
                    assertThat(text(sql, "SELECT count(*) FROM " + table))
                            .as(table)
                            .isNotEqualTo("0");
                }

                play(sql);

                assertThat(remaining(sql, "table_name LIKE '%avant_4_0'")).isEmpty();
                assertThat(remaining(sql, "table_name IN ('gel_referentiel', 'machine_calcul')"))
                        .isEmpty();
                // What the archives were taken from is untouched.
                assertThat(text(sql, "SELECT count(*) FROM animateur WHERE edition_id = 'E-ARCH'"))
                        .isEqualTo("1");
                assertThat(text(sql, "SELECT phase FROM edition WHERE id = 'E-ARCH'"))
                        .isEqualTo("PREPARATION");
            } finally {
                connection.rollback();
            }
        }
    }

    /**
     * A 3.x backup — its plan in the column, its file in a format 5.0 no longer
     * reads — is deleted; a 4.x one, its plan in the file, stays as it is, and
     * the backup a restore of the 3.x one took only loses that reference.
     */
    @Test
    void theBackupsOfAThreeReleaseGoWithTheirPlanColumn() throws Exception {
        try (Connection connection = connect()) {
            connection.setAutoCommit(false);
            try (Statement sql = connection.createStatement()) {
                sql.execute("SET LOCAL search_path TO " + SCHEMA);
                sql.execute("INSERT INTO edition (id, nom) VALUES ('E-COPIES', 'Avec copies')");
                sql.execute("INSERT INTO sauvegarde_avant_vidage (edition_id, id, origine, contenu, plan) VALUES"
                        + " ('E-COPIES', 1, 'RESET', 'stands: []', '{\"affectations\": [], \"verrouillages\": []}'),"
                        + " ('E-COPIES', 2, 'IMPORT', E'version: 7\\nplan:\\n  affectations: []', NULL)");
                sql.execute("INSERT INTO sauvegarde_avant_vidage"
                        + " (edition_id, id, origine, contenu, restaure_id, restauration_aboutie) VALUES"
                        + " ('E-COPIES', 3, 'RESTORE', E'version: 7\\nplan:\\n  verrous: []', 1, TRUE)");

                play(sql);

                assertThat(rows(
                                sql,
                                "SELECT id || '|' || origine || '|' || coalesce(restaure_id::text, '-') || '|'"
                                        + " || coalesce(restauration_aboutie::text, '-') || '|' || contenu"
                                        + " FROM sauvegarde_avant_vidage WHERE edition_id = 'E-COPIES' ORDER BY id"))
                        .containsExactly(
                                "2|IMPORT|-|-|version: 7\nplan:\n  affectations: []",
                                "3|RESTORE|-|true|version: 7\nplan:\n  verrous: []");
                assertThat(rows(
                                sql,
                                "SELECT column_name FROM information_schema.columns WHERE table_schema = '" + SCHEMA
                                        + "' AND table_name = 'sauvegarde_avant_vidage' AND column_name = 'plan'"))
                        .isEmpty();
            } finally {
                connection.rollback();
            }
        }
    }

    /** One row in every table V171 drops, each hanging from the same edition where it has one. */
    private static void fillTheDroppedTables(Statement sql) throws SQLException {
        sql.execute("INSERT INTO edition (id, nom) VALUES ('E-ARCH', 'Avec archives')");
        sql.execute("INSERT INTO animateur (edition_id, id, prenom, nom, date_naissance)"
                + " VALUES ('E-ARCH', 'A1', 'P', 'N', DATE '1990-01-01')");
        sql.execute("INSERT INTO declaration_coequipier_avant_4_0"
                + " (edition_id, id, animateur_id, nature, coequipiers, statut, cree_le, motif)"
                + " VALUES ('E-ARCH', 'D1', 'A1', 'COVOITURAGE', 'A2', 'ECARTEE', now(), 'motif libre')");
        sql.execute("INSERT INTO solve_budget_avant_4_0 (edition_id, duree_resolution_secondes) VALUES ('E-ARCH', 60)");
        sql.execute("INSERT INTO kpi_historique_avant_4_0 (edition_id, kpi) VALUES ('E-ARCH', '{}')");
        sql.execute("INSERT INTO kpi_realise_avant_4_0 (edition_id, typologie_id, premier_jour, dernier_jour,"
                + " jours_comptes, sieges_publies, sieges_tenus, absences, remplacements, sieges_vides,"
                + " sieges_retires, sieges_ajoutes, minutes_publiees, minutes_realisees, minutes_perdues)"
                + " VALUES ('E-ARCH', '', '2024-07-10', '2024-07-20', 1, 1, 1, 0, 0, 0, 0, 0, 60, 60, 0)");
        sql.execute("INSERT INTO ponderation_contrainte_historique_avant_4_0"
                + " (edition_id, nom, poids_avant, poids_apres, origine)"
                + " VALUES ('E-ARCH', 'equilibrerCharge', 5, 25, 'ECRAN')");
        sql.execute("INSERT INTO exclusion_publication_avant_4_0 (edition_id, animateur_id, differe_le)"
                + " VALUES ('E-ARCH', 'A1', now())");
        sql.execute("INSERT INTO contrainte_ad_hoc_avant_4_0 (edition_id, id, type, animateur_ids)"
                + " VALUES ('E-ARCH', 'C1', 'AFFECTATION_FORCEE', 'A1')");
        sql.execute("INSERT INTO journee_type_avant_4_0 (edition_id, id, nom, vacations, dates, motif)"
                + " VALUES ('E-ARCH', 1, 'Semaine', '', '2026-07-04', 'sans vacation')");
        sql.execute("INSERT INTO gel_referentiel (edition_id, famille) VALUES ('E-ARCH', 'STANDS')");
        sql.execute("INSERT INTO machine_calcul (version, alea, demarree_le, derniere_activite)"
                + " VALUES ('4.0.0', 'x', now(), now())");
    }

    private static void play(Statement sql) throws Exception {
        try (InputStream file = Thread.currentThread().getContextClassLoader().getResourceAsStream(V171)) {
            assertThat(file).as(V171).isNotNull();
            sql.execute(new String(file.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    private static List<String> remaining(Statement sql, String predicate) throws SQLException {
        return rows(
                sql,
                "SELECT table_name FROM information_schema.tables WHERE table_schema = '" + SCHEMA + "' AND "
                        + predicate);
    }

    private static List<String> rows(Statement sql, String query) throws SQLException {
        List<String> rows = new ArrayList<>();
        try (ResultSet rs = sql.executeQuery(query)) {
            while (rs.next()) {
                rows.add(rs.getString(1));
            }
        }
        return rows;
    }

    private static String text(Statement sql, String query) throws SQLException {
        try (ResultSet rs = sql.executeQuery(query)) {
            rs.next();
            return rs.getString(1);
        }
    }

    private static Connection connect() throws SQLException {
        Config config = ConfigProvider.getConfig();
        return DriverManager.getConnection(
                config.getValue("quarkus.datasource.jdbc.url", String.class),
                config.getValue("quarkus.datasource.username", String.class),
                config.getValue("quarkus.datasource.password", String.class));
    }

    private static void drop() throws SQLException {
        try (Connection connection = connect();
                Statement statement = connection.createStatement()) {
            statement.execute("DROP SCHEMA IF EXISTS " + SCHEMA + " CASCADE");
        }
    }
}
