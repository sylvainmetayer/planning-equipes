package dev.sylvain.planning.service.journal;

/**
 * What a line of {@code journal_conservation} says happened. The column has no
 * CHECK on purpose: the requests of a person (access, erasure) will add their
 * own natures here without a migration.
 */
public enum ConservationNature {

    /** An edition past its retention was deleted whole, by the nightly sweep. */
    EDITION_PURGEE,

    /** A deactivated account past its retention was pseudonymised, by the nightly sweep. */
    COMPTE_PSEUDONYMISE
}
