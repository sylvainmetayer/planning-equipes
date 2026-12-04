package dev.sylvain.planning.solver.batch;

import dev.sylvain.planning.solver.ConstraintCatalog.Niveau;

/**
 * A rule that reads one seat and the animateur holding it, and nothing else:
 * a pure function of the two views to a penalty, in units of the rule's level.
 *
 * <p>It is written once. The constraint streams get a generated constraint
 * ({@code BatchConstraints}) and the direct engine a term of its static table
 * ({@code FlatProblem.staticTerms}), both calling {@link #penalty}, so the two
 * cannot disagree on what it counts. The function must be deterministic and
 * must read nothing but its arguments: no clock, no random, no I/O, no state.
 * It is called for every (seat, animateur) pair the engine may try.</p>
 *
 * <p>Every piece of metadata is required: a rule with a blank name or text, a
 * missing level, or a name that is not camelCase refuses the startup. The names
 * share one namespace with the catalogue's rules and with the other batches'.</p>
 */
public interface SingleSeatRule {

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

    /** What one seat held by this person costs, in units of the rule's level; 0 when it costs nothing, never negative. */
    int penalty(SeatView seat, PersonView person);
}
