package dev.sylvain.planning.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

class RetiredVariablesTest {

    @Test
    void nothingSetSaysNothing() {
        assertThat(RetiredVariables.warnings(Map.<String, String>of()::get)).isEmpty();
    }

    @Test
    void theRemovedEngineChoiceIsNamedAndNeverPrintedBack() {
        assertThat(RetiredVariables.sixZeroWarnings(Map.of("SOLVER_ENGINE", "timefold")::get))
                .singleElement()
                .asString()
                .contains("SOLVER_ENGINE", "n'a plus aucun effet", "6.0")
                .doesNotContain("timefold");
        assertThat(RetiredVariables.sixZeroWarnings(Map.of("SOLVER_ENGINE", " ")::get))
                .isEmpty();
    }

    @Test
    void aVariableRetiredIn60IsNamedWithoutItsValue() {
        assertThat(RetiredVariables.sixZeroWarnings(Map.<String, String>of()::get))
                .isEmpty();
        assertThat(RetiredVariables.sixZeroWarnings(Map.of("MESSAGE_EQUIPE_FENETRE", "PT2H")::get))
                .singleElement()
                .asString()
                .contains("MESSAGE_EQUIPE_FENETRE", "6.0")
                .doesNotContain("PT2H");
    }

    @Test
    void blankValueIsNotSet() {
        assertThat(RetiredVariables.warnings(Map.of("LEGAL_CONTACT", "  ")::get))
                .isEmpty();
    }

    @Test
    void aSetVariableIsNamedWithTheKeyThatReplacesIt() {
        assertThat(RetiredVariables.warnings(Map.of("BRANDING_PDF_ACCENT", "#123456")::get))
                .singleElement()
                .asString()
                .contains("BRANDING_PDF_ACCENT", "n'a plus aucun effet", "pdf-accent", "BRANDING_COLORS");
    }

    @Test
    void theValueIsNeverPrinted() {
        // A retired variable may hold personal data (a publisher's address): the log names it, never shows it.
        String secret = java.util.UUID.randomUUID().toString();

        assertThat(RetiredVariables.warnings(Map.of("LEGAL_EDITEUR", secret)::get))
                .singleElement()
                .asString()
                .contains("LEGAL_EDITEUR", "LEGAL_MENTIONS")
                .doesNotContain(secret);
    }

    /** Every name 4.0 grouped is in the list, and the kept names are not. */
    @Test
    void everyGroupedNameIsRetiredAndTheKeptOnesAreNot() {
        assertThat(GroupedVariables.ENTRIES)
                .hasSize(23)
                .filteredOn(entry -> entry.retired() != null)
                .hasSize(22)
                .allSatisfy(entry -> assertThat(RetiredVariables.warnings(Map.of(entry.retired(), "x")::get))
                        .hasSize(1));
        assertThat(
                        RetiredVariables.warnings(Map.of(
                                "BRANDING_IMAGES",
                                "logo=a",
                                "LEGAL_DEMO_INSTANCE",
                                "true",
                                "REMOTE_USER_ENABLED",
                                "true")::get))
                .isEmpty();
    }

    @Test
    void formerSecretKeyAloneWarnsAndIsStillRead() throws Exception {
        assertThat(RetiredVariables.renamedWarnings(Map.of("WEBHOOKS_SECRET_KEY", "abc")::get))
                .singleElement()
                .asString()
                .contains("WEBHOOKS_SECRET_KEY", "INSTANCE_SECRET_KEY", "encore lu")
                .doesNotContain("abc");
        assertThat(secretKeyFrom(Map.of("WEBHOOKS_SECRET_KEY", "old"))).isEqualTo("old");
    }

    @Test
    void newSecretKeyAloneSaysNothingAndIsRead() throws Exception {
        assertThat(RetiredVariables.renamedWarnings(Map.of("INSTANCE_SECRET_KEY", "new")::get))
                .isEmpty();
        assertThat(secretKeyFrom(Map.of("INSTANCE_SECRET_KEY", "new"))).isEqualTo("new");
        assertThat(secretKeyFrom(Map.of())).isEmpty();
    }

    @Test
    void bothNamesWithDifferentValuesLetTheNewOneWinAndSaySo() throws Exception {
        Map<String, String> env = Map.of("WEBHOOKS_SECRET_KEY", "old", "INSTANCE_SECRET_KEY", "new");
        assertThat(RetiredVariables.renamedWarnings(env::get))
                .singleElement()
                .asString()
                .contains("valeurs différentes", "INSTANCE_SECRET_KEY l'emporte")
                .doesNotContain("old", "new");
        assertThat(secretKeyFrom(env)).isEqualTo("new");
    }

    /** A variable passed through blank (a compose file) is not a key: the former name, when set, still opens the secrets. */
    @Test
    void aBlankNewNameFallsBackOnTheFormerOneAndTheWarningIsTrue() throws Exception {
        Map<String, String> env = Map.of("WEBHOOKS_SECRET_KEY", "old", "INSTANCE_SECRET_KEY", "");
        assertThat(secretKeyFrom(env)).isEqualTo("old");
        assertThat(RetiredVariables.renamedWarnings(env::get))
                .singleElement()
                .asString()
                .contains("encore lu");
        assertThat(secretKeyFrom(Map.of("WEBHOOKS_SECRET_KEY", "old", "INSTANCE_SECRET_KEY", "  ")))
                .isEqualTo("old");
        assertThat(secretKeyFrom(Map.of("INSTANCE_SECRET_KEY", ""))).isEmpty();
    }

    /** What the real application.properties resolves the key to, with {@code env} as the environment. */
    private static String secretKeyFrom(Map<String, String> env) throws Exception {
        java.util.Properties props = new java.util.Properties();
        try (var in = RetiredVariablesTest.class.getResourceAsStream("/application.properties")) {
            props.load(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8));
        }
        var config = new io.smallrye.config.SmallRyeConfigBuilder()
                .addDefaultInterceptors()
                .withSources(
                        new io.smallrye.config.PropertiesConfigSource(
                                Map.of(
                                        "planning.webhooks.secret-key",
                                        props.getProperty("planning.webhooks.secret-key"),
                                        "planning.webhooks.former-secret-key",
                                        props.getProperty("planning.webhooks.former-secret-key")),
                                "app",
                                100),
                        new io.smallrye.config.PropertiesConfigSource(env, "env", 300))
                .build();
        return ConfigWebhooks.effectiveSecretKey(
                        config.getOptionalValue("planning.webhooks.secret-key", String.class),
                        config.getOptionalValue("planning.webhooks.former-secret-key", String.class))
                .orElse("");
    }
}
