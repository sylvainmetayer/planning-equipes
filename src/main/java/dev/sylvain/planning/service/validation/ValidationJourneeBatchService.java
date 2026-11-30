package dev.sylvain.planning.service.validation;

import dev.sylvain.planning.domain.DayState;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.solve.RefusedWhileSolving;
import dev.sylvain.planning.service.validation.ValidationPrerequisService.Prerequis;
import dev.sylvain.planning.service.validation.ValidationPrerequisService.PrerequisJournee;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * Moves several consecutive days to one state in one gesture: a loop over
 * {@link ValidationJourneeService#setState}, each day under the same rules and the same refusals
 * as when it is moved alone, written one after the other and not as a whole — like an import, a
 * refusal in the middle leaves the days before it moved and says so. A day is always either read
 * (a reading, no lock) or frozen (both): each day is written by the service that owns that rule.
 * Nothing is stored here.
 */
@ApplicationScoped
public class ValidationJourneeBatchService {

    /** What became of one day of the batch. */
    public enum Issue {
        /** Moved to the asked state. */
        POSEE,
        /** Was already in it: nothing written, its comment untouched. */
        DEJA,
        /** The day's own rules refused it ({@code raison} says which). */
        REFUSEE,
        /** Left alone: no timeslot that day, or the caller asked to pass it. */
        PASSEE
    }

    /** Why a day was passed, in {@link DayResult#raison}. */
    public static final String SANS_CRENEAU = "sans_creneau";

    public static final String CHOISIE = "choisie";

    /**
     * A day of the range before anything is written.
     *
     * @param sansCreneau no timeslot that day: it cannot be read or frozen, and is passed
     * @param prerequis   what is to check on that day (empty for a day without timeslot)
     */
    public record DayPreview(
            LocalDate jour, DayState etat, boolean sansCreneau, boolean tousSatisfaits, List<Prerequis> prerequis) {}

    /**
     * What happened to one day.
     *
     * @param raison for {@code REFUSEE} the refusal's sentence, for {@code PASSEE} {@link #SANS_CRENEAU} or
     *               {@link #CHOISIE}; absent otherwise
     */
    public record DayResult(
            LocalDate jour,
            Issue issue,
            @Schema(nullable = true) String raison) {}

    /** The outcome of the batch, counted and day by day. */
    public record BatchReport(
            DayState etat, int posees, int dejaDansCetEtat, int refusees, int passees, List<DayResult> jours) {}

    private final ValidationJourneeService validations;

    private final ValidationPrerequisService prerequis;

    @Inject
    public ValidationJourneeBatchService(ValidationJourneeService validations, ValidationPrerequisService prerequis) {
        this.validations = validations;
        this.prerequis = prerequis;
    }

    /** The days of the range with their state and what to check on each, before any write. */
    public List<DayPreview> preview(LocalDate debut, LocalDate fin) {
        List<LocalDate> days = range(debut, fin);
        Set<LocalDate> withSlots = validations.joursEvenement();
        List<LocalDate> toCheck = days.stream().filter(withSlots::contains).toList();
        List<PrerequisJournee> checked = toCheck.isEmpty() ? List.of() : prerequis.prerequis(toCheck);
        List<DayPreview> previews = new ArrayList<>();
        for (LocalDate day : days) {
            PrerequisJournee found = checked.stream()
                    .filter(candidate -> day.equals(candidate.jour()))
                    .findFirst()
                    .orElse(null);
            previews.add(new DayPreview(
                    day,
                    validations.stateOf(day),
                    found == null,
                    found != null && found.tousSatisfaits(),
                    found == null ? List.of() : found.prerequis()));
        }
        return previews;
    }

    /**
     * The days of the range with a prerequisite known to be missed (an empty seat, a hard breach...):
     * what a caller passes by default. A prerequisite the application cannot check (« non vérifié »)
     * is not a reason to pass a day.
     */
    public Set<LocalDate> listNotReady(LocalDate debut, LocalDate fin) {
        Set<LocalDate> days = new TreeSet<>();
        preview(debut, fin).stream()
                .filter(day -> !day.sansCreneau()
                        && day.prerequis().stream().anyMatch(item -> item.connu() && !item.satisfait()))
                .forEach(day -> days.add(day.jour()));
        return days;
    }

    /**
     * Moves every day of {@code debut}..{@code fin} to {@code etat}, except {@code passer}.
     * Refused as a whole, before anything is written, while a solve holds the edition, for a
     * reversed range or one that leaves the event.
     */
    @RefusedWhileSolving
    public BatchReport setStates(
            LocalDate debut, LocalDate fin, DayState etat, String commentaire, Collection<LocalDate> passer) {
        if (etat == null) {
            throw new BusinessError.Invalid("État manquant : A_RELIRE, RELUE ou FIGEE");
        }
        List<LocalDate> days = range(debut, fin);
        Set<LocalDate> withSlots = validations.joursEvenement();
        Set<LocalDate> skipped = passer == null ? Set.of() : Set.copyOf(passer);
        List<DayResult> results = new ArrayList<>();
        for (LocalDate day : days) {
            results.add(one(day, etat, commentaire, withSlots.contains(day), skipped.contains(day)));
        }
        return new BatchReport(
                etat,
                count(results, Issue.POSEE),
                count(results, Issue.DEJA),
                count(results, Issue.REFUSEE),
                count(results, Issue.PASSEE),
                results);
    }

    private DayResult one(LocalDate day, DayState etat, String commentaire, boolean hasSlots, boolean skipped) {
        if (!hasSlots && etat != DayState.A_RELIRE) {
            return new DayResult(day, Issue.PASSEE, SANS_CRENEAU);
        }
        if (skipped) {
            return new DayResult(day, Issue.PASSEE, CHOISIE);
        }
        if (validations.stateOf(day) == etat) {
            return new DayResult(day, Issue.DEJA, null);
        }
        try {
            validations.setState(day, etat, commentaire);
            return new DayResult(day, Issue.POSEE, null);
        } catch (BusinessError refused) {
            return new DayResult(day, Issue.REFUSEE, refused.getMessage());
        }
    }

    private static int count(List<DayResult> results, Issue issue) {
        return (int) results.stream().filter(result -> result.issue() == issue).count();
    }

    /** The days from {@code debut} to {@code fin} included, within the event's own span. */
    private List<LocalDate> range(LocalDate debut, LocalDate fin) {
        if (debut == null || fin == null) {
            throw new BusinessError.Invalid("Plage manquante : indiquez le premier et le dernier jour");
        }
        if (fin.isBefore(debut)) {
            throw new BusinessError.Invalid("Plage inversée : le " + debut + " vient après le " + fin);
        }
        TreeSet<LocalDate> grid = new TreeSet<>(validations.joursEvenement());
        if (grid.isEmpty()) {
            throw new BusinessError.Invalid("Aucun créneau dans l'édition : aucune journée à relire.");
        }
        LocalDate first = grid.first();
        LocalDate last = grid.last();
        if (debut.isBefore(first) || fin.isAfter(last)) {
            throw new BusinessError.Invalid("La plage sort de l'événement, qui va du " + first + " au " + last + ".");
        }
        return debut.datesUntil(fin.plusDays(1)).toList();
    }
}
