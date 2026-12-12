package dev.sylvain.planning.config;

import dev.sylvain.planning.domain.Edition;
import dev.sylvain.planning.service.EditionContext;
import dev.sylvain.planning.service.edition.EditionService;
import dev.sylvain.planning.service.referentiel.ParametresRepository;
import dev.sylvain.planning.solver.ConstraintCatalog;
import io.quarkus.logging.Log;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.util.Set;
import java.util.TreeSet;

/**
 * Loads the rule batches of the classpath at boot (ADR 0152), so that a rule
 * with incomplete metadata or a name two batches — or a batch and the
 * catalogue — both claim stops the application here, with the message naming
 * the rule and the batches, rather than at the first screen that reads the
 * catalogue.
 *
 * <p>It also warns, never refuses, about a batch taken away while an edition
 * still holds a setting (switch, weight or level) for one of its rules: the
 * setting is kept in the database and does nothing without the rule.</p>
 */
@ApplicationScoped
public class RuleBatchesCheck {

    @Inject
    EditionService editions;

    @Inject
    EditionContext editionContext;

    @Inject
    ParametresRepository parametres;

    void check(@Observes StartupEvent startup) {
        int n = ConstraintCatalog.batchRules().size();
        if (n > 0) {
            Log.infof("%d rule(s) loaded from rule batches", n);
        }
        try {
            Set<String> orphans = new TreeSet<>();
            for (Edition edition : editions.listEditions()) {
                editionContext.executeIn(edition.getId(), () -> {
                    orphans.addAll(parametres.getEtatsContraintes().keySet());
                    orphans.addAll(parametres.getConstraintWeights().keySet());
                    orphans.addAll(parametres.getNiveauxObligatoires().keySet());
                    return null;
                });
            }
            orphans.removeAll(ConstraintCatalog.PAR_NOM.keySet());
            if (!orphans.isEmpty()) {
                Log.warnf(
                        "Des éditions gardent un réglage (activation, poids ou niveau) pour des règles que le "
                                + "catalogue ne connaît pas : %s. Si elles viennent d'un lot de règles, remettez le "
                                + "jar (RULE_BATCHES_DIR) : sans lui, ces réglages ne font rien.",
                        orphans);
            }
        } catch (RuntimeException e) {
            Log.debugf(e, "The settings of the editions could not be read to look for retired rules");
        }
    }
}
