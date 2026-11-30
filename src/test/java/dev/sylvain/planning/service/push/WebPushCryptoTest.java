package dev.sylvain.planning.service.push;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

/**
 * The cryptography of Web Push against the example values of the RFCs that
 * define it — RFC 8291 (section 5 and appendix A), RFC 8188 (section 3.1) and
 * RFC 8292 (section 2.4). Nothing here was derived by this code: the inputs and
 * the expected bytes are the RFCs' own, whitespace removed.
 */
class WebPushCryptoTest {

    private static byte[] b64(String text) {
        return WebPushCrypto.fromBase64Url(text.replaceAll("\\s+", ""));
    }

    // ----- RFC 8291, section 5 and appendix A -----

    private static final String AUTH = "BTBZMqHH6r4Tts7J_aSIgg";
    private static final String UA_PUBLIC = """
            BCVxsr7N_eNgVRqvHtD0zTZsEc6-VV-JvLexhqUzORcx
            aOzi6-AYWXvTBHm4bjyPjs7Vd8pZGH6SRpkNtoIAiw4""";
    private static final String UA_PRIVATE = "q1dXpw3UpT5VOmu_cf_v6ih07Aems3njxI-JWgLcM94";
    private static final String AS_PUBLIC = """
            BP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIg
            Dll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A8""";
    private static final String AS_PRIVATE = "yfWPiYE-n46HLnH0KqZOF1fJJU3MYrct3AELtAQ-oRw";
    private static final String SALT = "DGv6ra1nlYgDCS1FRnbzlw";
    private static final String PLAINTEXT = "When I grow up, I want to be a watermelon";
    private static final String MESSAGE = """
            DGv6ra1nlYgDCS1FRnbzlwAAEABBBP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27ml
            mlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A_yl95bQpu6cVPT
            pK4Mqgkf1CXztLVBSt2Ks3oZwbuwXPXLWyouBWLVWGNWQexSgSxsj_Qulcy4a-fN""";

    private static KeyPair senderOfTheRfc() {
        return new KeyPair(
                WebPushCrypto.publicKeyFromPoint(b64(AS_PUBLIC)), WebPushCrypto.privateKeyFromScalar(b64(AS_PRIVATE)));
    }

    @Test
    void theMessageOfRfc8291Section5IsReproducedByteForByte() {
        byte[] body = WebPushCrypto.encrypt(
                PLAINTEXT.getBytes(StandardCharsets.UTF_8), b64(UA_PUBLIC), b64(AUTH), senderOfTheRfc(), b64(SALT));

        assertThat(body).isEqualTo(b64(MESSAGE));
        // 86 of header, the 41 of the text, the delimiter and the tag (the RFC's own Content-Length says 145).
        assertThat(body).hasSize(86 + PLAINTEXT.length() + 1 + 16);
    }

    @Test
    void theIntermediateValuesOfAppendixAAreReproduced() {
        // ecdh_secret, PRK_key, IKM, CEK and NONCE of the appendix, one by one.
        byte[] ecdh = ecdhOf(b64(AS_PRIVATE), b64(UA_PUBLIC));
        assertThat(ecdh).isEqualTo(b64("kyrL1jIIOHEzg3sM2ZWRHDRB62YACZhhSlknJ672kSs"));
        byte[] keyInfo = concat("WebPush: info\0".getBytes(StandardCharsets.US_ASCII), b64(UA_PUBLIC), b64(AS_PUBLIC));
        byte[] ikm = WebPushCrypto.hkdf(b64(AUTH), ecdh, keyInfo, 32);
        assertThat(ikm).isEqualTo(b64("S4lYMb_L0FxCeq0WhDx813KgSYqU26kOyzWUdsXYyrg"));
        assertThat(WebPushCrypto.hkdf(
                        b64(SALT), ikm, "Content-Encoding: aes128gcm\0".getBytes(StandardCharsets.US_ASCII), 16))
                .isEqualTo(b64("oIhVW04MRdy2XN9CiKLxTg"));
        assertThat(WebPushCrypto.hkdf(
                        b64(SALT), ikm, "Content-Encoding: nonce\0".getBytes(StandardCharsets.US_ASCII), 12))
                .isEqualTo(b64("4h_95klXJ5E_qnoN"));
    }

    @Test
    void theReceiverOfTheRfcOpensWhatWeEncryptWithFreshKeys() throws Exception {
        byte[] body = WebPushCrypto.encrypt(
                "Une nouveauté dans votre espace".getBytes(StandardCharsets.UTF_8), b64(UA_PUBLIC), b64(AUTH));

        assertThat(openAsTheBrowserDoes(body)).isEqualTo("Une nouveauté dans votre espace");
        // Two messages never share a salt nor a sender key.
        assertThat(WebPushCrypto.encrypt(new byte[] {1}, b64(UA_PUBLIC), b64(AUTH)))
                .isNotEqualTo(WebPushCrypto.encrypt(new byte[] {1}, b64(UA_PUBLIC), b64(AUTH)));
    }

    @Test
    void aPublicKeyOffTheCurveIsRefused() {
        byte[] point = b64(UA_PUBLIC);
        point[64] ^= 0x01;

        assertThatThrownBy(() -> WebPushCrypto.publicKeyFromPoint(point))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not on the P-256 curve");
        assertThatThrownBy(() -> WebPushCrypto.publicKeyFromPoint(new byte[65]))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WebPushCrypto.encrypt(new byte[1], point, b64(AUTH)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aMessageThatDoesNotFitInOneRecordIsRefused() {
        assertThatThrownBy(() -> WebPushCrypto.encrypt(new byte[4000], b64(UA_PUBLIC), b64(AUTH)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("does not fit");
        assertThat(WebPushCrypto.encrypt(new byte[3900], b64(UA_PUBLIC), b64(AUTH)))
                .hasSizeLessThan(4096);
    }

    // ----- RFC 8188, section 3.1 -----

    @Test
    void theResponseOfRfc8188Section3Point1IsReproduced() {
        byte[] body = WebPushCrypto.aes128gcm(
                "I am the walrus".getBytes(StandardCharsets.UTF_8),
                b64("yqdlZ-tYemfogSmv7Ws5PQ"),
                b64("I1BsxtFttlv3u_Oo94xnmw"),
                new byte[0]);

        assertThat(body).isEqualTo(b64("""
                I1BsxtFttlv3u_Oo94xnmwAAEAAA-NAVub2qFgBEuQKRapoZu-IxkIva3MEB1PD-
                ly8Thjg"""));
        assertThat(body).hasSize(21 + 15 + 1 + 16);
    }

    // ----- RFC 8292, section 2.4 -----

    private static final String VAPID_PUBLIC =
            "BA1Hxzyi1RUM1b5wjxsn7nGxAszw2u61m164i3MrAIxHF6YK5h4SDYic-dRuU_RCPCfA5aq9ojSwk5Y2EmClBPs";
    private static final String VAPID_JWT = """
            eyJ0eXAiOiJKV1QiLCJhbGciOiJFUzI1NiJ9.eyJhdWQiOiJodHRwczovL3
            B1c2guZXhhbXBsZS5uZXQiLCJleHAiOjE0NTM1MjM3NjgsInN1YiI6Im1ha
            Wx0bzpwdXNoQGV4YW1wbGUuY29tIn0.i3CYb7t4xfxCDquptFOepC9GAu_H
            LGkMlMuCGSK2rpiUfnK9ojFwDXb1JrErtmysazNjjvW2L9OkSSHzvoD1oA""";

    @Test
    void theTokenOfRfc8292IsVerifiedByOurReader() throws Exception {
        String[] parts = VAPID_JWT.replaceAll("\\s+", "").split("\\.");
        Signature verifier = Signature.getInstance("SHA256withECDSA");
        verifier.initVerify(WebPushCrypto.publicKeyFromPoint(b64(VAPID_PUBLIC)));
        verifier.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));

        assertThat(verifier.verify(WebPushCrypto.rawToDer(b64(parts[2])))).isTrue();
    }

    @Test
    void ourTokenHasTheClaimsAndTheRawSignatureOfRfc8292() throws Exception {
        KeyPair keys = WebPushCrypto.newKeyPair();
        byte[] publicKey = WebPushCrypto.point((ECPublicKey) keys.getPublic());

        String header = WebPushCrypto.vapidAuthorization(
                "https://push.example.net", "mailto:push@example.com", 1453523768L, keys.getPrivate(), publicKey);

        assertThat(header).startsWith("vapid t=").contains(", k=" + WebPushCrypto.base64Url(publicKey));
        String jwt = header.substring("vapid t=".length(), header.indexOf(", k="));
        String[] parts = jwt.split("\\.");
        // The two first segments are those of the RFC's example, byte for byte.
        String[] rfc = VAPID_JWT.replaceAll("\\s+", "").split("\\.");
        assertThat(parts[0]).isEqualTo(rfc[0]);
        assertThat(parts[1]).isEqualTo(rfc[1]);
        // A JWS signature is the 64 raw octets, and it verifies once turned back into DER.
        byte[] raw = WebPushCrypto.fromBase64Url(parts[2]);
        assertThat(raw).hasSize(64);
        Signature verifier = Signature.getInstance("SHA256withECDSA");
        verifier.initVerify(keys.getPublic());
        verifier.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
        assertThat(verifier.verify(WebPushCrypto.rawToDer(raw))).isTrue();
    }

    @Test
    void theRawSignatureIsAlways64OctetsWhateverTheLeadingBytes() {
        KeyPair keys = WebPushCrypto.newKeyPair();
        for (int i = 0; i < 200; i++) {
            byte[] raw = WebPushCrypto.signEs256(new byte[] {(byte) i}, keys.getPrivate());
            assertThat(raw).hasSize(64);
        }
    }

    @Test
    void aScalarAndAPointRoundTripThroughTheirRawForms() {
        KeyPair keys = WebPushCrypto.newKeyPair();
        byte[] scalar = WebPushCrypto.scalar(keys.getPrivate());

        assertThat(scalar).hasSize(32);
        assertThat(WebPushCrypto.privateKeyFromScalar(scalar)).isEqualTo(keys.getPrivate());
        assertThat(WebPushCrypto.publicKeyFromPoint(WebPushCrypto.point((ECPublicKey) keys.getPublic())))
                .isEqualTo(keys.getPublic());
    }

    // ----- What a browser does with a message, for the tests only -----

    private static byte[] ecdhOf(byte[] privateScalar, byte[] publicPoint) {
        try {
            javax.crypto.KeyAgreement agreement = javax.crypto.KeyAgreement.getInstance("ECDH");
            agreement.init(WebPushCrypto.privateKeyFromScalar(privateScalar));
            agreement.doPhase(WebPushCrypto.publicKeyFromPoint(publicPoint), true);
            return agreement.generateSecret();
        } catch (java.security.GeneralSecurityException e) {
            throw new AssertionError(e);
        }
    }

    /** RFC 8291 section 3.4 on the receiving side, with the receiver's private key of the RFC. */
    private static String openAsTheBrowserDoes(byte[] body) throws Exception {
        byte[] salt = Arrays.copyOfRange(body, 0, 16);
        int idLength = body[20] & 0xFF;
        byte[] asPublic = Arrays.copyOfRange(body, 21, 21 + idLength);
        byte[] sealed = Arrays.copyOfRange(body, 21 + idLength, body.length);
        byte[] ecdh = ecdhOf(b64(UA_PRIVATE), asPublic);
        byte[] keyInfo = concat("WebPush: info\0".getBytes(StandardCharsets.US_ASCII), b64(UA_PUBLIC), asPublic);
        byte[] ikm = WebPushCrypto.hkdf(b64(AUTH), ecdh, keyInfo, 32);
        byte[] cek =
                WebPushCrypto.hkdf(salt, ikm, "Content-Encoding: aes128gcm\0".getBytes(StandardCharsets.US_ASCII), 16);
        byte[] nonce =
                WebPushCrypto.hkdf(salt, ikm, "Content-Encoding: nonce\0".getBytes(StandardCharsets.US_ASCII), 12);
        javax.crypto.Cipher cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(
                javax.crypto.Cipher.DECRYPT_MODE,
                new javax.crypto.spec.SecretKeySpec(cek, "AES"),
                new javax.crypto.spec.GCMParameterSpec(128, nonce));
        byte[] padded = cipher.doFinal(sealed);
        assertThat(padded[padded.length - 1]).as("the last-record delimiter").isEqualTo((byte) 2);
        return new String(Arrays.copyOf(padded, padded.length - 1), StandardCharsets.UTF_8);
    }

    private static byte[] concat(byte[]... parts) {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        for (byte[] part : parts) {
            out.writeBytes(part);
        }
        return out.toByteArray();
    }
}
