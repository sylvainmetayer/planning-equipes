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
 * setting is kept in the database and does nothing without the rule; an import
 * leaves it out, with a warning.</p>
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
            String warning = orphanWarning(orphans, ConstraintCatalog.PAR_NOM.keySet());
            if (warning != null) {
                Log.warn(warning);
            }
        } catch (RuntimeException e) {
            Log.warn("The settings of the editions could not be read to look for retired rules", e);
        }
    }

    /**
     * The warning for settings kept under names the catalogue does not know, or
     * {@code null} when there is none. It does not assume a batch: a rule of the
     * product retired by a release leaves the same trace.
     */
    static String orphanWarning(Set<String> settingNames, Set<String> known) {
        Set<String> orphans = new TreeSet<>(settingNames);
        orphans.removeAll(known);
        if (orphans.isEmpty()) {
            return null;
        }
        return "Des éditions gardent un réglage (activation, poids ou niveau) pour des règles que le catalogue ne "
                + "connaît pas : " + orphans + " ; si elles viennent d'un lot de règles, remettez son jar "
                + "(RULE_BATCHES_DIR) : sans lui, ces réglages ne font rien, et un export de l'édition les écrit mais "
                + "son import les laisse de côté.";
    }
}
