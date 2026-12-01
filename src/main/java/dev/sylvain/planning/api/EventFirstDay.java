package dev.sylvain.planning.api;

import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.referentiel.JoursEvenement;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import java.time.LocalDate;

/**
 * The first day of the edition a request reads, read once per request: the date {@link LecteurTokenMask}
 * tells a minor by, for every animateur of the response. {@code null} when the edition has no timeslot
 * (an edition's dates are derived, never stored) or the request names no edition.
 */
@RequestScoped
public class EventFirstDay {

    private final ReferenceDataService referenceData;

    private LocalDate value;

    private boolean read;

    @Inject
    public EventFirstDay(ReferenceDataService referenceData) {
        this.referenceData = referenceData;
    }

    LocalDate value() {
        if (!read) {
            read = true;
            try {
                JoursEvenement jours = JoursEvenement.of(referenceData.listCreneaux());
                value = jours.isEmpty() ? null : jours.first();
            } catch (BusinessError noEdition) {
                // A response outside any edition: no bounds, so no answer rather than a guess.
                value = null;
            }
        }
        return value;
    }
}
