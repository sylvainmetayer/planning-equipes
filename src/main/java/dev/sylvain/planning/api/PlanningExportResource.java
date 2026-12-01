package dev.sylvain.planning.api;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.service.export.FormatPlanning;
import dev.sylvain.planning.service.export.PlanningExportService;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import dev.sylvain.planning.service.solve.PlanningPersistenceService;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Path("/planning/export")
@Consumes(MediaType.APPLICATION_JSON)
public class PlanningExportResource {

    private final PlanningExportService planningExportService;

    private final PlanningPersistenceService persistenceService;

    private final ReferenceDataService referenceData;

    @Inject
    public PlanningExportResource(
            PlanningExportService planningExportService,
            PlanningPersistenceService persistenceService,
            ReferenceDataService referenceData) {
        this.planningExportService = planningExportService;
        this.persistenceService = persistenceService;
        this.referenceData = referenceData;
    }

    /**
     * The plan of a body, checked, with the birth dates a lecteur's copy came without (ADR 0099) put back
     * from the referential: the documents tell a minor's protected breaks by them, and print no date.
     */
    private PlanningEvenement exportable(PlanningEvenement planning) {
        PlanningExportService.requireExportable(planning);
        Map<String, Animateur> fiches = referenceData.listAnimateurs().stream()
                .collect(Collectors.toMap(Animateur::getId, Function.identity()));
        Stream.concat(
                        planning.getAnimateurs().stream(),
                        planning.getPostes().stream().map(poste -> poste.getAnimateur()))
                .filter(animateur -> animateur != null
                        && animateur.getDateNaissance() == null
                        && fiches.containsKey(animateur.getId()))
                .forEach(animateur ->
                        animateur.setDateNaissance(fiches.get(animateur.getId()).getDateNaissance()));
        return planning;
    }

    /**
     * The whole planning in one PDF, for the organiser — the only export that
     * reads the persisted planning server-side instead of taking it in the
     * request body: an event-sized planning weighs several megabytes as JSON,
     * which is exactly what the caller should not have to upload just to get a
     * document back. Same read-only source as the calendars
     * ({@code GET /api/planning/persisted}).
     */
    @GET
    @Path("/pdf/global")
    @Produces("application/pdf")
    public Response exportGlobalPdf() {
        byte[] content = planningExportService.exportGlobalPdf(persistenceService.loadPersistedPlanning());
        String filename =
                "planning-global-" + planningExportService.today().format(DateTimeFormatter.ISO_LOCAL_DATE) + ".pdf";
        return Response.ok(content)
                .header(HttpHeaders.CONTENT_DISPOSITION, attachment(filename))
                .build();
    }

    /**
     * One PDF per animateur in a ZIP, in the layout asked for: {@code livret}
     * (the default) or {@code feuille} — the double-sided landscape sheet, one page
     * per person, which is what a mass print run wants.
     */
    @POST
    @Path("/pdf/all")
    @ExportForLecteur
    @Produces("application/zip")
    public Response exportAllPdfZip(
            @QueryParam("format") String format,
            @QueryParam("feuille") boolean feuille,
            PlanningEvenement planningEvenement) {
        FormatPlanning layout = FormatPlanning.fromParameters(format, feuille);
        exportable(planningEvenement);
        byte[] content = planningExportService.exportAllPdfZip(planningEvenement, layout);
        String filename = layout == FormatPlanning.FEUILLE ? "planning-feuilles.zip" : "planning-pdf.zip";
        return Response.ok(content)
                .header(HttpHeaders.CONTENT_DISPOSITION, attachment(filename))
                .build();
    }

    /**
     * The same archive as the {@code POST}, from the plan persisted on the server: the browser no
     * longer downloads an event-sized plan just to send it back.
     */
    @GET
    @Path("/pdf/all")
    @ExportForLecteur
    @Produces("application/zip")
    public Response exportAllPdfZipPersisted(
            @QueryParam("format") String format, @QueryParam("feuille") boolean feuille) {
        return exportAllPdfZip(format, feuille, persistenceService.loadPersistedPlanning());
    }

    @POST
    @Path("/pdf/animateur/{animateurId}")
    @ExportForLecteur
    @Produces("application/pdf")
    public Response exportAnimateurPdf(
            @PathParam("animateurId") String animateurId,
            @QueryParam("format") String format,
            @QueryParam("feuille") boolean feuille,
            PlanningEvenement planningEvenement) {
        FormatPlanning layout = FormatPlanning.fromParameters(format, feuille);
        exportable(planningEvenement);
        byte[] content = planningExportService.exportAnimateurPdf(planningEvenement, animateurId, layout);
        // The person and the édition are in the name, and the layout too:
        // downloading both layouts would otherwise leave one file.
        String filename = planningExportService.animateurPdfFileName(planningEvenement, animateurId, layout);
        return Response.ok(content)
                .header(HttpHeaders.CONTENT_DISPOSITION, attachment(filename))
                .build();
    }

    @POST
    @Path("/bundle/all")
    @ExportForLecteur
    @Produces("application/zip")
    public Response exportAllBundleZip(
            @QueryParam("format") String format,
            @QueryParam("feuille") boolean feuille,
            PlanningEvenement planningEvenement) {
        FormatPlanning layout = FormatPlanning.fromParameters(format, feuille);
        exportable(planningEvenement);
        byte[] content = planningExportService.exportAllBundleZip(planningEvenement, layout);
        String filename = layout == FormatPlanning.FEUILLE ? "planning-feuilles.zip" : "planning.zip";
        return Response.ok(content)
                .header(HttpHeaders.CONTENT_DISPOSITION, attachment(filename))
                .build();
    }

    /** The bundle of the {@code POST}, from the plan persisted on the server. */
    @GET
    @Path("/bundle/all")
    @ExportForLecteur
    @Produces("application/zip")
    public Response exportAllBundleZipPersisted(
            @QueryParam("format") String format, @QueryParam("feuille") boolean feuille) {
        return exportAllBundleZip(format, feuille, persistenceService.loadPersistedPlanning());
    }

    @POST
    @Path("/ics/all")
    @ExportForLecteur
    @Produces("application/zip")
    public Response exportAllIcsZip(PlanningEvenement planningEvenement) {
        exportable(planningEvenement);
        byte[] content = planningExportService.exportAllIcsZip(planningEvenement);
        return Response.ok(content)
                .header(HttpHeaders.CONTENT_DISPOSITION, attachment("planning-ics.zip"))
                .build();
    }

    @POST
    @Path("/ics/animateur/{animateurId}")
    @ExportForLecteur
    @Produces("text/calendar")
    public Response exportAnimateurIcs(
            @PathParam("animateurId") String animateurId, PlanningEvenement planningEvenement) {
        exportable(planningEvenement);
        String content = planningExportService.exportAnimateurIcs(planningEvenement, animateurId);
        String displayName = PlanningExportService.resolveAnimateurName(planningEvenement, animateurId);
        String safeFilename = (displayName == null ? "planning" : displayName).replaceAll("[\\\\/\\r\\n\\\"]", "_");
        return Response.ok(content)
                .type("text/calendar; charset=utf-8")
                .header(HttpHeaders.CONTENT_DISPOSITION, attachment(safeFilename + ".ics"))
                .build();
    }

    private static String attachment(String filename) {
        return "attachment; filename=\"" + filename + "\"";
    }
}
