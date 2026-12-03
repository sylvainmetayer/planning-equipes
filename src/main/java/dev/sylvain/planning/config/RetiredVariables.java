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
                .filter(e -> e.retired() != null)
                .filter(e -> {
                    String value = env.apply(e.retired());
                    return value != null && !value.isBlank();
                })
                .map(e -> "La variable " + e.retired() + " n'a plus aucun effet : elle est retirée en 5.0. Posez la "
                        + "clé " + e.key() + " de " + e.group() + " (site/src/docs/installer/passer-a-la-5-0.md).")
                .toList();
    }

    /** The variables 6.0 stopped reading, with what replaces them. */
    static final java.util.Map<String, String> RETIRED_IN_6_0 = java.util.Map.of(
            "SOLVER_ENGINE",
            "le calcul tourne toujours sur le moteur direct, que Timefold arbitre ; retirez la variable "
                    + "(site/src/docs/installer/passer-a-la-6-0.md)",
            "MESSAGE_EQUIPE_MAX_DESTINATAIRES",
            "le message à l'équipe est retiré ; retirez la variable (site/src/docs/installer/passer-a-la-6-0.md)",
            "MESSAGE_EQUIPE_MAX_ENVOIS",
            "le message à l'équipe est retiré ; retirez la variable (site/src/docs/installer/passer-a-la-6-0.md)",
            "MESSAGE_EQUIPE_FENETRE",
            "le message à l'équipe est retiré ; retirez la variable (site/src/docs/installer/passer-a-la-6-0.md)");

    /** The 6.0 retired variables {@code env} sets to a non-blank value, as warning lines. Never a value. */
    static List<String> sixZeroWarnings(UnaryOperator<String> env) {
        return RETIRED_IN_6_0.entrySet().stream()
                .filter(e -> {
                    String value = env.apply(e.getKey());
                    return value != null && !value.isBlank();
                })
                .map(e -> "La variable " + e.getKey() + " n'a plus aucun effet : elle est retirée en 6.0, "
                        + e.getValue() + ".")
                .toList();
    }

    static final String SECRET_KEY = "INSTANCE_SECRET_KEY";
    static final String FORMER_SECRET_KEY = "WEBHOOKS_SECRET_KEY";

    /**
     * {@code WEBHOOKS_SECRET_KEY} was renamed {@link #SECRET_KEY} when the key began to
     * encrypt the TOTP secrets too. The former name is still read (application.properties
     * falls back on it) so that an update blocks nobody and the same value keeps opening
     * what is already stored; the new one wins when both are set. Never a value.
     */
    static List<String> renamedWarnings(UnaryOperator<String> env) {
        String former = env.apply(FORMER_SECRET_KEY);
        if (former == null || former.isBlank()) {
            return List.of();
        }
        String current = env.apply(SECRET_KEY);
        if (current == null || current.isBlank()) {
            return List.of("La variable " + FORMER_SECRET_KEY + " s'appelle désormais " + SECRET_KEY
                    + " : l'ancien nom est encore lu, avec la même valeur, mais ce ne sera plus le cas à la prochaine "
                    + "version majeure.");
        }
        return List.of(
                former.equals(current)
                        ? "La variable " + FORMER_SECRET_KEY + " est remplacée par " + SECRET_KEY
                                + " : retirez l'ancienne, qui n'est plus lue que si la nouvelle manque."
                        : "Les variables " + FORMER_SECRET_KEY + " et " + SECRET_KEY
                                + " sont toutes deux posées, avec des valeurs différentes : " + SECRET_KEY
                                + " l'emporte, " + FORMER_SECRET_KEY + " est ignorée. Si des secrets déjà "
                                + "enregistrés ont été chiffrés avec l'ancienne valeur, ils deviendront illisibles.");
    }

    void warn(@Observes StartupEvent startup) {
        renamedWarnings(System::getenv).forEach(Log::warn);
        warnings(System::getenv).forEach(Log::warn);
        sixZeroWarnings(System::getenv).forEach(Log::warn);
        GroupedVariables.warnings(System::getenv).forEach(Log::warn);
    }
}
