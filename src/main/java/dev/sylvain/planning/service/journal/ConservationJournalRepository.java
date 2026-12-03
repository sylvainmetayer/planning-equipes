package dev.sylvain.planning.service.journal;

import dev.sylvain.planning.service.BoundStatement;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;

/**
 * The {@code journal_conservation} table: what the application purged or
 * pseudonymised, one line per operation, append-only, read newest first.
 *
 * <p>Instance-wide and outside any edition, like {@code journal_connexion}:
 * the line saying an edition was purged must outlive it, so no key points at
 * {@code edition} and the table is neither partitioned nor purged. It carries
 * <b>no name and no address</b> — the nature, the moment, counts and an id.</p>
 */
@ApplicationScoped
public class ConservationJournalRepository {

    /** Hard ceiling on one page: a screen, not an export. */
    static final int LIMITE_MAX = 200;

    private final DataSource dataSource;

    @Inject
    public ConservationJournalRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /**
     * Appends one line.
     *
     * @param objetId   the edition or account concerned, an identifier, never a name
     * @param detail    the counts table by table, as a JSON object — or {@code null}
     * @param compteId  the account that asked, when a person did; {@code null} for the application itself
     */
    public void append(ConservationNature nature, String objetId, int nombreObjets, String detail, String compteId) {
        try (Connection connection = dataSource.getConnection();
                BoundStatement ps = BoundStatement.prepare(
                        connection,
                        "INSERT INTO journal_conservation (survenu_le, nature, objet_id, nombre_objets, detail, compte_id)"
                                + " VALUES (?, ?, ?, ?, ?::jsonb, ?)")) {
            ps.setTimestamp(Timestamp.from(Instant.now()));
            ps.setString(nature.name());
            ps.setString(objetId);
            ps.setInt(nombreObjets);
            if (detail == null) {
                ps.setNull(Types.VARCHAR);
            } else {
                ps.setString(detail);
            }
            ps.setString(compteId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to record a conservation operation", e);
        }
    }

    /** One line of the journal; {@code nature} is a {@link ConservationNature} name, kept a string so a newer one still reads. */
    public record Line(
            long id,
            Instant survenuLe,
            String nature,
            String objetId,
            int nombreObjets,
            String detail,
            String compteId) {}

    /** The {@code limite} most recent lines, newest first. */
    public List<Line> recent(int limite) {
        try (Connection connection = dataSource.getConnection();
                BoundStatement ps = BoundStatement.prepare(connection, """
                                SELECT id, survenu_le, nature, objet_id, nombre_objets, detail::text AS detail, compte_id
                                FROM journal_conservation
                                ORDER BY survenu_le DESC, id DESC
                                LIMIT ?""")) {
            ps.setInt(Math.clamp(limite, 1, LIMITE_MAX));
            try (ResultSet rs = ps.executeQuery()) {
                List<Line> lines = new ArrayList<>();
                while (rs.next()) {
                    lines.add(new Line(
                            rs.getLong("id"),
                            rs.getTimestamp("survenu_le").toInstant(),
                            rs.getString("nature"),
                            rs.getString("objet_id"),
                            rs.getInt("nombre_objets"),
                            rs.getString("detail"),
                            rs.getString("compte_id")));
                }
                return lines;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to read the conservation journal", e);
        }
    }
}
