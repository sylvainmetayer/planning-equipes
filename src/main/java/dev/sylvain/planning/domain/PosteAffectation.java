package dev.sylvain.planning.domain;

import ai.timefold.solver.core.api.domain.common.PlanningId;
import ai.timefold.solver.core.api.domain.entity.PlanningEntity;
import ai.timefold.solver.core.api.domain.entity.PlanningPin;
import ai.timefold.solver.core.api.domain.variable.PlanningVariable;
import com.fasterxml.jackson.annotation.JsonIgnore;
import dev.sylvain.planning.solver.PosteAffectationDifficultyComparatorFactory;
import java.time.LocalTime;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

@PlanningEntity(comparatorFactoryClass = PosteAffectationDifficultyComparatorFactory.class)
public class PosteAffectation {

    @PlanningId
    private String id;

    @Schema(nullable = true)
    private Stand stand;

    @Schema(nullable = true)
    private Creneau creneau;
    /**
     * Narrower time window this poste actually covers within {@link #creneau},
     * when the stand is only partially closed on that créneau (see
     * {@code Creneau#segmentsOuvertsMinutes}). {@code null} — the overwhelming
     * common case — means the poste covers the créneau's full window; the
     * override can never be persisted as its own créneau row because
     * {@code poste_affectation.creneau_id} is a foreign key to a real,
     * pre-existing créneau, so it lives here instead.
     */
    @Schema(nullable = true)
    private LocalTime heureDebutEffective;

    @Schema(nullable = true)
    private LocalTime heureFinEffective;

    /**
     * The seat this one is the remainder of, when a seat was split at « now »
     * on the day (ADR 0066, amending 0044): the original seat is cut short at
     * that minute and keeps who held it, this one covers the rest of the
     * timeslot. {@code null} — the overwhelming common case — for a seat the
     * referential generated. Read by the rebuild of a problem, which replays
     * the split rather than folding the remainder back onto its origin, and by
     * the staffing counts, which must not count one place twice because two
     * people held it one after the other.
     */
    @Schema(nullable = true)
    private String suiteDe;

    /**
     * A seat may stay empty during the search (and in an infeasible plan);
     * {@code posteDoitEtrePourvu} is what makes filling it a hard requirement.
     */
    @PlanningVariable(valueRangeProviderRefs = "animateurRange", allowsUnassigned = true)
    @Schema(nullable = true)
    private Animateur animateur;

    /**
     * Seat frozen: no move (construction heuristic or local search) may change
     * its {@link #animateur}. Set at problem-building time, never by the
     * solver, by two things — the persisted
     * {@link dev.sylvain.planning.domain.VerrouillagePlanning} rows, which
     * never pin an empty seat (pinning a hole would make it permanently
     * unfillable), and the past (ADR 0044, {@link #passe}), which pins a seat
     * of a timeslot already started <em>empty or not</em>: nobody can staff
     * yesterday, so a past hole is a fact, not a seat to fill.
     *
     * <p>A pinned seat is still scored normally: a lock can therefore leave a
     * visible violation in the plan, deliberately, rather than silently
     * disabling the rules around it. A past seat is the exception, counted
     * and never reproached — that is what the second flag is for.</p>
     */
    @PlanningPin
    private boolean verrouille;

    /**
     * Seat of a timeslot already started when the problem was built — « le
     * passé est figé » (ADR 0044). A plain fact, never a planning variable:
     * set by {@code FrozenPast} at problem-building time from the server's
     * clock, never by the solver, and never read from a caller's JSON — what
     * the server's clock says is not the client's to decide, hence the
     * {@link JsonIgnore}.
     *
     * <p>A past seat is <b>also</b> pinned ({@link #verrouille}), so no move
     * touches it; {@link #verrouille} stays what the locks and the
     * incremental freeze set. This flag is the other half: the constraint
     * streams read it to <em>count</em> a past seat — what somebody worked
     * yesterday conditions what they may do tomorrow — without ever
     * <em>reproaching</em> it: a violation involving only past seats is
     * history, not something a solve can fix.</p>
     */
    private boolean passe;

    public PosteAffectation() {}

    public PosteAffectation(String id, Stand stand, Creneau creneau) {
        this.id = id;
        this.stand = stand;
        this.creneau = creneau;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public Stand getStand() {
        return stand;
    }

    public void setStand(Stand stand) {
        this.stand = stand;
    }

    public Creneau getCreneau() {
        return creneau;
    }

    public void setCreneau(Creneau creneau) {
        this.creneau = creneau;
    }

    public Animateur getAnimateur() {
        return animateur;
    }

    public void setAnimateur(Animateur animateur) {
        this.animateur = animateur;
    }

    public boolean isVerrouille() {
        return verrouille;
    }

    public void setVerrouille(boolean verrouille) {
        this.verrouille = verrouille;
    }

    /** Whether this seat's timeslot had already started when the problem was built. */
    @JsonIgnore
    public boolean isPasse() {
        return passe;
    }

    @JsonIgnore
    public void setPasse(boolean passe) {
        this.passe = passe;
    }

    public String getSuiteDe() {
        return suiteDe;
    }

    public void setSuiteDe(String suiteDe) {
        this.suiteDe = suiteDe;
    }

    public LocalTime getHeureDebutEffective() {
        return heureDebutEffective;
    }

    public void setHeureDebutEffective(LocalTime heureDebutEffective) {
        this.heureDebutEffective = heureDebutEffective;
    }

    public LocalTime getHeureFinEffective() {
        return heureFinEffective;
    }

    public void setHeureFinEffective(LocalTime heureFinEffective) {
        this.heureFinEffective = heureFinEffective;
    }

    /** Start time this poste actually covers: the override if set, else the créneau's own start. */
    public LocalTime heureDebutEffectif() {
        if (heureDebutEffective != null) {
            return heureDebutEffective;
        }
        return creneau != null ? creneau.getHeureDebut() : null;
    }

    /** End time this poste actually covers: the override if set, else the créneau's own end. */
    public LocalTime heureFinEffectif() {
        if (heureFinEffective != null) {
            return heureFinEffective;
        }
        return creneau != null ? creneau.getHeureFin() : null;
    }

    /**
     * Whether this seat and {@code other}, two seats of one timeslot, are held
     * at a common moment: their effective windows overlap. Two seats the
     * referential generated always do; the origin of a seat split on the day
     * (ADR 0066) ends where its remainder starts, and is over for every seat
     * that starts there. Read from the timeslot's start, so a window past
     * midnight of an overnight timeslot compares right. A seat missing its
     * timeslot or its hours overlaps everything — the reading before splits
     * existed.
     */
    public boolean overlaps(PosteAffectation other) {
        if (creneau == null || creneau.getHeureDebut() == null || other.creneau == null) {
            return true;
        }
        LocalTime origin = creneau.getHeureDebut();
        if (heureDebutEffectif() == null || other.heureDebutEffectif() == null) {
            return true;
        }
        int start = MinutesOfDay.minutesAfter(origin, heureDebutEffectif());
        int otherStart = MinutesOfDay.minutesAfter(origin, other.heureDebutEffectif());
        return start < otherStart + other.getDureeEffectiveMinutes() && otherStart < start + getDureeEffectiveMinutes();
    }

    /**
     * Duration in minutes this poste actually covers, handling a window
     * crossing midnight the same way {@code Creneau#getDureeMinutes()} does.
     * Equals {@code creneau.getDureeMinutes()} unless an override narrows it.
     */
    public int getDureeEffectiveMinutes() {
        LocalTime debut = heureDebutEffectif();
        LocalTime fin = heureFinEffectif();
        if (debut == null || fin == null) {
            return 0;
        }
        int debutSecondes = debut.toSecondOfDay();
        int finSecondes = fin.toSecondOfDay();
        int secondes =
                finSecondes > debutSecondes ? finSecondes - debutSecondes : (24 * 3600 - debutSecondes) + finSecondes;
        return secondes / 60;
    }
}
