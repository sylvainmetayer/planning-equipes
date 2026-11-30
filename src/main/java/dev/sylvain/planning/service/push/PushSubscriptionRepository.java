package dev.sylvain.planning.service.push;

import dev.sylvain.planning.service.JdbcEditionScope;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;

/**
 * The push subscriptions of the edition ({@code abonnement_push}), exactly as
 * stored: the address and the two keys of a device arrive already encrypted,
 * and leave encrypted. This class never sees a clear address, so nothing here
 * can log one; {@link PushService} is the only place that holds the key.
 *
 * <p>One row per device. {@code empreinte} — the SHA-256 of the address — is
 * unique in the edition: a device that registers again is the same row, and a
 * device lent to somebody else changes hands rather than being notified twice.
 * Never dumped, never exported, never copied by a duplication; the row goes
 * with its fiche and its edition by cascade.</p>
 */
@ApplicationScoped
public class PushSubscriptionRepository {

    /** A stored subscription, encrypted. */
    public record Stored(long id, String animateurId, String encryptedAddress, String encryptedKeys) {}

    private final JdbcEditionScope scope;

    @Inject
    public PushSubscriptionRepository(JdbcEditionScope scope) {
        this.scope = scope;
    }

    /**
     * Registers a device, or re-registers it. Refused (returns {@code false}) when this person already
     * holds {@code cap} <em>other</em> devices: the device being registered again never counts against it.
     */
    public boolean save(
            String animateurId, String fingerprint, String encryptedAddress, String encryptedKeys, int cap) {
        return scope.writeAndReturn("Failed to register a push subscription", connection -> {
            try (PreparedStatement count = scope.prepareScoped(connection, """
                    SELECT count(*) FROM abonnement_push
                    WHERE edition_id = ? AND animateur_id = ? AND empreinte <> ?""")) {
                count.setString(2, animateurId);
                count.setString(3, fingerprint);
                try (ResultSet rs = count.executeQuery()) {
                    rs.next();
                    if (rs.getInt(1) >= cap) {
                        return false;
                    }
                }
            }
            try (PreparedStatement ps = scope.prepareScoped(connection, """
                    INSERT INTO abonnement_push (edition_id, animateur_id, empreinte, adresse_chiffree, cles_chiffrees)
                    VALUES (?, ?, ?, ?, ?)
                    ON CONFLICT (edition_id, empreinte) DO UPDATE
                    SET animateur_id = EXCLUDED.animateur_id,
                        adresse_chiffree = EXCLUDED.adresse_chiffree,
                        cles_chiffrees = EXCLUDED.cles_chiffrees""")) {
                ps.setString(2, animateurId);
                ps.setString(3, fingerprint);
                ps.setString(4, encryptedAddress);
                ps.setString(5, encryptedKeys);
                ps.executeUpdate();
            }
            return true;
        });
    }

    /** The devices of one person, oldest first. */
    public List<Stored> ofAnimateur(String animateurId) {
        return scope.read("Failed to read the push subscriptions", connection -> {
            List<Stored> found = new ArrayList<>();
            try (PreparedStatement ps = scope.prepareScoped(connection, """
                    SELECT id, animateur_id, adresse_chiffree, cles_chiffrees FROM abonnement_push
                    WHERE edition_id = ? AND animateur_id = ? ORDER BY id""")) {
                ps.setString(2, animateurId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        found.add(new Stored(
                                rs.getLong("id"),
                                rs.getString("animateur_id"),
                                rs.getString("adresse_chiffree"),
                                rs.getString("cles_chiffrees")));
                    }
                }
            }
            return found;
        });
    }

    public int count(String animateurId) {
        return scope.read("Failed to count the push subscriptions", connection -> {
            try (PreparedStatement ps = scope.prepareScoped(
                    connection, "SELECT count(*) FROM abonnement_push WHERE edition_id = ? AND animateur_id = ?")) {
                ps.setString(2, animateurId);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    return rs.getInt(1);
                }
            }
        });
    }

    /** Withdraws one device of this person — never somebody else's with the same fingerprint. */
    public boolean remove(String animateurId, String fingerprint) {
        return scope.writeAndReturn("Failed to withdraw a push subscription", connection -> {
            try (PreparedStatement ps = scope.prepareScoped(
                    connection,
                    "DELETE FROM abonnement_push WHERE edition_id = ? AND animateur_id = ? AND empreinte = ?")) {
                ps.setString(2, animateurId);
                ps.setString(3, fingerprint);
                return ps.executeUpdate() > 0;
            }
        });
    }

    /** Drops a subscription the push service said no longer exists, or that cannot be read. */
    public void delete(long id) {
        scope.write("Failed to delete a push subscription", connection -> {
            try (PreparedStatement ps =
                    scope.prepareScoped(connection, "DELETE FROM abonnement_push WHERE edition_id = ? AND id = ?")) {
                ps.setLong(2, id);
                ps.executeUpdate();
            }
        });
    }
}
