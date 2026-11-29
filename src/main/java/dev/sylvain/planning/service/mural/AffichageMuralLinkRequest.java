package dev.sylvain.planning.service.mural;

import java.util.List;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * What the admin asks for: a label, whether the screen shows full names, and
 * the locations it is restricted to (none for the whole edition).
 */
public record AffichageMuralLinkRequest(
        String libelle, @Schema(nullable = true) Boolean fullNames, List<String> emplacements) {}
