package dev.sylvain.planning.solver.batch;

import java.util.List;

/**
 * A set of extra rules shipped outside the catalogue, found by
 * {@link java.util.ServiceLoader} (a {@code META-INF/services} file naming the
 * implementation) — no bean, no configuration, so it works as is in the
 * application and in the worker, which has no CDI container (ADR 0152).
 *
 * <p>A batch is built while {@code ConstraintCatalog} initialises: its
 * constructor and rule constructors must not read the catalogue, which is not
 * there yet (they would see {@code null}).</p>
 *
 * <p>Nothing is loaded in the default build: a batch exists only when a jar
 * carrying one is on the classpath.</p>
 */
public interface RuleBatch {

    /** The batch's own name, the one a collision message names. Not blank. */
    String name();

    /** The rules of the batch. Each is written once and scored by both engines. */
    List<SingleSeatRule> rules();

    /** The rules reading every seat one person holds; none by default. */
    default List<PersonWeekRule> personWeekRules() {
        return List.of();
    }
}
