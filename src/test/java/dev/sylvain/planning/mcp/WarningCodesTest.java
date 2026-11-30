package dev.sylvain.planning.mcp;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.service.referentiel.Avertissement;
import dev.sylvain.planning.service.referentiel.TypeAvertissement;
import java.util.List;
import org.junit.jupiter.api.Test;

class WarningCodesTest {

    @Test
    void anAssistantGetsTheCodeAndNeverTheTarget() {
        Avertissement avertissement =
                Avertissement.of(TypeAvertissement.MINEUR_PENDANT_EVENEMENT, "message", List.of("A1"));
        assertThat(avertissement.targets()).isNotEmpty();

        assertThat(WarningCodes.of(List.of(avertissement))).containsExactly("MINEUR_PENDANT_EVENEMENT");
    }
}
