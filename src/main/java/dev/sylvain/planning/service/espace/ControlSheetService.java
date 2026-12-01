package dev.sylvain.planning.service.espace;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.Emplacement;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.SeatPlaces;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.export.ControlSheetPdf;
import dev.sylvain.planning.service.export.ExportProvenance;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import dev.sylvain.planning.service.solve.PlanningPersistenceService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The control-room sheet of one day (ADR 0144). It reads what the Aujourd'hui screen reads — the
 * plan in place, not the published one — since the paper replaces that screen when the network fails.
 *
 * <p>Whole day, not only what is left: the sheet is printed the evening before. Names and phone
 * numbers come from the fiches, never from a view another screen already filtered.</p>
 */
@ApplicationScoped
public class ControlSheetService {

    private final ReferenceDataService referenceDataService;
    private final PlanningPersistenceService persistenceService;
    private final JourJClock clock;
    private final ExportProvenance provenance;
    private final ControlSheetPdf pdf;

    @Inject
    public ControlSheetService(
            ReferenceDataService referenceDataService,
            PlanningPersistenceService persistenceService,
            JourJClock clock,
            ExportProvenance provenance,
            ControlSheetPdf pdf) {
        this.referenceDataService = referenceDataService;
        this.persistenceService = persistenceService;
        this.clock = clock;
        this.provenance = provenance;
        this.pdf = pdf;
    }

    /** The document and the day it is about, which names the file. */
    public record Sheet(LocalDate jour, byte[] content) {
        @Override
        public boolean equals(Object other) {
            return other instanceof Sheet(LocalDate day, byte[] bytes)
                    && jour.equals(day)
                    && java.util.Arrays.equals(content, bytes);
        }

        @Override
        public int hashCode() {
            return 31 * jour.hashCode() + java.util.Arrays.hashCode(content);
        }

        // Never the content: it holds phone numbers.
        @Override
        public String toString() {
            return "Sheet[" + jour + ", " + content.length + " bytes]";
        }
    }

    /** @param date the day, {@code null} for the one under way (the screen's own default) */
    public Sheet sheet(LocalDate date) {
        LocalDate jour = date != null
                ? date
                : TimeslotWindows.currentDay(
                        referenceDataService.listCreneaux(), clock.today().atTime(clock.now()));
        if (jour == null) {
            throw new BusinessError.Invalid("Aucune journée à imprimer : l'édition n'a pas de créneau.");
        }
        PlanningEvenement plan = persistenceService.loadPersistedPlanning();
        List<PosteAffectation> seats = plan.getPostes() == null ? List.of() : plan.getPostes();
        // The origin of a seat split on the day is history: its continuation is the seat.
        Set<String> continued = SeatPlaces.continuedIds(seats);
        Map<String, String> closures = referenceDataService.listStands().stream()
                .flatMap(stand -> StandClosureService.closureOf(stand, jour).stream())
                .collect(Collectors.toMap(
                        StandClosureService.StandClosure::standId, closure -> closure.sinceSentence()));
        List<ControlSheetPdf.Line> lines = seats.stream()
                .filter(seat -> seat.getStand() != null
                        && seat.getCreneau() != null
                        && jour.equals(seat.getCreneau().getDate())
                        && !continued.contains(seat.getId()))
                .map(seat -> line(seat, closures.get(seat.getStand().getId())))
                .sorted(Comparator.comparing(ControlSheetPdf.Line::standNom, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(ControlSheetPdf.Line::debut)
                        .thenComparing(ControlSheetPdf.Line::fin)
                        .thenComparing(
                                line -> line.person() == null ? "" : line.person(), String.CASE_INSENSITIVE_ORDER))
                .toList();
        return new Sheet(jour, pdf.render(jour, lines, provenance.courante(), Instant.now()));
    }

    private static ControlSheetPdf.Line line(PosteAffectation seat, String closure) {
        Animateur holder = seat.getAnimateur();
        Creneau slot = seat.getCreneau();
        Emplacement place = seat.getStand().getEmplacement();
        String phone = holder == null
                        || holder.getTelephone() == null
                        || holder.getTelephone().isBlank()
                ? null
                : holder.getTelephone().trim();
        return new ControlSheetPdf.Line(
                seat.getStand().getNom(),
                place == null || place.getNom() == null || place.getNom().isBlank() ? null : place.getNom(),
                seat.heureDebutEffectif() != null ? seat.heureDebutEffectif() : slot.getHeureDebut(),
                seat.heureFinEffectif() != null ? seat.heureFinEffectif() : slot.getHeureFin(),
                holder == null ? null : holder.nomAffiche(),
                phone,
                closure);
    }
}
