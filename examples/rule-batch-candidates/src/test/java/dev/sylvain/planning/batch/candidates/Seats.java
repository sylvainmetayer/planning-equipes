package dev.sylvain.planning.batch.candidates;

import dev.sylvain.planning.solver.batch.PersonView;
import dev.sylvain.planning.solver.batch.SeatView;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Builds the views a test hands to a rule: seats written "day:hour:stand", sorted as the engines sort them. */
final class Seats {

    static final PersonView PERSON = new PersonView(Map.of(), false, false);

    private Seats() {}

    static LocalDate july(int d) {
        return LocalDate.of(2026, 7, d);
    }

    static List<LocalDate> days(int... days) {
        return Arrays.stream(days).mapToObj(Seats::july).toList();
    }

    /** "3:9:A" is a seat on stand A, July 3rd, from 9 to 10. */
    static List<SeatView> seats(String... specs) {
        return Arrays.stream(specs)
                .map(spec -> {
                    String[] p = spec.split(":");
                    int hour = Integer.parseInt(p[1]);
                    return new SeatView(
                            spec,
                            p[2],
                            Set.of(),
                            false,
                            false,
                            july(Integer.parseInt(p[0])),
                            LocalTime.of(hour, 0),
                            LocalTime.of(hour + 1, 0));
                })
                .toList();
    }
}
