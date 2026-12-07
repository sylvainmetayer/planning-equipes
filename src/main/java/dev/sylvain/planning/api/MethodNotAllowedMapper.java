package dev.sylvain.planning.api;

import jakarta.enterprise.inject.Any;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.inject.Inject;
import jakarta.ws.rs.HttpMethod;
import jakarta.ws.rs.NotAllowedException;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A known path asked with a verb it does not serve answers 405 <b>with</b>
 * {@code Allow}, which RFC 9110 requires and the framework leaves out: a
 * client is told which verbs the path takes instead of guessing.
 */
@Provider
public class MethodNotAllowedMapper implements ExceptionMapper<NotAllowedException> {

    private static final Pattern PARAMETER = Pattern.compile("\\{\\s*\\w+\\s*(?::\\s*((?:[^{}]|\\{[^{}]*})+))?}");

    @Inject
    BeanManager beans;

    @Context
    UriInfo uriInfo;

    private List<Map.Entry<Pattern, String>> routes;

    @Override
    public Response toResponse(NotAllowedException exception) {
        String path = normalise(uriInfo.getPath());
        TreeSet<String> verbs = new TreeSet<>();
        for (Map.Entry<Pattern, String> route : routes()) {
            if (route.getKey().matcher(path).matches()) {
                verbs.add(route.getValue());
            }
        }
        Response.ResponseBuilder response = Response.status(Response.Status.METHOD_NOT_ALLOWED);
        return verbs.isEmpty()
                ? response.build()
                : response.header(HttpHeaders.ALLOW, String.join(", ", verbs)).build();
    }

    /** Every route of the application, read once from its resource classes. */
    private synchronized List<Map.Entry<Pattern, String>> routes() {
        if (routes == null) {
            List<Map.Entry<Pattern, String>> known = new ArrayList<>();
            for (Bean<?> bean : beans.getBeans(Object.class, Any.Literal.INSTANCE)) {
                Path root = bean.getBeanClass().getAnnotation(Path.class);
                if (root != null) {
                    for (Method method : bean.getBeanClass().getMethods()) {
                        addRoutes(known, root, method);
                    }
                }
            }
            routes = known;
        }
        return routes;
    }

    private static void addRoutes(List<Map.Entry<Pattern, String>> known, Path root, Method method) {
        Path sub = method.getAnnotation(Path.class);
        Pattern pattern = pattern(root.value() + "/" + (sub == null ? "" : sub.value()));
        for (Annotation annotation : method.getAnnotations()) {
            HttpMethod verb = annotation.annotationType().getAnnotation(HttpMethod.class);
            if (verb != null) {
                known.add(Map.entry(pattern, verb.value()));
            }
        }
    }

    /** A JAX-RS template as a regex: {@code {id}} is one segment, {@code {id: …}} its own expression. */
    static Pattern pattern(String template) {
        String path = normalise(template);
        StringBuilder regex = new StringBuilder();
        Matcher parameter = PARAMETER.matcher(path);
        int from = 0;
        while (parameter.find()) {
            regex.append(Pattern.quote(path.substring(from, parameter.start())))
                    .append('(')
                    .append(
                            parameter.group(1) == null
                                    ? "[^/]+"
                                    : parameter.group(1).strip())
                    .append(')');
            from = parameter.end();
        }
        return Pattern.compile(regex.append(Pattern.quote(path.substring(from))).toString());
    }

    private static String normalise(String path) {
        return ("/" + path).replaceAll("/+", "/").replaceAll("/$", "");
    }
}
