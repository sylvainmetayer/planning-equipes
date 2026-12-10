package dev.sylvain.planning.service.edition;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.Edition;
import dev.sylvain.planning.domain.EditionPhase;
import dev.sylvain.planning.service.EditionContext;
import dev.sylvain.planning.service.compte.CompteConservationService;
import dev.sylvain.planning.service.compte.CompteRepository;
import dev.sylvain.planning.service.health.InstanceHealthService;
import dev.sylvain.planning.service.health.InstanceReadiness.Check;
import dev.sylvain.planning.service.health.InstanceReadiness.State;
import dev.sylvain.planning.service.journal.ConservationJournalRepository;
import dev.sylvain.planning.service.journal.ConservationNature;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The retention sweep (ADR 0145) with both retentions set: an edition is
 * announced, then purged thirty days later; the active one, and one with no
 * timeslot, never; a deactivated account is pseudonymised, an active or a
 * recently deactivated one is not. The unset case is the default of every other
 * test of the suite: nothing in them is ever purged.
 */
@QuarkusTest
@TestProfile(RetentionSweepTest.Profil.class)
class RetentionSweepTest {

    public static class Profil implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("planning.retention.edition", "P365D", "planning.retention.account", "P730D");
        }
    }

    private static final ZoneId ZONE = ZoneId.of("Europe/Paris");

    private static final LocalDate LONG_AGO = LocalDate.of(2020, 6, 1);

    @Inject
    EditionConservationService sweep;

    @Inject
    CompteConservationService accounts;

    @Inject
    EditionService editions;

    @Inject
    EditionContext editionContext;

    @Inject
    ReferenceDataService referenceData;

    @Inject
    CompteRepository compteRepository;

    @Inject
    ConservationJournalRepository journal;

    @Inject
    InstanceHealthService health;

    @Inject
    EditionPhaseService phases;

    @Inject
    dev.sylvain.planning.testing.OwnerDataSource dataSource;

    private String editionWithTimeslotOn(LocalDate day) {
        String id = editions.create(new Edition(null, "Purge " + UUID.randomUUID(), false, null))
                .getId();
        if (day != null) {
            editionContext.executeIn(
                    id,
                    () -> referenceData.createCreneau(
                            new Creneau(null, 1, day, LocalTime.of(10, 0), LocalTime.of(12, 0))));
        }
        // Past preparation, or the edition is only signalled: the timeslot is written first, the phase freezes it.
        editionContext.executeIn(id, () -> phases.setPhase(EditionPhase.TERMINEE));
        return id;
    }

    private boolean exists(String id) {
        return editions.find(id).isPresent();
    }

    @Test
    void anExpiredEditionIsAnnouncedThenPurgedThirtyDaysLaterAndJournalled() {
        String id = editionWithTimeslotOn(LONG_AGO);
        LocalDate today = LocalDate.now(ZONE);
        try {
            var first = sweep.run(today, ZONE);
            assertThat(first.announced()).isGreaterThanOrEqualTo(1);
            assertThat(exists(id))
                    .as("announced, not purged: the notice comes first")
                    .isTrue();
            assertThat(sweep.announced(today, ZONE))
                    .extracting(a -> a.editionId())
                    .contains(id);
            assertThat(sweep.run(today, ZONE).announced())
                    .as("one notice, not one per run")
                    .isZero();

            assertThat(sweep.run(today.plusDays(29), ZONE).purged()).isZero();
            assertThat(exists(id)).isTrue();
            assertThat(sweep.run(today.plusDays(31), ZONE).purged()).isGreaterThanOrEqualTo(1);
            assertThat(exists(id)).isFalse();

            var line = journal.recent(50).stream()
                    .filter(l -> id.equals(l.objetId()))
                    .findFirst()
                    .orElseThrow();
            assertThat(line.nature()).isEqualTo(ConservationNature.EDITION_PURGEE.name());
            assertThat(line.nombreObjets()).isPositive();
            assertThat(line.detail()).contains("\"creneau\": 1");
            assertThat(line.compteId()).isNull();
        } finally {
            if (exists(id)) {
                editions.delete(id);
            }
        }
    }

    @Test
    void anEditionStillInPreparationIsNeverPurged() {
        String id = editions.create(new Edition(null, "Prepa " + UUID.randomUUID(), false, null))
                .getId();
        editionContext.executeIn(
                id,
                () -> referenceData.createCreneau(
                        new Creneau(null, 1, LONG_AGO, LocalTime.of(10, 0), LocalTime.of(12, 0))));
        try {
            LocalDate later = LocalDate.now(ZONE).plusYears(1);
            sweep.run(later, ZONE);
            sweep.run(later.plusDays(31), ZONE);
            assertThat(exists(id)).isTrue();
            assertThat(sweep.announced(later, ZONE))
                    .extracting(a -> a.editionId())
                    .doesNotContain(id);
        } finally {
            editions.delete(id);
        }
    }

    @Test
    void thePurgeRunsOnAPlainThreadWithoutARequestContext() throws Exception {
        String id = editionWithTimeslotOn(LONG_AGO);
        LocalDate today = LocalDate.now(ZONE);
        try {
            sweep.run(today, ZONE);
            int purged = java.util.concurrent.CompletableFuture.supplyAsync(
                            () -> sweep.run(today.plusDays(31), ZONE).purged())
                    .get();
            assertThat(purged).isGreaterThanOrEqualTo(1);
            assertThat(exists(id)).isFalse();
        } finally {
            if (exists(id)) {
                editions.delete(id);
            }
        }
    }

    @Test
    void anEditionWithoutTimeslotHasNoDateAndIsNeverPurged() {
        String id = editionWithTimeslotOn(null);
        try {
            sweep.run(LocalDate.now(ZONE).plusYears(50), ZONE);
            assertThat(exists(id)).isTrue();
            assertThat(sweep.announced(LocalDate.now(ZONE).plusYears(50), ZONE))
                    .extracting(a -> a.editionId())
                    .doesNotContain(id);
        } finally {
            editions.delete(id);
        }
    }

    @Test
    void theActiveEditionIsNeverPurgedWhateverItsDates() {
        String active = editionContext.activeEditionId().orElseThrow();
        Long creneau = editionContext.executeIn(
                active,
                () -> referenceData
                        .createCreneau(new Creneau(null, 1, LONG_AGO, LocalTime.of(10, 0), LocalTime.of(12, 0)))
                        .getId());
        try {
            LocalDate farFuture = LocalDate.now(ZONE).plusYears(50);
            sweep.run(farFuture, ZONE);
            sweep.run(farFuture.plusDays(31), ZONE);
            assertThat(exists(active)).isTrue();
            assertThat(sweep.announced(farFuture, ZONE))
                    .extracting(a -> a.editionId())
                    .doesNotContain(active);
        } finally {
            editionContext.executeIn(active, () -> {
                referenceData.deleteCreneau(creneau);
                return null;
            });
        }
    }

    @Test
    void theReadinessCardSaysWhatIsAnnouncedAndWhenWithoutAnyPerson() {
        String id = editionWithTimeslotOn(LONG_AGO);
        try {
            var lines = health.lines();
            assertThat(lines)
                    .filteredOn(l -> l.code().equals(Check.RETENTION_CONFIGURED.name()))
                    .singleElement()
                    .satisfies(l -> assertThat(l.etat()).isEqualTo(State.OK));
            assertThat(lines)
                    .filteredOn(l -> l.code().equals(Check.PURGE_ANNOUNCED.name()))
                    .singleElement()
                    .satisfies(l -> {
                        assertThat(l.etat()).isEqualTo(State.ATTENTION);
                        assertThat(l.compte()).isPositive();
                        assertThat(l.detail())
                                .contains(editions.find(id).orElseThrow().getNom());
                    });
        } finally {
            editions.delete(id);
        }
    }

    @Test
    void aDeactivatedAccountPastItsRetentionIsPseudonymisedAndTheOthersAreLeftAlone() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String old = "ret-old-" + suffix;
        String recent = "ret-recent-" + suffix;
        String active = "ret-active-" + suffix;
        compteRepository.insertIfAbsent(old, old + "@example.org", "Ancienne Personne");
        compteRepository.insertIfAbsent(recent, recent + "@example.org", "Récente Personne");
        compteRepository.insertIfAbsent(active, active + "@example.org", "Active Personne");
        withSecondFactor(old);
        compteRepository.setDeactivated(old, Instant.now().minusSeconds(3L * 365 * 86400), "systeme");
        compteRepository.setDeactivated(recent, Instant.now().minusSeconds(30L * 86400), "systeme");

        assertThat(accounts.run(Instant.now())).isGreaterThanOrEqualTo(1);
        assertThat(secondFactorRows(old))
                .as("second factor erased with the identity")
                .isZero();

        var pseudonymised = compteRepository.findById(old).orElseThrow();
        assertThat(pseudonymised.email()).isEqualTo("efface-" + old + "@invalide");
        assertThat(pseudonymised.nom()).isNull();
        assertThat(pseudonymised.desactiveLe()).as("the row and its date stay").isNotNull();
        assertThat(compteRepository.findById(recent).orElseThrow().email()).isEqualTo(recent + "@example.org");
        assertThat(compteRepository.findById(active).orElseThrow().nom()).isEqualTo("Active Personne");
        assertThat(accounts.run(Instant.now()))
                .as("already pseudonymised: nothing to do twice")
                .isZero();
        assertThat(journal.recent(50)).anySatisfy(l -> {
            assertThat(l.nature()).isEqualTo(ConservationNature.COMPTE_PSEUDONYMISE.name());
            assertThat(l.detail()).isNull();
        });
    }

    private void withSecondFactor(String compteId) {
        try (var c = dataSource.getConnection();
                var ps = dev.sylvain.planning.service.BoundStatement.prepare(
                        c, "INSERT INTO compte_totp (compte_id, secret_chiffre, dernier_pas) VALUES (?, 'x', 0)")) {
            ps.setString(compteId);
            ps.executeUpdate();
        } catch (java.sql.SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private int secondFactorRows(String compteId) {
        try (var c = dataSource.getConnection();
                var ps = dev.sylvain.planning.service.BoundStatement.prepare(
                        c, "SELECT COUNT(*) FROM compte_totp WHERE compte_id = ?")) {
            ps.setString(compteId);
            try (var rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        } catch (java.sql.SQLException e) {
            throw new IllegalStateException(e);
        }
    }
}
