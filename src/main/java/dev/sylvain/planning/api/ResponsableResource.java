package dev.sylvain.planning.api;

import dev.sylvain.planning.service.compte.Compte;
import dev.sylvain.planning.service.responsable.ContactResponsable;
import dev.sylvain.planning.service.responsable.ResponsableService;
import dev.sylvain.planning.service.responsable.ResponsableView;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Response;

/**
 * The responsable de stand's reads — reads only: no method here writes, and
 * {@code ResponsableProjectionStructurelleTest} refuses one.
 *
 * <p>Two floors. The HTTP policy {@code role-responsable} and
 * {@code @RolesAllowed} let in only an identity carrying
 * {@code responsable_stand}, which {@code CompteIdentityAugmentor} grants to an
 * active account holding such a right in force — deny by default for everyone
 * else, administrators included. {@link ResponsableService} then scopes every
 * read to the rights of <b>that</b> account on the <b>active</b> edition: no
 * edition and no stand is chosen by the caller (no {@code X-Edition-Id}). The
 * screen's hiding of what it cannot show is comfort, never a protection.</p>
 */
@Path("/responsable")
public class ResponsableResource {

    /** On each method, not on the class: a class-level role is how the administrators' resources are told apart. */
    private static final String ROLE = "responsable_stand";

    private final ResponsableService responsables;
    private final SecurityIdentity identity;

    @Inject
    public ResponsableResource(ResponsableService responsables, SecurityIdentity identity) {
        this.responsables = responsables;
        this.identity = identity;
    }

    /** The caller's stands on the active edition, with their published shifts. */
    @GET
    @RolesAllowed(ROLE)
    @Path("/stands")
    @Produces("application/json")
    public ResponsableView stands() {
        return responsables.view(compte());
    }

    /** How to reach the organisation on the active edition: the contact Paramètres › Édition sets. */
    @GET
    @RolesAllowed(ROLE)
    @Path("/contact")
    @Produces("application/json")
    public ContactResponsable contact() {
        return responsables.contact(compte());
    }

    /**
     * The printable sheet of one of the caller's stands: the same names, or none, as the screen. One day —
     * today by default, or {@code jour=AAAA-MM-JJ} — and {@code jour=tout} for the whole event.
     */
    @GET
    @RolesAllowed(ROLE)
    @Path("/stands/{standId}/affichette.pdf")
    @Produces("application/pdf")
    public Response affichette(@PathParam("standId") String standId, @QueryParam("jour") String jour) {
        var affichette = responsables.affichette(compte(), standId, jour);
        return Response.ok(affichette.pdf())
                .header("Content-Disposition", "inline; filename=\"" + affichette.fileName() + "\"")
                .build();
    }

    private Compte compte() {
        return identity.getAttribute(Compte.IDENTITY_ATTRIBUTE);
    }
}
