package dev.sylvain.planning.service.analyse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import dev.sylvain.planning.service.analyse.StaffingAnalyzer.BorneRetenue;
import dev.sylvain.planning.service.analyse.StaffingAnalyzer.CompetenceStaffing;
import dev.sylvain.planning.service.analyse.StaffingAnalyzer.StaffingSummary;
import dev.sylvain.planning.service.analyse.StaffingAnalyzer.TypologieStaffing;
import dev.sylvain.planning.service.analyse.StaffingHistoryAnalyzer.PastAbsence;
import dev.sylvain.planning.service.analyse.StaffingHistoryAnalyzer.PastCategories;
import dev.sylvain.planning.service.analyse.StaffingHistoryAnalyzer.StaffingHistory;
import dev.sylvain.planning.service.analyse.StaffingHistoryAnalyzer.TypologieHistory;
import dev.sylvain.planning.service.analyse.StaffingHistoryAnalyzer.TypologieKpi;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The Besoin screen against the past editions: which game category is less
 * well staffed than before, and the absence margin beside the minimum.
 */
class StaffingHistoryAnalyzerTest {

    /** Today: 4 specialists for 40 h of Jeux de plateau, 10 for 20 h of Escape. */
    private static final StaffingSummary COURANT = summary(
            10,
            ligne("T1", "Jeux de plateau", false, 40, 4),
            ligne("T2", "Escape game", false, 20, 10),
            ligne("P", "Polyvalent", true, 30, 2));

    @Test
    void aCategoryWellBelowTheMedianOfTwoPastEditionsIsFlagged() {
        StaffingHistory history = StaffingHistoryAnalyzer.analyze(
                COURANT,
                "E3",
                List.of(
                        past("E1", "2024", kpi("T1", "Jeux de plateau", 40, 8)),
                        past("E2", "2025", kpi("T1", "Jeux de plateau", 20, 4))),
                List.of());

        TypologieHistory plateau = row(history, "T1");
        assertThat(plateau.ratioReference()).isCloseTo(0.2, within(1e-9));
        assertThat(plateau.ecart()).isCloseTo(-0.5, within(1e-9));
        assertThat(plateau.alerte()).isTrue();
        assertThat(plateau.editionsReference()).containsExactly("2024", "2025");
        assertThat(history.typologiesEnRetrait()).isEqualTo(1);
    }

    @Test
    void exactlyAQuarterBelowIsFlaggedAndLessIsNot() {
        StaffingHistory history = StaffingHistoryAnalyzer.analyze(
                summary(10, ligne("T1", "Jeux", false, 40, 3), ligne("T2", "Escape", false, 25, 2)),
                "E3",
                List.of(
                        past("E1", "2024", kpi("T1", "Jeux", 10, 1), kpi("T2", "Escape", 10, 1)),
                        past("E2", "2025", kpi("T1", "Jeux", 20, 2), kpi("T2", "Escape", 10, 1))),
                List.of());

        // 0.075 against 0.1: a quarter below. 0.08 against 0.1: a fifth.
        assertThat(row(history, "T1").ecart()).isCloseTo(-0.25, within(1e-9));
        assertThat(row(history, "T1").alerte()).isTrue();
        assertThat(row(history, "T2").ecart()).isCloseTo(-0.2, within(1e-9));
        assertThat(row(history, "T2").alerte()).isFalse();
    }

    @Test
    void aRenamedCategoryIsPairedByItsId() {
        StaffingHistory history = StaffingHistoryAnalyzer.analyze(
                COURANT,
                "E3",
                List.of(
                        past("E1", "2024", kpi("T1", "Plateau", 40, 8)),
                        past("E2", "2025", kpi("T1", "Plateau", 40, 8))),
                List.of());

        assertThat(row(history, "T1").ratioReference()).isCloseTo(0.2, within(1e-9));
    }

    @Test
    void aCategoryUnderAnotherIdIsPairedByItsLabelAccentsAndCaseAside() {
        StaffingHistory history = StaffingHistoryAnalyzer.analyze(
                COURANT,
                "E3",
                List.of(
                        // T1 was another category that year: the label wins over the id.
                        past("E1", "2024", kpi("T1", "Ambiance", 10, 9), kpi("T7", "JEUX DE PLATEAU", 40, 8)),
                        past("E2", "2025", kpi("T9", "jeux de plâteau", 40, 8))),
                List.of());

        assertThat(row(history, "T1").ratioReference()).isCloseTo(0.2, within(1e-9));
    }

    @Test
    void aCategoryAbsentFromTheHistoryHasNoReferenceAndNoAlert() {
        StaffingHistory history = StaffingHistoryAnalyzer.analyze(
                COURANT,
                "E3",
                List.of(
                        past("E1", "2024", kpi("T1", "Jeux de plateau", 40, 8)),
                        past("E2", "2025", kpi("T1", "Jeux de plateau", 40, 8))),
                List.of());

        TypologieHistory escape = row(history, "T2");
        assertThat(escape.ratioReference()).isNull();
        assertThat(escape.ecart()).isNull();
        assertThat(escape.alerte()).isFalse();
        assertThat(escape.editionsReference()).isEmpty();
    }

    @Test
    void onePastEditionIsNoHistory() {
        StaffingHistory history = StaffingHistoryAnalyzer.analyze(
                COURANT, "E3", List.of(past("E1", "2024", kpi("T1", "Jeux de plateau", 40, 80))), List.of());

        assertThat(row(history, "T1").ratioReference()).isNull();
        assertThat(history.typologiesEnRetrait()).isZero();
    }

    @Test
    void theCurrentEditionIsNeverItsOwnReference() {
        StaffingHistory history = StaffingHistoryAnalyzer.analyze(
                COURANT,
                "E3",
                List.of(
                        past("E3", "2026", kpi("T1", "Jeux de plateau", 40, 80)),
                        past("E1", "2024", kpi("T1", "Jeux de plateau", 40, 80))),
                List.of(new PastAbsence("E3", "2026", 0.5), new PastAbsence("E1", "2024", 0.1)));

        assertThat(row(history, "T1").ratioReference()).isNull();
        assertThat(history.absence().tauxMedian()).isNull();
    }

    @Test
    void thePolyvalentRowIsLeftOut() {
        StaffingHistory history = StaffingHistoryAnalyzer.analyze(COURANT, "E3", List.of(), List.of());

        assertThat(history.parTypologie())
                .extracting(TypologieHistory::typologie)
                .containsExactly("T1", "T2");
        assertThat(StaffingHistoryAnalyzer.figuresOf(COURANT))
                .extracting(TypologieKpi::typologie)
                .containsExactly("T1", "T2");
    }

    @Test
    void withNobodyEnteredNothingIsFlagged() {
        StaffingHistory history = StaffingHistoryAnalyzer.analyze(
                summary(0, ligne("T1", "Jeux de plateau", false, 40, 0)),
                "E3",
                List.of(
                        past("E1", "2024", kpi("T1", "Jeux de plateau", 40, 8)),
                        past("E2", "2025", kpi("T1", "Jeux de plateau", 40, 8))),
                List.of());

        assertThat(row(history, "T1").ecart()).isCloseTo(-1, within(1e-9));
        assertThat(row(history, "T1").alerte()).isFalse();
    }

    @Test
    void theAbsenceMarginIsTheMedianRateBesideTheMinimumItNeverChanges() {
        StaffingHistory history = StaffingHistoryAnalyzer.analyze(
                COURANT,
                "E3",
                List.of(),
                List.of(
                        new PastAbsence("E1", "2023", 0.05),
                        new PastAbsence("E2", "2024", 0.20),
                        new PastAbsence("E4", "2025", 0.10)));

        assertThat(history.absence().tauxMedian()).isCloseTo(0.10, within(1e-9));
        assertThat(history.absence().minimumTotal()).isEqualTo(COURANT.minimumTotal());
        // 45 ÷ 0.9 = 50.
        assertThat(history.absence().effectifSuggere()).isEqualTo(50);
        assertThat(history.absence().editions()).containsExactly("2023", "2024", "2025");
    }

    @Test
    void oneMeasuredEditionGivesNoAbsenceMargin() {
        StaffingHistory history =
                StaffingHistoryAnalyzer.analyze(COURANT, "E3", List.of(), List.of(new PastAbsence("E1", "2024", 0.1)));

        assertThat(history.absence().tauxMedian()).isNull();
        assertThat(history.absence().effectifSuggere()).isNull();
    }

    private static TypologieHistory row(StaffingHistory history, String typologie) {
        return history.parTypologie().stream()
                .filter(ligne -> ligne.typologie().equals(typologie))
                .findFirst()
                .orElseThrow();
    }

    private static PastCategories past(String id, String nom, TypologieKpi... lignes) {
        return new PastCategories(id, nom, List.of(lignes));
    }

    private static TypologieKpi kpi(String id, String label, double heures, int specialistes) {
        return new TypologieKpi(id, label, heures, specialistes);
    }

    private static TypologieStaffing ligne(
            String id, String label, boolean polyvalent, double heures, int specialistes) {
        return new TypologieStaffing(
                id,
                label,
                polyvalent,
                10,
                heures,
                1,
                1,
                1,
                0,
                1,
                1,
                1,
                null,
                0,
                1,
                BorneRetenue.PIC_SIMULTANE,
                specialistes,
                0);
    }

    private static StaffingSummary summary(int animateurs, TypologieStaffing... lignes) {
        return new StaffingSummary(
                List.of(),
                List.of(),
                null,
                0,
                0,
                0,
                null,
                0,
                0,
                0,
                0,
                0,
                45,
                BorneRetenue.PIC_SIMULTANE,
                45,
                false,
                0,
                null,
                45,
                0,
                0,
                0,
                0,
                0,
                new CompetenceStaffing(List.of(lignes), 0, 0, 0, 0, 0, animateurs, true, 0),
                List.of());
    }
}
