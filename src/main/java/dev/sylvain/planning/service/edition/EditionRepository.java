package dev.sylvain.planning.service.edition;

import dev.sylvain.planning.domain.Edition;
import dev.sylvain.planning.domain.EditionPhase;
import dev.sylvain.planning.service.BoundStatement;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.EditionSession;
import dev.sylvain.planning.service.JdbcEditionScope;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import javax.sql.DataSource;

/**
 * Direct JDBC access to the {@code edition} table — the editions the whole
 * reference model is partitioned into (see {@code docs/decisions/0001-cloisonnement-par-edition.md}).
 *
 * <p>Deliberately separate from {@link StandRepository} and its siblings: those read
 * and writes <i>inside</i> an edition and gets its scope from
 * {@link EditionContext}, this one manipulates the scopes themselves and must
 * therefore stay edition-agnostic.</p>
 */
@ApplicationScoped
public class EditionRepository {

    private static final String FROM = " FROM ";

    /**
     * The id the first edition of a fresh database carries — V30 seeded it as
     * {@code DEFAUT}, V100 renumbered it, V118 made it the active one. Nothing
     * falls back on it any more: it only names the seed.
     */
    public static final String EDITION_DEFAUT_ID = "E1";

    /**
     * Reference tables copied by {@link #duplicate}, ordered so a sequential
     * insert never breaks a foreign key. {@code creneau} and its children are
     * absent: their ids are DB-generated and need the remapping handled
     * separately below. Solver <i>results</i> ({@code poste_affectation},
     * {@code planning_resolution}) are absent too — duplicating an edition
     * means "2026 = 2025 minus the assignments". The notes laid on seats
     * ({@code note_siege}) are of the same family — free text about last year's
     * plan, possibly naming somebody — and are left behind too.
     *
     * <p><b>Every column of a table listed here is copied, or excused by name
     * in {@code EditionDuplicationStructurelleTest}.</b> The list is written by
     * hand and a migration adding a column does not touch it: {@code
     * heure_debut_soiree} (V74) and {@code mail_fin_resolution} were silently
     * reset to their default on every duplication, and {@code typologie.polyvalent}
     * with them — a duplicated edition lost which typologie was the polyvalent
     * one. That test is what makes the next added column loud.</p>
     */
    static final List<TableToCopy> TABLES_A_COPIER = List.of(
            new TableToCopy("typologie", "id, code, label, polyvalent, max_creneaux_par_animateur, description"),
            new TableToCopy("emplacement", "id, code, nom, latitude, longitude"),
            // email travels with the copy (the canicule-edition ritual of issue
            // #172 ends with « Envoyer à all », mute without it); neither token
            // does: the column defaults mint fresh ones per edition, so an
            // espace link and a calendar subscription each keep designating
            // exactly one edition. The phone number travels like the address:
            // the day-of team calls the same people again next year.
            new TableToCopy("animateur", "id, prenom, nom, date_naissance, manager, email, telephone"),
            new TableToCopy(
                    "stand",
                    "id, code, nom, effectif_min, effectif_max, reserve_majeurs, premium, emplacement_id, "
                            + "niveau_effort"),
            new TableToCopy("animateur_competence", "animateur_id, typologie, niveau"),
            new TableToCopy("animateur_jour_indispo", "animateur_id, jour"),
            new TableToCopy("animateur_souhait", "animateur_id, typologie"),
            new TableToCopy("stand_typologie", "stand_id, typologie"),
            // A consigne's plages stay behind with it (ADR 0125): the dated consignes are not copied.
            new TableToCopy(
                    "stand_indisponibilite",
                    "stand_id, date_indisponibilite, heure_debut, heure_fin, motif, depliee, consigne",
                    " AND NOT consigne"),
            new TableToCopy(
                    "stand_ouverture",
                    "stand_id, date_ouverture, heure_debut, heure_fin, motif, effectif, depliee, consigne",
                    " AND NOT consigne"),
            // The stand's model (V37, ADR 0104): the recurring rules a dateless edition keeps until
            // it has days. Their BIGSERIAL ids are kept as-is — the PKs are composite (edition_id,
            // id), the child FK follows the new edition_id, and the shared sequence has already
            // consumed those values, so future inserts cannot collide.
            new TableToCopy(
                    "stand_horaire",
                    "id, stand_id, mode, type_jours, jours_semaine, date_debut, date_fin, dates, motif"),
            new TableToCopy("stand_horaire_fenetre", "id, horaire_id, position, heure_debut, heure_fin, effectif"),
            // Day templates (V75): ids copied verbatim — one global sequence, so a
            // copied id never meets a generated one.
            new TableToCopy("gabarit", "id, nom"),
            new TableToCopy("gabarit_vacation", "id, gabarit_id, position, heure_debut, heure_fin"),
            new TableToCopy("gabarit_date", "date_jour, gabarit_id"),
            // "nom, actif": since V82 a row carries the explicit state, and the
            // column is NOT NULL with no default — a copy leaving it out would fail.
            new TableToCopy("constraint_toggle", "nom, actif"),
            new TableToCopy("ponderation_contrainte", "nom, poids, obligatoire"),
            new TableToCopy(
                    "parametres_legaux",
                    "duree_hebdomadaire_max_minutes, duree_hebdomadaire_max_mineur_minutes, "
                            + "repos_quotidien_minimal_minutes, coupure_repas_minutes, "
                            + "coupure_repas_midi_debut, coupure_repas_midi_fin, coupure_repas_soir_debut, "
                            + "coupure_repas_soir_fin, duree_vacation_max_minutes, heure_debut_soiree, "
                            + "duree_pause_minutes"),
            new TableToCopy(
                    "parametres_qualite",
                    "max_emplacements_distincts_par_jour, heure_service_tardif, heure_service_matinal, "
                            + "repos_souhaite_apres_service_tardif_minutes, typologies_distinctes_max, "
                            + "jours_consecutifs_max, vitesse_marche_km_h, facteur_detour, "
                            + "tolerance_trajet_minutes, tolerance_arrivee_groupee_minutes, placement_repas, "
                            + "amplitude_journaliere_max_minutes"),
            new TableToCopy("parametres_solveur", "mail_fin_resolution"),
            // Who the animateurs call: the organisation rarely changes number from one year to the next.
            new TableToCopy("contact_organisation", "telephone, email"),
            // Consigne presets (V90, issue #4) describe the event's shape —
            // « Plan canicule » is the same plan next year — so they travel;
            // the dated consignes made from them belong to one edition's days
            // and stay behind, like the plan itself.
            new TableToCopy(
                    "prereglage_consigne",
                    // cree_le travels: a preset copied into the next edition keeps
                    // its history, like an ad hoc constraint does. modifie_le is
                    // reborn, as on every table.
                    "id, nom, fermeture_debut, fermeture_fin, motif, repas_midi_debut, repas_midi_fin, "
                            + "repas_soir_debut, repas_soir_fin, repas_coupure_minutes, repas_justification, "
                            + "cree_le"),
            new TableToCopy("prereglage_consigne_fenetre", "prereglage_id, position, heure_debut, heure_fin"),
            // The weather alert travels with the presets it suggests (ADR 0074),
            // switched OFF: `actif` is left out, so the copy falls back on its
            // default — an edition just duplicated queries nobody until someone
            // decides it should.
            new TableToCopy(
                    "parametres_meteo",
                    "horizon_jours, seuil_temperature, seuil_rafales, orage, prereglage_chaleur, prereglage_vent, "
                            + "prereglage_orage"),
            // What the responsables de stand read (names or shifts only) travels
            // with the stands it names — their ids are copied verbatim. The
            // rights of the accounts do not: a responsable is named per event.
            // Copied CLOSED: the default row is not copied at all (no row = shifts only)
            // and a stand's exception keeps its stand but not its choice (noms_visibles
            // falls back on FALSE, no date) — the administrator reopens names in the copy.
            new TableToCopy("reglage_noms_stand", "stand_id"),
            // The id counters travel with the ids they handed out (ADR 0050):
            // the copy keeps every id verbatim, so its next animateur must be
            // numbered after the ones it inherited, not from A1 again. Copied
            // even without the people — a number is never handed out twice.
            new TableToCopy("compteur_identifiant", "entite, dernier"));

    /** {@code condition} narrows the rows copied, appended to the edition predicate; empty copies them all. */
    record TableToCopy(String nom, String colonnes, String condition) {

        TableToCopy(String nom, String colonnes) {
            this(nom, colonnes, "");
        }
    }

    private final DataSource dataSource;

    private final JdbcEditionScope scope;

    @Inject
    public EditionRepository(DataSource dataSource, JdbcEditionScope scope) {
        this.dataSource = dataSource;
        this.scope = scope;
    }

    public List<Edition> listEditions() {
        List<Edition> editions = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
                BoundStatement ps = BoundStatement.prepare(
                        connection,
                        "SELECT id, nom, active, cree_le, phase, phase_depuis, structure_debloquee FROM edition"
                                + " ORDER BY cree_le, id");
                ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                Timestamp creeLe = rs.getTimestamp("cree_le");
                Edition edition = new Edition(
                        rs.getString("id"),
                        rs.getString("nom"),
                        rs.getBoolean("active"),
                        creeLe != null ? creeLe.toInstant() : null);
                edition.setPhase(EditionPhase.valueOf(rs.getString("phase")));
                edition.setPhaseDepuis(rs.getTimestamp("phase_depuis").toInstant());
                edition.setStructureDebloquee(rs.getBoolean("structure_debloquee"));
                editions.add(edition);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to list editions", e);
        }
        return editions;
    }

    /** One edition of {@link #listEditions()}, by its id. */
    public Optional<Edition> find(String id) {
        return listEditions().stream()
                .filter(edition -> Objects.equals(edition.getId(), id))
                .findFirst();
    }

    /** The edition's name, its id when it has none or no longer exists. */
    public String nameOf(String id) {
        return find(id).map(Edition::getNom).orElse(id);
    }

    /** Refuses an id that names no edition, in {@code 404}. */
    void requireExisting(String id) {
        if (!exists(id)) {
            throw new BusinessError.NotFound("Édition inconnue : " + id);
        }
    }

    public boolean exists(String id) {
        try (Connection connection = dataSource.getConnection();
                BoundStatement ps = BoundStatement.prepare(connection, "SELECT 1 FROM edition WHERE id = ?")) {
            ps.setString(id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to probe edition " + id, e);
        }
    }

    /**
     * Id of the edition flagged {@code active}, if any. None is a valid state
     * (between two events, ADR 0072), and nothing falls back on another one:
     * an edition that is not active never reaches outside.
     */
    public Optional<String> activeEditionId() {
        try (Connection connection = dataSource.getConnection()) {
            return activeEditionId(connection);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load the active edition", e);
        }
    }

    /**
     * Same, read on a connection the caller already holds: {@code edition} carries no row policy, so any
     * connection reads it. The pool's hook has no other way, borrowing a second one while holding the first
     * would starve a pool whose connections are all in that position.
     */
    public Optional<String> activeEditionId(Connection connection) {
        try (BoundStatement ps = BoundStatement.prepare(connection, "SELECT id FROM edition WHERE active");
                ResultSet rs = ps.executeQuery()) {
            return rs.next() ? Optional.of(rs.getString("id")) : Optional.empty();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load the active edition", e);
        }
    }

    /**
     * Creates the edition, or renames it if it already exists — {@code active}
     * is never touched here: every edition is born inactive (ADR 0072).
     */
    public void save(Edition edition) {
        try (Connection connection = dataSource.getConnection();
                BoundStatement ps = BoundStatement.prepare(connection, """
                        INSERT INTO edition (id, nom, active)
                        VALUES (?, ?, FALSE)
                        ON CONFLICT (id)
                        DO UPDATE SET nom = EXCLUDED.nom""")) {
            ps.setString(edition.getId());
            ps.setString(edition.getNom());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to save edition " + edition.getId(), e);
        }
    }

    /**
     * Makes {@code id} the active edition and every other one inactive, in a
     * single transaction (clear-then-set order, so the partial unique index on
     * {@code active} is never violated in between). The switch is atomic: no
     * instant sees two active editions, nor — unless the caller asked for it —
     * none.
     */
    public void activate(String id) {
        scope.write("Failed to activate edition " + id, connection -> {
            // Serialises two switches: under READ COMMITTED both would clear the
            // same former row, and the second would then break the unique index.
            try (BoundStatement ps =
                    BoundStatement.prepare(connection, "SELECT pg_advisory_xact_lock(hashtext('edition.active'))")) {
                ps.execute();
            }
            try (BoundStatement ps =
                    BoundStatement.prepare(connection, "UPDATE edition SET active = FALSE WHERE active")) {
                ps.executeUpdate();
            }
            try (BoundStatement ps =
                    BoundStatement.prepare(connection, "UPDATE edition SET active = TRUE WHERE id = ?")) {
                ps.setString(id);
                ps.executeUpdate();
            }
        });
    }

    /**
     * Moves the edition to {@code phase} (ADR 0115). Entering a phase always
     * leaves the structure frozen: an unblocking belongs to the publication it
     * was asked under, never to the next phase. The date moves only when the
     * phase does, so declaring the same phase twice is one declaration.
     */
    public void setPhase(String id, EditionPhase phase) {
        update("Failed to set the phase of edition " + id, """
                UPDATE edition SET phase_depuis = CASE WHEN phase = ? THEN phase_depuis ELSE now() END,
                    phase = ?, structure_debloquee = FALSE
                WHERE id = ?""", phase.name(), phase.name(), id);
    }

    /**
     * Unblocks or refreezes the structure of a published edition; {@code false}
     * when the edition is not {@link EditionPhase#PUBLIEE}, where the flag
     * means nothing (a check constraint holds it there).
     */
    public boolean setStructureDebloquee(String id, boolean debloquee) {
        return update(
                        "Failed to unblock the structure of edition " + id,
                        "UPDATE edition SET structure_debloquee = ? WHERE id = ? AND phase = 'PUBLIEE'",
                        debloquee,
                        id)
                > 0;
    }

    /**
     * What a publication does to the phase: a first publication moves the
     * edition to {@link EditionPhase#PUBLIEE}, a later one keeps it there and
     * refreezes a structure unblocked meanwhile. A finished edition stays
     * {@link EditionPhase#TERMINEE}: publishing never reopens anything.
     */
    public void markPublished(String id) {
        update("Failed to mark edition " + id + " published", """
                UPDATE edition SET phase_depuis = CASE WHEN phase = 'PUBLIEE' THEN phase_depuis ELSE now() END,
                    phase = 'PUBLIEE', structure_debloquee = FALSE
                WHERE id = ? AND phase <> 'TERMINEE'""", id);
    }

    private int update(String failure, String sql, Object... parameters) {
        try (Connection connection = dataSource.getConnection();
                BoundStatement ps = BoundStatement.prepare(connection, sql)) {
            for (Object parameter : parameters) {
                ps.setObject(parameter);
            }
            return ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException(failure, e);
        }
    }

    /** Leaves no edition active — the state between two events. */
    public void deactivate(String id) {
        try (Connection connection = dataSource.getConnection();
                BoundStatement ps =
                        BoundStatement.prepare(connection, "UPDATE edition SET active = FALSE WHERE id = ?")) {
            ps.setString(id);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to deactivate edition " + id, e);
        }
    }

    /** Drops the edition and, by {@code ON DELETE CASCADE}, its whole reference model. */
    public void delete(String id) {
        try (Connection connection = dataSource.getConnection();
                BoundStatement ps = BoundStatement.prepare(connection, "DELETE FROM edition WHERE id = ?")) {
            ps.setString(id);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to delete edition " + id, e);
        }
    }

    /**
     * How many animateurs, stands, timeslots and seats the <b>current</b>
     * edition holds, for the line the journal of conservation writes before the
     * edition is deleted — counts, never a name. Read inside
     * {@code EditionContext.executeIn}.
     */
    public java.util.Map<String, Integer> countObjects() {
        return scope.read("Failed to count the objects of an edition", connection -> {
            java.util.Map<String, Integer> counts = new java.util.LinkedHashMap<>();
            counts.put("animateur", count(connection, "SELECT COUNT(*) FROM animateur WHERE edition_id = ?"));
            counts.put("stand", count(connection, "SELECT COUNT(*) FROM stand WHERE edition_id = ?"));
            counts.put("creneau", count(connection, "SELECT COUNT(*) FROM creneau WHERE edition_id = ?"));
            counts.put(
                    "poste_affectation",
                    count(connection, "SELECT COUNT(*) FROM poste_affectation WHERE edition_id = ?"));
            return counts;
        });
    }

    private int count(Connection connection, String sql) throws SQLException {
        try (BoundStatement ps = scope.prepare(connection, sql);
                ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getInt(1);
        }
    }

    /**
     * Copies the whole reference model of {@code sourceId} into the
     * already-created {@code cibleId}, in one transaction — the "2026 = 2025
     * minus the assignments" action. Solver results are never copied.
     *
     * <p>A connection sees one edition at a time (the row policies of V194), so
     * the copy is made in two steps inside the transaction: every table of the
     * source is first read into a temporary table (the edition bound to the
     * source), then every temporary table is written into the target (the edition
     * bound to the target). Neither edition is ever visible together with the
     * other, and the whole stays atomic.</p>
     *
     * <p>Business ids are preserved verbatim, which is what the composite
     * {@code (edition_id, id)} primary keys of V32 are for. {@code creneau} is the
     * one exception — its id is a DB-generated identity, so new ids are drawn
     * up-front into a temporary mapping table and the rows referencing them are
     * rewritten through it.</p>
     */
    public void duplicate(String sourceId, String cibleId, boolean avecAnimateurs) {
        scope.write("Failed to duplicate edition " + sourceId + " into " + cibleId, connection -> {
            List<TableToCopy> tables = TABLES_A_COPIER.stream()
                    .filter(table -> avecAnimateurs || !TABLES_DE_PERSONNES.contains(table.nom()))
                    .toList();
            // Step 1, as the source: read everything.
            EditionSession.bind(connection, sourceId, true);
            for (TableToCopy table : tables) {
                readTable(connection, table, sourceId);
            }
            readCreneaux(connection, sourceId);
            // Every ad hoc constraint names at least one animateur
            // (TypeContrainteAdHoc has no scope-only variant), so leaving the
            // people behind leaves none of them standing: copying them would
            // produce rows pointing at absent persons, and contrainte_animateur
            // would not even insert.
            if (avecAnimateurs) {
                readContraintesAdHoc(connection, sourceId);
            }
            // Step 2, as the target: write everything, in the order the foreign keys want.
            EditionSession.bind(connection, cibleId, true);
            for (TableToCopy table : tables) {
                writeTable(connection, table, cibleId);
            }
            writeCreneaux(connection, cibleId);
            if (avecAnimateurs) {
                writeContraintesAdHoc(connection, cibleId);
            }
        });
    }

    /**
     * The tables a duplication « sans les personnes » leaves behind (issue #90):
     * the roster and everything hanging off a person.
     *
     * <p>{@code stand_typologie} is deliberately absent — it carries a stand and
     * a typologie, never somebody — and so is every parameter table: what the
     * year-template case wants is the structure without the roster, not an
     * empty edition.</p>
     */
    private static final Set<String> TABLES_DE_PERSONNES =
            Set.of("animateur", "animateur_competence", "animateur_jour_indispo", "animateur_souhait");

    /** The temporary table holding one table's rows between the two steps of {@link #duplicate}. */
    private static String stash(String table) {
        return "dup_" + table;
    }

    private void readTable(Connection connection, TableToCopy table, String sourceId) throws SQLException {
        // Column lists come from the constant above, never from user input.
        try (Statement statement = connection.createStatement()) {
            statement.execute("CREATE TEMPORARY TABLE " + stash(table.nom()) + " ON COMMIT DROP AS SELECT "
                    + table.colonnes() + FROM + table.nom() + " WITH NO DATA");
        }
        try (BoundStatement ps = BoundStatement.prepare(
                connection,
                "INSERT INTO " + stash(table.nom()) + " SELECT " + table.colonnes() + FROM + table.nom()
                        + " WHERE edition_id = ?" + table.condition())) {
            ps.setString(sourceId);
            ps.executeUpdate();
        }
    }

    private void writeTable(Connection connection, TableToCopy table, String cibleId) throws SQLException {
        try (BoundStatement ps = BoundStatement.prepare(
                connection,
                "INSERT INTO " + table.nom() + " (edition_id, " + table.colonnes() + ") SELECT ?, " + table.colonnes()
                        + FROM + stash(table.nom()))) {
            ps.setString(cibleId);
            ps.executeUpdate();
        }
    }

    /**
     * Draws one new identity value per source créneau into a temporary mapping
     * table, and stashes the rows that will be inserted with those ids. Pairing
     * old and new ids this way is what lets {@code creneau_stand_ouvert} and
     * {@code contrainte_ad_hoc.creneau_id} be rewritten set-wise; relying on
     * the order of an {@code INSERT … RETURNING} would not be guaranteed.
     */
    private void readCreneaux(Connection connection, String sourceId) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("CREATE TEMPORARY TABLE creneau_remap ("
                    + "ancien_id BIGINT PRIMARY KEY, nouvel_id BIGINT NOT NULL) ON COMMIT DROP");
            statement.execute("CREATE TEMPORARY TABLE dup_creneau ON COMMIT DROP AS SELECT id, date_creneau,"
                    + " heure_debut, heure_fin FROM creneau WITH NO DATA");
            statement.execute("CREATE TEMPORARY TABLE dup_creneau_stand_ouvert ON COMMIT DROP AS SELECT"
                    + " creneau_id, stand_id FROM creneau_stand_ouvert WITH NO DATA");
        }
        try (BoundStatement ps = BoundStatement.prepare(connection, """
                INSERT INTO creneau_remap (ancien_id, nouvel_id)
                SELECT id, nextval(pg_get_serial_sequence('creneau', 'id'))
                FROM creneau
                WHERE edition_id = ?""")) {
            ps.setString(sourceId);
            ps.executeUpdate();
        }
        try (BoundStatement ps = BoundStatement.prepare(connection, """
                INSERT INTO dup_creneau (id, date_creneau, heure_debut, heure_fin)
                SELECT r.nouvel_id, c.date_creneau, c.heure_debut, c.heure_fin
                FROM creneau c
                JOIN creneau_remap r ON r.ancien_id = c.id
                WHERE c.edition_id = ?""")) {
            ps.setString(sourceId);
            ps.executeUpdate();
        }
        try (BoundStatement ps = BoundStatement.prepare(connection, """
                INSERT INTO dup_creneau_stand_ouvert (creneau_id, stand_id)
                SELECT r.nouvel_id, cso.stand_id
                FROM creneau_stand_ouvert cso
                JOIN creneau_remap r ON r.ancien_id = cso.creneau_id
                WHERE cso.edition_id = ?""")) {
            ps.setString(sourceId);
            ps.executeUpdate();
        }
    }

    private void writeCreneaux(Connection connection, String cibleId) throws SQLException {
        try (BoundStatement ps = BoundStatement.prepare(connection, """
                INSERT INTO creneau (id, edition_id, date_creneau, heure_debut, heure_fin)
                SELECT id, ?, date_creneau, heure_debut, heure_fin FROM dup_creneau""")) {
            ps.setString(cibleId);
            ps.executeUpdate();
        }
        try (BoundStatement ps = BoundStatement.prepare(connection, """
                INSERT INTO creneau_stand_ouvert (edition_id, creneau_id, stand_id)
                SELECT ?, creneau_id, stand_id FROM dup_creneau_stand_ouvert""")) {
            ps.setString(cibleId);
            ps.executeUpdate();
        }
    }

    /** Ad hoc constraints last: they reference both a stand and a (remapped) créneau. */
    private void readContraintesAdHoc(Connection connection, String sourceId) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("CREATE TEMPORARY TABLE dup_contrainte_ad_hoc ON COMMIT DROP AS SELECT id, type,"
                    + " creneau_id, stand_id, raison, cree_par, cree_le, creneau_date, creneau_heure_debut,"
                    + " creneau_heure_fin FROM contrainte_ad_hoc WITH NO DATA");
            statement.execute("CREATE TEMPORARY TABLE dup_contrainte_animateur ON COMMIT DROP AS SELECT"
                    + " contrainte_id, animateur_id, position FROM contrainte_animateur WITH NO DATA");
        }
        try (BoundStatement ps = BoundStatement.prepare(connection, """
                INSERT INTO dup_contrainte_ad_hoc (id, type, creneau_id, stand_id, raison, cree_par, cree_le,
                creneau_date, creneau_heure_debut, creneau_heure_fin)
                SELECT c.id, c.type, r.nouvel_id, c.stand_id, c.raison, c.cree_par, c.cree_le,
                       c.creneau_date, c.creneau_heure_debut, c.creneau_heure_fin
                FROM contrainte_ad_hoc c
                LEFT JOIN creneau_remap r ON r.ancien_id = c.creneau_id
                WHERE c.edition_id = ?""")) {
            ps.setString(sourceId);
            ps.executeUpdate();
        }
        try (BoundStatement ps = BoundStatement.prepare(connection, """
                INSERT INTO dup_contrainte_animateur (contrainte_id, animateur_id, position)
                SELECT contrainte_id, animateur_id, position
                FROM contrainte_animateur
                WHERE edition_id = ?""")) {
            ps.setString(sourceId);
            ps.executeUpdate();
        }
    }

    private void writeContraintesAdHoc(Connection connection, String cibleId) throws SQLException {
        try (BoundStatement ps = BoundStatement.prepare(connection, """
                INSERT INTO contrainte_ad_hoc (edition_id, id, type, creneau_id, stand_id, raison, cree_par, cree_le,
                creneau_date, creneau_heure_debut, creneau_heure_fin)
                SELECT ?, id, type, creneau_id, stand_id, raison, cree_par, cree_le,
                       creneau_date, creneau_heure_debut, creneau_heure_fin
                FROM dup_contrainte_ad_hoc""")) {
            ps.setString(cibleId);
            ps.executeUpdate();
        }
        try (BoundStatement ps = BoundStatement.prepare(connection, """
                INSERT INTO contrainte_animateur (edition_id, contrainte_id, animateur_id, position)
                SELECT ?, contrainte_id, animateur_id, position FROM dup_contrainte_animateur""")) {
            ps.setString(cibleId);
            ps.executeUpdate();
        }
    }
}
