package dev.sylvain.planning.service.push;

import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.webhook.OutboundGuard;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.http.RequestOptions;
import io.vertx.core.net.SocketAddress;
import io.vertx.ext.web.client.HttpResponse;
import io.vertx.ext.web.client.WebClient;
import io.vertx.ext.web.client.WebClientOptions;
import io.vertx.ext.web.codec.BodyCodec;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.jboss.logging.Logger;

/**
 * Sends one encrypted message to a browser's push service (RFC 8030), signed
 * with the instance's VAPID key (RFC 8292).
 *
 * <p>The address it posts to is given by a <b>browser</b>, so it is a request
 * towards a URL a third party chose: {@link OutboundGuard#checkPublicForSend}
 * decides at <b>every</b> send — not only when the subscription is saved, a
 * name may resolve elsewhere later — that it is https, on port 443 or 8443, and
 * resolves to no internal address, with no network opened for it by the
 * operator. The request then goes to the address that was checked, TLS
 * verifying the certificate against the host name, redirects not followed: no
 * DNS answer can turn a push into a call on the internal network.</p>
 *
 * <p>Logs name an outcome, never an address, a key or a message: the push
 * service's own sentence quotes the address, and Vert.x writes the request
 * line into its timeouts.</p>
 */
@ApplicationScoped
public class WebPushSender implements PushTransport {

    private static final Logger LOG = Logger.getLogger(WebPushSender.class);

    static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);

    static final Duration TOTAL_TIMEOUT = Duration.ofSeconds(3);

    /** A message worth nothing once stale: the service keeps it this long for a device that is off. */
    static final Duration TIME_TO_LIVE = Duration.ofHours(1);

    /** A VAPID token lives well under the 24 hours the RFC allows. */
    private static final Duration TOKEN_LIFETIME = Duration.ofHours(12);

    private final OutboundGuard guard;

    private final VapidKeys keys;

    private final Vertx vertx;

    @Inject
    public WebPushSender(OutboundGuard guard, VapidKeys keys, Vertx vertx) {
        this.guard = guard;
        this.keys = keys;
        this.vertx = vertx;
    }

    /** Encrypts {@code payload} for the device and posts it. */
    @Override
    public PushOutcome send(String address, byte[] p256dh, byte[] auth, byte[] payload) {
        OutboundGuard.Target target;
        try {
            target = guard.checkPublicForSend(address);
        } catch (OutboundGuard.UnresolvedHost _) {
            return PushOutcome.TRANSIENT;
        } catch (BusinessError.Invalid _) {
            return PushOutcome.FORBIDDEN;
        }
        byte[] body;
        String authorization;
        try {
            body = WebPushCrypto.encrypt(payload, p256dh, auth);
            VapidKeys.Pair pair = keys.pair();
            authorization = WebPushCrypto.vapidAuthorization(
                    origin(target),
                    keys.subject(),
                    Instant.now().plus(TOKEN_LIFETIME).getEpochSecond(),
                    pair.signing(),
                    pair.publicPoint());
        } catch (IllegalArgumentException | IllegalStateException e) {
            // A key the browser sent that does not hold, or a message too long: nothing to retry.
            LOG.warnf("A push message could not be prepared (%s)", e.getClass().getSimpleName());
            return PushOutcome.REFUSED;
        }
        WebClient client = WebClient.create(
                vertx,
                new WebClientOptions()
                        .setFollowRedirects(false)
                        .setConnectTimeout((int) CONNECT_TIMEOUT.toMillis())
                        .setKeepAlive(false)
                        .setVerifyHost(true)
                        .setTrustAll(false)
                        .setUserAgent("planning-equipes-push"));
        try {
            HttpResponse<Void> response = client.request(
                            HttpMethod.POST,
                            SocketAddress.inetSocketAddress(
                                    target.port(), target.address().getHostAddress()),
                            new RequestOptions()
                                    .setHost(target.host())
                                    .setPort(target.port())
                                    .setURI(target.requestUri())
                                    .setSsl(true))
                    .ssl(true)
                    .timeout(TOTAL_TIMEOUT.toMillis())
                    .putHeader("Content-Encoding", "aes128gcm")
                    .putHeader("Content-Type", "application/octet-stream")
                    .putHeader("TTL", String.valueOf(TIME_TO_LIVE.toSeconds()))
                    .putHeader("Urgency", "normal")
                    .putHeader("Authorization", authorization)
                    .as(BodyCodec.none())
                    .sendBuffer(Buffer.buffer(body))
                    .toCompletionStage()
                    .toCompletableFuture()
                    .get(TOTAL_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
            return classify(response.statusCode());
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
            return PushOutcome.TRANSIENT;
        } catch (TimeoutException _) {
            return PushOutcome.TIMED_OUT;
        } catch (ExecutionException e) {
            // The cause is dropped on purpose: its message quotes the request line.
            return timedOut(e.getCause()) ? PushOutcome.TIMED_OUT : PushOutcome.TRANSIENT;
        } finally {
            client.close();
        }
    }

    /** A request or connection timeout, whichever Vert.x or Netty raises (the classes are internal). */
    private static boolean timedOut(Throwable cause) {
        return cause instanceof TimeoutException
                || cause != null && cause.getClass().getSimpleName().contains("Timeout");
    }

    /** What a status means for the sender (RFC 8030 section 5 and 8292 section 4). */
    static PushOutcome classify(int status) {
        if (status >= 200 && status < 300) {
            return PushOutcome.DELIVERED;
        }
        if (status == 404 || status == 410) {
            return PushOutcome.GONE;
        }
        if (status == 408 || status == 429 || status >= 500) {
            return PushOutcome.TRANSIENT;
        }
        return PushOutcome.REFUSED;
    }

    /** {@code scheme://host[:port]}, the audience a push service wants in the token. */
    private static String origin(OutboundGuard.Target target) {
        return "https://" + target.host() + (target.port() == 443 ? "" : ":" + target.port());
    }
}
