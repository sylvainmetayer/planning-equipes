package dev.sylvain.planning.service.responsable;

import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * Who to call or write to about the active edition, as the organisation set it
 * in Paramètres › Édition: the organisation's own contact, the one the animateurs'
 * espace shows — never a person of the plan.
 *
 * @param telephone the number as the organisation writes it, {@code null} when none
 * @param email     the address, {@code null} when none
 */
public record ContactResponsable(
        @Schema(nullable = true) String telephone,
        @Schema(nullable = true) String email) {}
