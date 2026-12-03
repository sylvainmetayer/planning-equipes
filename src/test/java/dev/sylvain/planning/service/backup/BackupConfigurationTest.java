package dev.sylvain.planning.service.backup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.Base64;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The retention decides what gets <b>deleted</b>. A value outside its bounds is
 * refused at boot rather than clamped: an operator who asked for thirty copies
 * and silently got ten finds out three weeks later, looking for one that was
 * never kept.
 */
class BackupConfigurationTest {

    @ParameterizedTest
    @ValueSource(ints = {1, 10, 30})
    void acceptsARetentionInsideItsBounds(int retention) {
        assertThatCode(() -> BackupConfiguration.checkRetention(retention)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, 31, 365})
    void refusesARetentionOutsideItsBounds(int retention) {
        assertThatThrownBy(() -> BackupConfiguration.checkRetention(retention))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("BACKUP_RETENTION");
    }

    private static BackupConfiguration with(String key) {
        return new BackupConfiguration(
                Optional.of("/backup"),
                10,
                "0 0 4 * * ?",
                "Europe/Paris",
                "pg_dump",
                "pg_restore",
                3,
                Duration.ofMinutes(30),
                Optional.ofNullable(key));
    }

    /** A key typed wrong must stop the boot, never become an unencrypted night nobody notices. */
    @Test
    void refusesAMalformedEncryptionKeyAtConstruction() {
        assertThatThrownBy(() -> with("dG9vIHNob3J0"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("BACKUP_ENCRYPTION_KEY");
    }

    @Test
    void anAbsentOrBlankKeyMeansNoEncryptionAndAGoodOneEnablesIt() {
        assertThat(with(null).cipher()).isEmpty();
        assertThat(with("  ").cipher()).isEmpty();
        assertThat(with(Base64.getEncoder().encodeToString(new byte[32])).cipher())
                .isPresent();
    }
}
