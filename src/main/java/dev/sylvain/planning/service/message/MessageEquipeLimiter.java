package dev.sylvain.planning.service.message;

import dev.sylvain.planning.config.ConfigMessageEquipe;
import dev.sylvain.planning.service.RateLimitVerdict;
import dev.sylvain.planning.service.SlidingWindowCounter;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/**
 * The ceiling on the organisation's messages: how many an edition may send in a
 * window, in the style of {@code CodeRequestLimiter} and over the same counter.
 *
 * <p>What it stops is a slip, not an attacker — an organiser who clicks through a
 * wrong selection three times, a script looping on the route: the first message
 * is already one too many. The size of one message is bounded by
 * {@link ConfigMessageEquipe#maxDestinataires()} and checked by the service.</p>
 */
@ApplicationScoped
public class MessageEquipeLimiter {

    private final ConfigMessageEquipe config;

    private final SlidingWindowCounter counter = new SlidingWindowCounter();

    @Inject
    public MessageEquipeLimiter(ConfigMessageEquipe config) {
        this.config = config;
    }

    /** Consumes one send of {@code editionId}; a refusal carries the delay before the window reopens. */
    public RateLimitVerdict send(String editionId) {
        return counter.use(editionId, config.maxEnvois(), config.fenetre());
    }

    /** Gives one send back: it was refused after the count, and nothing left. The other uses stay counted. */
    public void giveBack(String editionId) {
        counter.giveBack(editionId);
    }
}
