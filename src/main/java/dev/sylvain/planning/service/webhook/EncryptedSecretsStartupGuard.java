package dev.sylvain.planning.service.webhook;

import dev.sylvain.planning.service.compte.CompteTotpRepository;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Refuses to boot on secrets the instance key cannot open — missing, or
 * another one than the key they were sealed with. The webhooks and the second
 * factors of the local accounts share that key ({@link SecretCipher}); left
 * unchecked, both would look configured while every delivery or every
 * authenticator code failed. One secret per family is tried: a key opens all
 * or none.
 */
@ApplicationScoped
public class EncryptedSecretsStartupGuard {

    private static final String FIX = "Redéfinissez la clé d'origine, ou réinitialisez ces secrets en base "
            + "(voir https://planning.sylvain.dev/docs/installer/securite/).";

    private final SecretCipher cipher;

    private final WebhookRepository webhooks;

    private final CompteTotpRepository totp;

    @Inject
    public EncryptedSecretsStartupGuard(SecretCipher cipher, WebhookRepository webhooks, CompteTotpRepository totp) {
        this.cipher = cipher;
        this.webhooks = webhooks;
        this.totp = totp;
    }

    void checkAtStartup(@Observes StartupEvent startup) {
        check("des webhooks", webhooks.any(), webhooks::anySecret);
        check("des seconds facteurs de comptes", totp.anySecret().isPresent(), totp::anySecret);
    }

    private void check(String what, boolean exists, Supplier<Optional<String>> secret) {
        if (!cipher.available()) {
            if (exists) {
                throw new IllegalStateException(
                        "Il existe " + what + " mais INSTANCE_SECRET_KEY n'est pas définie : leurs secrets sont "
                                + "chiffrés avec cette clé, et sans elle ils ne pourraient pas servir. " + FIX);
            }
            return;
        }
        secret.get().ifPresent(stored -> {
            try {
                cipher.decrypt(stored);
            } catch (IllegalStateException e) {
                throw new IllegalStateException(
                        "INSTANCE_SECRET_KEY n'ouvre pas les secrets " + what.replace("des ", "de ")
                                + " : ce n'est pas la clé avec laquelle ils ont été chiffrés. " + FIX,
                        e);
            }
        });
    }
}
