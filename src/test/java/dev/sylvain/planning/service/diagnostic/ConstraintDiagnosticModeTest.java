package dev.sylvain.planning.service.diagnostic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.timefold.solver.core.api.score.HardMediumSoftScore;
import ai.timefold.solver.core.api.score.stream.Constraint;
import ai.timefold.solver.core.api.score.stream.ConstraintFactory;
import ai.timefold.solver.core.api.score.stream.ConstraintProvider;
import ai.timefold.solver.core.api.solver.SolutionManager;
import ai.timefold.solver.core.api.solver.SolverFactory;
import ai.timefold.solver.core.config.score.director.ScoreDirectorFactoryConfig;
import ai.timefold.solver.core.config.solver.SolverConfig;
import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.solver.PlanningConstraintProvider;
import dev.sylvain.planning.solver.batch.RuleBatchFailure;
import java.lang.reflect.Proxy;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The switch between the two implementations, which is a configuration choice
 * and not a runtime detection: nothing probes for an Enterprise licence,
 * because the implementations are equivalent rather than graded.
 */
class ConstraintDiagnosticModeTest {

    /**
     * A deployment that configures nothing must get the implementation that
     * needs no licence — the whole point of the change.
     */
    @Test
    void theDefaultIsTheScoreDirector() {
        assertThat(ConstraintDiagnosticMode.DEFAULT).isEqualTo(ConstraintDiagnosticMode.SCORE_DIRECTOR);
        assertThat(ConstraintDiagnosticService.of(ConstraintDiagnosticMode.DEFAULT, solverFactory()))
                .isInstanceOf(ScoreDirectorConstraintDiagnosticService.class);
    }

    @Test
    void solutionManagerModeSelectsTheAnalyzeImplementation() {
        assertThat(ConstraintDiagnosticService.of(ConstraintDiagnosticMode.SOLUTION_MANAGER, solverFactory()))
                .isInstanceOf(SolutionManagerConstraintDiagnosticService.class);
    }

    @Test
    void everyModeIsReachableFromItsConfigurationValue() {
        for (ConstraintDiagnosticMode mode : ConstraintDiagnosticMode.values()) {
            assertThat(ConstraintDiagnosticMode.fromConfigValue(mode.configValue()))
                    .isEqualTo(mode);
        }
    }

    /**
     * A typo must name the accepted values rather than silently running the
     * default: a deployment that meant to select the oracle and got the default
     * would report a comparison it never made.
     */
    @Test
    void anUnknownValueFailsAndListsWhatIsAccepted() {
        assertThatThrownBy(() -> ConstraintDiagnosticMode.fromConfigValue("enterprise"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(ConstraintDiagnosticMode.CONFIG_PROPERTY)
                .hasMessageContaining("score-director")
                .hasMessageContaining("solution-manager");
    }

    private static SolverFactory<PlanningEvenement> solverFactory() {
        SolverConfig solverConfig = SolverConfig.createFromXmlResource("solver/solverConfig.xml");
        solverConfig.setScoreDirectorFactoryConfig(
                new ScoreDirectorFactoryConfig().withConstraintProviderClass(PlanningConstraintProvider.class));
        return SolverFactory.create(solverConfig);
    }

    private static final String SENTENCE = "La règle « r » du lot « l » a échoué (IllegalArgumentException)";

    /**
     * Both modes tell a failed rule of a batch as a refusal in its sentence (ADR 0152),
     * carrying the failure as its cause; anything else as it is. The score director runs
     * a real calculation over a rule that fails; {@code SolutionManager.analyze()} is
     * Enterprise-gated on a Community build, so its failure is handed to it.
     */
    @Test
    void bothModesTellAFailedRuleOfABatchAsARefusalInItsSentence() {
        ConstraintDiagnosticService scoreDirector =
                ConstraintDiagnosticService.of(ConstraintDiagnosticMode.SCORE_DIRECTOR, failingFactory());
        assertRefusal(() -> scoreDirector.analyze(onePlannedSeat()));

        @SuppressWarnings("unchecked")
        SolutionManager<PlanningEvenement, HardMediumSoftScore> failing =
                (SolutionManager<PlanningEvenement, HardMediumSoftScore>) Proxy.newProxyInstance(
                        SolutionManager.class.getClassLoader(),
                        new Class<?>[] {SolutionManager.class},
                        (proxy, method, args) -> {
                            throw new IllegalStateException(
                                    "Timefold's wrapping", new RuleBatchFailure(SENTENCE, null));
                        });
        assertRefusal(() -> new SolutionManagerConstraintDiagnosticService(failing).analyze(onePlannedSeat()));

        RuntimeException bug = new IllegalStateException("bug");
        assertThat(ConstraintDiagnosticService.toldToTheScreen(bug)).isSameAs(bug);
    }

    private static void assertRefusal(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOf(BusinessError.Conflict.class)
                .hasMessage(SENTENCE)
                .satisfies(e -> assertThat(RuleBatchFailure.in(e)).isPresent());
    }

    /** One seat, held: enough for a rule on {@code PosteAffectation} to be called. */
    private static PlanningEvenement onePlannedSeat() {
        LocalDate jour = LocalDate.of(2026, 7, 16);
        Animateur animateur = new Animateur("A1", "Léa", "Martin", LocalDate.of(1990, 1, 1), false);
        PosteAffectation poste = new PosteAffectation(
                "P1",
                new Stand("S1", "Stand", Set.of(), 1, 1, false),
                new Creneau(1L, 1, jour, LocalTime.of(10, 0), LocalTime.of(13, 0)));
        poste.setAnimateur(animateur);
        return new PlanningEvenement(jour, List.of(animateur), List.of(poste));
    }

    private static SolverFactory<PlanningEvenement> failingFactory() {
        SolverConfig solverConfig = SolverConfig.createFromXmlResource("solver/solverConfig.xml");
        solverConfig.setScoreDirectorFactoryConfig(
                new ScoreDirectorFactoryConfig().withConstraintProviderClass(FailingRule.class));
        return SolverFactory.create(solverConfig);
    }

    /** A rule that fails the way a rule of a batch does, wherever it is called. */
    public static final class FailingRule implements ConstraintProvider {
        @Override
        public Constraint[] defineConstraints(ConstraintFactory factory) {
            return new Constraint[] {
                factory.forEach(PosteAffectation.class)
                        .penalize(HardMediumSoftScore.ONE_SOFT, poste -> {
                            throw new RuleBatchFailure(SENTENCE, null);
                        })
                        .asConstraint("regleQuiEchoue")
            };
        }
    }
}
