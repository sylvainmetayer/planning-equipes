package dev.sylvain.planning.batch.candidates;

import dev.sylvain.planning.solver.ConstraintCatalog.Niveau;
import dev.sylvain.planning.solver.batch.PersonView;
import dev.sylvain.planning.solver.batch.PersonWeekRule;
import dev.sylvain.planning.solver.batch.SeatView;
import java.time.LocalDate;
import java.util.List;

/**
 * Stability within a day: one point each time a person's next seat of the same
 * day is on another stand than the one before. A → B → A costs two, so the
 * search sees every walk it saves, not only the number of stands. At most the
 * number of seats held minus one, well under the bound of the contract.
 */
public final class SameStandWithinADay implements PersonWeekRule {

    @Override
    public String name() {
        return "garderLeMemeStandDansLaJournee";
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
        return "Dans une même journée, garder une personne sur le même stand : chaque passage d'un stand à un"
                + " autre entre deux postes du même jour coûte un point.";
    }

    @Override
    public String descriptionEnglish() {
        return "Within one day, keep a person on the same stand: each move from one stand to another between two"
                + " seats of the same day costs one point.";
    }

    @Override
    public String shortLabelFrench() {
        return "Même stand dans la journée";
    }

    @Override
    public String shortLabelEnglish() {
        return "Same stand within a day";
    }

    @Override
    public boolean activeByDefault() {
        return false;
    }

    @Override
    public int penalty(PersonView person, List<SeatView> seats, List<LocalDate> eventDays) {
        int changes = 0;
        for (int i = 1; i < seats.size(); i++) { // sorted by date, then start
            SeatView before = seats.get(i - 1);
            SeatView seat = seats.get(i);
            if (seat.date().equals(before.date()) && !seat.standId().equals(before.standId())) {
                changes++;
            }
        }
        return changes;
    }
}
