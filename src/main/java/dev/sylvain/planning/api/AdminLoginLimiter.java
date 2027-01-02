package dev.sylvain.planning.api;

import dev.sylvain.planning.config.ConfigAdminLogin;
import dev.sylvain.planning.config.ConfigOidc;
import dev.sylvain.planning.config.TrustedProxies;
import dev.sylvain.planning.service.FailureLockout;
import dev.sylvain.planning.service.compte.SessionOpenings;
import dev.sylvain.planning.service.journal.LoginJournalEntry;
import dev.sylvain.planning.service.journal.LoginJournalEntry.Evenement;
import dev.sylvain.planning.service.journal.LoginJournalService;
import io.quarkus.security.spi.runtime.AuthenticationFailureEvent;
import io.quarkus.vertx.http.runtime.filters.Filters;
import io.smallrye.mutiny.infrastructure.Infrastructure;
import io.vertx.core.http.Cookie;
import io.vertx.core.http.HttpHeaders;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.http.HttpServerResponse;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

/**
 * Locks the admin form login out after a run of failures.
 *
 * <p>The application has a single account, {@code admin}, with no second
 * factor: one pair of credentials opens the personal data of ~150 people,
 * minors included. {@code /j_security_check} nonetheless accepted attempts at
 * the speed of the network — while revealing the MCP key already locked out
 * after five tries. This is the same lock, put where it was missing most.</p>
 *
 * <h2>How a failure and a success are told apart</h2>
 *
 * <p>Both answer with a redirect to the same page ({@code landing-page} and
 * {@code error-page} point at the same place), so neither the status nor
 * {@code Location} separates them. Both sides are therefore read elsewhere,
 * and not in the same place:</p>
 *
 * <ul>
 * <li><b>the failure</b> is the Quarkus {@link AuthenticationFailureEvent}
 * ({@code quarkus.security.events.enabled}), which carries the
 * {@link RoutingContext} of the attempt — hence its address;</li>
 * <li><b>the success</b> is read off the request itself. Quarkus does have a
 * successful-login event ({@code FormAuthenticationEvent}), but it carries
 * nothing except its own type: no HTTP context, so no address to give the
 * credit back to. A successful login is then recognised by what it leaves
 * behind — an identity set on the request, a session cookie in the response —
 * and either one of the two is enough.</li>
 * </ul>
 *
 * <p>The window runs from the <b>last</b> failure: a blocked request never
 * reaches authentication, so it produces no new one, and the lock does lift
 * {@code duree-blocage} after the last real attempt.</p>
 *
 * <p>In memory and per address: see {@link #address(RoutingContext)} for what
 * "address" means behind a proxy, and {@code site/src/docs/installer/securite.md} for what is
 * left to the reverse proxy.</p>
 *
 * <h2>The trace it leaves</h2>
 *
 * <p>Seeing each outcome, it is also what writes the admin login journal
 * ({@link LoginJournalService}, ADR 0076): a successful login, every failure,
 * and the lockout — once, on the failure that reaches the ceiling. A request
 * refused while locked writes nothing: it tried no credential, and one line
 * per refusal would hand the table to whoever hammers the form. The time and
 * the address go in, never the password nor the username typed. The write
 * leaves the event loop for a worker, and its failure costs nothing but the
 * line. Under an attack from many addresses, {@link LoginJournalThrottle}
 * bounds what reaches the table and the worker pool.</p>
 */
@ApplicationScoped
public class AdminLoginLimiter {

    private static final Logger LOG = Logger.getLogger(AdminLoginLimiter.class);

    /** Target of the Quarkus form login ({@code quarkus.http.auth.form.post-location} by default). */
    static final String CHEMIN_CONNEXION = "/j_security_check";

    /** The password step of a local sign-in: not a form login, but an attempt the lock counts. */
    static final String CHEMIN_MOT_DE_PASSE = "/api/auth/connexion";

    /**
     * Whether {@code path} is one the form mechanism treats as a login. Quarkus'
     * {@code FormAuthenticationMechanism} accepts any POST whose path
     * <em>ends</em> with the post location — {@code /api/j_security_check} logs
     * in as well as {@code /j_security_check} — so every guard of that door
     * matches the same way, or a prefix walks around it.
     */
    static boolean isLoginPath(String path) {
        return path != null && (path.endsWith(CHEMIN_CONNEXION) || isPasswordStepPath(path));
    }

    /**
     * The form post of a <b>local account</b> (a password, then its mailed
     * code, exchanged for a challenge): the same mechanism, hence the same lock
     * and the same journal, on a path of its own so that the closed
     * break-glass door ({@link FormLoginSecours}) does not shut it.
     */
    static final String CHEMIN_CONNEXION_LOCALE = CHEMIN_MOT_DE_PASSE + CHEMIN_CONNEXION;

    /** Trailing slashes do not make another route: {@code /api/auth/connexion/} is the same one. */
    static boolean isPasswordStepPath(String path) {
        if (path == null) {
            return false;
        }
        int end = path.length();
        while (end > 0 && path.charAt(end - 1) == '/') {
            end--;
        }
        return path.substring(0, end).equals(CHEMIN_MOT_DE_PASSE);
    }

    static boolean isLocalLoginPath(String path) {
        return path != null && path.endsWith(CHEMIN_CONNEXION_LOCALE);
    }

    /** The form login of the break-glass {@code admin} account. */
    static boolean isAdminFormPath(String path) {
        return path != null && path.endsWith(CHEMIN_CONNEXION) && !isLocalLoginPath(path);
    }

    /** Set on a request that holds a slot of {@link #failures} not settled yet. */
    private static final String RESERVED = AdminLoginLimiter.class.getName() + ".reserved";

    /** After the security headers, before anything handles the request. */
    private static final int PRIORITE = 250;

    private final ConfigAdminLogin config;

    private final LoginJournalService journal;

    private final ConfigOidc oidc;

    private final SessionOpenings openings;

    /** Read from the configuration so the two can never drift apart. */
    private final String nomCookieSession;

    @Inject
    public AdminLoginLimiter(
            ConfigAdminLogin config,
            LoginJournalService journal,
            ConfigOidc oidc,
            @ConfigProperty(name = "quarkus.http.auth.form.cookie-name") String nomCookieSession,
            SessionOpenings openings) {
        this.openings = openings;
        this.config = config;
        this.journal = journal;
        this.oidc = oidc;
        this.nomCookieSession = nomCookieSession;
    }

    /**
     * Hard ceiling on the number of tracked addresses.
     *
     * <p>Only a successful login and a lockout check remove an entry, so an
     * address that fails once and never comes back stays counted for good — and
     * the map is fed by attempts, which is to say by anyone. Sweeping only the
     * <em>expired</em> entries would not bound it: an attacker inserting
     * distinct keys inside one window sees none of them expire, keeps them all,
     * and makes every later failure pay a full O(n) scan. So past the ceiling
     * the oldest entries are evicted outright, expired or not.</p>
     *
     * <p>Evicting a live counter is the lesser evil, and a narrow one: it costs
     * one address its lock, it takes a thousand distinct addresses inside
     * fifteen minutes to trigger, and the alternative is unbounded memory plus
     * quadratic work on the request path.</p>
     */
    private static final int ADRESSES_MAX = 1_000;

    /** Local sign-in: the address alone locks at this multiple of the ceiling; see {@link #recordFailure}. */
    private static final int LOCAL_ADDRESS_FACTOR = 10;

    private final FailureLockout pairFailures = new FailureLockout(ADRESSES_MAX);
    private final FailureLockout localAddressFailures = new FailureLockout(ADRESSES_MAX);

    /** Consecutive failures per address, shared in shape with the MCP key lock. */
    private final FailureLockout failures = new FailureLockout(ADRESSES_MAX);

    /**
     * Failed attempts journalled per hour, instance-wide. One address alone
     * stays far below: locked after {@code CONNEXION_MAX_ECHECS} failures for
     * {@code CONNEXION_DUREE_BLOCAGE}, it fails twenty times an hour with the
     * defaults; only many addresses at once reach it.
     */
    private static final int FAILURES_PER_HOUR = 1_000;

    /** Journal writes handed to the worker pool and not over yet. */
    private static final int MAX_PENDING_WRITES = 64;

    private final LoginJournalThrottle throttle =
            new LoginJournalThrottle(FAILURES_PER_HOUR, Duration.ofHours(1), MAX_PENDING_WRITES);

    /**
     * The declared proxies, parsed once. Built here rather than lazily so a
     * malformed entry fails the boot: skipping it would leave the deployment
     * believing it had declared its proxy, while the lock quietly counted every
     * visitor on the proxy's own single counter.
     */
    private final AtomicReference<TrustedProxies> proxysFiables = new AtomicReference<>(TrustedProxies.NONE);

    public void register(@Observes Filters filtres) {
        proxysFiables.set(TrustedProxies.of(config.proxysFiables().orElse(List.of())));
        filtres.register(this::apply, PRIORITE);
    }

    private void apply(RoutingContext contexte) {
        if (!isLoginPath(contexte.normalizedPath())) {
            carryOpeningOver(contexte);
            contexte.next();
            return;
        }
        String address = address(contexte);
        // The password step asks its own lock in the resource, which knows the account.
        long attente = lockoutFor(contexte, address);
        if (attente > 0) {
            contexte.response()
                    .setStatusCode(429)
                    .putHeader("Retry-After", String.valueOf(attente))
                    .putHeader("Content-Type", "application/json;charset=UTF-8")
                    .end("{\"message\":\"Trop de tentatives de connexion : réessayez dans "
                            + Math.max(1, (attente + 59) / 60) + " minute(s).\"}");
            return;
        }
        if (!isPasswordStepPath(contexte.normalizedPath()) && contexte.request().method() == HttpMethod.POST) {
            boolean locale = isLocalLoginPath(contexte.normalizedPath());
            if (!locale) {
                settleWhenOver(contexte, address);
            }
            // Just before the headers leave, so the instant is noted before the client can use the cookie.
            String previous = requestSessionCookie(contexte);
            contexte.addHeadersEndHandler(v -> {
                String opened = newSessionCookie(contexte, previous);
                if (opened != null) {
                    // When this session opens, for the recent sign-in control (ADR 0097).
                    openings.record(opened, Instant.now());
                }
            });
            contexte.addEndHandler(issue -> {
                if (issue.succeeded() && successfulLogin(contexte)) {
                    recordSuccess(address, locale);
                }
            });
        } else {
            // Only a form post logs in: any other request on these paths is an ordinary one, whose
            // reissued cookie keeps its opening, and which neither journals a login nor clears failures.
            carryOpeningOver(contexte);
        }
        contexte.next();
    }

    /** Seconds the address is locked out of this login path; 0 when it may try. */
    private long lockoutFor(RoutingContext contexte, String address) {
        String path = contexte.normalizedPath();
        if (isPasswordStepPath(path)) {
            return 0;
        }
        if (isLocalLoginPath(path)) {
            return localAddressLockout(address);
        }
        // A post tries a password: its slot is reserved, so that a burst sent in parallel gets no more than the
        // ceiling's worth of guesses. Anything else only reads the lock.
        return contexte.request().method() == HttpMethod.POST
                ? failures.reserve(address, config.maxEchecs(), config.dureeBlocage())
                : lockoutSeconds(address);
    }

    /**
     * Gives back the slot a post to the admin form reserved, once its response is over, whatever became of it: a
     * failure has settled it on the way ({@link #recordFailure}), a success clears the run, anything else — the
     * closed break-glass door, a connection dropped — counts for nothing.
     */
    private void settleWhenOver(RoutingContext contexte, String address) {
        contexte.put(RESERVED, Boolean.TRUE);
        contexte.addEndHandler(issue -> {
            if (contexte.remove(RESERVED) != null) {
                boolean opened = issue.succeeded() && successfulLogin(contexte);
                failures.settle(
                        address,
                        opened ? FailureLockout.Outcome.SUCCESS : FailureLockout.Outcome.NEITHER,
                        config.dureeBlocage());
            }
        });
    }

    private void recordSuccess(String address, boolean locale) {
        if (!locale) {
            // A local success must not wipe the failures other accounts
            // earned this address: that is how a spray resets itself.
            failures.clear(address);
        }
        // Behind an OIDC provider the admin form is the break-glass
        // door: the journal says so, it is the line an operator
        // looks for. A local account is an ordinary sign-in.
        Evenement evenement = oidc.enabled() && !locale ? Evenement.CONNEXION_SECOURS : Evenement.CONNEXION;
        recordAttempt(false, List.of(new LoginJournalEntry(0, Instant.now(), evenement, address)));
    }

    /**
     * A password attempt on the closed break-glass door: an {@code ECHEC} line
     * through the same throttle, address only, never what was typed. It counts
     * toward no lockout — the door answers 409 to everyone, and a lock on top of
     * it would be one more thing to explain.
     */
    void recordClosedDoorAttempt(RoutingContext contexte) {
        recordAttempt(true, List.of(new LoginJournalEntry(0, Instant.now(), Evenement.ECHEC, address(contexte))));
    }

    void onFailure(@Observes AuthenticationFailureEvent evenement) {
        Object contexte = evenement.getEventProperties().get(RoutingContext.class.getName());
        // The other mechanisms (MCP key, session already
        // open) raise the same event and have nothing to do with this lock.
        if (!(contexte instanceof RoutingContext routage)
                || !isLoginPath(routage.normalizedPath())
                || isPasswordStepPath(routage.normalizedPath())) {
            return;
        }
        recordFailure(routage);
    }

    /**
     * A refused form post: counted against the address, journalled, and the
     * lockout written when it is the one reaching the ceiling.
     */
    void recordFailure(RoutingContext routage) {
        recordFailure(routage, false, null);
    }

    /**
     * Settles the slot {@link #reservePasswordStep} took: a failure is counted
     * and journalled like any other, a success forgives this pair's failures
     * and nobody else's, anything else (a refusal before the password was
     * judged, an error) gives the slot back.
     */
    void settlePasswordStep(RoutingContext routage, String account, FailureLockout.Outcome outcome) {
        if (outcome == FailureLockout.Outcome.FAILURE) {
            recordFailure(routage, true, account);
        } else {
            pairFailures.settle(pairKey(address(routage), account), outcome, config.dureeBlocage());
        }
    }

    /**
     * Failures of the <b>local</b> sign-in are counted by pair (address,
     * account) at the ceiling of the form, and by address alone at ten times
     * that: behind a shared address (the wifi of a festival) a few people's
     * typos must not shut everyone out for a quarter of an hour, while a spray
     * of one password at many accounts, or many passwords at one, still meets a
     * wall. Only the password step knows the account, and it reserved its pair
     * slot ({@code reserved}); the form post's event carries no username.
     */
    private void recordFailure(RoutingContext routage, boolean reserved, String account) {
        String address = address(routage);
        // A reserved slot is settled whatever the path looks like: the resource reserves on any path that
        // reaches it, and a slot left in flight would hold the pair shut for good.
        boolean local =
                reserved || isLocalLoginPath(routage.normalizedPath()) || isPasswordStepPath(routage.normalizedPath());
        Instant now = Instant.now();
        int run;
        int ceiling = config.maxEchecs();
        if (local) {
            int pairRun = reserved
                    ? pairFailures.settle(
                            pairKey(address, account), FailureLockout.Outcome.FAILURE, config.dureeBlocage())
                    : 0;
            int addressRun = localAddressFailures.recordFailure(address, config.dureeBlocage());
            boolean reached = pairRun == ceiling || addressRun == ceiling * LOCAL_ADDRESS_FACTOR;
            run = reached ? ceiling : 0;
        } else {
            run = routage.remove(RESERVED) != null
                    ? failures.settle(address, FailureLockout.Outcome.FAILURE, config.dureeBlocage())
                    : failures.recordFailure(address, config.dureeBlocage());
        }
        List<LoginJournalEntry> lines = new ArrayList<>();
        lines.add(new LoginJournalEntry(0, now, Evenement.ECHEC, address));
        // Equal, not at least: the lock engages once, on the failure that
        // reaches the ceiling — a parallel straggler past it adds no lockout.
        if (ceiling > 0 && run == ceiling) {
            lines.add(new LoginJournalEntry(0, now, Evenement.VERROUILLAGE, address));
        }
        recordAttempt(true, lines);
    }

    /**
     * Hands the lines to a worker: both callers run on the event loop, where a
     * JDBC write must not block. One task per attempt, so a failure and the
     * lockout it triggered land in that order — or are dropped together, when
     * the throttle says the journal has had its share.
     */
    private void recordAttempt(boolean failure, List<LoginJournalEntry> lines) {
        if (!throttle.admit(failure, Instant.now())) {
            return;
        }
        try {
            Infrastructure.getDefaultWorkerPool().execute(() -> {
                try {
                    journal.append(lines);
                } finally {
                    throttle.done();
                }
            });
        } catch (RuntimeException e) {
            throttle.done();
            LOG.warnf("An admin login attempt could not be handed to the journal: %s", e);
        }
    }

    /**
     * What a successful login leaves behind: the identity established on the
     * request, and the session cookie in the response. A failure produces
     * neither — which is exactly what
     * {@code AuthentificationAdminTest#unMauvaisMotDePasseEstRefuse} already
     * checks.
     */
    private boolean successfulLogin(RoutingContext contexte) {
        return contexte.user() != null || sessionCookieSet(contexte);
    }

    /**
     * The form cookie is reissued once it is a minute old
     * ({@code quarkus.http.auth.form.new-cookie-interval}): the reissued value
     * keeps the instant the session opened, or every session would stop being
     * recent a minute after its login (ADR 0097).
     */
    private void carryOpeningOver(RoutingContext contexte) {
        Cookie cookie = contexte.request().getCookie(nomCookieSession);
        if (cookie == null || openings.openedAt(cookie.getValue()).isEmpty()) {
            return;
        }
        contexte.addHeadersEndHandler(v -> {
            String renewed = newSessionCookie(contexte, cookie.getValue());
            if (renewed != null) {
                openings.renew(cookie.getValue(), renewed);
            }
        });
    }

    private String requestSessionCookie(RoutingContext contexte) {
        Cookie cookie = contexte.request().getCookie(nomCookieSession);
        return cookie == null ? null : cookie.getValue();
    }

    /**
     * The session cookie the response is about to set, {@code null} when it sets
     * none. Before the headers are written the cookie only lives in the jar the
     * request shares with the response (it is a {@code Set-Cookie} header later):
     * it is the one whose value is not the one the request came with.
     */
    private String newSessionCookie(RoutingContext contexte, String previous) {
        String value = requestSessionCookie(contexte);
        return value == null || value.isEmpty() || value.equals(previous) ? null : value;
    }

    /** Whether the response opens a session: a session cookie with a value. */
    private boolean sessionCookieSet(RoutingContext contexte) {
        return sessionCookieValue(contexte) != null;
    }

    /** The value of the session cookie the response sets, {@code null} when it sets none (a deletion is none). */
    private String sessionCookieValue(RoutingContext contexte) {
        HttpServerResponse reponse = contexte.response();
        for (String entete : reponse.headers().getAll(HttpHeaders.SET_COOKIE)) {
            if (entete.startsWith(nomCookieSession + "=") && !entete.startsWith(nomCookieSession + "=;")) {
                int fin = entete.indexOf(';');
                return entete.substring(nomCookieSession.length() + 1, fin < 0 ? entete.length() : fin);
            }
        }
        return null;
    }

    /**
     * Takes the pair (this address, {@code account}) a slot for one password
     * attempt, to be {@link #settlePasswordStep settled} once judged. Returns
     * {@code 0} when the slot is taken, else the seconds the address or the pair
     * is locked out for. Reserved rather than checked, so that a burst sent in
     * parallel from one address gets no more than the ceiling's worth of
     * guesses — nor feeds the account's own lock more than that
     * ({@code CompteAccesService}), which is what keeps one address from
     * locking an account.
     */
    long reservePasswordStep(RoutingContext contexte, String account) {
        String address = address(contexte);
        long locked = localAddressLockout(address);
        if (locked > 0) {
            return locked;
        }
        return pairFailures.reserve(pairKey(address, account), config.maxEchecs(), config.dureeBlocage());
    }

    private long localAddressLockout(String address) {
        return localAddressFailures.lockoutSeconds(
                address, config.maxEchecs() * LOCAL_ADDRESS_FACTOR, config.dureeBlocage());
    }

    private static String pairKey(String address, String account) {
        return address + "|" + (account == null ? "" : account.trim().toLowerCase(java.util.Locale.ROOT));
    }

    /** Seconds of lockout left, {@code 0} when the address may try its luck. */
    private long lockoutSeconds(String address) {
        return failures.lockoutSeconds(address, config.maxEchecs(), config.dureeBlocage());
    }

    /**
     * The address the lock counts against, which {@link ClientAddress} answers
     * for both this lock and the MCP rate limiter — reading
     * {@code X-Forwarded-For} from the right, and only when the peer is a
     * declared proxy. That method's javadoc carries the reasoning, including
     * why reading it from the left made this very lock useless.
     */
    private String address(RoutingContext contexte) {
        return ClientAddress.of(contexte, proxysFiables.get());
    }
}
