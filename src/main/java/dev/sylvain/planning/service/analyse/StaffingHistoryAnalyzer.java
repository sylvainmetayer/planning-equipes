package dev.sylvain.planning.service.analyse;

import dev.sylvain.planning.service.analyse.StaffingAnalyzer.StaffingSummary;
import dev.sylvain.planning.service.analyse.StaffingAnalyzer.TypologieStaffing;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * The Besoin screen read against the editions before it — for information,
 * never a bound: nothing here changes the exact minimum, and nothing blocks a
 * calcul.
 *
 * <ul>
 * <li><b>A game category less well staffed than before.</b> Its indicator is
 * the specialists per hour to fill — what {@link TypologieStaffing} counts —
 * so that a shorter edition is not « under-staffed » for having fewer people.
 * The reference is the median of the past editions that document the
 * category, each read on its latest indicators row; the current edition is
 * never its own reference. With fewer than {@link #MIN_EDITIONS} of them
 * there is no reference at all, and below it by {@link #ALERT_GAP} or worse
 * the category is flagged — unless no animateur is entered yet, which the
 * screen already says louder.</li>
 * </ul>
 *
 * <p>Categories are paired by id and label first, then by label alone — case,
 * accents and punctuation aside —, then by id alone: an id is a per-edition
 * counter, and last year's {@code T1} may be another category altogether when
 * the editions were not duplicated, while a category renamed in a duplicated
 * edition keeps its id. The polyvalent row is left out: it measures
 * versatility, not a competence.</p>
 *
 * <p>Pure and static, so its tests need no database.</p>
 */
public final class StaffingHistoryAnalyzer {

    /** At least this many past editions must document a figure before it becomes a reference. */
    public static final int MIN_EDITIONS = 2;

    /** A category this far below its reference, or further, is flagged. */
    public static final double ALERT_GAP = -0.25;

    private StaffingHistoryAnalyzer() {}

    /**
     * One game category as a finished calcul saw it, kept in its indicators
     * row: no person, counts only. The label is copied so the row survives a
     * rename or a deletion.
     */
    public record TypologieKpi(String typologie, String label, double heures, int specialistes) {}

    /** The latest indicators of one past edition that carry the categories. */
    public record PastCategories(String editionId, String editionNom, List<TypologieKpi> parTypologie) {}

    /**
     * One game category of the current edition against the past ones.
     *
     * @param ratio             specialists per hour to fill, today
     * @param ratioReference    the median of the past editions, {@code null} with
     *                          fewer than {@link #MIN_EDITIONS} of them
     * @param ecart             {@code ratio / ratioReference − 1}, {@code null}
     *                          without a reference
     * @param alerte            {@code ecart} at {@link #ALERT_GAP} or worse, with
     *                          somebody entered
     * @param editionsReference the names of the editions the median is read on
     */
    public record TypologieHistory(
            String typologie,
            String label,
            double ratio,
            @Schema(nullable = true) Double ratioReference,
            @Schema(nullable = true) Double ecart,
            boolean alerte,
            List<String> editionsReference) {}

    /** {@code GET /api/staffing/historique}. */
    public record StaffingHistory(List<TypologieHistory> parTypologie, int typologiesEnRetrait) {}

    /** What a finished calcul keeps of the categories: the polyvalent row aside, as the comparison reads them. */
    public static List<TypologieKpi> figuresOf(StaffingSummary summary) {
        return summary.parCompetence().parTypologie().stream()
                .filter(ligne -> !ligne.polyvalent())
                .map(ligne -> new TypologieKpi(ligne.typologie(), ligne.label(), ligne.heures(), ligne.specialistes()))
                .toList();
    }

    public static StaffingHistory analyze(StaffingSummary current, String currentEditionId, List<PastCategories> past) {
        List<PastCategories> passees = past.stream()
                .filter(edition -> !Objects.equals(edition.editionId(), currentEditionId))
                .toList();
        boolean equipeConnue = current.parCompetence().animateursTotal() > 0;
        List<TypologieHistory> lignes = new ArrayList<>();
        for (TypologieKpi ligne : figuresOf(current)) {
            if (ligne.heures() <= 0) {
                continue;
            }
            List<Double> ratios = new ArrayList<>();
            List<String> noms = new ArrayList<>();
            for (PastCategories edition : passees) {
                match(ligne, edition.parTypologie())
                        .filter(passee -> passee.heures() > 0)
                        .ifPresent(passee -> {
                            ratios.add(passee.specialistes() / passee.heures());
                            noms.add(edition.editionNom() == null ? edition.editionId() : edition.editionNom());
                        });
            }
            double ratio = ligne.specialistes() / ligne.heures();
            Double reference = ratios.size() >= MIN_EDITIONS ? median(ratios) : null;
            Double ecart = reference == null || reference <= 0 ? null : ratio / reference - 1;
            lignes.add(new TypologieHistory(
                    ligne.typologie(),
                    ligne.label(),
                    ratio,
                    reference,
                    ecart,
                    equipeConnue && ecart != null && ecart <= ALERT_GAP + 1e-9,
                    reference == null ? List.of() : List.copyOf(noms)));
        }
        return new StaffingHistory(List.copyOf(lignes), (int)
                lignes.stream().filter(TypologieHistory::alerte).count());
    }

    /** By id and label, then by label, then by id — see the class javadoc. */
    static Optional<TypologieKpi> match(TypologieKpi ligne, List<TypologieKpi> passees) {
        if (passees == null) {
            return Optional.empty();
        }
        String libelle = labelKey(ligne.label());
        Optional<TypologieKpi> memeId = passees.stream()
                .filter(passee -> Objects.equals(passee.typologie(), ligne.typologie()))
                .findFirst();
        return memeId.filter(passee -> labelKey(passee.label()).equals(libelle))
                .or(() -> passees.stream()
                        .filter(passee ->
                                !libelle.isEmpty() && labelKey(passee.label()).equals(libelle))
                        .findFirst())
                .or(() -> memeId);
    }

    /** Case, accents and punctuation aside, as the animateurs' import pairs names. */
    static String labelKey(String label) {
        return label == null
                ? ""
                : Normalizer.normalize(label, Normalizer.Form.NFD)
                        .replaceAll("\\p{M}+", "")
                        .toLowerCase(Locale.ROOT)
                        .replaceAll("[^a-z0-9]+", " ")
                        .trim();
    }

    static double median(List<Double> valeurs) {
        List<Double> triees = valeurs.stream().sorted().toList();
        int n = triees.size();
        return n % 2 == 1 ? triees.get(n / 2) : (triees.get(n / 2 - 1) + triees.get(n / 2)) / 2;
    }
}
