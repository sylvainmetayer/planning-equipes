package dev.sylvain.planning.service.compte;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.service.edition.EditionRepository;
import dev.sylvain.planning.service.solve.PlanningPersistenceService;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * The authenticator-app second factor of an account whose only right is an RH one, a responsable de stand's
 * or a lecteur's, through the real security policy: it sets the factor up, signs in with it and takes it
 * off like an organiser — and gains no other route of the administration by it.
 */
@QuarkusTest
@TestProfile(TotpOtherRightsTest.Profil.class)
class TotpOtherRightsTest {

    public static class Profil implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of(
                    "quarkus.http.auth.permission.admin-api.policy", "role-gestion",
                    "quarkus.http.auth.permission.mon-compte-totp.policy", "role-compte",
                    "planning.auth.connexion.max-echecs", "1000");
        }
    }

    private static final String PASSWORD = dev.sylvain.planning.TestPasswords.LONG;
    private static final Pattern LINK = Pattern.compile("/mot-de-passe#(\\S+)");
    private static final Pattern CODE = Pattern.compile("\\b(\\d{6})\\b");

    @Inject
    CompteService comptes;

    @Inject
    CompteAccesService acces;

    @Inject
    MockMailbox mailbox;

    @Inject
    PlanningPersistenceService persistence;

    @Inject
    EditionRepository editions;

    private String edition;

    @BeforeEach
    void seed() {
        mailbox.clear();
        persistence.clearDatabase();
        Animateur ada = new Animateur("TO-A", "Ada", "Martin", LocalDate.of(1990, 1, 1), false);
        Stand stand = new Stand("TO-S1", "Buvette", Set.of(), 1, 2, false);
        Creneau creneau = new Creneau(9800L, 1, LocalDate.of(2026, 7, 13), LocalTime.of(9, 0), LocalTime.of(12, 0));
        PosteAffectation poste = new PosteAffectation("TO-P1", stand, creneau);
        poste.setAnimateur(ada);
        persistence.persist(new PlanningEvenement(LocalDate.of(2026, 7, 13), List.of(ada), List.of(poste)));
        edition = editions.activeEditionId().orElseThrow();
    }

    /** A local account holding this one right and nothing else, its password chosen. */
    private Compte account(RoleHabilitation role) {
        Compte compte = comptes.create("totp-" + UUID.randomUUID() + "@example.org", "Marie");
        if (role == RoleHabilitation.RESPONSABLE_STAND) {
            comptes.grant(compte.id(), role, edition, null, List.of("TO-S1"));
        } else if (role != null) {
            comptes.grant(compte.id(), role, edition, null);
        }
        acces.sendLink(compte.id(), true);
        var mails = mailbox.getMailsSentTo(compte.email());
        Matcher link = LINK.matcher(mails.get(mails.size() - 1).getText());
        assertThat(link.find()).isTrue();
        acces.choose(link.group(1), PASSWORD);
        mailbox.clear();
        return compte;
    }

    private Response passwordStep(Compte compte) {
        return given().contentType("application/json")
                .body(Map.of("email", compte.email(), "password", PASSWORD))
                .post("/api/auth/connexion");
    }

    private Response formPost(Compte compte, String secret) {
        return given().contentType("application/x-www-form-urlencoded")
                .formParam("j_username", compte.email())
                .formParam("j_password", secret)
                .redirects()
                .follow(false)
                .post("/api/auth/connexion/j_security_check");
    }

    private String signInByMail(Compte compte) {
        String challenge = passwordStep(compte).then().extract().path("challenge");
        var mails = mailbox.getMailsSentTo(compte.email());
        Matcher m = CODE.matcher(mails.get(mails.size() - 1).getText());
        assertThat(m.find()).isTrue();
        return formPost(compte, challenge + ":" + m.group(1)).getCookie("planning-session");
    }

    private static String codeNow(String cle) {
        return Totp.code(
                Totp.fromBase32(cle.replace("-", "")), Totp.stepAt(Instant.now().getEpochSecond()));
    }

    @ParameterizedTest
    @EnumSource(
            value = RoleHabilitation.class,
            names = {"RH", "RESPONSABLE_STAND", "LECTEUR"})
    void anAccountWithOnlyThatRightSetsUpUsesAndRemovesItsSecondFactor(RoleHabilitation role) {
        Compte compte = account(role);
        String cookie = signInByMail(compte);

        // The page's own reads, before anything is set up.
        given().cookie("planning-session", cookie)
                .get("/api/mon-compte/totp")
                .then()
                .statusCode(200)
                .body("eligible", equalTo(true))
                .body("actif", equalTo(false));

        Response begin = given().cookie("planning-session", cookie).post("/api/mon-compte/totp/enrolement");
        begin.then().statusCode(200);
        String cle = begin.path("cle");
        given().cookie("planning-session", cookie)
                .contentType("application/json")
                .body(Map.of("enrolement", begin.path("enrolement"), "code", codeNow(cle)))
                .post("/api/mon-compte/totp/activation")
                .then()
                .statusCode(200)
                .body("codes", hasSize(8));
        given().cookie("planning-session", cookie)
                .post("/api/mon-compte/totp/codes-secours")
                .then()
                .statusCode(200)
                .body("codes", hasSize(8));
        // Signed in with the app in place of the mailed code, a backup code being the other way in.
        mailbox.clear();
        String challenge = passwordStep(compte).then().extract().path("challenge");
        assertThat(mailbox.getTotalMessagesSent()).isZero();
        // The code of the step already used at activation is refused (single use): the next one.
        String next = Totp.code(
                Totp.fromBase32(cle.replace("-", "")), Totp.stepAt(Instant.now().getEpochSecond()) + 1);
        assertThat(formPost(compte, challenge + ":" + next).getCookie("planning-session"))
                .isNotBlank();

        given().cookie("planning-session", cookie)
                .delete("/api/mon-compte/totp")
                .then()
                .statusCode(204);
        given().cookie("planning-session", cookie)
                .get("/api/mon-compte/totp")
                .then()
                .body("actif", equalTo(false));
    }

    /** The prefix is the whole gain: no other route of the administration opens to those rights. */
    @ParameterizedTest
    @EnumSource(
            value = RoleHabilitation.class,
            names = {"RH", "RESPONSABLE_STAND"})
    void theRightsGainNoOtherRouteOfTheAdministration(RoleHabilitation role) {
        String cookie = signInByMail(account(role));

        for (String path : List.of("/api/mon-compte", "/api/mon-compte/autre", "/api/editions", "/api/parametres")) {
            given().header("X-Edition-Id", edition)
                    .cookie("planning-session", cookie)
                    .get(path)
                    .then()
                    .statusCode(403);
        }
        given().header("X-Edition-Id", edition)
                .cookie("planning-session", cookie)
                .contentType("application/json")
                .body("{}")
                .post("/api/stands")
                .then()
                .statusCode(403);
    }

    @Test
    void anAccountWithNoRightAtAllStillOpensNothing() {
        String cookie = signInByMail(account(null));

        given().cookie("planning-session", cookie)
                .get("/api/mon-compte/totp")
                .then()
                .statusCode(403);
        given().cookie("planning-session", cookie)
                .post("/api/mon-compte/totp/enrolement")
                .then()
                .statusCode(403);
    }

    /** Switching its own factor on is no write in an edition: a lecteur's write net lets it through, and only it. */
    @Test
    void aLecteurStillWritesNothingElse() {
        String cookie = signInByMail(account(RoleHabilitation.LECTEUR));

        given().header("X-Edition-Id", edition)
                .cookie("planning-session", cookie)
                .contentType("application/json")
                .body("{}")
                .post("/api/stands")
                .then()
                .statusCode(403);
    }
}
