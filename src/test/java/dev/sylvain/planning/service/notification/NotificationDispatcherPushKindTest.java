package dev.sylvain.planning.service.notification;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.service.push.PushKind;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Which facts a phone hears of: three, and the switch that says so has no default. */
class NotificationDispatcherPushKindTest {

    private static final LocalDate JOUR = LocalDate.of(2026, 7, 11);

    @Test
    void theDayBeforeReminderAndTheAnswersToAnAbsenceArePushed() {
        assertThat(NotificationDispatcher.pushKind(
                        new Notification.RappelVeille("a", null, "p", JOUR, List.of(), null)))
                .contains(PushKind.RAPPEL_VEILLE);
        assertThat(NotificationDispatcher.pushKind(
                        new Notification.AbsenceReportFiled("a", null, "p", JOUR, null, null)))
                .contains(PushKind.REPONSE_SIGNALEMENT);
        assertThat(NotificationDispatcher.pushKind(
                        new Notification.AbsenceReportAccepted("a", null, "p", JOUR, null, null)))
                .contains(PushKind.REPONSE_SIGNALEMENT);
    }

    @Test
    void everythingElseIsMailOnly() {
        assertThat(NotificationDispatcher.pushKind(new Notification.SwapArbitrated(true)))
                .isEmpty();
        assertThat(NotificationDispatcher.pushKind(new Notification.MailBatchFailed("publication", 1, 2)))
                .isEmpty();
        assertThat(NotificationDispatcher.pushKind(new Notification.RelanceConfirmation("a", null, "p", null)))
                .isEmpty();
        assertThat(NotificationDispatcher.pushKind(new Notification.PendingEchanges(1, 2)))
                .isEmpty();
    }
}
