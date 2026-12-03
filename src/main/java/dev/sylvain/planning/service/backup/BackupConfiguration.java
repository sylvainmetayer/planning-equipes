package dev.sylvain.planning.service.backup;

import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

/**
 * Everything the automatic backup reads from the deployment: where the dumps
 * go, how many are kept, and how the dump itself is produced.
 *
 * <p>The directory is the switch. Left empty — the default — nothing is
 * scheduled: an application that writes nothing to disk keeps writing nothing
 * until an operator has mounted a volume and named it. Which is also why the
 * retention lives here and not in the database: both answers belong to the
 * machine holding the files, not to a screen.</p>
 *
 * <p>A retention outside its bounds <b>refuses the boot</b>. Clamping it would
 * be the worse failure: an operator who asked for thirty dumps and silently got
 * ten only finds out on the day they go looking for the one from three weeks
 * ago.</p>
 */
@ApplicationScoped
public class BackupConfiguration {

    public static final int RETENTION_MIN = 1;
    public static final int RETENTION_MAX = 30;
    public static final int RETENTION_DEFAULT = 10;

    private final Optional<String> directory;
    private final int retention;
    private final String cron;
    private final String zone;
    private final String pgDump;
    private final String pgRestore;
    private final int freeSpaceFactor;
    private final Duration timeout;
    private final Optional<BackupCipher> cipher;

    @Inject
    public BackupConfiguration(
            @ConfigProperty(name = "planning.backup.directory") Optional<String> directory,
            @ConfigProperty(name = "planning.backup.retention", defaultValue = "10") int retention,
            @ConfigProperty(name = "planning.backup.cron", defaultValue = "0 0 4 * * ?") String cron,
            @ConfigProperty(name = "planning.backup.zone", defaultValue = "Europe/Paris") String zone,
            @ConfigProperty(name = "planning.backup.pg-dump", defaultValue = "pg_dump") String pgDump,
            @ConfigProperty(name = "planning.backup.pg-restore", defaultValue = "pg_restore") String pgRestore,
            @ConfigProperty(name = "planning.backup.free-space-factor", defaultValue = "3") int freeSpaceFactor,
            @ConfigProperty(name = "planning.backup.timeout", defaultValue = "PT30M") Duration timeout,
            @ConfigProperty(name = "planning.backup.encryption-key") Optional<String> encryptionKey) {
        this.directory = directory;
        this.retention = retention;
        this.cron = cron;
        this.zone = zone;
        this.pgDump = pgDump;
        this.pgRestore = pgRestore;
        this.freeSpaceFactor = freeSpaceFactor;
        this.timeout = timeout;
        // Read here, not at the first dump: a key of the wrong length refuses the boot instead of
        // failing every night, and the value is never kept beyond the cipher.
        this.cipher = encryptionKey
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .map(BackupCipher::withKey);
    }

    /** Fails the boot rather than let a nonsensical retention decide what gets deleted. */
    void validate(@Observes StartupEvent startup) {
        checkRetention(retention);
        if (freeSpaceFactor < 0) {
            throw new IllegalStateException(
                    "planning.backup.free-space-factor (BACKUP_FREE_SPACE_FACTOR) must be 0 or more, found: "
                            + freeSpaceFactor);
        }
    }

    /** Said once: dumps hold minors' data, and without the key they are written as they come. */
    void warnWhenNotEncrypted(@Observes StartupEvent startup) {
        if (configured() && cipher.isEmpty()) {
            Logger.getLogger(BackupConfiguration.class)
                    .warn("Backups are written unencrypted: set BACKUP_ENCRYPTION_KEY (openssl rand -base64 32)"
                            + " to encrypt them, and keep that key apart from the backups");
        }
    }

    static void checkRetention(int retention) {
        if (retention < RETENTION_MIN || retention > RETENTION_MAX) {
            throw new IllegalStateException("planning.backup.retention (BACKUP_RETENTION) must be between "
                    + RETENTION_MIN + " and " + RETENTION_MAX + ", found: " + retention);
        }
    }

    /** {@code true} once a destination directory is configured; nothing runs before that. */
    public boolean configured() {
        return targetDirectory().isPresent();
    }

    public Optional<Path> targetDirectory() {
        return directory.map(String::trim).filter(value -> !value.isEmpty()).map(Path::of);
    }

    /** The cipher of the dumps, empty when no {@code BACKUP_ENCRYPTION_KEY} is set. */
    public Optional<BackupCipher> cipher() {
        return cipher;
    }

    public int retention() {
        return retention;
    }

    public String cron() {
        return cron;
    }

    public String zone() {
        return zone;
    }

    public String pgDumpCommand() {
        return pgDump;
    }

    public String pgRestoreCommand() {
        return pgRestore;
    }

    /** Room wanted on the volume, in multiples of the last dump's size; {@code 0} turns the check off. */
    public int freeSpaceFactor() {
        return freeSpaceFactor;
    }

    public Duration timeout() {
        return timeout;
    }
}
