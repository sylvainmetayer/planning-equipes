package dev.sylvain.planning.service.publication;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.sylvain.planning.service.JdbcEditionScope;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * The {@code publication_planifiee} rows: the send of a publication that was
 * captured now and tells people later.
 *
 * <p><b>Claimed, not checked.</b> Every transition out of {@code EN_ATTENTE} is
 * one {@code UPDATE … WHERE etat = 'EN_ATTENTE' RETURNING}: of two sweeps (or a
 * sweep and « Envoyer maintenant ») racing for the same row, the database lets
 * exactly one see it, which is what keeps a planned send from leaving twice.</p>
 */
@ApplicationScoped
public class PublicationPlanifieeRepository {

    /** Where a planned send stands. */
    public enum Etat {
        EN_ATTENTE,
        EN_COURS,
        ENVOYEE,
        ANNULEE,
        /** Overdue by more than the grace period (the server was down): signalled, never sent. */
        MANQUEE,
        /** The edition was no longer the active one at the time: nothing left. */
        EDITION_INACTIVE,
        /** Everybody concerned had been told by then. */
        SANS_OBJET
    }

    /**
     * One planned send.
     *
     * @param cibles the only people to write to, {@code null} for everybody concerned
     * @param envoyes how many people were written to, {@code null} until it left
     * @param echecs how many mails did not leave, {@code null} until it left
     */
    public record Planifiee(
            long id,
            long snapshotId,
            Instant envoyerLe,
            @Schema(nullable = true) List<String> cibles,
            Etat etat,
            @Schema(nullable = true) Integer envoyes,
            @Schema(nullable = true) Integer echecs,
            Instant etatLe) {}

    private static final String COLUMNS = "id, snapshot_id, envoyer_le, cibles, etat, envoyes, echecs, etat_le";

    private final JdbcEditionScope scope;

    private final ObjectMapper mapper;

    @Inject
    public PublicationPlanifieeRepository(JdbcEditionScope scope, ObjectMapper mapper) {
        this.scope = scope;
        this.mapper = mapper;
    }

    /** The latest planned send of this edition: the pending one if there is one, else the last that was. */
    public Optional<Planifiee> latest() {
        return scope.read("Failed to read the planned publication", connection -> {
            try (PreparedStatement ps = scope.prepareScoped(
                            connection,
                            "SELECT " + COLUMNS
                                    + " FROM publication_planifiee WHERE edition_id = ? ORDER BY id DESC LIMIT 1");
                    ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(read(rs)) : Optional.<Planifiee>empty();
            }
        });
    }

    /**
     * Plans the send, or moves the one already waiting: a second planning
     * before the time keeps one send, with the new time, the new targets and
     * the version just captured.
     */
    public void planify(long snapshotId, Instant envoyerLe, List<String> cibles) {
        String json = cibles == null || cibles.isEmpty() ? null : write(cibles);
        scope.write("Failed to plan the publication", connection -> {
            try (PreparedStatement ps = scope.prepareScoped(connection, """
                    INSERT INTO publication_planifiee (edition_id, snapshot_id, envoyer_le, cibles, etat)
                    VALUES (?, ?, ?, ?, 'EN_ATTENTE')
                    ON CONFLICT (edition_id) WHERE etat = 'EN_ATTENTE'
                    DO UPDATE SET snapshot_id = EXCLUDED.snapshot_id, envoyer_le = EXCLUDED.envoyer_le,
                                  cibles = EXCLUDED.cibles, etat_le = now()""")) {
                ps.setLong(2, snapshotId);
                ps.setTimestamp(3, Timestamp.from(envoyerLe));
                ps.setString(4, json);
                ps.executeUpdate();
            }
        });
    }

    /**
     * Takes the pending send whose time has come — or, when {@code force}, the
     * pending one whatever its time (« Envoyer maintenant »). A claim left
     * {@code EN_COURS} by a server that died is taken again once it is older
     * than {@code staleBefore}: who was already written to is moved out of the
     * recipients by their marker, so a resumed send writes to nobody twice.
     */
    public Optional<Planifiee> claim(Instant now, boolean force, Instant staleBefore) {
        // One row at a time, the pending one first: claiming a stale row and the pending one together
        // would carry out only one of them and leave the other frozen until it went stale in its turn.
        // The row is locked by the sub-select, which is not correlated to the updated row: it is evaluated
        // once, where a correlated one would skip the row this very statement just updated and take the next.
        // A second claim waits for the lock, then reads the conditions again and finds the row no longer matches.
        String sql = "UPDATE publication_planifiee p SET etat = 'EN_COURS', etat_le = now() "
                + "WHERE p.edition_id = ? AND p.id = (SELECT c.id FROM publication_planifiee c "
                + "WHERE c.edition_id = ? AND ((c.etat = 'EN_ATTENTE' AND (? OR c.envoyer_le <= ?)) "
                + "OR (c.etat = 'EN_COURS' AND c.etat_le < ?)) "
                + "ORDER BY (c.etat = 'EN_ATTENTE') DESC, c.id LIMIT 1 FOR UPDATE) RETURNING "
                + COLUMNS;
        return scope.writeAndReturn("Failed to claim the planned publication", connection -> {
            try (PreparedStatement ps = scope.prepareScoped(connection, sql)) {
                ps.setString(2, scope.editionId());
                ps.setBoolean(3, force);
                ps.setTimestamp(4, Timestamp.from(now));
                ps.setTimestamp(5, Timestamp.from(staleBefore));
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(read(rs)) : Optional.<Planifiee>empty();
                }
            }
        });
    }

    /**
     * Closes a claimed send. The state and the counts are an enum and boxed
     * integers, written into the statement so that the edition stays its first
     * placeholder.
     */
    public void finish(long id, Etat etat, Integer envoyes, Integer echecs) {
        String sql = "UPDATE publication_planifiee SET etat = '" + etat.name() + "', envoyes = "
                + (envoyes == null ? "NULL" : envoyes.toString()) + ", echecs = "
                + (echecs == null ? "NULL" : echecs.toString()) + ", etat_le = now() "
                + "WHERE edition_id = ? AND id = ?";
        scope.write("Failed to close the planned publication", connection -> {
            try (PreparedStatement ps = scope.prepareScoped(connection, sql)) {
                ps.setLong(2, id);
                ps.executeUpdate();
            }
        });
    }

    /** Withdraws the pending send. @return whether there was one */
    public boolean cancel() {
        return transition("ANNULEE", null, null) > 0;
    }

    /**
     * Closes, as {@code EDITION_INACTIVE}, the pending send whose time has
     * come in an edition that is no longer the active one — and the claim a
     * server left {@code EN_COURS} before {@code staleBefore}, which nobody
     * would ever take again there.
     */
    public int cancelDueOfInactiveEdition(Instant now, Instant staleBefore) {
        return transition("EDITION_INACTIVE", now, staleBefore);
    }

    private int transition(String etat, Instant now, Instant staleBefore) {
        String sql = "UPDATE publication_planifiee SET etat = '" + etat + "', etat_le = now() "
                + "WHERE edition_id = ? AND "
                + (now == null
                        ? "etat = 'EN_ATTENTE'"
                        : "((etat = 'EN_ATTENTE' AND envoyer_le <= ?) OR (etat = 'EN_COURS' AND etat_le < ?))");
        return scope.writeAndReturn("Failed to close the planned publication", connection -> {
            try (PreparedStatement ps = scope.prepareScoped(connection, sql)) {
                if (now != null) {
                    ps.setTimestamp(2, Timestamp.from(now));
                    ps.setTimestamp(3, Timestamp.from(staleBefore));
                }
                return ps.executeUpdate();
            }
        });
    }

    private Planifiee read(ResultSet rs) throws SQLException {
        String cibles = rs.getString("cibles");
        return new Planifiee(
                rs.getLong("id"),
                rs.getLong("snapshot_id"),
                rs.getTimestamp("envoyer_le").toInstant(),
                cibles == null ? null : parse(cibles),
                Etat.valueOf(rs.getString("etat")),
                (Integer) rs.getObject("envoyes"),
                (Integer) rs.getObject("echecs"),
                rs.getTimestamp("etat_le").toInstant());
    }

    private String write(List<String> cibles) {
        try {
            return mapper.writeValueAsString(cibles);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to write the targets of a planned publication", e);
        }
    }

    private List<String> parse(String json) {
        try {
            return mapper.readValue(json, new TypeReference<List<String>>() {});
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to read the targets of a planned publication", e);
        }
    }
}
