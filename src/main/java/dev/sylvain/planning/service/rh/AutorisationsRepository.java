package dev.sylvain.planning.service.rh;

import dev.sylvain.planning.service.BoundStatement;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.JdbcEditionScope;
import dev.sylvain.planning.service.WriteStamp;
import dev.sylvain.planning.service.rh.AutorisationsMineur.Autorisation;
import dev.sylvain.planning.service.rh.AutorisationsMineur.Etat;
import dev.sylvain.planning.service.rh.AutorisationsMineur.Type;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The {@code animateur_autorisation} table, scoped to the edition of the request. */
@ApplicationScoped
public class AutorisationsRepository {

    private final JdbcEditionScope scope;

    @Inject
    public AutorisationsRepository(JdbcEditionScope scope) {
        this.scope = scope;
    }

    /** Every stored row of the edition, by animateur id. */
    public Map<String, List<Autorisation>> all() {
        return scope.read("Failed to load the authorisations", connection -> {
            Map<String, List<Autorisation>> rows = new LinkedHashMap<>();
            try (BoundStatement ps = scope.prepare(connection, """
                            SELECT animateur_id, type, etat, date_etat, modifie_le FROM animateur_autorisation
                            WHERE edition_id = ? ORDER BY animateur_id, type""");
                    ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.computeIfAbsent(rs.getString("animateur_id"), id -> new ArrayList<>())
                            .add(row(rs));
                }
            }
            return rows;
        });
    }

    /**
     * Writes one authorisation; {@code A_DEMANDER}, the default, deletes the row. The precondition is part of
     * the write, as on every referential row: {@code attendu} must be the stored stamp, {@code null} —
     * « I saw no row » — only creates.
     *
     * @throws BusinessError.Stale when the row was written since it was read
     */
    public Autorisation replace(String animateurId, Type type, Etat etat, java.time.LocalDate date, Instant attendu) {
        boolean[] refuse = {false};
        Instant ecrit = scope.writeAndReturn("Failed to save an authorisation", connection -> {
            if (etat == Etat.A_DEMANDER) {
                try (BoundStatement ps = scope.prepare(connection, """
                        DELETE FROM animateur_autorisation WHERE edition_id = ? AND animateur_id = ? AND type = ?
                        AND date_trunc('milliseconds', modifie_le)
                            = date_trunc('milliseconds', CAST(? AS timestamptz))""")) {
                    ps.setString(animateurId);
                    ps.setString(type.name());
                    ps.setTimestamp(attendu == null ? null : Timestamp.from(attendu));
                    // Nothing to delete is no refusal unless a row exists that the caller never saw.
                    refuse[0] = ps.executeUpdate() == 0 && lastWrite(connection, animateurId, type) != null;
                }
                return null;
            }
            if (attendu != null && !lockRow(connection, animateurId, type)) {
                // A stamp for a row that is gone is stale, not a licence to put it back.
                refuse[0] = true;
                return null;
            }
            try (BoundStatement ps = scope.prepare(connection, """
                    INSERT INTO animateur_autorisation (edition_id, animateur_id, type, etat, date_etat, modifie_le)
                    VALUES (?, ?, ?, ?, ?, now())
                    ON CONFLICT (edition_id, animateur_id, type) DO UPDATE SET
                        etat = EXCLUDED.etat,
                        date_etat = EXCLUDED.date_etat,
                        modifie_le = now()
                    WHERE CAST(? AS boolean)
                    AND (CAST(? AS timestamptz) IS NULL
                         OR date_trunc('milliseconds', animateur_autorisation.modifie_le)
                            = date_trunc('milliseconds', CAST(? AS timestamptz)))
                    RETURNING modifie_le""")) {
                ps.setString(animateurId);
                ps.setString(type.name());
                ps.setString(etat.name());
                ps.setDate(date == null ? null : Date.valueOf(date));
                WriteStamp.bindPrecondition(ps, attendu != null, attendu);
                Instant stamp = WriteStamp.writtenOrRefused(ps);
                refuse[0] = stamp == null;
                return stamp;
            }
        });
        if (refuse[0]) {
            throw new BusinessError.Stale(
                    "Cette autorisation a été modifiée par quelqu'un d'autre depuis son ouverture ici. "
                            + "Actualisez pour voir ce qui a changé, ou enregistrez à nouveau pour écraser "
                            + "cette modification.",
                    scope.read(
                            "Failed to read the last write of an authorisation",
                            connection -> lastWrite(connection, animateurId, type)));
        }
        return new Autorisation(type, etat, date, ecrit);
    }

    /** Locks the row until the end of the write, so nobody deletes it between the check and the upsert. */
    private boolean lockRow(Connection connection, String animateurId, Type type) throws SQLException {
        try (BoundStatement ps = scope.prepare(connection, """
                SELECT 1 FROM animateur_autorisation
                WHERE edition_id = ? AND animateur_id = ? AND type = ? FOR UPDATE""")) {
            ps.setString(animateurId);
            ps.setString(type.name());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    private Instant lastWrite(Connection connection, String animateurId, Type type) throws SQLException {
        try (BoundStatement ps = scope.prepare(connection, """
                SELECT modifie_le FROM animateur_autorisation
                WHERE edition_id = ? AND animateur_id = ? AND type = ?""")) {
            ps.setString(animateurId);
            ps.setString(type.name());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next()
                        ? rs.getObject("modifie_le", OffsetDateTime.class).toInstant()
                        : null;
            }
        }
    }

    private static Autorisation row(ResultSet rs) throws SQLException {
        Date date = rs.getDate("date_etat");
        return new Autorisation(
                Type.valueOf(rs.getString("type")),
                Etat.valueOf(rs.getString("etat")),
                date == null ? null : date.toLocalDate(),
                rs.getObject("modifie_le", OffsetDateTime.class).toInstant());
    }
}
