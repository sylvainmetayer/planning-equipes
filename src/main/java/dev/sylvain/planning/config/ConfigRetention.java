package dev.sylvain.planning.config;

import io.smallrye.config.ConfigMapping;
import java.time.Duration;
import java.util.Optional;

/**
 * How long the instance keeps what it holds about people, once the event or
 * the access is over (ADR 0145). <b>Unset means nothing is deleted</b>: an
 * upgrade never purges by surprise, and « Prêt pour l'événement » says so.
 */
@ConfigMapping(prefix = "planning.retention")
public interface ConfigRetention {

    /** A shorter retention would purge an edition before the notice that precedes it has run its course. */
    Duration MINIMUM = Duration.ofDays(30);

    /** Ten years: past that the setting is a typo, not a retention. */
    Duration MAXIMUM = Duration.ofDays(3650);

    /**
     * {@code EDITION_RETENTION}: an edition is deleted whole once this has
     * elapsed since its last timeslot. ISO 8601 in days ({@code P1095D}).
     */
    Optional<Duration> edition();

    /**
     * {@code ACCOUNT_RETENTION}: a deactivated account is pseudonymised once
     * this has elapsed since its deactivation. ISO 8601 in days ({@code P730D}).
     */
    Optional<Duration> account();

    /** Refuses a value outside its bounds, so that a typo never becomes a mass deletion. */
    static Optional<Duration> checked(String variable, Optional<Duration> value) {
        value.ifPresent(duration -> {
            if (duration.compareTo(MINIMUM) < 0 || duration.compareTo(MAXIMUM) > 0) {
                throw new IllegalStateException(
                        variable + " must be between " + MINIMUM + " and " + MAXIMUM + ", but is " + duration);
            }
        });
        return value;
    }
}
