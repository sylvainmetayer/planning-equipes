package dev.sylvain.planning.api;

import dev.sylvain.planning.service.publication.EtatEnvoisService;
import dev.sylvain.planning.service.publication.OngoingPublication;
import dev.sylvain.planning.service.publication.PlanPublicationService;
import dev.sylvain.planning.service.publication.PlanPublicationService.ApercuPublication;
import dev.sylvain.planning.service.publication.PlanPublicationService.RapportPublication;
import dev.sylvain.planning.service.publication.PlanPublieService;
import dev.sylvain.planning.service.publication.PublicationPlanifieeService;
import dev.sylvain.planning.service.publication.PublicationTraceRepository;
import dev.sylvain.planning.service.publication.PublicationTraceRepository.Destinataire;
import dev.sylvain.planning.service.solve.PlanSnapshotService;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.time.LocalDateTime;
import java.util.List;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;

/**
 * Publishing the planning (issue #245): the button that replaced « envoyer à
 * tous », and what it needs to be honest about — who is concerned, what they
 * will read, and when the last publication left.
 *
 * <p>The count is read here, on demand: nothing is pushed and nothing polls.
 * A refusal (a solve running, nobody concerned) is a {@code BusinessError}
 * carrying its own status, so there is no {@code try/catch} at this level.</p>
 */
@Path("/planning/publication")
@Produces(MediaType.APPLICATION_JSON)
public class PublicationResource {

    private final PlanPublicationService publicationService;

    private final PlanPublieService planPublieService;

    private final PublicationTraceRepository traceRepository;

    private final EtatEnvoisService etatEnvoisService;

    private final PublicationPlanifieeService planifiee;

    @Inject
    public PublicationResource(
            PlanPublicationService publicationService,
            PlanPublieService planPublieService,
            PublicationTraceRepository traceRepository,
            EtatEnvoisService etatEnvoisService,
            PublicationPlanifieeService planifiee) {
        this.publicationService = publicationService;
        this.planPublieService = planPublieService;
        this.traceRepository = traceRepository;
        this.etatEnvoisService = etatEnvoisService;
        this.planifiee = planifiee;
    }

    /**
     * Who would be written to and what they would read — sends nothing.
     *
     * @param dernierRegard scores the saved plan again for {@code ecartsObligatoires}, which the publication panel
     *                      alone reads; left out, that count is 0 and no score is computed
     */
    @GET
    public ApercuPublication apercu(
            @QueryParam("dernierRegard")
                    @DefaultValue("false")
                    @Parameter(
                            description = "Count the mandatory-rule breaches of the saved plan (scores it again);"
                                    + " when false, ecartsObligatoires is 0.")
                    boolean dernierRegard) {
        return dernierRegard ? publicationService.apercu() : publicationService.lightPreview();
    }

    /**
     * @param cibles when set, the only people to write to — « Prévenir les
     *               2 personnes » after an échange or a replacement.
     *               Everybody else concerned is deferred: they come back in
     *               the next count. An absent body, or an empty list,
     *               publishes to everybody concerned.
     */
    public record DemandePublication(List<String> cibles) {}

    /**
     * Publishes, and writes to the people concerned.
     *
     * <p>The targets travel in a body rather than as repeated query
     * parameters: the list is unbounded, and an animateur id is
     * client-supplied — only « not blank » is required of it — so neither a
     * separator nor a URL is a safe place to carry a variable number of them.
     * The call requires a {@code Content-Type: application/json}; an empty
     * body is enough to say « tout le monde ».</p>
     */
    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    public RapportPublication publier(DemandePublication demande) {
        return demande == null ? publicationService.publier() : publicationService.publier(demande.cibles());
    }

    /**
     * The same review table as a file: one line per person, the sentences in
     * one cell. Read away from the screen — « on passe la liste en réunion » —
     * and it sends nothing, exactly like the preview above.
     */
    @GET
    @Path("/export")
    @NotForLecteur
    @Produces("text/csv")
    public Response exportCsv() {
        return CsvDownload.attachment(
                PlanPublicationService.generateCsv(publicationService.lightPreview()), "diff-publication.csv");
    }

    /** How far a publication under way got: what the screen reads while it sends, and after a reload. */
    @GET
    @Path("/progression")
    public OngoingPublication.ProgressionPublication progression() {
        return publicationService.progression();
    }

    /**
     * Who received which version, one line per animateur of the edition: the
     * version they were last told about, how their latest planning mail went,
     * the night's reminders and their acknowledgement. Reads only.
     */
    @GET
    @Path("/etat")
    public EtatEnvoisService.EtatEnvois etat() {
        return etatEnvoisService.etat();
    }

    /**
     * The trace of one publication: who was told what, and when. Defaults to
     * the last published plan, which is the one an operator asks about.
     * Answers an empty list when nothing was ever published, rather than 404:
     * « personne n'a encore été prévenu » is an answer.
     */
    @GET
    @Path("/destinataires")
    public List<Destinataire> destinataires(@QueryParam("snapshot") Long snapshotId) {
        if (snapshotId != null) {
            return traceRepository.bySnapshot(snapshotId);
        }
        PlanSnapshotService.SnapshotMeta derniere = planPublieService.lastPublication();
        return derniere == null ? List.of() : traceRepository.bySnapshot(derniere.id());
    }

    /**
     * @param quand  the wall-clock time the messages leave at, in the zone of
     *               the instance (the one the screen shows), within seven days
     * @param cibles as for a publication: the only people to write to
     */
    @Schema(requiredProperties = {"quand"})
    public record DemandePlanification(LocalDateTime quand, List<String> cibles) {}

    /** The planned send of the edition: the latest one, its state and the zone its time is read in. */
    @GET
    @Path("/planifiee")
    public PublicationPlanifieeService.EtatPlanifie planifieeEtat() {
        return planifiee.etat();
    }

    /**
     * Publishes now — the espace follows the plan at once — and plans the
     * messages for a later time. Planning again before that time moves the one
     * send; it announces the plan in force when it leaves.
     */
    @POST
    @Path("/planifiee")
    @Consumes(MediaType.APPLICATION_JSON)
    public PublicationPlanifieeService.EtatPlanifie planifier(DemandePlanification demande) {
        return planifiee.planifier(demande == null ? null : demande.quand(), demande == null ? null : demande.cibles());
    }

    /** Withdraws the pending send. The plan stays published; nobody is written to. */
    @DELETE
    @Path("/planifiee")
    public PublicationPlanifieeService.EtatPlanifie cancelPlanned() {
        return planifiee.cancel();
    }

    /** « Envoyer maintenant »: carries the pending send out at once. */
    @POST
    @Path("/planifiee/envoi")
    public PublicationPlanifieeService.EtatPlanifie sendPlannedNow() {
        return planifiee.sendNow();
    }
}
