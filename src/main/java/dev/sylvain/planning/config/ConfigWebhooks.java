package dev.sylvain.planning.config;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import java.util.List;
import java.util.Optional;

/**
 * The outgoing webhooks of the instance (ADR 0074): whether anything may leave
 * at all, how often the retries are swept, the key that encrypts their secrets
 * at rest, and the internal networks an operator opened to them. See
 * {@code site/src/docs/installer/exploitation.md} and the « Appels sortants » section of
 * {@code site/src/docs/installer/securite.md}.
 */
@ConfigMapping(prefix = "planning.webhooks")
public interface ConfigWebhooks {

    /** {@code WEBHOOKS_ENABLED}: false cuts every outgoing call — nothing is queued, nothing sent. */
    @WithDefault("true")
    boolean enabled();

    /** {@code WEBHOOKS_CRON}: the sweep that re-delivers the due retries. */
    @WithDefault("0 * * * * ?")
    String cron();

    /**
     * {@code INSTANCE_SECRET_KEY}: 32 bytes in base64, the AES-GCM key of the
     * stored secrets. Absent, no webhook can be created, and the application
     * refuses to start once one exists.
     */
    Optional<String> secretKey();

    /**
     * {@code WEBHOOKS_SECRET_KEY}, the name {@code INSTANCE_SECRET_KEY} replaced: read apart, not as the
     * property's fallback, because a variable passed through blank is the empty string and the
     * {@code ${A:${B:}}} fallback does not treat that as missing. Use {@link #effectiveSecretKey()}.
     */
    Optional<String> formerSecretKey();

    /** The key in force: {@code INSTANCE_SECRET_KEY} unless blank, else the former name unless blank. */
    default Optional<String> effectiveSecretKey() {
        return effectiveSecretKey(secretKey(), formerSecretKey());
    }

    static Optional<String> effectiveSecretKey(Optional<String> key, Optional<String> former) {
        return key.filter(value -> !value.isBlank()).or(() -> former.filter(value -> !value.isBlank()));
    }

    /**
     * {@code WEBHOOKS_RESEAUX_AUTORISES}: addresses and CIDR blocks a webhook
     * may target although the guard refuses them by default — parsed like the
     * trusted proxies, a malformed entry failing the boot.
     */
    Optional<List<String>> reseauxAutorises();
}
