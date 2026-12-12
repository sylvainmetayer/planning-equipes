package dev.sylvain.planning.solver.batch;

import dev.sylvain.planning.solver.ConstraintCatalog.Niveau;

/**
 * What every rule of a {@link RuleBatch} says about itself, whatever it reads:
 * {@link SingleSeatRule} one seat, {@link PersonWeekRule} the seats of one
 * person. Every piece is required: a rule with a blank name or text, a missing
 * level, or a name that is not camelCase refuses the startup. The names share
 * one namespace with the catalogue's rules and with the other batches'.
 */
public interface BatchRule {

    /** The constraint's name, camelCase, unique across the catalogue and every batch. */
    String name();

    /** The level the rule scores on as shipped. */
    Niveau defaultLevel();

    /** The category the Règles du planning screen lists the rule under. */
    String category();

    /** What the rule says, for the organiser, in French. */
    String descriptionFrench();

    String descriptionEnglish();

    /** The rule in a few words, in French; never camelCase. */
    String shortLabelFrench();

    String shortLabelEnglish();

    /** Whether an edition that never touched the rule enforces it. */
    default boolean activeByDefault() {
        return true;
    }

    /** Whether an edition chooses the rule's level (obligatoire or a preference), as for an organisation rule. */
    default boolean levelAdjustable() {
        return false;
    }
}
