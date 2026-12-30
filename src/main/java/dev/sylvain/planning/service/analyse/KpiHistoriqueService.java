package dev.sylvain.planning.service.analyse;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.sylvain.planning.service.BoundStatement;
import dev.sylvain.planning.service.EditionContext;
import dev.sylvain.planning.service.analyse.PlanningKpiService.PlanningKpi;
import dev.sylvain.planning.service.analyse.StaffingHistoryAnalyzer.PastCategories;
import dev.sylvain.planning.service.edition.EditionRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.jboss.logging.Logger;

/**
 * The indicators of an edition's solves ({@code mesure_edition}, nature {@code INDICATEURS}; the
 * former {@code kpi_historique}, issue #89): one row per completed solve, kept forever so the
 * editions can be compared year over year.
 *
 * <p>The table is deliberately free of any foreign key, and the edition
 * <em>name</em> is denormalised onto each row: deleting an edition must not
 * erase its history — that history is precisely what outlives the edition.
 * For the same reason the listing is <b>not</b> edition-scoped, unlike every
 * other repository: a year-over-year comparison needs all editions side by
 * side.</p>
 *
 * <p>{@link #delete(long)} is not scoped either, and deliberately so: the
 * screen it serves lists every edition's rows, edition column included, so the
 * row deleted is the row the operator picked rather than one guessed at; the
 * id is a server-wide {@code BIGSERIAL}, which names one row on its own; and a
 * row orphaned by the deletion of its edition could never be cleaned up by an
 * edition-scoped {@code DELETE}. {@code IsolationEditionStructurelleTest}
 * carries the same reason in {@code TABLES_HORS_EDITION}.</p>
 */
@ApplicationScoped
public class KpiHistoriqueService {

    private static final Logger LOG = Logger.getLogger(KpiHistoriqueService.class);

    private final DataSource dataSource;

    private final EditionContext editionContext;

    private final EditionRepository editionRepository;

    private final PlanningKpiService kpiService;

    private final StaffingService staffingService;

    /**
     * The CDI-managed mapper, not a bare {@code new ObjectMapper()}: it carries
     * the modules Quarkus registers (JSR-310 in particular), so a field of a
     * persisted record may be a {@code LocalDate}/{@code Instant} instead of
     * having to be flattened to a {@code String} to keep a bare mapper happy.
     */
    private final ObjectMapper objectMapper;

    @Inject
    public KpiHistoriqueService(
            DataSource dataSource,
            EditionContext editionContext,
            EditionRepository editionRepository,
            PlanningKpiService kpiService,
            StaffingService staffingService,
            ObjectMapper objectMapper) {
        this.dataSource = dataSource;
        this.editionContext = editionContext;
        this.editionRepository = editionRepository;
        this.kpiService = kpiService;
        this.staffingService = staffingService;
        this.objectMapper = objectMapper;
    }

    /** One history row: where it came from (labels survive deletions) and the KPI. */
    public record KpiHistoriqueEntry(
            long id,
            String editionId,
            @Schema(nullable = true) String editionNom,
            PlanningKpi kpi,
            @Schema(nullable = true) Instant creeLe) {}

    /**
     * Records the KPI of the plan just persisted by a solve. Never fails the
     * solve: a KPI row that could not be written must not cost the user their
     * run — same contract as the automatic snapshot capture.
     */
    public void recordAfterSolve(Long dureeSolveSecondes) {
        try {
            PlanningKpi kpi = kpiService.computeCurrent(dureeSolveSecondes);
            recordKpi(kpi.withCategories(
                    categoriesOrNull(() -> StaffingHistoryAnalyzer.figuresOf(staffingService.analyzeEdition()))));
        } catch (RuntimeException e) {
            LOG.warn("KPI history row could not be written; the solve result is unaffected", e);
        }
    }

    /**
     * The needs analysis is an extra of the row: when it fails the row is still
     * written, every other indicator in it, without the categories.
     */
    static List<StaffingHistoryAnalyzer.TypologieKpi> categoriesOrNull(
            Supplier<List<StaffingHistoryAnalyzer.TypologieKpi>> figures) {
        try {
            return figures.get();
        } catch (RuntimeException e) {
            LOG.warn("Needs analysis failed; the KPI row is written without its categories", e);
            return null;
        }
    }

    void recordKpi(PlanningKpi kpi) {
        String editionId = editionContext.editionIdCourant();
        String editionNom = editionRepository.nameOf(editionId);
        String sql = """
 INSERT INTO mesure_edition (nature, edition_id, edition_nom, kpi, cree_le)
 VALUES ('INDICATEURS', ?, ?, ?::jsonb, ?)""";
        try (Connection connection = dataSource.getConnection();
                BoundStatement ps = BoundStatement.prepare(connection, sql)) {
            ps.setString(editionId);
            ps.setString(editionNom);
            // A history row is a series of figures: the sentences of the
            // reading belong to the snapshot the Comparateur reads, not here.
            ps.setString(objectMapper.writeValueAsString(kpi == null ? null : kpi.withReading(null)));
            ps.setTimestamp(Timestamp.from(Instant.now()));
            ps.executeUpdate();
        } catch (SQLException | com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("Failed to record KPI history", e);
        }
    }

    /** Every edition's history, newest first — see the class javadoc for why it is unscoped. */
    public List<KpiHistoriqueEntry> list() {
        String sql = """
 SELECT id, edition_id, edition_nom, kpi, cree_le
 FROM mesure_edition
 WHERE nature = 'INDICATEURS'
 ORDER BY cree_le DESC, id DESC""";
        List<KpiHistoriqueEntry> entries = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
                BoundStatement ps = BoundStatement.prepare(connection, sql);
                ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                Timestamp creeLe = rs.getTimestamp("cree_le");
                entries.add(new KpiHistoriqueEntry(
                        rs.getLong("id"),
                        rs.getString("edition_id"),
                        rs.getString("edition_nom"),
                        readKpi(rs.getString("kpi")),
                        creeLe == null ? null : creeLe.toInstant()));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to list KPI history", e);
        }
        return entries.stream()
                .filter(entry -> editionContext.visibleToCaller(entry.editionId()))
                .toList();
    }

    /**
     * The latest row of every other edition the caller may see that carries
     * the game categories — a row older than the figure is skipped, never read
     * as zero. What the Besoin screen compares the current edition to.
     */
    public List<PastCategories> pastCategories() {
        // One row per edition, chosen by the database: the Accueil asks at every load, and the
        // history of every edition is not read back for it.
        String sql = """
 SELECT DISTINCT ON (edition_id) edition_id, edition_nom, kpi
 FROM mesure_edition
 WHERE nature = 'INDICATEURS'
   AND edition_id <> ?
   AND jsonb_typeof(kpi -> 'parTypologie') = 'array'
 ORDER BY edition_id, cree_le DESC, id DESC""";
        List<PastCategories> past = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
                BoundStatement ps = BoundStatement.prepare(connection, sql)) {
            ps.setString(editionContext.editionIdCourant());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String editionId = rs.getString("edition_id");
                    PlanningKpi kpi = readKpi(rs.getString("kpi"));
                    if (editionContext.visibleToCaller(editionId) && kpi.parTypologie() != null) {
                        past.add(new PastCategories(editionId, rs.getString("edition_nom"), kpi.parTypologie()));
                    }
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to read the past game categories", e);
        }
        return List.copyOf(past);
    }

    /** @return true when a row was actually deleted; false too for a row of an edition the caller cannot write in. */
    public boolean delete(long id) {
        if (list().stream()
                .noneMatch(entry -> entry.id() == id && editionContext.writableByCaller(entry.editionId()))) {
            return false;
        }
        try (Connection connection = dataSource.getConnection();
                BoundStatement ps = BoundStatement.prepare(
                        connection, "DELETE FROM mesure_edition WHERE nature = 'INDICATEURS' AND id = ?")) {
            ps.setLong(id);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to delete KPI history row " + id, e);
        }
    }

    private PlanningKpi readKpi(String json) {
        try {
            return objectMapper.readValue(json, PlanningKpi.class);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to read a KPI history row", e);
        }
    }
}
