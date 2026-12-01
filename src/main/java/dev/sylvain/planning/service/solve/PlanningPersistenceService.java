package dev.sylvain.planning.service.solve;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.ContrainteAdHoc;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.FenetreRepas;
import dev.sylvain.planning.domain.NiveauCompetence;
import dev.sylvain.planning.domain.ParametresLegaux;
import dev.sylvain.planning.domain.PlageStand;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.service.JdbcEditionScope;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import dev.sylvain.planning.service.referentiel.RefusedWhileFrozen;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import javax.sql.DataSource;

/**
 * Persists a solved {@link PlanningEvenement} into PostgreSQL using plain JDBC
 * (the project only ships {@code quarkus-jdbc-postgresql}, no ORM). Reference
 * rows (stands, timeslots, animators) are up-serted first so the
 * {@code poste_affectation} foreign keys are satisfied, then the assignment
 * rows are fully rewritten to mirror the latest solution.
 *
 * <p>Everything written here belongs to the current {@code edition} (see
 * {@link EditionContext}): each edition keeps its own persisted planning and its
 * own freshness, so browsing 2025's calendars never shows 2026's solve.</p>
 */
@ApplicationScoped
public class PlanningPersistenceService {

    /**
     * Seats one animateur. Not prepareScoped: the SET clause claims
     * placeholder 1, so the edition_id predicate is bound explicitly.
     */
    private static final String SET_ANIMATEUR_SQL =
            "UPDATE poste_affectation SET animateur_id = ? WHERE edition_id = ? AND id = ?";

    private static final String COL_STAND_ID = "stand_id";
    private static final String COL_CRENEAU_ID = "creneau_id";
    private static final String COL_ANIMATEUR_ID = "animateur_id";

    private final DataSource dataSource;

    private final JdbcEditionScope scope;

    private final ReferenceDataService referenceDataService;

    private final SolverJobService solverJobs;

    private final WipeBackupService wipeBackup;

    @Inject
    public PlanningPersistenceService(
            DataSource dataSource,
            JdbcEditionScope scope,
            ReferenceDataService referenceDataService,
            SolverJobService solverJobs,
            WipeBackupService wipeBackup) {
        this.dataSource = dataSource;
        this.scope = scope;
        this.referenceDataService = referenceDataService;
        this.solverJobs = solverJobs;
        this.wipeBackup = wipeBackup;
    }

    /**
     * The guard {@link #reaffecterPoste} holds, asked on its own: by a write
     * over several seats that checks everything before its first
     * {@code UPDATE}, and must not score a gesture a running solve would undo.
     */
    public void refuseIfSolving() {
        solverJobs.refuseIfSolving();
    }

    /** Edition every statement below reads and writes. */
    private String editionId() {
        return scope.editionId();
    }

    /**
     * Writes the whole solution to the database in a single transaction and
     * returns how many assignment rows were stored.
     *
     * <p>A write outside of any solve — a test fixture, a plan put back by
     * hand — so the snapshot the last solve replaced stays recorded, as a
     * restore leaves it: what a solve replaced is only known to the solve.</p>
     */
    public int persist(PlanningEvenement planning) {
        return persist(planning, null, false);
    }

    /**
     * The same write, at the end of a solve that replaces the persisted plan:
     * records which automatique snapshot it replaced, the reference the
     * Changements rendering of the Journée page reads « depuis la dernière
     * résolution » against. {@code null} when the solve replaced nothing —
     * the first of an edition — or when the capture failed: the reference is
     * then honestly missing rather than pointing at an older solve's.
     */
    public int persistAfterSolve(PlanningEvenement planning, Long snapshotBeforeSolveId) {
        return persist(planning, snapshotBeforeSolveId, true);
    }

    private int persist(PlanningEvenement planning, Long snapshotBeforeSolveId, boolean fromSolve) {
        if (planning == null || planning.getPostes() == null) {
            return 0;
        }
        return scope.writeAndReturn("Failed to persist planning solution", connection -> {
            upsertReferenceData(connection, planning);
            int count = rewriteAssignments(connection, planning.getPostes());
            recordResolution(connection, snapshotBeforeSolveId, fromSolve);
            return count;
        });
    }

    /**
     * Empties the <b>current edition</b>: wipes its planning tables (stands,
     * timeslots, animators, assignments and constraints) without loading any
     * scenario. Typologies are kept: they are seeded by the Flyway
     * migrations, not by a scenario. Used by the "Reset BDD" admin action to
     * start an edition from scratch — every other edition is left untouched,
     * which is why this is a scoped {@code DELETE} rather than the
     * {@code TRUNCATE} it used to be. Refused while any family of the
     * referential is frozen: a reset destroys what the freeze protects.
     *
     * <p>Refused while a solve holds this edition's solver, and the stakes are
     * higher here than for a single delete: the landing persist would put back
     * stands, animateurs, timeslots and seats, but neither the locations, the
     * opening hours, the stands' game categories and dated openings nor the
     * ad hoc constraints — leaving the edition half-restored.</p>
     *
     * <p>The edition's scenario is backed up in the same transaction
     * (ADR 0084): no backup, no wipe.</p>
     */
    @RefusedWhileFrozen
    @RefusedWhileSolving
    public void clearDatabase() {
        scope.write("Failed to clear the database", connection -> {
            wipeBackup.backUp(connection, WipeBackupService.Trigger.RESET);
            clearPlanningTables(connection);
        });
    }

    /**
     * Child-first order, so no {@code ON DELETE} cascade has to be relied on.
     * Also what {@link WipeBackupService} reads to tell an empty edition.
     *
     * <p>{@code note_siege} is deliberately absent: a note is keyed by the seat's natural key, so
     * it stays across a reset and finds its seat again when the plan is restored or recomputed,
     * and is shown as an orphan, deletable, until then. It is neither in the scenario file nor
     * in the copy made before the wipe.</p>
     */
    static final List<String> TABLES_A_VIDER = List.of(
            "poste_affectation",
            "demande_echange",
            "planning_resolution",
            "contrainte_animateur",
            "contrainte_ad_hoc",
            "verrouillage_planning",
            "validation_journee",
            "consigne_edition_creneau",
            "consigne_edition_ouverture",
            "consigne_edition_fenetre",
            "consigne_edition",
            "prereglage_consigne_fenetre",
            "prereglage_consigne",
            // What the responsables read: back to the safe default (shifts only) with the stands.
            "reglage_noms_stand",
            "reglage_noms_responsable",
            "stand_typologie",
            "animateur_competence",
            "animateur_jour_indispo",
            "animateur_souhait",
            "stand_indisponibilite",
            "stand_ouverture",
            "creneau_stand_ouvert",
            "stand",
            "creneau",
            "animateur");

    private void clearPlanningTables(Connection connection) throws SQLException {
        for (String table : TABLES_A_VIDER) {
            // Table names come from the literal list above, never from user input.
            try (PreparedStatement ps =
                    scope.prepareScoped(connection, "DELETE FROM " + table + " WHERE edition_id = ?")) {
                ps.executeUpdate();
            }
        }
        // The stands the responsables' rights covered are gone: withdrawn, dated, kept
        // (the same as when the edition itself is deleted). Not edition-partitioned: the right names it.
        try (PreparedStatement ps = scope.prepareScoped(connection, """
                UPDATE habilitation SET retiree_le = now(), retiree_par = 'systeme'
                WHERE edition_id = ? AND role = 'RESPONSABLE_STAND' AND retiree_le IS NULL""")) {
            ps.executeUpdate();
        }
    }

    private void upsertReferenceData(Connection connection, PlanningEvenement planning) throws SQLException {
        List<Stand> stands = new ArrayList<>();
        List<Creneau> creneaux = new ArrayList<>();
        for (PosteAffectation poste : planning.getPostes()) {
            if (poste.getStand() != null) {
                stands.add(poste.getStand());
            }
            if (poste.getCreneau() != null) {
                creneaux.add(poste.getCreneau());
            }
        }

        String upsertStand = """
 INSERT INTO stand (edition_id, id, nom, effectif_min, effectif_max, reserve_majeurs)
 VALUES (?, ?, ?, ?, ?, ?)
 ON CONFLICT (edition_id, id)
 DO UPDATE SET nom = EXCLUDED.nom, effectif_min = EXCLUDED.effectif_min, effectif_max = EXCLUDED.effectif_max,
 reserve_majeurs = EXCLUDED.reserve_majeurs""";
        List<Stand> distinctStands = dedupById(stands, Stand::getId);
        try (PreparedStatement ps = scope.prepareScoped(connection, upsertStand)) {
            for (Stand stand : distinctStands) {
                ps.setString(2, stand.getId());
                ps.setString(3, stand.getNom());
                ps.setInt(4, stand.getEffectifMin());
                ps.setInt(5, stand.getEffectifMax());
                ps.setBoolean(6, stand.isReserveMajeurs());
                ps.addBatch();
            }
            ps.executeBatch();
        }
        Map<String, String> typologieParCode = typologieIdsByCode(connection);
        rewriteStandTypologies(connection, distinctStands, typologieParCode);
        rewriteStandIndisponibilites(connection, distinctStands);
        rewriteStandOuvertures(connection, distinctStands);

        String upsertCreneau = """
 INSERT INTO creneau (edition_id, id, date_creneau, heure_debut, heure_fin)
 VALUES (?, ?, ?, ?, ?)
 ON CONFLICT (id)
 DO UPDATE SET date_creneau = EXCLUDED.date_creneau, heure_debut = EXCLUDED.heure_debut, heure_fin = EXCLUDED.heure_fin
 WHERE creneau.edition_id = EXCLUDED.edition_id""";
        try (PreparedStatement ps = scope.prepareScoped(connection, upsertCreneau)) {
            for (Creneau creneau : dedupById(creneaux, Creneau::getId)) {
                ps.setLong(2, creneau.getId());
                ps.setObject(3, creneau.getDate());
                ps.setObject(4, creneau.getHeureDebut());
                ps.setObject(5, creneau.getHeureFin());
                ps.addBatch();
            }
            // The id is global: a conflict on another edition's timeslot updates
            // nothing (the WHERE above), which must stop the landing, not pass.
            // Exactly 1 per row: a driver answering SUCCESS_NO_INFO (-2) fails loudly too.
            for (int count : ps.executeBatch()) {
                if (count != 1) {
                    throw new IllegalStateException("A timeslot id of the plan belongs to another edition");
                }
            }
        }

        String upsertAnimateur = """
 INSERT INTO animateur (edition_id, id, prenom, nom, date_naissance, manager)
 VALUES (?, ?, ?, ?, ?, ?)
 ON CONFLICT (edition_id, id)
 DO UPDATE SET prenom = EXCLUDED.prenom, nom = EXCLUDED.nom, date_naissance = EXCLUDED.date_naissance,
 manager = EXCLUDED.manager""";
        try (PreparedStatement ps = scope.prepareScoped(connection, upsertAnimateur)) {
            List<Animateur> animateurs = planning.getAnimateurs() != null ? planning.getAnimateurs() : List.of();
            List<Animateur> distinctAnimateurs = dedupById(animateurs, Animateur::getId);
            for (Animateur animateur : distinctAnimateurs) {
                ps.setString(2, animateur.getId());
                ps.setString(3, animateur.getPrenom());
                ps.setString(4, animateur.getNom());
                ps.setObject(5, animateur.getDateNaissance());
                ps.setBoolean(6, animateur.isManager());
                ps.addBatch();
            }
            ps.executeBatch();
            rewriteAnimateurDetails(connection, distinctAnimateurs, typologieParCode);
        }
    }

    /**
     * The edition's typologies by code. A planning built in memory may name
     * a typologie by its code as well as by its id — the rule every write
     * follows (ADR 0050) — and what is stored is always the id; codes and ids
     * never overlap, so an id goes through unchanged.
     */
    private Map<String, String> typologieIdsByCode(Connection connection) throws SQLException {
        Map<String, String> parCode = new java.util.HashMap<>();
        try (PreparedStatement ps = scope.prepareScoped(
                        connection, "SELECT id, code FROM typologie WHERE edition_id = ? AND code IS NOT NULL");
                java.sql.ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                parCode.put(rs.getString("code"), rs.getString("id"));
            }
        }
        return parCode;
    }

    private void rewriteStandTypologies(Connection connection, List<Stand> stands, Map<String, String> parCode)
            throws SQLException {
        try (PreparedStatement delete = scope.prepareScoped(
                        connection, "DELETE FROM stand_typologie WHERE edition_id = ? AND stand_id = ?");
                PreparedStatement insert = scope.prepareScoped(
                        connection, "INSERT INTO stand_typologie (edition_id, stand_id, typologie) VALUES (?, ?, ?)")) {
            for (Stand stand : stands) {
                delete.setString(2, stand.getId());
                delete.addBatch();
                if (stand.getTypologiesProposees() != null) {
                    Set<String> ids = new java.util.LinkedHashSet<>();
                    stand.getTypologiesProposees()
                            .forEach(typologie -> ids.add(parCode.getOrDefault(typologie, typologie)));
                    for (String typologie : ids) {
                        insert.setString(2, stand.getId());
                        insert.setString(3, typologie);
                        insert.addBatch();
                    }
                }
            }
            delete.executeBatch();
            insert.executeBatch();
        }
    }

    private void rewriteStandIndisponibilites(Connection connection, List<Stand> stands) throws SQLException {
        try (PreparedStatement delete = scope.prepareScoped(
                        connection, "DELETE FROM stand_indisponibilite WHERE edition_id = ? AND stand_id = ?");
                PreparedStatement insert = scope.prepareScoped(connection, """
                        INSERT INTO stand_indisponibilite (edition_id, stand_id, date_indisponibilite,
                        heure_debut, heure_fin, motif, depliee, consigne)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?)""")) {
            for (Stand stand : stands) {
                delete.setString(2, stand.getId());
                delete.addBatch();
                if (stand.getIndisponibilites() != null) {
                    for (PlageStand indispo : stand.getIndisponibilites()) {
                        insert.setString(2, stand.getId());
                        insert.setObject(3, indispo.getDate());
                        insert.setObject(4, indispo.getHeureDebut());
                        insert.setObject(5, indispo.getHeureFin());
                        insert.setString(6, indispo.getMotif());
                        insert.setBoolean(7, indispo.isDepliee());
                        insert.setBoolean(8, indispo.isConsigne());
                        insert.addBatch();
                    }
                }
            }
            delete.executeBatch();
            insert.executeBatch();
        }
    }

    private void rewriteStandOuvertures(Connection connection, List<Stand> stands) throws SQLException {
        try (PreparedStatement delete = scope.prepareScoped(
                        connection, "DELETE FROM stand_ouverture WHERE edition_id = ? AND stand_id = ?");
                PreparedStatement insert = scope.prepareScoped(connection, """
                        INSERT INTO stand_ouverture (edition_id, stand_id, date_ouverture,
                        heure_debut, heure_fin, motif, effectif, depliee, consigne)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""")) {
            for (Stand stand : stands) {
                delete.setString(2, stand.getId());
                delete.addBatch();
                if (stand.getOuvertures() != null) {
                    for (PlageStand ouverture : stand.getOuvertures()) {
                        insert.setString(2, stand.getId());
                        insert.setObject(3, ouverture.getDate());
                        insert.setObject(4, ouverture.getHeureDebut());
                        insert.setObject(5, ouverture.getHeureFin());
                        insert.setString(6, ouverture.getMotif());
                        insert.setObject(7, ouverture.getEffectif());
                        insert.setBoolean(8, ouverture.isDepliee());
                        insert.setBoolean(9, ouverture.isConsigne());
                        insert.addBatch();
                    }
                }
            }
            delete.executeBatch();
            insert.executeBatch();
        }
    }

    private void rewriteAnimateurDetails(Connection connection, List<Animateur> animateurs, Map<String, String> parCode)
            throws SQLException {
        try (PreparedStatement deleteComp = scope.prepareScoped(
                        connection, "DELETE FROM animateur_competence WHERE edition_id = ? AND animateur_id = ?");
                PreparedStatement insertComp = scope.prepareScoped(connection, """
                        INSERT INTO animateur_competence (edition_id, animateur_id, typologie, niveau)
                        VALUES (?, ?, ?, ?)""");
                PreparedStatement deleteJour = scope.prepareScoped(
                        connection, "DELETE FROM animateur_jour_indispo WHERE edition_id = ? AND animateur_id = ?");
                PreparedStatement insertJour = scope.prepareScoped(
                        connection,
                        "INSERT INTO animateur_jour_indispo (edition_id, animateur_id, jour) VALUES (?, ?, ?)")) {
            for (Animateur animateur : animateurs) {
                deleteComp.setString(2, animateur.getId());
                deleteComp.addBatch();
                deleteJour.setString(2, animateur.getId());
                deleteJour.addBatch();
                if (animateur.getCompetences() != null) {
                    Map<String, NiveauCompetence> parId = new java.util.LinkedHashMap<>();
                    animateur
                            .getCompetences()
                            .forEach((typologie, niveau) ->
                                    parId.put(parCode.getOrDefault(typologie, typologie), niveau));
                    for (Map.Entry<String, NiveauCompetence> entry : parId.entrySet()) {
                        insertComp.setString(2, animateur.getId());
                        insertComp.setString(3, entry.getKey());
                        insertComp.setString(4, entry.getValue().name());
                        insertComp.addBatch();
                    }
                }
                if (animateur.getJoursIndisponibles() != null) {
                    for (LocalDate jour : animateur.getJoursIndisponibles()) {
                        insertJour.setString(2, animateur.getId());
                        insertJour.setObject(3, jour);
                        insertJour.addBatch();
                    }
                }
            }
            deleteComp.executeBatch();
            deleteJour.executeBatch();
            insertComp.executeBatch();
            insertJour.executeBatch();
        }
    }

    private int rewriteAssignments(Connection connection, List<PosteAffectation> postes) throws SQLException {
        try (PreparedStatement ps =
                scope.prepareScoped(connection, "DELETE FROM poste_affectation WHERE edition_id = ?")) {
            ps.executeUpdate();
        }

        String insert = """
 INSERT INTO poste_affectation (edition_id, id, stand_id, creneau_id, animateur_id,
 heure_debut_effective, heure_fin_effective, suite_de)
 VALUES (?, ?, ?, ?, ?, ?, ?, ?)""";
        int count = 0;
        try (PreparedStatement ps = scope.prepareScoped(connection, insert)) {
            for (PosteAffectation poste : postes) {
                if (poste.getStand() == null || poste.getCreneau() == null) {
                    continue;
                }
                ps.setString(2, poste.getId());
                ps.setString(3, poste.getStand().getId());
                ps.setLong(4, poste.getCreneau().getId());
                ps.setString(
                        5, poste.getAnimateur() != null ? poste.getAnimateur().getId() : null);
                ps.setObject(6, poste.getHeureDebutEffective());
                ps.setObject(7, poste.getHeureFinEffective());
                ps.setString(8, poste.getSuiteDe());
                ps.addBatch();
                count++;
            }
            ps.executeBatch();
        }
        return count;
    }

    /**
     * Applies an accepted demande d'échange (issue #165) to the persisted
     * planning: the demandeur's seat on (créneau, stand) goes to the target,
     * and — échange croisé — the target's own seat on the same créneau goes to
     * the demandeur. Surgical {@code UPDATE}s in one transaction, so the rest
     * of the plan (and the seat ids) stay exactly as persisted. An animateur
     * holds at most one seat per stand × créneau (hard overlap constraint), so
     * matching on {@code animateur_id} designates a single row.
     *
     * <p>Refused while a solve holds the edition, like every seat write: the
     * landing rewrites {@code poste_affectation} wholesale from the plan the
     * solve started on, and the swap would vanish from under its locks. See
     * {@link SolverJobService#refuseIfSolving}.</p>
     *
     * @param standCibleId {@code null} for a simple takeover (the target was
     *                     free on the créneau)
     */
    @RefusedWhileSolving
    public void applyEchange(
            long creneauId, String standDemandeurId, String demandeurId, String cibleId, String standCibleId) {
        scope.writeAndReturn("Failed to apply the échange to the persisted planning", connection -> {
            int updated = reaffecterSiege(connection, creneauId, standDemandeurId, demandeurId, cibleId);
            if (updated == 0) {
                throw new SQLException("Aucun siège de " + demandeurId + " sur ce créneau et ce stand");
            }
            if (standCibleId != null) {
                int updatedCible = reaffecterSiege(connection, creneauId, standCibleId, cibleId, demandeurId);
                if (updatedCible == 0) {
                    throw new SQLException("Aucun siège de " + cibleId + " sur ce créneau et ce stand");
                }
            }
            return updated;
        });
    }

    /**
     * Directed variant of {@link #applyEchange}: the two reassigned seats
     * sit on two different créneaux — the demandeur's goes to the target, the
     * target's goes to the demandeur. Same one-transaction surgical updates.
     */
    @RefusedWhileSolving
    public void applyDirectedEchange(
            long creneauId,
            String standDemandeurId,
            String demandeurId,
            String cibleId,
            long creneauCibleId,
            String standCibleId) {
        scope.writeAndReturn("Failed to apply the échange dirigé to the persisted planning", connection -> {
            int updated = reaffecterSiege(connection, creneauId, standDemandeurId, demandeurId, cibleId);
            if (updated == 0) {
                throw new SQLException("Aucun siège de " + demandeurId + " sur ce créneau et ce stand");
            }
            int updatedCible = reaffecterSiege(connection, creneauCibleId, standCibleId, cibleId, demandeurId);
            if (updatedCible == 0) {
                throw new SQLException("Aucun siège de " + cibleId + " sur ce créneau et ce stand");
            }
            return updated;
        });
    }

    /**
     * Hands one persisted seat to another animateur (issue #71), leaving every
     * other row exactly as it was — the surgical counterpart of
     * {@link #persist}, which rewrites the whole plan.
     *
     * <p>Keyed by the seat's own id rather than by its current occupant, unlike
     * {@link #applyEchange}: a repair suggestion routinely targets an
     * <em>empty</em> seat (a poste the last solve left unstaffed is precisely
     * what needs repairing), and there is no occupant to match on there.</p>
     *
     * <p>Refused while a solve holds the edition: its landing deletes and
     * reinserts every seat from the plan it started on, so the reassignment
     * would be undone without a word — the repair assistant, the Jour J screen
     * and {@code modifier_affectation} alike. See
     * {@link SolverJobService#refuseIfSolving}.</p>
     *
     * @param animateurId {@code null} empties the seat
     * @return true when a seat was actually reassigned, false when this edition
     *         holds no such seat
     */
    @RefusedWhileSolving
    public boolean reaffecterPoste(String posteId, String animateurId) {
        return scope.writeAndReturn("Failed to reassign the poste", connection -> {
                    // Not prepareScoped: the SET clause claims placeholder 1, so the
                    // edition_id predicate is bound explicitly here.
                    try (PreparedStatement ps = connection.prepareStatement(SET_ANIMATEUR_SQL)) {
                        ps.setString(1, animateurId);
                        ps.setString(2, editionId());
                        ps.setString(3, posteId);
                        return ps.executeUpdate();
                    }
                })
                > 0;
    }

    /**
     * The same write, landing only if the seat still holds
     * {@code expectedHolderId} — {@code null} meaning nobody — when the
     * {@code UPDATE} runs. A screen shows a plan read earlier, and a check
     * made on that read is not one made on the row: between the two, an
     * échange, a jour-J repair or another tab can seat somebody, and the
     * write would silently unseat them. The predicate is the precondition.
     *
     * @param animateurId      {@code null} empties the seat
     * @param expectedHolderId who must hold the seat for the write to land;
     *                         {@code null} for an empty seat
     * @return false when the seat holds somebody else, or this edition holds
     *         no such seat: nothing was written
     */
    @RefusedWhileSolving
    public boolean reassignSeatIfHeldBy(String posteId, String animateurId, String expectedHolderId) {
        return scope.writeAndReturn("Failed to reassign the poste", connection -> {
                    // Not prepareScoped: the SET clause claims placeholder 1. IS NOT
                    // DISTINCT FROM lets a null expected holder mean « still empty ».
                    try (PreparedStatement ps = connection.prepareStatement("""
                            UPDATE poste_affectation SET animateur_id = ?
                            WHERE edition_id = ? AND id = ? AND animateur_id IS NOT DISTINCT FROM ?""")) {
                        ps.setString(1, animateurId);
                        ps.setString(2, editionId());
                        ps.setString(3, posteId);
                        ps.setString(4, expectedHolderId);
                        return ps.executeUpdate();
                    }
                })
                > 0;
    }

    /**
     * Several seats changing hands at once, one transaction (issue #308): a
     * movement rewrites two rows, and a swap half done would leave one person
     * in two places. {@code null} empties a seat, like {@link #reaffecterPoste}.
     * Refused while a solve holds the edition, like every seat write.
     */
    @RefusedWhileSolving
    public void reaffecterPostes(Map<String, String> animateurParPoste) {
        scope.write("Failed to move the seats", connection -> {
            // Not prepareScoped: the SET clause claims placeholder 1.
            try (PreparedStatement ps = connection.prepareStatement(SET_ANIMATEUR_SQL)) {
                ps.setString(2, editionId());
                for (Map.Entry<String, String> entree : animateurParPoste.entrySet()) {
                    ps.setString(1, entree.getValue());
                    ps.setString(3, entree.getKey());
                    if (ps.executeUpdate() == 0) {
                        throw new SQLException("Aucun siège " + entree.getKey() + " dans cette édition");
                    }
                }
            }
        });
    }

    /**
     * One seat cut at a minute of the day (ADR 0066): the original keeps its
     * holder up to {@code at}, the continuation — already built, its window
     * and {@code suiteDe} set — covers the rest. {@code expectedEnd} and
     * {@code expectedHolderId} are the seat as the gesture read it before
     * cutting it ({@code null}: the timeslot's own end, nobody): the
     * precondition the shortening holds.
     */
    public record Scission(
            String posteId, LocalTime at, PosteAffectation suite, LocalTime expectedEnd, String expectedHolderId) {}

    /**
     * One empty seat narrowed at a minute of the day (ADR 0066): the row
     * {@code posteId} becomes {@code newId} and starts at {@code at}.
     * {@code expectedStart} is its start as the gesture read it
     * ({@code null}: the timeslot's own); the narrowing holds it, and that the
     * seat still holds nobody.
     */
    public record Narrowing(String posteId, String newId, LocalTime at, LocalTime expectedStart) {}

    /**
     * One held seat under way cut short at a minute, no continuation: a stand
     * closed from then on. The holder keeps the minutes already held.
     * {@code expectedEnd} and {@code expectedHolderId} are the seat as the
     * gesture read it ({@code null}: the timeslot's own end, nobody).
     */
    public record SeatCut(String posteId, LocalTime at, LocalTime expectedEnd, String expectedHolderId) {}

    /** One seat removed from the plan, on the holder the gesture read ({@code null}: nobody). */
    public record SeatRemoval(String posteId, String expectedHolderId) {}

    /**
     * What a stand closed « from now » does to its seats, in the caller's
     * transaction: the seats under way are cut where they stand, the seats
     * ahead — and an empty one under way, whose past part held nobody — leave
     * the plan. Written against what the gesture read, like a split: a seat
     * moved or re-held in between rolls the whole write back with
     * {@code refusal}. Refused while a solve holds the edition.
     */
    @RefusedWhileSolving
    public void closeSeats(
            Connection connection,
            List<SeatCut> cuts,
            List<SeatRemoval> removals,
            Supplier<? extends RuntimeException> refusal)
            throws SQLException {
        // Not prepareScoped: the SET clause claims placeholder 1.
        try (PreparedStatement cut = connection.prepareStatement("""
                        UPDATE poste_affectation SET heure_fin_effective = ?
                        WHERE edition_id = ? AND id = ?
                        AND heure_fin_effective IS NOT DISTINCT FROM ?
                        AND animateur_id IS NOT DISTINCT FROM ?""");
                PreparedStatement remove = connection.prepareStatement("""
                        DELETE FROM poste_affectation
                        WHERE edition_id = ? AND id = ?
                        AND animateur_id IS NOT DISTINCT FROM ?""")) {
            for (SeatCut seat : cuts) {
                cut.setObject(1, seat.at());
                cut.setString(2, editionId());
                cut.setString(3, seat.posteId());
                cut.setObject(4, seat.expectedEnd(), Types.TIME);
                cut.setString(5, seat.expectedHolderId());
                if (cut.executeUpdate() == 0) {
                    throw refusal.get();
                }
            }
            for (SeatRemoval seat : removals) {
                remove.setString(1, editionId());
                remove.setString(2, seat.posteId());
                remove.setString(3, seat.expectedHolderId());
                if (remove.executeUpdate() == 0) {
                    throw refusal.get();
                }
            }
        }
    }

    /**
     * The splits of the seats under way, the narrowings of the empty ones,
     * then the seats changing hands — one transaction: a split whose
     * continuation never got its new holder would
     * leave the rest of the timeslot with nobody, and a holder written onto a
     * continuation that was never inserted would change nothing at all.
     * Refused while a solve holds the edition, like every seat write.
     *
     * <p>Every row is written against what the gesture read, never over it:
     * a seat is shortened only if it still ends and is still held as it was
     * read — two gestures on a stale plan would otherwise both split it and
     * lay two remainders over the same minutes —, a continuation is inserted
     * only if no row has its id, a seat is narrowed only if it still starts as
     * read and holds nobody, and a seat named in
     * {@code expectedHolders} changes hands only if it still holds that
     * person. The first precondition that fails rolls the whole write back
     * and throws what {@code refusal} supplies.</p>
     *
     * @param animateurParPoste the seats to write, continuations included;
     *                          {@code null} empties a seat
     * @param expectedHolders   the seats whose write is conditional, and who
     *                          must hold each ({@code null}: nobody)
     * @param refusal           what a failed precondition throws
     */
    @RefusedWhileSolving
    public void splitAndReassign(
            List<Scission> scissions,
            List<Narrowing> narrowings,
            Map<String, String> animateurParPoste,
            Map<String, String> expectedHolders,
            Supplier<? extends RuntimeException> refusal) {
        scope.write(
                "Failed to split and reassign the seats",
                connection -> splitAndReassign(
                        connection, scissions, narrowings, animateurParPoste, expectedHolders, refusal));
    }

    /**
     * The same write on the caller's transaction, for a gesture that writes
     * something else with it and must land whole or not at all — the
     * absence reported from an espace, claimed in the same transaction.
     */
    @RefusedWhileSolving
    public void splitAndReassign(
            Connection connection,
            List<Scission> scissions,
            List<Narrowing> narrowings,
            Map<String, String> animateurParPoste,
            Map<String, String> expectedHolders,
            Supplier<? extends RuntimeException> refusal)
            throws SQLException {
        applyScissions(connection, scissions, refusal);
        // Not prepareScoped either: the SET clause claims placeholders 1 and 2.
        try (PreparedStatement retrecir = connection.prepareStatement("""
                UPDATE poste_affectation SET id = ?, heure_debut_effective = ?
                WHERE edition_id = ? AND id = ?
                AND heure_debut_effective IS NOT DISTINCT FROM ?
                AND animateur_id IS NULL""")) {
            for (Narrowing narrowing : narrowings) {
                retrecir.setString(1, narrowing.newId());
                retrecir.setObject(2, narrowing.at());
                retrecir.setString(3, editionId());
                retrecir.setString(4, narrowing.posteId());
                retrecir.setObject(5, narrowing.expectedStart(), Types.TIME);
                if (retrecir.executeUpdate() == 0) {
                    throw refusal.get();
                }
            }
        }
        reassign(connection, animateurParPoste, expectedHolders, refusal);
    }

    /** Shortens each split seat and inserts its continuation, refusing when either no longer matches. */
    private void applyScissions(
            Connection connection, List<Scission> scissions, Supplier<? extends RuntimeException> refusal)
            throws SQLException {
        // Not prepareScoped: the SET clause claims placeholder 1. IS NOT
        // DISTINCT FROM lets a null before-image mean « the timeslot's
        // end » and « nobody ».
        try (PreparedStatement raccourcir = connection.prepareStatement("""
                        UPDATE poste_affectation SET heure_fin_effective = ?
                        WHERE edition_id = ? AND id = ?
                        AND heure_fin_effective IS NOT DISTINCT FROM ?
                        AND animateur_id IS NOT DISTINCT FROM ?""");
                PreparedStatement inserer = scope.prepareScoped(connection, """
                        INSERT INTO poste_affectation (edition_id, id, stand_id, creneau_id, animateur_id,
                        heure_debut_effective, heure_fin_effective, suite_de)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                        ON CONFLICT DO NOTHING
                        RETURNING id""")) {
            for (Scission scission : scissions) {
                raccourcir.setObject(1, scission.at());
                raccourcir.setString(2, editionId());
                raccourcir.setString(3, scission.posteId());
                raccourcir.setObject(4, scission.expectedEnd(), Types.TIME);
                raccourcir.setString(5, scission.expectedHolderId());
                if (raccourcir.executeUpdate() == 0) {
                    throw refusal.get();
                }
                PosteAffectation suite = scission.suite();
                inserer.setString(2, suite.getId());
                inserer.setString(3, suite.getStand().getId());
                inserer.setLong(4, suite.getCreneau().getId());
                inserer.setString(
                        5,
                        suite.getAnimateur() == null
                                ? null
                                : suite.getAnimateur().getId());
                inserer.setObject(6, suite.getHeureDebutEffective());
                inserer.setObject(7, suite.getHeureFinEffective());
                inserer.setString(8, suite.getSuiteDe());
                try (ResultSet inseree = inserer.executeQuery()) {
                    if (!inseree.next()) {
                        throw refusal.get();
                    }
                }
            }
        }
    }

    /** Seats each animateur, on the expected before-image when there is one. */
    private void reassign(
            Connection connection,
            Map<String, String> animateurParPoste,
            Map<String, String> expectedHolders,
            Supplier<? extends RuntimeException> refusal)
            throws SQLException {
        try (PreparedStatement libre = connection.prepareStatement(SET_ANIMATEUR_SQL);
                PreparedStatement conditionnel = connection.prepareStatement("""
                        UPDATE poste_affectation SET animateur_id = ?
                        WHERE edition_id = ? AND id = ? AND animateur_id IS NOT DISTINCT FROM ?""")) {
            libre.setString(2, editionId());
            conditionnel.setString(2, editionId());
            for (Map.Entry<String, String> entree : animateurParPoste.entrySet()) {
                PreparedStatement ps = expectedHolders.containsKey(entree.getKey()) ? conditionnel : libre;
                ps.setString(1, entree.getValue());
                ps.setString(3, entree.getKey());
                if (ps == conditionnel) {
                    ps.setString(4, expectedHolders.get(entree.getKey()));
                }
                if (ps.executeUpdate() == 0) {
                    if (ps == conditionnel) {
                        throw refusal.get();
                    }
                    throw new SQLException("Aucun siège " + entree.getKey() + " dans cette édition");
                }
            }
        }
    }

    /**
     * The persisted seats of every stand × créneau holding a split or a
     * narrowed seat (ADR 0066), by {@link #standCreneauKey}: what a rebuild
     * of the problem replays over the seats it generates. Empty — the
     * ordinary case — when nothing was ever split.
     */
    public Map<String, List<Siege>> loadSplitCells() {
        List<Siege> sieges = readSieges();
        Set<String> scindees = sieges.stream()
                .filter(siege -> siege.suiteDe() != null || SeatSplit.isNarrowed(siege))
                .map(siege -> standCreneauKey(siege.standId(), siege.creneauId()))
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Map<String, List<Siege>> parCellule = new LinkedHashMap<>();
        if (scindees.isEmpty()) {
            return parCellule;
        }
        for (Siege siege : sieges) {
            String key = standCreneauKey(siege.standId(), siege.creneauId());
            if (scindees.contains(key)) {
                parCellule.computeIfAbsent(key, unused -> new ArrayList<>()).add(siege);
            }
        }
        return parCellule;
    }

    private int reaffecterSiege(
            Connection connection, long creneauId, String standId, String occupantActuelId, String nouvelOccupantId)
            throws SQLException {
        // Not prepareScoped: the SET clause claims placeholder 1, so the
        // edition_id predicate is bound explicitly here.
        try (PreparedStatement ps = connection.prepareStatement("""
                UPDATE poste_affectation
                SET animateur_id = ?
                WHERE edition_id = ? AND creneau_id = ? AND stand_id = ? AND animateur_id = ?""")) {
            ps.setString(1, nouvelOccupantId);
            ps.setString(2, editionId());
            ps.setLong(3, creneauId);
            ps.setString(4, standId);
            ps.setString(5, occupantActuelId);
            return ps.executeUpdate();
        }
    }

    /**
     * Stamps when this edition's plan was last solved and persisted. A solve
     * also records the snapshot it replaced — {@code null} included, which
     * means « nothing to compare » — while any other write leaves the last
     * solve's untouched.
     *
     * <p>A solve also clears the dosage the previous one left: the pipeline
     * stamps the new one right after, best effort, and a stamp that failed must
     * leave the plan's dosage unknown rather than the previous solve's
     * ({@link PlanDosageRepository}).</p>
     */
    private void recordResolution(Connection connection, Long snapshotBeforeSolveId, boolean fromSolve)
            throws SQLException {
        // One statement for both writes: the snapshot column moves only when
        // a solve says so, and a first write outside a solve leaves it empty.
        String sql = """
 INSERT INTO planning_resolution (edition_id, resolu_le, snapshot_avant_solve_id)
 VALUES (?, ?, ?)
 ON CONFLICT (edition_id)
 DO UPDATE SET resolu_le = EXCLUDED.resolu_le,
 snapshot_avant_solve_id = CASE WHEN ? THEN EXCLUDED.snapshot_avant_solve_id
 ELSE planning_resolution.snapshot_avant_solve_id END,
 dosage = CASE WHEN ? THEN NULL ELSE planning_resolution.dosage END""";
        try (PreparedStatement ps = scope.prepareScoped(connection, sql)) {
            ps.setTimestamp(2, Timestamp.from(Instant.now()));
            ps.setObject(3, fromSolve ? snapshotBeforeSolveId : null, Types.BIGINT);
            ps.setBoolean(4, fromSolve);
            ps.setBoolean(5, fromSolve);
            ps.executeUpdate();
        }
    }

    /**
     * When this edition's plan was last written by a solve or a restore, and
     * which automatique snapshot the last <b>solve</b> replaced. {@code null}
     * when nothing has been solved yet.
     */
    public PlanningResolution loadResolution() {
        String sql = "SELECT resolu_le, snapshot_avant_solve_id FROM planning_resolution WHERE edition_id = ?";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement ps = scope.prepareScoped(connection, sql);
                ResultSet rs = ps.executeQuery()) {
            if (!rs.next()) {
                return null;
            }
            Timestamp resoluLe = rs.getTimestamp("resolu_le");
            long snapshotId = rs.getLong("snapshot_avant_solve_id");
            return new PlanningResolution(
                    resoluLe != null ? resoluLe.toInstant() : null, rs.wasNull() ? null : snapshotId);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load planning resolution", e);
        }
    }

    /**
     * @param resoluLe             when the plan was last written by a solve or a restore
     * @param snapshotBeforeSolveId the automatique snapshot the last solve
     *                             replaced — {@code null} when it replaced
     *                             nothing. A restore leaves it as it is; the
     *                             snapshot itself may have been deleted since
     */
    public record PlanningResolution(Instant resoluLe, Long snapshotBeforeSolveId) {}

    /** A digest of who holds which seat and for which hours: moves when any seat is touched. */
    public String getPlanFingerprint() {
        String sql = """
                SELECT md5(coalesce(string_agg(id || '|' || coalesce(animateur_id, '') || '|'
                       || coalesce(heure_debut_effective::text, '') || '|'
                       || coalesce(heure_fin_effective::text, ''), ',' ORDER BY id), ''))
                FROM poste_affectation WHERE edition_id = ?""";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement ps = scope.prepareScoped(connection, sql);
                ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getString(1) : null;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to fingerprint the persisted plan", e);
        }
    }

    /**
     * Number of assignment rows currently stored, used to confirm persistence.
     */
    public int countPersistedAssignments() {
        String sql = "SELECT COUNT(*) FROM poste_affectation WHERE edition_id = ?";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement ps = scope.prepareScoped(connection, sql);
                ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getInt(1) : 0;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to count persisted assignments", e);
        }
    }

    /**
     * The animateurs of the last persisted solve, grouped by stand × créneau
     * (see {@link #standCreneauKey}) and ordered by poste id. Empty seats are
     * skipped: a lock never freezes a hole.
     *
     * <p>Deliberately keyed on stand × créneau rather than on the poste id:
     * {@code ProblemBuilder.buildPostes} renumbers its seats
     * ({@code poste-000000}, {@code poste-000001}, …) on every build, so adding
     * a single stand shifts every subsequent id. Seats of the same stand and
     * créneau are interchangeable anyway, so re-seeding them positionally
     * restores the same plan without depending on ids surviving a
     * reference-data change.</p>
     *
     * <p><b>« Interchangeable » holds only as far as the order does.</b> A
     * partially closed stand gives the seats of one timeslot different
     * effective windows, so the rank inside a group decides the hours somebody
     * comes back on — which is why the build zero-pads the counter in the id
     * ({@code ProblemBuilder.seatId}): this {@code ORDER BY id} on a
     * {@code VARCHAR} then returns the seats in the order they were built.</p>
     */
    public Map<String, List<String>> loadAnimateursByStandCreneau() {
        Map<String, List<String>> parStandCreneau = new LinkedHashMap<>();
        String sql = """
 SELECT stand_id, creneau_id, animateur_id
 FROM poste_affectation
 WHERE edition_id = ? AND animateur_id IS NOT NULL
 ORDER BY id""";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement ps = scope.prepareScoped(connection, sql);
                ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                parStandCreneau
                        .computeIfAbsent(
                                standCreneauKey(rs.getString(COL_STAND_ID), rs.getLong(COL_CRENEAU_ID)),
                                key -> new ArrayList<>())
                        .add(rs.getString(COL_ANIMATEUR_ID));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load persisted assignments", e);
        }
        return parStandCreneau;
    }

    /**
     * The plan in place as a solve's before-image: who holds each cell, as
     * {@link #loadAnimateursByStandCreneau()} reads it, and the date of each
     * — what dates a cell the next solve no longer generates (an opening
     * withdrawn, a stand closed by a consigne) once the solved plan has
     * nothing left to read it from. One statement, so the two halves describe
     * the same plan.
     */
    public HeldCells loadHeldCells() {
        Map<String, List<String>> holders = new LinkedHashMap<>();
        Map<String, LocalDate> dates = new LinkedHashMap<>();
        String sql = """
 SELECT pa.stand_id, pa.creneau_id, pa.animateur_id, c.date_creneau
 FROM poste_affectation pa
 JOIN creneau c ON c.edition_id = pa.edition_id AND c.id = pa.creneau_id
 WHERE pa.edition_id = ? AND pa.animateur_id IS NOT NULL
 ORDER BY pa.id""";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement ps = scope.prepareScoped(connection, sql);
                ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                String key = standCreneauKey(rs.getString(COL_STAND_ID), rs.getLong(COL_CRENEAU_ID));
                holders.computeIfAbsent(key, k -> new ArrayList<>()).add(rs.getString(COL_ANIMATEUR_ID));
                LocalDate date = rs.getObject("date_creneau", LocalDate.class);
                if (date != null) {
                    dates.put(key, date);
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load the persisted assignments with their dates", e);
        }
        return new HeldCells(holders, dates);
    }

    /** Who holds each cell of the plan in place, and the date of each, by {@link #standCreneauKey}. */
    public record HeldCells(Map<String, List<String>> holders, Map<String, LocalDate> dates) {}

    /**
     * The animateurs the persisted plan employs on each day, by the date of the
     * timeslot — the day the rule on days in a row counts a seat on. What
     * {@code FeasibilityAnalyzer} weighs a plan in place's rest days with.
     */
    public Map<LocalDate, Set<String>> loadEmployedByDay() {
        Map<LocalDate, Set<String>> parJour = new LinkedHashMap<>();
        String sql = """
 SELECT DISTINCT c.date_creneau, pa.animateur_id
 FROM poste_affectation pa
 JOIN creneau c ON c.edition_id = pa.edition_id AND c.id = pa.creneau_id
 WHERE pa.edition_id = ? AND pa.animateur_id IS NOT NULL""";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement ps = scope.prepareScoped(connection, sql);
                ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                LocalDate date = rs.getObject("date_creneau", LocalDate.class);
                if (date != null) {
                    parJour.computeIfAbsent(date, d -> new LinkedHashSet<>()).add(rs.getString(COL_ANIMATEUR_ID));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load the animateurs employed per day", e);
        }
        return parJour;
    }

    /** Grouping key of {@link #loadAnimateursByStandCreneau()}. */
    public static String standCreneauKey(String standId, long creneauId) {
        return standId + "#" + creneauId;
    }

    /**
     * Rebuilds the last persisted solution from the database. Read-only view
     * used by the calendars and the exports: it never triggers a solve, so
     * simply browsing the app cannot start a solver run. Returns an empty
     * planning (no postes) when nothing has been solved yet.
     */
    public PlanningEvenement loadPersistedPlanning() {
        return assemblerPlanning(readSieges());
    }

    /**
     * One seat, referential ids only — what both the {@code poste_affectation}
     * table and a snapshot's denormalised content carry — plus, optionally, the
     * vacation it stood for.
     *
     * @param vacation the créneau's own day and window, copied when the seat was
     *                 written down. {@code null} for a seat read from
     *                 {@code poste_affectation}, whose créneau is guaranteed by
     *                 a foreign key; set for a seat read from a snapshot, which
     *                 outlives the créneaux it names (issue #576)
     */
    public record Siege(
            String posteId,
            String standId,
            long creneauId,
            String animateurId,
            LocalTime heureDebutEffective,
            LocalTime heureFinEffective,
            VacationSnapshot vacation,
            String suiteDe) {

        /** A seat of a snapshot, which no split names (see {@code suiteDe} on the full form). */
        public Siege(
                String posteId,
                String standId,
                long creneauId,
                String animateurId,
                LocalTime heureDebutEffective,
                LocalTime heureFinEffective,
                VacationSnapshot vacation) {
            this(posteId, standId, creneauId, animateurId, heureDebutEffective, heureFinEffective, vacation, null);
        }

        /** A seat that has nothing but ids to say, and a référentiel to say it against. */
        public Siege(
                String posteId,
                String standId,
                long creneauId,
                String animateurId,
                LocalTime heureDebutEffective,
                LocalTime heureFinEffective) {
            this(posteId, standId, creneauId, animateurId, heureDebutEffective, heureFinEffective, null, null);
        }
    }

    /**
     * The day and window of a créneau, frozen at the moment a seat was written
     * down. What lets a published seat still be named after its créneau was
     * deleted, instead of vanishing without a word (issue #576).
     */
    public record VacationSnapshot(LocalDate date, LocalTime heureDebut, LocalTime heureFin) {}

    /**
     * Resolves seats against today's referential and returns a planning ready
     * to read. Shared by the persisted plan and by the published one
     * (issue #245), which lives in a snapshot rather than in
     * {@code poste_affectation} but resolves exactly the same way.
     *
     * <p>A seat naming a stand that no longer exists is dropped: there is
     * nothing left to display it against. A seat naming a <b>deleted
     * créneau</b> used to be dropped for the same reason, and that is the hole
     * issue #576 closes: it took the seat out of the published plan at the very
     * moment it left the working one, so the comparison saw no écart and
     * nobody was told their vacation had been cancelled. A seat carrying its
     * own {@link VacationSnapshot} is therefore kept, standing on a créneau
     * rebuilt from what the snapshot itself says — the published plan stops
     * depending on a grid that has moved on. A seat without one (every seat of
     * the working plan, every seat of a snapshot taken before #576) resolves as
     * before, and is dropped when its créneau is gone.</p>
     */
    public PlanningEvenement assemblerPlanning(List<Siege> sieges) {
        return getAssembler().assemble(sieges);
    }

    /**
     * The referential read <b>once</b>, for a caller that assembles several
     * seat lists against it — every publication a report compares, say —
     * rather than paying {@link #assemblerPlanning}'s whole read per list.
     * Each {@link PlanAssembler#assemble} resolves exactly as that method
     * does; the plans it returns share the referential's instances, and the
     * timeslots rebuilt for deleted ones are shared across them too, one per
     * id, numbered over one grid — the referential's and every one rebuilt so
     * far.
     */
    public PlanAssembler getAssembler() {
        List<Animateur> animateurs = referenceDataService.listAnimateurs();
        List<Creneau> creneaux = referenceDataService.listCreneaux();
        List<Stand> stands = referenceDataService.listStands();
        // Every group's créneaux, not just the active one's: this view shows what
        // is persisted, so the horaires have to be resolved against the same
        // days it displays.
        referenceDataService.resolveHoraires(stands, creneaux);
        return new PlanAssembler(
                animateurs,
                creneaux,
                stands,
                referenceDataService.snapshotContraintes(),
                referenceDataService.getParametresLegaux(),
                referenceDataService.fenetresRepas());
    }

    /** Seat lists resolved against one read of the referential — see {@link #getAssembler()}. */
    public static final class PlanAssembler {

        private final List<Animateur> animateurs;

        private final Map<String, Animateur> animateursById;

        private final List<Creneau> creneaux;

        private final Map<String, Stand> standsById;

        private final Map<Long, Creneau> creneauxById;

        private final List<ContrainteAdHoc> contraintes;

        private final ParametresLegaux parametres;

        private final List<FenetreRepas> fenetresRepas;

        /**
         * Créneaux the référentiel no longer holds, rebuilt from the seats that
         * name them — one instance per id, so two seats of the same deleted
         * vacation stand on the same créneau, as they did when it existed.
         */
        private final Map<Long, Creneau> disparus = new LinkedHashMap<>();

        private PlanAssembler(
                List<Animateur> animateurs,
                List<Creneau> creneaux,
                List<Stand> stands,
                List<ContrainteAdHoc> contraintes,
                ParametresLegaux parametres,
                List<FenetreRepas> fenetresRepas) {
            this.animateurs = animateurs;
            this.animateursById = indexById(animateurs, Animateur::getId);
            this.creneaux = creneaux;
            this.standsById = indexById(stands, Stand::getId);
            this.creneauxById = indexById(creneaux, Creneau::getId);
            this.contraintes = contraintes;
            this.parametres = parametres;
            this.fenetresRepas = fenetresRepas;
        }

        /** One seat list, resolved — see {@link PlanningPersistenceService#assemblerPlanning}. */
        public PlanningEvenement assemble(List<Siege> sieges) {
            int disparusAvant = disparus.size();
            List<PosteAffectation> postes = new ArrayList<>();
            for (Siege siege : sieges) {
                Stand stand = standsById.get(siege.standId());
                Creneau creneau = creneauxById.get(siege.creneauId());
                if (creneau == null && siege.vacation() != null) {
                    creneau = disparus.computeIfAbsent(siege.creneauId(), unused -> creneauDisparu(siege));
                }
                if (stand == null || creneau == null) {
                    continue;
                }
                PosteAffectation poste = new PosteAffectation(siege.posteId(), stand, creneau);
                if (siege.animateurId() != null) {
                    poste.setAnimateur(animateursById.get(siege.animateurId()));
                }
                poste.setHeureDebutEffective(siege.heureDebutEffective());
                poste.setHeureFinEffective(siege.heureFinEffective());
                poste.setSuiteDe(siege.suiteDe());
                postes.add(poste);
            }

            // The day numbers of a grid are computed over the whole grid, from its
            // earliest date (Creneau.assignerJours, run by the référentiel read
            // above). A rebuilt créneau joins that grid, so the numbering is run
            // again over both: left at its default, it would read as the eve of
            // day 1 for the night-rest rule, and two rebuilt créneaux on different
            // dates would count as one day wherever a read-out groups by jour.
            if (disparus.size() > disparusAvant) {
                List<Creneau> grille = new ArrayList<>(creneaux);
                grille.addAll(disparus.values());
                Creneau.assignerJours(grille);
            }

            LocalDate dateDebut = postes.stream()
                    .map(poste -> poste.getCreneau().getDate())
                    .filter(Objects::nonNull)
                    .min(LocalDate::compareTo)
                    .orElse(null);
            PlanningEvenement evenement = new PlanningEvenement(dateDebut, animateurs, postes, contraintes);
            // The plan carries the legal parameters it was made under, so every
            // read-out downstream (breaks, exports, the animateur's espace) reads
            // the organiser's declarations from the plan itself.
            evenement.setParametresLegaux(List.of(parametres));
            // And the meal windows those parameters declare. They used to be left
            // unset here: every reader that takes them from the plan — the
            // animateur's PDF, their timeline, the espace — then saw a plan with no
            // meal window at all, so `PauseAnalyzer` owed no coupure repas and none
            // was ever drawn. The screens that pass the windows in themselves (the
            // Pauses screen, the Intendance one) were right all along, which is
            // exactly why the hole was invisible.
            evenement.setFenetresRepas(fenetresRepas);
            return evenement;
        }

        /**
         * The créneau a seat stood on, rebuilt from the seat itself when the
         * référentiel no longer holds it.
         *
         * <p>{@code jour} is left at 0 here and assigned by the caller, over the
         * whole grid at once: the number means nothing on its own.</p>
         */
        private static Creneau creneauDisparu(Siege siege) {
            VacationSnapshot vacation = siege.vacation();
            return new Creneau(siege.creneauId(), 0, vacation.date(), vacation.heureDebut(), vacation.heureFin());
        }

        private static <T, K> Map<K, T> indexById(List<T> items, Function<T, K> idFn) {
            Map<K, T> byId = new HashMap<>();
            for (T item : items) {
                K id = idFn.apply(item);
                if (id != null) {
                    byId.put(id, item);
                }
            }
            return byId;
        }
    }

    private List<Siege> readSieges() {
        List<Siege> sieges = new ArrayList<>();
        String sql = """
 SELECT id, stand_id, creneau_id, animateur_id, heure_debut_effective, heure_fin_effective, suite_de
 FROM poste_affectation
 WHERE edition_id = ?
 ORDER BY id""";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement ps = scope.prepareScoped(connection, sql);
                ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                sieges.add(new Siege(
                        rs.getString("id"),
                        rs.getString(COL_STAND_ID),
                        rs.getLong(COL_CRENEAU_ID),
                        rs.getString(COL_ANIMATEUR_ID),
                        rs.getObject("heure_debut_effective", LocalTime.class),
                        rs.getObject("heure_fin_effective", LocalTime.class),
                        null,
                        rs.getString("suite_de")));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load persisted planning", e);
        }
        return sieges;
    }

    private <T, K> List<T> dedupById(List<T> items, Function<T, K> idFn) {
        List<T> result = new ArrayList<>();
        Set<K> seen = new HashSet<>();
        for (T item : items) {
            K id = idFn.apply(item);
            if (id != null && seen.add(id)) {
                result.add(item);
            }
        }
        return result;
    }
}
