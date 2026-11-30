package dev.sylvain.planning.service.push;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

/**
 * The outgoing call to a push service, which goes to an address a browser gave:
 * what the guard refuses is never contacted — not even when the operator opened
 * that network to the webhooks, which the test profile does for 127.0.0.1 —
 * and each status of the service means one thing for the sender.
 */
@QuarkusTest
class WebPushSenderTest {

    /** The real sender: the tests' own transport is another bean, and this type names only this one. */
    @Inject
    WebPushSender sender;

    private static final byte[] PAYLOAD = "{}".getBytes(java.nio.charset.StandardCharsets.UTF_8);

    private PushOutcome sendTo(String endpoint) {
        PushService.PushSubscriptionRequest browser = PushTestSupport.subscription(endpoint);
        return sender.send(
                endpoint,
                WebPushCrypto.fromBase64Url(browser.p256dh()),
                WebPushCrypto.fromBase64Url(browser.auth()),
                PAYLOAD);
    }

    @Test
    void anAddressTheServerMustNotCallIsNeverContacted() {
        assertThat(sendTo("https://10.0.0.5/push/x")).isEqualTo(PushOutcome.FORBIDDEN);
        assertThat(sendTo("https://[::1]/push/x")).isEqualTo(PushOutcome.FORBIDDEN);
        assertThat(sendTo("https://169.254.169.254/latest")).isEqualTo(PushOutcome.FORBIDDEN);
        assertThat(sendTo("http://198.51.100.7/push/x")).isEqualTo(PushOutcome.FORBIDDEN);
        assertThat(sendTo("https://198.51.100.7:9000/push/x")).isEqualTo(PushOutcome.FORBIDDEN);
    }

    /** WEBHOOKS_RESEAUX_AUTORISES opens 127.0.0.1 to the webhooks in the tests; a browser's address never gets it. */
    @Test
    void theNetworksAnOperatorOpenedToTheWebhooksStayClosedToAPushAddress() {
        assertThat(sendTo("https://127.0.0.1/push/x")).isEqualTo(PushOutcome.FORBIDDEN);
    }

    @Test
    void eachStatusMeansOneThingForTheSender() {
        assertThat(WebPushSender.classify(201)).isEqualTo(PushOutcome.DELIVERED);
        assertThat(WebPushSender.classify(200)).isEqualTo(PushOutcome.DELIVERED);
        assertThat(WebPushSender.classify(404)).isEqualTo(PushOutcome.GONE);
        assertThat(WebPushSender.classify(410)).isEqualTo(PushOutcome.GONE);
        assertThat(WebPushSender.classify(429)).isEqualTo(PushOutcome.TRANSIENT);
        assertThat(WebPushSender.classify(503)).isEqualTo(PushOutcome.TRANSIENT);
        assertThat(WebPushSender.classify(408)).isEqualTo(PushOutcome.TRANSIENT);
        assertThat(WebPushSender.classify(400)).isEqualTo(PushOutcome.REFUSED);
        assertThat(WebPushSender.classify(401)).isEqualTo(PushOutcome.REFUSED);
        assertThat(WebPushSender.classify(403)).isEqualTo(PushOutcome.REFUSED);
        assertThat(WebPushSender.classify(413)).isEqualTo(PushOutcome.REFUSED);
        assertThat(WebPushSender.classify(302)).as("redirects are not followed").isEqualTo(PushOutcome.REFUSED);
    }
}
