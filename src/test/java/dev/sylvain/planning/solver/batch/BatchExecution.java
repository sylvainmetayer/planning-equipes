package dev.sylvain.planning.solver.batch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.sylvain.planning.solver.ConstraintCatalog;

/**
 * Whether a test of the rule batches finds its batch. In the {@code batch-rules}
 * surefire execution (which sets {@link #REQUIRED}) a missing batch is a
 * failure — the classpath was built wrong and the test would prove nothing;
 * anywhere else the test is skipped.
 */
public final class BatchExecution {

    /** Set by the {@code batch-rules} execution of {@code pom.xml}. */
    static final String REQUIRED = "planning.batchRulesRequired";

    private BatchExecution() {}

    public static void requireBatch() {
        boolean loaded = !ConstraintCatalog.batchRules().isEmpty();
        if (Boolean.getBoolean(REQUIRED)) {
            assertThat(loaded)
                    .as("the batch-rules execution must carry the example batch on its classpath")
                    .isTrue();
        } else {
            assumeTrue(loaded, "played in the batch-rules execution");
        }
    }
}
