package dev.sylvain.planning.api;

import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.EditionRequestScope;
import dev.sylvain.planning.service.espace.DeclarationDisponibiliteService;
import dev.sylvain.planning.service.espace.DeclarationDisponibiliteService.NouvelleDeclaration;
import dev.sylvain.planning.service.espace.DemandeEchangeService;
import dev.sylvain.planning.service.espace.DemandeEchangeService.NouvelleDemande;
import dev.sylvain.planning.service.espace.EspaceAccesService;
import dev.sylvain.planning.service.espace.EspaceAnimateurService;
import dev.sylvain.planning.service.espace.EspaceAnimateurService.DemandeEchangeView;
import dev.sylvain.planning.service.espace.EspaceAnimateurService.EspaceAnimateurView;
import dev.sylvain.planning.service.espace.EspaceInstallation;
import dev.sylvain.planning.service.espace.SignalementAbsenceService;
import dev.sylvain.planning.service.espace.TeammateRequestService;
import dev.sylvain.planning.service.espace.TeammateRequestService.NewCarpoolRequest;
import dev.sylvain.planning.service.export.FormatPlanning;
import dev.sylvain.planning.service.export.PlanningExportService;
import dev.sylvain.planning.service.journal.CurrentAction;
import dev.sylvain.planning.service.mail.MailFailureCategory;
import dev.sylvain.planning.service.publication.ConfirmationPlanningService;
import dev.sylvain.planning.service.publication.PlanPublieService;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import dev.sylvain.planning.service.rh.ContactsAnimateur;
import dev.sylvain.planning.service.rh.ContactsService;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.NewCookie;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import java.util.List;
import org.jboss.resteasy.reactive.RestResponse;

/**
 * The animateur self-service espace (issue #165), one of the two parts of the
 * API reachable without the admin session (the other being
 * {@link AbonnementIcsResource}): every route carries the animateur's
 * access token, printed as a link on their individual PDF planning.
 *
 * <p>The guards do all the plumbing, declaratively. {@link TokenRequired}
 * (bootstrap routes: code request, session opening) resolves the token — 404
 * unknown, nothing must help guessing one — and binds the owner's edition to
 * the request, so no {@code X-Edition-Id} header is ever trusted here.
 * {@link EspaceSessionRequired} (every other route) adds the session check on
 * top: since the espace serves the planning for download, the link alone is
 * not enough — a session opened by e-mail code (see {@link EspaceAccesService})
 * rides in the {@code planning-espace} HttpOnly cookie, and a valid token without
 * it answers 401 (the interface then shows the code screen). The methods below
 * only contain business calls: identity and edition come from the guards.</p>
 */
@Path("/espace-animateur")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class EspaceAnimateurResource {

    static final String COOKIE_SESSION = "planning-espace";

    private final EspaceAccesService espaceAccesService;

    private final EspaceAnimateurService espaceAnimateurService;

    private final DemandeEchangeService demandeEchangeService;

    private final DeclarationDisponibiliteService declarationService;

    private final EditionRequestScope editionRequestScope;

    private final PlanPublieService planPublieService;

    private final PlanningExportService planningExportService;

    private final ConfirmationPlanningService confirmationService;

    private final ReferenceDataService referenceDataService;

    private final TeammateRequestService teammateRequestService;

    private final SignalementAbsenceService signalementService;

    private final ContactsService contactsService;

    private final EspaceInstallation installation;

    private final CurrentAction currentAction;

    @Inject
    public EspaceAnimateurResource(
            EspaceAccesService espaceAccesService,
            EspaceAnimateurService espaceAnimateurService,
            DemandeEchangeService demandeEchangeService,
            DeclarationDisponibiliteService declarationService,
            EditionRequestScope editionRequestScope,
            PlanPublieService planPublieService,
            PlanningExportService planningExportService,
            ConfirmationPlanningService confirmationService,
            ReferenceDataService referenceDataService,
            TeammateRequestService teammateRequestService,
            SignalementAbsenceService signalementService,
            ContactsService contactsService,
            EspaceInstallation installation,
            CurrentAction currentAction) {
        this.currentAction = currentAction;
        this.installation = installation;
        this.espaceAccesService = espaceAccesService;
        this.espaceAnimateurService = espaceAnimateurService;
        this.demandeEchangeService = demandeEchangeService;
        this.declarationService = declarationService;
        this.editionRequestScope = editionRequestScope;
        this.planPublieService = planPublieService;
        this.planningExportService = planningExportService;
        this.confirmationService = confirmationService;
        this.referenceDataService = referenceDataService;
        this.teammateRequestService = teammateRequestService;
        this.signalementService = signalementService;
        this.contactsService = contactsService;
    }

    /**
     * The manifest that lets this espace be added to the phone's home screen. Under the person's own
     * address, as every call of the espace, so it opens nothing more than they already hold: the same
     * token filter answers an unknown or inactive-edition token like any other route. Token only, no
     * session — a browser fetches a manifest without credentials. Private, never shared by a cache.
     */
    @GET
    @Path("/{jeton}/manifeste.webmanifest")
    @Produces("application/manifest+json")
    @TokenRequired
    public RestResponse<EspaceInstallation.Manifest> manifest(@PathParam("jeton") String jeton) {
        return RestResponse.ResponseBuilder.ok(installation.manifest(jeton))
                .header(HttpHeaders.CACHE_CONTROL, "private, no-cache")
                .build();
    }

    /** Who I am, my persisted planning (with teammates) and the colleagues I can swap with. */
    @GET
    @Path("/{jeton}")
    @EspaceSessionRequired
    public EspaceAnimateurView espace() {
        return espaceAnimateurService.buildView(animateurCourant());
    }

    /**
     * « J'ai lu et je serai là » (issue #293): the only thing the espace ever
     * writes about the planning itself.
     *
     * <p>Deliberately not idempotent-by-refusal — clicking twice is a normal
     * gesture on a refreshed page and answers {@code 200} with the first date,
     * never an error. Confirming before anything was published is a
     * {@code 409}, raised by the service as a {@code BusinessError}.</p>
     */
    @POST
    @Path("/{jeton}/confirmation")
    @Consumes(MediaType.WILDCARD)
    @EspaceSessionRequired
    public ConfirmationPlanningService.AccuseReception confirmerPlanning() {
        return confirmationService.confirmer(animateurCourant());
    }

    /**
     * A colleague's seats, for the « créneau souhaité en échange » picker of
     * a directed exchange — the same slots-and-stands information the printed
     * global planning already circulates, nothing more. Past a ceiling of
     * distinct colleagues per window, {@code 429} + {@code Retry-After}
     * ({@link ColleagueLookupMapper}).
     */
    @GET
    @Path("/{jeton}/collegues/{collegueId}/postes")
    @EspaceSessionRequired
    @FoireOpenRequired
    public List<EspaceAnimateurService.PosteAnimateurView> colleaguePostes(@PathParam("collegueId") String collegueId) {
        return espaceAnimateurService.colleaguePostes(animateurCourant(), collegueId);
    }

    /**
     * « Qui peut me remplacer ? » on one of MY seats: the colleagues an
     * échange would really work with, for the animateur who does not want that
     * créneau and has nobody in mind. Read-only — no demande is created, and
     * the chosen colleague still has to agree.
     *
     * <p>Bounded like the admin's repair assistant: {@code plafond} caps how
     * many colleagues are simulated (one full analyse each), and the answer
     * says how many were eligible against how many were tried.</p>
     */
    @GET
    @Path("/{jeton}/suggestions-echange")
    @EspaceSessionRequired
    @FoireOpenRequired
    public EspaceAnimateurService.SuggestionsEchangeView suggestionsEchange(
            @QueryParam("creneauId") Long creneauId,
            @QueryParam("standId") String standId,
            @QueryParam("plafond") Integer plafond) {
        return espaceAnimateurService.suggestionsEchange(animateurCourant(), creneauId, standId, plafond);
    }

    /** My demandes d'échange, most recent first, whatever their statut. */
    @GET
    @Path("/{jeton}/demandes")
    @EspaceSessionRequired
    public List<DemandeEchangeView> demandes() {
        return espaceAnimateurService.toViews(demandeEchangeService.listForRequester(animateurCourant()));
    }

    /**
     * Demandes targeting ME — the ones awaiting my agreement before the admin
     * ever sees them, plus their history for context.
     */
    @GET
    @Path("/{jeton}/demandes-recues")
    @EspaceSessionRequired
    public List<DemandeEchangeView> receivedDemandes() {
        return espaceAnimateurService.toViews(demandeEchangeService.listForTarget(animateurCourant()));
    }

    /** I agree with a demande targeting me: it enters the admin queue, both sides now OK. */
    @POST
    @Path("/{jeton}/demandes-recues/{demandeId}/accord")
    @EspaceSessionRequired
    public Response grantReceivedDemande(@PathParam("demandeId") String demandeId) {
        return Response.ok(espaceAnimateurService
                        .toViews(List.of(demandeEchangeService.acceptByTarget(animateurCourant(), demandeId)))
                        .get(0))
                .build();
    }

    /** I decline a demande targeting me: terminal, the demandeur is told, the admin never arbitrates. */
    @POST
    @Path("/{jeton}/demandes-recues/{demandeId}/refus")
    @EspaceSessionRequired
    public Response declineReceivedDemande(@PathParam("demandeId") String demandeId) {
        return Response.ok(espaceAnimateurService
                        .toViews(List.of(demandeEchangeService.declineByTarget(animateurCourant(), demandeId)))
                        .get(0))
                .build();
    }

    /**
     * Submits a batch of demandes. Each one is prevalidated against the hard
     * constraints; the batch is stored whatever the verdicts (the response
     * tells which ones are infeasible in the current planning), and the admin
     * is notified once.
     */
    @POST
    @Path("/{jeton}/demandes")
    @EspaceSessionRequired
    public Response submit(List<NouvelleDemande> nouvelles) {
        try {
            return Response.ok(
                            espaceAnimateurService.toViews(demandeEchangeService.submit(animateurCourant(), nouvelles)))
                    .build();
        } catch (DeclarationDisponibiliteService.TooManyRequests e) {
            return Response.status(429)
                    .header(HttpHeaders.RETRY_AFTER, e.secondsBeforeNextTry())
                    .entity(new ValidationError(e.getMessage()))
                    .build();
        }
    }

    /**
     * The declaration tab (issue #291): whether the collection window is open,
     * which days the event covers, what game categories exist, what the
     * organisation currently holds for me, and where my own declarations stand.
     *
     * <p>Readable window closed — an animateur must be able to see what they
     * declared and what became of it, long after they may still change it.</p>
     */
    @GET
    @Path("/{jeton}/disponibilites")
    @EspaceSessionRequired
    public EspaceAnimateurService.DeclarationEspaceView declaration() {
        return espaceAnimateurService.buildDeclarationView(animateurCourant());
    }

    /** My own emergency contact and legal representative — nobody else's, and nothing a colleague's espace shows. */
    @GET
    @Path("/{jeton}/contacts")
    @EspaceSessionRequired
    public ContactsAnimateur contacts() {
        return contactsService.of(animateurCourant());
    }

    /** Replaces my contacts; the answer carries a warning for a minor with no legal representative. */
    @PUT
    @Path("/{jeton}/contacts")
    @EspaceSessionRequired
    public ContactsService.Saved saveContacts(ContactsAnimateur contacts) {
        return contactsService.saveOwn(animateurCourant(), contacts);
    }

    /** My own number on the fiche — nobody else's, and a colleague's espace never carries it. */
    @GET
    @Path("/{jeton}/telephone")
    @EspaceSessionRequired
    public ContactsService.TelephoneAnimateur telephone() {
        return contactsService.telephoneOf(animateurCourant());
    }

    /** Corrects my number; 409 when the fiche was written since I read it, the history keeping the field name only. */
    @PUT
    @Path("/{jeton}/telephone")
    @EspaceSessionRequired
    public ContactsService.TelephoneAnimateur saveTelephone(ContactsService.TelephoneAnimateur telephone) {
        currentAction.champsModifies(List.of("telephone"));
        return contactsService.saveOwnTelephone(animateurCourant(), telephone);
    }

    /**
     * Declares my unavailable days and my wishes. <b>The only write the espace
     * has ever opened</b>, and it writes nothing anybody relies on: the
     * proposal waits for an admin decision, and it replaces whatever I had
     * pending, so resending corrects rather than queues.
     */
    @POST
    @Path("/{jeton}/disponibilites")
    @EspaceSessionRequired
    public Response declarer(NouvelleDeclaration nouvelle) {
        try {
            declarationService.submit(animateurCourant(), nouvelle);
        } catch (DeclarationDisponibiliteService.TooManyRequests e) {
            // Same shape as the access-code ceiling next door: 429 carries the
            // delay left, so the interface can say when rather than only that.
            return Response.status(429)
                    .header(HttpHeaders.RETRY_AFTER, e.secondsBeforeNextTry())
                    .entity(new ValidationError(e.getMessage()))
                    .build();
        }
        return Response.ok(espaceAnimateurService.buildDeclarationView(animateurCourant()))
                .build();
    }

    /**
     * « Je ne pourrai pas être là » (issue #533): reports an absence on a whole
     * day or on one seat of the published plan. The second write the espace
     * opened, and open all edition long — the foire and the collection closed
     * included. Changes nothing in the plan: the organisation observes it.
     * Answers my reports, the new one included; {@code 429} with a
     * {@code Retry-After} over the ceiling, like the declaration.
     */
    @POST
    @Path("/{jeton}/signalements")
    @EspaceSessionRequired
    public Response reportAbsence(SignalementAbsenceService.NouveauSignalement nouveau) {
        try {
            signalementService.report(animateurCourant(), nouveau);
        } catch (SignalementAbsenceService.TooManyRequests e) {
            return Response.status(429)
                    .header(HttpHeaders.RETRY_AFTER, e.secondsBeforeNextTry())
                    .entity(new ValidationError(e.getMessage()))
                    .build();
        }
        return Response.ok(signalementService.ofAnimateur(animateurCourant())).build();
    }

    /** Withdraws one of my reports while the organisation has not settled it; {@code 409} after. */
    @DELETE
    @Path("/{jeton}/signalements/{signalementId}")
    @EspaceSessionRequired
    public List<SignalementAbsenceService.SignalementView> withdrawAbsenceReport(
            @PathParam("signalementId") long signalementId) {
        signalementService.withdraw(animateurCourant(), signalementId);
        return signalementService.ofAnimateur(animateurCourant());
    }

    /**
     * The Covoiturage tab: whether a request can be sent now — the collection
     * window of the declarations —, who can be named, and where my car stands
     * (none, pending, validated with whom, or set aside and why).
     *
     * <p>Readable window closed, like the declaration tab: an animateur must
     * be able to read what became of their request.</p>
     */
    @GET
    @Path("/{jeton}/covoiturage")
    @EspaceSessionRequired
    public EspaceAnimateurService.CarpoolEspaceView carpool() {
        return espaceAnimateurService.buildCarpoolView(animateurCourant());
    }

    /**
     * « Je viens avec… »: asks the organisation for a grouped arrival with up
     * to three teammates, replacing my pending request; an empty list
     * withdraws it. Sent apart from the declaration of availability — neither
     * one touches the other — and refused in 409 while a validated group holds
     * me, which only the organisation changes.
     */
    @POST
    @Path("/{jeton}/covoiturage")
    @EspaceSessionRequired
    public Response requestCarpool(NewCarpoolRequest request) {
        try {
            teammateRequestService.request(animateurCourant(), request == null ? List.of() : request.teammateIds());
        } catch (DeclarationDisponibiliteService.TooManyRequests e) {
            return Response.status(429)
                    .header(HttpHeaders.RETRY_AFTER, e.secondsBeforeNextTry())
                    .entity(new ValidationError(e.getMessage()))
                    .build();
        }
        return Response.ok(espaceAnimateurService.buildCarpoolView(animateurCourant()))
                .build();
    }

    /**
     * My planning as a PDF — same document as the admin's individual export,
     * downloadable by the animateur themself. Stays available when the foire
     * is closed: closing only stops the échanges, never the consultation.
     *
     * <p>{@code ?feuille=true} (or the legacy {@code ?format=feuille}) answers with the double-sided landscape sheet
     * instead of the booklet; anything else, including nothing, is the
     * booklet.</p>
     */
    @GET
    @Path("/{jeton}/planning.pdf")
    @EspaceSessionRequired
    @Produces("application/pdf")
    public Response planningPdf(@QueryParam("format") String format, @QueryParam("feuille") boolean feuille) {
        PlanningEvenement planning = planPublieService.planPublie();
        FormatPlanning layout = FormatPlanning.fromParameters(format, feuille);
        byte[] contenu = planningExportService.exportAnimateurPdfPublie(planning, animateurCourant(), layout);
        return Response.ok(contenu)
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + fileName(planning, "pdf", layout) + "\"")
                .build();
    }

    /** My planning as an ICS calendar, importable in any agenda app. */
    @GET
    @Path("/{jeton}/planning.ics")
    @EspaceSessionRequired
    @Produces("text/calendar")
    public Response planningIcs() {
        PlanningEvenement planning = planPublieService.planPublie();
        String contenu = planningExportService.exportAnimateurIcs(planning, animateurCourant());
        return Response.ok(contenu)
                .type("text/calendar; charset=utf-8")
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + fileName(planning, "ics") + "\"")
                .build();
    }

    /**
     * Revokes my calendar subscription URL and mints a new one — the gesture
     * that answers « my phone was lost, that link is out there ».
     *
     * <p>The rotation lives <b>here</b> rather than on an admin screen on
     * purpose. The URL is only ever shown in this espace, so its holder is the
     * only person who can know it leaked; and reaching this route already
     * costs the token <i>and</i> the e-mail code, which is a stronger proof
     * than the subscription itself will ever ask for. Nothing else moves: the
     * espace access token is a separate credential and keeps working, so the
     * link printed on an already-distributed PDF survives.</p>
     */
    @POST
    @Path("/{jeton}/abonnement")
    @Consumes(MediaType.WILDCARD)
    @EspaceSessionRequired
    public AbonnementToken regenerateAbonnementToken() {
        return new AbonnementToken(referenceDataService.regenerateAbonnementToken(animateurCourant()));
    }

    /** Body of a subscription rotation: the new token, nothing else. */
    public record AbonnementToken(String abonnementToken) {}

    /** Withdraws one of my own, still-pending demandes. */
    @POST
    @Path("/{jeton}/demandes/{demandeId}/annulation")
    @EspaceSessionRequired
    public Response cancel(@PathParam("demandeId") String demandeId) {
        demandeEchangeService.cancel(animateurCourant(), demandeId);
        return Response.noContent().build();
    }

    /**
     * Sends a fresh access code to the animateur's e-mail address. One of the
     * two bootstrap routes that only need the token: it is how a session gets
     * created in the first place.
     */
    @POST
    @Path("/{jeton}/code")
    @TokenRequired
    public Response requestCode() {
        try {
            return Response.ok(espaceAccesService.requestCode(animateurCourant()))
                    .build();
        } catch (EspaceAccesService.TooManyRequests e) {
            return Response.status(429)
                    .header(HttpHeaders.RETRY_AFTER, e.secondsBeforeNextTry())
                    .entity(new ValidationError(e.getMessage(), EspaceAccesService.TOO_MANY_CODES))
                    .build();
        } catch (BusinessError e) {
            // Its code travels to the screen through the mapper.
            throw e;
        } catch (IllegalArgumentException e) {
            return badRequest(e);
        } catch (RuntimeException e) {
            MailFailureCategory.logFailure(e, "Failed to mail an espace access code");
            return Response.serverError()
                    .entity(new ValidationError(
                            "L'envoi du code a échoué : réessayez dans quelques instants.",
                            EspaceAccesService.SENDING_FAILED))
                    .build();
        }
    }

    /**
     * Exchanges a valid code for the durable session cookie.
     *
     * <p>{@code Secure} is added as soon as the visitor reached the
     * application over HTTPS — the scheme of the request the visitor really
     * made, so a TLS-terminating reverse proxy announcing
     * {@code X-Forwarded-Proto: https} counts (see
     * {@code quarkus.http.proxy.proxy-address-forwarding}). Without it the
     * 30-day session cookie would also travel on a plain http request to the
     * same host, which is exactly what an attacker on the network needs.
     * Attaching it unconditionally instead would make the espace unusable on
     * the http-only local stack, so the flag follows the connection.</p>
     */
    @POST
    @Path("/{jeton}/session")
    @TokenRequired
    public Response openSession(CodeSession codeSession, @Context UriInfo uriInfo) {
        String session =
                espaceAccesService.openSession(animateurCourant(), codeSession == null ? null : codeSession.code());
        // The code was right: from here on the caller is the animateur.
        editionRequestScope.markIdentityProven();
        NewCookie cookie = new NewCookie.Builder(COOKIE_SESSION)
                .value(session)
                .path("/api/espace-animateur")
                .httpOnly(true)
                .sameSite(NewCookie.SameSite.STRICT)
                .secure(encryptedRequest(uriInfo))
                .maxAge((int) EspaceAccesService.VALIDITE_SESSION.toSeconds())
                .build();
        return Response.noContent().cookie(cookie).build();
    }

    /** True when the visitor's own request was HTTPS, proxy headers included. */
    private static boolean encryptedRequest(UriInfo uriInfo) {
        return "https".equalsIgnoreCase(uriInfo.getRequestUri().getScheme());
    }

    /** Body of the session opener: the code received by e-mail. */
    public record CodeSession(String code) {}

    /** The animateur the guard resolved from the URL token — never {@code null} once a guard ran. */
    private String animateurCourant() {
        return editionRequestScope.getTokenOwner().animateurId();
    }

    /** Same readable convention as the admin exports — the very same code, in fact. */
    private String fileName(PlanningEvenement planning, String extension) {
        return PlanningExportService.planningFileName(
                PlanningExportService.resolveAnimateurName(planning, animateurCourant()), extension);
    }

    /** The same name, told apart by layout: two downloads must not be one file. */
    private String fileName(PlanningEvenement planning, String extension, FormatPlanning format) {
        return PlanningExportService.planningFileName(
                PlanningExportService.resolveAnimateurName(planning, animateurCourant()), extension, format);
    }

    private static Response badRequest(IllegalArgumentException e) {
        return Response.status(Response.Status.BAD_REQUEST)
                .entity(new ValidationError(e.getMessage()))
                .build();
    }
}
