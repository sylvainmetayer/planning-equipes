package dev.sylvain.planning.api;

import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.container.ContainerResponseFilter;
import jakarta.ws.rs.ext.Provider;
import java.util.regex.Pattern;

/**
 * What a responsable de stand reads (shifts, perhaps names, the printable sheet) is never
 * kept by a browser or a proxy: the rights and the setting behind it change, and a shared
 * workstation must not hand the next person the last one's screen. The same goes for the
 * emergency contacts of an animateur, whichever door reads them.
 */
@Provider
public class ResponsableNoStoreFilter implements ContainerResponseFilter {

    private static final Pattern EMERGENCY_CONTACTS =
            Pattern.compile("animateurs/[^/]+/contacts|rh/editions/[^/]+/contacts(/[^/]+)?");

    @Override
    public void filter(ContainerRequestContext request, ContainerResponseContext response) {
        String path = request.getUriInfo().getPath().replaceFirst("^/", "");
        if (path.startsWith("responsable/") || EMERGENCY_CONTACTS.matcher(path).matches()) {
            response.getHeaders().putSingle("Cache-Control", "no-store");
        }
    }
}
