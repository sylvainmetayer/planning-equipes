package dev.sylvain.planning.api;

import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.responsable.AvisResponsableService;
import dev.sylvain.planning.service.responsable.ReglageResponsableService;
import dev.sylvain.planning.service.responsable.ReglagesResponsables;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.time.Instant;
import java.util.List;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * What the responsables de stand of the edition read: names or shifts only, by
 * default and stand by stand. An edition's setting, like the rest of the
 * edition's Paramètres.
 */
@Path("/reglage-responsables")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class ReglageResponsablesResource {

    private final ReglageResponsableService reglages;
    private final AvisResponsableService avis;

    @Inject
    public ReglageResponsablesResource(ReglageResponsableService reglages, AvisResponsableService avis) {
        this.reglages = reglages;
        this.avis = avis;
    }

    /** What one stand of one responsable right is mailed: the request that sets it. */
    @Schema(requiredProperties = {"habilitationId", "standId", "resume", "alerte"})
    public record AvisDemande(
            String habilitationId,
            String standId,
            boolean resume,
            boolean alerte,
            @Schema(nullable = true) Instant modifieLe) {}

    @GET
    public ReglagesResponsables get() {
        return reglages.get();
    }

    /** The administrators' alone: showing names to a responsable is their decision. */
    @PUT
    @InstanceOnly
    public ReglagesResponsables put(ReglagesResponsables reglage) {
        return reglages.replace(reglage);
    }

    /** Every stand of every responsable right of the edition, with what each is mailed. Administrators: it lists accounts. */
    @GET
    @Path("/avis")
    @InstanceOnly
    public List<AvisResponsableService.Ligne> avis() {
        return avis.lignes();
    }

    /** Sets the daily summary and the publication alert of one stand of one right. */
    @PUT
    @Path("/avis")
    @InstanceOnly
    public AvisResponsableService.Ligne putAvis(AvisDemande demande) {
        if (demande == null || demande.habilitationId() == null || demande.standId() == null) {
            throw new BusinessError.Invalid("Droit et stand requis.");
        }
        return avis.save(
                demande.habilitationId(), demande.standId(), demande.resume(), demande.alerte(), demande.modifieLe());
    }
}
