package dev.sylvain.planning.config;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import java.util.Optional;

/**
 * Web Push, the experimental notification of the espace (ADR 0139): whether
 * the instance offers it at all and the VAPID key pair that identifies it to
 * the browsers' push services (RFC 8292). Without the pair the feature is
 * absent — no button in the espace, nothing sent, nothing to configure for a
 * host who does not want it.
 */
@ConfigMapping(prefix = "planning.push")
public interface ConfigPush {

    /** {@code PUSH_ENABLED}: false cuts the feature whatever keys are set. Forced off on a demo instance. */
    @WithDefault("true")
    boolean enabled();

    /** {@code VAPID_PUBLIC_KEY}: the 65-octet uncompressed P-256 point, base64url — what the browsers subscribe against. */
    Optional<String> vapidPublicKey();

    /** {@code VAPID_PRIVATE_KEY}: the 32-octet scalar, base64url. Never logged. */
    Optional<String> vapidPrivateKey();

    /** {@code VAPID_SUBJECT}: a {@code mailto:} or {@code https:} contact the push services may write to. */
    Optional<String> vapidSubject();
}
