package dev.sylvain.planning.service.push;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.EditionContext;
import dev.sylvain.planning.service.RateLimitVerdict;
import dev.sylvain.planning.service.SlidingWindowCounter;
import dev.sylvain.planning.service.notification.OutboundEditionPolicy;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import dev.sylvain.planning.service.webhook.OutboundGuard;
import dev.sylvain.planning.service.webhook.SecretCipher;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.jboss.logging.Logger;

/**
 * The experimental push notification of the espace (ADR 0139): registering a
 * device, withdrawing it, and telling its owner that something is waiting.
 *
 * <p><b>Best-effort, and never in the way.</b> {@link #notify} is called from the
 * places where the mail already leaves — the end of a publication, the day-before
 * reminder, the answer to an absence — and returns at once: it never throws,
 * and the sends run on a pool of their own, so a slow push service cannot hold
 * a mail back and a failing one cannot fail it. Every attempt reads the active
 * edition again ({@link OutboundEditionPolicy}): an edition that is not the one
 * under way sends nothing.</p>
 *
 * <p><b>What leaves is the fact, not the detail</b> ({@link PushKind}): a title
 * and a link to the person's espace, encrypted for their device alone.
 * An address that the push service says is gone (404, 410) is deleted at that
 * first answer; a transient failure is retried {@link #ATTEMPTS} times in all,
 * then recorded. A burst is told once a minute ({@link PushCoalescer}). Each
 * device's outcome is recorded like a mail's, never with its address.</p>
 *
 * <p><b>The addresses are secrets at rest</b>: an endpoint designates a phone,
 * so it is encrypted with the key of the webhook secrets ({@link SecretCipher},
 * hence {@code INSTANCE_SECRET_KEY}) and only its SHA-256 stays readable. The
 * feature is off on an instance without that key, without a coherent VAPID
 * pair, or on a demonstration instance.</p>
 */
@ApplicationScoped
public class PushService implements PushChannel {

    private static final Logger LOG = Logger.getLogger(PushService.class);

    /** Devices a person may register: a phone, a tablet, a spare. */
    public static final int MAX_DEVICES = 5;

    /** Tries per device and per message, the first included. */
    static final int ATTEMPTS = 3;

    /** The wait before the second and the third try. */
    private static final List<Duration> RETRY_DELAYS = List.of(Duration.ofSeconds(30), Duration.ofMinutes(2));

    /** One notification per person and per this. */
    static final Duration WINDOW = Duration.ofMinutes(1);

    /** A device that does not answer in time this many waves running is withdrawn. */
    static final int TIMEOUT_WAVES = 2;

    /** Registrations a person may make in a window: each one resolves a name a browser chose. */
    static final int SUBSCRIPTIONS_PER_WINDOW = 10;

    static final Duration SUBSCRIPTION_WINDOW = Duration.ofMinutes(10);

    /** The longest address a push service issues is far below this. */
    private static final int MAX_ENDPOINT = 2048;

    /** What the client sends to register a device: the three fields of {@code PushSubscription.toJSON()}. */
    public record PushSubscriptionRequest(String endpoint, String p256dh, String auth) {}

    /**
     * What the espace needs to draw its control.
     *
     * @param available  the instance offers push (keys set, demo off); false hides the control
     * @param publicKey  the VAPID public key the browser subscribes against, empty when unavailable
     * @param devices    how many devices this person registered
     * @param maxDevices the ceiling
     */
    public record PushStateView(boolean available, String publicKey, int devices, int maxDevices) {}

    private final VapidKeys keys;

    private final SecretCipher cipher;

    private final PushSubscriptionRepository subscriptions;

    private final PushDeliveryRepository deliveries;

    private final PushTransport transport;

    private final OutboundGuard guard;

    private final OutboundEditionPolicy policy;

    private final EditionContext editionContext;

    private final ReferenceDataService referenceData;

    private final ObjectMapper mapper;

    private final PushRunner runner;

    private final PushCoalescer coalescer;

    private final SlidingWindowCounter subscriptionRate = new SlidingWindowCounter();

    /** Waves a device has timed out in running, by id; in memory, a restart gives every device a clean slate. */
    private final Map<Long, Integer> timeouts = new ConcurrentHashMap<>();

    @Inject
    public PushService(
            VapidKeys keys,
            SecretCipher cipher,
            PushSubscriptionRepository subscriptions,
            PushDeliveryRepository deliveries,
            PushTransport transport,
            OutboundGuard guard,
            OutboundEditionPolicy policy,
            EditionContext editionContext,
            ReferenceDataService referenceData,
            ObjectMapper mapper,
            PushRunner runner) {
        this.keys = keys;
        this.cipher = cipher;
        this.subscriptions = subscriptions;
        this.deliveries = deliveries;
        this.transport = transport;
        this.guard = guard;
        this.policy = policy;
        this.editionContext = editionContext;
        this.referenceData = referenceData;
        this.mapper = mapper;
        this.runner = runner;
        this.coalescer = new PushCoalescer(Clock.systemUTC(), WINDOW, this::dispatch, runner::runLater);
    }

    /** Whether the instance offers push at all. */
    public boolean available() {
        return keys.usable() && cipher.available();
    }

    /** What the espace of {@code animateurId} shows. */
    public PushStateView state(String animateurId) {
        if (!available()) {
            return new PushStateView(false, "", 0, MAX_DEVICES);
        }
        return new PushStateView(true, keys.publicKey(), subscriptions.count(animateurId), MAX_DEVICES);
    }

    /**
     * Registers a device for {@code animateurId}, or registers it again.
     *
     * @throws BusinessError.Conflict when the instance does not offer push or the person holds the maximum
     * @throws BusinessError.Invalid  on an address the server may not call or a key that is not a P-256 key
     */
    public PushStateView subscribe(String animateurId, PushSubscriptionRequest subscription) {
        if (!available()) {
            throw new BusinessError.Conflict("Les notifications ne sont pas disponibles sur cette instance.");
        }
        String endpoint = subscription == null || subscription.endpoint() == null
                ? ""
                : subscription.endpoint().trim();
        if (endpoint.isEmpty() || endpoint.length() > MAX_ENDPOINT) {
            throw new BusinessError.Invalid("Adresse d'abonnement absente ou trop longue.");
        }
        byte[] p256dh;
        byte[] auth;
        try {
            p256dh = WebPushCrypto.fromBase64Url(subscription.p256dh());
            WebPushCrypto.publicKeyFromPoint(p256dh);
            auth = WebPushCrypto.fromBase64Url(subscription.auth());
            if (auth.length != 16) {
                throw new IllegalArgumentException("auth");
            }
        } catch (IllegalArgumentException | NullPointerException _) {
            throw new BusinessError.Invalid("Clés d'abonnement invalides.");
        }
        // Before the guard resolves a name a browser chose: that lookup is what a script would spend.
        RateLimitVerdict verdict = subscriptionRate.use(animateurId, SUBSCRIPTIONS_PER_WINDOW, SUBSCRIPTION_WINDOW);
        if (!verdict.autorise()) {
            throw new BusinessError.Conflict("Trop d'abonnements récents : réessayez dans "
                    + Math.max(1, (verdict.secondsBeforeNextTry() + 59) / 60) + " minute(s).");
        }
        try {
            guard.checkPublicForSend(endpoint);
        } catch (OutboundGuard.UnresolvedHost _) {
            throw new BusinessError.Invalid("L'adresse d'abonnement ne répond pas : réessayez dans un instant.");
        } catch (BusinessError.Invalid _) {
            // The guard's sentence names the host: the address came from a browser, it is not echoed.
            throw new BusinessError.Invalid("Adresse d'abonnement refusée.");
        }
        boolean saved = subscriptions.save(
                animateurId,
                fingerprint(endpoint),
                cipher.encrypt(endpoint),
                cipher.encrypt(WebPushCrypto.base64Url(p256dh) + " " + WebPushCrypto.base64Url(auth)),
                MAX_DEVICES);
        if (!saved) {
            throw new BusinessError.Conflict("Vous avez déjà " + MAX_DEVICES
                    + " appareils avec les notifications : désactivez-les sur l'un d'eux d'abord.");
        }
        return state(animateurId);
    }

    /** Withdraws one device of this person; withdrawing one that is not registered is not an error. */
    public PushStateView unsubscribe(String animateurId, String endpoint) {
        if (endpoint != null && !endpoint.isBlank()) {
            subscriptions.remove(animateurId, fingerprint(endpoint.trim()));
        }
        return state(animateurId);
    }

    /**
     * Tells {@code animateurId}, in the current edition, that {@code kind} happened. Returns at once and
     * never throws: what it does not do — no device, nothing configured, an edition that may not emit — it
     * does silently, and a failure is logged by its class alone.
     */
    @Override
    public void notify(String animateurId, PushKind kind) {
        try {
            if (!available()) {
                return;
            }
            String editionId = editionContext.editionIdCourant();
            if (!policy.mayEmit(editionId) || subscriptions.count(animateurId) == 0) {
                return;
            }
            coalescer.offer(new PushCoalescer.Key(editionId, animateurId), kind);
        } catch (RuntimeException e) {
            LOG.warnf("A push could not be queued (%s)", e.getClass().getSimpleName());
        }
    }

    private void dispatch(PushCoalescer.Key key, Set<PushKind> kinds) {
        runner.run(() -> editionContext.executeIn(key.editionId(), () -> sendToDevices(key.animateurId(), kinds)));
    }

    private void sendToDevices(String animateurId, Set<PushKind> kinds) {
        if (!policy.mayEmit(editionContext.editionIdCourant())) {
            return;
        }
        PushKind kind = PushKind.of(kinds);
        Optional<byte[]> payload = payload(animateurId, kind);
        if (payload.isEmpty()) {
            return;
        }
        for (PushSubscriptionRepository.Stored device : subscriptions.ofAnimateur(animateurId)) {
            attempt(device, kind, payload.get(), 1);
        }
    }

    private void attempt(PushSubscriptionRepository.Stored device, PushKind kind, byte[] payload, int number) {
        String endpoint;
        byte[] p256dh;
        byte[] auth;
        try {
            endpoint = cipher.decrypt(device.encryptedAddress());
            String[] parts = cipher.decrypt(device.encryptedKeys()).split(" ");
            p256dh = WebPushCrypto.fromBase64Url(parts[0]);
            auth = WebPushCrypto.fromBase64Url(parts[1]);
        } catch (RuntimeException e) {
            // A key changed, or a row altered: the person can withdraw the device and register it again.
            deliveries.record(
                    device.animateurId(),
                    kind,
                    PushDeliveryRepository.Status.ECHEC,
                    PushDeliveryRepository.Failure.ILLISIBLE);
            return;
        }
        PushOutcome outcome = transport.send(endpoint, p256dh, auth, payload);
        if (outcome != PushOutcome.TIMED_OUT) {
            timeouts.remove(device.id());
        }
        switch (outcome) {
            case DELIVERED -> deliveries.record(device.animateurId(), kind, PushDeliveryRepository.Status.ENVOYE, null);
            case GONE -> {
                subscriptions.delete(device.id());
                deliveries.record(device.animateurId(), kind, PushDeliveryRepository.Status.EXPIRE, null);
            }
            case FORBIDDEN -> {
                subscriptions.delete(device.id());
                deliveries.record(
                        device.animateurId(),
                        kind,
                        PushDeliveryRepository.Status.ECHEC,
                        PushDeliveryRepository.Failure.ADRESSE_INTERDITE);
            }
            case REFUSED ->
                deliveries.record(
                        device.animateurId(),
                        kind,
                        PushDeliveryRepository.Status.ECHEC,
                        PushDeliveryRepository.Failure.REFUSE);
            case TRANSIENT, TIMED_OUT -> {
                if (number == ATTEMPTS
                        && outcome == PushOutcome.TIMED_OUT
                        && timeouts.merge(device.id(), 1, Integer::sum) >= TIMEOUT_WAVES) {
                    // Twice in a row it held a worker for the whole wait: withdrawn like an expired address.
                    timeouts.remove(device.id());
                    subscriptions.delete(device.id());
                    deliveries.record(device.animateurId(), kind, PushDeliveryRepository.Status.EXPIRE, null);
                } else if (number < ATTEMPTS) {
                    String editionId = editionContext.editionIdCourant();
                    runner.runLater(
                            () -> editionContext.executeIn(editionId, () -> retry(device, kind, payload, number + 1)),
                            RETRY_DELAYS.get(number - 1));
                } else {
                    deliveries.record(
                            device.animateurId(),
                            kind,
                            PushDeliveryRepository.Status.ECHEC,
                            PushDeliveryRepository.Failure.TEMPORAIRE);
                }
            }
        }
    }

    /** Another try, unless the edition stopped emitting or the person withdrew the device meanwhile. */
    private void retry(PushSubscriptionRepository.Stored device, PushKind kind, byte[] payload, int number) {
        if (!policy.mayEmit(editionContext.editionIdCourant())) {
            return;
        }
        boolean stillThere =
                subscriptions.ofAnimateur(device.animateurId()).stream().anyMatch(stored -> stored.id() == device.id());
        if (stillThere) {
            attempt(device, kind, payload, number);
        }
    }

    /** The message: a title, a line, and where a tap goes — the person's own espace, never a name. */
    private Optional<byte[]> payload(String animateurId, PushKind kind) {
        Optional<String> token = referenceData.findAnimateur(animateurId).map(Animateur::getAccessToken);
        if (token.isEmpty()) {
            return Optional.empty();
        }
        try {
            return Optional.of(mapper.writeValueAsString(Map.of(
                            "title", kind.title(),
                            "body", kind.body(),
                            "url", "/animateur/" + token.get(),
                            "tag", kind.name()))
                    .getBytes(StandardCharsets.UTF_8));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("A push message could not be written", e);
        }
    }

    /** SHA-256 of the address, in hex: the only readable trace of a device. */
    static String fingerprint(String endpoint) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(endpoint.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }
}
