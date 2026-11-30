package dev.sylvain.planning.service.compte;

import java.time.Instant;
import java.util.List;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * One person able to administer the instance, whatever the edition. Never
 * deleted: {@code desactiveLe} closes the account and keeps its history.
 *
 * <p>The account of the configuration (the single {@code admin} of the
 * environment) is not a row: it is the implicit account {@link #CONFIG_ID},
 * the one an action is attributed to while nobody else is signed in.</p>
 *
 * @param desactivePar the id of the account that deactivated it, never an address
 * @param passwordSet whether a local password is set: <b>only whether</b>, the hash never leaves the repository
 * @param totpActif whether the account asks for an authenticator code at sign-in: <b>only whether</b>, never the secret
 */
public record Compte(
        String id,
        String email,
        @Schema(nullable = true) String nom,
        Instant creeLe,
        @Schema(nullable = true) Instant derniereConnexionLe,
        @Schema(nullable = true) Instant desactiveLe,
        @Schema(nullable = true) String desactivePar,
        List<Habilitation> habilitations,
        boolean passwordSet,
        boolean totpActif) {

    /** The id the journal gives the implicit account of the configuration. */
    public static final String CONFIG_ID = "admin";

    /** The id recorded when the application itself withdraws a right (an edition deleted). */
    public static final String SYSTEME_ID = "systeme";

    /** The identity attribute carrying the account of a session, once a sign-in binds one. */
    public static final String IDENTITY_ATTRIBUTE = "planning.compte";

    /**
     * Marks an identity opened by a local sign-in (a password), whose principal
     * is the account's address: {@code CompteIdentityAugmentor} then binds the
     * account and its roles on every request, the session cookie carrying
     * nothing but that address.
     */
    public static final String LOCAL_ATTRIBUTE = "planning.compte.local";

    /** Marks a local session that no longer counts (password changed, account deactivated since). */
    public static final String STALE_ATTRIBUTE = "planning.compte.stale";
}
