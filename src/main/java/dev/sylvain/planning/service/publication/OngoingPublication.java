package dev.sylvain.planning.service.publication;

import dev.sylvain.planning.service.BusinessError;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * Which editions have a publication under way, and how far it got.
 *
 * <p>The claim is taken before anything is read or sent and is the only thing
 * that keeps two clicks — two tabs, two accounts — from mailing everybody
 * twice: the second finds the first and is refused with its start time.
 * shortcut: in memory, so it holds on the one instance the application is
 * (a single service, no cluster); a restart mid-publication drops the claim,
 * which is right since the send died with it, and the per-person ledger tells
 * the next publication who is already done.</p>
 */
@ApplicationScoped
public class OngoingPublication {

    private static final DateTimeFormatter HEURE = DateTimeFormatter.ofPattern("HH 'h' mm");

    /**
     * @param enCours a publication of this edition is sending right now
     * @param depuis  when it started, {@code null} when none is under way
     * @param envoyes people handled so far (sent, failed or without address)
     * @param total   people it addresses; 0 until the recipients are known
     */
    public record ProgressionPublication(
            boolean enCours, @Schema(nullable = true) Instant depuis, int envoyes, int total) {}

    /** The claim of one publication, advanced person by person. */
    public static final class Claim {
        private final Instant depuis = Instant.now();
        private final AtomicInteger envoyes = new AtomicInteger();
        private volatile int total;
        private final java.util.concurrent.atomic.AtomicReference<Runnable> onAdvance =
                new java.util.concurrent.atomic.AtomicReference<>(() -> {});

        public void total(int total) {
            this.total = total;
        }

        /** Told after each person: a background send renews its lease in the database there. */
        public void onAdvance(Runnable onAdvance) {
            this.onAdvance.set(onAdvance);
        }

        public void advance() {
            envoyes.incrementAndGet();
            onAdvance.get().run();
        }
    }

    private final ZoneId zone;

    @Inject
    public OngoingPublication(@ConfigProperty(name = "planning.notifications.zone") String zone) {
        this.zone = ZoneId.of(zone);
    }

    /** Outside CDI (the unit tests): Paris time. */
    public OngoingPublication() {
        this("Europe/Paris");
    }

    private final Map<String, Claim> claims = new ConcurrentHashMap<>();

    /** @throws BusinessError.Conflict when this edition already has a publication under way */
    public Claim begin(String editionId) {
        Claim claim = new Claim();
        Claim existing = claims.putIfAbsent(editionId, claim);
        if (existing != null) {
            throw new BusinessError.Conflict("Publication en cours depuis "
                    + HEURE.format(ZonedDateTime.ofInstant(existing.depuis, zone))
                    + " : attendez qu'elle se termine.");
        }
        return claim;
    }

    public void end(String editionId, Claim claim) {
        claims.remove(editionId, claim);
    }

    public ProgressionPublication of(String editionId) {
        Claim claim = claims.get(editionId);
        return claim == null
                ? new ProgressionPublication(false, null, 0, 0)
                : new ProgressionPublication(true, claim.depuis, claim.envoyes.get(), claim.total);
    }
}
