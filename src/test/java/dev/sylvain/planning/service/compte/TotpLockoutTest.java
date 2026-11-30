package dev.sylvain.planning.service.compte;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * The wrong authenticator codes are counted by the lock of the sign-in like any other failure: past the
 * ceiling the address is shut out, the right code included, and each failure is one line of the login journal
 * that carries the time and the address and nothing that was typed.
 */
@QuarkusTest
@TestProfile(TotpLockoutTest.Profil.class)
class TotpLockoutTest {

    public static class Profil implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of(
                    "quarkus.http.auth.permission.admin-api.policy", "role-gestion",
                    "planning.auth.connexion.max-echecs", "1",
                    // Ten challenges in a row: the per-account throttle of new ones has its own test.
                    "planning.espace.code.max-demandes", "1000");
        }
    }

    private static final String PASSWORD = dev.sylvain.planning.TestPasswords.LONG;

    @Inject
    CompteService comptes;

    @Inject
    CompteAccesService acces;

    @Inject
    CompteTotpRepository repository;

    @Inject
    MockMailbox mailbox;

    @Inject
    dev.sylvain.planning.service.webhook.SecretCipher cipher;

    @Inject
    dev.sylvain.planning.service.journal.LoginJournalService journal;

    private Response formPost(String email, String secret) {
        return given().contentType("application/x-www-form-urlencoded")
                .formParam("j_username", email)
                .formParam("j_password", secret)
                .redirects()
                .follow(false)
                .post("/api/auth/connexion/j_security_check");
    }

    @Test
    void aRunOfWrongCodesShutsTheAddressOutAndTheJournalHoldsNoValue() {
        Compte compte = comptes.create("verrou-" + UUID.randomUUID() + "@example.org", null);
        acces.sendLink(compte.id(), true);
        Matcher m = Pattern.compile("/mot-de-passe#(\\S+)")
                .matcher(mailbox.getMailsSentTo(compte.email()).get(0).getText());
        assertThat(m.find()).isTrue();
        acces.choose(m.group(1), PASSWORD);
        byte[] secret = Totp.newSecret();
        assertThat(repository.enable(compte.id(), cipher.encrypt(Totp.base32(secret)), 0, java.util.List.of()))
                .isTrue();

        int before = journal.page(null, 500).size();
        String wrong = "918273";
        // The address alone locks at ten times the ceiling of the form: ten failures here.
        for (int i = 0; i < 10; i++) {
            String challenge = given().contentType("application/json")
                    .body(Map.of("email", compte.email(), "password", PASSWORD))
                    .post("/api/auth/connexion")
                    .then()
                    .statusCode(200)
                    .extract()
                    .path("challenge");
            assertThat(formPost(compte.email(), challenge + ":" + wrong).getCookie("planning-session"))
                    .isNull();
        }
        // The address is shut out: the form refuses before judging anything.
        String challenge = given().contentType("application/json")
                .body(Map.of("email", compte.email(), "password", PASSWORD))
                .post("/api/auth/connexion")
                .then()
                .extract()
                .path("challenge");
        Response locked = formPost(
                compte.email(),
                challenge + ":"
                        + Totp.code(secret, Totp.stepAt(java.time.Instant.now().getEpochSecond())));
        assertThat(locked.statusCode()).isEqualTo(429);
        assertThat(locked.getCookie("planning-session")).isNull();

        org.awaitility.Awaitility.await()
                .atMost(java.time.Duration.ofSeconds(5))
                .untilAsserted(() -> {
                    var lines = journal.page(null, 500);
                    assertThat(lines.size() - before).isGreaterThanOrEqualTo(10);
                    assertThat(lines.stream().map(Object::toString))
                            .noneMatch(l -> l.contains(wrong) || l.contains(compte.email()));
                });
    }

    @Test
    void fiveWrongCodesOnOneChallengeBurnItWhateverTheLockSays() {
        Compte compte = comptes.create("essais-" + UUID.randomUUID() + "@example.org", null);
        acces.sendLink(compte.id(), true);
        Matcher m = Pattern.compile("/mot-de-passe#(\\S+)")
                .matcher(mailbox.getMailsSentTo(compte.email()).get(0).getText());
        assertThat(m.find()).isTrue();
        acces.choose(m.group(1), PASSWORD);
        byte[] secret = Totp.newSecret();
        repository.enable(compte.id(), cipher.encrypt(Totp.base32(secret)), 0, java.util.List.of());

        String challenge = acces.open(compte.email(), PASSWORD).orElseThrow().challenge();
        for (int i = 0; i < CompteAccesService.CODE_ATTEMPTS; i++) {
            assertThat(acces.redeem(compte.email(), challenge + ":000000")).isEmpty();
        }
        String right = Totp.code(secret, Totp.stepAt(java.time.Instant.now().getEpochSecond()));
        assertThat(acces.redeem(compte.email(), challenge + ":" + right)).isEmpty();
    }
}
