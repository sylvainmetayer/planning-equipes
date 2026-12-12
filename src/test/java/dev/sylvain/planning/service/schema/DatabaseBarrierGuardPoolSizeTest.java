package dev.sylvain.planning.service.schema;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class DatabaseBarrierGuardPoolSizeTest {

    @Test
    void aPoolOfOneIsRefusedWithTheVariableNamed() {
        assertThatThrownBy(() -> DatabaseBarrierGuard.checkPoolSize(1))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("QUARKUS_DATASOURCE_JDBC_MAX_SIZE");
    }

    @Test
    void aPoolOfTwoIsAccepted() {
        assertThatCode(() -> DatabaseBarrierGuard.checkPoolSize(2)).doesNotThrowAnyException();
    }
}
