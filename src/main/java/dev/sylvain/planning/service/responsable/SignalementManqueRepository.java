package dev.sylvain.planning.service.responsable;

import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.JdbcEditionScope;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

/**
 * SQL of the « il manque quelqu'un » reports ({@code signalement_manque}), every
 * statement scoped through {@link JdbcEditionScope}. « One open report per
 * shift » is the database's rule, a partial unique index.
 */
@ApplicationScoped
public class SignalementManqueRepository {

    /** One report: a shift of a stand, never a person. */
    public record Manque(long id, String standId, LocalDateTime debut, LocalDateTime fin, Instant signaleLe) {}

    private static final String SELECT_OUVERTS = """
            SELECT id, stand_id, debut, fin, signale_le
            FROM signalement_manque
            WHERE edition_id = ? AND traite_le IS NULL
            ORDER BY debut, signale_le, id""";

    private static final String INSERT = """
            INSERT INTO signalement_manque (edition_id, stand_id, debut, fin)
            VALUES (?, ?, ?, ?)
            ON CONFLICT DO NOTHING
            RETURNING id""";

    private final JdbcEditionScope scope;

    @Inject
    public SignalementManqueRepository(JdbcEditionScope scope) {
        this.scope = scope;
    }

    /** The reports nobody settled yet, by shift then by arrival. */
    public List<Manque> open() {
        return scope.read("Failed to read the missing-person reports", connection -> {
            List<Manque> manques = new ArrayList<>();
            try (PreparedStatement ps = scope.prepareScoped(connection, SELECT_OUVERTS);
                    ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    manques.add(new Manque(
                            rs.getLong("id"),
                            rs.getString("stand_id"),
                            rs.getObject("debut", LocalDateTime.class),
                            rs.getObject("fin", LocalDateTime.class),
                            rs.getObject("signale_le", OffsetDateTime.class).toInstant()));
                }
            }
            return manques;
        });
    }

    /** @throws BusinessError.Conflict when the shift already has an open report */
    public long insert(String standId, LocalDateTime debut, LocalDateTime fin) {
        Long id = scope.writeAndReturn("Failed to record a missing-person report", connection -> {
            try (PreparedStatement ps = scope.prepareScoped(connection, INSERT)) {
                ps.setString(2, standId);
                ps.setObject(3, debut);
                ps.setObject(4, fin);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getLong(1) : null;
                }
            }
        });
        if (id == null) {
            throw new BusinessError.Conflict(
                    "Un manque est déjà signalé sur cette vacation : l'organisation l'a reçu.");
        }
        return id;
    }

    /** Files an open report; {@code false} when it does not exist or was already settled. */
    public boolean settle(long id, Instant le) {
        return scope.writeAndReturn("Failed to settle a missing-person report", connection -> {
            // Not prepareScoped: the SET clause claims the first placeholder.
            try (PreparedStatement ps = connection.prepareStatement("""
                    UPDATE signalement_manque SET traite_le = ?
                    WHERE edition_id = ? AND id = ? AND traite_le IS NULL""")) {
                ps.setObject(1, le.atOffset(ZoneOffset.UTC));
                ps.setString(2, scope.editionId());
                ps.setLong(3, id);
                return ps.executeUpdate() > 0;
            }
        });
    }
}
