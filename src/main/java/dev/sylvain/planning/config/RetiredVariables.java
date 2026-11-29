package dev.sylvain.planning.config;

import io.quarkus.logging.Log;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import java.util.List;
import java.util.function.UnaryOperator;

/**
 * Says, at boot, that an environment variable the operator still sets no
 * longer does anything. A removed variable must not fail an upgrade nor go
 * quiet: it is read only to be named, and the application starts either way.
 *
 * <p>The list holds what the last major removed: the {@code BRANDING_*} and
 * {@code LEGAL_*} names 4.0 grouped, read through the whole 4.x and no longer
 * since 5.0 ({@link GroupedVariables}). The variables 4.0 itself retired (the
 * proxy-header mode, the on-demand machine launcher, the plateau ceiling)
 * were named here through the 4.x; their warning went with 5.0, as this one
 * goes with the next major.</p>
 *
 * <p>The same observer logs what {@link GroupedVariables} finds wrong in a
 * grouped variable (an unknown key, a segment that is not a pair): one place
 * speaks at boot about the variables of the environment.</p>
 */
@ApplicationScoped
public class RetiredVariables {

    /** The retired variables {@code env} sets to a non-blank value, as warning lines. Never a value. */
    static List<String> warnings(UnaryOperator<String> env) {
        return GroupedVariables.ENTRIES.stream()
                .filter(e -> {
                    String value = env.apply(e.retired());
                    return value != null && !value.isBlank();
                })
                .map(e -> "La variable " + e.retired() + " n'a plus aucun effet : elle est retirée en 5.0. Posez la "
                        + "clé " + e.key() + " de " + e.group() + " (site/src/docs/installer/passer-a-la-5-0.md).")
                .toList();
    }

    void warn(@Observes StartupEvent startup) {
        warnings(System::getenv).forEach(Log::warn);
        GroupedVariables.warnings(System::getenv).forEach(Log::warn);
    }
}
