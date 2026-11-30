package dev.sylvain.planning.api;

import io.quarkus.vertx.http.runtime.filters.Filters;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/**
 * Keeps the read of the session's remaining time from extending it.
 *
 * <p>The form mechanism of Quarkus reissues its cookie on any authenticated
 * request once the cookie is older than {@code new-cookie-interval}, and the
 * reissued value carries a new deadline: asking « how long is left? » every
 * minute would then keep an idle session alive forever, which is the very
 * idle timeout the warning exists to announce. On {@link #PATH} alone, the
 * reissued cookie is taken out of the response just before its headers leave:
 * the browser keeps the value it sent, and with it its deadline. Nothing else
 * is touched — the identity, the response body, any other cookie.</p>
 */
@ApplicationScoped
public class SessionExpirationRoute {

    static final String PATH = "/api/auth/session/expiration";

    private final String sessionCookie;

    public SessionExpirationRoute(@ConfigProperty(name = "quarkus.http.auth.form.cookie-name") String sessionCookie) {
        this.sessionCookie = sessionCookie;
    }

    void register(@Observes Filters filters) {
        filters.register(this::apply, 100);
    }

    private void apply(RoutingContext context) {
        if (PATH.equals(context.normalizedPath())) {
            // Without invalidation: no expiring Set-Cookie either, the browser's value stands.
            context.addHeadersEndHandler(v -> context.response().removeCookies(sessionCookie, false));
        }
        context.next();
    }
}
