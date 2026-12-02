package dev.sylvain.planning.service.solve;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.JdbcEditionScope;
import dev.sylvain.planning.service.analyse.PlanningKpiService;
import dev.sylvain.planning.service.analyse.RealisedVsPlannedService;
import dev.sylvain.planning.service.consigne.ConsigneRepository;
import dev.sylvain.planning.service.validation.ValidationJourneeService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.sql.DataSource;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * Plan snapshots (issue #138): captures the persisted plan so a later solve
 * cannot destroy it, and puts it back on demand.
 *
 * <p>A snapshot stores the plan <b>denormalised</b> in a JSONB column, never a
 * copy of {@code poste_affectation} rows: those rows are foreign-keyed to
 * {@code creneau} with {@code ON DELETE CASCADE}, so a row copy would die with
 * the créneaux of the abandoned group — exactly the case snapshots exist
 * for.</p>
 *
 * <p>Restoring is therefore a re-resolution against today's referential, and it
 * can legitimately fail: {@link #restaurer} reports the ids that no longer
 * exist rather than silently dropping the seats naming them.</p>
 */
@ApplicationScoped
public class PlanSnapshotService {

    /**
     * How many <b>automatique</b> snapshots (the one taken before each solve) are
     * kept per edition. Hand-made ones are never purged: the user asked for
     * them. Five covers an afternoon of trial and error without letting the
     * JSONB column grow without bound — a 3 500-seat plan is roughly 1 MB.
     */
    private final int automatiquesConservees;

    /** Label of an automatique snapshot, in the server's zone — it names a moment for a human. */
    private static final DateTimeFormatter LIBELLE_AUTO_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final DataSource dataSource;

    private final JdbcEditionScope scope;

    private final ConstraintAnalysisStore analysisStore;

    private final PlanningKpiService kpiService;

    private final ConsigneRepository consigneRepository;

    /** Which publications are the reference of an elapsed day — the ones {@link #delete} keeps. */
    private final RealisedVsPlannedService realisedService;

    /**
     * The CDI-managed mapper, not a bare {@code new ObjectMapper()}: it carries
     * the modules Quarkus registers (JSR-310 in particular), so a field of a
     * persisted record may be a {@code LocalDate}/{@code Instant} instead of
     * having to be flattened to a {@code String} to keep a bare mapper happy.
     */
    private final ObjectMapper objectMapper;

    /** The readings a restore makes stale, as a solve's landing does. */
    private final ValidationJourneeService validations;

    @Inject
    public PlanSnapshotService(
            @ConfigProperty(name = "planning.snapshots.automatiques-conservees", defaultValue = "5")
                    int automatiquesConservees,
            DataSource dataSource,
            JdbcEditionScope scope,
            ConstraintAnalysisStore analysisStore,
            PlanningKpiService kpiService,
            ConsigneRepository consigneRepository,
            RealisedVsPlannedService realisedService,
            ObjectMapper objectMapper,
            ValidationJourneeService validations,
            @ConfigProperty(name = "planning.notifications.zone") String zone) {
        this.zone = ZoneId.of(zone);
        this.validations = validations;
        this.automatiquesConservees = automatiquesConservees;
        this.dataSource = dataSource;
        this.scope = scope;
        this.analysisStore = analysisStore;
        this.kpiService = kpiService;
        this.consigneRepository = consigneRepository;
        this.realisedService = realisedService;
        this.objectMapper = objectMapper;
    }

    /** Paris time: the services of the tests that do not care for the instance's zone. */
    public PlanSnapshotService(
            int automatiquesConservees,
            DataSource dataSource,
            JdbcEditionScope scope,
            ConstraintAnalysisStore analysisStore,
            PlanningKpiService kpiService,
            ConsigneRepository consigneRepository,
            RealisedVsPlannedService realisedService,
            ObjectMapper objectMapper,
            ValidationJourneeService validations) {
        this(
                automatiquesConservees,
                dataSource,
                scope,
                analysisStore,
                kpiService,
                consigneRepository,
                realisedService,
                objectMapper,
                validations,
                "Europe/Paris");
    }

    /** The instance's zone, the one every printed time is read in. */
    private final ZoneId zone;

    /**
     * One seat of a snapshotted plan, carrying everything needed to put it back
     * — and, since issue #576, everything needed to <b>describe</b> it once the
     * référentiel no longer can.
     *
     * <p>{@code date}, {@code heureDebut} and {@code heureFin} denormalise the
     * créneau's own day and window at capture time. They are what lets the
     * published plan keep saying « mardi 14h-18h, Cirque » after the créneau
     * has been deleted, so the next publication can announce a retrait instead
     * of dropping the seat on both sides of the comparison and warning nobody.
     * They are {@code null} on a snapshot captured before they were stored: the
     * seat then resolves exactly as it used to, against today's référentiel.</p>
     *
     * <p>{@code heureDebutEffective}/{@code heureFinEffective} keep their own
     * meaning — the <b>override</b> narrowing that window for this seat alone
     * (issue #60), {@code null} when the seat runs the whole créneau.</p>
     *
     * <p>{@code suiteDe} names the seat this one is the remainder of, when it
     * was split on the day (ADR 0066) — {@code null} otherwise, and on every
     * snapshot captured before splits existed.</p>
     */
    public record AffectationSnapshot(
            String posteId,
            String standId,
            @Schema(nullable = true) String creneauId,
            String date,
            String heureDebut,
            String heureFin,
            @Schema(nullable = true) String animateurId,
            @Schema(nullable = true) String heureDebutEffective,
            @Schema(nullable = true) String heureFinEffective,
            @Schema(nullable = true) String suiteDe) {

        /** A seat no split names. */
        public AffectationSnapshot(
                String posteId,
                String standId,
                String creneauId,
                String date,
                String heureDebut,
                String heureFin,
                String animateurId,
                String heureDebutEffective,
                String heureFinEffective) {
            this(
                    posteId,
                    standId,
                    creneauId,
                    date,
                    heureDebut,
                    heureFin,
                    animateurId,
                    heureDebutEffective,
                    heureFinEffective,
                    null);
        }
    }

    /**
     * A snapshot without its content: what the management screen lists.
     *
     * @param editionId  edition the snapshot was captured in — carried because
     *                   the A/B comparator (issue #70) reads across editions,
     *                   the edition being the variant carrier since #172
     * @param editionNom display name of that edition, {@code null} once the
     *                   edition itself is gone (the row cascades with it, so
     *                   this only happens mid-deletion)
     * @param kpi        the plan's KPI at capture time (issue #70),
     *                   {@code null} on snapshots captured before they were
     *                   stored — the comparator then recomputes what it can
     * @param publieLe   moment this snapshot was communicated to the animateurs
     *                   (issue #245), {@code null} on a working snapshot —
     *                   which every snapshot is until someone publishes one
     * @param referenceModifieLe last mutation of <b>that snapshot's</b> edition
     *                   referential ({@code edition.reference_modifie_le},
     *                   issue #170), {@code null} when none is known. Read per
     *                   snapshot rather than for the current edition: the
     *                   comparator lists snapshots across editions
     * @param perime     true when the referential moved after the capture, so
     *                   the plan no longer describes today's data. Derived
     *                   here rather than in each caller — the screen, the MCP
     *                   view and the restore guard must not disagree on what
     *                   "périmé" means
     */
    public record SnapshotMeta(
            long id,
            String libelle,
            Origine origine,
            @Schema(nullable = true) String score,
            int nombreAffectations,
            Instant creeLe,
            String editionId,
            @Schema(nullable = true) String editionNom,
            @Schema(nullable = true) PlanningKpiService.PlanningKpi kpi,
            @Schema(nullable = true) Instant publieLe,
            @Schema(nullable = true) Instant referenceModifieLe,
            boolean perime,
            @Schema(nullable = true) List<ConsigneSnapshot> consignes) {

        /**
         * A snapshot is stale as soon as the referential was written after it
         * was taken. Both dates missing means nothing can be said, and nothing
         * is: an unknown freshness is announced as fresh nowhere.
         */
        static boolean perime(Instant creeLe, Instant referenceModifieLe) {
            return creeLe != null && referenceModifieLe != null && referenceModifieLe.isAfter(creeLe);
        }
    }

    /**
     * Where a version comes from: asked by a person, taken before a solve, or
     * the plan the animateurs were sent. The one column that tells the three
     * apart (ADR 0108).
     */
    public enum Origine {
        MANUELLE,
        AVANT_CALCUL,
        PUBLIEE
    }

    /**
     * One consigne governing the edition when the snapshot was captured
     * (issue #4): the band and its motif, so the plan says why a day had
     * not its usual hours long after the consigne was lifted.
     */
    public record ConsigneSnapshot(
            LocalDate date,
            LocalTime fermetureDebut,
            @Schema(nullable = true) LocalTime fermetureFin,
            String motif) {}

    /** A snapshot with its content. */
    public record SnapshotDetail(SnapshotMeta meta, List<AffectationSnapshot> affectations) {}

    /**
     * Outcome of a restore attempt. {@code restaure} false means nothing was
     * written: the plan on screen is still the one that was there.
     *
     * @param referencesManquantes ids the snapshot names and the referential no
     *                             longer holds, prefixed by their kind
     *                             ({@code stand:…}, {@code creneau:…},
     *                             {@code animateur:…})
     * @param perime               true when the refusal is the staleness guard
     *                             of issue #170 — unlike the missing
     *                             references, this one is overridable: the plan
     *                             is restorable, it just no longer describes
     *                             today's referential
     * @param creeLe               capture time of the refused snapshot,
     *                             {@code null} outside a staleness refusal
     * @param referenceModifieLe   mutation that made it stale, {@code null}
     *                             outside a staleness refusal — the two dates
     *                             together are what lets the caller word
     *                             "modifié après la capture" rather than a
     *                             bare refusal
     */
    public record RestaurationResult(
            boolean restaure,
            int affectations,
            List<String> referencesManquantes,
            boolean perime,
            Instant creeLe,
            Instant referenceModifieLe) {

        static RestaurationResult ok(int affectations) {
            return new RestaurationResult(true, affectations, List.of(), false, null, null);
        }

        static RestaurationResult referencesPerdues(List<String> manquantes) {
            return new RestaurationResult(false, 0, manquantes, false, null, null);
        }

        static RestaurationResult perime(Instant creeLe, Instant referenceModifieLe) {
            return new RestaurationResult(false, 0, List.of(), true, creeLe, referenceModifieLe);
        }
    }

    /**
     * Captures the currently persisted plan. Returns {@code null} when there is
     * nothing to capture (no seat stored yet), so the automatique capture before
     * the very first solve is a no-op rather than an empty snapshot.
     */
    public SnapshotMeta capture(String libelle, boolean automatique) {
        List<AffectationSnapshot> affectations = loadPersistedAffectations();
        if (affectations.isEmpty()) {
            return null;
        }
        ConstraintAnalysisStore.StoredAnalysis analysis = analysisStore.latest();
        String score = analysis == null ? null : analysis.diagnostic().score();
        return inserer(libelle, automatique ? Origine.AVANT_CALCUL : Origine.MANUELLE, score, affectations, null);
    }

    /**
     * Captures the persisted plan <b>as published</b>: this is what the
     * animateurs have been sent, and from now on what their espace shows
     * (issue #245). Like {@link #capture}, returns {@code null} when there is
     * nothing to capture — publishing an empty plan would only tell people
     * they have no seat.
     *
     * <p>Never automatique: a published snapshot is the reference the espace
     * reads from, so it must not be in reach of the retention purge.</p>
     */
    public SnapshotMeta capturePubliee(String libelle) {
        List<AffectationSnapshot> affectations = loadPersistedAffectations();
        if (affectations.isEmpty()) {
            return null;
        }
        ConstraintAnalysisStore.StoredAnalysis analysis = analysisStore.latest();
        String score = analysis == null ? null : analysis.diagnostic().score();
        return inserer(libelle, Origine.PUBLIEE, score, affectations, Instant.now());
    }

    private SnapshotMeta inserer(
            String libelle, Origine origine, String score, List<AffectationSnapshot> affectations, Instant publieLe) {
        String contenu = writeContent(affectations);
        PlanningKpiService.PlanningKpi kpi = kpiCourant();
        List<ConsigneSnapshot> consignes = consignesCourantes();
        String sql = """
 INSERT INTO version_plan (edition_id, libelle, origine, score, nombre_affectations, cree_le, contenu, kpi,
 publie_le, consignes)
 VALUES (?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?, ?::jsonb)
 RETURNING id, cree_le""";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement ps = scope.prepareScoped(connection, sql)) {
            ps.setString(2, libelle);
            ps.setString(3, origine.name());
            ps.setString(4, score);
            ps.setInt(5, affectations.size());
            ps.setTimestamp(6, Timestamp.from(Instant.now()));
            ps.setString(7, contenu);
            ps.setString(8, kpi == null ? null : writeKpi(kpi));
            ps.setTimestamp(9, publieLe == null ? null : Timestamp.from(publieLe));
            ps.setString(10, writeConsignes(consignes));
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                Instant creeLe = rs.getTimestamp("cree_le").toInstant();
                EditionMeta edition = editionMeta(connection, editionId());
                SnapshotMeta meta = new SnapshotMeta(
                        rs.getLong("id"),
                        libelle,
                        origine,
                        score,
                        affectations.size(),
                        creeLe,
                        editionId(),
                        edition.nom(),
                        kpi,
                        publieLe,
                        edition.referenceModifieLe(),
                        SnapshotMeta.perime(creeLe, edition.referenceModifieLe()),
                        consignes);
                if (origine == Origine.AVANT_CALCUL) {
                    purgeAutomatic(connection);
                }
                return meta;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to capture plan snapshot", e);
        }
    }

    /**
     * The safety net: taken right before a solve overwrites the persisted plan,
     * labelled with the moment it was taken. Never fails the solve — a snapshot
     * that could not be written must not cost the user their run.
     *
     * <p>Returns what it captured so the caller can tell the user what the
     * solve replaced (issue #274), or {@code null} when there was nothing to
     * capture (first solve of an edition) or the capture failed. A caller must
     * therefore treat {@code null} as "no comparison to offer", never as an
     * error.</p>
     */
    public SnapshotMeta captureBeforeSolve() {
        try {
            return capture("Avant solve du " + LIBELLE_AUTO_FORMAT.format(ZonedDateTime.now(zone)), true);
        } catch (RuntimeException _) {
            // Deliberately swallowed: see javadoc.
            return null;
        }
    }

    /**
     * Fills in the score of a snapshot captured without one (issue #274).
     *
     * <p>{@link #capture} reads it from the in-memory
     * {@link ConstraintAnalysisStore}, which is empty after a restart. When the
     * caller establishes it afterwards — by analysing the plan the snapshot
     * holds — writing it back keeps the snapshots screen consistent with what
     * the solve recap announced. Only ever fills a hole: an existing score is
     * the one recorded at capture time and stays.</p>
     */
    public void recordScore(long id, String score) {
        // Not prepareScoped: the SET clause claims placeholder 1, so the
        // edition_id predicate is bound explicitly.
        String sql = "UPDATE version_plan SET score = ? WHERE edition_id = ? AND id = ? AND score IS NULL";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, score);
            ps.setString(2, editionId());
            ps.setLong(3, id);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to record snapshot score", e);
        }
    }

    /** Columns every read below projects, so {@link #readMeta} always finds them. */
    private static final String COLONNES_META = "s.id, s.libelle, s.origine, s.score, "
            + "s.nombre_affectations, s.cree_le, s.edition_id, s.publie_le, e.nom AS edition_nom, "
            + "e.reference_modifie_le, s.consignes";

    private static final String DEPUIS_SNAPSHOT =
            " FROM version_plan s " + "LEFT JOIN edition e ON e.id = s.edition_id";

    /** A snapshot's metadata and KPIs, without its content: what a listing reads. */
    private static final String SELECT_META = "SELECT " + COLONNES_META + ", s.kpi" + DEPUIS_SNAPSHOT;

    /** A snapshot whole, content included: what a restore or a comparison reads. */
    private static final String SELECT_DETAIL = "SELECT " + COLONNES_META + ", s.contenu, s.kpi" + DEPUIS_SNAPSHOT;

    public List<SnapshotMeta> list() {
        String sql = SELECT_META + " WHERE s.edition_id = ? ORDER BY s.cree_le DESC, s.id DESC";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement ps = scope.prepareScoped(connection, sql)) {
            return readMetas(ps);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to list plan snapshots", e);
        }
    }

    /**
     * Every edition's snapshots, newest first — the one read that deliberately
     * ignores the edition scope. The A/B comparator (issue #70) exists to
     * confront a baseline with a variant, and since #172 a variant <b>is</b>
     * another edition: scoping this listing would hide exactly the pair the
     * user wants to compare. Nothing can be restored through it: restoring
     * stays edition-scoped ({@link #restaurer}).
     */
    public List<SnapshotMeta> listAllEditions() {
        String sql = SELECT_META + " ORDER BY s.cree_le DESC, s.id DESC";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement ps = connection.prepareStatement(sql)) {
            return readMetas(ps);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to list plan snapshots of every edition", e);
        }
    }

    /** {@code null} when no snapshot of this edition carries that id. */
    public SnapshotDetail load(long id) {
        String sql = SELECT_DETAIL + " WHERE s.edition_id = ? AND s.id = ?";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement ps = scope.prepareScoped(connection, sql)) {
            ps.setLong(2, id);
            return readDetail(ps);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load plan snapshot " + id, e);
        }
    }

    /**
     * Same as {@link #load(long)} but across editions, for the comparator —
     * see {@link #listAllEditions()} for why. Snapshot ids are unique
     * server-wide (a single {@code BIGSERIAL}), so an id identifies one
     * snapshot without its edition having to be named.
     */
    public SnapshotDetail loadAllEditions(long id) {
        String sql = SELECT_DETAIL + " WHERE s.id = ?";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setLong(1, id);
            return readDetail(ps);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load plan snapshot " + id, e);
        }
    }

    private List<SnapshotMeta> readMetas(PreparedStatement ps) throws SQLException {
        List<SnapshotMeta> snapshots = new ArrayList<>();
        try (ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                snapshots.add(readMeta(rs));
            }
        }
        return snapshots;
    }

    private SnapshotDetail readDetail(PreparedStatement ps) throws SQLException {
        try (ResultSet rs = ps.executeQuery()) {
            if (!rs.next()) {
                return null;
            }
            return new SnapshotDetail(readMeta(rs), readContent(rs.getString("contenu")));
        }
    }

    /**
     * Deletes anything but the edition's <b>last</b> publication (issue #34)
     * and the publications still measuring an elapsed day.
     *
     * <p>The guard used to read {@code publie_le IS NULL}, which spared every
     * publication the edition had ever made: an event publishing each evening
     * accumulated snapshots nobody could ever remove, each of them refused with
     * the sentence meant for the one plan on display. The {@code EXISTS}
     * mirrors the ordering of {@link #lastPublication()} — the same row, by
     * construction — and lives in the statement rather than in a read before
     * it, so two deletions racing each other cannot both believe themselves
     * replaced and leave the edition with no published plan at all.</p>
     */
    private static final String SUPPRIMER_SAUF_PUBLICATION_COURANTE = """
 DELETE FROM version_plan s
 WHERE s.edition_id = ? AND s.id = ?
   AND (s.publie_le IS NULL
        OR EXISTS (SELECT 1 FROM version_plan p
                    WHERE p.edition_id = s.edition_id
                      AND p.publie_le IS NOT NULL
                      AND (p.publie_le, p.id) > (s.publie_le, s.id)))
   AND NOT EXISTS (SELECT 1 FROM animateur a
                    WHERE a.edition_id = s.edition_id AND a.plan_notifie_id = s.id)""";

    private static final DateTimeFormatter JOUR_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    /**
     * @return true when a row was actually deleted.
     * @throws BusinessError.Conflict on the edition's last publication: it is
     *         the plan the animateurs were sent and the one their espace reads
     *         (issue #245), so deleting it would take back what was said
     *         without telling anyone. And on a publication it replaced that is
     *         still the reference of an elapsed day — the plan in force when
     *         that day started, which Réalisé vs planifié measures the day
     *         against (ADR 0070): deleting it would hand the day to another
     *         publication and rewrite its gap, which a republication is not
     *         allowed to do either. And on a publication somebody is still
     *         waiting to hear the changes of ({@link #handOverNotifiedMarkers}).
     *         The other publications it replaced go
     *         like any other snapshot (issue #34): nothing reads them any
     *         more, and keeping them out of reach only made the screen
     *         unusable
     */
    public boolean delete(long id) {
        refuseIfReferenceOfAnElapsedDay(id);
        handOverNotifiedMarkers(id);
        try (Connection connection = dataSource.getConnection();
                PreparedStatement ps = scope.prepareScoped(connection, SUPPRIMER_SAUF_PUBLICATION_COURANTE)) {
            ps.setLong(2, id);
            if (ps.executeUpdate() > 0) {
                return true;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to delete plan snapshot " + id, e);
        }
        SnapshotMeta reste = meta(id);
        if (reste == null) {
            return false;
        }
        SnapshotMeta derniere = lastPublication();
        if (derniere != null && derniere.id() == id) {
            throw new BusinessError.Conflict("Cet instantané est le plan publié : il ne peut pas être supprimé. "
                    + "Il le restera jusqu'à la prochaine publication, qui prendra sa place.");
        }
        if (reste.publieLe() != null) {
            // The marker of somebody moved back onto it between the hand-over and the statement.
            throw new BusinessError.Conflict(STILL_SOMEBODYS_LAST_PLAN);
        }
        return false;
    }

    private static final String STILL_SOMEBODYS_LAST_PLAN =
            "Cette publication est le dernier plan envoyé à des personnes dont le planning a changé depuis sans "
                    + "qu'elles en soient prévenues : la supprimer leur ferait recevoir le prochain envoi comme un "
                    + "premier planning, sans ce qui a changé pour elles. Elle pourra être supprimée une fois ces "
                    + "personnes prévenues par une publication.";

    /**
     * A publication is the last plan each person it addressed was told about
     * ({@code animateur.plan_notifie_id}), and stays so for everybody the next
     * ones had nothing to say to or left for later. Its deletion would null
     * those markers — the key says so — and « never told » is a first
     * delivery: the next mail would give the whole schedule and no change.
     *
     * <p>So the marker of whoever holds the same seats in the publication that
     * replaced it moves onto that one, which says the same thing to them; and
     * the deletion is refused while somebody's seats differ there, since this
     * publication is then the only record of what they were told.</p>
     */
    private void handOverNotifiedMarkers(long id) {
        SnapshotMeta meta = meta(id);
        if (meta == null || meta.publieLe() == null) {
            return;
        }
        // Before any content is read: most publications are nobody's marker any more.
        List<String> holders = notifiedOf(id);
        if (holders.isEmpty()) {
            return;
        }
        SnapshotDetail cible = load(id);
        SnapshotDetail suivante = publicationAfter(meta);
        if (suivante == null) {
            // The last publication: the statement refuses it, with the sentence that fits it.
            return;
        }
        Map<String, Set<String>> avant = seatsByAnimateur(cible.affectations());
        Map<String, Set<String>> apres = seatsByAnimateur(suivante.affectations());
        boolean somebodyWaits = holders.stream()
                .anyMatch(animateur ->
                        !avant.getOrDefault(animateur, Set.of()).equals(apres.getOrDefault(animateur, Set.of())));
        if (somebodyWaits) {
            throw new BusinessError.Conflict(STILL_SOMEBODYS_LAST_PLAN);
        }
        long successor = suivante.meta().id();
        scope.write("Failed to hand over the notified plan markers of snapshot " + id, connection -> {
            try (PreparedStatement ps = connection.prepareStatement(
                    "UPDATE animateur SET plan_notifie_id = ? WHERE edition_id = ? AND plan_notifie_id = ?")) {
                ps.setLong(1, successor);
                ps.setString(2, scope.editionId());
                ps.setLong(3, id);
                ps.executeUpdate();
            }
        });
    }

    /** What one person holds in a plan, as the mail would say it: stand, day and hours of each seat. */
    static Map<String, Set<String>> seatsByAnimateur(List<AffectationSnapshot> affectations) {
        Map<String, Set<String>> seats = new HashMap<>();
        for (AffectationSnapshot seat : affectations) {
            if (seat.animateurId() != null) {
                seats.computeIfAbsent(seat.animateurId(), _ -> new HashSet<>())
                        .add(seat.standId() + "|" + seat.date() + "|" + seat.heureDebut() + "|" + seat.heureFin()
                                + "|" + seat.heureDebutEffective() + "|" + seat.heureFinEffective() + "|"
                                + (seat.date() == null ? seat.creneauId() : ""));
            }
        }
        return seats;
    }

    private List<String> notifiedOf(long id) {
        String sql = "SELECT a.id FROM animateur a WHERE a.edition_id = ? AND a.plan_notifie_id = ?";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement ps = scope.prepareScoped(connection, sql)) {
            ps.setLong(2, id);
            List<String> ids = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    ids.add(rs.getString(1));
                }
            }
            return ids;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to read who was last sent plan snapshot " + id, e);
        }
    }

    /** The publication that replaced {@code meta}, {@code null} when it is the last one. */
    private SnapshotDetail publicationAfter(SnapshotMeta meta) {
        String sql = SELECT_DETAIL
                + " WHERE s.edition_id = ? AND s.publie_le IS NOT NULL"
                + " AND (s.publie_le, s.id) > (SELECT c.publie_le, c.id FROM version_plan c"
                + " WHERE c.edition_id = s.edition_id AND c.id = ?)"
                + " ORDER BY s.publie_le, s.id LIMIT 1";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement ps = scope.prepareScoped(connection, sql)) {
            ps.setLong(2, meta.id());
            return readDetail(ps);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to read the publication after plan snapshot " + meta.id(), e);
        }
    }

    /**
     * Read before the {@code DELETE}, unlike the last-publication guard: the
     * answer depends on the clock and on the timeslots, which a statement
     * cannot read. A race costs nothing here — a publication made meanwhile is
     * dated now, after every elapsed day's start, and cannot become one's
     * reference.
     */
    private void refuseIfReferenceOfAnElapsedDay(long id) {
        SnapshotMeta cible = meta(id);
        if (cible == null || cible.publieLe() == null) {
            return;
        }
        SnapshotMeta derniere = lastPublication();
        if (derniere != null && derniere.id() == id) {
            // The statement refuses it, with the sentence that fits it.
            return;
        }
        LocalDate jour = realisedService.referencesInForce().get(id);
        if (jour != null) {
            throw new BusinessError.Conflict("Cette publication est le plan en vigueur au début de la journée du "
                    + JOUR_FORMAT.format(jour)
                    + " : « Réalisé vs planifié » mesure cette journée écoulée par rapport à elle. "
                    + "La supprimer changerait cet écart après coup ; elle est donc conservée.");
        }
    }

    /**
     * The edition's most recent published snapshot — what the animateurs have
     * been sent (issue #245). {@code null} when nothing has ever been
     * published, which is the state of every edition until an admin publishes
     * once.
     */
    public SnapshotMeta lastPublication() {
        String sql = SELECT_META
                + " WHERE s.edition_id = ? AND s.publie_le IS NOT NULL"
                + " ORDER BY s.publie_le DESC, s.id DESC LIMIT 1";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement ps = scope.prepareScoped(connection, sql)) {
            List<SnapshotMeta> metas = readMetas(ps);
            return metas.isEmpty() ? null : metas.get(0);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to read the last published plan snapshot", e);
        }
    }

    /**
     * The automatique snapshot the last <b>effective</b> solve replaced,
     * content included: the plan as it stood right before the last solve that
     * actually wrote the persisted plan, which is the one {@code
     * planning_resolution} records at that write. Not simply the most recent
     * automatique snapshot: a solve the server interrupted, or one refused on
     * its problem, captures the plan too and then writes nothing, and that
     * capture equals the persisted plan — reading it would announce a day
     * without change. A restore or an import between two solves records
     * nothing here, so what they changed reads as changed since the solve.
     *
     * <p>{@code null} when no solve ever replaced a plan — the first solve of
     * an edition finds nothing to capture — or when the snapshot recorded has
     * been deleted since: the retention purge spares it, a hand delete does
     * not.</p>
     */
    public SnapshotDetail loadLastBeforeSolve() {
        String sql = SELECT_DETAIL
                + " JOIN planning_resolution r ON r.edition_id = s.edition_id AND r.snapshot_avant_solve_id = s.id"
                + " WHERE s.edition_id = ? AND s.origine = 'AVANT_CALCUL'";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement ps = scope.prepareScoped(connection, sql)) {
            return readDetail(ps);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load the plan snapshot the last solve replaced", e);
        }
    }

    /**
     * A snapshotted seat as {@link PlanningPersistenceService#assemblerPlanning}
     * reads one: the ids, the override hours, and — since issue #576 — the day
     * and window the snapshot itself recorded, so a seat outlives the créneau
     * it names. {@code null} for those on a snapshot captured before they were
     * stored: that seat still resolves against today's référentiel.
     */
    public static PlanningPersistenceService.Siege seat(AffectationSnapshot affectation) {
        PlanningPersistenceService.VacationSnapshot vacation = affectation.date() == null
                ? null
                : new PlanningPersistenceService.VacationSnapshot(
                        LocalDate.parse(affectation.date()),
                        time(affectation.heureDebut()),
                        time(affectation.heureFin()));
        return new PlanningPersistenceService.Siege(
                affectation.posteId(),
                affectation.standId(),
                Long.parseLong(affectation.creneauId()),
                affectation.animateurId(),
                time(affectation.heureDebutEffective()),
                time(affectation.heureFinEffective()),
                vacation,
                affectation.suiteDe());
    }

    private static LocalTime time(String text) {
        return text == null ? null : LocalTime.parse(text);
    }

    /** Same as {@link #lastPublication()}, content included. */
    public SnapshotDetail loadLastPublication() {
        String sql = SELECT_DETAIL
                + " WHERE s.edition_id = ? AND s.publie_le IS NOT NULL"
                + " ORDER BY s.publie_le DESC, s.id DESC LIMIT 1";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement ps = scope.prepareScoped(connection, sql)) {
            return readDetail(ps);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load the last published plan snapshot", e);
        }
    }

    /** Meta of one snapshot of this edition, content excluded; {@code null} when unknown. */
    private SnapshotMeta meta(long id) {
        String sql = SELECT_META + " WHERE s.edition_id = ? AND s.id = ?";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement ps = scope.prepareScoped(connection, sql)) {
            ps.setLong(2, id);
            List<SnapshotMeta> metas = readMetas(ps);
            return metas.isEmpty() ? null : metas.get(0);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to read plan snapshot " + id, e);
        }
    }

    /**
     * Rewrites {@code poste_affectation} and {@code planning_resolution} from a
     * snapshot. Refuses — without writing anything — as soon as one referenced
     * stand, créneau or animateur has disappeared since the capture: a partial
     * restore would silently produce a plan nobody ever computed.
     *
     * <p>Refused while a solve holds this edition's solver (issue #313): the
     * solve persists its own result when it lands, which would overwrite the
     * plan just put back — silently, and with a constraint analysis describing
     * yet another plan. The Instantanés screen disables its button meanwhile,
     * but that guard covers only the operator in front of it; the REST call and
     * the MCP tool both come through here, so this is the guard that covers
     * everyone. See {@link SolverJobService#refuseIfSolving}.</p>
     *
     * <p>Refused too — and this one {@code forcer} overrides — when the
     * referential moved after the capture (issue #170). Nothing is broken
     * there: every id the snapshot names still exists, the plan simply predates
     * a change and putting it back would quietly undo it. So the refusal is a
     * question, not a wall; it lives here rather than in the screen for the
     * same reason as the one above.</p>
     *
     * @param forcer restore a stale snapshot anyway. Never widens anything
     *               else: a missing reference stays refused whatever this says
     */
    @RefusedWhileSolving
    public RestaurationResult restaurer(long id, boolean forcer) {
        SnapshotDetail detail = load(id);
        if (detail == null) {
            return null;
        }
        List<String> manquantes = referencesManquantes(detail.affectations());
        if (!manquantes.isEmpty()) {
            // Checked before staleness on purpose: a snapshot is often stale
            // *because* ids disappeared, and naming them is the actionable
            // message. Forcing past staleness still lands here.
            return RestaurationResult.referencesPerdues(manquantes);
        }
        if (!forcer && detail.meta().perime()) {
            return RestaurationResult.perime(
                    detail.meta().creeLe(), detail.meta().referenceModifieLe());
        }
        Map<String, Set<String>> avant = seatsByDay(loadPersistedAffectations());
        rewritePlan(
                "Failed to restore plan snapshot " + id,
                detail.affectations(),
                writeDosage(detail.meta().kpi()));
        // A day whose seats the restore changed was read on a plan that is gone: its reading goes, as
        // after a solve that recomputed it (ADR 0069). A frozen day keeps its lock — only its reading.
        Set<LocalDate> changed = changedDays(avant, seatsByDay(loadPersistedAffectations()));
        if (!changed.isEmpty()) {
            validations.withdrawDays(changed);
        }
        return RestaurationResult.ok(detail.affectations().size());
    }

    /**
     * Replaces the persisted plan with {@code affectations}, whose ids must all
     * exist in the current edition — the write half of {@link #restaurer},
     * shared with the restore of a backup taken before a wipe (ADR 0084).
     *
     * @param dosage the weights the plan was solved under, {@code null} when unknown
     */
    @RefusedWhileSolving
    void rewritePlan(String failure, List<AffectationSnapshot> affectations, String dosage) {
        scope.write(failure, connection -> {
            try (PreparedStatement ps =
                    scope.prepareScoped(connection, "DELETE FROM poste_affectation WHERE edition_id = ?")) {
                ps.executeUpdate();
            }
            String insert = """
 INSERT INTO poste_affectation (edition_id, id, stand_id, creneau_id, animateur_id,
 heure_debut_effective, heure_fin_effective, suite_de)
 VALUES (?, ?, ?, ?, ?, ?, ?, ?)""";
            try (PreparedStatement ps = scope.prepareScoped(connection, insert)) {
                for (AffectationSnapshot affectation : affectations) {
                    // A snapshot taken before the ids were padded would put
                    // back a plan the next re-seed reads out of order.
                    ps.setString(8, ProblemBuilder.paddedSeatId(affectation.suiteDe()));
                    ps.setString(2, ProblemBuilder.paddedSeatId(affectation.posteId()));
                    ps.setString(3, affectation.standId());
                    ps.setLong(4, Long.parseLong(affectation.creneauId()));
                    ps.setString(5, affectation.animateurId());
                    ps.setObject(6, heure(affectation.heureDebutEffective()));
                    ps.setObject(7, heure(affectation.heureFinEffective()));
                    ps.addBatch();
                }
                ps.executeBatch();
            }
            // The plan comes back with the dosage it was solved under, as its
            // snapshot recorded it — or « unknown » for a snapshot older than
            // that figure: the Comparateur must not read the replaced plan's.
            String resolution = """
 INSERT INTO planning_resolution (edition_id, resolu_le, dosage)
 VALUES (?, ?, ?::jsonb)
 ON CONFLICT (edition_id)
 DO UPDATE SET resolu_le = EXCLUDED.resolu_le, dosage = EXCLUDED.dosage""";
            try (PreparedStatement ps = scope.prepareScoped(connection, resolution)) {
                ps.setTimestamp(2, Timestamp.from(Instant.now()));
                ps.setString(3, dosage);
                ps.executeUpdate();
            }
        });
        // The restore rewrote the persisted plan outside of any solve, so the
        // stored constraint analysis now describes a plan that is gone.
        // Best-effort like captureBeforeSolve — it must not undo the restore.
        try {
            analysisStore.refreshFromPersistedPlan();
        } catch (RuntimeException _) {
            // Deliberately swallowed: a missing analysis is an empty screen,
            // the restore itself succeeded.
        }
    }

    /* -------------------------------- Helpers ------------------------------ */

    /** What each day of a plan holds: stand, timeslot, holder and own hours of every seat, by date. */
    static Map<String, Set<String>> seatsByDay(List<AffectationSnapshot> affectations) {
        Map<String, Set<String>> days = new HashMap<>();
        for (AffectationSnapshot seat : affectations) {
            if (seat.date() != null) {
                days.computeIfAbsent(seat.date(), _ -> new HashSet<>())
                        .add(seat.standId() + "|" + seat.creneauId() + "|" + seat.animateurId() + "|"
                                + seat.heureDebutEffective() + "|" + seat.heureFinEffective());
            }
        }
        return days;
    }

    /** The days two plans do not hold alike, a day only one of them knows included. */
    static Set<LocalDate> changedDays(Map<String, Set<String>> avant, Map<String, Set<String>> apres) {
        Set<String> days = new HashSet<>(avant.keySet());
        days.addAll(apres.keySet());
        Set<LocalDate> changed = new LinkedHashSet<>();
        for (String day : days) {
            if (!avant.getOrDefault(day, Set.of()).equals(apres.getOrDefault(day, Set.of()))) {
                changed.add(LocalDate.parse(day));
            }
        }
        return changed;
    }

    /**
     * The seats to snapshot, joined to their créneau: a snapshot that only
     * named a créneau id could not describe a vacation once that créneau was
     * deleted (issue #576), and the whole point of a denormalised content is to
     * survive the disappearance of what it names.
     */
    List<AffectationSnapshot> loadPersistedAffectations() {
        String sql = """
 SELECT pa.id, pa.stand_id, pa.creneau_id, pa.animateur_id,
 pa.heure_debut_effective, pa.heure_fin_effective, pa.suite_de,
 c.date_creneau, c.heure_debut, c.heure_fin
 FROM poste_affectation pa
 JOIN creneau c ON c.edition_id = pa.edition_id AND c.id = pa.creneau_id
 WHERE pa.edition_id = ?
 ORDER BY pa.id""";
        List<AffectationSnapshot> affectations = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
                PreparedStatement ps = scope.prepareScoped(connection, sql);
                ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                affectations.add(new AffectationSnapshot(
                        rs.getString("id"),
                        rs.getString("stand_id"),
                        String.valueOf(rs.getLong("creneau_id")),
                        text(rs.getObject("date_creneau", LocalDate.class)),
                        text(rs.getObject("heure_debut", LocalTime.class)),
                        text(rs.getObject("heure_fin", LocalTime.class)),
                        rs.getString("animateur_id"),
                        text(rs.getObject("heure_debut_effective", LocalTime.class)),
                        text(rs.getObject("heure_fin_effective", LocalTime.class)),
                        rs.getString("suite_de")));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to read the persisted plan", e);
        }
        return affectations;
    }

    /** Ids the snapshot names that the referential no longer holds. */
    private List<String> referencesManquantes(List<AffectationSnapshot> affectations) {
        Set<String> stands = new LinkedHashSet<>();
        Set<String> creneaux = new LinkedHashSet<>();
        Set<String> animateurs = new LinkedHashSet<>();
        for (AffectationSnapshot affectation : affectations) {
            stands.add(affectation.standId());
            creneaux.add(affectation.creneauId());
            if (affectation.animateurId() != null) {
                animateurs.add(affectation.animateurId());
            }
        }
        List<String> manquantes = new ArrayList<>();
        manquantes.addAll(missing("stand", "stand", "id", stands, false));
        manquantes.addAll(missing("creneau", "creneau", "id", creneaux, true));
        manquantes.addAll(missing("animateur", "animateur", "id", animateurs, false));
        return manquantes;
    }

    /**
     * Ids of {@code table} that do not exist in the current edition, prefixed by
     * {@code kind}. Table and column names come from this class's own call
     * sites, never from user input.
     */
    private List<String> missing(String kind, String table, String colonne, Set<String> ids, boolean numerique) {
        if (ids.isEmpty()) {
            return List.of();
        }
        List<String> manquants = new ArrayList<>();
        String sql = "SELECT 1 FROM " + table + " WHERE edition_id = ? AND " + colonne + " = ?";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement ps = scope.prepareScoped(connection, sql)) {
            for (String id : ids) {
                if (numerique) {
                    ps.setLong(2, Long.parseLong(id));
                } else {
                    ps.setString(2, id);
                }
                // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        manquants.add(kind + ":" + id);
                    }
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to check snapshot references against " + table, e);
        }
        return manquants;
    }

    /**
     * Drops the oldest automatique snapshots beyond the configured retention.
     * Spared whatever its age: the one the last effective solve replaced,
     * which {@link #loadLastBeforeSolve()} reads — a run of interrupted solves
     * captures a snapshot each and must not push the only real reference out.
     */
    private void purgeAutomatic(Connection connection) throws SQLException {
        String sql = """
 DELETE FROM version_plan
 WHERE edition_id = ?
 AND origine = 'AVANT_CALCUL'
 AND id NOT IN (SELECT id FROM version_plan WHERE edition_id = ?
 AND origine = 'AVANT_CALCUL' ORDER BY cree_le DESC, id DESC LIMIT ?)
 AND id NOT IN (SELECT snapshot_avant_solve_id FROM planning_resolution
 WHERE edition_id = ? AND snapshot_avant_solve_id IS NOT NULL)""";
        try (PreparedStatement ps = scope.prepareScoped(connection, sql)) {
            ps.setString(2, editionId());
            ps.setInt(3, Math.max(1, automatiquesConservees));
            ps.setString(4, editionId());
            ps.executeUpdate();
        }
    }

    private SnapshotMeta readMeta(ResultSet rs) throws SQLException {
        Instant creeLe = instant(rs.getTimestamp("cree_le"));
        Instant referenceModifieLe = instant(rs.getTimestamp("reference_modifie_le"));
        Origine origine = Origine.valueOf(rs.getString("origine"));
        return new SnapshotMeta(
                rs.getLong("id"),
                rs.getString("libelle"),
                origine,
                rs.getString("score"),
                rs.getInt("nombre_affectations"),
                creeLe,
                rs.getString("edition_id"),
                rs.getString("edition_nom"),
                readKpi(rs.getString("kpi")),
                instant(rs.getTimestamp("publie_le")),
                referenceModifieLe,
                SnapshotMeta.perime(creeLe, referenceModifieLe),
                readConsignes(rs.getString("consignes")));
    }

    /** The consignes governing the edition now, as a snapshot will remember them. */
    private List<ConsigneSnapshot> consignesCourantes() {
        return consigneRepository.list().stream()
                .map(consigne -> new ConsigneSnapshot(
                        consigne.date(), consigne.fermetureDebut(), consigne.fermetureFin(), consigne.motif()))
                .toList();
    }

    private String writeConsignes(List<ConsigneSnapshot> consignes) {
        try {
            return objectMapper.writeValueAsString(consignes);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialise the snapshot's consignes", e);
        }
    }

    /** {@code null} on a snapshot captured before the column existed: unknown, not « none ». */
    private List<ConsigneSnapshot> readConsignes(String json) {
        if (json == null) {
            return null;
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<ConsigneSnapshot>>() {});
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to read the snapshot's consignes", e);
        }
    }

    /**
     * What a freshly inserted snapshot needs from its edition: the display name
     * and the last referential mutation the capture is judged against. Read on
     * the connection already open, and in one statement — the listings get both
     * from their {@code LEFT JOIN edition}, so the insert path must not answer
     * differently.
     */
    private record EditionMeta(String nom, Instant referenceModifieLe) {}

    private EditionMeta editionMeta(Connection connection, String editionId) throws SQLException {
        try (PreparedStatement ps =
                connection.prepareStatement("SELECT nom, reference_modifie_le FROM edition WHERE id = ?")) {
            ps.setString(1, editionId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next()
                        ? new EditionMeta(rs.getString("nom"), instant(rs.getTimestamp("reference_modifie_le")))
                        : new EditionMeta(null, null);
            }
        }
    }

    /**
     * KPI of the plan being captured, or {@code null} when they cannot be
     * computed: a capture must never fail because a metric did — the plan is
     * what the user asked to preserve, the KPI are a bonus the comparator
     * knows how to do without (degraded mode, issue #70).
     */
    private PlanningKpiService.PlanningKpi kpiCourant() {
        try {
            return kpiService.computeCurrent(null);
        } catch (RuntimeException _) {
            return null;
        }
    }

    private String writeKpi(PlanningKpiService.PlanningKpi kpi) {
        try {
            return objectMapper.writeValueAsString(kpi);
        } catch (Exception _) {
            return null;
        }
    }

    private String writeDosage(PlanningKpiService.PlanningKpi kpi) {
        if (kpi == null || kpi.dosage() == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(kpi.dosage());
        } catch (Exception _) {
            return null;
        }
    }

    /** A KPI payload written by an older format is treated as absent, never as an error. */
    private PlanningKpiService.PlanningKpi readKpi(String json) {
        if (json == null) {
            return null;
        }
        try {
            return objectMapper.readValue(json, PlanningKpiService.PlanningKpi.class);
        } catch (Exception _) {
            return null;
        }
    }

    private String writeContent(List<AffectationSnapshot> affectations) {
        try {
            return objectMapper.writeValueAsString(affectations);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to serialise plan snapshot", e);
        }
    }

    private List<AffectationSnapshot> readContent(String contenu) {
        try {
            return objectMapper.readValue(contenu, new TypeReference<List<AffectationSnapshot>>() {});
        } catch (Exception e) {
            throw new IllegalStateException("Failed to read plan snapshot content", e);
        }
    }

    private static Instant instant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }

    private static String text(LocalTime heure) {
        return heure == null ? null : heure.toString();
    }

    private static String text(LocalDate date) {
        return date == null ? null : date.toString();
    }

    private static LocalTime heure(String text) {
        return text == null ? null : LocalTime.parse(text);
    }

    private String editionId() {
        return scope.editionId();
    }
}
