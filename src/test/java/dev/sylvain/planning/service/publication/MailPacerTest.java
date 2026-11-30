package dev.sylvain.planning.service.publication;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

/** The cadence limit on a simulated clock: nothing here sleeps for real. */
class MailPacerTest {

    private final AtomicLong clock = new AtomicLong();

    private MailPacer pacer(int perMinute) {
        return new MailPacer(perMinute, clock::get, clock::addAndGet);
    }

    @Test
    void atTenAMinuteTwentyFiveMailsTakeAtLeastTwoMinutes() {
        MailPacer pacer = pacer(10);

        for (int i = 0; i < 25; i++) {
            pacer.await();
        }

        // The first leaves at once, then one every 6 s: the 25th at 144 s.
        assertThat(TimeUnit.NANOSECONDS.toSeconds(clock.get())).isGreaterThanOrEqualTo(120);
        assertThat(TimeUnit.NANOSECONDS.toSeconds(clock.get())).isEqualTo(144);
    }

    @Test
    void withoutALimitNothingWaits() {
        MailPacer pacer = pacer(0);

        for (int i = 0; i < 25; i++) {
            pacer.await();
        }

        assertThat(pacer.enabled()).isFalse();
        assertThat(clock.get()).isZero();
    }

    @Test
    void aPauseDoesNotBuildUpABurst() {
        MailPacer pacer = pacer(10);
        pacer.await();
        clock.addAndGet(TimeUnit.MINUTES.toNanos(10));
        long before = clock.get();

        pacer.await();
        pacer.await();

        // The second after the pause waits one interval, not zero.
        assertThat(TimeUnit.NANOSECONDS.toSeconds(clock.get() - before)).isEqualTo(6);
    }

    @Test
    void aNegativeLimitRefusesToStartWithAClearSentence() {
        assertThatThrownBy(() -> pacer(-1))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("MAIL_MAX_PER_MINUTE")
                .hasMessageContaining("-1");
    }
}
