package dev.sylvain.planning.domain;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * A made-to-measure rule an organiser adds to their own data, next to the
 * catalogue's constraints — « Ajustement manuel » on screen: place or rule
 * out somebody, on a scope that may be one timeslot, one stand, or the whole
 * event. Set <b>before</b> the solve and honoured by every one, including a
 * cold start; when the solver cannot honour it, the plan comes back in breach
 * and names it.
 *
 * <p>Not to be confused with a {@link VerrouillagePlanning}, which is a
 * gesture on a plan <b>already solved</b>: a lock keeps what the last solve
 * produced on part of the planning, says nothing about what should be there,
 * and only holds for the persisted plan. To impose or forbid an assignment,
 * this is the type; to protect a validated part of a plan about to be
 * re-solved, a lock.</p>
 */
public class ContrainteAdHoc {

    private String id;
    private TypeContrainteAdHoc type;
    /**
     * The people the exception names — each one by its id alone: what is stored is the
     * membership, so every other key of these animateurs is {@code null} on the wire, and the
     * contract describes the list as references rather than as fiches.
     */
    @Schema(type = SchemaType.ARRAY, implementation = IdReference.class)
    private List<Animateur> animateursConcernes = new ArrayList<>();

    @Schema(nullable = true)
    private Creneau creneau;
    /** A stand named by its id alone, like the people above. */
    @Schema(implementation = IdReference.class, nullable = true)
    private Stand stand;

    @Schema(nullable = true)
    private String raison;

    /**
     * Who created the ajustement: the account of the request that wrote it
     * first ({@code admin}, {@code mcp}) or the server gesture that did
     * ({@code jour-j}, {@code collecte}) — a role, never a person. Set by the
     * server at creation and kept by every later write; {@code READ_ONLY}
     * because a client used to send its own (the constant {@code ui}), which
     * then overwrote the real author on each edit.
     */
    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    @Schema(nullable = true)
    private String creeParUtilisateurId;

    private Instant creeLe;

    /**
     * When this row was last written (issue #362), read from the referential
     * and echoed back by a form on save: a write carrying a value older than
     * the row's is refused, see {@code ConcurrentModificationGuard}. {@code null}
     * on an object that never went through the database, and on a write that
     * deliberately carries no precondition (import, MCP merge, a client that
     * chose to overwrite).
     */
    @Schema(nullable = true)
    private Instant modifieLe;

    /**
     * Read-only: a validated covoiturage demand points at this grouped
     * arrival, so it is changed or removed from the Covoiturage tab — which
     * tells the group — and refused anywhere else. Derived on read, never
     * written: whatever a caller sends here is ignored.
     */
    private boolean issueDeCovoiturage;

    public ContrainteAdHoc() {}

    public ContrainteAdHoc(String id, TypeContrainteAdHoc type) {
        this.id = id;
        this.type = type;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public Instant getModifieLe() {
        return modifieLe;
    }

    public void setModifieLe(Instant modifieLe) {
        this.modifieLe = modifieLe;
    }

    public boolean isIssueDeCovoiturage() {
        return issueDeCovoiturage;
    }

    public void setIssueDeCovoiturage(boolean issueDeCovoiturage) {
        this.issueDeCovoiturage = issueDeCovoiturage;
    }

    public TypeContrainteAdHoc getType() {
        return type;
    }

    public void setType(TypeContrainteAdHoc type) {
        this.type = type;
    }

    public List<Animateur> getAnimateursConcernes() {
        return animateursConcernes;
    }

    public void setAnimateursConcernes(List<Animateur> animateursConcernes) {
        this.animateursConcernes = animateursConcernes;
    }

    public Creneau getCreneau() {
        return creneau;
    }

    public void setCreneau(Creneau creneau) {
        this.creneau = creneau;
    }

    public Stand getStand() {
        return stand;
    }

    public void setStand(Stand stand) {
        this.stand = stand;
    }

    public String getRaison() {
        return raison;
    }

    public void setRaison(String raison) {
        this.raison = raison;
    }

    public String getCreeParUtilisateurId() {
        return creeParUtilisateurId;
    }

    public void setCreeParUtilisateurId(String creeParUtilisateurId) {
        this.creeParUtilisateurId = creeParUtilisateurId;
    }

    public Instant getCreeLe() {
        return creeLe;
    }

    public void setCreeLe(Instant creeLe) {
        this.creeLe = creeLe;
    }

    /**
     * How the contract describes a row another row names: its id, and nothing it can count on
     * besides. Never instantiated — the wire carries the domain object, emptied of all but that.
     */
    @Schema(requiredProperties = {"id"})
    public record IdReference(String id) {}
}
