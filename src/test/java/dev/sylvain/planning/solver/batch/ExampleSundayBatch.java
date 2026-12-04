package dev.sylvain.planning.solver.batch;

import dev.sylvain.planning.domain.NiveauCompetence;
import dev.sylvain.planning.solver.ConstraintCatalog.Niveau;
import java.time.DayOfWeek;
import java.util.List;

/**
 * A neutral example batch, registered for the tests only (its
 * {@code META-INF/services} file lives in {@code src/test/resources}): the
 * default build loads none. One rule: a beginner on a stand on a Sunday costs
 * a point, two when that person is a minor that day.
 */
public final class ExampleSundayBatch implements RuleBatch {

    @Override
    public String name() {
        return "example-sunday";
    }

    @Override
    public List<SingleSeatRule> rules() {
        return List.of(new BeginnerOnSunday());
    }

    static final class BeginnerOnSunday implements SingleSeatRule {

        @Override
        public String name() {
            return "eviterDebutantLeDimanche";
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
            return "Éviter qu'un débutant tienne un stand le dimanche (deux points s'il est mineur ce jour-là).";
        }

        @Override
        public String descriptionEnglish() {
            return "Avoid a beginner holding a stand on a Sunday (two points when a minor that day).";
        }

        @Override
        public String shortLabelFrench() {
            return "Débutants le dimanche";
        }

        @Override
        public String shortLabelEnglish() {
            return "Beginners on Sundays";
        }

        @Override
        public boolean levelAdjustable() {
            return true;
        }

        @Override
        public int penalty(SeatView seat, PersonView person) {
            boolean beginner = seat.standTypologies().stream()
                    .anyMatch(typologie -> person.competences().get(typologie) == NiveauCompetence.DEBUTANT);
            if (!beginner || seat.date().getDayOfWeek() != DayOfWeek.SUNDAY) {
                return 0;
            }
            return person.minorOnSeatDay() ? 2 : 1;
        }
    }
}
