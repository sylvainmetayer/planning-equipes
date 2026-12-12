package dev.sylvain.planning.solver.batch;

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
}
