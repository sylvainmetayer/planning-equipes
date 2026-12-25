package dev.sylvain.planning.service.apikey;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.domain.Edition;
import dev.sylvain.planning.service.edition.EditionService;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Deleting an edition takes it out of the scope of the named keys, as it withdraws the rights of the accounts. */
@QuarkusTest
class ApiKeyEditionDeletionTest {

    @Inject
    ApiKeyService keys;

    @Inject
    EditionService editions;

    @Inject
    dev.sylvain.planning.testing.OwnerDataSource dataSource;

    @AfterEach
    void clean() throws Exception {
        try (Connection c = dataSource.getConnection();
                PreparedStatement ps = c.prepareStatement("DELETE FROM cle_api")) {
            ps.executeUpdate();
        }
        keys.invalidate();
    }

    private List<String> scopeOf(String id) {
        return keys.list().stream()
                .filter(key -> key.id().equals(id))
                .findFirst()
                .orElseThrow()
                .editions();
    }

    @Test
    void aDeletedEditionLeavesTheScopeOfTheKeys() {
        String gone = editions.create(new Edition(null, "SUPPR-" + UUID.randomUUID(), false, null))
                .getId();
        String id = keys.create("lecteur", "LECTEUR", List.of("E1", gone), null)
                .cle()
                .id();
        assertThat(scopeOf(id)).containsExactlyInAnyOrder("E1", gone);

        editions.delete(gone);

        assertThat(scopeOf(id)).containsExactly("E1");
    }
}
