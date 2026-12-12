package dev.sylvain.planning.batch.example;

import dev.sylvain.planning.solver.ConstraintCatalog.Niveau;
import dev.sylvain.planning.solver.batch.PersonView;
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
 * <p>Days are the days of the event, as the engine hands them over: a date with
 * no timeslot at all is neither a day worked nor a rest day, it is not there.
 * Worked on Tuesday and Thursday of an edition closed on Wednesday costs
 * nothing; worked on all three days of a Monday/Wednesday/Friday edition costs
 * nothing either. A worked day counts only when the person also works before
 * and after it (a lone first or last day is the edge of a series, not a hole in
 * one); a rest day counts only when the days on both sides are worked.</p>
 */
public final class IsolatedDay implements PersonWeekRule {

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
    public int penalty(PersonView person, List<SeatView> seats, List<LocalDate> eventDays) {
        Set<LocalDate> worked = seats.stream().map(SeatView::date).collect(Collectors.toSet());
        LocalDate first = seats.get(0).date(); // sorted by date
        LocalDate last = seats.get(seats.size() - 1).date();
        int isolated = 0;
        for (int i = 1; i < eventDays.size() - 1; i++) {
            LocalDate day = eventDays.get(i);
            boolean before = worked.contains(eventDays.get(i - 1));
            boolean after = worked.contains(eventDays.get(i + 1));
            boolean here = worked.contains(day);
            if (here && !before && !after && first.isBefore(day) && last.isAfter(day)) {
                isolated++;
            }
            if (!here && before && after) {
                isolated++;
            }
        }
        return isolated;
    }
}
