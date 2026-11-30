package dev.sylvain.planning.api;

import dev.sylvain.planning.service.analyse.StaffingAnalyzer;
import dev.sylvain.planning.service.analyse.StaffingAnalyzer.StaffingSummary;
import dev.sylvain.planning.service.analyse.StaffingHistoryAnalyzer.StaffingHistory;
import dev.sylvain.planning.service.analyse.StaffingHistoryService;
import dev.sylvain.planning.service.analyse.StaffingService;
import dev.sylvain.planning.service.analyse.StaffingSimulator;
import dev.sylvain.planning.service.analyse.StaffingSimulator.Hypothesis;
import dev.sylvain.planning.service.analyse.StaffingSimulator.StaffingSimulation;
import dev.sylvain.planning.service.solve.StaffingVerificationService;
import dev.sylvain.planning.service.solve.StaffingVerificationService.StaffingVerification;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.util.List;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * Minimum staffing need computed on the current reference data, with no solve
 * involved — what the « Besoin en animateurs » screen displays.
 *
 * <p>The seats it reasons on are the ones an actual solve would have to fill:
 * they are built exactly like {@code POST /api/solve/async/reference-data}
 * builds them, so the count never drifts from the real one (résolution des
 * horaires récurrents, families de relais).
 * Computing it in the browser from stands × créneaux did drift, badly — see
 * {@link StaffingAnalyzer}. Seats only, though: the problem itself refuses an
 * edition without animateur, and this screen is meant to be read before any is
 * entered (issue #416) — see {@link StaffingService}.</p>
 *
 * <p>The same payload carries the bottleneck per game category — the bounds
 * of a single typologie against the animateurs who declare it. It is the same
 * computation on the same seats, so it travels with them rather than through
 * a second endpoint rebuilding the whole problem.</p>
 */
@Path("/staffing")
@Produces(MediaType.APPLICATION_JSON)
public class StaffingResource {

    private final StaffingService staffingService;

    private final StaffingVerificationService verificationService;

    private final StaffingHistoryService historyService;

    @Inject
    public StaffingResource(
            StaffingService staffingService,
            StaffingVerificationService verificationService,
            StaffingHistoryService historyService) {
        this.staffingService = staffingService;
        this.verificationService = verificationService;
        this.historyService = historyService;
    }

    /**
     * The made-up team a check staffs the seats with, and the time it is given.
     *
     * @param majeurs       the adults; {@code null} or absent for the floor the
     *                      screen shows, less the minors
     * @param mineurs       the minors, aged sixteen on the first day; absent for none
     * @param dureeSecondes the time the solve is given at most, from 10 s to an
     *                      hour; absent for the server's default; read by a
     *                      solve only
     * @param calcul        {@code true} to solve the made-up team (the advanced
     *                      option), {@code false} for the exact bound; absent for
     *                      the instance's default, the solve until ADR 0098's switch
     */
    public record VerificationRequest(
            @Schema(nullable = true) Integer majeurs,
            @Schema(nullable = true) Integer mineurs,
            @Schema(nullable = true) Long dureeSecondes,
            @Schema(nullable = true) Boolean calcul) {}

    /**
     * Never an error on an empty edition: this only feeds a read-only screen,
     * which a new user opens precisely before entering anything, and the
     * payload names what is missing.
     */
    @GET
    public StaffingSummary analyze() {
        return staffingService.analyzeEdition();
    }

    /**
     * Tells whether a team of this size holds the edition's seats. By default
     * (and with {@code calcul}) it solves the seats with a made-up team in the
     * background ({@code 202}, {@code EN_COURS}), and {@code 409} while another
     * solve-check runs, in any edition; with {@code calcul: false} it answers at
     * once from the exact bound ({@code 202}, already {@code TERMINEE}).
     */
    @POST
    @Path("/verification")
    @Consumes(MediaType.APPLICATION_JSON)
    public Response verify(VerificationRequest request) {
        StaffingVerification started = request == null
                ? verificationService.start(null, null, null, null)
                : verificationService.start(
                        request.majeurs(), request.mineurs(), request.dureeSecondes(), request.calcul());
        return Response.accepted(started).build();
    }

    /**
     * The need against the past editions, for information: the game categories
     * less well staffed than before, and the absence margin beside the
     * minimum. Read from {@code mesure_edition} only, the editions outside the
     * caller's rights left out; nothing here changes a bound.
     */
    @GET
    @Path("/historique")
    public StaffingHistory history() {
        return historyService.history();
    }

    /**
     * The « Et si… » panel: the bounds under the hypotheses, each alone and all
     * together. A {@code POST} only because the hypotheses are a list of
     * objects: it computes, writes nothing, takes no lock and answers while a
     * solve runs. Refused to a lecteur like every non-{@code GET}; its load is
     * bounded by {@link StaffingSimulator#MAX_HYPOTHESES}.
     */
    @POST
    @Path("/simulation")
    @Consumes(MediaType.APPLICATION_JSON)
    public StaffingSimulation simulate(List<Hypothesis> hypotheses) {
        return staffingService.simulate(hypotheses);
    }

    /** The last check of the edition, running or finished; {@code 204} when none was ever run. */
    @GET
    @Path("/verification")
    public Response verification() {
        return verificationService
                .current()
                .map(verification -> Response.ok(verification).build())
                .orElseGet(() -> Response.noContent().build());
    }
}
