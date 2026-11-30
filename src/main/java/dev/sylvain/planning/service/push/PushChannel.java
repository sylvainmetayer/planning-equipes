package dev.sylvain.planning.service.push;

/**
 * The one door through which the rest of the application says « tell this
 * person » on the push channel: it is the {@link PushService}, seen from the
 * places where a mail already leaves. Best-effort by contract — it returns at
 * once and never throws — so a caller needs no {@code try/catch} and a mail
 * never waits on it.
 */
public interface PushChannel {

    /** A channel that tells nobody: what a unit test of a mail path is given. */
    PushChannel NONE = (animateurId, kind) -> {};

    void notify(String animateurId, PushKind kind);
}
