package dev.sylvain.planning.api;

import dev.sylvain.planning.service.analyse.FragiliteAnalyzer;
import dev.sylvain.planning.service.analyse.FragiliteAnalyzer.RapportFragilite;
import dev.sylvain.planning.service.analyse.WithdrawalSimulator;
import dev.sylvain.planning.service.analyse.WithdrawalSimulator.WithdrawalSimulation;
import dev.sylvain.planning.service.espace.JourJClock;
import dev.sylvain.planning.service.solve.PlanningPersistenceService;
import dev.sylvain.planning.service.solve.SolverJobService;
import jakarta.inject.Inject;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

/**
 * Single points of failure of the plan currently persisted: who is
 * irreplaceable, and which stand × timeslot rests on one competent person —
 * what the « Fragilité du planning » screen displays.
 *
 * <p>Read-only and <b>no solve involved</b>: the answer comes from the seats
 * already persisted and from the competence referential, like
 * {@link FeasibilityResource} and {@link StaffingResource} do for capacity.
 * Nothing here re-solves a plan to throw it away.</p>
 *
 * <p>Deliberately a route of its own rather than a section of {@code /staffing}
 * or {@code /problemes}: those two answer « combien faut-il recruter » and
 * « pourquoi ce planning ne tient pas », where this one answers « qui est
 * irremplaçable ». Same data, three different questions.</p>
 */
@Path("/fragilite")
@Produces(MediaType.APPLICATION_JSON)
public class FragiliteResource {

    private final PlanningPersistenceService persistenceService;

    private final FragiliteAnalyzer fragiliteAnalyzer;

    private final WithdrawalSimulator withdrawalSimulator;

    private final JourJClock clock;

    private final SolverJobService solverJobService;

    @Inject
    public FragiliteResource(
            PlanningPersistenceService persistenceService,
            FragiliteAnalyzer fragiliteAnalyzer,
            WithdrawalSimulator withdrawalSimulator,
            JourJClock clock,
            SolverJobService solverJobService) {
        this.persistenceService = persistenceService;
        this.fragiliteAnalyzer = fragiliteAnalyzer;
        this.withdrawalSimulator = withdrawalSimulator;
        this.clock = clock;
        this.solverJobService = solverJobService;
    }

    /**
     * Returns an empty report rather than an error when nothing is persisted
     * yet: this only feeds a read-only screen, which a user opens precisely
     * before the first solve.
     */
    @GET
    public RapportFragilite analyze() {
        return fragiliteAnalyzer.analyze(persistenceService.loadPersistedPlanning());
    }

    /**
     * Random withdrawals on the persisted plan, the « Simuler des
     * désistements » section. A {@code GET}: it computes, but reads only, is
     * bounded in draws and time, and gives the same answer for the same
     * parameters — a lecteur may ask it. While a solve of the edition runs,
     * it still reads the persisted plan and says so ({@code solveRunning}).
     *
     * @param taux    absence rate, from 0 to 1; required — no rate is invented
     * @param graine  seed of the draws
     * @param tirages number of draws, up to {@link WithdrawalSimulator#MAX_DRAWS}
     */
    @GET
    @Path("/desistements")
    public WithdrawalSimulation simulateWithdrawals(
            @QueryParam("taux") Double taux,
            @QueryParam("graine") @DefaultValue("1") long graine,
            @QueryParam("tirages") @DefaultValue("500") int tirages) {
        return withdrawalSimulator.simulateAlone(
                persistenceService::loadPersistedPlanning,
                clock.today(),
                taux,
                graine,
                tirages,
                solverJobService.activeJobForCurrentEdition().isPresent());
    }
}
