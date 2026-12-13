package dev.sylvain.planning.solver.batch;

import dev.sylvain.planning.solver.ConstraintCatalog.Niveau;
import java.util.List;

/**
 * A neutral example rule shipped switched off, registered for the tests only:
 * a point per game category the stand of the seat offers.
 */
public final class ExampleSwitchedOffBatch implements RuleBatch {

    @Override
    public String name() {
        return "example-switched-off";
    }

    @Override
    public List<SingleSeatRule> rules() {
        return List.of(new MultiCategoryStand());
    }

    static final class MultiCategoryStand implements SingleSeatRule {

        @Override
        public String name() {
            return "eviterTypologiesDuStand";
        }

        @Override
        public Niveau defaultLevel() {
            return Niveau.SOFT;
        }

        @Override
        public String category() {
            return "Préférences";
        }

        @Override
        public String descriptionFrench() {
            return "Une pénalité par typologie que propose le stand.";
        }

        @Override
        public String descriptionEnglish() {
            return "One penalty per game category the stand offers.";
        }

        @Override
        public String shortLabelFrench() {
            return "Typologies du stand";
        }

        @Override
        public String shortLabelEnglish() {
            return "Stand categories";
        }

        @Override
        public boolean activeByDefault() {
            return false;
        }

        @Override
        public int penalty(SeatView seat, PersonView person) {
            return seat.standTypologies().size();
        }
    }
}
