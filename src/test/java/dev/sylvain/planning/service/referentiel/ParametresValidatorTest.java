package dev.sylvain.planning.service.referentiel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import dev.sylvain.planning.domain.ParametresLegaux;
import dev.sylvain.planning.domain.ParametresNotifications;
import dev.sylvain.planning.domain.ParametresQualite;
import java.time.LocalTime;
import org.junit.jupiter.api.Test;

/**
 * Finding C1 of the HR compliance audit: `updateParametresLegaux` only checked
 * for positivity, so an administrator could save 100 h a week without the
 * slightest warning — and the solver would then produce a "valid" planning (a
 * zero hard score) that was plainly illegal.
 *
 * <p>The rules are pure functions: an accepted value is a call that returns.
 * These tests used to read a {@code NullPointerException} — the service was
 * built without a repository — as proof that the validation had passed.</p>
 */
class ParametresValidatorTest {

    @Test
    void plusDe48HeuresPourUnMajeurEstRefuse() {
        // Art. L3121-20, a public-order provision.
        assertThatIllegalArgumentException()
                .isThrownBy(() -> ParametresValidator.checkParametresLegaux(new ParametresLegaux(100 * 60, 35 * 60)))
                .withMessageContaining("L3121-20");
    }

    @Test
    void plusDe35HeuresPourUnMineurEstRefuse() {
        // Art. L3162-1.
        assertThatIllegalArgumentException()
                .isThrownBy(() -> ParametresValidator.checkParametresLegaux(new ParametresLegaux(48 * 60, 40 * 60)))
                .withMessageContaining("L3162-1");
    }

    @Test
    void uneValeurLegaleNulleOuNegativeEstRefusee() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> ParametresValidator.checkParametresLegaux(new ParametresLegaux(0, 35 * 60)));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> ParametresValidator.checkParametresLegaux(new ParametresLegaux(48 * 60, -1)));
    }

    @Test
    void uneValeurInferieureAuPlafondLegalResteLibre() {
        // Stricter than the law: nothing must stand in its way.
        assertThatCode(() -> ParametresValidator.checkParametresLegaux(new ParametresLegaux(35 * 60, 20 * 60)))
                .doesNotThrowAnyException();
    }

    /**
     * A weight of zero would switch the rule off in fact while the Contraintes
     * screen kept showing it as active — and, for a legal rule, without the
     * confirmation that protects it. Disabling goes through the toggle.
     */
    @Test
    void aConstraintWeightBelowOneIsRefused() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> ParametresValidator.checkConstraintWeight(0))
                .withMessageContaining("désactivez-la");
        assertThatIllegalArgumentException().isThrownBy(() -> ParametresValidator.checkConstraintWeight(-3));
    }

    @Test
    void aConstraintWeightAboveTheCeilingIsRefused() {
        assertThatIllegalArgumentException()
                .isThrownBy(
                        () -> ParametresValidator.checkConstraintWeight(ParametresValidator.CONSTRAINT_WEIGHT_MAX + 1));
    }

    /**
     * The failure this bound exists for: a sending time the hourly job can
     * never fall inside produces no reminder at all, and nothing on the screen
     * says so. Accepting it would let an organiser configure the reminders,
     * believe them on, and send nothing all week.
     */
    @Test
    void aSendingTimeTheSchedulerCannotHonourIsRefused() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> ParametresValidator.checkParametresNotifications(
                        new ParametresNotifications(LocalTime.of(23, 30), 72, 3)))
                .withMessageContaining("une fois par heure");
    }

    @Test
    void theLatestHonourableSendingTimeIsAccepted() {
        assertThatCode(() -> ParametresValidator.checkParametresNotifications(
                        new ParametresNotifications(ParametresNotifications.HEURE_RAPPEL_VEILLE_MAX, 72, 3)))
                .doesNotThrowAnyException();
        assertThatCode(() -> ParametresValidator.checkParametresNotifications(new ParametresNotifications()))
                .doesNotThrowAnyException();
    }

    @Test
    void theShiftAlarmIsZeroOrFiveToOneTwentyMinutes() {
        for (int ok : new int[] {0, 5, 30, 120}) {
            assertThatCode(() -> ParametresValidator.checkParametresNotifications(
                            new ParametresNotifications(LocalTime.of(18, 0), 72, 3, ok, null)))
                    .doesNotThrowAnyException();
        }
        for (int ko : new int[] {-1, 1, 4, 121}) {
            assertThatIllegalArgumentException()
                    .isThrownBy(() -> ParametresValidator.checkParametresNotifications(
                            new ParametresNotifications(LocalTime.of(18, 0), 72, 3, ko, null)));
        }
    }

    @Test
    void aReminderDelayOfZeroIsRefused() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> ParametresValidator.checkParametresNotifications(
                        new ParametresNotifications(LocalTime.of(18, 0), 0, 3)));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> ParametresValidator.checkParametresNotifications(
                        new ParametresNotifications(LocalTime.of(18, 0), 72, 0)));
    }

    /**
     * The break length is a floor of ordre public, the mirror image of the two
     * weekly ceilings: more is the organiser's to give, less is not
     * (issue #592). One duration now, floored at the adult's twenty minutes
     * (ADR 0048).
     */
    @Test
    void aBreakShorterThanTheLegalFloorIsRefused() {
        ParametresLegaux tropCourt = new ParametresLegaux();
        tropCourt.setDureePauseMinutes(15);
        assertThatIllegalArgumentException()
                .isThrownBy(() -> ParametresValidator.checkParametresLegaux(tropCourt))
                .withMessageContaining("L3121-16");
    }

    @Test
    void aBreakLongerThanTheLegalFloorIsFree() {
        ParametresLegaux genereux = new ParametresLegaux();
        genereux.setDureePauseMinutes(45);
        assertThatCode(() -> ParametresValidator.checkParametresLegaux(genereux))
                .doesNotThrowAnyException();
    }

    /**
     * Between the two floors, the edition's value stands for adults and the
     * thirty minutes of art. L3162-3 are applied to minors at read time rather
     * than refused: twenty-five is a lawful choice, and forcing it up to thirty
     * for everybody would be the application legislating.
     */
    @Test
    void aBreakBetweenTheTwoFloorsIsAcceptedAndRaisedForMinorsOnly() {
        ParametresLegaux entreLesDeux = new ParametresLegaux();
        entreLesDeux.setDureePauseMinutes(25);
        assertThatCode(() -> ParametresValidator.checkParametresLegaux(entreLesDeux))
                .doesNotThrowAnyException();
        assertThat(entreLesDeux.dureePauseMinutes(false)).isEqualTo(25);
        assertThat(entreLesDeux.dureePauseMinutes(true)).isEqualTo(30);
    }

    @Test
    void aConstraintWeightInsideTheRangeIsAccepted() {
        assertThatCode(() -> ParametresValidator.checkConstraintWeight(1)).doesNotThrowAnyException();
        assertThatCode(() -> ParametresValidator.checkConstraintWeight(5)).doesNotThrowAnyException();
        assertThatCode(() -> ParametresValidator.checkConstraintWeight(ParametresValidator.CONSTRAINT_WEIGHT_MAX))
                .doesNotThrowAnyException();
    }

    @Test
    void aWalkingSettingIsJudgedAtTheTwoDecimalsItIsStoredWith() {
        ParametresQualite defaut = new ParametresQualite();
        // 0.001 km/h would be stored as 0.00 and refused on the next save.
        assertThatIllegalArgumentException()
                .isThrownBy(() -> ParametresValidator.checkParametresQualite(defaut.withTrajet(0.001, 1.3, 5)));
        // 0.995 is stored as 1.00, and 0.994 as 0.99, under the floor of 1.
        assertThatCode(() -> ParametresValidator.checkParametresQualite(defaut.withTrajet(4.0, 0.995, 5)))
                .doesNotThrowAnyException();
        assertThatIllegalArgumentException()
                .isThrownBy(() -> ParametresValidator.checkParametresQualite(defaut.withTrajet(4.0, 0.994, 5)));
        assertThatCode(() -> ParametresValidator.checkParametresQualite(defaut.withTrajet(0.005, 1.3, 5)))
                .doesNotThrowAnyException();
    }

    @Test
    void theOpeningSpanCeilingStaysBetweenOneAndTwentyFourHours() {
        ParametresQualite defaut = new ParametresQualite();
        assertThatCode(() -> ParametresValidator.checkParametresQualite(defaut.withAmplitudeJourneeMax(24 * 60)))
                .doesNotThrowAnyException();
        assertThatIllegalArgumentException()
                .isThrownBy(() -> ParametresValidator.checkParametresQualite(defaut.withAmplitudeJourneeMax(59)));
        assertThatIllegalArgumentException()
                .isThrownBy(
                        () -> ParametresValidator.checkParametresQualite(defaut.withAmplitudeJourneeMax(24 * 60 + 1)));
        // An explicit zero is refused like any other value out of bounds.
        assertThatIllegalArgumentException()
                .isThrownBy(() -> ParametresValidator.checkParametresQualite(defaut.withAmplitudeJourneeMax(0)));
    }
}
