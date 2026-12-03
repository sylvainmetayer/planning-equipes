package dev.sylvain.planning.service.rgpd;

import dev.sylvain.planning.service.EditionContext;
import dev.sylvain.planning.service.solve.SolverJobService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Collection;

/**
 * The solve guard of a request that spans editions (ADR 0146). A solve's landing re-upserts the
 * animateurs its problem names, so it would bring an erased person back: the request is refused
 * while a solve holds any edition it covers.
 *
 * <p>{@code @RefusedWhileSolving} resolves the one edition of the call, and a request of one
 * person has several and designates none, so the guard is the explicit call, once per edition,
 * made before anything is written. Argued in {@code RefusedWhileSolvingStructuralTest}.</p>
 */
@ApplicationScoped
public class PersonRequestGuard {

    private final EditionContext editionContext;

    private final SolverJobService solverJobs;

    @Inject
    public PersonRequestGuard(EditionContext editionContext, SolverJobService solverJobs) {
        this.editionContext = editionContext;
        this.solverJobs = solverJobs;
    }

    /** Refuses with the running solve's 409 when any of the editions is held by one. */
    public void refuseIfSolvingIn(Collection<String> editionIds) {
        for (String editionId : editionIds) {
            editionContext.executeIn(editionId, () -> {
                solverJobs.refuseIfSolving();
            });
        }
    }
}
