package dev.sylvain.planning.service.responsable;

import dev.sylvain.planning.service.BoundStatement;
import dev.sylvain.planning.service.JdbcEditionScope;
import dev.sylvain.planning.service.WriteStamp;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.sql.ResultSet;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What each responsable de stand's right is mailed, stand by stand. Keyed by
 * the right and the stand it covers, like {@code habilitation_stand}: the
 * right carries the edition, so no statement here is edition-scoped.
 */
@ApplicationScoped
public class AvisResponsableRepository {

    /** The two switches of one stand of one right, and the stamp of the row; no row reads as both off, unstamped. */
    public record Avis(boolean resume, boolean alerte, Instant modifieLe) {
        static final Avis AUCUN = new Avis(false, false, null);
    }

    private final JdbcEditionScope scope;

    @Inject
    public AvisResponsableRepository(JdbcEditionScope scope) {
        this.scope = scope;
    }

    /** Every row, by {@code habilitationId|standId}. */
    public Map<String, Avis> all() {
        return scope.read("Failed to load the mails of the responsables de stand", connection -> {
            Map<String, Avis> avis = new LinkedHashMap<>();
            try (BoundStatement ps = BoundStatement.prepare(
                            connection,
                            "SELECT habilitation_id, stand_id, resume_actif, alerte_active, modifie_le FROM avis_responsable");
                    ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    avis.put(
                            key(rs.getString("habilitation_id"), rs.getString("stand_id")),
                            new Avis(
                                    rs.getBoolean("resume_actif"),
                                    rs.getBoolean("alerte_active"),
                                    rs.getObject("modifie_le", OffsetDateTime.class)
                                            .toInstant()));
                }
            }
            return avis;
        });
    }

    public static String key(String habilitationId, String standId) {
        return habilitationId + "|" + standId;
    }

    /**
     * Writes the switches under the precondition of issue #362, in the statement itself: a row that
     * exists is replaced only if its stamp is the one the caller read, and an absent one — the
     * caller read none — is only created. Both off is kept as a row: it reads as the absence of one.
     *
     * @return the stamp written, or {@code null} when another session wrote the row first
     */
    public Instant save(String habilitationId, String standId, boolean resume, boolean alerte, Instant expected) {
        return scope.writeAndReturn("Failed to save the mails of a responsable de stand", connection -> {
            try (BoundStatement ps = BoundStatement.prepare(connection, """
                    INSERT INTO avis_responsable (habilitation_id, stand_id, resume_actif, alerte_active)
                    VALUES (?, ?, ?, ?)
                    ON CONFLICT (habilitation_id, stand_id)
                    DO UPDATE SET resume_actif = EXCLUDED.resume_actif,
                    alerte_active = EXCLUDED.alerte_active, modifie_le = now()
                    WHERE CAST(? AS boolean)
                    AND (CAST(? AS timestamptz) IS NULL
                         OR date_trunc('milliseconds', avis_responsable.modifie_le)
                            = date_trunc('milliseconds', CAST(? AS timestamptz)))
                    RETURNING modifie_le""")) {
                ps.setString(habilitationId);
                ps.setString(standId);
                ps.setBoolean(resume);
                ps.setBoolean(alerte);
                WriteStamp.bindPrecondition(ps, expected != null, expected);
                return WriteStamp.writtenOrRefused(ps);
            }
        });
    }
}
