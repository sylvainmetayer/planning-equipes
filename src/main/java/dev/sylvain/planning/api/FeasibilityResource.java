package dev.sylvain.planning.api;

import dev.sylvain.planning.service.analyse.FeasibilityAnalyzer;
import dev.sylvain.planning.service.analyse.FeasibilityAnalyzer.FeasibilityReport;
import dev.sylvain.planning.service.analyse.FeasibilityService;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

/**
 * Pre-solve feasibility diagnostic: runs the plain-Java capacity check of
 * {@link FeasibilityAnalyzer} on the reference data currently persisted, with
 * no solve involved. The setup screen can therefore warn about structurally
 * blocking causes (a stand nobody is competent for, a créneau short of
 * animateurs) before anyone waits minutes for a solver run.
 *
 * <p>The same report is also exposed, post-solve, as the {@code faisabilite}
 * field of {@code GET /api/constraints} — that one reflects the data of the
 * last analysed solve, this one always reflects the current referential.
 */
@Path("/feasibility")
@Produces(MediaType.APPLICATION_JSON)
public class FeasibilityResource {

    private final FeasibilityService feasibility;

    @Inject
    public FeasibilityResource(FeasibilityService feasibility) {
        this.feasibility = feasibility;
    }

    /** What the check reads, and in which group, is {@link FeasibilityService}'s. */
    @GET
    public FeasibilityReport analyze() {
        return feasibility.report();
    }
}
