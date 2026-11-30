package dev.sylvain.planning.service.export;

import dev.sylvain.planning.service.analyse.EquiteService.RapportEquite;
import dev.sylvain.planning.service.analyse.EquiteService.SyntheseColonne;
import dev.sylvain.planning.service.analyse.RealisedVsPlanned;
import dev.sylvain.planning.service.analyse.TypologieAnalyzer.RapportTypologies;
import dev.sylvain.planning.service.espace.EchangeStatistics;
import java.time.Instant;
import java.util.List;

/**
 * What the end-of-event summary says, gathered from the services that already
 * compute it: the measure of the realised against the published plan, the
 * hours' synthesis of the equity table, the swap statistics and the plan read
 * by game category. Counts and aggregates only — nothing here names a person.
 *
 * @param provenance the published plan the summary is about, and its edition
 * @param report     the realised against the published plan
 * @param animateurs how many animateurs hold at least one seat
 * @param hours      median, min and max of the hours per animateur,
 *                   {@code null} when nobody holds a seat
 * @param exchanges  the swap statistics of the whole edition
 * @param coverage   seats and hours held per game category, never per person
 * @param generatedAt when the document is written
 */
public record BilanEvenement(
        ExportProvenance.Provenance provenance,
        RealisedVsPlanned report,
        int animateurs,
        SyntheseColonne hours,
        EchangeStatistics exchanges,
        List<Coverage> coverage,
        Instant generatedAt) {

    /** One game category as the plan holds it: its seats and its hours. */
    public record Coverage(String label, int seats, double hours) {}

    /** The summary, every figure copied from the output of the service that computes it. */
    public static BilanEvenement of(
            ExportProvenance.Provenance provenance,
            RealisedVsPlanned report,
            RapportEquite equite,
            EchangeStatistics exchanges,
            RapportTypologies typologies,
            Instant generatedAt) {
        return new BilanEvenement(
                provenance,
                report,
                equite.lignes().size(),
                equite.syntheses().get(dev.sylvain.planning.service.analyse.EquiteService.HEURES_TOTAL),
                exchanges,
                typologies.typologies().stream()
                        .filter(line -> line.postes() > 0)
                        .map(line -> new Coverage(line.label(), line.postes(), line.heures()))
                        .toList(),
                generatedAt);
    }
}
