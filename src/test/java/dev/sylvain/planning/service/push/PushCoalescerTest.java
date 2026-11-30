package dev.sylvain.planning.service.push;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** One notification per person and per minute: the burst of a jour J is told once. */
class PushCoalescerTest {

    private static final PushCoalescer.Key ALICE = new PushCoalescer.Key("E1", "A");
    private static final PushCoalescer.Key BRUNO = new PushCoalescer.Key("E1", "B");

    private Instant now;
    private final List<String> sent = new ArrayList<>();
    private final List<Runnable> later = new ArrayList<>();
    private final List<Duration> delays = new ArrayList<>();
    private PushCoalescer coalescer;

    @BeforeEach
    void setUp() {
        now = Instant.parse("2026-07-11T07:40:00Z");
        Clock clock = new Clock() {
            @Override
            public java.time.ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return now;
            }
        };
        coalescer = new PushCoalescer(
                clock,
                Duration.ofMinutes(1),
                (key, kinds) -> sent.add(
                        key.animateurId() + ":" + kinds.stream().sorted().toList()),
                (task, delay) -> {
                    later.add(task);
                    delays.add(delay);
                });
    }

    @Test
    void theFirstFactLeavesAtOnce() {
        coalescer.offer(ALICE, PushKind.PUBLICATION);

        assertThat(sent).containsExactly("A:[PUBLICATION]");
        assertThat(later).isEmpty();
    }

    @Test
    void theFollowingFactsOfTheMinuteLeaveTogetherWhenItEnds() {
        coalescer.offer(ALICE, PushKind.PUBLICATION);
        now = now.plusSeconds(10);
        coalescer.offer(ALICE, PushKind.RAPPEL_VEILLE);
        now = now.plusSeconds(10);
        coalescer.offer(ALICE, PushKind.REPONSE_SIGNALEMENT);

        assertThat(sent).as("only the first so far").hasSize(1);
        assertThat(later).as("one flush, not one per fact").hasSize(1);
        assertThat(delays).containsExactly(Duration.ofSeconds(50));

        now = now.plusSeconds(40);
        later.getFirst().run();

        assertThat(sent).containsExactly("A:[PUBLICATION]", "A:[RAPPEL_VEILLE, REPONSE_SIGNALEMENT]");
    }

    @Test
    void aFactAfterTheMinuteOpensANewWindowAndLeavesAtOnce() {
        coalescer.offer(ALICE, PushKind.PUBLICATION);
        now = now.plusSeconds(61);
        coalescer.offer(ALICE, PushKind.PUBLICATION);

        assertThat(sent).containsExactly("A:[PUBLICATION]", "A:[PUBLICATION]");
        assertThat(later).isEmpty();
    }

    @Test
    void twoPeopleDoNotShareAWindow() {
        coalescer.offer(ALICE, PushKind.PUBLICATION);
        coalescer.offer(BRUNO, PushKind.PUBLICATION);

        assertThat(sent).containsExactly("A:[PUBLICATION]", "B:[PUBLICATION]");
    }

    @Test
    void whatLeavesAtTheEndOfAWindowOpensTheNextOne() {
        coalescer.offer(ALICE, PushKind.PUBLICATION);
        now = now.plusSeconds(5);
        coalescer.offer(ALICE, PushKind.RAPPEL_VEILLE);
        now = now.plusSeconds(55);
        later.removeFirst().run();
        now = now.plusSeconds(5);
        coalescer.offer(ALICE, PushKind.PUBLICATION);

        assertThat(sent).hasSize(2);
        assertThat(later).as("waits for the end of the window the flush opened").hasSize(1);
    }

    @Test
    void severalFactsAreToldAsOneWhenTheyDiffer() {
        assertThat(PushKind.of(Set.of(PushKind.PUBLICATION, PushKind.RAPPEL_VEILLE)))
                .isEqualTo(PushKind.REGROUPEMENT);
        assertThat(PushKind.of(Set.of(PushKind.RAPPEL_VEILLE))).isEqualTo(PushKind.RAPPEL_VEILLE);
    }
}
