package dev.sylvain.planning.api;

import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.compte.Compte;
import dev.sylvain.planning.service.compte.CompteTotpService;
import dev.sylvain.planning.service.compte.RecentAuthentication;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.CookieParam;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;

/**
 * The authenticator-app second factor of the account the session belongs to (a local account: the others
 * have theirs elsewhere). Every gesture that adds or removes a factor asks for a recent sign-in, like the
 * MCP key's: a session left open must not be able to swap the second factor for its own. Only
 * the status and the QR code of an enrolment in progress are read without it.
 */
@ApplicationScoped
@Path("/mon-compte/totp")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class CompteTotpResource {

    private final CompteTotpService totp;
    private final RecentAuthentication recent;
    private final SecurityIdentity identity;

    @Inject
    public CompteTotpResource(CompteTotpService totp, RecentAuthentication recent, SecurityIdentity identity) {
        this.totp = totp;
        this.recent = recent;
        this.identity = identity;
    }

    @GET
    public CompteTotpService.Status status() {
        return totp.status(identity.getAttribute(Compte.IDENTITY_ATTRIBUTE), local());
    }

    /** Draws a secret and its QR code; nothing is kept until {@link #confirm} brings a valid code. */
    @POST
    @Path("/enrolement")
    @Consumes(MediaType.WILDCARD)
    public CompteTotpService.Enrollment begin() {
        return totp.begin(account());
    }

    @POST
    @Path("/activation")
    @APIResponse(
            responseCode = "200",
            content = @Content(schema = @Schema(implementation = CompteTotpService.BackupCodes.class)))
    public Response confirm(Activation demande, @CookieParam("planning-session") String session) {
        Response refus = reauthenticationRefusal(session);
        if (refus != null) {
            return refus;
        }
        Activation body = demande == null ? new Activation(null, null) : demande;
        return Response.ok(totp.confirm(account(), body.enrolement(), body.code()))
                .build();
    }

    @POST
    @Path("/codes-secours")
    @Consumes(MediaType.WILDCARD)
    @APIResponse(
            responseCode = "200",
            content = @Content(schema = @Schema(implementation = CompteTotpService.BackupCodes.class)))
    public Response regenerateBackupCodes(@CookieParam("planning-session") String session) {
        Response refus = reauthenticationRefusal(session);
        if (refus != null) {
            return refus;
        }
        return Response.ok(totp.regenerateBackupCodes(account().id())).build();
    }

    @DELETE
    @Consumes(MediaType.WILDCARD)
    @APIResponse(responseCode = "204", description = "The second factor is off")
    public Response disable(@CookieParam("planning-session") String session) {
        Response refus = reauthenticationRefusal(session);
        if (refus != null) {
            return refus;
        }
        totp.remove(account().id());
        return Response.noContent().build();
    }

    private boolean local() {
        return Boolean.TRUE.equals(identity.getAttribute(Compte.LOCAL_ATTRIBUTE));
    }

    /** The local account of the session, or a refusal: a provider's session has its second factor at the provider. */
    private Compte account() {
        Compte compte = identity.getAttribute(Compte.IDENTITY_ATTRIBUTE);
        if (compte == null || !local()) {
            throw new BusinessError.Conflict(
                    "Seul un compte local a un second facteur ici : celui d'un compte connecté par un fournisseur "
                            + "d'identité est celui du fournisseur.");
        }
        return compte;
    }

    /** The same answer as the MCP key's: the page offers to sign in again. */
    static Response reauthenticationRefusal(RecentAuthentication recent, SecurityIdentity identity, String session) {
        return recent.reauthenticationRequired(identity, session)
                .map(mode -> Response.status(Response.Status.CONFLICT)
                        .entity(new McpResource.ReauthenticationRequired(
                                "RECONNEXION_REQUISE_" + mode.name(),
                                mode.name(),
                                "Reconnectez-vous pour cette action : la dernière connexion est trop ancienne."))
                        .build())
                .orElse(null);
    }

    private Response reauthenticationRefusal(String session) {
        return reauthenticationRefusal(recent, identity, session);
    }

    /** @param enrolement the sealed value {@code begin} gave; @param code the six digits the app shows */
    public record Activation(String enrolement, String code) {}
}
