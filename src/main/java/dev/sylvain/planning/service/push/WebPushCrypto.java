package dev.sylvain.planning.service.push;

import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.AlgorithmParameters;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPrivateKeySpec;
import java.security.spec.ECPublicKeySpec;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * The cryptography of Web Push, written with the JDK alone: the encryption of
 * a message for a browser (RFC 8291, over the {@code aes128gcm} content coding
 * of RFC 8188) and the signature that identifies the application server to the
 * push service (VAPID, RFC 8292, a JWT signed with ES256).
 *
 * <p>Pure and static: no bean, no configuration, no network, no log. It holds
 * keys and the plaintext of a message, so it says nothing about them — an
 * exception names the step that failed, never a value. Its tests replay the
 * example values of the three RFCs, which is the only proof of conformity
 * worth having for code nobody else will read.</p>
 *
 * <p>Only the single-record form is written: a push message is one record
 * (RFC 8291 section 4) and the sender never needs more.</p>
 */
public final class WebPushCrypto {

    /** The record size announced in the header; a push service accepts nothing below 4096. */
    public static final int RECORD_SIZE = 4096;

    /** Octets of the AEAD tag. */
    private static final int TAG_BYTES = 16;

    /** Octets of an uncompressed P-256 point: {@code 0x04 || X || Y}. */
    public static final int POINT_BYTES = 65;

    /** The header before the key id: salt (16), record size (4), key id length (1). */
    private static final int HEADER_FIXED = 16 + 4 + 1;

    /** The delimiter that closes the last record (RFC 8188 section 2). */
    private static final byte LAST_RECORD = 0x02;

    private static final SecureRandom RANDOM = new SecureRandom();

    private static final Base64.Encoder B64URL = Base64.getUrlEncoder().withoutPadding();

    private WebPushCrypto() {}

    /* --------------------------- Encryption ------------------------------ */

    /**
     * Encrypts {@code plaintext} for the browser holding {@code uaPublic} and
     * {@code authSecret}, with a fresh sender key and salt. The result is the
     * body of the push request, to send with {@code Content-Encoding:
     * aes128gcm}.
     *
     * @param uaPublic   the subscription's {@code p256dh}, 65 octets
     * @param authSecret the subscription's {@code auth}, 16 octets
     */
    public static byte[] encrypt(byte[] plaintext, byte[] uaPublic, byte[] authSecret) {
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        return encrypt(plaintext, uaPublic, authSecret, newKeyPair(), salt);
    }

    /** As above with the sender key and the salt given: what the RFC example fixes. */
    static byte[] encrypt(byte[] plaintext, byte[] uaPublic, byte[] authSecret, KeyPair sender, byte[] salt) {
        if (authSecret.length != 16) {
            throw new IllegalArgumentException("The authentication secret must be 16 octets");
        }
        ECPublicKey receiver = publicKeyFromPoint(uaPublic);
        byte[] asPublic = point((ECPublicKey) sender.getPublic());
        byte[] ecdh = agree(sender.getPrivate(), receiver);
        // RFC 8291 section 3.3: the shared secret and the authentication secret make the IKM of RFC 8188.
        byte[] keyInfo = concat("WebPush: info\0".getBytes(StandardCharsets.US_ASCII), uaPublic, asPublic);
        byte[] ikm = hkdf(authSecret, ecdh, keyInfo, 32);
        return aes128gcm(plaintext, ikm, salt, asPublic);
    }

    /**
     * RFC 8188 section 2 for a single record: {@code salt || rs || idlen ||
     * keyid || ciphertext}, the key and the nonce derived from {@code ikm}
     * and {@code salt}.
     */
    static byte[] aes128gcm(byte[] plaintext, byte[] ikm, byte[] salt, byte[] keyId) {
        if (salt.length != 16) {
            throw new IllegalArgumentException("The salt must be 16 octets");
        }
        int room = RECORD_SIZE - TAG_BYTES - 1 - HEADER_FIXED - keyId.length;
        if (plaintext.length > room) {
            throw new IllegalArgumentException(
                    "The message does not fit in one record: " + plaintext.length + " > " + room);
        }
        byte[] cek = hkdf(salt, ikm, "Content-Encoding: aes128gcm\0".getBytes(StandardCharsets.US_ASCII), 16);
        byte[] nonce = hkdf(salt, ikm, "Content-Encoding: nonce\0".getBytes(StandardCharsets.US_ASCII), 12);
        byte[] padded = Arrays.copyOf(plaintext, plaintext.length + 1);
        padded[plaintext.length] = LAST_RECORD;
        byte[] sealed;
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(cek, "AES"), new GCMParameterSpec(TAG_BYTES * 8, nonce));
            sealed = cipher.doFinal(padded);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("The message could not be encrypted", e);
        }
        return ByteBuffer.allocate(HEADER_FIXED + keyId.length + sealed.length)
                .put(salt)
                .putInt(RECORD_SIZE)
                .put((byte) keyId.length)
                .put(keyId)
                .put(sealed)
                .array();
    }

    /** HKDF with SHA-256 (RFC 5869), extract then expand, for an output of at most 32 octets. */
    static byte[] hkdf(byte[] salt, byte[] ikm, byte[] info, int length) {
        byte[] prk = hmac(salt, ikm);
        return Arrays.copyOf(hmac(prk, concat(info, new byte[] {1})), length);
    }

    private static byte[] hmac(byte[] key, byte[] data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.length == 0 ? new byte[32] : key, "HmacSHA256"));
            return mac.doFinal(data);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA-256 is unavailable", e);
        }
    }

    private static byte[] agree(PrivateKey own, PublicKey other) {
        try {
            KeyAgreement agreement = KeyAgreement.getInstance("ECDH");
            agreement.init(own);
            agreement.doPhase(other, true);
            return agreement.generateSecret();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("The key agreement failed", e);
        }
    }

    /* ------------------------------- VAPID -------------------------------- */

    /**
     * The value of the {@code Authorization} header (RFC 8292 section 3):
     * {@code vapid t=<jwt>, k=<public key>}.
     *
     * @param audience  the origin of the push service ({@code https://host})
     * @param subject   a {@code mailto:} or {@code https:} contact of the operator
     * @param expiresAt epoch second after which the token is refused, at most 24 h ahead
     */
    public static String vapidAuthorization(
            String audience, String subject, long expiresAt, PrivateKey signing, byte[] publicKey) {
        String header = B64URL.encodeToString("{\"typ\":\"JWT\",\"alg\":\"ES256\"}".getBytes(StandardCharsets.UTF_8));
        String claims = "{\"aud\":" + json(audience) + ",\"exp\":" + expiresAt + ",\"sub\":" + json(subject) + "}";
        String body = B64URL.encodeToString(claims.getBytes(StandardCharsets.UTF_8));
        String signed = header + "." + body;
        return "vapid t=" + signed + "."
                + B64URL.encodeToString(signEs256(signed.getBytes(StandardCharsets.US_ASCII), signing)) + ", k="
                + B64URL.encodeToString(publicKey);
    }

    /**
     * ES256: ECDSA over P-256 and SHA-256, in the form JWS wants — the 32 octets
     * of R followed by the 32 of S. {@link Signature} answers a DER sequence,
     * which a push service rejects.
     */
    static byte[] signEs256(byte[] data, PrivateKey key) {
        try {
            Signature signature = Signature.getInstance("SHA256withECDSA");
            signature.initSign(key);
            signature.update(data);
            return derToRaw(signature.sign());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("The token could not be signed", e);
        }
    }

    /** {@code SEQUENCE { INTEGER r, INTEGER s }} to {@code r || s}, each left-padded to 32 octets. */
    static byte[] derToRaw(byte[] der) {
        int offset = (der[1] & 0x80) == 0 ? 2 : 2 + (der[1] & 0x7F); // a long-form length from 128 octets
        byte[] raw = new byte[64];
        for (int part = 0; part < 2; part++) {
            int length = der[offset + 1] & 0xFF;
            byte[] integer = Arrays.copyOfRange(der, offset + 2, offset + 2 + length);
            // A leading zero keeps a high-bit integer positive: the unsigned reading drops it.
            copyUnsigned(new BigInteger(1, integer), raw, part * 32);
            offset += 2 + length;
        }
        return raw;
    }

    /** The reverse, to verify a JWS signature with {@link Signature}: what the tests need. */
    static byte[] rawToDer(byte[] raw) {
        byte[] r = derInteger(Arrays.copyOfRange(raw, 0, 32));
        byte[] s = derInteger(Arrays.copyOfRange(raw, 32, 64));
        int length = 2 + r.length + 2 + s.length;
        ByteBuffer der = ByteBuffer.allocate(2 + length);
        der.put((byte) 0x30)
                .put((byte) length)
                .put((byte) 0x02)
                .put((byte) r.length)
                .put(r);
        der.put((byte) 0x02).put((byte) s.length).put(s);
        return der.array();
    }

    private static byte[] derInteger(byte[] unsigned) {
        return new BigInteger(1, unsigned).toByteArray();
    }

    private static String json(String text) {
        StringBuilder out = new StringBuilder("\"");
        for (char c : text.toCharArray()) {
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.append('"').toString();
    }

    /* ------------------------------ Keys ---------------------------------- */

    private static ECParameterSpec p256() {
        try {
            AlgorithmParameters parameters = AlgorithmParameters.getInstance("EC");
            parameters.init(new ECGenParameterSpec("secp256r1"));
            return parameters.getParameterSpec(ECParameterSpec.class);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("P-256 is unavailable", e);
        }
    }

    /** A fresh P-256 key pair. */
    public static KeyPair newKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec("secp256r1"), RANDOM);
            return generator.generateKeyPair();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("A key pair could not be generated", e);
        }
    }

    /** The private key whose 32-octet scalar is {@code scalar}. */
    public static PrivateKey privateKeyFromScalar(byte[] scalar) {
        try {
            return KeyFactory.getInstance("EC")
                    .generatePrivate(new ECPrivateKeySpec(new BigInteger(1, scalar), p256()));
        } catch (GeneralSecurityException e) {
            throw new IllegalArgumentException("Not a P-256 private key", e);
        }
    }

    /**
     * The public key of an uncompressed point, checked to be on the curve: an
     * invalid point is the classic way to make a key agreement leak (RFC 8291
     * section 7), and the browser chooses this one.
     */
    public static ECPublicKey publicKeyFromPoint(byte[] point) {
        if (point == null || point.length != POINT_BYTES || point[0] != 0x04) {
            throw new IllegalArgumentException("Not an uncompressed P-256 point");
        }
        ECParameterSpec spec = p256();
        BigInteger x = new BigInteger(1, Arrays.copyOfRange(point, 1, 33));
        BigInteger y = new BigInteger(1, Arrays.copyOfRange(point, 33, 65));
        BigInteger p = ((java.security.spec.ECFieldFp) spec.getCurve().getField()).getP();
        BigInteger left = y.multiply(y).mod(p);
        BigInteger right = x.pow(3)
                .add(spec.getCurve().getA().multiply(x))
                .add(spec.getCurve().getB())
                .mod(p);
        if (x.compareTo(p) >= 0 || y.compareTo(p) >= 0 || !left.equals(right)) {
            throw new IllegalArgumentException("The point is not on the P-256 curve");
        }
        try {
            return (ECPublicKey)
                    KeyFactory.getInstance("EC").generatePublic(new ECPublicKeySpec(new ECPoint(x, y), spec));
        } catch (GeneralSecurityException e) {
            throw new IllegalArgumentException("Not a P-256 public key", e);
        }
    }

    /** The uncompressed point of a public key: {@code 0x04 || X || Y}. */
    public static byte[] point(ECPublicKey key) {
        byte[] out = new byte[POINT_BYTES];
        out[0] = 0x04;
        copyUnsigned(key.getW().getAffineX(), out, 1);
        copyUnsigned(key.getW().getAffineY(), out, 33);
        return out;
    }

    private static void copyUnsigned(BigInteger value, byte[] target, int offset) {
        byte[] bytes = value.toByteArray();
        int start = bytes.length > 32 ? bytes.length - 32 : 0;
        System.arraycopy(bytes, start, target, offset + 32 - (bytes.length - start), bytes.length - start);
    }

    /** The key pair of an operator: its scalar (the private key) and its point (the public key). */
    public static byte[] scalar(PrivateKey key) {
        byte[] out = new byte[32];
        copyUnsigned(((java.security.interfaces.ECPrivateKey) key).getS(), out, 0);
        return out;
    }

    public static String base64Url(byte[] bytes) {
        return B64URL.encodeToString(bytes);
    }

    /** Decodes unpadded or padded base64url, the form browsers and the RFCs write keys in. */
    public static byte[] fromBase64Url(String text) {
        return Base64.getUrlDecoder().decode(text.trim());
    }

    private static byte[] concat(byte[]... parts) {
        int length = 0;
        for (byte[] part : parts) {
            length += part.length;
        }
        byte[] out = new byte[length];
        int at = 0;
        for (byte[] part : parts) {
            System.arraycopy(part, 0, out, at, part.length);
            at += part.length;
        }
        return out;
    }
}
