package dev.sylvain.planning.service.analyse;

import dev.sylvain.planning.service.BoundStatement;
import dev.sylvain.planning.service.JdbcEditionScope;
import dev.sylvain.planning.service.analyse.RealisedVsPlanned.GapCounts;
import dev.sylvain.planning.service.analyse.RealisedVsPlanned.GapTotal;
import dev.sylvain.planning.service.analyse.RealisedVsPlanned.PreviousEdition;
import dev.sylvain.planning.service.analyse.StaffingHistoryAnalyzer.PastAbsence;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

/**
 * The frozen measure of finished editions ({@code mesure_edition}, nature {@code REALISE}; the
 * former {@code kpi_realise}): one row per
 * edition and game category, and one for the whole event under the empty
 * game category id.
 *
 * <p>Like the indicators history, the table carries no foreign key and keeps
 * the names it shows: the measure outlives the edition it describes, since
 * the edition that reads it is the next one. Writing goes through the
 * edition's own scope — the service enters each edition before caching
 * its measure —, reading the previous measure deliberately does not: it is, by
 * definition, another edition's row, possibly of an edition deleted since.</p>
 */
@ApplicationScoped
public class RealisedHistoryRepository {

    /** The game category id of the whole event's row. */
    static final String EVENT_ROW = "";

    private static final String EXISTS =
            "SELECT 1 FROM mesure_edition WHERE nature = 'REALISE' AND edition_id = ? LIMIT 1";

    private static final String INSERT = """
 INSERT INTO mesure_edition (nature, edition_id, typologie_id, edition_nom, typologie_nom, premier_jour,
 dernier_jour, jours_comptes, sieges_publies, sieges_tenus, absences, remplacements, sieges_vides, sieges_retires,
 sieges_ajoutes, minutes_publiees, minutes_realisees, minutes_perdues, cree_le)
 VALUES ('REALISE', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
 ON CONFLICT (edition_id, typologie_id) WHERE nature = 'REALISE' DO NOTHING""";

    /**
     * The event row of the edition whose event ended last before {@code
     * before}, any edition but the reader's — deleted ones included.
     *
     * <p>Two events ending the same day — a variant duplicated from the real
     * edition, typically — are told apart by the measure that covers more
     * days, then by the one frozen first, then by id: a variant published
     * late counts fewer days (a late reference is never counted), and the
     * real edition's rows, written once, are the older ones. Deterministic
     * whatever the order they were cached in.</p>
     */
    private static final String SELECT_PREVIOUS_EVENT = """
 SELECT edition_id, edition_nom, premier_jour, dernier_jour, jours_comptes, cree_le AS fige_le
 FROM mesure_edition
 WHERE nature = 'REALISE' AND edition_id <> ? AND typologie_id = '' AND dernier_jour < ?
 ORDER BY dernier_jour DESC, jours_comptes DESC, cree_le ASC, edition_id
 LIMIT 1""";

    private static final String SELECT_ROWS = """
 SELECT typologie_id, typologie_nom, sieges_publies, absences, remplacements, sieges_vides, sieges_retires,
 sieges_ajoutes, minutes_publiees, minutes_realisees, minutes_perdues
 FROM mesure_edition
 WHERE nature = 'REALISE' AND edition_id = ?
 ORDER BY typologie_nom COLLATE "und-x-icu", typologie_id""";

    /** The event row of every edition but the reader's, deleted ones included, oldest event first. */
    private static final String SELECT_OTHER_EVENTS = """
 SELECT edition_id, edition_nom, sieges_publies, absences
 FROM mesure_edition
 WHERE nature = 'REALISE' AND edition_id <> ? AND typologie_id = ''
 ORDER BY dernier_jour, edition_id""";

    private final JdbcEditionScope scope;

    @Inject
    public RealisedHistoryRepository(JdbcEditionScope scope) {
        this.scope = scope;
    }

    /** Whether the current edition's measure was ever frozen. */
    public boolean exists() {
        return scope.read("Failed to read the realised measure", connection -> {
            try (BoundStatement ps = scope.prepare(connection, EXISTS);
                    ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        });
    }

    /**
     * Writes the current edition's measure from {@code report}, in one
     * transaction — once: a row already there is kept as it is ({@code ON
     * CONFLICT DO NOTHING}), so a second run that raced past the
     * {@link #exists()} check writes nothing. Rewriting a measure is an
     * operator's SQL {@code DELETE}, then the next reading.
     *
     * @return how many rows were written
     */
    public int insert(
            String editionNom, LocalDate firstDay, LocalDate lastDay, RealisedVsPlanned report, Instant frozenAt) {
        int countedDays = (int) report.days().stream()
                .filter(RealisedVsPlanned.RealisedDay::counted)
                .count();
        List<GapTotal> rows = new ArrayList<>();
        rows.add(new GapTotal(EVENT_ROW, null, report.event()));
        rows.addAll(report.byTypologie());
        return scope.writeAndReturn("Failed to freeze the realised measure", connection -> {
            try (BoundStatement insert = scope.prepare(connection, INSERT)) {
                OffsetDateTime frozen = frozenAt.atOffset(ZoneOffset.UTC);
                for (GapTotal row : rows) {
                    GapCounts counts = row.counts();
                    // Every row binds all its placeholders: addBatch rewinds the cursor.
                    insert.setString(row.key());
                    insert.setString(editionNom);
                    insert.setString(row.label());
                    insert.setObject(firstDay);
                    insert.setObject(lastDay);
                    insert.setInt(countedDays);
                    insert.setInt(counts.publishedSeats());
                    insert.setInt(counts.keptSeats());
                    insert.setInt(counts.absences());
                    insert.setInt(counts.replacements());
                    insert.setInt(counts.emptySeats());
                    insert.setInt(counts.removedSeats());
                    insert.setInt(counts.addedSeats());
                    insert.setInt(counts.publishedMinutes());
                    insert.setInt(counts.realisedMinutes());
                    insert.setInt(counts.lostMinutes());
                    insert.setObject(frozen);
                    insert.addBatch();
                }
                int written = 0;
                for (int count : insert.executeBatch()) {
                    // A driver rewriting the batch reports no count: the row went in.
                    written += count == Statement.SUCCESS_NO_INFO ? 1 : Math.max(0, count);
                }
                return written;
            }
        });
    }

    /**
     * The measure the current edition reads as its predecessor's: the edition
     * whose event ended last before {@code firstDay}, the reader's first day.
     * Editions carry no dates, so the order of the events is the only order
     * that means « previous » — the creation order would name a variant
     * duplicated last week, and a name is free text.
     */
    public PreviousEdition previous(LocalDate firstDay) {
        return scope.read("Failed to read the previous realised measure", connection -> {
            PreviousEdition entete;
            try (BoundStatement ps = scope.prepare(connection, SELECT_PREVIOUS_EVENT)) {
                ps.setObject(firstDay);
                entete = readHeader(ps);
            }
            if (entete == null) {
                return PreviousEdition.NONE;
            }
            return withRows(connection, entete);
        });
    }

    /**
     * The absence rate every other edition measured over its whole event —
     * absences over published seats; an edition that published no seat has no
     * rate and is left out.
     */
    public List<PastAbsence> pastAbsences() {
        return scope.read("Failed to read the past absence rates", connection -> {
            List<PastAbsence> taux = new ArrayList<>();
            try (BoundStatement ps = scope.prepare(connection, SELECT_OTHER_EVENTS);
                    ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int publies = rs.getInt("sieges_publies");
                    if (publies > 0) {
                        taux.add(new PastAbsence(
                                rs.getString("edition_id"),
                                rs.getString("edition_nom"),
                                (double) rs.getInt("absences") / publies));
                    }
                }
            }
            return List.copyOf(taux);
        });
    }

    private static PreviousEdition readHeader(BoundStatement ps) throws SQLException {
        try (ResultSet rs = ps.executeQuery()) {
            if (!rs.next()) {
                return null;
            }
            OffsetDateTime figeLe = rs.getObject("fige_le", OffsetDateTime.class);
            return new PreviousEdition(
                    true,
                    rs.getString("edition_id"),
                    rs.getString("edition_nom"),
                    rs.getObject("premier_jour", LocalDate.class),
                    rs.getObject("dernier_jour", LocalDate.class),
                    rs.getInt("jours_comptes"),
                    figeLe == null ? null : figeLe.toInstant(),
                    null,
                    List.of());
        }
    }

    /**
     * The rows of the edition {@code entete} names. Not scoped: that edition is
     * not the reader's, and may no longer exist.
     */
    private static PreviousEdition withRows(Connection connection, PreviousEdition entete) throws SQLException {
        GapCounts event = GapCounts.ZERO;
        List<GapTotal> byTypologie = new ArrayList<>();
        try (BoundStatement ps = BoundStatement.prepare(connection, SELECT_ROWS)) {
            ps.setString(entete.editionId());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    GapCounts counts = GapCounts.of(
                            rs.getInt("sieges_publies"),
                            rs.getInt("absences"),
                            rs.getInt("remplacements"),
                            rs.getInt("sieges_vides"),
                            rs.getInt("sieges_retires"),
                            rs.getInt("sieges_ajoutes"),
                            rs.getInt("minutes_publiees"),
                            rs.getInt("minutes_realisees"),
                            rs.getInt("minutes_perdues"));
                    String typologieId = rs.getString("typologie_id");
                    if (EVENT_ROW.equals(typologieId)) {
                        event = counts;
                    } else {
                        String nom = rs.getString("typologie_nom");
                        byTypologie.add(new GapTotal(typologieId, nom == null ? typologieId : nom, counts));
                    }
                }
            }
        }
        return new PreviousEdition(
                true,
                entete.editionId(),
                entete.editionNom(),
                entete.firstDay(),
                entete.lastDay(),
                entete.countedDays(),
                entete.frozenAt(),
                event,
                List.copyOf(byTypologie));
    }
}
