package dev.sylvain.planning.batch.candidates;

import dev.sylvain.planning.solver.ConstraintCatalog.Niveau;
import dev.sylvain.planning.solver.batch.PersonView;
import dev.sylvain.planning.solver.batch.PersonWeekRule;
import dev.sylvain.planning.solver.batch.SeatView;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Variety from one day to the next: one point per stand a person holds on a day
 * of the event and on the day of the event before it. Days are the event's, as
 * the engine hands them over: a closed Wednesday is not there, so Tuesday and
 * Thursday follow each other; a rest day between two days worked breaks the
 * run. At most the number of seats held, well under the bound of the contract.
 */
public final class VaryStandFromDayToDay implements PersonWeekRule {

    @Override
    public String name() {
        return "varierDeStandDUnJourALAutre";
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
        return "D'un jour de l'événement au suivant, faire changer une personne de stand : chaque stand qu'elle"
                + " tient deux jours de suite coûte un point. Un jour sans créneau ne compte pas, un jour de"
                + " repos coupe la suite.";
    }

    @Override
    public String descriptionEnglish() {
        return "From one day of the event to the next, move a person to another stand: each stand they hold two"
                + " days running costs one point. A day with no timeslot does not count, a rest day breaks the"
                + " run.";
    }

    @Override
    public String shortLabelFrench() {
        return "Varier de stand d'un jour à l'autre";
    }

    @Override
    public String shortLabelEnglish() {
        return "Vary the stand from day to day";
    }

    @Override
    public boolean activeByDefault() {
        return false;
    }

    @Override
    public int penalty(PersonView person, List<SeatView> seats, List<LocalDate> eventDays) {
        Map<LocalDate, Set<String>> standsByDay = seats.stream()
                .collect(Collectors.groupingBy(
                        SeatView::date, Collectors.mapping(SeatView::standId, Collectors.toSet())));
        int repeated = 0;
        for (int i = 1; i < eventDays.size(); i++) {
            Set<String> before = standsByDay.getOrDefault(eventDays.get(i - 1), Set.of());
            for (String stand : standsByDay.getOrDefault(eventDays.get(i), Set.of())) {
                if (before.contains(stand)) {
                    repeated++;
                }
            }
        }
        return repeated;
    }
}
