package dev.sylvain.planning.service.push;

import static org.assertj.core.api.Assertions.assertThat;

import java.security.KeyPair;
import java.security.interfaces.ECPublicKey;
import org.junit.jupiter.api.Test;

/** The key pair of the instance: usable only when it really is a pair, and never described by its value. */
class VapidKeysTest {

    private static final String SUBJECT = "mailto:planning@example.invalid";

    private static String publicOf(KeyPair pair) {
        return WebPushCrypto.base64Url(WebPushCrypto.point((ECPublicKey) pair.getPublic()));
    }

    private static String privateOf(KeyPair pair) {
        return WebPushCrypto.base64Url(WebPushCrypto.scalar(pair.getPrivate()));
    }

    @Test
    void aGeneratedPairWithAContactIsUsable() {
        KeyPair pair = WebPushCrypto.newKeyPair();

        assertThat(VapidKeys.read(publicOf(pair), privateOf(pair), SUBJECT)).isPresent();
    }

    @Test
    void theDocumentedOpensslRecipeProducesAUsablePair() {
        // The pair that `openssl ecparam … | openssl ec …` of installer/notifications-push.md printed.
        assertThat(VapidKeys.read(
                        "BGpJa-k6NDb6JDW_T1IV20RBc1rJ6mX1HYoFPHHluac5UQfyslTK--ySmtq74Z9rF8fW6KMucRQt-0nXcj9V1Ec",
                        "Yt3TZav8VIUpOBIyJW5_8Vdld0Ygd2tMXAM2cE0Prb8",
                        SUBJECT))
                .isPresent();
    }

    @Test
    void aPrivateKeyThatIsNotThePublicOnesIsRefused() {
        KeyPair one = WebPushCrypto.newKeyPair();
        KeyPair other = WebPushCrypto.newKeyPair();

        assertThat(VapidKeys.read(publicOf(one), privateOf(other), SUBJECT)).isEmpty();
    }

    @Test
    void nothingSetMeansNoPushAndOneKeyAloneIsNotAPair() {
        KeyPair pair = WebPushCrypto.newKeyPair();

        assertThat(VapidKeys.read("", "", null)).isEmpty();
        assertThat(VapidKeys.read(publicOf(pair), "", SUBJECT)).isEmpty();
        assertThat(VapidKeys.read("", privateOf(pair), SUBJECT)).isEmpty();
    }

    @Test
    void aContactThatIsNeitherMailtoNorHttpsIsRefused() {
        KeyPair pair = WebPushCrypto.newKeyPair();

        assertThat(VapidKeys.read(publicOf(pair), privateOf(pair), null)).isEmpty();
        assertThat(VapidKeys.read(publicOf(pair), privateOf(pair), "planning@example.invalid"))
                .isEmpty();
        assertThat(VapidKeys.read(publicOf(pair), privateOf(pair), "https://example.invalid/contact"))
                .isPresent();
    }

    @Test
    void garbageIsRefusedWithoutTheValueBeingTold() {
        assertThat(VapidKeys.read("not base64 !!", "also not", SUBJECT)).isEmpty();
        assertThat(VapidKeys.read("AAAA", "AAAA", SUBJECT)).isEmpty();
    }
}
