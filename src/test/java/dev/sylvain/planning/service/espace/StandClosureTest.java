package dev.sylvain.planning.service.espace;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import dev.sylvain.planning.config.DevMode;
import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.ModeHoraire;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.analyse.RealisedVsPlannedService;
import dev.sylvain.planning.service.espace.StandClosureService.ClosureOutcome;
import dev.sylvain.planning.service.espace.StandClosureService.ClosureRequest;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import dev.sylvain.planning.service.solve.PlanningPersistenceService;
import dev.sylvain.planning.service.solve.SolverJobService;
import io.quarkus.test.junit.QuarkusMock;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * « Fermer maintenant »: what closing a stand at a given minute does to the
 * persisted plan and to the stand's hours, read from the clock of the
 * instance — frozen here, never the machine's.
 *
 * <p>One stand under test with a seat in each of the three timeslots of the
 * day (over, under way, ahead at 15:00), a second seat in the timeslot under
 * way that nobody holds, and a second stand that must not move.</p>
 */
@QuarkusTest
class StandClosureTest {

    private static final LocalDate JOUR = LocalDate.of(2030, 9, 3);

    private static final long MATIN = 9711L;

    private static final long APRES_MIDI = 9712L;

    private static final long SOIR = 9713L;

    private static final String REASON = "Orage";

    /** A server launched with {@code quarkus:dev}, as far as the clock's guard can tell. */
    private static final class DevModeActif extends DevMode {
        @Override
        public boolean isActive() {
            return true;
        }
    }

    @Inject
    StandClosureService service;

    @Inject
    ReferenceDataService referenceData;

    @Inject
    PlanningPersistenceService persistence;

    @Inject
    JourJClock clock;

    @Inject
    dev.sylvain.planning.service.JdbcEditionScope scope;

    @Inject
    RealisedVsPlannedService realised;

    @Inject
    SolverJobService solverJobs;

    private Stand closed;

    private Stand other;

    private Animateur a1;

    private Animateur a2;

    private Animateur a3;

    @BeforeEach
    void aPlanOnAFrozenClock() {
        QuarkusMock.installMockForType(new DevModeActif(), DevMode.class);
        closed = new Stand("CLO-S1", "Stand fermé", Set.of(), 1, 1, false);
        other = new Stand("CLO-S2", "Stand voisin", Set.of(), 1, 1, false);
        a1 = animateur("CLO-A1", "Alice", "0600000001");
        a2 = animateur("CLO-A2", "Bruno", "0600000002");
        a3 = animateur("CLO-A3", "Chloé", null);
        Creneau matin = new Creneau(MATIN, 1, JOUR, LocalTime.of(9, 0), LocalTime.of(12, 0));
        Creneau apresMidi = new Creneau(APRES_MIDI, 1, JOUR, LocalTime.of(14, 0), LocalTime.of(17, 0));
        Creneau soir = new Creneau(SOIR, 1, JOUR, LocalTime.of(17, 30), LocalTime.of(19, 0));
        List<PosteAffectation> postes = List.of(
                poste("CLO-P1", closed, matin, a1),
                poste("CLO-P2", closed, apresMidi, a2),
                poste("CLO-P3", closed, soir, a3),
                poste("CLO-P4", closed, apresMidi, null),
                poste("CLO-P5", other, apresMidi, a1));
        persistence.persist(new PlanningEvenement(JOUR, List.of(a1, a2, a3), postes));
        // The plan's write does not carry the phone: it is a fiche's, written as the fiche is.
        referenceData.updateAnimateur("CLO-A2", a2);
    }

    @AfterEach
    void handTheClockBack() {
        scope.write("Failed to clean", connection -> {
            try (var ps = scope.prepareScoped(connection, "DELETE FROM fermeture_stand_liberee WHERE edition_id = ?")) {
                ps.executeUpdate();
            }
        });
        clock.setMocked(null, null);
        persistence.persist(new PlanningEvenement(JOUR, List.of(), List.of()));
        referenceData.deleteStand("CLO-S1");
        referenceData.deleteStand("CLO-S2");
        referenceData.deleteCreneaux(List.of(MATIN, APRES_MIDI, SOIR));
        List.of("CLO-A1", "CLO-A2", "CLO-A3").forEach(referenceData::deleteAnimateur);
    }

    @Test
    void closingAtThreeCutsTheSeatUnderWayRemovesTheOnesAheadAndKeepsWhatWasHeld() {
        clock.setMocked(JOUR, LocalTime.of(15, 0));

        ClosureOutcome outcome = service.close(new ClosureRequest(List.of("CLO-S1"), REASON));

        assertThat(outcome.date()).isEqualTo(JOUR);
        assertThat(outcome.since()).isEqualTo(LocalTime.of(15, 0));
        assertThat(outcome.stands()).singleElement().satisfies(stand -> {
            assertThat(stand.seatsRemoved()).isEqualTo(2); // the evening seat and the empty one under way
            assertThat(stand.seatsCut()).isEqualTo(1);
        });
        Map<String, PosteAffectation> plan = seats();
        // The morning is over: still held, untouched. The neighbour is untouched too.
        assertThat(plan.get("CLO-P1").getAnimateur().getId()).isEqualTo("CLO-A1");
        assertThat(plan.get("CLO-P1").getHeureFinEffective()).isNull();
        assertThat(plan.get("CLO-P5").getAnimateur().getId()).isEqualTo("CLO-A1");
        // The seat under way is cut at the minute and stays its holder's.
        assertThat(plan.get("CLO-P2").getAnimateur().getId()).isEqualTo("CLO-A2");
        assertThat(plan.get("CLO-P2").heureFinEffectif()).isEqualTo(LocalTime.of(15, 0));
        // Ahead, and empty under way: gone.
        assertThat(plan).doesNotContainKeys("CLO-P3", "CLO-P4");
        // Whoever lost a seat is listed, once, with the way to call them.
        assertThat(outcome.freed()).extracting(person -> person.animateurId()).containsExactly("CLO-A2", "CLO-A3");
        assertThat(outcome.freed())
                .filteredOn(person -> person.animateurId().equals("CLO-A2"))
                .singleElement()
                .satisfies(person -> assertThat(person.telephone()).isEqualTo("0600000002"));
        assertThat(outcome.freed())
                .extracting(person -> person.standNames())
                .allSatisfy(names -> assertThat(names).containsExactly("Stand fermé"));
        // The stand carries the closure, with its reason, until the end of the day.
        assertThat(service.listClosures()).singleElement().satisfies(closure -> {
            assertThat(closure.standId()).isEqualTo("CLO-S1");
            assertThat(closure.since()).isEqualTo(LocalTime.of(15, 0));
            assertThat(closure.reason()).isEqualTo(REASON);
        });
        assertThat(referenceData.listStands().stream()
                        .filter(stand -> stand.getId().equals("CLO-S1"))
                        .findFirst()
                        .orElseThrow()
                        .getPlages())
                .singleElement()
                .satisfies(plage -> {
                    assertThat(plage.getMode()).isEqualTo(ModeHoraire.FERMETURE);
                    assertThat(plage.getDate()).isEqualTo(JOUR);
                    assertThat(plage.getHeureDebut()).isEqualTo(LocalTime.of(15, 0));
                    assertThat(plage.getHeureFin()).isNull();
                });
    }

    /** Between two timeslots, nothing is under way: the morning stays, everything after goes. */
    @Test
    void closingBetweenTwoTimeslotsCutsNothing() {
        clock.setMocked(JOUR, LocalTime.of(13, 0));

        ClosureOutcome outcome = service.close(new ClosureRequest(List.of("CLO-S1"), REASON));

        assertThat(outcome.stands().getFirst().seatsCut()).isZero();
        assertThat(outcome.stands().getFirst().seatsRemoved()).isEqualTo(3);
        assertThat(seats()).containsOnlyKeys("CLO-P1", "CLO-P5");
    }

    /** The instance's clock decides « now », whatever the machine's. */
    @Test
    void theMinuteComesFromTheInstanceClock() {
        clock.setMocked(JOUR, LocalTime.of(10, 41));

        ClosureOutcome outcome = service.close(new ClosureRequest(List.of("CLO-S1"), REASON));

        assertThat(outcome.since()).isEqualTo(LocalTime.of(10, 41));
        assertThat(seats().get("CLO-P1").heureFinEffectif()).isEqualTo(LocalTime.of(10, 41));
    }

    /** Réalisé vs planifié names the closure's reason on the stand's day, and counts nobody absent for it. */
    @Test
    void theRealisedDetailSaysWhyTheStandWasClosed() {
        clock.setMocked(JOUR, LocalTime.of(15, 0));
        service.close(new ClosureRequest(List.of("CLO-S1"), REASON));

        assertThat(realised.detail(JOUR, "CLO-S1").closureReason()).isEqualTo(REASON);
        assertThat(realised.detail(JOUR, "CLO-S2").closureReason()).isNull();
        assertThat(realised.detail(JOUR, "CLO-S1").counts().absences()).isZero();
    }

    /** The list of the freed outlives the screen: the server reads it back, by ids, and lifting forgets it. */
    @Test
    void theFreedListSurvivesAReloadAndALiftForgetsIt() {
        clock.setMocked(JOUR, LocalTime.of(15, 0));
        service.close(new ClosureRequest(List.of("CLO-S1"), REASON));

        var state = service.listState();
        assertThat(state.closures()).hasSize(1);
        assertThat(state.freed()).extracting(person -> person.animateurId()).containsExactly("CLO-A2", "CLO-A3");
        assertThat(state.freed().getFirst().telephone()).isEqualTo("0600000002");

        service.lift("CLO-S1");

        assertThat(service.listState().freed()).isEmpty();
    }

    /** What the documents read: the hours each person lost, by ids; nothing for the others, nothing once lifted. */
    @Test
    void lostSeatsOfReadsWhatTheClosureKeptAndForgetsItOnLift() {
        clock.setMocked(JOUR, LocalTime.of(15, 0));
        service.close(new ClosureRequest(List.of("CLO-S1"), REASON));

        assertThat(service.findLostSeats("CLO-A3"))
                .containsExactly(
                        new StandClosureService.LostSeat(JOUR, "CLO-S1", LocalTime.of(17, 30), LocalTime.of(19, 0)));
        assertThat(service.findLostSeats("CLO-A2"))
                .containsExactly(
                        new StandClosureService.LostSeat(JOUR, "CLO-S1", LocalTime.of(15, 0), LocalTime.of(17, 0)));
        assertThat(service.findLostSeats("CLO-A1")).isEmpty();
        var notes = StandClosureService.lostSeatNotes(
                service.findLostSeats("CLO-A3"),
                referenceData.listStands().stream().collect(java.util.stream.Collectors.toMap(Stand::getId, st -> st)),
                List.of());
        assertThat(notes)
                .singleElement()
                .satisfies(
                        note -> assertThat(note.sentence())
                                .isEqualTo(
                                        "Stand fermé fermé depuis 15 h 00 — Orage : votre poste de 17 h 30 à 19 h 00 n'a plus lieu"));

        service.lift("CLO-S1");

        assertThat(service.findLostSeats("CLO-A3")).isEmpty();
    }

    /** « Replacée » is read from the plan: once somebody freed holds a seat elsewhere, the list says where. */
    @Test
    void aFreedPersonSeatedElsewhereIsMarkedPlacedAndTheOthersComeFirst() {
        clock.setMocked(JOUR, LocalTime.of(15, 0));
        service.close(new ClosureRequest(List.of("CLO-S1"), REASON));
        assertThat(service.listState().freed())
                .extracting(person -> person.replaced())
                .containsOnlyNulls();

        // A3 takes the seat of the neighbour stand in the evening timeslot.
        Creneau soir = new Creneau(SOIR, 1, JOUR, LocalTime.of(17, 30), LocalTime.of(19, 0));
        PosteAffectation nouveau = poste("CLO-P6", other, soir, a3);
        List<PosteAffectation> postes =
                new java.util.ArrayList<>(persistence.loadPersistedPlanning().getPostes());
        postes.add(nouveau);
        persistence.persist(new PlanningEvenement(JOUR, List.of(a1, a2, a3), postes));

        var freed = service.listState().freed();
        assertThat(freed).extracting(person -> person.animateurId()).containsExactly("CLO-A2", "CLO-A3");
        assertThat(freed.get(0).replaced()).isNull();
        assertThat(freed.get(1).replaced()).satisfies(placed -> {
            assertThat(placed.standName()).isEqualTo("Stand voisin");
            assertThat(placed.from()).isEqualTo(LocalTime.of(17, 30));
            assertThat(placed.to()).isEqualTo(LocalTime.of(19, 0));
        });
    }

    /** Another timeslot the same morning, or one held before the closure, is not a replacement of the lost hours. */
    @Test
    void aSeatElsewhereOutsideTheLostHoursDoesNotMakeThemPlaced() {
        clock.setMocked(JOUR, LocalTime.of(15, 0));
        service.close(new ClosureRequest(List.of("CLO-S1"), REASON));

        // A2 lost 15:00-17:00 on the closed stand; the morning on the neighbour stand is another matter.
        Creneau matin = new Creneau(MATIN, 1, JOUR, LocalTime.of(9, 0), LocalTime.of(12, 0));
        List<PosteAffectation> postes =
                new java.util.ArrayList<>(persistence.loadPersistedPlanning().getPostes());
        postes.add(poste("CLO-P7", other, matin, a2));
        persistence.persist(new PlanningEvenement(JOUR, List.of(a1, a2, a3), postes));

        assertThat(service.listState().freed())
                .filteredOn(person -> person.animateurId().equals("CLO-A2"))
                .singleElement()
                .satisfies(person -> assertThat(person.replaced()).isNull());

        // Seated on the lost hours, elsewhere: placed.
        Creneau apresMidi = new Creneau(APRES_MIDI, 1, JOUR, LocalTime.of(14, 0), LocalTime.of(17, 0));
        postes.add(poste("CLO-P8", other, apresMidi, a2));
        persistence.persist(new PlanningEvenement(JOUR, List.of(a1, a2, a3), postes));

        assertThat(service.listState().freed())
                .filteredOn(person -> person.animateurId().equals("CLO-A2"))
                .singleElement()
                .satisfies(person -> assertThat(person.replaced().standName()).isEqualTo("Stand voisin"));
    }

    @Test
    void liftingReopensTheStandWithoutGivingTheSeatsBack() {
        clock.setMocked(JOUR, LocalTime.of(15, 0));
        service.close(new ClosureRequest(List.of("CLO-S1"), REASON));

        service.lift("CLO-S1");

        assertThat(service.listClosures()).isEmpty();
        assertThat(seats()).doesNotContainKeys("CLO-P3", "CLO-P4");
        assertThatThrownBy(() -> service.lift("CLO-S1")).isInstanceOf(BusinessError.NotFound.class);
    }

    @Test
    void aLockedSeatRefusesTheWholeGestureAndNamesNobody() {
        clock.setMocked(JOUR, LocalTime.of(15, 0));
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(Map.of("type", "JOUR", "jour", JOUR.toString(), "raison", "journée figée"))
                .when()
                .post("/api/verrouillages")
                .then()
                .statusCode(200);
        try {
            assertThatThrownBy(() -> service.close(new ClosureRequest(List.of("CLO-S1"), REASON)))
                    .isInstanceOf(BusinessError.Invalid.class)
                    .hasMessageContaining("verrouillés")
                    .hasMessageContaining("Stand fermé")
                    .message()
                    .doesNotContain("Alice", "Bruno", "Chloé", "CLO-A");
            assertThat(seats()).containsKeys("CLO-P2", "CLO-P3", "CLO-P4");
            assertThat(service.listClosures()).isEmpty();
        } finally {
            given().header("X-Edition-Id", "E1")
                    .when()
                    .get("/api/verrouillages")
                    .then()
                    .extract()
                    .jsonPath()
                    .getList("id", String.class)
                    .forEach(id -> given().header("X-Edition-Id", "E1").when().delete("/api/verrouillages/" + id));
        }
    }

    @Test
    void aRunningSolveRefusesTheClosureAndLeavesEverythingAsItWas() {
        clock.setMocked(JOUR, LocalTime.of(15, 0));
        String jobId = null;
        try {
            await().atMost(Duration.ofSeconds(120))
                    .until(() -> solverJobs.findActive().isEmpty());
            PlanningEvenement probleme = persistence.loadPersistedPlanning();
            jobId = solverJobs.submitSolve(probleme, 60L).getId();

            assertThatThrownBy(() -> service.close(new ClosureRequest(List.of("CLO-S1"), REASON)))
                    .isInstanceOf(SolverJobService.SolverBusyException.class);
            assertThatThrownBy(() -> service.lift("CLO-S1")).isInstanceOf(SolverJobService.SolverBusyException.class);
            assertThat(seats()).containsKeys("CLO-P2", "CLO-P3", "CLO-P4");
            assertThat(service.listClosures()).isEmpty();
        } finally {
            if (jobId != null) {
                solverJobs.cancel(jobId);
            }
            await().atMost(Duration.ofSeconds(120))
                    .until(() -> solverJobs.findActive().isEmpty());
            persistence.persist(new PlanningEvenement(JOUR, List.of(a1, a2, a3), List.of()));
        }
    }

    @Test
    void aMissingReasonOrStandIsRefusedBeforeAnyWrite() {
        clock.setMocked(JOUR, LocalTime.of(15, 0));

        assertThatThrownBy(() -> service.close(new ClosureRequest(List.of("CLO-S1"), "  ")))
                .isInstanceOf(BusinessError.Invalid.class);
        assertThatThrownBy(() -> service.close(new ClosureRequest(List.of(), REASON)))
                .isInstanceOf(BusinessError.Invalid.class);
        assertThatThrownBy(() -> service.close(new ClosureRequest(List.of("INCONNU"), REASON)))
                .isInstanceOf(BusinessError.Invalid.class);
        assertThat(seats()).containsKeys("CLO-P2", "CLO-P3", "CLO-P4");
    }

    @Test
    void aTooLongReasonAndAnUnclosedOrUnknownStandAreRefused() {
        clock.setMocked(JOUR, LocalTime.of(15, 0));

        assertThatThrownBy(() -> service.close(new ClosureRequest(List.of("CLO-S1"), "x".repeat(256))))
                .isInstanceOf(BusinessError.Invalid.class)
                .hasMessageContaining("trop longue");
        assertThatThrownBy(() -> service.close(null)).isInstanceOf(BusinessError.Invalid.class);
        assertThatThrownBy(() -> service.lift("CLO-S1"))
                .isInstanceOf(BusinessError.NotFound.class)
                .hasMessageContaining("n'est pas fermé");
        assertThatThrownBy(() -> service.lift("INCONNU")).isInstanceOf(BusinessError.NotFound.class);
        assertThat(seats()).containsKeys("CLO-P2", "CLO-P3", "CLO-P4");
    }

    @Test
    void aStandAlreadyClosedForTheDayIsRefused() {
        clock.setMocked(JOUR, LocalTime.of(15, 0));
        service.close(new ClosureRequest(List.of("CLO-S1"), REASON));

        clock.setMocked(JOUR, LocalTime.of(16, 0));
        assertThatThrownBy(() -> service.close(new ClosureRequest(List.of("CLO-S1"), "Encore")))
                .isInstanceOf(BusinessError.Invalid.class)
                .hasMessageContaining("déjà fermé");
    }

    /** What the plan holds now, by seat id. */
    private Map<String, PosteAffectation> seats() {
        return persistence.loadPersistedPlanning().getPostes().stream()
                .collect(java.util.stream.Collectors.toMap(PosteAffectation::getId, poste -> poste));
    }

    private static Animateur animateur(String id, String prenom, String telephone) {
        Animateur animateur = new Animateur(id, prenom, "Nom", LocalDate.of(1990, 1, 1), false);
        animateur.setTelephone(telephone);
        return animateur;
    }

    private static PosteAffectation poste(String id, Stand stand, Creneau creneau, Animateur animateur) {
        PosteAffectation poste = new PosteAffectation(id, stand, creneau);
        poste.setAnimateur(animateur);
        return poste;
    }
}
