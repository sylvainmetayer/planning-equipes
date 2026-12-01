package dev.sylvain.planning.service.backup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The encrypted backup format: it must give back the exact bytes, refuse a
 * wrong key and anything cut or altered, and leave no readable trace of the
 * dump. Small chunks make the multi-chunk cases cheap.
 */
class BackupCipherTest {

    private static final int CHUNK = 64;
    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);
    private static final String OTHER_KEY =
            Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.US_ASCII));
    private static final byte[] DUMP_START =
            "PGDMP\u0001\u000e\u0000 a recognisable archive start".getBytes(StandardCharsets.UTF_8);

    private static byte[] random(int length) {
        byte[] bytes = new byte[length];
        new SecureRandom().nextBytes(bytes);
        if (length > DUMP_START.length) {
            System.arraycopy(DUMP_START, 0, bytes, 0, DUMP_START.length);
        }
        return bytes;
    }

    private static byte[] encrypt(String key, byte[] plain, int chunk) throws IOException {
        ByteArrayOutputStream file = new ByteArrayOutputStream();
        try (var stream = BackupCipher.withKey(key).encrypt(file, chunk)) {
            // Written in uneven pieces, as a process pipe delivers it.
            for (int at = 0; at < plain.length; at += 7) {
                stream.write(plain, at, Math.min(7, plain.length - at));
            }
        }
        return file.toByteArray();
    }

    private static byte[] decrypt(String key, byte[] file) throws IOException {
        ByteArrayOutputStream plain = new ByteArrayOutputStream();
        BackupCipher.withKey(key).decrypt(new ByteArrayInputStream(file), plain);
        return plain.toByteArray();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, CHUNK - 1, CHUNK, CHUNK + 1, 3 * CHUNK, 3 * CHUNK + 5, 100_000})
    void givesBackTheExactBytesOfAnySize(int size) throws IOException {
        byte[] plain = random(size);

        byte[] file = encrypt(KEY, plain, CHUNK);

        assertThat(decrypt(KEY, file)).isEqualTo(plain);
    }

    @Test
    void roundTripsWithTheDefaultChunkSizeToo() throws IOException {
        byte[] plain = random(3 * BackupCipher.DEFAULT_CHUNK + 11);
        ByteArrayOutputStream file = new ByteArrayOutputStream();
        try (var stream = BackupCipher.withKey(KEY).encrypt(file)) {
            stream.write(plain);
        }

        assertThat(decrypt(KEY, file.toByteArray())).isEqualTo(plain);
    }

    @Test
    void leavesNoPlaintextAndNeverEncryptsTwiceTheSameWay() throws IOException {
        byte[] plain = random(500);

        byte[] first = encrypt(KEY, plain, CHUNK);
        byte[] second = encrypt(KEY, plain, CHUNK);

        assertThat(new String(first, StandardCharsets.ISO_8859_1)).doesNotContain("PGDMP");
        assertThat(first).isNotEqualTo(second);
        assertThat(Arrays.copyOf(first, 4)).isEqualTo("PLBK".getBytes(StandardCharsets.US_ASCII));
    }

    @Test
    void refusesAWrongKey() throws IOException {
        byte[] file = encrypt(KEY, random(300), CHUNK);

        assertThatThrownBy(() -> decrypt(OTHER_KEY, file))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("wrong BACKUP_ENCRYPTION_KEY");
    }

    @Test
    void refusesAFileCutAnywhere() throws IOException {
        byte[] file = encrypt(KEY, random(3 * CHUNK + 5), CHUNK);
        int chunk = CHUNK + BackupCipher.TAG_BYTES;

        // Cut inside a chunk, exactly between two chunks, right after the header, and an empty file.
        for (int length : new int[] {
            file.length - 1,
            file.length - 10,
            BackupCipher.HEADER_BYTES + 2 * chunk,
            BackupCipher.HEADER_BYTES + chunk,
            BackupCipher.HEADER_BYTES,
            5,
            0
        }) {
            byte[] cut = Arrays.copyOf(file, length);
            assertThatThrownBy(() -> decrypt(KEY, cut)).as("cut at %d", length).isInstanceOf(IOException.class);
        }
    }

    @Test
    void refusesAnAlteredByteAnywhere() throws IOException {
        byte[] file = encrypt(KEY, random(2 * CHUNK + 3), CHUNK);

        for (int at = 0; at < file.length; at += 5) {
            byte[] altered = file.clone();
            altered[at] ^= 0x01;
            assertThatThrownBy(() -> decrypt(KEY, altered)).as("byte %d", at).isInstanceOf(IOException.class);
        }
    }

    @Test
    void refusesReorderedOrDuplicatedChunks() throws IOException {
        byte[] file = encrypt(KEY, random(3 * CHUNK), CHUNK);
        int chunk = CHUNK + BackupCipher.TAG_BYTES;
        byte[] swapped = file.clone();
        System.arraycopy(file, BackupCipher.HEADER_BYTES, swapped, BackupCipher.HEADER_BYTES + chunk, chunk);
        System.arraycopy(file, BackupCipher.HEADER_BYTES + chunk, swapped, BackupCipher.HEADER_BYTES, chunk);

        assertThatThrownBy(() -> decrypt(KEY, swapped)).isInstanceOf(IOException.class);
    }

    @Test
    void refusesWhatIsNotAnEncryptedBackup() {
        byte[] plainDump = "PGDMP\u0001\u000e\u0000 not encrypted at all".getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> decrypt(KEY, plainDump))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("Not an encrypted backup");
    }

    @Test
    void refusesAMalformedKeyWithoutEchoingIt() {
        String tooShort = Base64.getEncoder().encodeToString(new byte[16]);

        assertThatThrownBy(() -> BackupCipher.withKey(tooShort))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("BACKUP_ENCRYPTION_KEY")
                .hasMessageContaining("32 octets")
                .hasMessageNotContaining(tooShort);
        assertThatThrownBy(() -> BackupCipher.withKey("not base64 !!"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("base64");
    }

    /** The restore script runs exactly this entry point: file on standard input, dump on standard output. */
    @Test
    void theCommandLineEntryPointDecryptsAndReportsFailuresByItsExitCode() throws IOException {
        byte[] plain = random(1000);
        byte[] file = encrypt(KEY, plain, BackupCipher.DEFAULT_CHUNK);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();

        assertThat(BackupCipher.run(KEY, "decrypt", new ByteArrayInputStream(file), out, new PrintStream(err)))
                .isZero();
        assertThat(out.toByteArray()).isEqualTo(plain);

        assertThat(BackupCipher.run(OTHER_KEY, "decrypt", new ByteArrayInputStream(file), out, new PrintStream(err)))
                .isEqualTo(1);
        assertThat(BackupCipher.run(null, "decrypt", new ByteArrayInputStream(file), out, new PrintStream(err)))
                .isEqualTo(2);
        assertThat(err.toString(StandardCharsets.UTF_8)).contains("wrong BACKUP_ENCRYPTION_KEY");
    }

    /** What the script does for its safety dump: encrypt with the entry point, decrypt with the same one. */
    @Test
    void theCommandLineEncryptsWhatItDecryptsBack() throws IOException {
        byte[] plain = random(200_000);
        ByteArrayOutputStream file = new ByteArrayOutputStream();

        assertThat(BackupCipher.run(KEY, "encrypt", new ByteArrayInputStream(plain), file, System.err))
                .isZero();
        assertThat(decrypt(KEY, file.toByteArray())).isEqualTo(plain);
        assertThat(BackupCipher.run(
                        KEY,
                        "other",
                        new ByteArrayInputStream(plain),
                        file,
                        new PrintStream(new ByteArrayOutputStream())))
                .isEqualTo(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"encrypt", "decrypt"})
    void commandLineFailsWhenTheOutputCannotBeWritten(String mode) throws IOException {
        byte[] input = mode.equals("encrypt") ? random(1000) : encrypt(KEY, random(1000), CHUNK);
        java.io.OutputStream full = new java.io.OutputStream() {
            @Override
            public void write(int b) throws IOException {
                throw new IOException("No space left on device");
            }
        };
        ByteArrayOutputStream err = new ByteArrayOutputStream();

        int code = BackupCipher.run(KEY, mode, new ByteArrayInputStream(input), full, new PrintStream(err));

        assertThat(code).isNotZero();
        assertThat(err.toString(StandardCharsets.UTF_8)).contains("No space left");
    }
}
