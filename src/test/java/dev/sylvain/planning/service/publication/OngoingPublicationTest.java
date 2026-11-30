package dev.sylvain.planning.service.publication;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.sylvain.planning.service.BusinessError;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class OngoingPublicationTest {

    @Test
    void twoPublicationsStartedTogetherSendOnce() throws Exception {
        OngoingPublication enCours = new OngoingPublication();
        AtomicInteger sending = new AtomicInteger();
        AtomicInteger refused = new AtomicInteger();
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(3);
        List<Future<?>> runs = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            runs.add(pool.submit(() -> {
                go.await();
                OngoingPublication.Claim claim;
                try {
                    claim = enCours.begin("e1");
                } catch (BusinessError.Conflict e) {
                    assertTrue(e.getMessage().startsWith("Publication en cours depuis "));
                    refused.incrementAndGet();
                    return null;
                }
                sending.incrementAndGet();
                Thread.sleep(200);
                enCours.end("e1", claim);
                return null;
            }));
        }
        go.countDown();
        for (Future<?> run : runs) {
            run.get();
        }
        pool.shutdown();
        assertEquals(1, sending.get());
        assertEquals(2, refused.get());
    }

    @Test
    void theRefusalSaysTheStartHourInTheInstanceZone() {
        OngoingPublication enCours = new OngoingPublication("Asia/Tokyo");
        enCours.begin("e1");

        var refus =
                org.junit.jupiter.api.Assertions.assertThrows(BusinessError.Conflict.class, () -> enCours.begin("e1"));

        var attendue = java.time.ZonedDateTime.now(java.time.ZoneId.of("Asia/Tokyo"));
        assertTrue(
                refus.getMessage().contains(attendue.format(java.time.format.DateTimeFormatter.ofPattern("HH 'h'"))));
    }

    @Test
    void progressionFollowsTheClaimAndAnotherEditionIsFree() {
        OngoingPublication enCours = new OngoingPublication();
        assertFalse(enCours.of("e1").enCours());
        OngoingPublication.Claim claim = enCours.begin("e1");
        claim.total(150);
        claim.advance();
        assertEquals(
                new OngoingPublication.ProgressionPublication(
                        true, enCours.of("e1").depuis(), 1, 150),
                enCours.of("e1"));
        enCours.end("e2", enCours.begin("e2"));
        assertThrows(BusinessError.Conflict.class, () -> enCours.begin("e1"));
        enCours.end("e1", claim);
        assertFalse(enCours.of("e1").enCours());
        enCours.end("e1", enCours.begin("e1"));
    }
}
