package dev.sylvain.planning.api;

import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.compte.BulkResponsablesService;
import dev.sylvain.planning.service.compte.Compte;
import dev.sylvain.planning.service.compte.CompteAccesService;
import dev.sylvain.planning.service.compte.CompteService;
import dev.sylvain.planning.service.compte.CompteTotpService;
import dev.sylvain.planning.service.compte.RecentAuthentication;
import dev.sylvain.planning.service.compte.RoleHabilitation;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.annotation.security.RolesAllowed;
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
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;

/**
 * Named accounts and the rights delegated to them. Administrators only, like
 * the rest of {@code /api}.
 *
 * <p>An account is <b>deactivated</b>, never deleted, and a right is
 * <b>withdrawn</b>, never deleted — the history must still be able to say who
 * held what, and when. A password is only ever chosen by its owner, through a mailed single-use link.</p>
 */
@Path("/comptes")
@RolesAllowed("admin")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class CompteResource {

    private final CompteService comptes;
    private final CompteAccesService acces;
    private final CompteTotpService totp;
    private final BulkResponsablesService bulk;
    private final RecentAuthentication recent;
    private final SecurityIdentity identity;

    @Inject
    public CompteResource(
            CompteService comptes,
            CompteAccesService acces,
            CompteTotpService totp,
            BulkResponsablesService bulk,
            RecentAuthentication recent,
            SecurityIdentity identity) {
        this.comptes = comptes;
        this.acces = acces;
        this.totp = totp;
        this.bulk = bulk;
        this.recent = recent;
        this.identity = identity;
    }

    @GET
    public List<Compte> list() {
        return comptes.list();
    }

    /**
     * Creates the account; {@code inviter} also mails it the link to choose its
     * password. The invitation failing leaves the account created: the answer
     * is the refusal, and the account is invited again from its row.
     */
    @POST
    public Compte create(NouveauCompte nouveau) {
        Compte compte =
                comptes.create(nouveau == null ? null : nouveau.email(), nouveau == null ? null : nouveau.nom());
        if (nouveau != null && Boolean.TRUE.equals(nouveau.invite())) {
            try {
                acces.sendLink(compte.id(), true);
            } catch (BusinessError e) {
                throw new BusinessError.Conflict("Le compte est créé, mais l'invitation n'a pas pu partir ("
                        + e.getMessage() + ") : renvoyez-la depuis sa ligne.");
            }
        }
        return compte;
    }

    /** Mails the link to choose a first password (72 h, single use); the administrator never sees it. */
    @POST
    @Path("/{id}/invitation")
    @Consumes(MediaType.WILDCARD)
    public void invite(@PathParam("id") String id) {
        acces.sendLink(id, true);
    }

    /** Mails the link to choose a new password (1 h, single use); the old one stays until it is used. */
    @POST
    @Path("/{id}/reinitialisation")
    @Consumes(MediaType.WILDCARD)
    public void reset(@PathParam("id") String id) {
        acces.sendLink(id, false);
    }

    /**
     * Takes the second factor off an account whose person lost the phone and the backup codes: the account
     * then signs in with its password and the mailed code again, and chooses to enrol anew. Asks for a recent
     * sign-in of the one who resets, the account's own included.
     */
    @POST
    @Path("/{id}/totp/reinitialisation")
    @Consumes(MediaType.WILDCARD)
    @APIResponse(responseCode = "204", description = "The second factor of the account is off")
    public Response resetTotp(@PathParam("id") String id, @CookieParam("planning-session") String session) {
        Response refus = CompteTotpResource.reauthenticationRefusal(recent, identity, session);
        if (refus != null) {
            return refus;
        }
        comptes.list().stream()
                .filter(c -> c.id().equals(id))
                .findFirst()
                .orElseThrow(() -> new BusinessError.NotFound("Compte inconnu : " + id));
        totp.remove(id);
        return Response.noContent().build();
    }

    @POST
    @Path("/{id}/desactivation")
    @Consumes(MediaType.WILDCARD)
    public Compte deactivate(@PathParam("id") String id) {
        return comptes.deactivate(id);
    }

    @POST
    @Path("/{id}/reactivation")
    @Consumes(MediaType.WILDCARD)
    public Compte reactivate(@PathParam("id") String id) {
        return comptes.reactivate(id);
    }

    @POST
    @Path("/{id}/habilitations")
    public Compte grant(@PathParam("id") String id, NouvelleHabilitation habilitation) {
        return habilitation == null
                ? comptes.grant(id, null, null, null)
                : comptes.grant(
                        id,
                        habilitation.role(),
                        habilitation.editionId(),
                        habilitation.expireLe(),
                        habilitation.standIds());
    }

    /** Reads a pasted list of responsables against the accounts and stands as they are: writes nothing. */
    @POST
    @Path("/responsables/apercu")
    public BulkResponsablesService.ResultatResponsables previewResponsables(ListeResponsables liste) {
        return bulk.preview(liste == null ? null : liste.texte());
    }

    /** Does what the preview showed, line by line: a refused line does not stop the others. */
    @POST
    @Path("/responsables")
    public BulkResponsablesService.ResultatResponsables inviteResponsables(ListeResponsables liste) {
        return bulk.apply(liste == null ? null : liste.texte());
    }

    /** Withdraws a right: it stays in the list, dated, and opens nothing any more. */
    @DELETE
    @Path("/{id}/habilitations/{habilitationId}")
    public Compte withdraw(@PathParam("id") String id, @PathParam("habilitationId") String habilitationId) {
        return comptes.withdraw(id, habilitationId);
    }

    /** @param texte one « address ; stand, stand » per line */
    public record ListeResponsables(String texte) {}

    public record NouveauCompte(
            String email,
            @Schema(nullable = true) String nom,
            @Schema(nullable = true) Boolean invite) {}

    /**
     * @param editionId {@code null} for every edition
     * @param expireLe  {@code null} for no expiry
     * @param standIds  the stands of a responsable de stand's right, absent for the other roles
     */
    public record NouvelleHabilitation(
            RoleHabilitation role,
            @Schema(nullable = true) String editionId,
            @Schema(nullable = true) Instant expireLe,
            List<String> standIds) {}
}
