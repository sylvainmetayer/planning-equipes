package dev.sylvain.planning.api;

import dev.sylvain.planning.service.health.InstanceHealthService;
import dev.sylvain.planning.service.health.InstanceReadiness;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.util.List;

/**
 * « Prêt pour l'événement »: what the Paramètres › Instance card reads.
 * Administrator only, read only, and nothing in the answer but a state per
 * check — see {@link InstanceHealthService}.
 */
@InstanceOnly
@Path("/instance/sante")
@Produces(MediaType.APPLICATION_JSON)
public class InstanceHealthResource {

    private final InstanceHealthService health;

    @Inject
    public InstanceHealthResource(InstanceHealthService health) {
        this.health = health;
    }

    @GET
    public List<InstanceReadiness.ReadinessLine> readiness() {
        return health.lines();
    }
}
