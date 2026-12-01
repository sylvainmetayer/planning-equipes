package dev.sylvain.planning.api;

import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.espace.ControlSheetService;
import dev.sylvain.planning.service.espace.JourJService;
import dev.sylvain.planning.service.espace.JourJService.AbsenceMarquee;
import dev.sylvain.planning.service.espace.JourJService.EtatJourJ;
import dev.sylvain.planning.service.espace.SignalementAbsenceService;
import dev.sylvain.planning.service.espace.StandClosureService;
import dev.sylvain.planning.service.espace.StandClosureService.ClosureOutcome;
import dev.sylvain.planning.service.espace.StandClosureService.ClosureRequest;
import dev.sylvain.planning.service.espace.StandClosureService.ClosureState;
import dev.sylvain.planning.service.export.ControlSheetPdf;
import dev.sylvain.planning.service.responsable.SignalementManqueService;
import dev.sylvain.planning.service.solve.PlanningWhatIf.SuggestionsReparation;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * The event-day screen (issue #297): mark somebody absent, see who can take
 * their seats, hand one over — without a solve, and without leaving the page.
 *
 * <p>Applying a replacement is <b>not</b> here: it is
 * {@code POST /api/postes/{id}/affectation}, the surgical write the repair
 * assistant already exposes. Two paths writing the same row would be two places
 * to keep the lock rule in.</p>
 *
 * <p>{@code date} names the journée and {@code maintenant} the moment; both
 * default to what the server's own clock says. They are overridable because "the
 * day of the event" is not always the day the operator is sitting in — a
 * rehearsal, a demonstration, a test — and because a screen whose behaviour
 * depends on an unstatable clock cannot be verified.</p>
 *
 * <p>{@code maintenant} is a full instant rather than an hour, because a journée
 * running past midnight puts the two on different calendar dates: at
 * {@code 2026-07-09T01:00} the journée being looked at is still
 * {@code 2026-07-08}.</p>
 */
@Path("/jour-j")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class JourJResource {

    private final JourJService jourJService;

    private final SignalementAbsenceService signalementService;

    private final SignalementManqueService manqueService;

    private final StandClosureService closureService;
    private final ControlSheetService controlSheetService;

    @Inject
    public JourJResource(
            JourJService jourJService,
            SignalementAbsenceService signalementService,
            SignalementManqueService manqueService,
            StandClosureService closureService,
            ControlSheetService controlSheetService) {
        this.jourJService = jourJService;
        this.signalementService = signalementService;
        this.manqueService = manqueService;
        this.closureService = closureService;
        this.controlSheetService = controlSheetService;
    }

    /**
     * The control-room sheet of one day, to print for the day the network fails (ADR 0144): the
     * only document that prints phone numbers, so never for a lecteur and never kept by a cache.
     */
    @GET
    @Path("/feuille-de-regie")
    @NotForLecteur
    @Produces("application/pdf")
    public Response controlSheet(@QueryParam("date") String date) {
        ControlSheetService.Sheet sheet = controlSheetService.sheet(jour(date));
        return Response.ok(sheet.content())
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + ControlSheetPdf.fileName(sheet.jour()) + "\"")
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .build();
    }

    /** The whole screen: remaining timeslots, who is on duty, the holes, the absences. */
    @GET
    public EtatJourJ etat(@QueryParam("date") String date, @QueryParam("maintenant") String maintenant) {
        return jourJService.etat(jour(date), moment(maintenant));
    }

    /**
     * Marks somebody absent for the rest of the day: a forced unavailability on
     * every remaining timeslot, and their seats over those timeslots emptied.
     * Refused as a whole (400) when it would contradict an exception already
     * recorded or free a locked seat.
     */
    @POST
    @Path("/absences")
    public AbsenceMarquee recordAbsence(
            DemandeAbsence demande, @QueryParam("date") String date, @QueryParam("maintenant") String maintenant) {
        String animateurId = demande == null ? null : demande.animateurId();
        return jourJService.recordAbsence(
                animateurId,
                demande == null ? null : demande.raison(),
                jour(date),
                moment(maintenant),
                demande == null ? null : demande.creneauId());
    }

    /**
     * « Marquer absent et remplacer » on an absence reported from an espace
     * (issue #533): the absence marked — the whole day, or the one timeslot of
     * the reported seat — and the report settled. Answers the seats it freed,
     * for the replacement.
     */
    @POST
    @Path("/signalements/{signalementId}/traitement")
    @Consumes(MediaType.WILDCARD)
    public AbsenceMarquee treatAbsenceReport(@PathParam("signalementId") long signalementId) {
        return signalementService.observe(signalementId);
    }

    /** « Classer » a « il manque quelqu'un » reported by a responsable de stand: read, nothing else moves. */
    @POST
    @Path("/manques/{manqueId}/classement")
    @Consumes(MediaType.WILDCARD)
    public Response fileMissingReport(@PathParam("manqueId") long manqueId) {
        manqueService.file(manqueId);
        return Response.noContent().build();
    }

    /**
     * Whether the edition offers « Je ne pourrai pas venir » to the espaces,
     * as Paramètres › Édition sets it.
     */
    @GET
    @Path("/signalements/configuration")
    public ConfigurationSignalements absenceReportsConfiguration() {
        return new ConfigurationSignalements(signalementService.enabled());
    }

    /**
     * Offers the gesture to the espaces, or withdraws it: off, the espaces
     * refuse a report and what was already reported is hidden from them and
     * from this screen. Answers the configuration now in force.
     */
    @PUT
    @Path("/signalements/configuration")
    public ConfigurationSignalements configureAbsenceReports(ConfigurationSignalements configuration) {
        if (configuration == null) {
            throw new BusinessError.Invalid("Indiquez si les signalements d'empêchement sont proposés.");
        }
        signalementService.setEnabled(configuration.actifs());
        return new ConfigurationSignalements(signalementService.enabled());
    }

    /** « Je ne pourrai pas venir », offered to the espaces of the edition or not. */
    @Schema(requiredProperties = {"actifs"})
    public record ConfigurationSignalements(boolean actifs) {}

    /** « Classer »: the report read and filed, nothing touched in the plan. */
    @POST
    @Path("/signalements/{signalementId}/classement")
    @Consumes(MediaType.WILDCARD)
    public Response fileAbsenceReport(@PathParam("signalementId") long signalementId) {
        signalementService.file(signalementId);
        return Response.noContent().build();
    }

    /**
     * Undoes a marked absence — one timeslot with {@code creneauId}, the whole
     * day without. The seats are not handed back: see
     * {@link JourJService#cancelAbsence}.
     */
    @DELETE
    @Path("/absences/{animateurId}")
    public AnnulationAbsence cancelAbsence(
            @PathParam("animateurId") String animateurId,
            @QueryParam("date") String date,
            @QueryParam("creneauId") Long creneauId) {
        return new AnnulationAbsence(jourJService.cancelAbsence(animateurId, jour(date), creneauId));
    }

    /** The stands closed for the rest of today, as « Fermer maintenant » wrote them, and who they freed. */
    @GET
    @Path("/fermetures")
    public ClosureState closures() {
        return closureService.listState();
    }

    /**
     * « Fermer maintenant »: closes the stands from this minute to the end of
     * the day. The seats ahead leave the plan, the one under way is cut at the
     * minute; the people it frees are listed, not replaced.
     */
    @POST
    @Path("/fermetures")
    public ClosureOutcome close(ClosureRequest request) {
        return closureService.close(request);
    }

    /** Reopens a stand closed from the screen: its seats are not handed back. */
    @DELETE
    @Path("/fermetures/{standId}")
    public Response lift(@PathParam("standId") String standId) {
        closureService.lift(standId);
        return Response.noContent().build();
    }

    /**
     * The repair assistant of issue #71 over the <b>persisted</b> plan: same
     * search, same plafond (20 by default, 100 at most), but the caller names a
     * seat instead of uploading the whole planning — this screen runs on a
     * phone in an aisle. {@code depuis} asks for the next batch of the ranked
     * candidates, where a batch without anybody viable stopped.
     */
    @POST
    @Path("/postes/{posteId}/suggestions")
    @Consumes(MediaType.WILDCARD)
    public SuggestionsReparation suggestions(
            @PathParam("posteId") String posteId,
            @QueryParam("plafond") Integer plafond,
            @QueryParam("depuis") Integer depuis) {
        return jourJService.suggestions(posteId, plafond, depuis);
    }

    /**
     * Reads the two URL parameters. A malformed one is a 400 naming it, not the
     * 500 a raw {@code DateTimeParseException} would become — this is transport,
     * which is what a resource is for.
     */
    private static LocalDate jour(String date) {
        if (date == null || date.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(date);
        } catch (DateTimeParseException _) {
            throw new BusinessError.Invalid("Date illisible : « " + date + " » (attendu AAAA-MM-JJ).");
        }
    }

    private static LocalDateTime moment(String maintenant) {
        if (maintenant == null || maintenant.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(maintenant);
        } catch (DateTimeParseException _) {
            throw new BusinessError.Invalid("Moment illisible : « " + maintenant + " » (attendu AAAA-MM-JJTHH:MM).");
        }
    }

    /**
     * Body of « marquer absent ». The reason is optional and lands in the
     * exception's trace; {@code creneauId} narrows the absence to one timeslot
     * — the Siège panel's shift — where its absence covers the rest of the day.
     */
    public record DemandeAbsence(
            String animateurId,
            String raison,
            @Schema(nullable = true) Long creneauId) {}

    /** How many exceptions a cancellation removed. */
    public record AnnulationAbsence(int supprimees) {}
}
