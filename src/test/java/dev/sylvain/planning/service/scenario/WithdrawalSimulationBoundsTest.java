package dev.sylvain.planning.service.scenario;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.service.analyse.WithdrawalSimulator;
import dev.sylvain.planning.service.analyse.WithdrawalSimulator.Bound;
import dev.sylvain.planning.service.analyse.WithdrawalSimulator.WithdrawalSimulation;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The withdrawal simulation on the largest shipped scenario, every seat
 * filled, with the most draws a caller may ask and a rate high
 * enough to keep the substitutes busy: it must stay inside its
 * bounds — draws, time, and what it allocates — and say which one it hit.
 * The 2 GB production host is what those bounds are for.
 */
class WithdrawalSimulationBoundsTest {

    /** What the run may allocate, all garbage included: a fraction of the 2 GB host. */
    private static final long ALLOCATION_CEILING = 512L * 1024 * 1024;

    @Test
    void theLargestShippedScenarioStaysWithinItsBounds() throws IOException {
        Path largest = ScenariosLivres.all().stream()
                .max(Comparator.comparingLong(WithdrawalSimulationBoundsTest::size))
                .orElseThrow();
        PlanningEvenement plan =
                ScenarioLadder.load(ScenariosLivres.nom(largest)).problem();
        // Shortcut: seats filled round-robin, overlaps ignored — the bounds are
        // under test here, not the quality of a plan.
        List<Animateur> animateurs = plan.getAnimateurs();
        List<PosteAffectation> postes = plan.getPostes();
        for (int i = 0; i < postes.size(); i++) {
            postes.get(i).setAnimateur(animateurs.get(i % animateurs.size()));
        }
        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long allocatedBefore = threads.getCurrentThreadAllocatedBytes();
        long started = System.nanoTime();

        WithdrawalSimulation result = new WithdrawalSimulator()
                .simulate(
                        plan,
                        postes.stream()
                                .map(poste -> poste.getCreneau().getDate())
                                .min(Comparator.naturalOrder())
                                .orElseThrow(),
                        0.5,
                        1L,
                        WithdrawalSimulator.MAX_DRAWS,
                        false);

        Duration elapsed = Duration.ofNanos(System.nanoTime() - started);
        long allocated = threads.getCurrentThreadAllocatedBytes() - allocatedBefore;
        assertThat(result.simulatedSlots()).isPositive();
        assertThat((long) result.drawsDone() * result.simulatedSlots())
                .isLessThanOrEqualTo(Math.max(WithdrawalSimulator.WORK_BUDGET, result.simulatedSlots()));
        assertThat(result.bound()).isNotEqualTo(Bound.NONE);
        assertThat(elapsed).isLessThan(WithdrawalSimulator.TIME_LIMIT.plusSeconds(5));
        assertThat(allocated).isLessThan(ALLOCATION_CEILING);
    }

    private static long size(Path path) {
        try {
            return Files.size(path);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
