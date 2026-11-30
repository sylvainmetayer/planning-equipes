package dev.sylvain.planning.api;

import dev.sylvain.planning.service.EditionRequestScope;
import dev.sylvain.planning.service.push.PushService;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

/**
 * The experimental push notifications of the espace (ADR 0139): the state of
 * the feature for this person, and the registering and withdrawing of one
 * device. Under the person's own address and behind their session, like every
 * route of the espace that is not a bootstrap one — no new public route, no
 * token of its own. A device of somebody else is never reached: every call
 * acts on the animateur the guard resolved from the URL.
 *
 * <p>Its own resource rather than more methods on {@link EspaceAnimateurResource},
 * which is long enough; the path root is the same.</p>
 */
@Path("/espace-animateur")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class EspacePushResource {

    /** The address of a device, in the body — it is a secret and must not travel in a logged path or query. */
    public record PushDeviceRequest(String endpoint) {}

    private final PushService pushService;

    private final EditionRequestScope editionRequestScope;

    @Inject
    public EspacePushResource(PushService pushService, EditionRequestScope editionRequestScope) {
        this.pushService = pushService;
        this.editionRequestScope = editionRequestScope;
    }

    /** Whether push is offered here, the key a browser subscribes against, and how many devices this person has. */
    @GET
    @Path("/{jeton}/notifications-push")
    @EspaceSessionRequired
    public PushService.PushStateView state() {
        return pushService.state(animateurCourant());
    }

    /** Registers this device (or registers it again): the explicit act of the person, from their espace. */
    @PUT
    @Path("/{jeton}/notifications-push")
    @EspaceSessionRequired
    public PushService.PushStateView subscribe(PushService.PushSubscriptionRequest subscription) {
        return pushService.subscribe(animateurCourant(), subscription);
    }

    /** Withdraws this device in one gesture. A POST because the address travels in the body, never in a path. */
    @POST
    @Path("/{jeton}/notifications-push/retrait")
    @EspaceSessionRequired
    public PushService.PushStateView unsubscribe(PushDeviceRequest device) {
        return pushService.unsubscribe(animateurCourant(), device == null ? null : device.endpoint());
    }

    private String animateurCourant() {
        return editionRequestScope.getTokenOwner().animateurId();
    }
}
