package dev.sylvain.planning.api;

import dev.sylvain.planning.service.apikey.ApiKeyService;
import dev.sylvain.planning.service.apikey.ApiKeyService.ApiKey;
import dev.sylvain.planning.service.apikey.ApiKeyService.NewApiKey;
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
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.time.Instant;
import java.util.List;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;

/**
 * The named API keys of the instance (ADR 0136), for the Paramètres screen. An administrator only
 * ({@link InstanceOnly}): a key never makes keys. Creating and renewing one asks for a recent sign-in, like the
 * MCP key's rotation — the value outlives the session it was copied from — and the value is in the answer of
 * those two calls and nowhere else.
 */
@ApplicationScoped
@InstanceOnly
@Path("/cles-api")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class ApiKeyResource {

    private final ApiKeyService keys;

    private final RecentAuthentication recent;

    private final SecurityIdentity identity;

    @Inject
    public ApiKeyResource(ApiKeyService keys, RecentAuthentication recent, SecurityIdentity identity) {
        this.keys = keys;
        this.recent = recent;
        this.identity = identity;
    }

    /** Every key, revoked ones included, with what the screen shows and never a value. */
    @GET
    public List<ApiKey> list() {
        return keys.list();
    }

    @POST
    // Declared by hand: the refusals carry a Response of their own.
    @APIResponse(responseCode = "201", content = @Content(schema = @Schema(implementation = NewApiKey.class)))
    public Response create(ApiKeyRequest demande, @CookieParam("planning-session") String session) {
        Response refus = reauthenticationRefusal(session);
        if (refus != null) {
            return refus;
        }
        ApiKeyRequest body = demande == null ? new ApiKeyRequest(null, null, null, null) : demande;
        NewApiKey created = keys.create(body.nom(), body.role(), body.editions(), body.expireLe());
        return Response.status(Response.Status.CREATED).entity(created).build();
    }

    /** A new value for the key, shown once; the old one keeps working for the overlap (zero: it stops at once). */
    @POST
    @Path("/{id}/rotation")
    @APIResponse(responseCode = "200", content = @Content(schema = @Schema(implementation = NewApiKey.class)))
    public Response rotate(
            @PathParam("id") String id,
            ApiKeyRotationRequest demande,
            @CookieParam("planning-session") String session) {
        Response refus = reauthenticationRefusal(session);
        if (refus != null) {
            return refus;
        }
        long overlap = demande == null || demande.recouvrementMinutes() == null ? 0 : demande.recouvrementMinutes();
        return Response.ok(keys.rotate(id, overlap)).build();
    }

    /** Revokes the key; effective on its next request. The key stays in the list, revoked. */
    @DELETE
    @Path("/{id}")
    public ApiKey revoke(@PathParam("id") String id) {
        return keys.revoke(id);
    }

    private Response reauthenticationRefusal(String session) {
        return recent.reauthenticationRequired(identity, session)
                .map(mode -> Response.status(Response.Status.CONFLICT)
                        .entity(new McpResource.ReauthenticationRequired(
                                "RECONNEXION_REQUISE_" + mode.name(),
                                mode.name(),
                                "Reconnectez-vous pour cette action : la dernière connexion est trop ancienne."))
                        .build())
                .orElse(null);
    }

    /**
     * @param role {@code LECTEUR} or {@code ORGANISATEUR}
     * @param editions the ids of the editions the key sees, at least one
     * @param expireLe when the key stops working; absent: it does not expire
     */
    public record ApiKeyRequest(
            String nom,
            String role,
            List<String> editions,
            @Schema(nullable = true) Instant expireLe) {}

    /** @param recouvrementMinutes how long the old value keeps working; absent or zero: it stops at once */
    public record ApiKeyRotationRequest(
            @Schema(nullable = true) Long recouvrementMinutes) {}
}
