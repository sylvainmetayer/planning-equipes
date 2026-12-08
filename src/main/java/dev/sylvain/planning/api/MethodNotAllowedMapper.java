package dev.sylvain.planning.api;

import jakarta.inject.Inject;
import jakarta.ws.rs.NotAllowedException;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;
import java.util.SortedSet;

/**
 * A known path asked with a verb it does not serve answers 405 <b>with</b>
 * {@code Allow}, which RFC 9110 requires and the framework leaves out: a
 * client is told which verbs the path takes instead of guessing.
 */
@Provider
public class MethodNotAllowedMapper implements ExceptionMapper<NotAllowedException> {

    @Inject
    AllowedVerbs allowed;

    @Context
    UriInfo uriInfo;

    @Override
    public Response toResponse(NotAllowedException exception) {
        SortedSet<String> verbs = allowed.on(uriInfo.getPath());
        Response.ResponseBuilder response = Response.status(Response.Status.METHOD_NOT_ALLOWED);
        return verbs.isEmpty()
                ? response.build()
                : response.header(HttpHeaders.ALLOW, String.join(", ", verbs)).build();
    }
}
