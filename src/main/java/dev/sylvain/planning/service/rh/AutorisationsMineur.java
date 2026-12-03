package dev.sylvain.planning.service.rh;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * The authorisations an animateur under 16 on the first day of the event needs, and where each stands.
 * Only the state and its date are kept — the document itself never enters the application.
 *
 * <p>Exactly two are tracked (Code du travail L4153-3 and D4153-5): the authorisation of the labour
 * inspectorate, and the written agreement of the legal representative.</p>
 *
 * @param concerne whether the animateur is under 16 on the first day of the edition; always {@code false}
 *     while the edition has no timeslot
 * @param autorisations one entry per tracked type, in a fixed order, a type with no row at « à demander »
 */
@Schema(name = "AutorisationsMineur")
public record AutorisationsMineur(boolean concerne, List<Autorisation> autorisations) {

    /** What is asked of a minor: the inspectorate's decision, and the representative's agreement. */
    public enum Type {
        INSPECTION_TRAVAIL,
        REPRESENTANT_LEGAL
    }

    /**
     * Where one authorisation stands. {@code SANS_OBJET}: not due, e.g. a volunteer — the inspectorate's
     * authorisation is only owed for an employee, which the application does not know.
     */
    public enum Etat {
        A_DEMANDER,
        DEMANDEE,
        RECUE,
        SANS_OBJET;

        /** Still to obtain: nothing sent yet, or sent and not yet back. */
        public boolean isMissing() {
            return this == A_DEMANDER || this == DEMANDEE;
        }
    }

    /**
     * One authorisation.
     *
     * @param date when it was asked ({@code DEMANDEE}) or received ({@code RECUE}), {@code null} in the other states
     * @param modifieLe the stored stamp, {@code null} while the type is at its default « à demander »: sent back
     *     with a write, it is that write's precondition
     */
    @Schema(name = "Autorisation")
    public record Autorisation(
            Type type,
            Etat etat,
            @Schema(nullable = true) LocalDate date,
            @Schema(nullable = true) Instant modifieLe) {

        static Autorisation defaultOf(Type type) {
            return new Autorisation(type, Etat.A_DEMANDER, null, null);
        }
    }

    /** How many of the tracked authorisations are still to obtain. */
    public long missing() {
        return autorisations.stream().filter(a -> a.etat().isMissing()).count();
    }
}
