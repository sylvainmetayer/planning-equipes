package dev.sylvain.planning.service.consigne;

import dev.sylvain.planning.domain.ConsigneEdition;
import dev.sylvain.planning.domain.ModeHoraire;
import dev.sylvain.planning.domain.PlageStand;
import dev.sylvain.planning.domain.PrereglageConsigne;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.ConcurrentModificationGuard;
import dev.sylvain.planning.service.JdbcEditionScope;
import dev.sylvain.planning.service.WriteStamp;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** The consignes of an edition, one per date, and the presets they are made from — partitioned by edition. */
@ApplicationScoped
public class ConsigneRepository {

    private static final String COL_DATE_JOUR = "date_jour";
    private static final String COL_HEURE_DEBUT = "heure_debut";
    private static final String COL_HEURE_FIN = "heure_fin";

    private final JdbcEditionScope scope;

    @Inject
    public ConsigneRepository(JdbcEditionScope scope) {
        this.scope = scope;
    }

    /* ------------------------------ consignes ------------------------------ */

    /** Every consigne of the current edition, by date. */
    public List<ConsigneEdition> list() {
        return scope.read("Failed to list the edition's consignes", connection -> {
            Map<LocalDate, ConsigneEdition> consignesByDate = new LinkedHashMap<>();
            try (PreparedStatement ps = scope.prepareScoped(connection, """
                    SELECT date_jour, fermeture_debut, fermeture_fin, motif, prereglage_nom, cree_le, modifie_le,
                           repas_midi_debut, repas_midi_fin, repas_soir_debut, repas_soir_fin,
                           repas_coupure_minutes, repas_justification
                    FROM consigne_edition WHERE edition_id = ? ORDER BY date_jour""")) {
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        LocalDate date = rs.getObject(COL_DATE_JOUR, LocalDate.class);
                        consignesByDate.put(
                                date,
                                new ConsigneEdition(
                                        date,
                                        rs.getObject("fermeture_debut", LocalTime.class),
                                        rs.getObject("fermeture_fin", LocalTime.class),
                                        rs.getString("motif"),
                                        rs.getString("prereglage_nom"),
                                        List.of(),
                                        List.of(),
                                        List.of(),
                                        instant(rs.getTimestamp("cree_le")),
                                        instant(rs.getTimestamp("modifie_le")),
                                        readRepas(rs)));
                    }
                }
            }
            if (consignesByDate.isEmpty()) {
                return List.of();
            }
            Map<LocalDate, List<ConsigneEdition.Fenetre>> fenetres = new LinkedHashMap<>();
            try (PreparedStatement ps = scope.prepareScoped(connection, """
                    SELECT date_jour, heure_debut, heure_fin FROM consigne_edition_fenetre
                    WHERE edition_id = ? ORDER BY date_jour, position""")) {
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        fenetres.computeIfAbsent(rs.getObject(COL_DATE_JOUR, LocalDate.class), d -> new ArrayList<>())
                                .add(new ConsigneEdition.Fenetre(
                                        rs.getObject(COL_HEURE_DEBUT, LocalTime.class),
                                        rs.getObject(COL_HEURE_FIN, LocalTime.class)));
                    }
                }
            }
            Map<LocalDate, List<ConsigneEdition.Ouverture>> ouvertures = new LinkedHashMap<>();
            try (PreparedStatement ps = scope.prepareScoped(connection, """
                    SELECT date_jour, stand_id, heure_debut, heure_fin, effectif FROM consigne_edition_ouverture
                    WHERE edition_id = ? ORDER BY date_jour, stand_id, position""")) {
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        // wasNull reads the last column fetched: asked right after
                        // the headcount, before the other columns of the row.
                        int effectif = rs.getInt("effectif");
                        Integer effectifOuNull = rs.wasNull() ? null : effectif;
                        ouvertures
                                .computeIfAbsent(rs.getObject(COL_DATE_JOUR, LocalDate.class), d -> new ArrayList<>())
                                .add(new ConsigneEdition.Ouverture(
                                        rs.getString("stand_id"),
                                        rs.getObject(COL_HEURE_DEBUT, LocalTime.class),
                                        rs.getObject(COL_HEURE_FIN, LocalTime.class),
                                        effectifOuNull));
                    }
                }
            }
            Map<LocalDate, List<Long>> creneaux = new LinkedHashMap<>();
            try (PreparedStatement ps = scope.prepareScoped(connection, """
                    SELECT date_jour, creneau_id FROM consigne_edition_creneau
                    WHERE edition_id = ? ORDER BY date_jour, creneau_id""")) {
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        creneaux.computeIfAbsent(rs.getObject(COL_DATE_JOUR, LocalDate.class), d -> new ArrayList<>())
                                .add(rs.getLong("creneau_id"));
                    }
                }
            }
            List<ConsigneEdition> consignes = new ArrayList<>();
            for (ConsigneEdition brute : consignesByDate.values()) {
                LocalDate date = brute.date();
                consignes.add(new ConsigneEdition(
                        date,
                        brute.fermetureDebut(),
                        brute.fermetureFin(),
                        brute.motif(),
                        brute.prereglage(),
                        fenetres.getOrDefault(date, List.of()),
                        ouvertures.getOrDefault(date, List.of()),
                        creneaux.getOrDefault(date, List.of()),
                        brute.creeLe(),
                        brute.modifieLe(),
                        brute.repas()));
            }
            return consignes;
        });
    }

    /** The consigne of {@code date}, if the edition carries one. */
    public Optional<ConsigneEdition> find(LocalDate date) {
        return list().stream().filter(consigne -> consigne.date().equals(date)).findFirst();
    }

    /** Every créneau id a consigne of the edition added to the grid. */
    public Set<Long> creneauxAjoutes() {
        Set<Long> ids = new LinkedHashSet<>();
        for (ConsigneEdition consigne : list()) {
            ids.addAll(consigne.creneauxAjoutes());
        }
        return ids;
    }

    /**
     * Writes the consigne, replacing the one its date already carried — its
     * windows, its openings and its added créneaux with it. The creation stamp
     * survives a replacement; the modification stamp is now. A {@code modifieLe}
     * on {@code consigne} is the precondition (issue #362): a row written since
     * is refused with {@link BusinessError.Stale}; {@code null} checks nothing.
     */
    public void save(ConsigneEdition consigne) {
        scope.write("Failed to save the consigne of " + consigne.date(), connection -> save(connection, consigne));
    }

    /** Writes the consigne and the plages it lays on the stands, in one transaction. */
    public void save(ConsigneEdition consigne, Map<String, List<PlageStand>> plagesParStand) {
        scope.write("Failed to save the consigne of " + consigne.date(), connection -> {
            save(connection, consigne);
            replacePlages(connection, consigne.date(), plagesParStand);
        });
    }

    /** The stamp the stored consigne of {@code date} carries now, {@code null} when it has none. */
    private Instant lastWriteOf(Connection connection, LocalDate date) throws SQLException {
        try (PreparedStatement ps = scope.prepareScoped(
                connection, "SELECT modifie_le FROM consigne_edition WHERE edition_id = ? AND date_jour = ?")) {
            ps.setObject(2, date);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? instant(rs.getTimestamp("modifie_le")) : null;
            }
        }
    }

    /**
     * Same write, inside the caller's transaction (ADR 0028): laying a
     * consigne down over five dates adds créneaux and rows for each, and a
     * failure on the third must leave nothing of the first two.
     */
    public void save(Connection connection, ConsigneEdition consigne) throws SQLException {
        try (PreparedStatement ps = scope.prepareScoped(connection, """
                    INSERT INTO consigne_edition (edition_id, date_jour, fermeture_debut, fermeture_fin, motif,
                                                  prereglage_nom, cree_le, modifie_le, repas_midi_debut,
                                                  repas_midi_fin, repas_soir_debut, repas_soir_fin,
                                                  repas_coupure_minutes, repas_justification)
                    VALUES (?, ?, ?, ?, ?, ?, now(), now(), ?, ?, ?, ?, ?, ?)
                    ON CONFLICT (edition_id, date_jour) DO UPDATE SET
                        fermeture_debut = EXCLUDED.fermeture_debut,
                        fermeture_fin = EXCLUDED.fermeture_fin,
                        motif = EXCLUDED.motif,
                        prereglage_nom = EXCLUDED.prereglage_nom,
                        modifie_le = now(),
                        repas_midi_debut = EXCLUDED.repas_midi_debut,
                        repas_midi_fin = EXCLUDED.repas_midi_fin,
                        repas_soir_debut = EXCLUDED.repas_soir_debut,
                        repas_soir_fin = EXCLUDED.repas_soir_fin,
                        repas_coupure_minutes = EXCLUDED.repas_coupure_minutes,
                        repas_justification = EXCLUDED.repas_justification
                    WHERE CAST(? AS boolean)
                    AND (CAST(? AS timestamptz) IS NULL
                         OR date_trunc('milliseconds', consigne_edition.modifie_le)
                            = date_trunc('milliseconds', CAST(? AS timestamptz)))
                    RETURNING modifie_le""")) {
            ps.setObject(2, consigne.date());
            ps.setObject(3, consigne.fermetureDebut());
            ps.setObject(4, consigne.fermetureFin());
            ps.setString(5, consigne.motif());
            ps.setString(6, consigne.prereglage());
            bindRepas(ps, 7, consigne.repas());
            WriteStamp.bindPrecondition(ps, 13, true, consigne.modifieLe());
            if (WriteStamp.writtenOrRefused(ps) == null) {
                throw ConcurrentModificationGuard.stale("consigne_edition", lastWriteOf(connection, consigne.date()));
            }
        }
        deleteDated(
                connection,
                "DELETE FROM consigne_edition_fenetre WHERE edition_id = ? AND date_jour = ?",
                consigne.date());
        deleteDated(
                connection,
                "DELETE FROM consigne_edition_ouverture WHERE edition_id = ? AND date_jour = ?",
                consigne.date());
        deleteDated(
                connection,
                "DELETE FROM consigne_edition_creneau WHERE edition_id = ? AND date_jour = ?",
                consigne.date());
        try (PreparedStatement ps = scope.prepareScoped(connection, """
                    INSERT INTO consigne_edition_fenetre (edition_id, date_jour, position, heure_debut, heure_fin)
                    VALUES (?, ?, ?, ?, ?)""")) {
            int position = 0;
            for (ConsigneEdition.Fenetre fenetre : consigne.fenetres()) {
                ps.setObject(2, consigne.date());
                ps.setInt(3, position++);
                ps.setObject(4, fenetre.debut());
                ps.setObject(5, fenetre.fin());
                ps.addBatch();
            }
            ps.executeBatch();
        }
        try (PreparedStatement ps = scope.prepareScoped(connection, """
                    INSERT INTO consigne_edition_ouverture (edition_id, date_jour, stand_id, position,
                                                            heure_debut, heure_fin, effectif)
                    VALUES (?, ?, ?, ?, ?, ?, ?)""")) {
            Map<String, Integer> positions = new LinkedHashMap<>();
            for (ConsigneEdition.Ouverture ouverture : consigne.ouvertures()) {
                int position = positions.merge(ouverture.standId(), 1, Integer::sum) - 1;
                ps.setObject(2, consigne.date());
                ps.setString(3, ouverture.standId());
                ps.setInt(4, position);
                ps.setObject(5, ouverture.debut());
                ps.setObject(6, ouverture.fin());
                ps.setObject(7, ouverture.effectif());
                ps.addBatch();
            }
            ps.executeBatch();
        }
        insertCreneaux(connection, consigne.date(), consigne.creneauxAjoutes());
    }

    private void insertCreneaux(Connection connection, LocalDate date, Collection<Long> creneauIds)
            throws SQLException {
        try (PreparedStatement ps = scope.prepareScoped(connection, """
                INSERT INTO consigne_edition_creneau (edition_id, date_jour, creneau_id)
                VALUES (?, ?, ?) ON CONFLICT DO NOTHING""")) {
            ps.setObject(2, date);
            for (Long id : creneauIds) {
                ps.setLong(3, id);
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    private void deleteDated(Connection connection, String sql, LocalDate date) throws SQLException {
        try (PreparedStatement ps = scope.prepareScoped(connection, sql)) {
            ps.setObject(2, date);
            ps.executeUpdate();
        }
    }

    /**
     * Removes the consigne of {@code date} and everything it carried — the plages it wrote on the stands
     * included, exactly those still carrying its mark (ADR 0125); says whether there was one.
     */
    public boolean delete(LocalDate date) {
        return scope.writeAndReturn("Failed to lift the consigne of " + date, connection -> delete(connection, date));
    }

    /** Same removal, inside the caller's transaction: a lift also removes the timeslots the consigne added. */
    public boolean delete(Connection connection, LocalDate date) throws SQLException {
        removePlages(connection, date);
        try (PreparedStatement ps = scope.prepareScoped(
                connection, "DELETE FROM consigne_edition WHERE edition_id = ? AND date_jour = ?")) {
            ps.setObject(2, date);
            return ps.executeUpdate() > 0;
        }
    }

    /** The same replacement in a transaction of its own. */
    public void replacePlages(LocalDate date, Map<String, List<PlageStand>> plagesParStand) {
        scope.write(
                "Failed to lay the plages of the consigne of " + date,
                connection -> replacePlages(connection, date, plagesParStand));
    }

    /**
     * Replaces the plages the consigne of {@code date} wrote on the stands by {@code plagesParStand}, each
     * row marked as the consigne's, inside the caller's transaction.
     */
    public void replacePlages(Connection connection, LocalDate date, Map<String, List<PlageStand>> plagesParStand)
            throws SQLException {
        removePlages(connection, date);
        insertPlages(connection, date, plagesParStand);
    }

    /** Adds the consigne's marked plages of {@code date}, nothing removed: a stand created under a consigne. */
    public void insertPlages(Connection connection, LocalDate date, Map<String, List<PlageStand>> plagesParStand)
            throws SQLException {
        try (PreparedStatement fermeture = scope.prepareScoped(connection, """
                        INSERT INTO stand_indisponibilite (edition_id, stand_id, date_indisponibilite,
                        heure_debut, heure_fin, motif, consigne)
                        VALUES (?, ?, ?, ?, ?, ?, TRUE)""");
                PreparedStatement ouverture = scope.prepareScoped(connection, """
                        INSERT INTO stand_ouverture (edition_id, stand_id, date_ouverture,
                        heure_debut, heure_fin, motif, effectif, consigne)
                        VALUES (?, ?, ?, ?, ?, ?, ?, TRUE)""")) {
            for (Map.Entry<String, List<PlageStand>> entree : plagesParStand.entrySet()) {
                for (PlageStand plage : entree.getValue()) {
                    PreparedStatement ps = plage.getMode() == ModeHoraire.FERMETURE ? fermeture : ouverture;
                    ps.setString(2, entree.getKey());
                    ps.setObject(3, date);
                    ps.setObject(4, plage.getHeureDebut());
                    ps.setObject(5, plage.getHeureFin());
                    ps.setString(6, plage.getMotif());
                    if (ps == ouverture) {
                        ps.setObject(7, plage.getEffectif());
                    }
                    ps.addBatch();
                }
            }
            fermeture.executeBatch();
            ouverture.executeBatch();
        }
    }

    /**
     * Deletes the plages the consigne of {@code date} wrote, and moves every stand's stamp: a stand
     * edited from a form opened before would otherwise write back the day as it was, and drop the band
     * (or bring it back after the lift) without anyone being asked (issue #362).
     */
    private void removePlages(Connection connection, LocalDate date) throws SQLException {
        deleteDated(
                connection,
                "DELETE FROM stand_indisponibilite WHERE edition_id = ? AND date_indisponibilite = ? AND consigne",
                date);
        deleteDated(
                connection,
                "DELETE FROM stand_ouverture WHERE edition_id = ? AND date_ouverture = ? AND consigne",
                date);
        try (PreparedStatement ps =
                scope.prepareScoped(connection, "UPDATE stand SET modifie_le = now() WHERE edition_id = ?")) {
            ps.executeUpdate();
        }
    }

    /* ------------------------------- presets ------------------------------- */

    /** Every preset of the current edition, by name. */
    public List<PrereglageConsigne> listPrereglages() {
        return scope.read("Failed to list the consigne presets", connection -> {
            Map<String, PrereglageConsigne> parId = new LinkedHashMap<>();
            try (PreparedStatement ps = scope.prepareScoped(connection, """
                    SELECT id, nom, fermeture_debut, fermeture_fin, motif, cree_le, modifie_le,
                           repas_midi_debut, repas_midi_fin, repas_soir_debut, repas_soir_fin,
                           repas_coupure_minutes, repas_justification
                    FROM prereglage_consigne WHERE edition_id = ? ORDER BY lower(nom), id""")) {
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        parId.put(
                                rs.getString("id"),
                                new PrereglageConsigne(
                                        rs.getString("id"),
                                        rs.getString("nom"),
                                        rs.getObject("fermeture_debut", LocalTime.class),
                                        rs.getObject("fermeture_fin", LocalTime.class),
                                        rs.getString("motif"),
                                        List.of(),
                                        instant(rs.getTimestamp("cree_le")),
                                        instant(rs.getTimestamp("modifie_le")),
                                        readRepas(rs)));
                    }
                }
            }
            if (parId.isEmpty()) {
                return List.of();
            }
            Map<String, List<ConsigneEdition.Fenetre>> fenetres = new LinkedHashMap<>();
            try (PreparedStatement ps = scope.prepareScoped(connection, """
                    SELECT prereglage_id, heure_debut, heure_fin FROM prereglage_consigne_fenetre
                    WHERE edition_id = ? ORDER BY prereglage_id, position""")) {
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        fenetres.computeIfAbsent(rs.getString("prereglage_id"), id -> new ArrayList<>())
                                .add(new ConsigneEdition.Fenetre(
                                        rs.getObject(COL_HEURE_DEBUT, LocalTime.class),
                                        rs.getObject(COL_HEURE_FIN, LocalTime.class)));
                    }
                }
            }
            return parId.values().stream()
                    .map(brut -> new PrereglageConsigne(
                            brut.id(),
                            brut.nom(),
                            brut.fermetureDebut(),
                            brut.fermetureFin(),
                            brut.motif(),
                            fenetres.getOrDefault(brut.id(), List.of()),
                            brut.creeLe(),
                            brut.modifieLe(),
                            brut.repas()))
                    .toList();
        });
    }

    /** Writes the preset, replacing the one of the same id; its {@code modifieLe} is the precondition, as for a consigne. */
    public void savePrereglage(PrereglageConsigne prereglage) {
        String sql = """
                    INSERT INTO prereglage_consigne (edition_id, id, nom, fermeture_debut, fermeture_fin, motif,
                                                     modifie_le, repas_midi_debut, repas_midi_fin, repas_soir_debut,
                                                     repas_soir_fin, repas_coupure_minutes, repas_justification)
                    VALUES (?, ?, ?, ?, ?, ?, now(), ?, ?, ?, ?, ?, ?)
                    ON CONFLICT (edition_id, id) DO UPDATE SET
                        nom = EXCLUDED.nom,
                        fermeture_debut = EXCLUDED.fermeture_debut,
                        fermeture_fin = EXCLUDED.fermeture_fin,
                        motif = EXCLUDED.motif,
                        modifie_le = now(),
                        repas_midi_debut = EXCLUDED.repas_midi_debut,
                        repas_midi_fin = EXCLUDED.repas_midi_fin,
                        repas_soir_debut = EXCLUDED.repas_soir_debut,
                        repas_soir_fin = EXCLUDED.repas_soir_fin,
                        repas_coupure_minutes = EXCLUDED.repas_coupure_minutes,
                        repas_justification = EXCLUDED.repas_justification
                    WHERE CAST(? AS boolean)
                    AND (CAST(? AS timestamptz) IS NULL
                         OR date_trunc('milliseconds', prereglage_consigne.modifie_le)
                            = date_trunc('milliseconds', CAST(? AS timestamptz)))
                    RETURNING modifie_le""";
        scope.write("Failed to save the consigne preset " + prereglage.id(), connection -> {
            try (PreparedStatement ps = scope.prepareScoped(connection, sql)) {
                ps.setString(2, prereglage.id());
                ps.setString(3, prereglage.nom());
                ps.setObject(4, prereglage.fermetureDebut());
                ps.setObject(5, prereglage.fermetureFin());
                ps.setString(6, prereglage.motif());
                bindRepas(ps, 7, prereglage.repas());
                WriteStamp.bindPrecondition(ps, 13, true, prereglage.modifieLe());
                if (WriteStamp.writtenOrRefused(ps) == null) {
                    throw ConcurrentModificationGuard.stale(
                            "prereglage_consigne", scope.lastWriteOf("prereglage_consigne", prereglage.id()));
                }
            }
            try (PreparedStatement ps = scope.prepareScoped(
                    connection, "DELETE FROM prereglage_consigne_fenetre WHERE edition_id = ? AND prereglage_id = ?")) {
                ps.setString(2, prereglage.id());
                ps.executeUpdate();
            }
            try (PreparedStatement ps = scope.prepareScoped(connection, """
                    INSERT INTO prereglage_consigne_fenetre (edition_id, prereglage_id, position, heure_debut, heure_fin)
                    VALUES (?, ?, ?, ?, ?)""")) {
                int position = 0;
                for (ConsigneEdition.Fenetre fenetre : prereglage.fenetres()) {
                    ps.setString(2, prereglage.id());
                    ps.setInt(3, position++);
                    ps.setObject(4, fenetre.debut());
                    ps.setObject(5, fenetre.fin());
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        });
    }

    /** Removes one preset; says whether there was one. */
    public boolean deletePrereglage(String id) {
        return scope.writeAndReturn("Failed to delete the consigne preset " + id, connection -> {
            try (PreparedStatement ps = scope.prepareScoped(
                    connection, "DELETE FROM prereglage_consigne WHERE edition_id = ? AND id = ?")) {
                ps.setString(2, id);
                return ps.executeUpdate() > 0;
            }
        });
    }

    /** The meal override of a row, {@code null} when every column is. */
    private static ConsigneEdition.RepasConsigne readRepas(ResultSet rs) throws SQLException {
        int minutes = rs.getInt("repas_coupure_minutes");
        Integer coupure = rs.wasNull() ? null : minutes;
        ConsigneEdition.RepasConsigne repas = new ConsigneEdition.RepasConsigne(
                rs.getObject("repas_midi_debut", LocalTime.class),
                rs.getObject("repas_midi_fin", LocalTime.class),
                rs.getObject("repas_soir_debut", LocalTime.class),
                rs.getObject("repas_soir_fin", LocalTime.class),
                coupure,
                rs.getString("repas_justification"));
        return repas.surcharge() ? repas : null;
    }

    /** Binds the six meal columns from {@code index}, all {@code NULL} without an override. */
    private static void bindRepas(PreparedStatement ps, int index, ConsigneEdition.RepasConsigne repas)
            throws SQLException {
        ConsigneEdition.RepasConsigne r = repas != null && repas.surcharge() ? repas : null;
        ps.setObject(index, r == null ? null : r.midiDebut());
        ps.setObject(index + 1, r == null ? null : r.midiFin());
        ps.setObject(index + 2, r == null ? null : r.soirDebut());
        ps.setObject(index + 3, r == null ? null : r.soirFin());
        ps.setObject(index + 4, r == null ? null : r.coupureMinutes());
        ps.setString(index + 5, r == null ? null : r.justification());
    }

    private static Instant instant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }
}
