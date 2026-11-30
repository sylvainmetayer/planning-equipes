package dev.sylvain.planning.api;

import io.quarkus.vertx.http.runtime.filters.Filters;
import io.vertx.core.http.HttpMethod;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/**
 * Lets only a person's gesture extend the form session: neither the read of
 * the remaining time nor any automatic read does.
 *
 * <p>The form mechanism of Quarkus reissues its cookie on any authenticated
 * request once the cookie is older than {@code new-cookie-interval}, and the
 * reissued value carries a new deadline: asking « how long is left? » every
 * minute would then keep an idle session alive forever, which is the very
 * idle timeout the warning exists to announce. On {@link #PATH} alone, the
 * reissued cookie is taken out of the response just before its headers leave:
 * the browser keeps the value it sent, and with it its deadline. Nothing else
 * is touched — the identity, the response body, any other cookie.</p>
 *
 * <p>The same goes for every <b>read</b> ({@code GET}/{@code HEAD} under
 * {@code /api}) that does not carry {@link #GESTURE_HEADER}: a screen left open
 * polls the calculation, the stream and the menu state, and each answer would
 * renew the cookie, so the idle delay would never run out. The browser sets the
 * header only on the short keep-alive it sends right after a real gesture
 * (a trusted click, key, touch or scroll — {@code core/session-activity.ts}); a
 * write ({@code POST}, {@code PUT}, …) is a gesture by nature and still renews.
 * The session opens by a {@code POST}, so a login is never touched.</p>
 */
@ApplicationScoped
public class SessionExpirationRoute {

    static final String PATH = "/api/auth/session/expiration";

    /** Set by the browser on the one read a person's gesture triggers. */
    public static final String GESTURE_HEADER = "X-User-Gesture";

    private final String sessionCookie;

    public SessionExpirationRoute(@ConfigProperty(name = "quarkus.http.auth.form.cookie-name") String sessionCookie) {
        this.sessionCookie = sessionCookie;
    }

    void register(@Observes Filters filters) {
        filters.register(this::apply, 100);
    }

    private void apply(RoutingContext context) {
        if (PATH.equals(context.normalizedPath()) || isAutomaticRead(context)) {
            // Without invalidation: no expiring Set-Cookie either, the browser's value stands.
            context.addHeadersEndHandler(v -> context.response().removeCookies(sessionCookie, false));
        }
        context.next();
    }

    private static boolean isAutomaticRead(RoutingContext context) {
        HttpMethod method = context.request().method();
        return (method == HttpMethod.GET || method == HttpMethod.HEAD)
                && context.normalizedPath().startsWith("/api/")
                && context.request().getHeader(GESTURE_HEADER) == null;
    }
}
