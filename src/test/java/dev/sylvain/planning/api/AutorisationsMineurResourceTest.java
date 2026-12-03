package dev.sylvain.planning.api;

import static dev.sylvain.planning.OidcTests.token;
import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;

import dev.sylvain.planning.OidcTests;
import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.Edition;
import dev.sylvain.planning.service.EditionContext;
import dev.sylvain.planning.service.compte.Compte;
import dev.sylvain.planning.service.compte.CompteService;
import dev.sylvain.planning.service.compte.RoleHabilitation;
import dev.sylvain.planning.service.edition.EditionService;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import dev.sylvain.planning.service.rh.AutorisationsMineur;
import dev.sylvain.planning.service.rh.AutorisationsMineurService;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The follow-up of the authorisations of the animateurs under 16 on the first day of the event: who is
 * concerned, the four states and their dates, the stamp precondition, and what a lecteur may do.
 */
@QuarkusTest
@TestProfile(OidcTests.Profil.class)
class AutorisationsMineurResourceTest {

    private static final LocalDate FIRST_DAY = LocalDate.now().plusDays(30);

    @Inject
    CompteService comptes;

    @Inject
    AutorisationsMineurService authorisations;

    @Inject
    ReferenceDataService referenceData;

    @Inject
    EditionContext editionContext;

    @Inject
    EditionService editionService;

    private String edition;
    private String under16;
    private String turns16DuringEvent;
    private String sixteen;

    @BeforeEach
    void seed() {
        edition = editionService
                .create(new Edition(null, "AUT-" + UUID.randomUUID(), false, null))
                .getId();
        editionContext.executeIn(edition, () -> {
            under16 = referenceData
                    .createAnimateur(new Animateur(null, "Zoe", "Quinze", FIRST_DAY.minusYears(15), false))
                    .getId();
            // Turns 16 the second day of the event: still concerned, the reading is the first day.
            turns16DuringEvent = referenceData
                    .createAnimateur(new Animateur(
                            null, "Luc", "Presque", FIRST_DAY.minusYears(16).plusDays(1), false))
                    .getId();
            sixteen = referenceData
                    .createAnimateur(new Animateur(null, "Ana", "Seize", FIRST_DAY.minusYears(16), false))
                    .getId();
            return null;
        });
    }

    @AfterEach
    void clean() {
        editionService.delete(edition);
    }

    private String admin() {
        String email = "aut-" + UUID.randomUUID() + "@example.org";
        Compte compte = comptes.create(email, null);
        comptes.grant(compte.id(), RoleHabilitation.ADMIN, null, null);
        return token("s-" + UUID.randomUUID(), email, true);
    }

    private String lecteur() {
        String email = "aut-" + UUID.randomUUID() + "@example.org";
        Compte compte = comptes.create(email, null);
        comptes.grant(compte.id(), RoleHabilitation.LECTEUR, edition, null);
        return token("s-" + UUID.randomUUID(), email, true);
    }

    private void addTimeslot(LocalDate day) {
        editionContext.executeIn(
                edition,
                () -> referenceData.createCreneau(new Creneau(null, 0, day, LocalTime.of(9, 0), LocalTime.of(12, 0))));
    }

    @Test
    void nobodyIsConcernedWhileTheEditionHasNoTimeslotAndWritingIsRefused() {
        assertThat(editionContext
                        .executeIn(edition, () -> authorisations.of(under16))
                        .concerne())
                .isFalse();
        assertThat(editionContext.executeIn(edition, authorisations::missingCount))
                .isZero();
        given().header("X-Edition-Id", edition)
                .header("Authorization", admin())
                .contentType("application/json")
                .body(Map.of("etat", "RECUE", "date", "2026-01-02"))
                .put("/api/animateurs/" + under16 + "/autorisations/INSPECTION_TRAVAIL")
                .then()
                .statusCode(400);
    }

    @Test
    void onlyAnimateursUnder16OnTheFirstDayAreConcernedAndTheDefaultIsToAsk() {
        addTimeslot(FIRST_DAY);
        addTimeslot(FIRST_DAY.plusDays(1));
        assertThat(editionContext.executeIn(edition, () -> authorisations.of(under16)))
                .satisfies(a -> {
                    assertThat(a.concerne()).isTrue();
                    assertThat(a.autorisations())
                            .extracting(AutorisationsMineur.Autorisation::etat)
                            .containsExactly(AutorisationsMineur.Etat.A_DEMANDER, AutorisationsMineur.Etat.A_DEMANDER);
                });
        assertThat(editionContext
                        .executeIn(edition, () -> authorisations.of(turns16DuringEvent))
                        .concerne())
                .isTrue();
        assertThat(editionContext
                        .executeIn(edition, () -> authorisations.of(sixteen))
                        .concerne())
                .isFalse();
        // Two concerned people, two authorisations each, nothing obtained yet.
        assertThat(editionContext.executeIn(edition, authorisations::missingCount))
                .isEqualTo(4);
    }

    @Test
    void theFourStatesCountAsMissingOrNotAndADatedStateNeedsItsDate() {
        addTimeslot(FIRST_DAY);
        String path = "/api/animateurs/" + under16 + "/autorisations/INSPECTION_TRAVAIL";
        String token = admin();
        // « demandée » without a date is refused.
        given().header("X-Edition-Id", edition)
                .header("Authorization", token)
                .contentType("application/json")
                .body(Map.of("etat", "DEMANDEE"))
                .put(path)
                .then()
                .statusCode(400);
        String stamp = given().header("X-Edition-Id", edition)
                .header("Authorization", token)
                .contentType("application/json")
                .body(Map.of("etat", "DEMANDEE", "date", "2026-03-01"))
                .put(path)
                .then()
                .statusCode(200)
                .body("etat", equalTo("DEMANDEE"))
                .body("date", equalTo("2026-03-01"))
                .extract()
                .path("modifieLe");
        // Still missing: asked is not obtained.
        assertThat(editionContext.executeIn(edition, authorisations::missingCount))
                .isEqualTo(4);
        // A stale stamp is refused, the right one lands.
        given().header("X-Edition-Id", edition)
                .header("Authorization", token)
                .contentType("application/json")
                .body(Map.of("etat", "RECUE", "date", "2026-03-05"))
                .put(path)
                .then()
                .statusCode(409);
        given().header("X-Edition-Id", edition)
                .header("Authorization", token)
                .contentType("application/json")
                .body(Map.of("etat", "RECUE", "date", "2026-03-05", "modifieLe", stamp))
                .put(path)
                .then()
                .statusCode(200)
                .body("etat", equalTo("RECUE"));
        assertThat(editionContext.executeIn(edition, authorisations::missingCount))
                .isEqualTo(3);
        // « sans objet » is not missing either, and carries no date.
        given().header("X-Edition-Id", edition)
                .header("Authorization", token)
                .contentType("application/json")
                .body(Map.of("etat", "SANS_OBJET", "date", "2026-03-05"))
                .put("/api/animateurs/" + under16 + "/autorisations/REPRESENTANT_LEGAL")
                .then()
                .statusCode(200)
                .body("date", org.hamcrest.Matchers.nullValue());
        assertThat(editionContext.executeIn(edition, authorisations::missingCount))
                .isEqualTo(2);
        assertThat(editionContext.executeIn(edition, () -> authorisations.missing(Set.of(under16))))
                .isEmpty();
    }

    @Test
    void aLecteurNeitherReadsNorWritesAndAnUnknownAnimateurIsNotFound() {
        addTimeslot(FIRST_DAY);
        String reader = lecteur();
        given().header("X-Edition-Id", edition)
                .header("Authorization", reader)
                .get("/api/animateurs/" + under16 + "/autorisations")
                .then()
                .statusCode(403);
        given().header("X-Edition-Id", edition)
                .header("Authorization", reader)
                .contentType("application/json")
                .body(Map.of("etat", "SANS_OBJET"))
                .put("/api/animateurs/" + under16 + "/autorisations/INSPECTION_TRAVAIL")
                .then()
                .statusCode(403);
        given().header("X-Edition-Id", edition)
                .header("Authorization", admin())
                .get("/api/animateurs/inconnu/autorisations")
                .then()
                .statusCode(404);
    }

    @Test
    void aFutureDateIsRefused() {
        addTimeslot(FIRST_DAY);
        given().header("X-Edition-Id", edition)
                .header("Authorization", admin())
                .contentType("application/json")
                .body(Map.of(
                        "etat", "RECUE", "date", LocalDate.now().plusDays(1).toString()))
                .put("/api/animateurs/" + under16 + "/autorisations/INSPECTION_TRAVAIL")
                .then()
                .statusCode(400);
    }

    @Test
    void aStampForARowThatIsGoneIsStaleAndDoesNotResurrectIt() {
        addTimeslot(FIRST_DAY);
        String path = "/api/animateurs/" + under16 + "/autorisations/INSPECTION_TRAVAIL";
        String token = admin();
        String stamp = given().header("X-Edition-Id", edition)
                .header("Authorization", token)
                .contentType("application/json")
                .body(Map.of("etat", "RECUE", "date", "2026-03-01"))
                .put(path)
                .then()
                .statusCode(200)
                .extract()
                .path("modifieLe");
        // Somebody puts the line back to « à demander »: the row is deleted.
        given().header("X-Edition-Id", edition)
                .header("Authorization", token)
                .contentType("application/json")
                .body(Map.of("etat", "A_DEMANDER", "modifieLe", stamp))
                .put(path)
                .then()
                .statusCode(200);
        given().header("X-Edition-Id", edition)
                .header("Authorization", token)
                .contentType("application/json")
                .body(Map.of("etat", "RECUE", "date", "2026-03-05", "modifieLe", stamp))
                .put(path)
                .then()
                .statusCode(409);
        assertThat(editionContext
                        .executeIn(edition, () -> authorisations.of(under16))
                        .autorisations()
                        .getFirst()
                        .etat())
                .isEqualTo(AutorisationsMineur.Etat.A_DEMANDER);
    }

    @Test
    void aRowOfSomebodyNoLongerConcernedCanStillBePutBackToAsk() {
        addTimeslot(FIRST_DAY);
        String path = "/api/animateurs/" + under16 + "/autorisations/INSPECTION_TRAVAIL";
        String token = admin();
        String stamp = given().header("X-Edition-Id", edition)
                .header("Authorization", token)
                .contentType("application/json")
                .body(Map.of("etat", "RECUE", "date", "2026-03-01"))
                .put(path)
                .then()
                .statusCode(200)
                .extract()
                .path("modifieLe");
        // A corrected birth date makes the person no longer concerned: writing a state is refused, deleting is not.
        editionContext.executeIn(edition, () -> {
            Animateur fiche = referenceData.findAnimateur(under16).orElseThrow();
            fiche.setDateNaissance(FIRST_DAY.minusYears(20));
            return referenceData.writeAnimateur(under16, fiche);
        });
        given().header("X-Edition-Id", edition)
                .header("Authorization", token)
                .contentType("application/json")
                .body(Map.of("etat", "SANS_OBJET"))
                .put(path)
                .then()
                .statusCode(400);
        given().header("X-Edition-Id", edition)
                .header("Authorization", token)
                .contentType("application/json")
                .body(Map.of("etat", "A_DEMANDER", "modifieLe", stamp))
                .put(path)
                .then()
                .statusCode(200);
    }
}
