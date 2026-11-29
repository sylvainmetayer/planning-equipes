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
}
