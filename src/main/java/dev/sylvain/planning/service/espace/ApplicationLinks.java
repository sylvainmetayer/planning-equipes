package dev.sylvain.planning.service.espace;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.core.UriBuilder;
import java.net.URI;
import java.time.LocalDate;
import java.util.Optional;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/**
 * Every link this application prints outside itself — in a notification mail,
 * on an exported PDF. Single place that knows the public base URL and the
 * screen each link targets, so a link cannot be assembled two different ways
 * in two different services (it was: {@code MailService} concatenated the base
 * URL as configured while {@code PlanningExportService} stripped its trailing
 * slash, so {@code planning.public-url=https://planning.example.org/} produced a
 * double slash in mails and a correct URL on PDFs).
 *
 * <p><b>These are routes of the Angular SPA</b>
 * ({@code src/main/webui/src/app/app.routes.ts}), <b>not</b> JAX-RS paths, so
 * they cannot be derived from a resource class with
 * {@code UriBuilder.fromResource(...)}: the API is mounted under
 * {@code quarkus.rest.path=/api}, so deriving {@code /echanges} from
 * {@link dev.sylvain.planning.api.DemandeEchangeResource}
 * would yield {@code /api/echanges} — the JSON endpoint instead of the screen —
 * and the two other screens have no resource to derive anything from. Renaming
 * a route in {@code app.routes.ts} means renaming it here; that coupling is
 * the reason it lives in exactly one file.</p>
 */
@ApplicationScoped
public class ApplicationLinks {
    private static final String JETON = "{jeton}";

    /** Admin screen where échange demandes are accepted or refused. */
    private static final String ECRAN_ECHANGES = "echanges";

    /** Admin screen of the Diagnostic, whose « Problèmes » tab lists the constraints a solved plan still breaks. */
    private static final String ECRAN_DIAGNOSTIC = "diagnostic";

    private static final String ONGLET_PROBLEMES = "problemes";

    /** Admin screen where self-service declarations are applied or refused: a tab of Animateurs. */
    private static final String ECRAN_ANIMATEURS = "animateurs";

    private static final String ONGLET_DISPONIBILITES = "disponibilites";

    /**
     * Admin screen of the day under way, where an absence reported from an
     * espace is observed and repaired.
     */
    private static final String ECRAN_JOUR = "aujourdhui";

    /**
     * Admin screen holding the instance-wide settings, the automatic backup
     * among them; the tab is URL state (ADR 0012).
     */
    private static final String ECRAN_PARAMETRES = "parametres";

    /** The query parameter an admin screen reads its tab from. */
    private static final String TAB_PARAM = "onglet";

    private static final String ONGLET_INSTANCE = "instance";

    /** The Paramètres tab of the edition's own settings, where the weather alert lives. */
    private static final String ONGLET_EDITION = "edition";

    /** Its weather block, an anchor of the page. */
    private static final String ANCRE_METEO = "meteo";

    /** Admin screen « Règles du planning », and the tab where the consignes are posed. */
    private static final String ECRAN_CONSIGNES = "regles";

    private static final String ONGLET_CONSIGNES = "consignes";

    /** Admin screen « Diffuser », where a publication is prepared and its sends are followed. */
    private static final String ECRAN_PUBLICATION = "publication";

    /** Public page (outside the admin shell) where a local account chooses its password. */
    private static final String ECRAN_MOT_DE_PASSE = "mot-de-passe";

    /** Espace animateur, whose {@code :token} segment IS the credential. */
    private static final String ESPACE_ANIMATEUR = "animateur";

    /** Tab of the espace where an animateur declares — a child route of the above. */
    private static final String ESPACE_DISPONIBILITES = "disponibilites";

    /** Tab of the espace where the swap requests, sent and received, are answered. */
    private static final String ESPACE_ECHANGES = "echanges";

    /** Tab of the espace where an animateur asks for, and reads, their covoiturage. */
    private static final String ESPACE_COVOITURAGE = "covoiturage";

    /**
     * The query parameter naming the edition an admin screen's link is about:
     * read before the screen loads, so a link opened in a tab working in
     * another edition asks before switching rather than opening the screen in
     * the wrong one. A link printed before it, without the parameter, opens in
     * the tab's edition as it always did.
     */
    private static final String EDITION_PARAM = "edition";

    /** Configured base URL, trimmed, or empty when unset or blank. */
    private final Optional<String> base;

    /**
     * Constructor injection rather than a field: the value is immutable, and a
     * test builds the component with the base URL it wants instead of writing
     * into a package-private field from outside.
     *
     * @param baseUrl public base URL of the application. {@link Optional}
     *                because a deployment that has none simply prints no link
     *                — every accessor is empty then, and every caller already
     *                treats a missing link as "say nothing"
     */
    @Inject
    public ApplicationLinks(@ConfigProperty(name = "planning.public-url") Optional<String> baseUrl) {
        this.base = baseUrl.map(String::trim).filter(url -> !url.isBlank());
    }

    /**
     * Whether the base URL points at this very machine ({@code localhost},
     * a loopback address): a link written with it opens nothing for whoever
     * reads the mail, and says the operator never set {@code PUBLIC_URL}.
     */
    public boolean pointsToLocalhost() {
        return base.map(url -> {
                    String host = URI.create(url).getHost();
                    return host == null || host.equals("localhost") || host.equals("127.0.0.1") || host.equals("[::1]");
                })
                .orElse(false);
    }

    /**
     * {@code link} naming the edition it is about. Left as it is without a
     * link, or without an edition — an instance's own message (the backup)
     * belongs to none. The id travels as a template value, encoded.
     */
    public static String inEdition(String link, String editionId) {
        if (link == null || editionId == null) {
            return link;
        }
        return UriBuilder.fromUri(link)
                .replaceQueryParam(EDITION_PARAM, "{edition}")
                .build(editionId)
                .toString();
    }

    /** Whether links can be printed at all — false when no base URL is configured. */
    public boolean disponible() {
        return base.isPresent();
    }

    public Optional<String> echangesScreen() {
        return base.map(
                url -> UriBuilder.fromUri(url).path(ECRAN_ECHANGES).build().toString());
    }

    public Optional<String> problemesScreen() {
        return base.map(url -> UriBuilder.fromUri(url)
                .path(ECRAN_DIAGNOSTIC)
                .queryParam(TAB_PARAM, ONGLET_PROBLEMES)
                .build()
                .toString());
    }

    /** The Paramètres screen, on the tab where the backup report lives. */
    public Optional<String> parametresGlobauxScreen() {
        return base.map(url -> UriBuilder.fromUri(url)
                .path(ECRAN_PARAMETRES)
                .queryParam(TAB_PARAM, ONGLET_INSTANCE)
                .build()
                .toString());
    }

    public Optional<String> disponibilitesScreen() {
        return base.map(url -> UriBuilder.fromUri(url)
                .path(ECRAN_ANIMATEURS)
                .queryParam(TAB_PARAM, ONGLET_DISPONIBILITES)
                .build()
                .toString());
    }

    /** The weather alert's settings, which the mail saying the service stopped answering links to. */
    public Optional<String> parametresMeteoScreen() {
        return base.map(url -> UriBuilder.fromUri(url)
                .path(ECRAN_PARAMETRES)
                .queryParam(TAB_PARAM, ONGLET_EDITION)
                .fragment(ANCRE_METEO)
                .build()
                .toString());
    }

    /**
     * The page where a local account chooses its password. The single-use token
     * rides in the <b>fragment</b>: a fragment never reaches a server, a proxy's
     * access log or a {@code Referer}, which a query string would.
     */
    public Optional<String> passwordScreen(String token) {
        return base.map(url -> UriBuilder.fromUri(url)
                .path(ECRAN_MOT_DE_PASSE)
                .fragment(JETON)
                .build(token)
                .toString());
    }

    /**
     * The consignes of one date, as a weather alert points at them — in the
     * application, the address the home screen's « Préparer la consigne »
     * follows. With {@code create}, the form opens on that date, pre-filled
     * with {@code presetId} when there is one; without, the date's existing
     * consigne is shown. Nothing is applied by following it.
     */
    public static String consigneRoute(LocalDate date, String presetId, boolean create) {
        return consignes(UriBuilder.fromPath("/"), date, presetId, create);
    }

    /** The same, absolute, for the mail of a weather alert. */
    public Optional<String> consigneScreen(LocalDate date, String presetId, boolean create) {
        return base.map(url -> consignes(UriBuilder.fromUri(url), date, presetId, create));
    }

    /** The preset id travels as a template value, encoded rather than concatenated. */
    private static String consignes(UriBuilder start, LocalDate date, String presetId, boolean create) {
        UriBuilder route = start.path(ECRAN_CONSIGNES)
                .queryParam(TAB_PARAM, ONGLET_CONSIGNES)
                .queryParam("date", date.toString());
        if (create) {
            route.queryParam("nouvelle", "1");
            if (presetId != null) {
                return route.queryParam("prereglage", "{prereglage}")
                        .build(presetId)
                        .toString();
            }
        }
        return route.build().toString();
    }

    /** The Diffuser screen, which an outgoing webhook announcing a publication links to. */
    public Optional<String> publicationScreen() {
        return base.map(
                url -> UriBuilder.fromUri(url).path(ECRAN_PUBLICATION).build().toString());
    }

    /** « Mon stand », the responsable de stand's screen, which their mails link to. */
    public Optional<String> monStandScreen() {
        return base.map(
                url -> UriBuilder.fromUri(url).path("responsable").build().toString());
    }

    /** The day under way, where the absences reported from the espaces wait. */
    public Optional<String> jourScreen() {
        return base.map(url -> UriBuilder.fromUri(url).path(ECRAN_JOUR).build().toString());
    }

    /**
     * The espace of the animateur holding {@code token}, empty without a token.
     * The token travels as a template value rather than being concatenated, so
     * it is URL-encoded and never reinterpreted as a URI template.
     */
    public Optional<String> espaceAnimateur(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        return base.map(url -> UriBuilder.fromUri(url)
                .path(ESPACE_ANIMATEUR)
                .path(JETON)
                .build(token)
                .toString());
    }

    /**
     * The declaration tab of that espace — where the invitation mail of a
     * collection window sends its reader, so the form is the first thing they
     * see rather than something to go looking for.
     */
    public Optional<String> espaceDisponibilites(String token) {
        return espaceTab(token, ESPACE_DISPONIBILITES);
    }

    /**
     * The Covoiturage tab of that espace — where the mail announcing a decision
     * on a covoiturage sends its reader, since that is where the group, or the
     * reason it was set aside, is shown.
     */
    public Optional<String> espaceCovoiturage(String token) {
        return espaceTab(token, ESPACE_COVOITURAGE);
    }

    /** The Échanges tab of that espace — where a proposed swap is accepted or declined. */
    public Optional<String> espaceEchanges(String token) {
        return espaceTab(token, ESPACE_ECHANGES);
    }

    private Optional<String> espaceTab(String token, String tab) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        return base.map(url -> UriBuilder.fromUri(url)
                .path(ESPACE_ANIMATEUR)
                .path(JETON)
                .path(tab)
                .build(token)
                .toString());
    }
}
