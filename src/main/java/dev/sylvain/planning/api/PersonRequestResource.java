package dev.sylvain.planning.api;

import dev.sylvain.planning.service.compte.Compte;
import dev.sylvain.planning.service.rgpd.PersonRequestService;
import dev.sylvain.planning.service.rgpd.PersonRequestService.Document;
import dev.sylvain.planning.service.rgpd.PersonRequestService.FicheRef;
import dev.sylvain.planning.service.rgpd.PersonRequestService.PersonCandidate;
import dev.sylvain.planning.service.rgpd.PersonRequestService.PersonOutcome;
import dev.sylvain.planning.service.rgpd.PersonRequestService.PersonPreview;
import dev.sylvain.planning.service.rgpd.PersonRequestService.PersonRequest;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.util.List;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * « Demande d'une personne » (ADR 0146): the administrator answers a person who asks what the
 * application holds of them, or asks to be forgotten. Instance-wide — a person has a fiche per
 * edition and the request spans them —, so refused to an organiser and to a lecteur, and carrying
 * no edition header: each service call enters the editions itself. The export is a raw personal
 * export, never cached.
 */
@InstanceOnly
@Path("/demandes-personne")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class PersonRequestResource {

    private final PersonRequestService service;

    private final SecurityIdentity identity;

    @Inject
    public PersonRequestResource(PersonRequestService service, SecurityIdentity identity) {
        this.service = service;
        this.identity = identity;
    }

    /** The fiches whose name or address matches, edition by edition: candidates, never a decision. A read, answered by POST. */
    @POST
    @Path("/candidats")
    public List<PersonCandidate> candidates(SearchBody body) {
        return service.findCandidates(body == null ? null : body.q());
    }

    /** What an anonymisation and a deletion would each touch, and what neither can reach. */
    @POST
    @Path("/apercu")
    public PersonPreview preview(FichesBody body) {
        return service.preview(body == null ? null : body.fiches());
    }

    /** What the confirmed fiches hold, as one PDF. */
    @POST
    @Path("/export")
    @Produces("application/pdf")
    public Response export(PersonRequest request) {
        Document document = service.exportData(request, compteId());
        return Response.ok(document.content())
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + document.fileName() + "\"")
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .build();
    }

    @POST
    @Path("/anonymisation")
    public PersonOutcome anonymise(PersonRequest request) {
        return service.anonymise(request, compteId());
    }

    @POST
    @Path("/suppression")
    public PersonOutcome erase(PersonRequest request) {
        return service.erase(request, compteId());
    }

    /** What is searched: in the body, never in the address, which logs and browser history keep. */
    @Schema(requiredProperties = {"q"})
    public record SearchBody(String q) {}

    /** The fiches a preview is asked for. */
    @Schema(requiredProperties = {"fiches"})
    public record FichesBody(List<FicheRef> fiches) {}

    /** The account that acts, for the journal: an id, never a name. */
    private String compteId() {
        Compte compte = identity.getAttribute(Compte.IDENTITY_ATTRIBUTE);
        if (compte != null) {
            return compte.id();
        }
        return identity.hasRole("admin") ? Compte.CONFIG_ID : null;
    }
}
