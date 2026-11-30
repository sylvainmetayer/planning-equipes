package dev.sylvain.planning.service.message;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.config.ConfigMessageEquipe;
import java.time.Duration;
import org.junit.jupiter.api.Test;

/** The ceiling on the messages an edition sends in a window: counted per edition, given back on request. */
class MessageEquipeLimiterTest {

    private static MessageEquipeLimiter limiter(int maxEnvois) {
        return new MessageEquipeLimiter(new ConfigMessageEquipe() {
            @Override
            public int maxDestinataires() {
                return 500;
            }

            @Override
            public int maxEnvois() {
                return maxEnvois;
            }

            @Override
            public Duration fenetre() {
                return Duration.ofHours(1);
            }
        });
    }

    @Test
    void refusesTheSendPastTheCeilingAndSaysWhenToComeBack() {
        MessageEquipeLimiter limiter = limiter(2);

        assertThat(limiter.send("E1").autorise()).isTrue();
        assertThat(limiter.send("E1").autorise()).isTrue();
        var refus = limiter.send("E1");

        assertThat(refus.autorise()).isFalse();
        assertThat(refus.secondsBeforeNextTry()).isPositive().isLessThanOrEqualTo(3600);
    }

    @Test
    void countsEachEditionApart() {
        MessageEquipeLimiter limiter = limiter(1);

        assertThat(limiter.send("E1").autorise()).isTrue();
        assertThat(limiter.send("E2").autorise()).isTrue();
        assertThat(limiter.send("E1").autorise()).isFalse();
    }

    @Test
    void aSendGivenBackFreesItsPlace() {
        MessageEquipeLimiter limiter = limiter(1);
        limiter.send("E1");

        limiter.giveBack("E1");

        assertThat(limiter.send("E1").autorise()).isTrue();
    }

    @Test
    void aDuplicateGivesBackOnlyItsOwnTokenNeverTheWindow() {
        MessageEquipeLimiter limiter = limiter(6);
        for (int i = 0; i < 5; i++) {
            assertThat(limiter.send("E1").autorise()).isTrue();
        }
        // A replayed key: it consumed a token, the claim refused it, the token goes back.
        assertThat(limiter.send("E1").autorise()).isTrue();
        limiter.giveBack("E1");

        assertThat(limiter.send("E1").autorise()).isTrue();
        assertThat(limiter.send("E1").autorise()).isFalse();
    }
}
