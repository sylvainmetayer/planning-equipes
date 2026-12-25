package dev.sylvain.planning.service;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.service.analyse.FeasibilityAnalyzer.FeasibilityReport;
import dev.sylvain.planning.service.analyse.FeasibilityService;
import dev.sylvain.planning.service.analyse.PlanningDiagnosticService.PlanningDiagnostic;
import dev.sylvain.planning.service.espace.JourJClock;
import dev.sylvain.planning.service.referentiel.CoherenceReferentielService;
import dev.sylvain.planning.service.referentiel.CoherenceReferentielService.CoherenceReport;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import dev.sylvain.planning.service.solve.ConstraintAnalysisStore;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The coherence checklist and the feasibility check are kept while nothing
 * moved, and never served once something did: one test per family of what
 * they are computed from — a referential write through its service, a write
 * no service marks (the plan, a consigne, a closure, an import all reach the
 * database the same way), the simulated clock, and the analysis held in
 * memory. The caller's narrowing is {@code LecteurCanariTest}'s, over the
 * same cache.
 */
@QuarkusTest
@TestProfile(EditionReadCacheTest.SimulatedClock.class)
class EditionReadCacheTest {

    /** The simulated clock is one of the families under test. */
    public static class SimulatedClock implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("planning.horloge-simulee.autorisee", "true");
        }
    }

    private static final LocalDate NAISSANCE = LocalDate.of(1990, 1, 1);

    @Inject
    EditionContext editionContext;

    @Inject
    CoherenceReferentielService coherence;

    @Inject
    FeasibilityService feasibility;

    @Inject
    ReferenceDataService referenceData;

    @Inject
    ReferenceDataChangeTracker changeTracker;

    @Inject
    JourJClock clock;

    @Inject
    ConstraintAnalysisStore analyses;

    @Inject
    dev.sylvain.planning.testing.OwnerDataSource dataSource;

    @BeforeEach
    void seedScenario() {
        given().header("X-Edition-Id", "E1").post("/api/planning/reset").then().statusCode(200);
        given().header("X-Edition-Id", "E1")
                .post("/api/reference-data/import-scenario?name=scenario.yml")
                .then()
                .statusCode(200);
    }

    @Test
    void aSecondReadWithNothingWrittenIsTheKeptResult() {
        CoherenceReport first = checklist();
        FeasibilityReport firstCheck = check();

        assertThat(checklist()).isSameAs(first);
        assertThat(check()).isSameAs(firstCheck);
    }

    @Test
    void aReferentialWriteIsSeenOnTheNextRead() {
        CoherenceReport before = checklist();
        FeasibilityReport checkBefore = check();

        // The scenario's fiches carry no phone: the line appears with the first that does.
        inE1(() -> referenceData.createAnimateur(withPhone()));

        CoherenceReport after = checklist();
        assertThat(after).isNotSameAs(before);
        assertThat(phoneLine(after)).isNotEqualTo(phoneLine(before));
        assertThat(check()).isNotSameAs(checkBefore);
    }

    /**
     * A write the referential marker never hears of — what a seat rewrite, a
     * consigne, a stand closure or an import look like to the database — is
     * seen all the same: the key is the database's snapshot, not the marker.
     */
    @Test
    void aWriteNoServiceMarksIsSeenOnTheNextRead() {
        String id = inE1(() -> referenceData.createAnimateur(withPhone()).getId());
        CoherenceReport before = checklist();
        FeasibilityReport checkBefore = check();
        Instant marked = inE1(changeTracker::lastModifiedAt);

        execute("UPDATE animateur SET telephone = NULL WHERE edition_id = 'E1' AND id = ?", id);

        Instant markedAfter = inE1(changeTracker::lastModifiedAt);
        assertThat(markedAfter).isEqualTo(marked);
        CoherenceReport after = checklist();
        assertThat(after).isNotSameAs(before);
        assertThat(phoneLine(after)).isNotEqualTo(phoneLine(before));
        assertThat(check()).isNotSameAs(checkBefore);
    }

    @Test
    void theSimulatedClockIsSeenOnTheNextRead() {
        CoherenceReport before = checklist();
        FeasibilityReport checkBefore = check();
        try {
            clock.setMocked(LocalDate.of(2031, 1, 1), null);

            assertThat(checklist()).isNotSameAs(before);
            assertThat(check()).isNotSameAs(checkBefore);
        } finally {
            clock.setMocked(null, null);
        }
    }

    @Test
    void aNewAnalysisInMemoryIsSeenOnTheNextRead() {
        CoherenceReport before = checklist();

        inE1(() -> {
            analyses.store(new PlanningDiagnostic(
                    "0hard/0medium/0soft", 0, List.of(), null, 0, List.of(), "0hard/0medium/0soft", 0, 0, List.of()));
            return null;
        });

        assertThat(checklist()).isNotSameAs(before);
        inE1(() -> {
            analyses.clear();
            return null;
        });
    }

    private static Animateur withPhone() {
        Animateur animateur = new Animateur(null, "Avec", "Telephone", NAISSANCE, false);
        animateur.setTelephone("0600000000");
        return animateur;
    }

    private static List<String> phoneLine(CoherenceReport report) {
        return report.anomalies().stream()
                .filter(issue -> CoherenceReferentielService.ANIMATEURS_SANS_TELEPHONE.equals(issue.code()))
                .map(CoherenceReferentielService.CoherenceIssue::message)
                .toList();
    }

    private CoherenceReport checklist() {
        return inE1(coherence::report);
    }

    private FeasibilityReport check() {
        return inE1(feasibility::report);
    }

    private <T> T inE1(Supplier<T> read) {
        return editionContext.executeIn("E1", read::get);
    }

    private void execute(String sql, String id) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, id);
            assertThat(statement.executeUpdate()).isEqualTo(1);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }
}
