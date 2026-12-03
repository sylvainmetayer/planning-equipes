package dev.sylvain.planning.service.solve;

import dev.sylvain.planning.service.BoundStatement;
import dev.sylvain.planning.service.JdbcEditionScope;
import dev.sylvain.planning.service.solve.StaffingVerificationService.StaffingVerification;
import dev.sylvain.planning.service.solve.StaffingVerificationService.VerificationState;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The {@code verification_besoin} table: one row per staffing check, born
 * {@code EN_COURS} and completed once when its solve ends.
 *
 * <p>Plain JDBC through {@link JdbcEditionScope}, like every repository here.
 * The completion runs on the check's own thread, which designates no edition:
 * the service enters the edition through {@code EditionContext.executeIn}
 * before calling it, so the predicate binds the right one.</p>
 */
@ApplicationScoped
public class StaffingVerificationRepository {

    private static final String COLUMNS = """
            id, etat, majeurs, mineurs, sieges, lancee_le, terminee_le, duree_secondes,
            plafond_secondes, realisable, sieges_non_pourvus, score_dur, regles_en_defaut, erreur, methode, minimum""";

    private static final String SELECT_LATEST = "SELECT " + COLUMNS + """
             FROM verification_besoin
            WHERE edition_id = ?
            ORDER BY lancee_le DESC, id DESC
            LIMIT 1""";

    private static final String SELECT_AMONG = "SELECT " + COLUMNS + """
             FROM verification_besoin
            WHERE edition_id = ? AND id = ANY(?)""";

    private final JdbcEditionScope scope;

    @Inject
    public StaffingVerificationRepository(JdbcEditionScope scope) {
        this.scope = scope;
    }

    /** Records a check that has just started, and returns it with its id. */
    public StaffingVerification insert(StaffingVerification started) {
        long id = scope.writeAndReturn("Failed to record a staffing check", connection -> {
            try (BoundStatement ps = scope.prepare(connection, """
                    INSERT INTO verification_besoin (edition_id, lancee_le, etat, majeurs, mineurs,
                    sieges, plafond_secondes, methode, minimum, terminee_le, duree_secondes, realisable)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    RETURNING id""")) {
                ps.setTimestamp(Timestamp.from(started.lanceeLe()));
                ps.setString(started.etat().name());
                ps.setInt(started.majeurs());
                ps.setInt(started.mineurs());
                ps.setInt(started.sieges());
                ps.setLong(started.plafondSecondes());
                ps.setString(started.methode().name());
                if (started.minimum() == null) {
                    ps.setNull(Types.INTEGER);
                } else {
                    ps.setInt(started.minimum());
                }
                // Only a check answered by the bound is born finished.
                ps.setTimestamp(started.termineeLe() == null ? null : Timestamp.from(started.termineeLe()));
                setLong(ps, started.dureeSecondes());
                if (started.realisable() == null) {
                    ps.setNull(Types.BOOLEAN);
                } else {
                    ps.setBoolean(started.realisable());
                }
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    return rs.getLong(1);
                }
            }
        });
        return started.withId(id);
    }

    /** Writes the outcome of a check. Called once, when its solve ends. */
    public void complete(StaffingVerification done) {
        scope.write("Failed to record the outcome of a staffing check", connection -> {
            // Prepared unscoped: the SET clause comes before the predicate, so
            // the edition is not the first placeholder and is bound by hand.
            try (BoundStatement ps = BoundStatement.prepare(connection, """
                    UPDATE verification_besoin
                    SET etat = ?, terminee_le = ?, duree_secondes = ?, realisable = ?,
                    sieges_non_pourvus = ?, score_dur = ?, regles_en_defaut = ?, erreur = ?
                    WHERE edition_id = ? AND id = ?""")) {
                ps.setString(done.etat().name());
                ps.setTimestamp(done.termineeLe() == null ? null : Timestamp.from(done.termineeLe()));
                setLong(ps, done.dureeSecondes());
                if (done.realisable() == null) {
                    ps.setNull(Types.BOOLEAN);
                } else {
                    ps.setBoolean(done.realisable());
                }
                if (done.siegesNonPourvus() == null) {
                    ps.setNull(Types.INTEGER);
                } else {
                    ps.setInt(done.siegesNonPourvus());
                }
                setLong(ps, done.scoreDur());
                ps.setString(done.reglesEnDefaut().isEmpty() ? null : String.join(",", done.reglesEnDefaut()));
                ps.setString(done.erreur());
                ps.setString(scope.editionId());
                ps.setLong(done.id());
                ps.executeUpdate();
            }
        });
    }

    /**
     * Closes every check left {@code EN_COURS}, across every edition at once.
     *
     * <p>Deliberately not edition-scoped: it runs once at startup, which has
     * no edition of its own, and a check is interrupted by the stop whatever
     * edition started it. Run through a plain statement rather than
     * {@link JdbcEditionScope#prepare}, and named in
     * {@code EXCEPTIONS_ASSUMEES} for that reason.</p>
     *
     * @return how many checks were closed
     */
    public int closeInterrupted(String erreur) {
        return scope.writeAndReturn("Failed to close the interrupted staffing checks", connection -> {
            try (BoundStatement ps = BoundStatement.prepare(
                    connection,
                    "UPDATE verification_besoin SET etat = 'ECHEC', terminee_le = now(), erreur = ? WHERE etat = 'EN_COURS'")) {
                ps.setString(erreur);
                return ps.executeUpdate();
            }
        });
    }

    /** The most recent check of the current edition, running or finished. */
    public Optional<StaffingVerification> latest() {
        return scope.read("Failed to read the last staffing check", connection -> {
            try (BoundStatement ps = scope.prepare(connection, SELECT_LATEST);
                    ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(read(rs)) : Optional.empty();
            }
        });
    }

    /** The checks of the current edition among {@code ids}, by id — what the history joins. */
    public Map<Long, StaffingVerification> findAll(Collection<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return scope.read("Failed to read staffing checks", connection -> {
            Array bound = connection.createArrayOf("bigint", ids.toArray());
            try (BoundStatement ps = scope.prepare(connection, SELECT_AMONG)) {
                ps.setArray(bound);
                try (ResultSet rs = ps.executeQuery()) {
                    Map<Long, StaffingVerification> found = new LinkedHashMap<>();
                    while (rs.next()) {
                        StaffingVerification verification = read(rs);
                        found.put(verification.id(), verification);
                    }
                    return found;
                }
            }
        });
    }

    private static void setLong(BoundStatement ps, Long value) throws SQLException {
        if (value == null) {
            ps.setNull(Types.BIGINT);
        } else {
            ps.setLong(value);
        }
    }

    private static Long longOrNull(ResultSet rs, String column) throws SQLException {
        long value = rs.getLong(column);
        return rs.wasNull() ? null : value;
    }

    private static StaffingVerification read(ResultSet rs) throws SQLException {
        Timestamp terminee = rs.getTimestamp("terminee_le");
        boolean realisable = rs.getBoolean("realisable");
        Boolean realisableOuNull = rs.wasNull() ? null : realisable;
        int nonPourvus = rs.getInt("sieges_non_pourvus");
        Integer nonPourvusOuNull = rs.wasNull() ? null : nonPourvus;
        String regles = rs.getString("regles_en_defaut");
        int majeurs = rs.getInt("majeurs");
        int mineurs = rs.getInt("mineurs");
        int minimum = rs.getInt("minimum");
        Integer minimumOuNull = rs.wasNull() ? null : minimum;
        return new StaffingVerification(
                rs.getLong("id"),
                VerificationState.valueOf(rs.getString("etat")),
                majeurs + mineurs,
                majeurs,
                mineurs,
                rs.getInt("sieges"),
                rs.getTimestamp("lancee_le").toInstant(),
                terminee == null ? null : terminee.toInstant(),
                longOrNull(rs, "duree_secondes"),
                rs.getLong("plafond_secondes"),
                realisableOuNull,
                nonPourvusOuNull,
                longOrNull(rs, "score_dur"),
                regles == null || regles.isBlank() ? List.of() : Arrays.asList(regles.split(",")),
                rs.getString("erreur"),
                StaffingVerificationService.VerificationMethod.valueOf(rs.getString("methode")),
                minimumOuNull);
    }
}
