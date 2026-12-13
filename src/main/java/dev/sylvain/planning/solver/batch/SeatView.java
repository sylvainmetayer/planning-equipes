package dev.sylvain.planning.solver.batch;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Set;

/** What a {@link SingleSeatRule} may read of a seat: a read-only copy, never the domain object. */
public record SeatView(
        String seatId,
        String standId,
        Set<String> standTypologies,
        boolean premium,
        boolean exhausting,
        LocalDate date,
        LocalTime start,
        LocalTime end) {}
