package dev.sylvain.planning.service.webhook;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.sylvain.planning.service.compte.CompteTotpRepository;
import java.util.Base64;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * The boot refuses webhooks whose secrets the key cannot open — missing, or
 * another one than the key that sealed them: they would look configured and
 * send nothing.
 */
class WebhookStartupTest {

    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);

    private static final String OTHER_KEY = "HxwbGhkYFxYVFBMSERAPDg0MCwoJCAcGBQQDAgEAAAA=";

    /** {@code webhook} / {@code totp} empty: nothing stored in that family. */
    private static EncryptedSecretsStartupGuard service(
            Optional<String> webhook, Optional<String> totp, Optional<String> key) {
        WebhookRepository repository = new WebhookRepository(null) {
            @Override
            public boolean any() {
                return webhook.isPresent();
            }

            @Override
            public Optional<String> anySecret() {
                return webhook;
            }
        };
        CompteTotpRepository totpRepository = new CompteTotpRepository(null) {
            @Override
            public Optional<String> anySecret() {
                return totp;
            }
        };
        return new EncryptedSecretsStartupGuard(new SecretCipher(key), repository, totpRepository);
    }

    private static EncryptedSecretsStartupGuard service(Optional<String> storedSecret, Optional<String> key) {
        return service(storedSecret, Optional.empty(), key);
    }

    private static Optional<String> sealed() {
        return Optional.of(new SecretCipher(Optional.of(KEY)).encrypt("https://hooks.example.org/services/T0-PRIVE"));
    }

    @Test
    void aWebhookWithoutTheKeyStopsTheBoot() {
        EncryptedSecretsStartupGuard service = service(sealed(), Optional.empty());

        assertThatThrownBy(() -> service.checkAtStartup(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("INSTANCE_SECRET_KEY");
    }

    /** One secret is tried: a key opens all of them or none. */
    @Test
    void aWebhookUnderAnotherKeyStopsTheBootToo() {
        EncryptedSecretsStartupGuard service = service(sealed(), Optional.of(OTHER_KEY));

        assertThatThrownBy(() -> service.checkAtStartup(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("n'ouvre pas")
                .hasMessageNotContaining("T0-PRIVE");
    }

    @Test
    void noWebhookNeedsNoKey() {
        assertThatCode(() -> service(Optional.empty(), Optional.empty()).checkAtStartup(null))
                .doesNotThrowAnyException();
        assertThatCode(() -> service(sealed(), Optional.of(KEY)).checkAtStartup(null))
                .doesNotThrowAnyException();
    }

    @Test
    void aSecondFactorWithoutTheKeyStopsTheBoot() {
        EncryptedSecretsStartupGuard guard = service(Optional.empty(), sealed(), Optional.empty());

        assertThatThrownBy(() -> guard.checkAtStartup(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("INSTANCE_SECRET_KEY")
                .hasMessageContaining("seconds facteurs");
    }

    @Test
    void aSecondFactorUnderAnotherKeyStopsTheBoot() {
        EncryptedSecretsStartupGuard guard = service(Optional.empty(), sealed(), Optional.of(OTHER_KEY));

        assertThatThrownBy(() -> guard.checkAtStartup(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("n'ouvre pas")
                .hasMessageContaining("seconds facteurs");
    }

    @Test
    void aSecondFactorUnderTheRightKeyBoots() {
        assertThatCode(() ->
                        service(Optional.empty(), sealed(), Optional.of(KEY)).checkAtStartup(null))
                .doesNotThrowAnyException();
    }
}
