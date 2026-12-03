package dev.sylvain.planning.service.espace;

import dev.sylvain.planning.domain.SignalementAbsence;
import dev.sylvain.planning.domain.SignalementAbsence.Motif;
import dev.sylvain.planning.domain.SignalementAbsence.Portee;
import dev.sylvain.planning.domain.SignalementAbsence.Statut;
import dev.sylvain.planning.service.BoundStatement;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.JdbcEditionScope;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * SQL of the absences reported from the espace ({@code signalement_absence}),
 * every statement scoped through {@link JdbcEditionScope}.
 *
 * <p>« One open report per person and per object » is the database's rule, a
 * partial unique index: a second identical report is refused by the insert
 * itself, not by a read that two concurrent clicks would both pass.</p>
 */
@ApplicationScoped
public class SignalementAbsenceRepository {

    private static final String SELECT_EDITION = """
            SELECT id, animateur_id, portee, jour, creneau_id, stand_id, motif, delay_minutes, statut, signale_le, traite_le
            FROM signalement_absence
            WHERE edition_id = ?
            ORDER BY jour, signale_le, id""";

    private static final String SELECT_ANIMATEUR = """
            SELECT id, animateur_id, portee, jour, creneau_id, stand_id, motif, delay_minutes, statut, signale_le, traite_le
            FROM signalement_absence
            WHERE edition_id = ? AND animateur_id = ?
            ORDER BY jour, signale_le, id""";

    private static final String SELECT_ID = """
            SELECT id, animateur_id, portee, jour, creneau_id, stand_id, motif, delay_minutes, statut, signale_le, traite_le
            FROM signalement_absence
            WHERE edition_id = ? AND id = ?""";

    private static final String INSERT = """
            INSERT INTO signalement_absence (edition_id, animateur_id, portee, jour, creneau_id, stand_id, motif, delay_minutes)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT DO NOTHING
            RETURNING id""";

    private static final String SELECT_ACTIFS =
            "SELECT signalements_actifs FROM parametres_signalement WHERE edition_id = ?";

    private static final String UPSERT_ACTIFS = """
            INSERT INTO parametres_signalement (edition_id, signalements_actifs)
            VALUES (?, ?)
            ON CONFLICT (edition_id) DO UPDATE SET signalements_actifs = EXCLUDED.signalements_actifs""";

    private final JdbcEditionScope scope;

    @Inject
    public SignalementAbsenceRepository(JdbcEditionScope scope) {
        this.scope = scope;
    }

    /**
     * Whether the edition offers « Je ne pourrai pas venir » — on until the
     * organisation switched it off: the row only exists once it decided.
     */
    public boolean enabled() {
        return scope.read("Failed to read whether absence reports are enabled", connection -> {
            try (BoundStatement ps = scope.prepare(connection, SELECT_ACTIFS);
                    ResultSet rs = ps.executeQuery()) {
                return !rs.next() || rs.getBoolean(1);
            }
        });
    }

    /** Switches the gesture on or off for the edition. */
    public void setEnabled(boolean enabled) {
        scope.write("Failed to store whether absence reports are enabled", connection -> {
            try (BoundStatement ps = scope.prepare(connection, UPSERT_ACTIFS)) {
                ps.setBoolean(enabled);
                ps.executeUpdate();
            }
        });
    }

    /** Every report of the edition, by day then by arrival. */
    public List<SignalementAbsence> list() {
        return scope.read("Failed to read the absence reports", connection -> {
            try (BoundStatement ps = scope.prepare(connection, SELECT_EDITION)) {
                return read(ps);
            }
        });
    }

    /** One animateur's reports, what their espace shows back. */
    public List<SignalementAbsence> listForAnimateur(String animateurId) {
        return scope.read("Failed to read the absence reports of an animateur", connection -> {
            try (BoundStatement ps = scope.prepare(connection, SELECT_ANIMATEUR)) {
                ps.setString(animateurId);
                return read(ps);
            }
        });
    }

    public Optional<SignalementAbsence> byId(long id) {
        return scope.read("Failed to read an absence report", connection -> {
            try (BoundStatement ps = scope.prepare(connection, SELECT_ID)) {
                ps.setLong(id);
                return read(ps).stream().findFirst();
            }
        });
    }

    /**
     * Records a report.
     *
     * @throws BusinessError.Conflict when the same person already has an open
     *         report on the same object — the unique index says so
     */
    public long insert(
            String animateurId,
            Portee portee,
            LocalDate jour,
            Long creneauId,
            String standId,
            Motif motif,
            Integer delayMinutes) {
        Long id = scope.writeAndReturn("Failed to record an absence report", connection -> {
            try (BoundStatement ps = scope.prepare(connection, INSERT)) {
                ps.setString(animateurId);
                ps.setString(portee.name());
                ps.setObject(jour);
                ps.setObject(creneauId, Types.BIGINT);
                ps.setString(standId);
                ps.setString(motif == null ? null : motif.name());
                ps.setObject(delayMinutes, Types.SMALLINT);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getLong(1) : null;
                }
            }
        });
        if (id == null) {
            throw new BusinessError.Conflict("Vous avez déjà signalé cet empêchement : l'organisation l'a reçu.");
        }
        return id;
    }

    /**
     * Moves an open report to {@code statut}, and only an open one: two
     * decisions a second apart, or a withdrawal racing a decision, leave one
     * winner and a {@code false} for the other.
     *
     * @return whether the report was still open and is now settled
     */
    public boolean settle(long id, Statut statut, Instant le) {
        return scope.writeAndReturn(
                "Failed to settle an absence report", connection -> settle(connection, id, statut, le));
    }

    /** The same move, on the caller's transaction: rolled back with whatever else it writes. */
    public boolean settle(Connection connection, long id, Statut statut, Instant le) throws SQLException {
        // Not scope.prepare: the SET clause claims the first placeholders.
        try (BoundStatement ps = BoundStatement.prepare(connection, """
                UPDATE signalement_absence SET statut = ?, traite_le = ?
                WHERE edition_id = ? AND id = ? AND statut = 'SIGNALE'""")) {
            ps.setString(statut.name());
            ps.setObject(le.atOffset(ZoneOffset.UTC));
            ps.setString(scope.editionId());
            ps.setLong(id);
            return ps.executeUpdate() > 0;
        }
    }

    private static List<SignalementAbsence> read(BoundStatement ps) throws SQLException {
        List<SignalementAbsence> signalements = new ArrayList<>();
        try (ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                long creneauId = rs.getLong("creneau_id");
                Long creneau = rs.wasNull() ? null : creneauId;
                String motif = rs.getString("motif");
                int delay = rs.getInt("delay_minutes");
                Integer delayMinutes = rs.wasNull() ? null : delay;
                OffsetDateTime traiteLe = rs.getObject("traite_le", OffsetDateTime.class);
                signalements.add(new SignalementAbsence(
                        rs.getLong("id"),
                        rs.getString("animateur_id"),
                        Portee.valueOf(rs.getString("portee")),
                        rs.getObject("jour", LocalDate.class),
                        creneau,
                        rs.getString("stand_id"),
                        motif == null ? null : Motif.valueOf(motif),
                        delayMinutes,
                        Statut.valueOf(rs.getString("statut")),
                        rs.getObject("signale_le", OffsetDateTime.class).toInstant(),
                        traiteLe == null ? null : traiteLe.toInstant()));
            }
        }
        return signalements;
    }
}
