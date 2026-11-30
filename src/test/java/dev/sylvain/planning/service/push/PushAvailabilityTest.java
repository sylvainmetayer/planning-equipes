package dev.sylvain.planning.service.push;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.sylvain.planning.config.ConfigPush;
import dev.sylvain.planning.config.ConfigWebhooks;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.webhook.SecretCipher;
import java.security.KeyPair;
import java.security.interfaces.ECPublicKey;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Without its keys the feature is absent, not dead: no key pair, no key for the
 * stored addresses, a switch off — the espace is told « not available » and
 * draws no button, and nothing is registered or sent. The service touches no
 * database to say so: the repositories it is given here are {@code null}.
 */
class PushAvailabilityTest {

    private static final KeyPair PAIR = WebPushCrypto.newKeyPair();

    private static ConfigPush push(boolean enabled, boolean keys) {
        return new ConfigPush() {
            @Override
            public boolean enabled() {
                return enabled;
            }

            @Override
            public Optional<String> vapidPublicKey() {
                return keys
                        ? Optional.of(WebPushCrypto.base64Url(WebPushCrypto.point((ECPublicKey) PAIR.getPublic())))
                        : Optional.empty();
            }

            @Override
            public Optional<String> vapidPrivateKey() {
                return keys
                        ? Optional.of(WebPushCrypto.base64Url(WebPushCrypto.scalar(PAIR.getPrivate())))
                        : Optional.empty();
            }

            @Override
            public Optional<String> vapidSubject() {
                return Optional.of("mailto:planning@example.invalid");
            }
        };
    }

    private static SecretCipher cipher(boolean key) {
        return new SecretCipher(new ConfigWebhooks() {
            @Override
            public boolean enabled() {
                return true;
            }

            @Override
            public String cron() {
                return "";
            }

            @Override
            public Optional<String> secretKey() {
                return key ? Optional.of("AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=") : Optional.empty();
            }

            @Override
            public Optional<String> formerSecretKey() {
                return Optional.empty();
            }

            @Override
            public Optional<List<String>> reseauxAutorises() {
                return Optional.empty();
            }
        });
    }

    private static PushService service(boolean enabled, boolean keys, boolean secretKey) {
        return new PushService(
                new VapidKeys(push(enabled, keys)),
                cipher(secretKey),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                new QueuedPushRunner());
    }

    @Test
    void itIsAvailableWithTheKeyPairAndTheKeyOfTheStoredAddresses() {
        PushService service = service(true, true, true);

        assertThat(service.available()).isTrue();
    }

    @Test
    void withoutTheVapidPairTheEspaceIsToldNothingIsOffered() {
        PushService service = service(true, false, true);

        assertThat(service.available()).isFalse();
        assertThat(service.state("A")).isEqualTo(new PushService.PushStateView(false, "", 0, PushService.MAX_DEVICES));
    }

    @Test
    void withoutTheKeyThatEncryptsTheAddressesNothingIsStoredInClear() {
        assertThat(service(true, true, false).available()).isFalse();
    }

    @Test
    void theSwitchOffCutsItWhateverTheKeys() {
        assertThat(service(false, true, true).available()).isFalse();
    }

    @Test
    void registeringWhereItIsNotOfferedIsRefused() {
        PushService service = service(true, false, true);

        assertThatThrownBy(() -> service.subscribe("A", PushTestSupport.subscription(PushTestSupport.endpoint("x"))))
                .isInstanceOf(BusinessError.Conflict.class);
    }

    @Test
    void notifyingWhereItIsNotOfferedDoesNothingAndSaysNothing() {
        service(true, false, true).notify("A", PushKind.PUBLICATION);
    }
}
