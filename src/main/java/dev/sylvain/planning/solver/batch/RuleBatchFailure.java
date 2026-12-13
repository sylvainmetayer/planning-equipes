package dev.sylvain.planning.solver.batch;

import java.util.Optional;

/**
 * A rule of a batch threw, or answered outside its bound. The message is in
 * French, names the rule and its batch and no person, so that a screen can show
 * it as it stands; it is never a {@code BusinessError}, which {@code solver/}
 * does not know: the services that report to a screen translate it.
 */
public final class RuleBatchFailure extends IllegalStateException {

    public RuleBatchFailure(String message, Throwable cause) {
        super(message, cause);
    }

    /**
     * The failure of a rule somewhere in {@code thrown}'s chain of causes: Timefold,
     * the direct engine and the job each wrap what they catch, and the screen
     * wants the rule's sentence, not theirs.
     */
    public static Optional<RuleBatchFailure> in(Throwable thrown) {
        for (Throwable t = thrown; t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (t instanceof RuleBatchFailure failure) {
                return Optional.of(failure);
            }
        }
        return Optional.empty();
    }
}
