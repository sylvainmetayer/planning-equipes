package dev.sylvain.planning.api;

import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.solve.PlanningService;
import dev.sylvain.planning.service.validation.ValidationJourneeService;
import dev.sylvain.planning.service.validation.ValidationJourneeService.KeptReading;
import dev.sylvain.planning.service.validation.ValidationPrerequisService;
import dev.sylvain.planning.service.validation.ValidationPrerequisService.PrerequisJournee;
import dev.sylvain.planning.service.validation.ValidationPrerequisService.ProgressionValidations;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * « Relu et accepté » on a day of the planning, and what to check before.
 *
 * <p>A day has a state — à relire, relue, figée — set through
 * {@code /etats-journee} (ADR 0121), which is where a reading is written and
 * withdrawn. What stays here is what is read before: the prerequisites, the
 * progression and the cold-start readings.</p>
 */
@Path("/validations")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class ValidationJourneeResource {

    private final ValidationJourneeService validationService;

    private final ValidationPrerequisService prerequisService;

    private final PlanningService planningService;

    @Inject
    public ValidationJourneeResource(
            ValidationJourneeService validationService,
            ValidationPrerequisService prerequisService,
            PlanningService planningService) {
        this.validationService = validationService;
        this.prerequisService = prerequisService;
        this.planningService = planningService;
    }

    /** How far the reading has got — what the progress banners show. */
    @GET
    @Path("/progression")
    public ProgressionValidations progression() {
        return prerequisService.progression();
    }

    /**
     * The readings « Recommencer de zéro » would keep, and why — the days in
     * the frozen past and the days under a {@code JOUR} lock, which a cold
     * start does not recompute. Every other reading goes with the plan it
     * described; the confirmation lists these so nobody believes a kept
     * reading gone.
     */
    @GET
    @Path("/a-froid")
    public List<KeptReading> keptByColdStart() {
        return validationService.keptByColdStart(planningService.pastHorizon());
    }

    /**
     * What to check before accepting {@code jour}. Read-only, and never a
     * refusal: the panel says what is wrong and still lets the day through.
     */
    @GET
    @Path("/prerequis")
    public PrerequisJournee prerequis(@QueryParam("jour") String jour) {
        return prerequisService.prerequis(jourDemande(jour));
    }

    private static LocalDate jourDemande(String jour) {
        if (jour == null || jour.isBlank()) {
            throw new BusinessError.Invalid("Paramètre « jour » manquant (AAAA-MM-JJ)");
        }
        try {
            return LocalDate.parse(jour);
        } catch (DateTimeParseException _) {
            throw new BusinessError.Invalid("Journée illisible : " + jour + " (attendu AAAA-MM-JJ)");
        }
    }
}
