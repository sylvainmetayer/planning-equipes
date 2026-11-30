package dev.sylvain.planning.service.compte;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Only the wrong authenticator codes spend the per-account ceiling, whatever the address they come from: a
 * person who signs in correctly is never refused, however often, and a right code resets the count.
 */
@QuarkusTest
class TotpFailureCeilingTest {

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

    private byte[] enrolled(Compte compte) {
        acces.sendLink(compte.id(), true);
        Matcher m = Pattern.compile("/mot-de-passe#(\\S+)")
                .matcher(mailbox.getMailsSentTo(compte.email()).get(0).getText());
        assertThat(m.find()).isTrue();
        acces.choose(m.group(1), PASSWORD);
        byte[] secret = Totp.newSecret();
        repository.enable(compte.id(), cipher.encrypt(Totp.base32(secret)), 0, List.of());
        return secret;
    }

    private void wrongCodes(Compte compte, int count) {
        for (int i = 0; i < count; i++) {
            String challenge =
                    acces.open(compte.email(), PASSWORD).orElseThrow().challenge();
            assertThat(acces.redeem(compte.email(), challenge + ":000000")).isEmpty();
        }
    }

    @Test
    void tenSuccessfulSignInsInARowAreNeverRefused() {
        Compte compte = comptes.create("reussi-" + UUID.randomUUID() + "@example.org", null);
        byte[] secret = enrolled(compte);
        // The server's time moves one step per sign-in, so each right code is a new one (single use).
        java.util.concurrent.atomic.AtomicReference<java.time.Instant> now =
                new java.util.concurrent.atomic.AtomicReference<>(java.time.Instant.now());
        io.quarkus.test.junit.QuarkusMock.installMockForType(
                (java.time.InstantSource) now::get, java.time.InstantSource.class);
        for (int i = 0; i < 10; i++) {
            now.updateAndGet(t -> t.plusSeconds(Totp.STEP_SECONDS * 3L));
            String challenge =
                    acces.open(compte.email(), PASSWORD).orElseThrow().challenge();
            String right = Totp.code(secret, Totp.stepAt(now.get().getEpochSecond()));
            assertThat(acces.redeem(compte.email(), challenge + ":" + right)).isPresent();
        }
    }

    @Test
    void aChallengeOpenedBelowTheCeilingIsRefusedOnceTheCeilingIsReached() {
        Compte compte = comptes.create("deja-ouvert-" + UUID.randomUUID() + "@example.org", null);
        byte[] secret = enrolled(compte);
        wrongCodes(compte, CompteAccesService.CODE_FAILURES_MAX - 1);

        // Opened at one failure short of the ceiling: the opening lets it through...
        String challenge = acces.open(compte.email(), PASSWORD).orElseThrow().challenge();
        assertThat(acces.redeem(compte.email(), challenge + ":000000")).isEmpty();
        // ...but the next code, even a right one, no longer is.
        String right = Totp.code(secret, Totp.stepAt(java.time.Instant.now().getEpochSecond()));
        assertThat(acces.redeem(compte.email(), challenge + ":" + right)).isEmpty();
    }

    @Test
    void wrongCodesBlockTheAccountWhateverTheChallengeAndARightCodeResetsTheCount() {
        Compte compte = comptes.create("faux-" + UUID.randomUUID() + "@example.org", null);
        byte[] secret = enrolled(compte);

        wrongCodes(compte, CompteAccesService.CODE_FAILURES_MAX - 1);
        // A right code resets the account's count...
        String challenge = acces.open(compte.email(), PASSWORD).orElseThrow().challenge();
        String right = Totp.code(secret, Totp.stepAt(java.time.Instant.now().getEpochSecond()));
        assertThat(acces.redeem(compte.email(), challenge + ":" + right)).isPresent();

        // ...so a whole ceiling is available again, and the next wrong code then blocks the account.
        wrongCodes(compte, CompteAccesService.CODE_FAILURES_MAX);
        assertThatThrownBy(() -> acces.open(compte.email(), PASSWORD))
                .isInstanceOf(CompteAccesService.TooManyRequests.class);
    }
}
