package dev.sylvain.planning.service.compte;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/** RFC 6238 (appendix B, SHA-1), then the window and the replay rule on top of it. */
class TotpTest {

    private static final byte[] RFC_SECRET = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);

    /** The RFC lists eight digits; a six-digit code is the same truncation's last six. */
    @Test
    void theCodesOfTheRfcVectorsAreReproduced() {
        long[][] times = {
            {59, 287082}, {1111111109L, 81804}, {1111111111L, 50471},
            {1234567890L, 5924}, {2000000000L, 279037}, {20000000000L, 353130}
        };
        for (long[] vector : times) {
            assertThat(Totp.code(RFC_SECRET, Totp.stepAt(vector[0])))
                    .as("time %d", vector[0])
                    .isEqualTo(String.format("%06d", vector[1]));
        }
    }

    @Test
    void aCodeOfTheAdjacentStepsIsAcceptedAndOfTheNextOnesIsNot() {
        long now = 1_700_000_010L;
        long step = Totp.stepAt(now);
        assertThat(Totp.match(RFC_SECRET, Totp.code(RFC_SECRET, step), now, -1)).isEqualTo(step);
        assertThat(Totp.match(RFC_SECRET, Totp.code(RFC_SECRET, step - 1), now, -1))
                .isEqualTo(step - 1);
        assertThat(Totp.match(RFC_SECRET, Totp.code(RFC_SECRET, step + 1), now, -1))
                .isEqualTo(step + 1);
        assertThat(Totp.match(RFC_SECRET, Totp.code(RFC_SECRET, step - 2), now, -1))
                .isEqualTo(-1);
        assertThat(Totp.match(RFC_SECRET, Totp.code(RFC_SECRET, step + 2), now, -1))
                .isEqualTo(-1);
    }

    @Test
    void aCodeAlreadyUsedIsNotAcceptedAgainNorAnOlderOne() {
        long now = 1_700_000_010L;
        long step = Totp.stepAt(now);
        String code = Totp.code(RFC_SECRET, step);
        assertThat(Totp.match(RFC_SECRET, code, now, step - 1)).isEqualTo(step);
        assertThat(Totp.match(RFC_SECRET, code, now, step)).isEqualTo(-1);
        assertThat(Totp.match(RFC_SECRET, Totp.code(RFC_SECRET, step - 1), now, step))
                .isEqualTo(-1);
        // The next step's code is still good.
        assertThat(Totp.match(RFC_SECRET, Totp.code(RFC_SECRET, step + 1), now, step))
                .isEqualTo(step + 1);
    }

    @Test
    void aWrongOrMalformedCodeMatchesNothing() {
        assertThat(Totp.match(RFC_SECRET, "000000", 59, -1)).isEqualTo(-1);
        assertThat(Totp.match(RFC_SECRET, "", 59, -1)).isEqualTo(-1);
        assertThat(Totp.match(RFC_SECRET, "28708", 59, -1)).isEqualTo(-1);
    }

    @Test
    void base32RoundTripsAndFollowsRfc4648() {
        assertThat(Totp.base32("foobar".getBytes(StandardCharsets.US_ASCII))).isEqualTo("MZXW6YTBOI");
        assertThat(Totp.fromBase32("MZXW6YTBOI")).isEqualTo("foobar".getBytes(StandardCharsets.US_ASCII));
        byte[] secret = Totp.newSecret();
        assertThat(secret).hasSize(20);
        assertThat(Totp.fromBase32(Totp.base32(secret))).isEqualTo(secret);
    }

    @Test
    void theUriNamesTheParametersAnAuthenticatorReads() {
        String uri = Totp.uri("Planning Équipes", "marie@example.org", RFC_SECRET);
        assertThat(uri)
                .startsWith("otpauth://totp/Planning%20%C3%89quipes:marie%40example.org?secret=")
                .contains("&issuer=Planning%20%C3%89quipes&algorithm=SHA1&digits=6&period=30");
    }
}
