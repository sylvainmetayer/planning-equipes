package dev.sylvain.planning.lot.exemple;

import dev.sylvain.planning.solver.ConstraintCatalog.Niveau;
import dev.sylvain.planning.solver.batch.PersonWeekRule;
import dev.sylvain.planning.solver.batch.SeatView;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * An isolated day: a day worked alone between two rest days, or a single rest
 * day between two days worked. Each costs one point.
 *
 * <p>A worked day counts only when the person also works before and after it
 * (a lone first or last day is the edge of a series, not a hole in one); a rest
 * day counts only when the days on both sides are worked. A day with no timeslot
 * in the edition is a rest day.</p>
 */
public final class JourneeIsolee implements PersonWeekRule {

    @Override
    public String name() {
        return "eviterJourneeIsolee";
    }

    @Override
    public Niveau defaultLevel() {
        return Niveau.SOFT;
    }

    @Override
    public String category() {
        return "Qualité d'organisation";
    }

    @Override
    public String descriptionFrench() {
        return "Éviter une journée travaillée seule entre deux jours de repos, ou un jour de repos seul entre deux"
                + " journées travaillées : chacune coûte un point.";
    }

    @Override
    public String descriptionEnglish() {
        return "Avoid a day worked alone between two rest days, or a single rest day between two days worked:"
                + " each costs one point.";
    }

    @Override
    public String shortLabelFrench() {
        return "Journées isolées";
    }

    @Override
    public String shortLabelEnglish() {
        return "Isolated days";
    }

    @Override
    public boolean activeByDefault() {
        return false;
    }

    @Override
    public int penalty(String animateurId, List<SeatView> seats) {
        Set<LocalDate> worked = seats.stream().map(SeatView::date).collect(Collectors.toSet());
        LocalDate first = worked.stream().min(LocalDate::compareTo).orElseThrow();
        LocalDate last = worked.stream().max(LocalDate::compareTo).orElseThrow();
        int isolated = 0;
        for (LocalDate day : worked) {
            boolean before = worked.contains(day.minusDays(1));
            boolean after = worked.contains(day.plusDays(1));
            if (!before && !after && day.isAfter(first) && day.isBefore(last)) {
                isolated++;
            }
            if (!after && worked.contains(day.plusDays(2))) {
                isolated++;
            }
        }
        return isolated;
    }
}
