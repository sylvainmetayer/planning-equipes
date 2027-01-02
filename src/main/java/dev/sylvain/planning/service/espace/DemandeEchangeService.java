package dev.sylvain.planning.service.espace;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.DemandeEchange;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.domain.StatutDemandeEchange;
import dev.sylvain.planning.domain.TypeVerrouillage;
import dev.sylvain.planning.domain.VerrouillagePlanning;
import dev.sylvain.planning.service.BoundStatement;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.EditionContext;
import dev.sylvain.planning.service.JdbcEditionScope;
import dev.sylvain.planning.service.RateLimitVerdict;
import dev.sylvain.planning.service.notification.Notification;
import dev.sylvain.planning.service.publication.PlanPublieService;
import dev.sylvain.planning.service.publication.PublicationDiffService;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import dev.sylvain.planning.service.solve.PlanningPersistenceService;
import dev.sylvain.planning.service.solve.PlanningService;
import dev.sylvain.planning.service.solve.PlanningWhatIf.EchangeSimulation;
import dev.sylvain.planning.service.solve.PlanningWhatIf.HardViolation;
import dev.sylvain.planning.service.solve.RefusedWhileSolving;
import dev.sylvain.planning.service.solve.SolverJobService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * The demande d'échange lifecycle (issue #165): submission with hard-constraint
 * prevalidation from the espace animateur, and the admin decisions — accept
 * (apply the swap exactly as simulated and pin it) or refuse (touch
 * nothing). Neither mails the demandeur: since issue #245 a decision is
 * announced by the publication that carries it, not the moment it is taken.
 *
 * <p>Carries its own {@code demande_echange} SQL, like
 * {@link PlanSnapshotService}: every statement is edition-scoped through
 * {@code scope.prepare}, same convention as the referential repositories.</p>
 */
@ApplicationScoped
public class DemandeEchangeService {

    private final DataSource dataSource;

    private final JdbcEditionScope scope;

    private final EditionContext editionContext;

    private final PlanningService planningService;

    private final PlanningPersistenceService persistenceService;

    private final ReferenceDataService referenceDataService;

    private final PlanPublieService planPublieService;

    private final DeclarationRateLimiter rateLimiter;

    /**
     * Notifications are fired as facts, not sent: their best-effort delivery
     * policy lives in {@code NotificationDispatcher}, so a broken SMTP server
     * can never roll back a demande that was really submitted.
     */
    private final ApplicationLinks links;

    private final Event<Notification> notifications;

    @Inject
    public DemandeEchangeService(
            DataSource dataSource,
            JdbcEditionScope scope,
            EditionContext editionContext,
            PlanningService planningService,
            PlanningPersistenceService persistenceService,
            ReferenceDataService referenceDataService,
            PlanPublieService planPublieService,
            DeclarationRateLimiter rateLimiter,
            ApplicationLinks links,
            Event<Notification> notifications) {
        this.dataSource = dataSource;
        this.scope = scope;
        this.editionContext = editionContext;
        this.planningService = planningService;
        this.persistenceService = persistenceService;
        this.referenceDataService = referenceDataService;
        this.planPublieService = planPublieService;
        this.rateLimiter = rateLimiter;
        this.links = links;
        this.notifications = notifications;
    }

    /**
     * One demande as typed in the espace animateur, before any validation.
     * {@code creneauCibleId}/{@code standCibleId} optional: set, they make the
     * exchange DIRECTED — the demandeur names the colleague's seat they want
     * in return ("I give you my Monday, I take your Tuesday").
     */
    public record NouvelleDemande(
            @Schema(nullable = true) Long creneauId,
            String standId,
            String cibleId,
            @Schema(nullable = true) String motif,
            @Schema(nullable = true) Long creneauCibleId,
            @Schema(nullable = true) String standCibleId) {}

    /**
     * The single wording of a closed-foire refusal, shared with
     * {@code FoireOpenFilter}: the reads guarded at the route and the writes
     * guarded here say the same thing to the animateur.
     */
    public static final String FOIRE_FERMEE =
            "La foire au planning est fermée : les demandes d'échange ne sont plus ouvertes";

    /** Demandes in one send: each one replays the analysis of the whole plan, twice. */
    static final int MAX_DEMANDES = 30;

    /** Same bound as the declaration's comment. */
    static final int MAX_MOTIF = DeclarationDisponibiliteService.MAX_COMMENTAIRE;

    /* ------------------------------ Animateur ------------------------------ */

    /**
     * Submits a batch of demandes for {@code demandeurId}. Each one is
     * prevalidated against the hard constraints (see
     * {@link PlanningService#simulateEchange}) but stored <b>whatever the
     * verdict</b> — the animateur is simply told which ones are infeasible in
     * the current planning. One notification per solicited colleague — a batch
     * spread over several of them asks each of them, not just the first.
     *
     * @throws IllegalArgumentException when a demande does not reference one of
     *                                  the demandeur's own seats or a known colleague
     * @throws DeclarationDisponibiliteService.TooManyRequests past the espace's ceiling of writes
     */
    public List<DemandeEchange> submit(String demandeurId, List<NouvelleDemande> nouvelles) {
        checkFoireOpen();
        if (nouvelles == null || nouvelles.isEmpty()) {
            return List.of();
        }
        // Before any other validation: a refused send costs, and tells, as much as an accepted one.
        RateLimitVerdict verdict = rateLimiter.submitSwaps(demandeurId);
        if (!verdict.autorise()) {
            throw new DeclarationDisponibiliteService.TooManyRequests(verdict.secondsBeforeNextTry());
        }
        if (nouvelles.size() > MAX_DEMANDES) {
            throw new BusinessError.Invalid(
                    "Trop de demandes en un seul envoi : " + MAX_DEMANDES + " au plus, envoyez les autres ensuite.");
        }
        PlanningEvenement publie = planPublieService.planPublie();
        PlanningEvenement planning = persistenceService.loadPersistedPlanning();
        List<DemandeEchange> demandes = nouvelles.stream()
                .map(nouvelle -> buildDemande(demandeurId, nouvelle, publie, planning))
                .toList();
        for (DemandeEchange demande : demandes) {
            inserer(demande);
        }
        // The colleague agrees first (see acceptByTarget); the admin is only
        // notified once that agreement lands — never having to ask both sides.
        // One mail per SOLICITED COLLEAGUE, not one per batch: a batch may
        // propose seats to several of them, and each has to be asked for their
        // own agreement. The count is theirs alone, so nobody is told about
        // demandes addressed to someone else.
        Map<String, List<DemandeEchange>> parCible = new LinkedHashMap<>();
        for (DemandeEchange demande : demandes) {
            parCible.computeIfAbsent(demande.getCibleId(), unused -> new ArrayList<>())
                    .add(demande);
        }
        Sieges sieges = new Sieges();
        for (Map.Entry<String, List<DemandeEchange>> sollicitation : parCible.entrySet()) {
            notifications.fire(new Notification.TargetSolicited(
                    sollicitation.getKey(),
                    emailOf(sollicitation.getKey()),
                    referenceDataService.findNomAffiche(demandeurId),
                    sollicitation.getValue().size(),
                    sollicitation.getValue().stream()
                            .map(demande -> new Notification.ProposedSwap(
                                    sieges.libelle(demande.getCreneauId(), demande.getStandId()),
                                    sieges.libelle(demande.getCreneauCibleId(), demande.getStandCibleId())))
                            .toList(),
                    espaceEchanges(sollicitation.getKey())));
        }
        return demandes;
    }

    private DemandeEchange buildDemande(
            String demandeurId, NouvelleDemande nouvelle, PlanningEvenement publie, PlanningEvenement planning) {
        if (nouvelle == null
                || nouvelle.creneauId() == null
                || nouvelle.standId() == null
                || nouvelle.standId().isBlank()) {
            throw new BusinessError.Invalid("Créneau ou stand manquant sur une demande");
        }
        if (nouvelle.cibleId() == null || nouvelle.cibleId().isBlank()) {
            throw new BusinessError.Invalid("Animateur avec qui échanger manquant sur une demande");
        }
        if (nouvelle.cibleId().equals(demandeurId)) {
            throw new BusinessError.Invalid("Impossible d'échanger un créneau avec soi-même");
        }
        if (nouvelle.creneauCibleId() != null
                && (nouvelle.standCibleId() == null || nouvelle.standCibleId().isBlank())) {
            throw new BusinessError.Invalid("Stand du créneau souhaité manquant sur une demande dirigée");
        }
        if (nouvelle.motif() != null && nouvelle.motif().length() > MAX_MOTIF) {
            throw new BusinessError.Invalid("Le motif dépasse " + MAX_MOTIF + " caractères");
        }
        // Judged on the working plan, but only for seats the espace shows: answering about another one would
        // tell who works where in a plan nobody has published yet (issue #245).
        requirePublishedSeat(publie, demandeurId, nouvelle.creneauId(), nouvelle.standId());
        if (nouvelle.creneauCibleId() != null) {
            requirePublishedSeat(publie, nouvelle.cibleId(), nouvelle.creneauCibleId(), nouvelle.standCibleId());
        }
        // Throws on an unknown seat/target — the UI only offers the animateur's
        // own seats (and the colleague's real ones for a directed exchange),
        // so this only rejects stale or hand-crafted payloads.
        EchangeSimulation simulation = simulate(
                planning,
                demandeurId,
                nouvelle.cibleId(),
                nouvelle.creneauId(),
                nouvelle.standId(),
                nouvelle.creneauCibleId(),
                nouvelle.standCibleId());

        DemandeEchange demande = new DemandeEchange();
        demande.setId(UUID.randomUUID().toString());
        demande.setDemandeurId(demandeurId);
        demande.setCibleId(nouvelle.cibleId());
        demande.setCreneauId(nouvelle.creneauId());
        demande.setStandId(nouvelle.standId());
        demande.setCreneauCibleId(nouvelle.creneauCibleId());
        demande.setStandCibleId(nouvelle.creneauCibleId() == null ? null : nouvelle.standCibleId());
        demande.setMotif(nouvelle.motif());
        demande.setStatut(StatutDemandeEchange.EN_ATTENTE_CIBLE);
        demande.setPrevalidationOk(!simulation.casseContrainteDure());
        demande.setContraintesViolees(simulation.nouvellesViolationsDures().stream()
                .map(HardViolation::description)
                .toList());
        demande.setCreeLe(Instant.now());
        return demande;
    }

    private static void requirePublishedSeat(
            PlanningEvenement publie, String animateurId, Long creneauId, String standId) {
        boolean published =
                publie.getPostes().stream().anyMatch(poste -> holds(poste, animateurId, creneauId, standId));
        if (!published) {
            throw new BusinessError.Invalid(
                    "Un des créneaux demandés n'est pas dans le planning communiqué : rechargez la page.");
        }
    }

    private static boolean holds(PosteAffectation poste, String animateurId, Long creneauId, String standId) {
        return poste.getAnimateur() != null
                && animateurId.equals(poste.getAnimateur().getId())
                && poste.getStand() != null
                && standId.equals(poste.getStand().getId())
                && poste.getCreneau() != null
                && creneauId.equals(poste.getCreneau().getId());
    }

    /** The demandeur withdraws one of their own, still-pending demandes. */
    public void cancel(String demandeurId, String demandeId) {
        checkFoireOpen();
        // Not scope.prepare: the SET clause claims placeholder 1, so the
        // edition_id predicate is bound explicitly.
        try (Connection connection = dataSource.getConnection();
                BoundStatement ps = BoundStatement.prepare(connection, """
                        UPDATE demande_echange
                        SET statut = 'ANNULEE', annule_le = ?
                        WHERE edition_id = ?
                        AND id = ?
                        AND demandeur_id = ?
                        AND statut IN ('PROPOSEE', 'EN_ATTENTE_CIBLE')""")) {
            ps.setObject(withOffset(Instant.now()));
            ps.setString(editionContext.editionIdCourant());
            ps.setString(demandeId);
            ps.setString(demandeurId);
            if (ps.executeUpdate() == 0) {
                throw new BusinessError.Invalid("Demande introuvable ou déjà décidée");
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to cancel demande " + demandeId, e);
        }
    }

    public List<DemandeEchange> listForRequester(String demandeurId) {
        return list(" AND demandeur_id = ?", demandeurId);
    }

    /** Demandes targeting {@code cibleId} — the "reçues" tab of their espace, every statut for context. */
    public List<DemandeEchange> listForTarget(String cibleId) {
        return list(" AND cible_id = ?", cibleId);
    }

    /**
     * The targeted colleague agrees: the demande enters the admin queue
     * (PROPOSEE) and the admin is notified — with the guarantee that both
     * sides are already OK with the swap.
     */
    public DemandeEchange acceptByTarget(String cibleId, String demandeId) {
        checkFoireOpen();
        DemandeEchange demande = decidedByTarget(cibleId, demandeId, StatutDemandeEchange.PROPOSEE);
        notifications.fire(new Notification.DemandesSoumises(
                referenceDataService.findNomAffiche(demande.getDemandeurId()), List.of(demande)));
        return demande;
    }

    /** The targeted colleague declines: terminal, the admin never has to arbitrate; the demandeur is told. */
    public DemandeEchange declineByTarget(String cibleId, String demandeId) {
        checkFoireOpen();
        DemandeEchange demande = decidedByTarget(cibleId, demandeId, StatutDemandeEchange.REFUSEE_CIBLE);
        notifications.fire(new Notification.DemandeDeclinee(
                demande.getDemandeurId(),
                emailOf(demande.getDemandeurId()),
                referenceDataService.findNomAffiche(cibleId),
                new Sieges().libelle(demande.getCreneauId(), demande.getStandId()),
                espaceEchanges(demande.getDemandeurId())));
        return demande;
    }

    private DemandeEchange decidedByTarget(String cibleId, String demandeId, StatutDemandeEchange statut) {
        Instant maintenant = Instant.now();
        // Not scope.prepare: the SET clause claims placeholder 1, so the
        // edition_id predicate is bound explicitly. The cible_id predicate is
        // the authorisation: nobody answers a demande that does not target them.
        try (Connection connection = dataSource.getConnection();
                BoundStatement ps = BoundStatement.prepare(connection, """
                        UPDATE demande_echange
                        SET statut = ?, cible_decide_le = ?
                        WHERE edition_id = ? AND id = ? AND cible_id = ? AND statut = 'EN_ATTENTE_CIBLE'""")) {
            ps.setString(statut.name());
            ps.setObject(withOffset(maintenant));
            ps.setString(editionContext.editionIdCourant());
            ps.setString(demandeId);
            ps.setString(cibleId);
            if (ps.executeUpdate() == 0) {
                throw new BusinessError.Invalid("Demande introuvable, déjà traitée, ou ne vous concernant pas");
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to answer demande " + demandeId, e);
        }
        return requiredDemande(demandeId);
    }

    private String emailOf(String animateurId) {
        return referenceDataService
                .findAnimateur(animateurId)
                .map(Animateur::getEmail)
                .orElse(null);
    }

    /* --------------------------- Foire open/close --------------------------- */

    /**
     * When the foire accepts demandes: the switch, and the optional dates that
     * bound it.
     *
     * <p>Same shape as the collection window of issue #291
     * ({@code parametres_collecte}), deliberately: two windows configured on
     * the same screen must not mean two different things. The switch is the
     * master — a dated window that is switched off collects nothing — and a
     * missing bound simply does not bound.</p>
     *
     * @param ouverte the admin switch; open by default, since the row only
     *                exists once somebody has decided something
     */
    public record FenetreFoire(boolean ouverte, LocalDate debut, LocalDate fin) {

        /** What an edition nobody configured looks like: open, unbounded. */
        public static FenetreFoire unbounded() {
            return new FenetreFoire(true, null, null);
        }

        /** True on {@code jour}: the switch is on and the day is inside the bounds. */
        public boolean openOn(LocalDate jour) {
            return ouverte && (debut == null || !jour.isBefore(debut)) && (fin == null || !jour.isAfter(fin));
        }

        /**
         * The day the foire opens, when it is shut only because it has not
         * started yet — {@code null} when it is open, or shut for good.
         *
         * <p>« Not yet open » and « closed » are the same boolean and say the
         * opposite to the person reading. An animateur told the foire is over,
         * two weeks before it starts, does not come back.</p>
         */
        public LocalDate ouvertureAVenir(LocalDate jour) {
            if (!ouverte || debut == null || !jour.isBefore(debut)) {
                return null;
            }
            return debut;
        }
    }

    /** The window as the admin configured it, open and unbounded while nobody has. */
    public FenetreFoire fenetre() {
        try (Connection connection = dataSource.getConnection();
                BoundStatement ps = scope.prepare(
                        connection,
                        "SELECT foire_ouverte, date_debut, date_fin FROM parametres_echange "
                                + "WHERE edition_id = ?");
                ResultSet rs = ps.executeQuery()) {
            if (!rs.next()) {
                return FenetreFoire.unbounded();
            }
            return new FenetreFoire(rs.getBoolean("foire_ouverte"), date(rs, "date_debut"), date(rs, "date_fin"));
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to read the foire state", e);
        }
    }

    private static LocalDate date(ResultSet rs, String colonne) throws SQLException {
        return rs.getObject(colonne, LocalDate.class);
    }

    /** A moment bound to a {@code timestamptz} column. */
    private static OffsetDateTime withOffset(Instant moment) {
        return moment == null ? null : moment.atOffset(ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet rs, String colonne) throws SQLException {
        OffsetDateTime valeur = rs.getObject(colonne, OffsetDateTime.class);
        return valeur == null ? null : valeur.toInstant();
    }

    /**
     * True when animateurs may submit and withdraw demandes <b>right now</b> —
     * switch on, and today inside the bounds. Open by default: the row only
     * exists once the admin has decided something.
     */
    public boolean isFoireOpen() {
        return fenetre().openOn(LocalDate.now(ZoneId.systemDefault()));
    }

    /**
     * Admin decision: opens or closes the foire for the current edition, with
     * the dates that bound it. The closure is enforced server-side
     * ({@link #submit}, {@link #cancel}), not merely hidden in the interface —
     * and so are the bounds: a date checked only at display time would not be
     * a bound at all.
     *
     * @throws BusinessError.Invalid when the end precedes the start. Checked
     *         <b>before</b> the write, so a refused configuration leaves the
     *         previous one standing rather than half of a new one
     */
    public void openFoire(FenetreFoire fenetre) {
        FenetreFoire demandee = fenetre == null ? FenetreFoire.unbounded() : fenetre;
        if (demandee.debut() != null && demandee.fin() != null && demandee.fin().isBefore(demandee.debut())) {
            throw new BusinessError.Invalid("La fin de la foire précède son début");
        }
        try (Connection connection = dataSource.getConnection();
                BoundStatement ps = scope.prepare(connection, """
                        INSERT INTO parametres_echange (edition_id, foire_ouverte, date_debut, date_fin)
                        VALUES (?, ?, ?, ?)
                        ON CONFLICT (edition_id)
                        DO UPDATE SET foire_ouverte = EXCLUDED.foire_ouverte,
                        date_debut = EXCLUDED.date_debut,
                        date_fin = EXCLUDED.date_fin""")) {
            ps.setBoolean(demandee.ouverte());
            ps.setObject(demandee.debut());
            ps.setObject(demandee.fin());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to store the foire state", e);
        }
    }

    private void checkFoireOpen() {
        if (!isFoireOpen()) {
            throw new BusinessError.Invalid(FOIRE_FERMEE);
        }
    }

    /* -------------------------------- Admin -------------------------------- */

    public List<DemandeEchange> list() {
        return list("", null);
    }

    /**
     * Re-simulates one pending demande against the <b>current</b> persisted
     * planning — the situation may have changed since submission, so the admin
     * screen always shows a fresh impact, never the stored one.
     */
    public EchangeSimulation impact(String demandeId) {
        DemandeEchange demande = requiredDemande(demandeId);
        PlanningEvenement planning = persistenceService.loadPersistedPlanning();
        return simulate(
                planning,
                demande.getDemandeurId(),
                demande.getCibleId(),
                demande.getCreneauId(),
                demande.getStandId(),
                demande.getCreneauCibleId(),
                demande.getStandCibleId());
    }

    /** Dispatches to the plain or the directed simulation, depending on the demande's shape. */
    private EchangeSimulation simulate(
            PlanningEvenement planning,
            String demandeurId,
            String cibleId,
            Long creneauId,
            String standId,
            Long creneauCibleId,
            String standCibleId) {
        if (creneauCibleId == null) {
            return planningService.simulateEchange(planning, demandeurId, cibleId, creneauId, standId);
        }
        return planningService.simulateDirectedEchange(
                planning, demandeurId, cibleId, creneauId, standId, creneauCibleId, standCibleId);
    }

    /**
     * Accepts a pending demande: applies the swap to the persisted planning
     * exactly as just re-simulated, pins both animateurs on the créneau with
     * {@link TypeVerrouillage#ANIMATEUR_CRENEAU} locks (a future regeneration
     * keeps the échange) and marks the demande. The solver is <b>not</b>
     * relaunched — regeneration stays an explicit admin action.
     *
     * <p>The demandeur is <b>not</b> mailed here (issue #245): the swap has
     * changed the working plan, not the published one, so their espace still
     * shows the previous planning. Announcing an échange nobody can see yet
     * would promise a planning that is not delivered — the next publication
     * says it, with the planning that carries it.</p>
     *
     * <p>Refused while a solve holds the edition, before anything is read or
     * written: the landing would erase the swap from the plan and leave the
     * demande ACCEPTEE with its locks pinning a seat nobody holds. See
     * {@link SolverJobService#refuseIfSolving}.</p>
     *
     * <p>One acceptance at a time: what is written depends on the plan just read, and two swaps read together
     * could each find the same colleague free and give them two seats at once.</p>
     */
    // shortcut: held in memory, so on the one instance the application is; a second instance needs a database lock.
    @RefusedWhileSolving
    public synchronized DemandeEchange accept(String demandeId, String commentaire) {
        DemandeEchange demande = requiredDemande(demandeId);
        requirePending(demande);
        PlanningEvenement planning = persistenceService.loadPersistedPlanning();
        EchangeSimulation simulation = simulate(
                planning,
                demande.getDemandeurId(),
                demande.getCibleId(),
                demande.getCreneauId(),
                demande.getStandId(),
                demande.getCreneauCibleId(),
                demande.getStandCibleId());
        // The decision first, in the same transaction as the seats: it claims the row, so a withdrawal or a
        // second acceptance landing meanwhile finds nothing left to decide, and leaves the plan untouched.
        scope.write("Failed to accept demande " + demandeId, connection -> {
            recordDecision(connection, demande, StatutDemandeEchange.ACCEPTEE, commentaire);
            if (demande.getCreneauCibleId() != null) {
                persistenceService.applyDirectedEchange(
                        connection,
                        demande.getCreneauId(),
                        demande.getStandId(),
                        demande.getDemandeurId(),
                        demande.getCibleId(),
                        demande.getCreneauCibleId(),
                        demande.getStandCibleId());
            } else {
                persistenceService.applyEchange(
                        connection,
                        demande.getCreneauId(),
                        demande.getStandId(),
                        demande.getDemandeurId(),
                        demande.getCibleId(),
                        simulation.standCibleId());
            }
            poserVerrouillages(connection, demande);
        });
        notifications.fire(new Notification.SwapArbitrated(true));
        return demande;
    }

    /**
     * Refuses a pending demande: the planning is untouched, and the demandeur
     * learns it at the next publication — see {@link #accept} for why the
     * announcement waits.
     */
    public DemandeEchange refuse(String demandeId, String commentaire) {
        DemandeEchange demande = requiredDemande(demandeId);
        requireRefusable(demande);
        scope.write(
                "Failed to refuse demande " + demandeId,
                connection -> recordDecision(connection, demande, StatutDemandeEchange.REFUSEE, commentaire));
        notifications.fire(new Notification.SwapArbitrated(false));
        return demande;
    }

    private static void requirePending(DemandeEchange demande) {
        if (demande.getStatut() == StatutDemandeEchange.EN_ATTENTE_CIBLE) {
            throw new BusinessError.Invalid(
                    "Le collègue concerné n'a pas encore donné son accord — l'acceptation attend le sien");
        }
        if (demande.getStatut() != StatutDemandeEchange.PROPOSEE) {
            throw new BusinessError.Invalid("La demande n'est plus en attente (statut " + demande.getStatut() + ")");
        }
    }

    /** A refusal may also kill a demande still waiting for the colleague — the admin always has the last word. */
    private static void requireRefusable(DemandeEchange demande) {
        if (demande.getStatut() != StatutDemandeEchange.PROPOSEE
                && demande.getStatut() != StatutDemandeEchange.EN_ATTENTE_CIBLE) {
            throw new BusinessError.Invalid("La demande n'est plus en attente (statut " + demande.getStatut() + ")");
        }
    }

    /**
     * One lock per animateur on the échanged créneau: what each of them holds
     * there after the swap is frozen, the rest of their planning stays free.
     * Written with the seats: a swap accepted without its locks is undone by the next solve.
     */
    private void poserVerrouillages(Connection connection, DemandeEchange demande) throws SQLException {
        // Directed exchange: each animateur is pinned on the créneau they now
        // hold a seat on (the target took the demandeur's créneau and vice
        // versa). Plain exchange: both end up on the demandeur's créneau.
        boolean dirige = demande.getCreneauCibleId() != null;
        record Verrou(String animateurId, Long creneauId) {}
        List<Verrou> verrous = dirige
                ? List.of(
                        new Verrou(demande.getCibleId(), demande.getCreneauId()),
                        new Verrou(demande.getDemandeurId(), demande.getCreneauCibleId()))
                : List.of(
                        new Verrou(demande.getDemandeurId(), demande.getCreneauId()),
                        new Verrou(demande.getCibleId(), demande.getCreneauId()));
        for (Verrou verrou : verrous) {
            VerrouillagePlanning verrouillage = new VerrouillagePlanning(null, TypeVerrouillage.ANIMATEUR_CRENEAU);
            verrouillage.setAnimateurId(verrou.animateurId());
            verrouillage.setCreneauId(verrou.creneauId());
            verrouillage.setRaison("Échange validé (demande " + demande.getId() + ")");
            referenceDataService.createVerrouillage(connection, verrouillage);
        }
    }

    private void recordDecision(
            Connection connection, DemandeEchange demande, StatutDemandeEchange statut, String commentaire)
            throws SQLException {
        Instant decideLe = Instant.now();
        // Not scope.prepare for the same reason as cancel: SET comes first.
        try (BoundStatement ps = BoundStatement.prepare(connection, """
                        UPDATE demande_echange
                        SET statut = ?, commentaire_admin = ?, decide_le = ?
                        WHERE edition_id = ? AND id = ? AND statut IN ('PROPOSEE', 'EN_ATTENTE_CIBLE')""")) {
            ps.setString(statut.name());
            ps.setString(commentaire == null || commentaire.isBlank() ? null : commentaire);
            ps.setObject(withOffset(decideLe));
            ps.setString(editionContext.editionIdCourant());
            ps.setString(demande.getId());
            if (ps.executeUpdate() == 0) {
                throw new BusinessError.Invalid("La demande n'est plus en attente");
            }
        }
        demande.setStatut(statut);
        demande.setCommentaireAdmin(commentaire == null || commentaire.isBlank() ? null : commentaire);
        demande.setDecideLe(decideLe);
    }

    /**
     * « mardi 11/08, 14h-15h, Stand jeux » — the day, the hours and the stand of a seat; {@code null} when it
     * names none. The timeslots and the stands are read once, when first asked, for as many seats as one
     * request labels.
     */
    private final class Sieges {
        private Map<Long, Creneau> creneaux;
        private final Map<String, String> stands = new java.util.HashMap<>();

        String libelle(Long creneauId, String standId) {
            if (creneauId == null) {
                return null;
            }
            if (creneaux == null) {
                creneaux = new java.util.HashMap<>();
                referenceDataService.listCreneaux().forEach(creneau -> creneaux.put(creneau.getId(), creneau));
            }
            Creneau creneau = creneaux.get(creneauId);
            if (creneau == null) {
                return null;
            }
            String stand = standId == null
                    ? null
                    : stands.computeIfAbsent(
                            standId,
                            id -> referenceDataService
                                    .findStand(id)
                                    .map(Stand::getNom)
                                    .orElse(id));
            return PublicationDiffService.libelleJour(creneau.getDate()) + ", "
                    + PublicationDiffService.libelleHeure(creneau.getHeureDebut()) + "-"
                    + PublicationDiffService.libelleHeure(creneau.getHeureFin())
                    + (stand == null ? "" : ", " + stand);
        }
    }

    /** The Échanges tab of somebody's espace, {@code null} without a public URL or a token. */
    private String espaceEchanges(String animateurId) {
        return referenceDataService
                .findAnimateur(animateurId)
                .flatMap(animateur -> links.espaceEchanges(animateur.getAccessToken()))
                .orElse(null);
    }

    /* ----------------------- Publication (issue #245) ---------------------- */

    /**
     * Decisions taken but not yet announced. Since #245 an admin's accept or
     * refuse no longer mails anybody on the spot: until the plan is published,
     * the espace still shows the previous one, and promising a change nobody
     * can see is worse than saying nothing. These are the demandes the next
     * publication has to speak about.
     */
    public List<DemandeEchange> decisionsNonCommuniquees() {
        // The statuts are named rather than inferred from « decide_le is set »:
        // that is what let an annulation through as a refusal (issue #540). The
        // column no longer carries one either, so this is a second lock on the
        // same door — and the day a fifth statut appears, it will have to say
        // here whether it is announced.
        return list(
                " AND decide_le IS NOT NULL AND communiquee_le IS NULL AND statut IN ('ACCEPTEE', 'REFUSEE')", null);
    }

    /**
     * Demandes still waiting — for the colleague's agreement or for the
     * organisation's arbitration. They never make anybody a recipient on their
     * own (nothing has been decided), but somebody already being written to
     * deserves to be told where their request stands.
     */
    public List<DemandeEchange> pendingDemandes() {
        return list(" AND statut IN ('EN_ATTENTE_CIBLE', 'PROPOSEE')", null);
    }

    /** Marks decisions as announced, once the publication mail carrying them has left. */
    public void markAsCommunicated(Collection<String> demandeIds, Instant communiqueeLe) {
        if (demandeIds.isEmpty()) {
            return;
        }
        // Not scope.prepare for the same reason as recordDecision: SET comes first.
        try (Connection connection = dataSource.getConnection();
                BoundStatement ps = BoundStatement.prepare(
                        connection, "UPDATE demande_echange SET communiquee_le = ? WHERE edition_id = ? AND id = ?")) {
            for (String demandeId : demandeIds) {
                ps.setObject(withOffset(communiqueeLe));
                ps.setString(editionContext.editionIdCourant());
                ps.setString(demandeId);
                ps.addBatch();
            }
            ps.executeBatch();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to mark demandes as communicated", e);
        }
    }

    /* --------------------------------- SQL --------------------------------- */

    private static final String COLONNES = "id, demandeur_id, cible_id, creneau_id, stand_id, "
            + "creneau_cible_id, stand_cible_id, "
            + "motif, statut, prevalidation_ok, contraintes_violees, commentaire_admin, cree_le, "
            + "cible_decide_le, decide_le";

    /**
     * Read, never inserted. {@code communiquee_le} is written by the
     * publication alone ({@link #markAsCommunicated}) and {@code annule_le} by
     * the demandeur's own withdrawal ({@link #cancel}); neither can be set at
     * insertion, and keeping them out of {@link #COLONNES} keeps the INSERT and
     * its bindings untouched.
     */
    private static final String COLONNES_LECTURE = COLONNES + ", communiquee_le, annule_le";

    private void inserer(DemandeEchange demande) {
        try (Connection connection = dataSource.getConnection();
                BoundStatement ps = scope.prepare(
                        connection,
                        "INSERT INTO demande_echange (edition_id, " + COLONNES + ") "
                                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
            ps.setString(demande.getId());
            ps.setString(demande.getDemandeurId());
            ps.setString(demande.getCibleId());
            ps.setLong(demande.getCreneauId());
            ps.setString(demande.getStandId());
            ps.setObject(demande.getCreneauCibleId());
            ps.setString(demande.getStandCibleId());
            ps.setString(demande.getMotif());
            ps.setString(demande.getStatut().name());
            ps.setObject(demande.getPrevalidationOk());
            ps.setString(
                    demande.getContraintesViolees().isEmpty()
                            ? null
                            : String.join("\n", demande.getContraintesViolees()));
            ps.setString(demande.getCommentaireAdmin());
            ps.setObject(withOffset(demande.getCreeLe()));
            ps.setObject(withOffset(demande.getCibleDecideLe()));
            ps.setObject(withOffset(demande.getDecideLe()));
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to store demande " + demande.getId(), e);
        }
    }

    private DemandeEchange requiredDemande(String demandeId) {
        List<DemandeEchange> demandes = list(" AND id = ?", demandeId);
        if (demandes.isEmpty()) {
            throw new BusinessError.NotFound("Demande inconnue : " + demandeId);
        }
        return demandes.get(0);
    }

    private List<DemandeEchange> list(String predicatSupplementaire, String parametre) {
        List<DemandeEchange> demandes = new ArrayList<>();
        // Only the column list and the extra predicate are concatenated, and both
        // are literals from this class's own call sites; the value that varies
        // travels as a bound parameter below.
        String sql = "SELECT " + COLONNES_LECTURE + " FROM demande_echange WHERE edition_id = ?"
                + predicatSupplementaire
                + " ORDER BY cree_le DESC, id";
        try (Connection connection = dataSource.getConnection();
                BoundStatement ps = scope.prepare(connection, sql)) {
            if (parametre != null) {
                ps.setString(parametre);
            }
            // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    demandes.add(read(rs));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to list demandes d'échange", e);
        }
        return demandes;
    }

    private static DemandeEchange read(ResultSet rs) throws SQLException {
        DemandeEchange demande = new DemandeEchange();
        demande.setId(rs.getString("id"));
        demande.setDemandeurId(rs.getString("demandeur_id"));
        demande.setCibleId(rs.getString("cible_id"));
        demande.setCreneauId(rs.getLong("creneau_id"));
        demande.setStandId(rs.getString("stand_id"));
        demande.setCreneauCibleId(rs.getObject("creneau_cible_id", Long.class));
        demande.setStandCibleId(rs.getString("stand_cible_id"));
        demande.setMotif(rs.getString("motif"));
        demande.setStatut(StatutDemandeEchange.valueOf(rs.getString("statut")));
        demande.setPrevalidationOk(rs.getObject("prevalidation_ok", Boolean.class));
        String violations = rs.getString("contraintes_violees");
        demande.setContraintesViolees(
                violations == null || violations.isBlank() ? List.of() : List.of(violations.split("\n")));
        demande.setCommentaireAdmin(rs.getString("commentaire_admin"));
        demande.setCreeLe(instant(rs, "cree_le"));
        demande.setCibleDecideLe(instant(rs, "cible_decide_le"));
        demande.setDecideLe(instant(rs, "decide_le"));
        demande.setAnnuleLe(instant(rs, "annule_le"));
        demande.setCommuniqueeLe(instant(rs, "communiquee_le"));
        return demande;
    }
}
