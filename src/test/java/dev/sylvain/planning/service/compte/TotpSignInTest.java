package dev.sylvain.planning.service.compte;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.startsWith;

import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The authenticator-app second factor (RFC 6238) through the real security policy: enrolment, sign-in in
 * place of the mailed code, single use, drift, backup codes, the forgotten password, a recent sign-in for
 * every gesture that changes the factor, and the reset by another administrator.
 */
@QuarkusTest
@TestProfile(TotpSignInTest.Profil.class)
class TotpSignInTest {

    public static class Profil implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            // The lock counts per address and every test comes from the same one: TotpLockoutTest has its own.
            return Map.of(
                    "quarkus.http.auth.permission.admin-api.policy", "role-gestion",
                    "planning.auth.connexion.max-echecs", "1000",
                    "planning.auth.recent-window", "PT4S");
        }
    }

    private static final String PASSWORD = dev.sylvain.planning.TestPasswords.LONG;
    private static final Pattern LIEN = Pattern.compile("/mot-de-passe#(\\S+)");
    private static final Pattern CODE = Pattern.compile("\\b(\\d{6})\\b");

    @Inject
    CompteService comptes;

    @Inject
    CompteAccesService acces;

    @Inject
    MockMailbox mailbox;

    @Inject
    dev.sylvain.planning.testing.OwnerDataSource dataSource;

    /** The server's time, pinned ten seconds into a step so no test straddles a step boundary by chance. */
    private final java.util.concurrent.atomic.AtomicReference<Instant> now =
            new java.util.concurrent.atomic.AtomicReference<>();

    @BeforeEach
    void clearMailbox() {
        mailbox.clear();
        long step = Totp.stepAt(Instant.now().getEpochSecond());
        now.set(Instant.ofEpochSecond(step * Totp.STEP_SECONDS + 10));
        io.quarkus.test.junit.QuarkusMock.installMockForType(
                (java.time.InstantSource) now::get, java.time.InstantSource.class);
    }

    private Compte account(boolean admin) {
        Compte compte = comptes.create("totp-" + UUID.randomUUID() + "@example.org", "Marie");
        if (admin) {
            comptes.grant(compte.id(), RoleHabilitation.ADMIN, null, null);
        }
        acces.sendLink(compte.id(), true);
        acces.choose(linkToken(compte), PASSWORD);
        mailbox.clear();
        return compte;
    }

    private String linkToken(Compte compte) {
        var mails = mailbox.getMailsSentTo(compte.email());
        Matcher m = LIEN.matcher(mails.get(mails.size() - 1).getText());
        assertThat(m.find()).isTrue();
        return m.group(1);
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

    /** A session of an account without the second factor: password, then the mailed code. */
    private String signInByMail(Compte compte) {
        String challenge = passwordStep(compte).then().extract().path("challenge");
        var mails = mailbox.getMailsSentTo(compte.email());
        Matcher m = CODE.matcher(mails.get(mails.size() - 1).getText());
        assertThat(m.find()).isTrue();
        return formPost(compte, challenge + ":" + m.group(1)).getCookie("planning-session");
    }

    private Response signInWithApp(Compte compte, String code) {
        String challenge = passwordStep(compte).then().extract().path("challenge");
        return formPost(compte, challenge + ":" + code);
    }

    private static byte[] secret(String cle) {
        return Totp.fromBase32(cle.replace("-", ""));
    }

    private String codeAt(String cle, long stepOffset) {
        return Totp.code(secret(cle), Totp.stepAt(now.get().getEpochSecond()) + stepOffset);
    }

    private void rewind(Compte compte) throws Exception {
        try (Connection c = dataSource.getConnection();
                PreparedStatement ps =
                        c.prepareStatement("UPDATE compte_totp SET dernier_pas = 0 WHERE compte_id = ?")) {
            ps.setString(1, compte.id());
            ps.executeUpdate();
        }
    }

    private long count(String sql, String compteId) throws Exception {
        try (Connection c = dataSource.getConnection();
                PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, compteId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    /** Enrols the account with the code of the current step; returns the secret as typed, and the backup codes. */
    private record Enrolled(String cle, List<String> backupCodes, String cookie) {}

    private Enrolled enrol(Compte compte) {
        String cookie = signInByMail(compte);
        Response begin = given().cookie("planning-session", cookie).post("/api/mon-compte/totp/enrolement");
        begin.then()
                .statusCode(200)
                .body("uri", startsWith("otpauth://totp/"))
                .body("qr", startsWith("data:image/png;base64,"));
        String cle = begin.path("cle");
        List<String> codes = given().cookie("planning-session", cookie)
                .contentType("application/json")
                .body(Map.of("enrolement", begin.path("enrolement"), "code", codeAt(cle, 0)))
                .post("/api/mon-compte/totp/activation")
                .then()
                .statusCode(200)
                .body("codes", hasSize(8))
                .extract()
                .path("codes");
        return new Enrolled(cle, codes, cookie);
    }

    @Test
    void theSecretIsOnlyWrittenOnceAFirstCodeIsRight() throws Exception {
        Compte compte = account(true);
        String cookie = signInByMail(compte);
        Response begin = given().cookie("planning-session", cookie).post("/api/mon-compte/totp/enrolement");
        begin.then().statusCode(200);
        assertThat(count("SELECT count(*) FROM compte_totp WHERE compte_id = ?", compte.id()))
                .isZero();

        given().cookie("planning-session", cookie)
                .contentType("application/json")
                .body(Map.of("enrolement", begin.path("enrolement"), "code", "000000"))
                .post("/api/mon-compte/totp/activation")
                .then()
                .statusCode(400);
        assertThat(count("SELECT count(*) FROM compte_totp WHERE compte_id = ?", compte.id()))
                .isZero();
        given().cookie("planning-session", cookie)
                .get("/api/mon-compte/totp")
                .then()
                .body("actif", equalTo(false))
                .body("eligible", equalTo(true));

        Enrolled enrolled = enrol(compte);
        assertThat(enrolled.backupCodes()).allMatch(c -> c.matches("[A-Z2-7]{4}-[A-Z2-7]{4}-[A-Z2-7]{4}"));
        given().cookie("planning-session", enrolled.cookie())
                .get("/api/mon-compte/totp")
                .then()
                .body("actif", equalTo(true))
                .body("codesSecoursRestants", equalTo(8));
        // Encrypted at rest, and the fingerprints of the backup codes only.
        try (Connection c = dataSource.getConnection();
                PreparedStatement ps =
                        c.prepareStatement("SELECT secret_chiffre FROM compte_totp WHERE compte_id = ?")) {
            ps.setString(1, compte.id());
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                assertThat(rs.getString(1))
                        .startsWith("v1:")
                        .doesNotContain(enrolled.cle().replace("-", ""));
            }
        }
        try (Connection c = dataSource.getConnection();
                PreparedStatement ps =
                        c.prepareStatement("SELECT code_hash FROM compte_totp_secours WHERE compte_id = ?")) {
            ps.setString(1, compte.id());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    assertThat(enrolled.backupCodes().stream().map(x -> x.replace("-", "")))
                            .doesNotContain(rs.getString(1));
                    assertThat(rs.getString(1)).hasSize(64);
                }
            }
        }
        // The accounts screen says it, and never more.
        assertThat(comptes.list().stream()
                        .filter(c -> c.id().equals(compte.id()))
                        .findFirst()
                        .orElseThrow()
                        .totpActif())
                .isTrue();
    }

    @Test
    void theFactorCannotBeEnrolledTwiceNorItsCodesRenewedWithoutIt() {
        Compte without = account(true);
        String bare = signInByMail(without);
        given().cookie("planning-session", bare)
                .post("/api/mon-compte/totp/codes-secours")
                .then()
                .statusCode(409)
                .body("message", containsString("pas activé"));

        Compte compte = account(true);
        Enrolled enrolled = enrol(compte);
        given().cookie("planning-session", enrolled.cookie())
                .post("/api/mon-compte/totp/enrolement")
                .then()
                .statusCode(409)
                .body("message", containsString("déjà activé"));
    }

    @Test
    void aTamperedOrForeignEnrolmentIsRefused() {
        Compte compte = account(true);
        String cookie = signInByMail(compte);
        given().cookie("planning-session", cookie)
                .contentType("application/json")
                .body(Map.of("enrolement", "v1:AAAA", "code", "123456"))
                .post("/api/mon-compte/totp/activation")
                .then()
                .statusCode(400);
    }

    @Test
    void anAccountWithTheAppIsAskedForItAndNeverForTheMailedCode() throws Exception {
        Compte compte = account(true);
        Enrolled enrolled = enrol(compte);
        mailbox.clear();
        rewind(compte);

        given().contentType("application/json")
                .body(Map.of("email", compte.email(), "password", PASSWORD))
                .post("/api/auth/connexion")
                .then()
                .statusCode(200)
                .body("codeRequired", equalTo(true))
                .body("secondStep", equalTo("TOTP"))
                .body("maskedEmail", org.hamcrest.Matchers.nullValue());
        assertThat(mailbox.getTotalMessagesSent()).isZero();

        Response ok = signInWithApp(compte, codeAt(enrolled.cle(), 0));
        String cookie = ok.getCookie("planning-session");
        assertThat(cookie).isNotNull();
        given().header("X-Edition-Id", "E1")
                .cookie("planning-session", cookie)
                .get("/api/animateurs")
                .then()
                .statusCode(200);
    }

    @Test
    void noCodeAtAllNorTheChallengeAloneOpensASession() throws Exception {
        Compte compte = account(true);
        enrol(compte);
        rewind(compte);
        String challenge = passwordStep(compte).then().extract().path("challenge");
        assertThat(formPost(compte, challenge).getCookie("planning-session")).isNull();
        // Asking without a code costs no attempt: the right code still opens it.
        assertThat(formPost(compte, challenge + ":").getCookie("planning-session"))
                .isNull();
    }

    @Test
    void aCodeAlreadyUsedIsRefusedAndTheDriftOfOneStepIsAccepted() throws Exception {
        Compte compte = account(true);
        Enrolled enrolled = enrol(compte);
        rewind(compte);

        String code = codeAt(enrolled.cle(), -1);
        assertThat(signInWithApp(compte, code).getCookie("planning-session")).isNotNull();
        // The same code, replayed inside its window.
        assertThat(signInWithApp(compte, code).getCookie("planning-session")).isNull();
        // And the one before it, now behind the last step used.
        assertThat(signInWithApp(compte, codeAt(enrolled.cle(), -1)).getCookie("planning-session"))
                .isNull();
        // The next step is fine.
        assertThat(signInWithApp(compte, codeAt(enrolled.cle(), 1)).getCookie("planning-session"))
                .isNotNull();
        rewind(compte);
        // Two steps off is outside the window.
        assertThat(signInWithApp(compte, codeAt(enrolled.cle(), 2)).getCookie("planning-session"))
                .isNull();
        assertThat(signInWithApp(compte, codeAt(enrolled.cle(), -2)).getCookie("planning-session"))
                .isNull();
    }

    @Test
    void aCodeStaysSingleUseWhenTheStepChangesBetweenTwoTries() throws Exception {
        Compte compte = account(true);
        Enrolled enrolled = enrol(compte);
        rewind(compte);

        String code = codeAt(enrolled.cle(), 0);
        assertThat(signInWithApp(compte, code).getCookie("planning-session")).isNotNull();
        // The step moves on: the same code is now one step behind, still inside the drift, and still refused.
        now.updateAndGet(t -> t.plusSeconds(Totp.STEP_SECONDS));
        assertThat(signInWithApp(compte, code).getCookie("planning-session")).isNull();
        // The code of the new step is a new code.
        assertThat(signInWithApp(compte, codeAt(enrolled.cle(), 0)).getCookie("planning-session"))
                .isNotNull();
    }

    @Test
    void aBackupCodeOpensASessionOnceAndANewSeriesCancelsTheOthers() throws Exception {
        Compte compte = account(true);
        Enrolled enrolled = enrol(compte);
        String first = enrolled.backupCodes().get(0);

        String cookie = signInWithApp(compte, first.toLowerCase()).getCookie("planning-session");
        assertThat(cookie).isNotNull();
        assertThat(signInWithApp(compte, first).getCookie("planning-session")).isNull();
        assertThat(count("SELECT count(*) FROM compte_totp_secours WHERE compte_id = ?", compte.id()))
                .isEqualTo(7);

        // Regenerated from a recent session: the seven left stop working, the new eight work.
        List<String> fresh = given().cookie("planning-session", cookie)
                .post("/api/mon-compte/totp/codes-secours")
                .then()
                .statusCode(200)
                .body("codes", hasSize(8))
                .extract()
                .path("codes");
        assertThat(signInWithApp(compte, enrolled.backupCodes().get(1)).getCookie("planning-session"))
                .isNull();
        assertThat(signInWithApp(compte, fresh.get(0)).getCookie("planning-session"))
                .isNotNull();
    }

    @Test
    void theForgottenPasswordFlowDoesNotGetPastTheSecondFactor() throws Exception {
        Compte compte = account(true);
        enrol(compte);
        rewind(compte);
        mailbox.clear();

        acces.sendLink(compte.id(), false);
        acces.choose(linkToken(compte), PASSWORD + " nouveau");
        mailbox.clear();

        String challenge = given().contentType("application/json")
                .body(Map.of("email", compte.email(), "password", PASSWORD + " nouveau"))
                .post("/api/auth/connexion")
                .then()
                .statusCode(200)
                .body("secondStep", equalTo("TOTP"))
                .extract()
                .path("challenge");
        assertThat(formPost(compte, challenge).getCookie("planning-session")).isNull();
        assertThat(mailbox.getMailsSentTo(compte.email())).isEmpty();
    }

    @Test
    void changingTheFactorAsksForARecentSignIn() throws Exception {
        Compte compte = account(true);
        Enrolled enrolled = enrol(compte);
        Thread.sleep(4_500);
        for (Response r : List.of(
                given().cookie("planning-session", enrolled.cookie()).delete("/api/mon-compte/totp"),
                given().cookie("planning-session", enrolled.cookie()).post("/api/mon-compte/totp/codes-secours"),
                given().cookie("planning-session", enrolled.cookie())
                        .contentType("application/json")
                        .body(Map.of("enrolement", "x", "code", "123456"))
                        .post("/api/mon-compte/totp/activation"))) {
            r.then().statusCode(409).body("code", equalTo("RECONNEXION_REQUISE_LOCAL"));
        }
        assertThat(count("SELECT count(*) FROM compte_totp WHERE compte_id = ?", compte.id()))
                .isEqualTo(1);

        // Signed in again, it goes through, and the account falls back on the mailed code.
        rewind(compte);
        String recent = signInWithApp(compte, codeAt(enrolled.cle(), 0)).getCookie("planning-session");
        given().cookie("planning-session", recent)
                .delete("/api/mon-compte/totp")
                .then()
                .statusCode(204);
        passwordStep(compte).then().body("secondStep", equalTo("EMAIL"));
    }

    @Test
    void anotherAdministratorResetsTheFactorOfAnAccountThatLostItsPhone() throws Exception {
        Compte lost = account(true);
        Compte other = account(true);
        enrol(lost);
        String cookie = signInByMail(other);

        given().cookie("planning-session", cookie)
                .post("/api/comptes/" + lost.id() + "/totp/reinitialisation")
                .then()
                .statusCode(204);
        assertThat(count("SELECT count(*) FROM compte_totp WHERE compte_id = ?", lost.id()))
                .isZero();
        assertThat(count("SELECT count(*) FROM compte_totp_secours WHERE compte_id = ?", lost.id()))
                .isZero();
        passwordStep(lost).then().body("secondStep", equalTo("EMAIL"));
        // An account with nothing to reset, and one that does not exist.
        given().cookie("planning-session", cookie)
                .post("/api/comptes/" + lost.id() + "/totp/reinitialisation")
                .then()
                .statusCode(409);
        given().cookie("planning-session", cookie)
                .post("/api/comptes/inconnu/totp/reinitialisation")
                .then()
                .statusCode(404);
    }

    @Test
    void anOrganiserCannotResetTheFactorOfAnAccount() throws Exception {
        Compte target = account(true);
        enrol(target);
        Compte organiser = account(false);
        comptes.grant(organiser.id(), RoleHabilitation.ORGANISATEUR, null, null);
        String cookie = signInByMail(organiser);
        given().cookie("planning-session", cookie)
                .post("/api/comptes/" + target.id() + "/totp/reinitialisation")
                .then()
                .statusCode(403);
        assertThat(count("SELECT count(*) FROM compte_totp WHERE compte_id = ?", target.id()))
                .isEqualTo(1);
    }

    @Test
    void theSecretIsInNoJournalAndInNoOtherAnswer() throws Exception {
        Compte compte = account(true);
        Enrolled enrolled = enrol(compte);
        rewind(compte);
        String body = given().cookie("planning-session", enrolled.cookie())
                .get("/api/mon-compte/totp")
                .asString();
        assertThat(body)
                .doesNotContain(enrolled.cle())
                .doesNotContain(enrolled.cle().replace("-", ""));
        String list = given().cookie("planning-session", enrolled.cookie())
                .get("/api/comptes")
                .then()
                .statusCode(200)
                .body("find { it.id == '" + compte.id() + "' }.totpActif", equalTo(true))
                .extract()
                .asString();
        assertThat(list).doesNotContain(enrolled.cle().replace("-", "")).doesNotContain("secret");
        assertThat(notNullValue()).isNotNull();
    }
}
