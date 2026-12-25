package dev.sylvain.planning.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.arc.Arc;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;

/**
 * A cold edition cache and as many simultaneous borrows as the pool has connections: the hook reads the active
 * edition while it already holds the borrowed connection, so a read through a second connection would leave
 * every thread waiting for one none can give back, until the acquisition timeout.
 */
@QuarkusTest
@TestProfile(PoolSatureCacheFroidTest.Profil.class)
class PoolSatureCacheFroidTest {

    private static final int POOL = 3;

    public static class Profil implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of(
                    "quarkus.datasource.jdbc.max-size",
                    String.valueOf(POOL),
                    "quarkus.datasource.jdbc.acquisition-timeout",
                    "3S");
        }
    }

    @Inject
    DataSource dataSource;

    @Inject
    EditionContext editionContext;

    @Test
    void aColdCacheAndASaturatedPoolDoNotWaitForEachOther() throws Exception {
        ExecutorService threads = Executors.newFixedThreadPool(POOL);
        try {
            for (int round = 0; round < 30; round++) {
                editionContext.invaliderCache();
                CyclicBarrier together = new CyclicBarrier(POOL);
                List<Future<?>> borrows = new ArrayList<>();
                for (int i = 0; i < POOL; i++) {
                    borrows.add(threads.submit(() -> {
                        // A request context no client opened: the one that falls back on the active edition.
                        var context = Arc.container().requestContext();
                        context.activate();
                        try {
                            together.await();
                            try (Connection connection = dataSource.getConnection()) {
                                assertThat(connection.isValid(1)).isTrue();
                            }
                        } finally {
                            context.terminate();
                        }
                        return null;
                    }));
                }
                for (Future<?> borrow : borrows) {
                    borrow.get(); // an acquisition timeout surfaces here
                }
            }
        } finally {
            threads.shutdownNow();
        }
    }
}
