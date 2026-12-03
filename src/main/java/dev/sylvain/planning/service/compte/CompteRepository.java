package dev.sylvain.planning.service.compte;

import dev.sylvain.planning.service.BoundStatement;
import dev.sylvain.planning.service.JdbcEditionScope;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * The {@code compte} and {@code habilitation} tables. Deliberately not
 * edition-scoped — one account serves every edition, and a right's edition is
 * the scope it grants, not a partition (see
 * {@code IsolationEditionStructurelleTest.TABLES_HORS_EDITION}) — hence plain
 * {@code BoundStatement.prepare} rather than {@code scope.prepare}.
 *
 * <p>No statement here deletes an account or a right: accounts are deactivated
 * and rights withdrawn, so the history keeps meaning something. The one erasure
 * is {@link #pseudonymiseDeactivatedBefore}, which empties the identity of the
 * row and keeps the row.</p>
 */
@ApplicationScoped
public class CompteRepository {

    private static final String SELECT_COMPTE =
            "SELECT id, email, nom, cree_le, derniere_connexion_le, desactive_le, desactive_par,"
                    + " mot_de_passe_hash IS NOT NULL AS mot_de_passe_defini,"
                    + " EXISTS (SELECT 1 FROM compte_totp t WHERE t.compte_id = compte.id) AS totp_actif FROM compte";

    private final JdbcEditionScope scope;

    @Inject
    public CompteRepository(JdbcEditionScope scope) {
        this.scope = scope;
    }

    public List<Compte> list() {
        return scope.read("Failed to list the accounts", connection -> {
            Map<String, List<Habilitation>> habilitations = habilitations(connection, null);
            List<Compte> comptes = new ArrayList<>();
            try (BoundStatement ps = BoundStatement.prepare(connection, SELECT_COMPTE + " ORDER BY lower(email)");
                    ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    comptes.add(compte(rs, habilitations));
                }
            }
            return comptes;
        });
    }

    public Optional<Compte> findById(String id) {
        return find(SELECT_COMPTE + " WHERE id = ?", id);
    }

    public Optional<Compte> findByEmail(String email) {
        return find(SELECT_COMPTE + " WHERE lower(email) = lower(?)", email);
    }

    public Optional<Compte> findBySubject(String sujet) {
        return find(SELECT_COMPTE + " WHERE oidc_sujet = ?", sujet);
    }

    /**
     * Ties the provider's subject to the account if it has none yet; answers
     * whether it is now tied to <b>this</b> subject. The condition is in the
     * statement, not in a prior read: two first sign-ins must not both win.
     */
    public boolean bindSubject(String id, String sujet) {
        return scope.writeAndReturn("Failed to bind an account to its subject", connection -> {
            try (BoundStatement ps = BoundStatement.prepare(
                    connection,
                    "UPDATE compte SET oidc_sujet = ? WHERE id = ? AND (oidc_sujet IS NULL OR oidc_sujet = ?)")) {
                ps.setString(sujet);
                ps.setString(id);
                ps.setString(sujet);
                return ps.executeUpdate() == 1;
            }
        });
    }

    /** Stamps the last sign-in, at most once an hour: this runs on every request. */
    public void touchSignIn(String id) {
        scope.write("Failed to stamp a sign-in", connection -> {
            try (BoundStatement ps = BoundStatement.prepare(connection, """
                    UPDATE compte SET derniere_connexion_le = now()
                    WHERE id = ? AND (derniere_connexion_le IS NULL
                                      OR derniere_connexion_le < now() - interval '1 hour')""")) {
                ps.setString(id);
                ps.executeUpdate();
            }
        });
    }

    private Optional<Compte> find(String sql, String valeur) {
        return scope.read("Failed to read an account", connection -> {
            try (BoundStatement ps = BoundStatement.prepare(connection, sql)) {
                ps.setString(valeur);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        return Optional.empty();
                    }
                    Compte trouve = compte(rs, Map.of());
                    return Optional.of(new Compte(
                            trouve.id(),
                            trouve.email(),
                            trouve.nom(),
                            trouve.creeLe(),
                            trouve.derniereConnexionLe(),
                            trouve.desactiveLe(),
                            trouve.desactivePar(),
                            habilitations(connection, trouve.id()).getOrDefault(trouve.id(), List.of()),
                            trouve.passwordSet(),
                            trouve.totpActif()));
                }
            }
        });
    }

    /**
     * Inserts the account unless one already holds this address; answers
     * whether this call created it. {@code ON CONFLICT DO NOTHING} rather than
     * a read then a write: two concurrent creations must not make the second
     * one fail on the unique index.
     */
    public boolean insertIfAbsent(String id, String email, String nom) {
        return scope.writeAndReturn("Failed to create an account", connection -> {
            try (BoundStatement ps = BoundStatement.prepare(
                    connection, "INSERT INTO compte (id, email, nom) VALUES (?, ?, ?) ON CONFLICT DO NOTHING")) {
                ps.setString(id);
                ps.setString(email.trim().toLowerCase(Locale.ROOT));
                ps.setString(nom);
                return ps.executeUpdate() == 1;
            }
        });
    }

    /** What a guarded write did: it needs no exception, the service says it in its own words. */
    public enum Outcome {
        DONE,
        NOT_FOUND,
        LAST_ADMIN
    }

    /** Serialises the writes that must leave an administrator behind; released with the transaction. */
    private static final String ADMIN_LOCK = "SELECT pg_advisory_xact_lock(130)";

    /** An active account other than those excluded holding an administrator right in force. */
    private static final String OTHER_ADMIN = """
            SELECT 1 FROM habilitation h JOIN compte c ON c.id = h.compte_id
            WHERE h.role = 'ADMIN' AND h.retiree_le IS NULL AND (h.expire_le IS NULL OR h.expire_le > now())
            AND c.desactive_le IS NULL AND h.compte_id <> ? AND h.id <> ?""";

    private static void lock(Connection connection) throws SQLException {
        try (BoundStatement ps = BoundStatement.prepare(connection, ADMIN_LOCK)) {
            ps.execute();
        }
    }

    private static boolean otherAdmin(Connection connection, String compteId, String habilitationId)
            throws SQLException {
        try (BoundStatement ps = BoundStatement.prepare(connection, OTHER_ADMIN)) {
            ps.setString(compteId);
            ps.setString(habilitationId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    /**
     * Deactivates ({@code desactiveLe} set, by {@code par}) or reactivates
     * ({@code null}) an account. Deactivating the last active administrator is
     * refused, atomically: the check and the write share one transaction under
     * a lock, so two concurrent calls cannot each leave the other behind.
     */
    public Outcome setDeactivated(String id, Instant desactiveLe, String par) {
        return scope.writeAndReturn("Failed to change an account's state", connection -> {
            lock(connection);
            if (desactiveLe != null && isActiveAdmin(connection, id) && !otherAdmin(connection, id, "")) {
                return Outcome.LAST_ADMIN;
            }
            try (BoundStatement ps = BoundStatement.prepare(
                    connection,
                    "UPDATE compte SET desactive_le = ?, desactive_par = ?, sessions_depuis = now() WHERE id = ?")) {
                ps.setTimestamp(desactiveLe == null ? null : Timestamp.from(desactiveLe));
                ps.setString(desactiveLe == null ? null : par);
                ps.setString(id);
                if (ps.executeUpdate() != 1) {
                    return Outcome.NOT_FOUND;
                }
            }
            if (desactiveLe != null) {
                // A deactivated account keeps no pending credential: a link mailed
                // before must not work the day it is reactivated.
                try (BoundStatement ps =
                        BoundStatement.prepare(connection, "DELETE FROM compte_jeton WHERE compte_id = ?")) {
                    ps.setString(id);
                    ps.executeUpdate();
                }
                try (BoundStatement ps =
                        BoundStatement.prepare(connection, "DELETE FROM compte_defi WHERE compte_id = ?")) {
                    ps.setString(id);
                    ps.executeUpdate();
                }
            }
            return Outcome.DONE;
        });
    }

    /** What a pseudonymised address looks like — and what tells the sweep a row is already done. */
    static final String PSEUDONYM_PREFIX = "efface-";

    static final String PSEUDONYM_SUFFIX = "@invalide";

    /**
     * Pseudonymises the accounts deactivated before {@code cutoff} that are not
     * already (ADR 0145): the address becomes {@code efface-<id>@invalide}, the
     * name, the password hash and its date and the provider subject are
     * emptied, and the pending links, challenges and second factor (secret and backup codes) deleted. What stays, on purpose: the dated rights (`habilitation`, `habilitation_stand`, `avis_responsable`: a role, an edition and stand ids, no identity) and the author ids other tables keep. The row, its dated
     * rights and the journal's references to its id stay, designating nobody.
     * One transaction, so a row is never half erased.
     *
     * @return the ids of the accounts pseudonymised, never their addresses
     */
    public List<String> pseudonymiseDeactivatedBefore(Instant cutoff) {
        return scope.writeAndReturn("Failed to pseudonymise the deactivated accounts", connection -> {
            List<String> ids = new ArrayList<>();
            try (BoundStatement ps = BoundStatement.prepare(
                    connection,
                    "SELECT id FROM compte WHERE desactive_le IS NOT NULL AND desactive_le < ?"
                            + " AND email NOT LIKE 'efface-%@invalide' FOR UPDATE")) {
                ps.setTimestamp(Timestamp.from(cutoff));
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        ids.add(rs.getString("id"));
                    }
                }
            }
            for (String id : ids) {
                try (BoundStatement ps = BoundStatement.prepare(
                        connection,
                        "UPDATE compte SET email = ?, nom = NULL, mot_de_passe_hash = NULL,"
                                + " mot_de_passe_le = NULL, oidc_sujet = NULL WHERE id = ?")) {
                    ps.setString(PSEUDONYM_PREFIX + id + PSEUDONYM_SUFFIX);
                    ps.setString(id);
                    ps.executeUpdate();
                }
                try (BoundStatement ps =
                        BoundStatement.prepare(connection, "DELETE FROM compte_jeton WHERE compte_id = ?")) {
                    ps.setString(id);
                    ps.executeUpdate();
                }
                try (BoundStatement ps =
                        BoundStatement.prepare(connection, "DELETE FROM compte_defi WHERE compte_id = ?")) {
                    ps.setString(id);
                    ps.executeUpdate();
                }
                // The second factor designates the person as surely as the address does.
                try (BoundStatement ps =
                        BoundStatement.prepare(connection, "DELETE FROM compte_totp WHERE compte_id = ?")) {
                    ps.setString(id);
                    ps.executeUpdate();
                }
                try (BoundStatement ps =
                        BoundStatement.prepare(connection, "DELETE FROM compte_totp_secours WHERE compte_id = ?")) {
                    ps.setString(id);
                    ps.executeUpdate();
                }
            }
            return ids;
        });
    }

    private static boolean isActiveAdmin(Connection connection, String compteId) throws SQLException {
        try (BoundStatement ps = BoundStatement.prepare(connection, """
                SELECT 1 FROM habilitation h JOIN compte c ON c.id = h.compte_id
                WHERE h.compte_id = ? AND h.role = 'ADMIN' AND h.retiree_le IS NULL
                AND (h.expire_le IS NULL OR h.expire_le > now()) AND c.desactive_le IS NULL""")) {
            ps.setString(compteId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    /**
     * Inserts a right; {@code false} when the same one is already in force.
     * The same right left expired but not withdrawn does not count: it is
     * withdrawn first, in the same transaction, by whoever grants anew.
     */
    public boolean insertHabilitation(String compteId, Habilitation habilitation) {
        return scope.writeAndReturn("Failed to grant a right", connection -> {
            try (BoundStatement ps = BoundStatement.prepare(connection, """
                    UPDATE habilitation SET retiree_le = now(), retiree_par = ?
                    WHERE compte_id = ? AND role = ? AND COALESCE(edition_id, '') = COALESCE(?, '')
                    AND retiree_le IS NULL AND expire_le IS NOT NULL AND expire_le <= now()""")) {
                ps.setString(habilitation.creePar());
                ps.setString(compteId);
                ps.setString(habilitation.role().name());
                ps.setString(habilitation.editionId());
                ps.executeUpdate();
            }
            try (BoundStatement ps = BoundStatement.prepare(connection, """
                    INSERT INTO habilitation (id, compte_id, role, edition_id, expire_le, cree_par)
                    VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT DO NOTHING""")) {
                ps.setString(habilitation.id());
                ps.setString(compteId);
                ps.setString(habilitation.role().name());
                ps.setString(habilitation.editionId());
                ps.setTimestamp(habilitation.expireLe() == null ? null : Timestamp.from(habilitation.expireLe()));
                ps.setString(habilitation.creePar());
                if (ps.executeUpdate() != 1) {
                    return false;
                }
            }
            try (BoundStatement ps = BoundStatement.prepare(
                    connection, "INSERT INTO habilitation_stand (habilitation_id, stand_id) VALUES (?, ?)")) {
                for (String standId : habilitation.standIds()) {
                    ps.setString(habilitation.id());
                    ps.setString(standId);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
            return true;
        });
    }

    /**
     * Withdraws a right still in force. Withdrawing the last administrator
     * right in force is refused, under the same lock as a deactivation.
     */
    public Outcome withdrawHabilitation(String compteId, String habilitationId, Instant retireeLe, String par) {
        return scope.writeAndReturn("Failed to withdraw a right", connection -> {
            lock(connection);
            boolean admin;
            try (BoundStatement ps = BoundStatement.prepare(connection, """
                    SELECT h.role, (c.desactive_le IS NULL AND (h.expire_le IS NULL OR h.expire_le > now())) AS vivant
                    FROM habilitation h JOIN compte c ON c.id = h.compte_id
                    WHERE h.id = ? AND h.compte_id = ? AND h.retiree_le IS NULL""")) {
                ps.setString(habilitationId);
                ps.setString(compteId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        return Outcome.NOT_FOUND;
                    }
                    admin = "ADMIN".equals(rs.getString("role")) && rs.getBoolean("vivant");
                }
            }
            if (admin && !otherAdmin(connection, "", habilitationId)) {
                return Outcome.LAST_ADMIN;
            }
            try (BoundStatement ps = BoundStatement.prepare(
                    connection, "UPDATE habilitation SET retiree_le = ?, retiree_par = ? WHERE id = ?")) {
                ps.setTimestamp(Timestamp.from(retireeLe));
                ps.setString(par);
                ps.setString(habilitationId);
                ps.executeUpdate();
                return Outcome.DONE;
            }
        });
    }

    /** Withdraws every right still in force on a deleted edition: it can open nothing any more. */
    public void withdrawForEdition(String editionId, Instant retireeLe, String par) {
        scope.write("Failed to withdraw the rights of an edition", connection -> {
            try (BoundStatement ps = BoundStatement.prepare(
                    connection,
                    "UPDATE habilitation SET retiree_le = ?, retiree_par = ? WHERE edition_id = ? AND retiree_le IS NULL")) {
                ps.setTimestamp(Timestamp.from(retireeLe));
                ps.setString(par);
                ps.setString(editionId);
                ps.executeUpdate();
            }
        });
    }

    /** Every right of one account ({@code compteId}), or of all of them ({@code null}), by account. */
    private static Map<String, List<Habilitation>> habilitations(Connection connection, String compteId)
            throws SQLException {
        Map<String, List<Habilitation>> parCompte = new LinkedHashMap<>();
        Map<String, List<String>> stands = new LinkedHashMap<>();
        try (BoundStatement ps = BoundStatement.prepare(connection, """
                SELECT hs.habilitation_id, hs.stand_id FROM habilitation_stand hs
                JOIN habilitation h ON h.id = hs.habilitation_id
                WHERE (CAST(? AS VARCHAR) IS NULL OR h.compte_id = ?) ORDER BY hs.stand_id""")) {
            ps.setString(compteId);
            ps.setString(compteId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    stands.computeIfAbsent(rs.getString(1), ignore -> new ArrayList<>())
                            .add(rs.getString(2));
                }
            }
        }
        try (BoundStatement ps = BoundStatement.prepare(connection, """
                SELECT id, compte_id, role, edition_id, expire_le, cree_par, cree_le, retiree_le, retiree_par
                FROM habilitation WHERE (CAST(? AS VARCHAR) IS NULL OR compte_id = ?) ORDER BY cree_le, id""")) {
            ps.setString(compteId);
            ps.setString(compteId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    parCompte
                            .computeIfAbsent(rs.getString("compte_id"), ignore -> new ArrayList<>())
                            .add(new Habilitation(
                                    rs.getString("id"),
                                    RoleHabilitation.valueOf(rs.getString("role")),
                                    rs.getString("edition_id"),
                                    instant(rs, "expire_le"),
                                    rs.getString("cree_par"),
                                    instant(rs, "cree_le"),
                                    instant(rs, "retiree_le"),
                                    rs.getString("retiree_par"),
                                    List.copyOf(stands.getOrDefault(rs.getString("id"), List.of()))));
                }
            }
        }
        return parCompte;
    }

    private static Compte compte(ResultSet rs, Map<String, List<Habilitation>> habilitations) throws SQLException {
        String id = rs.getString("id");
        return new Compte(
                id,
                rs.getString("email"),
                rs.getString("nom"),
                instant(rs, "cree_le"),
                instant(rs, "derniere_connexion_le"),
                instant(rs, "desactive_le"),
                rs.getString("desactive_par"),
                List.copyOf(habilitations.getOrDefault(id, List.of())),
                rs.getBoolean("mot_de_passe_defini"),
                rs.getBoolean("totp_actif"));
    }

    private static Instant instant(ResultSet rs, String colonne) throws SQLException {
        Timestamp valeur = rs.getTimestamp(colonne);
        return valeur == null ? null : valeur.toInstant();
    }
}
