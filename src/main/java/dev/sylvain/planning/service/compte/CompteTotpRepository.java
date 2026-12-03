package dev.sylvain.planning.service.compte;

import dev.sylvain.planning.service.BoundStatement;
import dev.sylvain.planning.service.JdbcEditionScope;
import dev.sylvain.planning.service.Sha256;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import org.jboss.logging.Logger;

/**
 * What the second factor keeps: {@code compte_totp} (the encrypted secret and the last time step
 * accepted) and {@code compte_totp_secours} (the fingerprints of the backup codes). Global tables, like
 * {@code compte}. The secret is encrypted by the caller and decrypted here only through the function it
 * passes, inside the transaction that judges a code.
 */
@ApplicationScoped
public class CompteTotpRepository {

    private static final Logger LOG = Logger.getLogger(CompteTotpRepository.class);

    /** What a sign-in challenge waiting for an authenticator code carries as its {@code code_hash}: never a hash. */
    static final String CHALLENGE_MARKER = "TOTP";

    private static final Pattern SIX_DIGITS = Pattern.compile("\\d{6}");

    private final JdbcEditionScope scope;

    @Inject
    public CompteTotpRepository(JdbcEditionScope scope) {
        this.scope = scope;
    }

    /** How a challenge redeemed with an authenticator code ended. */
    public record Redeemed(Kind kind, String compteId) {
        public enum Kind {
            /** Not a challenge waiting for an authenticator code: the mailed-code path judges it. */
            NOT_TOTP,
            /** Refused; {@code compteId} is set when a code was actually judged and failed. */
            REFUSED,
            OK
        }
    }

    public boolean active(String compteId) {
        return scope.read("Failed to read the second factor of an account", connection -> {
            try (BoundStatement ps =
                    BoundStatement.prepare(connection, "SELECT 1 FROM compte_totp WHERE compte_id = ?")) {
                ps.setString(compteId);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next();
                }
            }
        });
    }

    /** One stored secret, for the boot to check the key opens it; empty without a second factor. */
    public java.util.Optional<String> anySecret() {
        return scope.read("Failed to read a second-factor secret", connection -> {
            try (BoundStatement ps =
                            BoundStatement.prepare(connection, "SELECT secret_chiffre FROM compte_totp LIMIT 1");
                    ResultSet rs = ps.executeQuery()) {
                return rs.next() ? java.util.Optional.ofNullable(rs.getString(1)) : java.util.Optional.<String>empty();
            }
        });
    }

    public int backupCodesLeft(String compteId) {
        return scope.read("Failed to count the backup codes of an account", connection -> {
            try (BoundStatement ps = BoundStatement.prepare(
                    connection, "SELECT count(*) FROM compte_totp_secours WHERE compte_id = ?")) {
                ps.setString(compteId);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getInt(1) : 0;
                }
            }
        });
    }

    /**
     * Turns the second factor on with its first accepted step and its backup codes, in one transaction.
     *
     * @return false when it was already on: the secret in place is left alone
     */
    public boolean enable(String compteId, String sealedSecret, long step, List<String> backupHashes) {
        return scope.writeAndReturn("Failed to enable the second factor of an account", connection -> {
            try (BoundStatement ps = BoundStatement.prepare(connection, """
                    INSERT INTO compte_totp (compte_id, secret_chiffre, dernier_pas) VALUES (?, ?, ?)
                    ON CONFLICT (compte_id) DO NOTHING""")) {
                ps.setString(compteId);
                ps.setString(sealedSecret);
                ps.setLong(step);
                if (ps.executeUpdate() != 1) {
                    return false;
                }
            }
            replaceBackupCodes(connection, compteId, backupHashes);
            return true;
        });
    }

    /** A new series: every code of the previous one stops working. @return false when the second factor is off */
    public boolean replaceBackupCodes(String compteId, List<String> backupHashes) {
        return scope.writeAndReturn("Failed to replace the backup codes of an account", connection -> {
            try (BoundStatement ps =
                    BoundStatement.prepare(connection, "SELECT 1 FROM compte_totp WHERE compte_id = ? FOR UPDATE")) {
                ps.setString(compteId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        return false;
                    }
                }
            }
            replaceBackupCodes(connection, compteId, backupHashes);
            return true;
        });
    }

    /** @return whether it was on */
    public boolean disable(String compteId) {
        return scope.writeAndReturn("Failed to disable the second factor of an account", connection -> {
            try (BoundStatement ps =
                    BoundStatement.prepare(connection, "DELETE FROM compte_totp_secours WHERE compte_id = ?")) {
                ps.setString(compteId);
                ps.executeUpdate();
            }
            try (BoundStatement ps =
                    BoundStatement.prepare(connection, "DELETE FROM compte_totp WHERE compte_id = ?")) {
                ps.setString(compteId);
                return ps.executeUpdate() == 1;
            }
        });
    }

    static String backupHash(String compteId, String normalizedCode) {
        return Sha256.hex("secours|" + compteId + "|" + normalizedCode);
    }

    private static void replaceBackupCodes(Connection connection, String compteId, List<String> hashes)
            throws SQLException {
        try (BoundStatement ps =
                BoundStatement.prepare(connection, "DELETE FROM compte_totp_secours WHERE compte_id = ?")) {
            ps.setString(compteId);
            ps.executeUpdate();
        }
        try (BoundStatement ps = BoundStatement.prepare(
                connection, "INSERT INTO compte_totp_secours (compte_id, code_hash) VALUES (?, ?)")) {
            for (String hash : hashes) {
                ps.setString(compteId);
                ps.setString(hash);
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    /**
     * Redeems a challenge with an authenticator code or a backup code, once, in one transaction: the
     * challenge row and the account's second-factor row are locked, so two parallel guesses cannot read the
     * same remaining count and one code cannot be accepted twice. The attempt is counted like a mailed code's.
     *
     * @param code what was typed ({@code null} or blank: refused, and asking costs no attempt)
     * @param decrypt opens the stored secret; a failure (a key that changed) refuses, quietly
     */
    public Redeemed redeem(String challengeHash, String code, long nowEpochSeconds, UnaryOperator<String> decrypt) {
        return scope.writeAndReturn("Failed to redeem a sign-in challenge", connection -> {
            String compteId;
            int restantes;
            try (BoundStatement ps = BoundStatement.prepare(connection, """
                    SELECT compte_id, code_hash, tentatives_restantes FROM compte_defi
                    WHERE defi_hash = ? AND expire_le > now() FOR UPDATE""")) {
                ps.setString(challengeHash);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next() || !CHALLENGE_MARKER.equals(rs.getString("code_hash"))) {
                        return new Redeemed(Redeemed.Kind.NOT_TOTP, null);
                    }
                    compteId = rs.getString("compte_id");
                    restantes = rs.getInt("tentatives_restantes");
                }
            }
            String typed = code == null ? "" : code.replaceAll("[\\s-]", "").toUpperCase(java.util.Locale.ROOT);
            if (typed.isEmpty()) {
                return new Redeemed(Redeemed.Kind.REFUSED, null);
            }
            boolean good = restantes > 0 && judge(connection, compteId, typed, nowEpochSeconds, decrypt);
            if (good || restantes <= 1) {
                try (BoundStatement ps =
                        BoundStatement.prepare(connection, "DELETE FROM compte_defi WHERE defi_hash = ?")) {
                    ps.setString(challengeHash);
                    ps.executeUpdate();
                }
            } else {
                try (BoundStatement ps = BoundStatement.prepare(
                        connection,
                        "UPDATE compte_defi SET tentatives_restantes = tentatives_restantes - 1 WHERE defi_hash = ?")) {
                    ps.setString(challengeHash);
                    ps.executeUpdate();
                }
            }
            return new Redeemed(good ? Redeemed.Kind.OK : Redeemed.Kind.REFUSED, compteId);
        });
    }

    private static boolean judge(
            Connection connection, String compteId, String typed, long now, UnaryOperator<String> decrypt)
            throws SQLException {
        String sealed;
        long lastStep;
        try (BoundStatement ps = BoundStatement.prepare(
                connection, "SELECT secret_chiffre, dernier_pas FROM compte_totp WHERE compte_id = ? FOR UPDATE")) {
            ps.setString(compteId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return false;
                }
                sealed = rs.getString(1);
                lastStep = rs.getLong(2);
            }
        }
        if (SIX_DIGITS.matcher(typed).matches()) {
            byte[] secret;
            try {
                secret = Totp.fromBase32(decrypt.apply(sealed));
            } catch (RuntimeException e) {
                LOG.warnf(
                        "The second factor of account %s could not be read: %s",
                        compteId, e.getClass().getSimpleName());
                return false;
            }
            long step = Totp.match(secret, typed, now, lastStep);
            if (step < 0) {
                return false;
            }
            try (BoundStatement ps =
                    BoundStatement.prepare(connection, "UPDATE compte_totp SET dernier_pas = ? WHERE compte_id = ?")) {
                ps.setLong(step);
                ps.setString(compteId);
                ps.executeUpdate();
            }
            return true;
        }
        try (BoundStatement ps = BoundStatement.prepare(
                connection, "DELETE FROM compte_totp_secours WHERE compte_id = ? AND code_hash = ?")) {
            ps.setString(compteId);
            ps.setString(backupHash(compteId, typed));
            return ps.executeUpdate() == 1;
        }
    }
}
