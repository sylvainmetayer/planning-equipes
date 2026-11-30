package dev.sylvain.planning.api;

import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.journal.CurrentAction;
import dev.sylvain.planning.service.journee.NoteSiegeRepository.Key;
import dev.sylvain.planning.service.journee.NoteSiegeService;
import dev.sylvain.planning.service.journee.NoteSiegeService.NoteSiegeView;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * The free note of a seat of the plan, keyed by the seat's natural key. Read by the whole
 * organisation; never part of anything sent to an animateur.
 */
@Path("/notes-sieges")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class NoteSiegeResource {

    private final NoteSiegeService service;

    private final CurrentAction currentAction;

    @Inject
    public NoteSiegeResource(NoteSiegeService service, CurrentAction currentAction) {
        this.service = service;
        this.currentAction = currentAction;
    }

    /**
     * What a screen sends to lay or change a note.
     *
     * @param modifieLe the stamp read with the note, absent for a note believed new
     */
    @Schema(requiredProperties = {"texte"})
    public record NoteSiegeWrite(
            String texte, @Schema(nullable = true) Instant modifieLe) {}

    /** The notes of the edition, or only those of {@code jour} (AAAA-MM-JJ). */
    @GET
    public List<NoteSiegeView> list(@QueryParam("jour") String jour) {
        return service.list(jour == null || jour.isBlank() ? null : day(jour));
    }

    /** Lays or changes the note of the seat group (stand, day, hours); 409 when written since. */
    @PUT
    @Path("/{standId}/{jour}/{heureDebut}/{heureFin}")
    public NoteSiegeView save(
            @PathParam("standId") String standId,
            @PathParam("jour") String jour,
            @PathParam("heureDebut") String heureDebut,
            @PathParam("heureFin") String heureFin,
            NoteSiegeWrite write) {
        if (write == null) {
            throw new BusinessError.Invalid("Note manquante");
        }
        currentAction.champsModifies(List.of("texte"));
        return service.save(key(standId, jour, heureDebut, heureFin), write.texte(), write.modifieLe());
    }

    /** Deletes the note — an orphan included; with {@code modifieLe}, only if it is still that one. */
    @DELETE
    @Path("/{standId}/{jour}/{heureDebut}/{heureFin}")
    public Response delete(
            @PathParam("standId") String standId,
            @PathParam("jour") String jour,
            @PathParam("heureDebut") String heureDebut,
            @PathParam("heureFin") String heureFin,
            @QueryParam("modifieLe") String modifieLe) {
        Instant expected;
        try {
            expected = modifieLe == null || modifieLe.isBlank() ? null : Instant.parse(modifieLe);
        } catch (DateTimeParseException _) {
            throw new BusinessError.Invalid("Date de modification illisible : " + modifieLe);
        }
        service.delete(key(standId, jour, heureDebut, heureFin), expected);
        return Response.noContent().build();
    }

    private static Key key(String standId, String jour, String heureDebut, String heureFin) {
        return new Key(standId, day(jour), time(heureDebut), time(heureFin));
    }

    private static LocalDate day(String jour) {
        try {
            return LocalDate.parse(jour);
        } catch (DateTimeParseException _) {
            throw new BusinessError.Invalid("Journée illisible : " + jour + " (attendu AAAA-MM-JJ)");
        }
    }

    private static LocalTime time(String heure) {
        try {
            return LocalTime.parse(heure);
        } catch (DateTimeParseException _) {
            throw new BusinessError.Invalid("Heure illisible : " + heure + " (attendu HH:mm)");
        }
    }
}
