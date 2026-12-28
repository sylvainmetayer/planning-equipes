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

/** The journal without a container: the grouping by fiche, its refused period, and the id a line keeps. */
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

    /** PostgreSQL refuses U+0000 in any text, and a tool argument can carry one: the line is written without it. */
    @Test
    void aNulInTheIdIsDroppedFromTheLine() {
        List<EntreeJournal> written = new ArrayList<>();
        JournalActionRepository repository = new JournalActionRepository(null) {
            @Override
            public void append(EntreeJournal entree) {
                written.add(entree);
            }
        };

        new JournalActionService(repository, null, Duration.ofDays(90))
                .recordAction(
                        CatalogueActions.systeme("STAND_SUPPRIME"),
                        Acteur.ASSISTANT,
                        null,
                        "nul\u0000nul",
                        List.of(),
                        404);

        assertThat(written).extracting(EntreeJournal::entiteId).containsExactly("nulnul");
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
