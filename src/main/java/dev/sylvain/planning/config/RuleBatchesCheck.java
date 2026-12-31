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
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;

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
        List<String> ids;
        try {
            ids = editions.listEditions().stream().map(Edition::getId).toList();
        } catch (RuntimeException e) {
            Log.warn("The editions could not be listed to look for settings of retired rules", e);
            return;
        }
        warnAboutOrphans(
                ids,
                id -> editionContext.executeIn(id, () -> {
                    Set<String> names =
                            new TreeSet<>(parametres.getEtatsContraintes().keySet());
                    names.addAll(parametres.getConstraintWeights().keySet());
                    names.addAll(parametres.getNiveauxObligatoires().keySet());
                    return names;
                }),
                ConstraintCatalog.PAR_NOM.keySet());
    }

    /**
     * Reads the setting names of each edition, one at a time — an edition that
     * cannot be read is said and the others are still read — and warns about
     * those the catalogue does not know.
     */
    static void warnAboutOrphans(
            List<String> editionIds, Function<String, Set<String>> settingNamesOf, Set<String> known) {
        Map<String, Set<String>> byEdition = new TreeMap<>();
        for (String id : editionIds) {
            try {
                byEdition.put(id, settingNamesOf.apply(id));
            } catch (RuntimeException e) {
                Log.warn("The settings of edition " + id + " could not be read to look for retired rules", e);
            }
        }
        String warning = orphanWarning(byEdition, known);
        if (warning != null) {
            Log.warn(warning);
        }
    }

    /**
     * The warning for settings kept under names the catalogue does not know,
     * naming the editions that keep them by id, or {@code null} when there is
     * none. It does not assume a batch: a rule of the product retired by a
     * release leaves the same trace.
     */
    static String orphanWarning(Map<String, Set<String>> settingNamesByEdition, Set<String> known) {
        Set<String> orphans = new TreeSet<>();
        Set<String> editionIds = new TreeSet<>();
        settingNamesByEdition.forEach((edition, names) -> {
            Set<String> unknown = new TreeSet<>(names);
            unknown.removeAll(known);
            if (!unknown.isEmpty()) {
                orphans.addAll(unknown);
                editionIds.add(edition);
            }
        });
        if (orphans.isEmpty()) {
            return null;
        }
        return "Des éditions (" + String.join(", ", editionIds) + ") gardent un réglage (activation, poids ou "
                + "niveau) pour des règles que le catalogue ne connaît pas : " + orphans + " ; si elles viennent "
                + "d'un lot de règles, remettez son jar (RULE_BATCHES_DIR) : sans lui, ces réglages ne font rien, "
                + "et un export de l'édition les écrit mais son import les laisse de côté.";
    }
}
