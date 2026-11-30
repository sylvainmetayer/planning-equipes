package dev.sylvain.planning.service.push;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * The push service of the tests: nothing leaves the machine, every message the
 * application would have sent is recorded in clear, and what the service
 * answers is scripted. Replaces {@link WebPushSender} in every
 * {@code @QuarkusTest}, so no test can reach a real push service.
 */
@Alternative
@Priority(1)
@ApplicationScoped
public class RecordingPushTransport implements PushTransport {

    /** One message the application sent. */
    public record Sent(String address, String payload) {}

    private static final List<Sent> SENT = new ArrayList<>();

    private static final Deque<PushOutcome> SCRIPT = new ArrayDeque<>();

    @Override
    public synchronized PushOutcome send(String address, byte[] p256dh, byte[] auth, byte[] payload) {
        SENT.add(new Sent(address, new String(payload, StandardCharsets.UTF_8)));
        return SCRIPT.isEmpty() ? PushOutcome.DELIVERED : SCRIPT.poll();
    }

    /** Forgets what was sent and what was scripted. */
    public static synchronized void reset() {
        SENT.clear();
        SCRIPT.clear();
    }

    /** The next answers, one per send; delivered once the script is spent. */
    public static synchronized void script(PushOutcome... outcomes) {
        SCRIPT.addAll(List.of(outcomes));
    }

    public static synchronized List<Sent> sent() {
        return List.copyOf(SENT);
    }
}
