package dev.sylvain.planning.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;

class RuleBatchesCheckTest {

    @Test
    void settingsKeptForNamesTheCatalogueDoesNotKnowAreNamedWithTheirEditionsWithoutAssumingABatch() {
        String warning = RuleBatchesCheck.orphanWarning(
                Map.of("E1", Set.of("regleRetiree", "posteDoitEtrePourvu"), "E2", Set.of("posteDoitEtrePourvu")),
                Set.of("posteDoitEtrePourvu"));

        assertThat(warning)
                .contains("regleRetiree", "(E1)", "que le catalogue ne connaît pas", "si elles viennent d'un lot")
                .doesNotContain("posteDoitEtrePourvu")
                .doesNotContain("E2");
    }

    @Test
    void noOrphanNoWarning() {
        assertThat(RuleBatchesCheck.orphanWarning(Map.of("E1", Set.of("a")), Set.of("a", "b")))
                .isNull();
        assertThat(RuleBatchesCheck.orphanWarning(Map.of(), Set.of())).isNull();
    }

    /** An edition that cannot be read is said at WARN, and the others are still read and warned about. */
    @Test
    void anUnreadableEditionIsSaidAndTheOthersAreStillRead() {
        List<LogRecord> logged = new ArrayList<>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                logged.add(record);
            }

            @Override
            public void flush() {}

            @Override
            public void close() {}
        };
        Logger root = Logger.getLogger("");
        root.addHandler(handler);
        try {
            RuleBatchesCheck.warnAboutOrphans(
                    List.of("E1", "E2", "E3"),
                    id -> {
                        if (id.equals("E2")) {
                            throw new IllegalStateException("database down");
                        }
                        return Set.of("regleRetiree");
                    },
                    Set.of());
        } finally {
            root.removeHandler(handler);
        }

        List<String> warnings = logged.stream()
                .filter(r -> r.getLevel().intValue() == Level.WARNING.intValue())
                .map(LogRecord::getMessage)
                .toList();
        assertThat(warnings).anyMatch(w -> w.contains("E2") && w.contains("could not be read"));
        assertThat(warnings).anyMatch(w -> w.contains("(E1, E3)") && w.contains("regleRetiree"));
    }
}
