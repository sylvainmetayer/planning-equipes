package dev.sylvain.planning.service.analyse;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.PastHorizon;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.Test;

/** What of the clock the kept feasibility check is filed under. */
class FeasibilityServiceTest {

    private static final LocalDate JOUR = LocalDate.of(2026, 7, 10);

    private static Creneau dated(LocalDate date) {
        Creneau creneau = new Creneau();
        creneau.setDate(date);
        creneau.setHeureDebut(LocalTime.of(14, 0));
        return creneau;
    }

    @Test
    void theTimeOfDayCountsOnlyWhenATimeslotIsDatedToday() {
        PastHorizon morning = new PastHorizon(JOUR, LocalTime.of(9, 0));
        PastHorizon evening = new PastHorizon(JOUR, LocalTime.of(20, 0));
        List<Creneau> otherDays = List.of(dated(JOUR.minusDays(1)), dated(JOUR.plusDays(1)));
        List<Creneau> today = List.of(dated(JOUR));

        assertThat(FeasibilityService.horizonKey(morning, otherDays))
                .isEqualTo(FeasibilityService.horizonKey(evening, otherDays));
        assertThat(FeasibilityService.horizonKey(morning, today))
                .isNotEqualTo(FeasibilityService.horizonKey(evening, today));
        assertThat(FeasibilityService.horizonKey(morning, otherDays))
                .isNotEqualTo(
                        FeasibilityService.horizonKey(new PastHorizon(JOUR.plusDays(1), LocalTime.NOON), otherDays));
        assertThat(FeasibilityService.horizonKey(null, today)).isNull();
    }
}
