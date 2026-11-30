package dev.sylvain.planning.api;

import dev.sylvain.planning.domain.DayState;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.journal.CurrentAction;
import dev.sylvain.planning.service.validation.ValidationJourneeBatchService;
import dev.sylvain.planning.service.validation.ValidationJourneeService;
import dev.sylvain.planning.service.validation.ValidationJourneeService.DayStateView;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * The state of each day of the plan — à relire, relue, figée (ADR 0121).
 */
@Path("/etats-journee")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class DayStateResource {

    private final ValidationJourneeService validationService;

    private final ValidationJourneeBatchService batchService;

    private final CurrentAction currentAction;

    @Inject
    public DayStateResource(
            ValidationJourneeService validationService,
            ValidationJourneeBatchService batchService,
            CurrentAction currentAction) {
        this.validationService = validationService;
        this.batchService = batchService;
        this.currentAction = currentAction;
    }

    /**
     * What a screen sends to move a day.
     *
     * @param commentaire the reading's comment, kept when the day is read or
     *                    frozen, dropped when it goes back to be read
     */
    @Schema(requiredProperties = {"etat"})
    public record DayStateChange(DayState etat, String commentaire) {}

    /**
     * What a screen sends to move the days of a range at once.
     *
     * @param jusqua      the last day of the range (the path names the first)
     * @param commentaire the reading's comment, applied to each day moved; without one, the
     *                    comment of a day's own reading is kept
     * @param passer      days of the range to leave alone, the preview's choice
     */
    @Schema(requiredProperties = {"etat", "jusqua"})
    public record DayStateBatch(DayState etat, String jusqua, String commentaire, List<String> passer) {}

    /** Every day of the edition's grid and its state, in calendar order. */
    @GET
    public List<DayStateView> list() {
        return validationService.states();
    }

    /**
     * Moves one day. {@code FIGEE} lays the day lock down, the two others
     * lift it; nothing else but the Verrouillages screen lays one (ADR 0039).
     */
    @PUT
    @Path("/{jour}")
    public DayStateView set(@PathParam("jour") String jour, DayStateChange change) {
        if (change == null) {
            throw new BusinessError.Invalid("État manquant : A_RELIRE, RELUE ou FIGEE");
        }
        return validationService.setState(day(jour), change.etat(), change.commentaire());
    }

    /** The days from {@code jour} to {@code jusqua}, their state and what to check on each, before any write. */
    @GET
    @Path("/{jour}/apercu")
    public List<ValidationJourneeBatchService.DayPreview> previewBatch(
            @PathParam("jour") String jour, @QueryParam("jusqua") String jusqua) {
        return batchService.preview(day(jour), day(jusqua));
    }

    /**
     * Moves the days from {@code jour} to {@code jusqua} to one state, each by the rules of a single
     * day, and says what became of each: moved, already there, refused, passed. Not atomic.
     */
    @POST
    @Path("/{jour}/lot")
    public ValidationJourneeBatchService.BatchReport setBatch(@PathParam("jour") String jour, DayStateBatch batch) {
        if (batch == null) {
            throw new BusinessError.Invalid("État manquant : A_RELIRE, RELUE ou FIGEE");
        }
        // Names only, never the comment: it is free text.
        currentAction.champsModifies(
                batch.commentaire() == null || batch.commentaire().isBlank()
                        ? List.of("etat", "jusqua")
                        : List.of("etat", "jusqua", "commentaire"));
        return batchService.setStates(
                day(jour),
                day(batch.jusqua()),
                batch.etat(),
                batch.commentaire(),
                batch.passer() == null
                        ? List.of()
                        : batch.passer().stream().map(DayStateResource::day).toList());
    }

    private static LocalDate day(String jour) {
        if (jour == null) {
            throw new BusinessError.Invalid("Journée manquante");
        }
        try {
            return LocalDate.parse(jour);
        } catch (DateTimeParseException _) {
            throw new BusinessError.Invalid("Journée illisible : " + jour + " (attendu AAAA-MM-JJ)");
        }
    }
}
