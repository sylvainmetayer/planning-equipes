package dev.sylvain.planning.service.notification;

import dev.sylvain.planning.service.BoundStatement;
import dev.sylvain.planning.service.JdbcEditionScope;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What the scheduled jobs have already sent, and the only thing standing
 * between them and a mailbox full of duplicates.
 *
 * <p><b>The primary key is the mechanism.</b> A job does not ask "have I
 * already done this?" and then act — two runs would both read "no" and both
 * send. It <i>claims</i> the key with an {@code INSERT … ON CONFLICT DO
 * NOTHING} and sends only if the insert wrote a row. The database arbitrates,
 * once, and a crash between the claim and the send costs one missed message
 * rather than a duplicated one — the right way round for a reminder somebody
 * also reads in their espace.</p>
 *
 * <p>Rows carrying a {@code libelle} are also alerts shown on the Notifications
 * screen; the others are pure locks. Either way <b>nothing nominative is
 * stored</b>: an animateur id at most, never a name and never an address —
 * the screen resolves the identity from the referential when it reads (see
 * {@code site/src/docs/installer/rgpd.md}).</p>
 */
@ApplicationScoped
public class JournalNotificationsRepository {

    /** Kinds of scheduled notification, and the shape of the key each one claims. */
    public enum Type {

        /** J-1 reminder (issue #298). Key: {@code animateurId|date}. */
        RAPPEL_VEILLE,

        /**
         * A J-1 reminder that could not leave: no address on the fiche (key
         * {@code animateurId|date}), or a send that failed (the same key
         * followed by {@link JournalNotificationsRepository#FAILURE_SUFFIX}).
         */
        RAPPEL_VEILLE_INJOIGNABLE,

        /**
         * Reminder of a silent animateur (issue #299). Key:
         * {@code animateurId|publicationInstant}, claimed by whichever hand
         * sends — the night's or the organiser's. The night also claims that
         * key followed by {@link JournalNotificationsRepository#NIGHT_ATTEMPT_SUFFIX}:
         * its one attempt per person and per publication, kept when its send
         * fails so that it does not write every hour to a relay that is down.
         */
        RELANCE_CONFIRMATION,

        /**
         * A reminder that could not leave: no address on the fiche (same key
         * as {@link #RELANCE_CONFIRMATION}), a send that failed (that key
         * followed by {@link JournalNotificationsRepository#FAILURE_SUFFIX}), or a reminder the night did
         * not even try, the relay having refused the address at the last send
         * (that key followed by {@code |adresse-refusee}).
         */
        RELANCE_INJOIGNABLE,

        /**
         * The collection of availabilities closes soon and an invited
         * animateur declared nothing. Key: {@code animateurId|fin}, so a
         * window whose end moved may remind again; each day's attempt also
         * claims {@code animateurId|fin|day}, kept when its send fails so the
         * hourly runs do not insist and the next day retries. Its alerts
         * follow the deadline's key: {@link JournalNotificationsRepository#FAILURE_SUFFIX}
         * for a send that failed, {@code |sans-adresse} for a fiche without
         * an address, {@code |adresse-refusee} for an address the relay
         * refused and nobody has corrected since.
         */
        RELANCE_COLLECTE,

        /** A swap request has been waiting too long (issue #300). Key: the demande id. */
        ALERTE_ECHANGE,

        /**
         * A weather alert (ADR 0074). Key: {@code date|PHENOMENON|level} — a
         * stable forecast finds its key taken, a worsening one claims the next
         * level. The levels below are claimed as plain locks.
         */
        METEO_ALERTE,

        /** The weather service has stopped answering. Key: {@code injoignable|first day of the streak}. */
        METEO_INJOIGNABLE,

        /**
         * A person whose 3.x « exclure à la publication » was set aside by the
         * 4.0 migration (V160): they will be written to by the next
         * publication. One row per person, key: the animateur id — written by
         * the migration only, no job raises it.
         */
        EXCLUSION_PUBLICATION_RETIREE,

        /** One summary per responsable account and day (key {@code compte|date}). */
        AVIS_RESPONSABLE_RESUME,

        /** One alert per responsable account and publication (key {@code compte|snapshot}). */
        AVIS_RESPONSABLE_PUBLICATION,

        /** A summary or an alert whose mail did not leave: the alert the organisation reads. */
        AVIS_RESPONSABLE_INJOIGNABLE,

        /**
         * The administrators were told that the edition will be purged (ADR
         * 0145). Key: the day it falls due, so a retention that moved announces
         * again. The row's own date is the start of the thirty days' notice.
         */
        PURGE_ANNONCEE
    }

    /**
     * Appended to a key for the alert of a send that failed. Each alert of a
     * person has a key of its own: the claim drops a second insert on the
     * same key without a word, so a warning raised first — no address yet —
     * would otherwise swallow the failure alert of the send that followed.
     */
    public static final String FAILURE_SUFFIX = "|echec";

    /** Appended to a {@link Type#RELANCE_CONFIRMATION} key for the night's own attempt. */
    public static final String NIGHT_ATTEMPT_SUFFIX = "|nuit";

    /** Severity of an alert, matching what the recent messages of the home screen already displays. */
    public enum Severite {
        INFO,
        WARNING,
        ALERTE
    }

    /** One alert of the recent messages of the home screen, newest first. */
    public record Alerte(
            String type, String cle, Instant declencheLe, String libelle, String severite, String animateurId) {}

    private final JdbcEditionScope scope;

    @Inject
    public JournalNotificationsRepository(JdbcEditionScope scope) {
        this.scope = scope;
    }

    /**
     * Claims {@code cle} for {@code type}, without leaving anything on the
     * recent messages of the home screen — the plain idempotence lock.
     *
     * @return true when this call is the one that claimed it, and therefore the
     *         one that must send
     */
    public boolean claim(Type type, String cle, String animateurId) {
        return claim(type, cle, animateurId, null, null);
    }

    /**
     * Same claim, plus the sentence the recent messages of the home screen shows.
     *
     * @param libelle written for an organiser and <b>never nominative</b>: it
     *                is stored, so it says what happened, and the identity —
     *                when there is one — travels as {@code animateurId}
     */
    public boolean claim(Type type, String cle, String animateurId, String libelle, Severite severite) {
        return scope.writeAndReturn("Failed to record a scheduled notification", connection -> {
            try (BoundStatement ps = scope.prepare(connection, """
                    INSERT INTO notification_planifiee (edition_id, type, cle, declenche_le, libelle,
                    severite, animateur_id)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT (edition_id, type, cle) DO NOTHING""")) {
                ps.setString(type.name());
                ps.setString(cle);
                ps.setTimestamp(Timestamp.from(Instant.now()));
                ps.setString(libelle);
                ps.setString(severite == null ? null : severite.name());
                ps.setString(animateurId);
                return ps.executeUpdate() == 1;
            }
        });
    }

    /** When {@code cle} was claimed for {@code type}, or empty when nobody has. */
    public java.util.Optional<Instant> claimedAt(Type type, String cle) {
        return scope.read("Failed to read a scheduled notification", connection -> {
            try (BoundStatement ps = scope.prepare(
                    connection,
                    "SELECT declenche_le FROM notification_planifiee WHERE edition_id = ? AND type = ? AND cle = ?")) {
                ps.setString(type.name());
                ps.setString(cle);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next()
                            ? java.util.Optional.of(
                                    rs.getTimestamp("declenche_le").toInstant())
                            : java.util.Optional.<Instant>empty();
                }
            }
        });
    }

    /**
     * Gives {@code cle} back, so that the work it reserved can be attempted
     * again. For the one case where the claim was taken and the send did not
     * happen: holding the key then would mean nobody ever retries, neither the
     * hand (refused as already reminded) nor the night (which writes only to
     * the people it has no row for).
     *
     * <p>Not a general-purpose delete: a claim is released by the very call
     * that took it, in the failure path it opened — with one exception, the
     * night's own attempt at a reminder, which a later run gives back when it
     * finds the address refused, so that the edit of the fiche finds the
     * night ready to write again.</p>
     */
    public void release(Type type, String cle) {
        scope.write("Failed to release a scheduled notification", connection -> {
            try (BoundStatement ps = scope.prepare(
                    connection, "DELETE FROM notification_planifiee WHERE edition_id = ? AND type = ? AND cle = ?")) {
                ps.setString(type.name());
                ps.setString(cle);
                ps.executeUpdate();
            }
        });
    }

    /**
     * The alerts of this edition, newest first, capped <b>per type</b> so that
     * one noisy kind cannot starve another.
     *
     * <p>A flat « newest N » was wrong, not merely imprecise. An edition with
     * twenty addressless fiches raises twenty {@code RAPPEL_VEILLE_INJOIGNABLE}
     * rows <i>every evening</i>, so within a few days they fill any global cap
     * and push the {@code ALERTE_ECHANGE} rows off the screen — the only ones
     * that ask the admin for a <b>decision</b>, and whose only way out is this
     * very screen. The window function gives each type its own quota; the
     * merged result is still read newest-first.</p>
     */
    public List<Alerte> alertes(int limite) {
        String sql = """
                    SELECT type, cle, declenche_le, libelle, severite, animateur_id
                    FROM (
                        SELECT type, cle, declenche_le, libelle, severite, animateur_id,
                               ROW_NUMBER() OVER (PARTITION BY type ORDER BY declenche_le DESC) AS rang
                        FROM notification_planifiee
                        WHERE edition_id = ? AND libelle IS NOT NULL
                    ) classees
                    WHERE rang <= ?
                    ORDER BY declenche_le DESC""";
        return scope.read("Failed to load the scheduled notification alerts", connection -> {
            try (BoundStatement ps = scope.prepare(connection, sql)) {
                ps.setInt(limite);
                try (ResultSet rs = ps.executeQuery()) {
                    List<Alerte> alertes = new ArrayList<>();
                    while (rs.next()) {
                        alertes.add(new Alerte(
                                rs.getString("type"),
                                rs.getString("cle"),
                                instant(rs.getTimestamp("declenche_le")),
                                rs.getString("libelle"),
                                rs.getString("severite"),
                                rs.getString("animateur_id")));
                    }
                    return alertes;
                }
            }
        });
    }

    private static Instant instant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }

    /**
     * When each animateur was last the subject of a {@code type} row — the
     * night's reminder sent, or the one it could not send. What the Diffuser
     * table reads as « rappel de la veille » and « relance », per person, with
     * no identity stored: the id is joined to the referential by the reader.
     */
    public Map<String, Instant> lastByAnimateur(Type type) {
        String sql = """
                SELECT animateur_id, MAX(declenche_le) AS dernier
                FROM notification_planifiee
                WHERE edition_id = ? AND type = ? AND animateur_id IS NOT NULL
                GROUP BY animateur_id""";
        return scope.read("Failed to load the scheduled notifications per animateur", connection -> {
            try (BoundStatement ps = scope.prepare(connection, sql)) {
                ps.setString(type.name());
                try (ResultSet rs = ps.executeQuery()) {
                    Map<String, Instant> derniers = new HashMap<>();
                    while (rs.next()) {
                        Timestamp dernier = rs.getTimestamp("dernier");
                        if (dernier != null) {
                            derniers.put(rs.getString("animateur_id"), dernier.toInstant());
                        }
                    }
                    return derniers;
                }
            }
        });
    }
}
