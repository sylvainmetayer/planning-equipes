package dev.sylvain.planning.service.push;

import dev.sylvain.planning.service.JdbcEditionScope;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * The outcome of every push notification ({@code envoi_push}), as {@code
 * envoi_mail} records the mails: the person by id, the fact announced, the
 * state, the category of a failure, the date. <b>Never</b> the address of the
 * device, the content, nor what the push service answered — that sentence
 * routinely quotes the address.
 *
 * <p>Kept as long as the history ({@code JOURNAL_RETENTION}): the nightly sweep
 * drops older rows across every edition, and an edition's rows go with it.</p>
 */
@ApplicationScoped
public class PushDeliveryRepository {

    /** How a notification to one device ended. */
    public enum Status {
        ENVOYE,
        /** The service said the subscription is gone: it was deleted. */
        EXPIRE,
        ECHEC
    }

    /** Why a push failed, as one short code an operator can act on. */
    public enum Failure {
        TEMPORAIRE,
        REFUSE,
        ADRESSE_INTERDITE,
        ILLISIBLE
    }

    /** One recorded outcome. */
    public record Delivery(String animateurId, PushKind kind, Status status, Failure failure, Instant sentAt) {}

    private final JdbcEditionScope scope;

    @Inject
    public PushDeliveryRepository(JdbcEditionScope scope) {
        this.scope = scope;
    }

    public void record(String animateurId, PushKind kind, Status status, Failure failure) {
        scope.write("Failed to record a push delivery", connection -> {
            try (PreparedStatement ps = scope.prepareScoped(connection, """
                    INSERT INTO envoi_push (edition_id, animateur_id, type, statut, categorie_echec)
                    VALUES (?, ?, ?, ?, ?)""")) {
                ps.setString(2, animateurId);
                ps.setString(3, kind.name());
                ps.setString(4, status.name());
                ps.setString(5, failure == null ? null : failure.name());
                ps.executeUpdate();
            }
        });
    }

    /** The outcomes recorded for one person, most recent first. */
    public List<Delivery> ofAnimateur(String animateurId) {
        return scope.read("Failed to read the push deliveries", connection -> {
            List<Delivery> found = new ArrayList<>();
            try (PreparedStatement ps = scope.prepareScoped(connection, """
                    SELECT animateur_id, type, statut, categorie_echec, envoye_le FROM envoi_push
                    WHERE edition_id = ? AND animateur_id = ? ORDER BY envoye_le DESC, id DESC""")) {
                ps.setString(2, animateurId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String failure = rs.getString("categorie_echec");
                        found.add(new Delivery(
                                rs.getString("animateur_id"),
                                PushKind.valueOf(rs.getString("type")),
                                Status.valueOf(rs.getString("statut")),
                                failure == null ? null : Failure.valueOf(failure),
                                rs.getTimestamp("envoye_le").toInstant()));
                    }
                }
            }
            return found;
        });
    }

    /**
     * Drops the rows older than {@code cutoff}, across every edition at once —
     * not edition-scoped, for the reason of {@code MailDeliveryRepository.purgeBefore}.
     */
    public int purgeBefore(Instant cutoff) {
        return scope.writeAndReturn("Failed to purge the push deliveries", connection -> {
            try (PreparedStatement ps = connection.prepareStatement("DELETE FROM envoi_push WHERE envoye_le < ?")) {
                ps.setTimestamp(1, Timestamp.from(cutoff));
                return ps.executeUpdate();
            }
        });
    }
}
