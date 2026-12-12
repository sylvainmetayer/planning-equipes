package dev.sylvain.planning.solver.batch;

import dev.sylvain.planning.solver.ConstraintCatalog.Niveau;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * A neutral example of a rule on the seats of a person, registered for the
 * tests only: a point per distinct day worked beyond three, one per day of the event
 * off inside the person's span, one more for a minor on some day of the event, and one more when
 * the first seat of the person (the sorted views' first) is on a premium stand.
 * The second term reads the order of the views, which both engines must agree on.
 */
public final class ExampleWeekBatch implements RuleBatch {

    @Override
    public String name() {
        return "example-week";
    }

    @Override
    public List<SingleSeatRule> rules() {
        return List.of();
    }

    @Override
    public List<PersonWeekRule> personWeekRules() {
        return List.of(new ScatteredWeek());
    }

    static final class ScatteredWeek implements PersonWeekRule {

        @Override
        public String name() {
            return "eviterSemaineDispersee";
        }

        @Override
        public Niveau defaultLevel() {
            return Niveau.MEDIUM;
        }

        @Override
        public String category() {
            return "Qualité d'organisation";
        }

        @Override
        public String descriptionFrench() {
            return "Éviter qu'une personne travaille sur plus de trois jours différents.";
        }

        @Override
        public String descriptionEnglish() {
            return "Avoid a person working on more than three different days.";
        }

        @Override
        public String shortLabelFrench() {
            return "Semaine dispersée";
        }

        @Override
        public String shortLabelEnglish() {
            return "Scattered week";
        }

        @Override
        public boolean levelAdjustable() {
            return true;
        }

        @Override
        public int penalty(PersonView person, List<SeatView> seats, List<LocalDate> eventDays) {
            Set<LocalDate> worked = seats.stream().map(SeatView::date).collect(Collectors.toSet());
            LocalDate first = seats.get(0).date();
            LocalDate last = seats.get(seats.size() - 1).date();
            // The days off inside the person's span: reads the days of the event, which both engines must agree on.
            long off = eventDays.stream()
                    .filter(d -> d.isAfter(first) && d.isBefore(last) && !worked.contains(d))
                    .count();
            return (int) Math.max(0, worked.size() - 3)
                    + (seats.get(0).premium() ? 1 : 0)
                    + (int) off
                    + (person.minor() ? 1 : 0);
        }
    }
}
