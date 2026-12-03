package dev.sylvain.planning.api;

import dev.sylvain.planning.service.analyse.KpiHistoriqueService;
import dev.sylvain.planning.service.analyse.KpiHistoriqueService.KpiHistoriqueEntry;
import jakarta.inject.Inject;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.util.List;

/**
 * The measures of an edition (since 4.0, one table: {@code mesure_edition}):
 * the <b>indicators</b> of its solves, kept forever and listed across
 * <b>all</b> editions — comparing 2025 to 2026 is the point, and a row survives
 * the deletion of its edition.
 *
 * <p>The indicators' deletion takes an id, not an edition: the row deleted is
 * one of those the caller has just been shown — including the rows of an
 * edition that no longer exists, which nothing else could ever clean up.</p>
 */
@Path("/mesures-edition")
@Produces(MediaType.APPLICATION_JSON)
public class MesuresEditionResource {

    private final KpiHistoriqueService kpiHistoriqueService;

    @Inject
    public MesuresEditionResource(KpiHistoriqueService kpiHistoriqueService) {
        this.kpiHistoriqueService = kpiHistoriqueService;
    }

    /** Every edition's indicators, one row per finished solve, newest first. */
    @GET
    @Path("/indicateurs")
    public List<KpiHistoriqueEntry> listIndicators() {
        return kpiHistoriqueService.list();
    }

    @DELETE
    @Path("/indicateurs/{id}")
    public Response deleteIndicator(@PathParam("id") long id) {
        if (!kpiHistoriqueService.delete(id)) {
            throw new NotFoundException("Unknown KPI history row: " + id);
        }
        return Response.noContent().build();
    }
}
