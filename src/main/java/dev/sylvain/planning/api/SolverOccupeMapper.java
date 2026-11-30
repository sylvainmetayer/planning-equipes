package dev.sylvain.planning.api;

import dev.sylvain.planning.service.EditionContext;
import dev.sylvain.planning.service.EditionRequestScope;
import dev.sylvain.planning.service.compte.CompteService;
import dev.sylvain.planning.service.solve.SolverJobService.SolverBusyException;
import jakarta.inject.Inject;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;
import java.util.function.UnaryOperator;

/**
 * A solve was asked for — or the referential was written — while another solve
 * holds the solver: {@code 409}, with the job that holds the lock as the body,
 * since the client needs to know <i>which</i> run it is waiting on, not just
 * that it lost.
 *
 * <p>Six resource methods used to catch this and call the same private
 * {@code busy(e)} helper. The status and the body belong to the refusal, not
 * to whichever endpoint happened to trigger it.</p>
 *
 * <p>The body also carries a {@code message}, like every other refusal in this
 * API ({@link BusinessErrorMapper} and its {@link ValidationError}): the job
 * fields alone say nothing to the frontend, whose {@code toError} reads
 * {@code body.message} and falls back to "Échec de la requête (code 409)"
 * otherwise — a string it then repeats once per row in a bulk delete. Naming
 * the edition and what to do about it is what makes the refusal actionable,
 * which is the whole point of answering with the job rather than an empty
 * 409.</p>
 */
@Provider
public class SolverOccupeMapper implements ExceptionMapper<SolverBusyException> {

    private final EditionContext editionContext;

    private final UnaryOperator<String> acteurs;

    private final EditionRequestScope requestScope;

    @Inject
    public SolverOccupeMapper(EditionContext editionContext, CompteService comptes, EditionRequestScope requestScope) {
        this.editionContext = editionContext;
        this.requestScope = requestScope;
        this.acteurs = SolverJobResource.JobView.acteurs(comptes);
    }

    @Override
    public Response toResponse(SolverBusyException occupe) {
        if (requestScope.getTokenOwner() != null) {
            // An animateur's espace: what the screen needs is that it will pass, never the run, its duration or the
            // account that started it. The code lets the screen word it in the reader's language.
            return Response.status(Response.Status.CONFLICT)
                    .entity(new ValidationError(MESSAGE_ESPACE, CODE_ESPACE))
                    .type(MediaType.APPLICATION_JSON)
                    .build();
        }
        boolean visible = editionContext.visibleToCaller(occupe.getActiveJob().getEditionId());
        return Response.status(Response.Status.CONFLICT)
                .entity(
                        visible
                                ? SolverJobResource.JobView.conflit(occupe.getActiveJob(), message(occupe), acteurs)
                                : SolverJobResource.JobView.sharedWith(occupe.getActiveJob(), id -> false, acteurs)
                                        .withMessage(MESSAGE_AILLEURS))
                .type(MediaType.APPLICATION_JSON)
                .build();
    }

    /** The code of the espace's refusal, which the screen words itself (French here as the fallback). */
    static final String CODE_ESPACE = "ENREGISTREMENT_IMPOSSIBLE";

    private static final String MESSAGE_ESPACE =
            "Enregistrement impossible pour l'instant, réessayez dans quelques minutes.";

    private static final String MESSAGE_AILLEURS =
            "Un calcul est en cours : la saisie est suspendue pendant le calcul.";

    /** French, like every user-facing message this API returns: the frontend shows it as-is. */
    private static String message(SolverBusyException occupe) {
        var job = occupe.getActiveJob();
        String edition =
                job.getEditionNom() == null || job.getEditionNom().isBlank() ? job.getEditionId() : job.getEditionNom();
        return switch (occupe.getRefus()) {
            case LANCEMENT ->
                "Un calcul est déjà en cours sur l'édition « " + edition
                        + " » : attendez qu'il se termine, ou arrêtez-le depuis Planning › Calculer.";
            case DEJA_EN_FILE ->
                "Un calcul de ce type attend déjà son tour sur l'édition « " + edition
                        + " » : il partira dès que le calcul en cours sera terminé, ou retirez-le depuis Planning › Calculer.";
            case SAISIE ->
                "Un calcul est en cours sur l'édition « " + edition
                        + " » : la saisie est suspendue pendant le calcul. Attendez qu'il se termine, ou arrêtez-le depuis Planning › Calculer.";
            case SUPPRESSION ->
                "Le calcul de l'édition « " + edition
                        + " » est en cours : arrêtez-le depuis Planning › Calculer avant de le retirer.";
        };
    }
}
