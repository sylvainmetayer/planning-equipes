package dev.sylvain.planning.service.journal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.sylvain.planning.service.BusinessError;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The grouping by fiche, without a container: the cut, the incomplete flag and the refused period. */
class JournalActionServiceFichesTest {

    private static JournalActionService service(List<FicheModifiee> rows) {
        JournalActionRepository repository = new JournalActionRepository(null) {
            @Override
            public List<FicheModifiee> groupByFiche(Collection<String> codes, Instant since, Instant until) {
                return rows;
            }
        };
        return new JournalActionService(repository, null, Duration.ofDays(90));
    }

    private static FicheModifiee fiche(String id, Instant at) {
        return new FicheModifiee("ANIMATEUR", id, 1, at, List.of("nom"));
    }

    @Test
    void anAnswerBeyondTheCapIsCutAndSaysSo() {
        List<FicheModifiee> rows = new ArrayList<>();
        for (int i = 0; i <= JournalActionRepository.FICHES_MAX; i++) {
            rows.add(fiche("a" + i, Instant.now()));
        }

        FichesModifiees reponse = service(rows).changedFiches(Instant.now(), null);

        assertThat(reponse.tronque()).isTrue();
        assertThat(reponse.fiches()).hasSize(JournalActionRepository.FICHES_MAX);
    }

    @Test
    void theRowsKeepTheOrderTheDatabaseGaveThem() {
        Instant now = Instant.now();
        FichesModifiees reponse = service(List.of(fiche("recent", now), fiche("old", now.minusSeconds(60))))
                .changedFiches(now, null);

        assertThat(reponse.tronque()).isFalse();
        assertThat(reponse.fiches()).extracting(FicheModifiee::entiteId).containsExactly("recent", "old");
    }

    @Test
    void aPeriodWithNoStartOrOlderThanTheRetentionIsIncomplete() {
        JournalActionService service = service(List.of());

        assertThat(service.changedFiches(null, null).incomplet()).isTrue();
        assertThat(service.changedFiches(Instant.now().minus(Duration.ofDays(100)), null)
                        .incomplet())
                .isTrue();
        assertThat(service.changedFiches(Instant.now().minus(Duration.ofDays(1)), null)
                        .incomplet())
                .isFalse();
    }

    @Test
    void aPeriodEndingBeforeItStartsIsRefusedWithoutEchoingTheInstants() {
        Instant now = Instant.now();

        assertThatThrownBy(() -> service(List.of()).changedFiches(now, now.minusSeconds(1)))
                .isInstanceOf(BusinessError.Invalid.class)
                .hasMessageContaining("jusqua")
                .hasMessageContaining("depuis")
                .hasMessageNotContaining(now.toString());
    }
}
