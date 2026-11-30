package dev.sylvain.planning.config;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import java.time.Duration;

/** The named API keys of the instance (ADR 0136): how many may be in force, and how fast one may call. */
@ConfigMapping(prefix = "planning.api-keys")
public interface ConfigApiKeys {

    /** Keys in force (not revoked, not expired) at once: a ceiling on the surface, never a quota to reach. */
    @WithDefault("20")
    int maxKeys();

    /**
     * Requests tolerated per key and per {@link #window()}, on {@code /api} and {@code /mcp} together. Zero or less
     * switches it off. Counted for a key that is in force only: the per-address guards own what a stranger sends.
     */
    @WithDefault("600")
    int maxRequests();

    @WithDefault("PT1M")
    Duration window();
}
