package dev.sylvain.planning.service;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.testing.OwnerSql;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.Test;

/**
 * What the pool does when the database drops its connections (a restart, a
 * failover): {@link EditionConnectionHook} fails on every dead connection it
 * is handed, and the pool must neither keep them nor lose their slot. The
 * server side of the application's connections is killed from the owner's
 * account, then requests run: they may fail while the dead ones are found, and
 * must then answer 200 again with the pool's counters back within bounds.
 */
@QuarkusTest
class ConnexionsMortesTest {

    @Inject
    AgroalDataSource dataSource;

    @Inject
    OwnerSql owner;

    @ConfigProperty(name = "quarkus.datasource.username")
    String applicationAccount;

    private int status() {
        return given().header("X-Edition-Id", "E1").get("/api/stands").statusCode();
    }

    @Test
    void killedConnectionsAreReplacedAndTheirSlotsGivenBack() throws Exception {
        // Warm several connections up so that more than one is dead afterwards.
        ExecutorService pool = Executors.newFixedThreadPool(6);
        try {
            run(pool);
            owner.count(
                    "SELECT count(pg_terminate_backend(pid)) FROM pg_stat_activity WHERE usename = ? AND pid <> pg_backend_pid()",
                    applicationAccount);
            run(pool); // the dead connections are found here, errors allowed
        } finally {
            pool.shutdown();
        }

        assertThat(status()).isEqualTo(200);
        assertThat(status()).isEqualTo(200);
        assertThat(dataSource.getMetrics().activeCount())
                .as("connections still counted as lent")
                .isZero();
        assertThat(dataSource.getMetrics().availableCount())
                .as("available slots")
                .isGreaterThanOrEqualTo(0);
    }

    private void run(ExecutorService pool) throws Exception {
        List<Future<Integer>> results = new ArrayList<>();
        for (int i = 0; i < 24; i++) {
            results.add(pool.submit(this::status));
        }
        for (Future<Integer> result : results) {
            result.get();
        }
    }
}
