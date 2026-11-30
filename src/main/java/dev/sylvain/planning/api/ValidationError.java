package dev.sylvain.planning.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.eclipse.microprofile.openapi.annotations.extensions.Extension;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * The error body every refused request answers with: {@code {"message": "…"}},
 * a single sentence written for the person who made the request.
 *
 * <p>It used to be declared <i>inside</i> {@code ReferenceDataResource} and
 * reached as {@code ReferenceDataResource.ValidationError} from ten other
 * classes — including two security filters, which had to import a REST
 * resource just to format an error — and re-declared identically in two more.
 * One record, three declarations, nothing tying them together.</p>
 */
public record ValidationError(
        String message,
        // A stable code the screen translates, for the few refusals it words itself.
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(extensions = @Extension(name = "x-absent-when-null", value = "true", parseValue = true))
        String code) {

    public ValidationError(String message) {
        this(message, null);
    }
}
