package dev.sylvain.planning.service.push;

import dev.sylvain.planning.config.ConfigPush;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.nio.charset.StandardCharsets;
import java.security.PrivateKey;
import java.security.Signature;
import java.util.Optional;
import org.jboss.logging.Logger;

/**
 * The instance's VAPID key pair (RFC 8292), read once from the configuration
 * and checked to be a pair: a private scalar that does not belong to the
 * public point would sign tokens every push service refuses, and the
 * operator would learn it from a notification that never arrives. A pair that
 * does not hold is logged once — by what is wrong, never by its value — and
 * the feature is simply absent, like a pair that was never set.
 */
@ApplicationScoped
public class VapidKeys {

    private static final Logger LOG = Logger.getLogger(VapidKeys.class);

    private final Optional<Pair> pair;

    private final String subject;

    /** The usable pair: what is signed with, and what browsers subscribe against and the services verify. */
    record Pair(PrivateKey signing, byte[] publicPoint) {
        @Override
        public boolean equals(Object other) {
            return other instanceof Pair(PrivateKey key, byte[] point)
                    && signing.equals(key)
                    && java.util.Arrays.equals(publicPoint, point);
        }

        @Override
        public int hashCode() {
            return 31 * signing.hashCode() + java.util.Arrays.hashCode(publicPoint);
        }

        // Never the key.
        @Override
        public String toString() {
            return "Pair[" + publicPoint.length + " bytes]";
        }
    }

    @Inject
    public VapidKeys(ConfigPush config) {
        this.subject = config.vapidSubject()
                .map(String::trim)
                .filter(v -> !v.isEmpty())
                .orElse(null);
        this.pair = config.enabled()
                ? read(
                        config.vapidPublicKey().orElse(""),
                        config.vapidPrivateKey().orElse(""),
                        subject)
                : Optional.empty();
    }

    /** Whether a coherent pair, and a contact, are configured. */
    public boolean usable() {
        return pair.isPresent();
    }

    /** The public key the browser subscribes against ({@code applicationServerKey}), base64url; empty when unusable. */
    public String publicKey() {
        return pair.map(p -> WebPushCrypto.base64Url(p.publicPoint())).orElse("");
    }

    String subject() {
        return subject;
    }

    Pair pair() {
        return pair.orElseThrow(() -> new IllegalStateException("No VAPID key pair is configured"));
    }

    /** The decoder's own message quotes the offending character: say which key was malformed instead. */
    private static byte[] decode(String key, String name) {
        try {
            return WebPushCrypto.fromBase64Url(key);
        } catch (IllegalArgumentException _) {
            throw new IllegalArgumentException(name + " is not base64url");
        }
    }

    static Optional<Pair> read(String publicKey, String privateKey, String subject) {
        if (publicKey.isBlank() && privateKey.isBlank()) {
            return Optional.empty();
        }
        try {
            if (publicKey.isBlank() || privateKey.isBlank()) {
                throw new IllegalArgumentException("only one of the two keys is set");
            }
            if (subject == null || !(subject.startsWith("mailto:") || subject.startsWith("https://"))) {
                throw new IllegalArgumentException("VAPID_SUBJECT must be a mailto: or https:// contact");
            }
            byte[] point = decode(publicKey, "the public key");
            WebPushCrypto.publicKeyFromPoint(point);
            byte[] scalar = decode(privateKey, "the private key");
            if (scalar.length != 32) {
                throw new IllegalArgumentException("the private key is not 32 octets");
            }
            PrivateKey signing = WebPushCrypto.privateKeyFromScalar(scalar);
            // Sign and verify: the only way to know the scalar belongs to the point.
            byte[] probe = "vapid".getBytes(StandardCharsets.US_ASCII);
            byte[] raw = WebPushCrypto.signEs256(probe, signing);
            Signature verifier = Signature.getInstance("SHA256withECDSA");
            verifier.initVerify(WebPushCrypto.publicKeyFromPoint(point));
            verifier.update(probe);
            if (!verifier.verify(WebPushCrypto.rawToDer(raw))) {
                throw new IllegalArgumentException("the private key does not match the public key");
            }
            return Optional.of(new Pair(signing, point));
        } catch (IllegalArgumentException | java.security.GeneralSecurityException e) {
            LOG.warnf("Web Push is off: the VAPID configuration is unusable (%s)", e.getMessage());
            return Optional.empty();
        }
    }
}
