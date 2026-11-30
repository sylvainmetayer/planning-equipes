package dev.sylvain.planning.service.message;

import dev.sylvain.planning.service.JdbcEditionScope;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * The {@code message_equipe} rows: one per message the organisation sent, and,
 * for the ones it asked to keep on show, the « mot de l'organisation » the
 * espace puts at the top of every page of the people it was addressed to until its date.
 *
 * <p>The journal part — when, to whom (a scope, never a list), how many, how it
 * went — is kept as long as the edition. The words are not: {@link
 * #purgeWords(LocalDate)} empties them the day after their last day, and a
 * message sent with no date keeps none at all.</p>
 */
@ApplicationScoped
public class MessageEquipeRepository {

    /**
     * One line of the journal of sends: state only, never what was said.
     *
     * @param valeur the date, stand or category the scope narrows to
     * @param envoyes how many left; {@code null} while the send is still under way
     */
    public record Envoi(
            long id,
            Instant envoyeLe,
            String perimetre,
            @Schema(nullable = true) String valeur,
            int destinataires,
            @Schema(nullable = true) Integer envoyes,
            @Schema(nullable = true) Integer sansEmail,
            @Schema(nullable = true) Integer echecs,
            @Schema(nullable = true) LocalDate motJusquAu) {}

    /** The words kept on show in the espace. */
    public record Mot(String objet, String texte, LocalDate jusquAu) {}

    private final JdbcEditionScope scope;

    @Inject
    public MessageEquipeRepository(JdbcEditionScope scope) {
        this.scope = scope;
    }

    /**
     * Claims a send under its key: the first call inserts and gets the row id,
     * a second call with the same key (a double click) gets nothing and must
     * not send. The words go in with it, when a date was chosen.
     */
    public Optional<Long> claim(String cle, String perimetre, String valeur, int destinataires, Mot mot) {
        return scope.writeAndReturn("Failed to claim the team message", connection -> {
            try (PreparedStatement ps = scope.prepareScoped(connection, """
                    INSERT INTO message_equipe (edition_id, cle, perimetre, valeur, destinataires,
                                                mot_sujet, mot_texte, mot_jusqu_au)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT (edition_id, cle) DO NOTHING
                    RETURNING id""")) {
                ps.setString(2, cle);
                ps.setString(3, perimetre);
                ps.setString(4, valeur);
                ps.setInt(5, destinataires);
                ps.setString(6, mot == null ? null : mot.objet());
                ps.setString(7, mot == null ? null : mot.texte());
                ps.setDate(8, mot == null ? null : Date.valueOf(mot.jusquAu()));
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(rs.getLong(1)) : Optional.<Long>empty();
                }
            }
        });
    }

    /** Records how the send went. */
    public void finish(long id, int envoyes, int sansEmail, int echecs) {
        scope.write("Failed to close the team message", connection -> {
            try (PreparedStatement ps = scope.prepareScoped(
                    connection,
                    "UPDATE message_equipe SET envoyes = " + envoyes + ", sans_email = " + sansEmail + ", echecs = "
                            + echecs + " WHERE edition_id = ? AND id = ?")) {
                ps.setLong(2, id);
                ps.executeUpdate();
            }
        });
    }

    /** The journal, newest first. */
    public List<Envoi> journal() {
        return scope.read("Failed to read the team messages", connection -> {
            try (PreparedStatement ps = scope.prepareScoped(connection, """
                            SELECT id, envoye_le, perimetre, valeur, destinataires, envoyes, sans_email, echecs,
                                   mot_jusqu_au
                            FROM message_equipe WHERE edition_id = ? ORDER BY id DESC LIMIT 100""");
                    ResultSet rs = ps.executeQuery()) {
                List<Envoi> envois = new ArrayList<>();
                while (rs.next()) {
                    Date jusquAu = rs.getDate("mot_jusqu_au");
                    envois.add(new Envoi(
                            rs.getLong("id"),
                            rs.getTimestamp("envoye_le").toInstant(),
                            rs.getString("perimetre"),
                            rs.getString("valeur"),
                            rs.getInt("destinataires"),
                            (Integer) rs.getObject("envoyes"),
                            (Integer) rs.getObject("sans_email"),
                            (Integer) rs.getObject("echecs"),
                            jusquAu == null ? null : jusquAu.toLocalDate()));
                }
                return envois;
            }
        });
    }

    /** Writes down who a message with words was addressed to: the people whose espace shows them. */
    public void recordRecipients(long messageId, List<String> animateurIds) {
        scope.write("Failed to record the recipients of the team message", connection -> {
            try (PreparedStatement ps = scope.prepareScoped(connection, """
                    INSERT INTO message_equipe_destinataire (edition_id, message_id, animateur_id)
                    VALUES (?, ?, ?) ON CONFLICT DO NOTHING""")) {
                for (String animateurId : animateurIds) {
                    ps.setLong(2, messageId);
                    ps.setString(3, animateurId);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        });
    }

    /**
     * The words on show for {@code animateurId} on {@code today}: the latest message they were a
     * recipient of whose last day has not passed.
     */
    public Optional<Mot> wordOn(LocalDate today, String animateurId) {
        return scope.read("Failed to read the word of the organisation", connection -> {
            try (PreparedStatement ps = scope.prepareScoped(connection, """
                    SELECT m.mot_sujet, m.mot_texte, m.mot_jusqu_au FROM message_equipe m
                    WHERE m.edition_id = ? AND m.mot_texte IS NOT NULL AND m.mot_jusqu_au >= ?
                      AND EXISTS (SELECT 1 FROM message_equipe_destinataire d
                                  WHERE d.edition_id = m.edition_id AND d.message_id = m.id AND d.animateur_id = ?)
                    ORDER BY m.id DESC LIMIT 1""")) {
                ps.setDate(2, Date.valueOf(today));
                ps.setString(3, animateurId);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next()
                            ? Optional.of(new Mot(
                                    rs.getString("mot_sujet"),
                                    rs.getString("mot_texte"),
                                    rs.getDate("mot_jusqu_au").toLocalDate()))
                            : Optional.<Mot>empty();
                }
            }
        });
    }

    /** Empties the words whose last day is before {@code today}. @return how many messages were emptied */
    public int purgeWords(LocalDate today) {
        return scope.writeAndReturn("Failed to purge the words of the organisation", connection -> {
            try (PreparedStatement gone = scope.prepareScoped(connection, """
                    DELETE FROM message_equipe_destinataire d USING message_equipe m
                    WHERE d.edition_id = ? AND m.edition_id = d.edition_id AND m.id = d.message_id
                      AND m.mot_texte IS NOT NULL AND m.mot_jusqu_au < ?""")) {
                gone.setDate(2, Date.valueOf(today));
                gone.executeUpdate();
            }
            try (PreparedStatement ps = scope.prepareScoped(connection, """
                    UPDATE message_equipe SET mot_sujet = NULL, mot_texte = NULL
                    WHERE edition_id = ? AND mot_texte IS NOT NULL AND mot_jusqu_au < ?""")) {
                ps.setDate(2, Date.valueOf(today));
                return ps.executeUpdate();
            }
        });
    }
}
