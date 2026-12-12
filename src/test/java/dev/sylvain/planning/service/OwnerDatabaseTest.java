package dev.sylvain.planning.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class OwnerDatabaseTest {

    @Test
    void refusesAProductionBootWithoutTheOwnerAccount() {
        assertThatThrownBy(() -> OwnerDatabase.checkOwner(null, "s3cret-Xy", false))
                .hasMessageContaining("DB_OWNER_USER")
                .hasMessageContaining("documentation d'installation");
        assertThatThrownBy(() -> OwnerDatabase.checkOwner(" ", "s3cret-Xy", false))
                .hasMessageContaining("DB_OWNER_USER");
    }

    @Test
    void refusesTheShippedOrAnEmptyOwnerPassword() {
        assertThatThrownBy(() -> OwnerDatabase.checkOwner("festival", "festival", false))
                .hasMessageContaining("DB_OWNER_PASSWORD");
        assertThatThrownBy(() -> OwnerDatabase.checkOwner("festival", "", true))
                .hasMessageContaining("DB_OWNER_PASSWORD");
    }

    @Test
    void acceptsAChosenOwnerAccount() {
        assertThatCode(() -> OwnerDatabase.checkOwner("festival", "s3cret-Xy", false))
                .doesNotThrowAnyException();
        assertThatCode(() -> OwnerDatabase.checkOwner("festival", "festival", true))
                .doesNotThrowAnyException();
    }
}
