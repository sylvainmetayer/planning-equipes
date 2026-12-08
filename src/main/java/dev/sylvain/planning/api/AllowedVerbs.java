package dev.sylvain.planning.api;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Any;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.inject.Inject;
import jakarta.ws.rs.HttpMethod;
import jakarta.ws.rs.Path;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The verbs each path of the application serves, read once from its resource classes. */
@ApplicationScoped
public class AllowedVerbs {

    // shortcut: an expression holding braces ({id: \\d{4}}) is not read, no route has one; widen when one does
    private static final Pattern PARAMETER = Pattern.compile("\\{\\s*\\w+\\s*(?::\\s*([^{}]+))?}");

    private final BeanManager beans;

    private List<Map.Entry<Pattern, String>> routes;

    @Inject
    AllowedVerbs(BeanManager beans) {
        this.beans = beans;
    }

    /** The verbs served on this path, sorted; empty for a path no route knows. */
    public SortedSet<String> on(String requestPath) {
        String path = normalise(requestPath);
        TreeSet<String> verbs = new TreeSet<>();
        for (Map.Entry<Pattern, String> route : routes()) {
            if (route.getKey().matcher(path).matches()) {
                verbs.add(route.getValue());
            }
        }
        return verbs;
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
