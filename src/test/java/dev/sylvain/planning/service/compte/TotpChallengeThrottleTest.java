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
 * Each authenticator challenge brings five guesses, and a right password resets the failure count of the
 * account: minting challenges is throttled per account by the limiter the mailed code goes through, or the
 * guessing of a code would have no ceiling.
 */
@QuarkusTest
class TotpChallengeThrottleTest {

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

    @Test
    void aKnownPasswordCannotMintChallengesWithoutEnd() {
        Compte compte = comptes.create("seuil-" + UUID.randomUUID() + "@example.org", null);
        acces.sendLink(compte.id(), true);
        Matcher m = Pattern.compile("/mot-de-passe#(\\S+)")
                .matcher(mailbox.getMailsSentTo(compte.email()).get(0).getText());
        assertThat(m.find()).isTrue();
        acces.choose(m.group(1), PASSWORD);
        byte[] secret = Totp.newSecret();
        repository.enable(compte.id(), cipher.encrypt(Totp.base32(secret)), 0, List.of());

        // ESPACE_CODE_MAX_DEMANDES, three by default.
        for (int i = 0; i < 3; i++) {
            assertThat(acces.open(compte.email(), PASSWORD)).isPresent();
        }
        assertThatThrownBy(() -> acces.open(compte.email(), PASSWORD))
                .isInstanceOf(CompteAccesService.TooManyRequests.class);
    }
}
