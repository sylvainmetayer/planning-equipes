package dev.sylvain.planning.service.compte;

import com.google.zxing.common.BitMatrix;
import dev.sylvain.planning.config.ConfigBranding;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.demo.RefusedOnDemoInstance;
import dev.sylvain.planning.service.export.QrCodeEspace;
import dev.sylvain.planning.service.webhook.SecretCipher;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * The authenticator-app second factor of a local account, <b>chosen by the account</b> and taking the
 * place of the mailed code when it is on (RFC 6238, see {@link Totp}).
 *
 * <p>Nothing is written until the first code is right: {@link #begin} hands the secret back sealed with the
 * instance's key (AES-GCM, {@link SecretCipher}) and keeps nothing; {@link #confirm} takes the sealed
 * value and a code from the app, and only then stores the secret — encrypted — with the backup codes.
 * The secret never leaves again, and a backup code is shown once, kept as a fingerprint.</p>
 *
 * <p>Judging a code at sign-in is {@link CompteTotpRepository#redeem}, inside the transaction that counts
 * the attempt.</p>
 */
@ApplicationScoped
public class CompteTotpService {

    static final Duration ENROLLMENT_VALIDITY = Duration.ofMinutes(15);

    static final int BACKUP_CODES = 8;

    private static final int BACKUP_CODE_LENGTH = 12;

    private static final int QR_MODULE_PIXELS = 6;

    private static final int QR_QUIET_ZONE_MODULES = 4;

    private static final SecureRandom RANDOM = new SecureRandom();

    private final CompteTotpRepository repository;
    private final SecretCipher cipher;
    private final ConfigBranding branding;

    private final java.time.InstantSource clock;

    @Inject
    public CompteTotpService(
            CompteTotpRepository repository,
            SecretCipher cipher,
            ConfigBranding branding,
            java.time.InstantSource clock) {
        this.clock = clock;
        this.repository = repository;
        this.cipher = cipher;
        this.branding = branding;
    }

    /**
     * @param eligible a local account: an OIDC session, or the break-glass account, has its second factor
     *                 elsewhere (the provider's, the configuration's)
     * @param actif whether the account asks for an authenticator code
     * @param disponible whether this instance can encrypt a secret at all (a key is configured)
     */
    @Schema(name = "TotpStatus")
    public record Status(boolean eligible, boolean actif, int codesSecoursRestants, boolean disponible) {}

    /**
     * @param enrolement the sealed secret to send back with the first code; opaque
     * @param cle the secret as typed into an app that cannot scan
     * @param uri the {@code otpauth://} address the QR code carries
     * @param qr the QR code, a PNG data URL
     */
    @Schema(name = "TotpEnrollment")
    public record Enrollment(
            String enrolement,
            String cle,
            String uri,
            @Schema(nullable = true) String qr) {}

    /** Shown once: only their fingerprints are kept. */
    @Schema(name = "TotpBackupCodes")
    public record BackupCodes(List<String> codes) {}

    public Status status(Compte compte, boolean local) {
        if (compte == null || !local) {
            return new Status(false, false, 0, false);
        }
        boolean actif = repository.active(compte.id());
        return new Status(true, actif, actif ? repository.backupCodesLeft(compte.id()) : 0, cipher.available());
    }

    public boolean active(String compteId) {
        return repository.active(compteId);
    }

    @RefusedOnDemoInstance("le second facteur d'un compte ne s'y modifie pas.")
    public Enrollment begin(Compte compte) {
        requireKey();
        if (repository.active(compte.id())) {
            throw new BusinessError.Conflict("Le second facteur est déjà activé : désactivez-le d'abord.");
        }
        byte[] secret = Totp.newSecret();
        String sealed = cipher.encrypt(compte.id() + "|"
                + clock.instant().plus(ENROLLMENT_VALIDITY).getEpochSecond() + "|" + Totp.base32(secret));
        String uri = Totp.uri(branding.productName(), compte.email(), secret);
        return new Enrollment(sealed, groups(Totp.base32(secret), 4), uri, qrPng(uri));
    }

    /** Turns it on with the first code the app shows; the backup codes come back once. */
    @RefusedOnDemoInstance("le second facteur d'un compte ne s'y modifie pas.")
    public BackupCodes confirm(Compte compte, String enrolement, String code) {
        requireKey();
        String[] parts = open(enrolement);
        if (!parts[0].equals(compte.id()) || clock.instant().getEpochSecond() > Long.parseLong(parts[1])) {
            throw new BusinessError.Invalid("L'enrôlement a expiré : recommencez-le.");
        }
        long step = Totp.match(
                Totp.fromBase32(parts[2]),
                code == null ? "" : code.replaceAll("\\s", ""),
                clock.instant().getEpochSecond(),
                -1);
        if (step < 0) {
            throw new BusinessError.Invalid(
                    "Ce code n'est pas bon. Vérifiez l'heure de votre téléphone, puis saisissez le code affiché.");
        }
        List<String> codes = newBackupCodes();
        if (!repository.enable(compte.id(), cipher.encrypt(parts[2]), step, hashes(compte.id(), codes))) {
            throw new BusinessError.Conflict("Le second facteur est déjà activé : désactivez-le d'abord.");
        }
        return new BackupCodes(codes);
    }

    /** A new series, shown once; the previous codes stop working. */
    @RefusedOnDemoInstance("le second facteur d'un compte ne s'y modifie pas.")
    public BackupCodes regenerateBackupCodes(String compteId) {
        List<String> codes = newBackupCodes();
        if (!repository.replaceBackupCodes(compteId, hashes(compteId, codes))) {
            throw new BusinessError.Conflict("Le second facteur n'est pas activé sur ce compte.");
        }
        return new BackupCodes(codes);
    }

    /** Turns it off — the account's own gesture, or an administrator's reset of the account of a person who lost the phone. */
    @RefusedOnDemoInstance("le second facteur d'un compte ne s'y modifie pas.")
    public void remove(String compteId) {
        if (!repository.disable(compteId)) {
            throw new BusinessError.Conflict("Le second facteur n'est pas activé sur ce compte.");
        }
    }

    private void requireKey() {
        if (!cipher.available()) {
            throw new BusinessError.Conflict("Le second facteur par application n'est pas disponible : "
                    + "l'instance n'a pas de clé de chiffrement des secrets (INSTANCE_SECRET_KEY). "
                    + "Demandez à l'hébergeur de la définir (openssl rand -base64 32), puis réessayez.");
        }
    }

    /** {@code compteId|expiry|secret}, or a refusal on a value that is not one this instance sealed. */
    private String[] open(String sealed) {
        try {
            String[] parts = cipher.decrypt(sealed == null ? "" : sealed).split("\\|");
            if (parts.length == 3) {
                Long.parseLong(parts[1]);
                return parts;
            }
        } catch (RuntimeException _) {
            // falls through: a tampered, foreign or truncated value is one answer
        }
        throw new BusinessError.Invalid("L'enrôlement n'est pas valable : recommencez-le.");
    }

    private static List<String> newBackupCodes() {
        List<String> codes = new ArrayList<>();
        for (int i = 0; i < BACKUP_CODES; i++) {
            byte[] bytes = new byte[8];
            RANDOM.nextBytes(bytes);
            codes.add(groups(Totp.base32(bytes).substring(0, BACKUP_CODE_LENGTH), 4));
        }
        return codes;
    }

    private static List<String> hashes(String compteId, List<String> codes) {
        return codes.stream()
                .map(c -> CompteTotpRepository.backupHash(
                        compteId, c.replace("-", "").toUpperCase(Locale.ROOT)))
                .toList();
    }

    private static String groups(String text, int size) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < text.length(); i += size) {
            out.append(i == 0 ? "" : "-").append(text, i, Math.min(text.length(), i + size));
        }
        return out.toString();
    }

    /** Black modules on white with a quiet zone, whatever the theme: a scanner needs the contrast, not the palette. */
    private static String qrPng(String uri) {
        BitMatrix matrix = QrCodeEspace.matrix(uri);
        if (matrix == null) {
            return null;
        }
        int modules = matrix.getWidth() + 2 * QR_QUIET_ZONE_MODULES;
        BufferedImage image = new BufferedImage(
                modules * QR_MODULE_PIXELS, modules * QR_MODULE_PIXELS, BufferedImage.TYPE_BYTE_BINARY);
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int mx = x / QR_MODULE_PIXELS - QR_QUIET_ZONE_MODULES;
                int my = y / QR_MODULE_PIXELS - QR_QUIET_ZONE_MODULES;
                boolean dark =
                        mx >= 0 && my >= 0 && mx < matrix.getWidth() && my < matrix.getHeight() && matrix.get(mx, my);
                image.setRGB(x, y, dark ? 0x000000 : 0xFFFFFF);
            }
        }
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            javax.imageio.ImageIO.write(image, "png", out);
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
        } catch (IOException e) {
            return null;
        }
    }
}
