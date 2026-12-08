package dev.sylvain.planning.api;

import jakarta.inject.Inject;
import jakarta.ws.rs.HttpMethod;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.container.ContainerResponseFilter;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.ext.Provider;
import java.util.SortedSet;

/**
 * An {@code OPTIONS} names the verbs of the path it was asked on. The
 * framework answers with those of the whole resource class, so a collection
 * advertised the {@code DELETE} of its items.
 */
@Provider
public class OptionsAllowFilter implements ContainerResponseFilter {

    private final AllowedVerbs allowed;

    @Inject
    OptionsAllowFilter(AllowedVerbs allowed) {
        this.allowed = allowed;
    }

    @Override
    public void filter(ContainerRequestContext request, ContainerResponseContext response) {
        if (!HttpMethod.OPTIONS.equals(request.getMethod())
                || !response.getHeaders().containsKey(HttpHeaders.ALLOW)) {
            return;
        }
        SortedSet<String> verbs = allowed.on(request.getUriInfo().getPath());
        if (verbs.isEmpty()) {
            return;
        }
        if (verbs.contains(HttpMethod.GET)) {
            verbs.add(HttpMethod.HEAD);
        }
        verbs.add(HttpMethod.OPTIONS);
        response.getHeaders().putSingle(HttpHeaders.ALLOW, String.join(", ", verbs));
    }
}
