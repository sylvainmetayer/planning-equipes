package dev.sylvain.planning.mcp;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.sylvain.planning.service.BusinessError;
import io.quarkiverse.mcp.server.ToolCallException;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

/**
 * The three calls of issue #529, through the real CDI chain: what the assistant
 * gets back is the sentence the domain wrote, not « Internal error ».
 *
 * <p>Three tools of three different families on purpose — the defect was in
 * the MCP floor, not in any one tool, and the interceptor is bound to the tool
 * classes rather than written into them. The fourth case is the one an
 * assistant hits before the tool body ever runs: an edition that does not
 * exist is refused by {@code EditionCibleeInterceptor}, and that refusal —
 * the one listing the editions there are — has to travel too, which is what
 * places {@code RefusMetierInterceptor} outside it.</p>
 */
@QuarkusTest
class RefusMetierMcpToolsTest {

    @Inject
    CreneauMcpTools creneauTools;

    @Inject
    GenerateurCreneauxMcpTools generateurTools;

    @Inject
    ContrainteMcpTools contrainteTools;

    /** The REST route answers 400 here; over MCP the same refusal comes back with its sentence. */
    @Test
    void aLegalOrBaseRuleHasNoLevelToChoose() {
        for (String rule : java.util.List.of("dureeQuotidienneMax", "posteDoitEtrePourvu")) {
            for (String level : java.util.List.of("OBLIGATOIRE", "PREFERENCE_LEGERE")) {
                assertThatThrownBy(() -> contrainteTools.modifyContrainte(rule, null, null, null, level, "E1"))
                        .isInstanceOf(ToolCallException.class)
                        .hasCauseInstanceOf(BusinessError.Invalid.class)
                        .hasMessageContaining(rule)
                        .hasMessageContaining("pas de niveau à choisir");
            }
        }
    }

    @Test
    void aDateInTheWrongFormatStatesTheExpectedFormat() {
        assertThatThrownBy(() -> creneauTools.createCreneau("18/07/2026", "09:00", "12:00", "E1"))
                .isInstanceOf(ToolCallException.class)
                .hasCauseInstanceOf(BusinessError.Invalid.class)
                .hasMessageContaining("18/07/2026")
                .hasMessageContaining("AAAA-MM-JJ");
    }

    @Test
    void aRecurrenceWithoutAWindowGivesAnExample() {
        assertThatThrownBy(() -> generateurTools.applyGeneration(
                        "recurrence", "", null, null, null, null, null, null, null, null, null, "E1"))
                .isInstanceOf(ToolCallException.class)
                .hasCauseInstanceOf(BusinessError.Invalid.class)
                .hasMessageContaining("fenetres")
                .hasMessageContaining("10:00-12:00,14:00-18:00");
    }

    @Test
    void anUnreadableVacationIsQuoted() {
        assertThatThrownBy(() -> generateurTools.modifyGabarit("Jour normal", "neuf heures", null, null, null, "E1"))
                .isInstanceOf(ToolCallException.class)
                .hasCauseInstanceOf(BusinessError.Invalid.class)
                .hasMessageContaining("neuf heures");
    }

    @Test
    void anUnknownEditionListsTheEditions() {
        assertThatThrownBy(() -> creneauTools.listCreneaux("edition-qui-nexiste-pas"))
                .isInstanceOf(ToolCallException.class)
                .hasCauseInstanceOf(BusinessError.Invalid.class)
                .hasMessageContaining("lister_editions");
    }
}
