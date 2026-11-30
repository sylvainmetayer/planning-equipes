package dev.sylvain.planning.service.scenario;

import static dev.sylvain.planning.service.scenario.ScenarioLadder.load;
import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.domain.ParametresLegaux;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.service.analyse.EquiteService;
import dev.sylvain.planning.service.analyse.RealisedVsPlanned;
import dev.sylvain.planning.service.analyse.RealisedVsPlanned.GapCounts;
import dev.sylvain.planning.service.analyse.TypologieAnalyzer;
import dev.sylvain.planning.service.edition.EtiquetteEdition;
import dev.sylvain.planning.service.espace.EchangeStatistics;
import dev.sylvain.planning.service.espace.EchangeStatisticsService;
import dev.sylvain.planning.service.export.BilanEvenement;
import dev.sylvain.planning.service.export.ExportProvenance;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The end-of-event summary against the services that compute its figures, on a
 * shipped scenario solved until feasible: every number of the document is the
 * output of one of them (the document itself is read back in
 * {@code BilanEvenementPdfTest}).
 */
class BilanEvenementScenarioTest {

    private static final String RUNG = "gamme-03-1j-3stands-5animateurs-competences-souhaits";

    @Test
    void everyFigureOfTheSummaryIsTheOneOfTheServiceThatComputesIt() throws Exception {
        PlanningEvenement solved = ScenarioLadder.solveUntilFeasible(load(RUNG), 20);
        EquiteService.RapportEquite equite = EquiteService.compute(solved, new ParametresLegaux(), Set.of());
        TypologieAnalyzer.RapportTypologies typologies =
                TypologieAnalyzer.compute(solved, List.of(), solved.getAnimateurs());
        EchangeStatistics exchanges = EchangeStatisticsService.compute(
                List.of(), null, null, false, ZoneId.of("Europe/Paris"), Map.of(), Map.of());
        RealisedVsPlanned report = new RealisedVsPlanned(
                true,
                dev.sylvain.planning.service.analyse.RealisedSource.RealisedNature.DECLARED,
                true,
                LocalDate.parse("2030-01-01"),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                GapCounts.of(10, 2, 1, 1, 0, 0, 600, 480, 120));
        ExportProvenance.Provenance provenance = new ExportProvenance.Provenance(
                new EtiquetteEdition("Édition d'essai", LocalDate.parse("2027-09-01"), LocalDate.parse("2027-09-01")),
                Instant.parse("2027-08-01T10:00:00Z"),
                ExportProvenance.Nature.PUBLICATION);

        BilanEvenement bilan = BilanEvenement.of(
                provenance, report, equite, exchanges, typologies, Instant.parse("2027-09-02T10:00:00Z"));

        assertThat(bilan.animateurs()).isEqualTo(equite.lignes().size()).isPositive();
        assertThat(bilan.hours()).isEqualTo(equite.syntheses().get(EquiteService.HEURES_TOTAL));
        assertThat(bilan.exchanges()).isSameAs(exchanges);
        assertThat(bilan.report().event()).isEqualTo(report.event());
        assertThat(bilan.coverage())
                .extracting(BilanEvenement.Coverage::label)
                .containsExactlyInAnyOrderElementsOf(typologies.typologies().stream()
                        .filter(line -> line.postes() > 0)
                        .map(TypologieAnalyzer.LigneTypologie::label)
                        .toList());
        assertThat(bilan.coverage().stream()
                        .mapToInt(BilanEvenement.Coverage::seats)
                        .sum())
                .isEqualTo(typologies.typologies().stream()
                        .mapToInt(TypologieAnalyzer.LigneTypologie::postes)
                        .sum());
    }
}
