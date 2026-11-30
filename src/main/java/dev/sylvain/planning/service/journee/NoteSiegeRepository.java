package dev.sylvain.planning.service.journee;

import dev.sylvain.planning.service.JdbcEditionScope;
import dev.sylvain.planning.service.WriteStamp;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.sql.DataSource;

/**
 * The free notes laid on seats, by the seat's natural key (stand, day, effective
 * hours). Outside {@code poste_affectation}: a solve rewrites every seat and
 * never touches this table.
 */
@ApplicationScoped
public class NoteSiegeRepository {

    /** The seat a key names exists in the persisted plan, whatever the id the seat carries today. */
    private static final String SEAT_EXISTS = """
            EXISTS (SELECT 1 FROM poste_affectation p
                      JOIN creneau c ON c.edition_id = p.edition_id AND c.id = p.creneau_id
                     WHERE p.edition_id = n.edition_id AND p.stand_id = n.stand_id AND c.date_creneau = n.jour
                       AND COALESCE(p.heure_debut_effective, c.heure_debut) = n.heure_debut
                       AND COALESCE(p.heure_fin_effective, c.heure_fin) = n.heure_fin)""";

    /** The key of a seat group: the same stand, day and hours. */
    public record Key(String standId, LocalDate jour, LocalTime heureDebut, LocalTime heureFin) {}

    /** A stored note, and whether a seat still carries its key. */
    public record Stored(Key key, String texte, Instant modifieLe, boolean siegeExiste) {}

    private final DataSource dataSource;

    private final JdbcEditionScope scope;

    @Inject
    public NoteSiegeRepository(DataSource dataSource, JdbcEditionScope scope) {
        this.dataSource = dataSource;
        this.scope = scope;
    }

    /** The notes of the edition, or of one day, in calendar order. */
    public List<Stored> list(LocalDate jour) {
        String sql = "SELECT n.stand_id, n.jour, n.heure_debut, n.heure_fin, n.texte, n.modifie_le, "
                + SEAT_EXISTS + " AS siege_existe FROM note_siege n WHERE n.edition_id = ?"
                + (jour == null ? "" : " AND n.jour = ?")
                + " ORDER BY n.jour, n.heure_debut, n.stand_id";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement ps = scope.prepareScoped(connection, sql)) {
            if (jour != null) {
                ps.setObject(2, jour);
            }
            try (ResultSet rs = ps.executeQuery()) {
                List<Stored> notes = new ArrayList<>();
                while (rs.next()) {
                    notes.add(read(rs));
                }
                return notes;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to list the seat notes", e);
        }
    }

    public Optional<Stored> find(Key key) {
        String sql = "SELECT n.stand_id, n.jour, n.heure_debut, n.heure_fin, n.texte, n.modifie_le, "
                + SEAT_EXISTS + " AS siege_existe FROM note_siege n WHERE n.edition_id = ? "
                + "AND n.stand_id = ? AND n.jour = ? AND n.heure_debut = ? AND n.heure_fin = ?";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement ps = scope.prepareScoped(connection, sql)) {
            bindKey(ps, 2, key);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(read(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to read a seat note", e);
        }
    }

    /** Whether a seat of the persisted plan carries this key. */
    public boolean seatExists(Key key) {
        String sql = "SELECT 1 FROM poste_affectation p JOIN creneau c "
                + "ON c.edition_id = p.edition_id AND c.id = p.creneau_id "
                + "WHERE p.edition_id = ? AND p.stand_id = ? AND c.date_creneau = ? "
                + "AND COALESCE(p.heure_debut_effective, c.heure_debut) = ? "
                + "AND COALESCE(p.heure_fin_effective, c.heure_fin) = ? LIMIT 1";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement ps = scope.prepareScoped(connection, sql)) {
            bindKey(ps, 2, key);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to look for a seat", e);
        }
    }

    /**
     * Writes the note when its stored stamp is still {@code expected} — and, with no stamp, only
     * when there is no note yet (issue #362). Returns the new stamp, or {@code null} when the
     * precondition refused.
     */
    public Instant save(Key key, String texte, Instant expected) {
        String sql = """
                INSERT INTO note_siege (edition_id, stand_id, jour, heure_debut, heure_fin, texte)
                VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT (edition_id, stand_id, jour, heure_debut, heure_fin)
                DO UPDATE SET texte = EXCLUDED.texte, modifie_le = now()
                WHERE CAST(? AS boolean)
                AND (CAST(? AS timestamptz) IS NULL
                     OR date_trunc('milliseconds', note_siege.modifie_le)
                        = date_trunc('milliseconds', CAST(? AS timestamptz)))
                RETURNING modifie_le""";
        return scope.writeAndReturn("Failed to save a seat note", connection -> {
            try (PreparedStatement ps = scope.prepareScoped(connection, sql)) {
                bindKey(ps, 2, key);
                ps.setString(6, texte);
                WriteStamp.bindPrecondition(ps, 7, expected != null, expected);
                return WriteStamp.writtenOrRefused(ps);
            }
        });
    }

    /** Deletes the note; with a stamp, only if it is still that one. Returns whether a row went. */
    public boolean delete(Key key, Instant expected) {
        String sql = """
                DELETE FROM note_siege WHERE edition_id = ? AND stand_id = ? AND jour = ?
                AND heure_debut = ? AND heure_fin = ? AND CAST(? AS boolean)
                AND (CAST(? AS timestamptz) IS NULL
                     OR date_trunc('milliseconds', note_siege.modifie_le)
                        = date_trunc('milliseconds', CAST(? AS timestamptz)))""";
        return scope.writeAndReturn("Failed to delete a seat note", connection -> {
            try (PreparedStatement ps = scope.prepareScoped(connection, sql)) {
                bindKey(ps, 2, key);
                WriteStamp.bindPrecondition(ps, 6, true, expected);
                return ps.executeUpdate() > 0;
            }
        });
    }

    private static void bindKey(PreparedStatement ps, int from, Key key) throws SQLException {
        ps.setString(from, key.standId());
        ps.setObject(from + 1, key.jour());
        ps.setObject(from + 2, key.heureDebut());
        ps.setObject(from + 3, key.heureFin());
    }

    private static Stored read(ResultSet rs) throws SQLException {
        return new Stored(
                new Key(
                        rs.getString("stand_id"),
                        rs.getObject("jour", LocalDate.class),
                        rs.getObject("heure_debut", LocalTime.class),
                        rs.getObject("heure_fin", LocalTime.class)),
                rs.getString("texte"),
                rs.getObject("modifie_le", OffsetDateTime.class).toInstant(),
                rs.getBoolean("siege_existe"));
    }
}
