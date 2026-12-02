package dev.sylvain.planning.config;

import dev.sylvain.planning.solver.ConstraintCatalog;
import io.quarkus.logging.Log;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;

/**
 * Loads the rule batches of the classpath at boot (ADR 0145), so that a rule
 * with incomplete metadata or a name two batches — or a batch and the
 * catalogue — both claim stops the application here, with the message naming
 * the rule and the batches, rather than at the first screen that reads the
 * catalogue.
 */
@ApplicationScoped
public class RuleBatchesCheck {

    void check(@Observes StartupEvent startup) {
        int n = ConstraintCatalog.batchRules().size();
        if (n > 0) {
            Log.infof("%d rule(s) loaded from rule batches", n);
        }
    }
}
