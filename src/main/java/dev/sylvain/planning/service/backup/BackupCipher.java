package dev.sylvain.planning.service.backup;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Encrypts a backup as a stream, with the JDK alone: AES-256-GCM over chunks,
 * so a dump of any size passes through a buffer of one chunk, and every byte
 * is authenticated.
 *
 * <p>The format, which anyone can read back without this code
 * ({@code site/src/docs/installer/sauvegarde-et-restauration.md}):</p>
 * <pre>
 * header (16 bytes) : "PLBK" | version 0x01 | chunk size (u32, big endian) | 7 random bytes
 * then, per chunk   : AES-256-GCM(plaintext chunk) = ciphertext | 16-byte tag
 * nonce of a chunk  : the 7 random bytes | chunk index (u32, big endian) | 0x01 on the last chunk, else 0x00
 * additional data   : the 16 header bytes
 * </pre>
 * <p>A chunk holds {@code chunk size} plaintext bytes, the last one fewer (or
 * as many, never zero unless the dump is empty). The index and the last-chunk
 * byte in the nonce are what make a reordered, dropped or cut-short stream
 * fail authentication instead of decrypting to a shorter dump. The random part
 * is new for every file, so a key never meets the same nonce twice.</p>
 *
 * <p>Run as a program, it is the decryption the restore script uses: the
 * encrypted file on standard input, the dump on standard output, the key in
 * {@code BACKUP_ENCRYPTION_KEY}. It needs no container and nothing but the JDK,
 * so it also runs from the application image with its entry point replaced.</p>
 */
public final class BackupCipher {

    static final byte[] MAGIC = "PLBK".getBytes(StandardCharsets.US_ASCII);
    static final int VERSION = 1;
    static final int HEADER_BYTES = 16;
    static final int TAG_BYTES = 16;
    static final int DEFAULT_CHUNK = 64 * 1024;
    private static final int MAX_CHUNK = 16 * 1024 * 1024;
    private static final int PREFIX_BYTES = 7;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final SecretKey key;

    private BackupCipher(SecretKey key) {
        this.key = key;
    }

    /**
     * @param base64Key 32 random bytes in base64 ({@code openssl rand -base64 32})
     * @throws IllegalStateException on anything else, naming the variable and never the value
     */
    public static BackupCipher withKey(String base64Key) {
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(base64Key.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("BACKUP_ENCRYPTION_KEY n'est pas du base64 valide.");
        }
        if (bytes.length != 32) {
            throw new IllegalStateException(
                    "BACKUP_ENCRYPTION_KEY doit faire 32 octets (256 bits) une fois décodée, pas " + bytes.length
                            + " : générez-la avec « openssl rand -base64 32 ».");
        }
        try {
            return new BackupCipher(new SecretKeySpec(bytes, "AES"));
        } finally {
            Arrays.fill(bytes, (byte) 0);
        }
    }

    /** A stream that encrypts what is written to it into {@code sink}; closing it seals the last chunk and closes {@code sink}. */
    public OutputStream encrypt(OutputStream sink) throws IOException {
        return new Encrypting(sink, DEFAULT_CHUNK);
    }

    OutputStream encrypt(OutputStream sink, int chunkSize) throws IOException {
        return new Encrypting(sink, chunkSize);
    }

    /**
     * Decrypts {@code in} into {@code out}.
     *
     * @throws IOException when the input is not an encrypted backup, or does not authenticate: a wrong key, a
     *         truncated file, an altered byte. What was written to {@code out} before the failure must be discarded
     */
    public void decrypt(InputStream in, OutputStream out) throws IOException {
        byte[] header = in.readNBytes(HEADER_BYTES);
        ByteBuffer head = ByteBuffer.wrap(header);
        if (header.length < HEADER_BYTES
                || !Arrays.equals(Arrays.copyOf(header, MAGIC.length), MAGIC)
                || header[MAGIC.length] != VERSION) {
            throw new IOException("Not an encrypted backup of this application (header missing or of another version)");
        }
        int chunk = head.getInt(MAGIC.length + 1);
        if (chunk < 1 || chunk > MAX_CHUNK) {
            throw new IOException("Not an encrypted backup of this application (chunk size out of bounds)");
        }
        byte[] prefix = Arrays.copyOfRange(header, HEADER_BYTES - PREFIX_BYTES, HEADER_BYTES);
        int full = chunk + TAG_BYTES;
        byte[] block = new byte[full];
        int length = in.readNBytes(block, 0, full);
        for (long index = 0; ; index++) {
            int next = length == full ? in.read() : -1;
            boolean last = next < 0;
            if (length < TAG_BYTES) {
                throw failure(null);
            }
            try {
                out.write(
                        cipher(Cipher.DECRYPT_MODE, prefix, index, last, header).doFinal(block, 0, length));
            } catch (GeneralSecurityException e) {
                throw failure(e);
            }
            if (last) {
                return;
            }
            block[0] = (byte) next;
            length = 1 + in.readNBytes(block, 1, full - 1);
        }
    }

    private static IOException failure(Exception cause) {
        return new IOException(
                "Cannot decrypt the backup: wrong BACKUP_ENCRYPTION_KEY, or the file is truncated or altered", cause);
    }

    private Cipher cipher(int mode, byte[] prefix, long index, boolean last, byte[] header)
            throws GeneralSecurityException {
        if (index > 0xFFFF_FFFFL) {
            throw new GeneralSecurityException("Too many chunks");
        }
        byte[] nonce = ByteBuffer.allocate(12)
                .put(prefix)
                .putInt((int) index)
                .put((byte) (last ? 1 : 0))
                .array();
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, key, new GCMParameterSpec(TAG_BYTES * 8, nonce));
        cipher.updateAAD(header);
        return cipher;
    }

    private final class Encrypting extends OutputStream {
        private final OutputStream sink;
        private final byte[] header;
        private final byte[] prefix = new byte[PREFIX_BYTES];
        private final byte[] buffer;
        private int filled;
        private long index;
        private boolean closed;

        Encrypting(OutputStream sink, int chunkSize) throws IOException {
            this.sink = sink;
            this.buffer = new byte[chunkSize];
            RANDOM.nextBytes(prefix);
            this.header = ByteBuffer.allocate(HEADER_BYTES)
                    .put(MAGIC)
                    .put((byte) VERSION)
                    .putInt(chunkSize)
                    .put(prefix)
                    .array();
            sink.write(header);
        }

        @Override
        public void write(int b) throws IOException {
            write(new byte[] {(byte) b}, 0, 1);
        }

        @Override
        public void write(byte[] bytes, int offset, int length) throws IOException {
            while (length > 0) {
                if (filled == buffer.length) {
                    // More data follows: this chunk is not the last.
                    seal(false);
                }
                int take = Math.min(length, buffer.length - filled);
                System.arraycopy(bytes, offset, buffer, filled, take);
                filled += take;
                offset += take;
                length -= take;
            }
        }

        private void seal(boolean last) throws IOException {
            try {
                sink.write(cipher(Cipher.ENCRYPT_MODE, prefix, index++, last, header)
                        .doFinal(buffer, 0, filled));
            } catch (GeneralSecurityException e) {
                throw new IOException("Cannot encrypt the backup", e);
            }
            filled = 0;
        }

        @Override
        public void flush() throws IOException {
            sink.flush();
        }

        @Override
        public void close() throws IOException {
            if (closed) {
                return;
            }
            closed = true;
            try {
                seal(true);
                sink.flush();
            } finally {
                Arrays.fill(buffer, (byte) 0);
                sink.close();
            }
        }
    }

    /**
     * The command line, for the restore script: {@code decrypt} (the default) reads the encrypted file on standard
     * input and writes the dump; {@code encrypt} does the reverse, for the safety dump the script writes.
     */
    public static void main(String[] args) {
        String mode = args.length > 0 ? args[0] : "decrypt";
        // Not System.out: a PrintStream swallows write errors, so a full disk would exit 0.
        System.exit(run(
                System.getenv("BACKUP_ENCRYPTION_KEY"),
                mode,
                System.in,
                new java.io.FileOutputStream(java.io.FileDescriptor.out),
                System.err));
    }

    static int run(String key, String mode, InputStream in, OutputStream out, java.io.PrintStream err) {
        if (key == null || key.isBlank()) {
            err.println("BACKUP_ENCRYPTION_KEY is not set");
            return 2;
        }
        if (!mode.equals("decrypt") && !mode.equals("encrypt")) {
            err.println("Usage: BackupCipher [decrypt|encrypt], standard input to standard output");
            return 2;
        }
        try {
            BackupCipher cipher = withKey(key);
            if (mode.equals("encrypt")) {
                try (OutputStream sink = cipher.encrypt(out)) {
                    in.transferTo(sink);
                }
                return 0;
            }
            cipher.decrypt(in, out);
            out.flush();
            return 0;
        } catch (IllegalStateException | IOException e) {
            err.println(e.getMessage());
            return 1;
        }
    }
}
