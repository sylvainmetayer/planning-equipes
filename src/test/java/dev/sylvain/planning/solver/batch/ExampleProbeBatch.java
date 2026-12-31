package dev.sylvain.planning.solver.batch;

import dev.sylvain.planning.solver.ConstraintCatalog.Niveau;
import java.time.LocalDate;
import java.util.List;

/**
 * Two rules shipped switched off, registered for the tests only, whose answer
 * the test chooses through {@link #mode}: one per form. They check what the
 * engines do with a rule that throws or answers beyond its bound while it is
 * off, and on a person who holds more than {@link RuleBatches#MAX_PENALTY} seats.
 */
public final class ExampleProbeBatch implements RuleBatch {

    /** What the probes answer; a test sets it and puts {@link #QUIET} back. */
    public enum Mode {
        QUIET,
        THROW,
        ONE_PER_SEAT,
        AT_BOUND,
        OVER_BOUND,
        /** The seat probe throws for a minor and answers 0 for anyone else; the person probe answers 0. */
        THROW_FOR_A_MINOR
    }

    public static volatile Mode mode = Mode.QUIET;

    @Override
    public String name() {
        return "example-probe";
    }

    @Override
    public List<SingleSeatRule> rules() {
        return List.of(new SeatProbe());
    }

    @Override
    public List<PersonWeekRule> personWeekRules() {
        return List.of(new PersonProbe());
    }

    abstract static class Probe implements BatchRule {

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
            return "Une sonde de test.";
        }

        @Override
        public String descriptionEnglish() {
            return "A test probe.";
        }

        @Override
        public String shortLabelFrench() {
            return "Sonde de test";
        }

        @Override
        public String shortLabelEnglish() {
            return "Test probe";
        }

        @Override
        public boolean activeByDefault() {
            return false;
        }

        /** What the probe answers for {@code seats} seats read. */
        int answer(int seats) {
            return switch (mode) {
                case QUIET, THROW_FOR_A_MINOR -> 0;
                case THROW -> throw new IllegalArgumentException("the probe was called");
                case ONE_PER_SEAT -> seats;
                case AT_BOUND -> RuleBatches.MAX_PENALTY * seats;
                case OVER_BOUND -> RuleBatches.MAX_PENALTY * seats + 1;
            };
        }
    }

    static final class SeatProbe extends Probe implements SingleSeatRule {

        @Override
        public String name() {
            return "regleSondeDuPoste";
        }

        @Override
        public int penalty(SeatView seat, PersonView person) {
            if (mode == Mode.THROW_FOR_A_MINOR && person.minor()) {
                throw new IllegalArgumentException("the probe was called for a minor");
            }
            return answer(1);
        }
    }

    static final class PersonProbe extends Probe implements PersonWeekRule {

        @Override
        public String name() {
            return "regleSondeDeLaPersonne";
        }

        @Override
        public int penalty(PersonView person, List<SeatView> seats, List<LocalDate> eventDays) {
            return answer(seats.size());
        }
    }
}
