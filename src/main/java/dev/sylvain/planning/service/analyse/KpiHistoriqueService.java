package dev.sylvain.planning.service.analyse;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.sylvain.planning.service.EditionContext;
import dev.sylvain.planning.service.analyse.PlanningKpiService.PlanningKpi;
import dev.sylvain.planning.service.edition.EditionRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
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
            ObjectMapper objectMapper) {
        this.dataSource = dataSource;
        this.editionContext = editionContext;
        this.editionRepository = editionRepository;
        this.kpiService = kpiService;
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
            recordKpi(kpiService.computeCurrent(dureeSolveSecondes));
        } catch (RuntimeException e) {
            LOG.warn("KPI history row could not be written; the solve result is unaffected", e);
        }
    }

    void recordKpi(PlanningKpi kpi) {
        String editionId = editionContext.editionIdCourant();
        String editionNom = editionRepository.nameOf(editionId);
        String sql = """
 INSERT INTO mesure_edition (nature, edition_id, edition_nom, kpi, cree_le)
 VALUES ('INDICATEURS', ?, ?, ?::jsonb, ?)""";
        try (Connection connection = dataSource.getConnection();
                PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, editionId);
            ps.setString(2, editionNom);
            // A history row is a series of figures: the sentences of the
            // reading belong to the snapshot the Comparateur reads, not here.
            ps.setString(3, objectMapper.writeValueAsString(kpi == null ? null : kpi.withReading(null)));
            ps.setTimestamp(4, Timestamp.from(Instant.now()));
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
                PreparedStatement ps = connection.prepareStatement(sql);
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

    /** @return true when a row was actually deleted; false too for a row of an edition the caller cannot see. */
    public boolean delete(long id) {
        if (list().stream().noneMatch(entry -> entry.id() == id)) {
            return false;
        }
        try (Connection connection = dataSource.getConnection();
                PreparedStatement ps = connection.prepareStatement(
                        "DELETE FROM mesure_edition WHERE nature = 'INDICATEURS' AND id = ?")) {
            ps.setLong(1, id);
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
