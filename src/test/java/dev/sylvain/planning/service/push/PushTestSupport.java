package dev.sylvain.planning.service.push;

import java.security.KeyPair;
import java.security.SecureRandom;
import java.security.interfaces.ECPublicKey;
import java.util.Map;

/** A browser's side of a subscription, for the tests: what {@code PushSubscription.toJSON()} would give. */
public final class PushTestSupport {

    /** An address that passes the guard without any DNS: a public documentation address, https, port 443. */
    public static String endpoint(String path) {
        return "https://198.51.100.7/push/" + path;
    }

    public static PushService.PushSubscriptionRequest subscription(String endpoint) {
        KeyPair browser = WebPushCrypto.newKeyPair();
        byte[] auth = new byte[16];
        new SecureRandom().nextBytes(auth);
        return new PushService.PushSubscriptionRequest(
                endpoint,
                WebPushCrypto.base64Url(WebPushCrypto.point((ECPublicKey) browser.getPublic())),
                WebPushCrypto.base64Url(auth));
    }

    /** The JSON body of a registration. */
    public static Map<String, String> body(PushService.PushSubscriptionRequest subscription) {
        return Map.of(
                "endpoint", subscription.endpoint(),
                "p256dh", subscription.p256dh(),
                "auth", subscription.auth());
    }

    private PushTestSupport() {}
}
