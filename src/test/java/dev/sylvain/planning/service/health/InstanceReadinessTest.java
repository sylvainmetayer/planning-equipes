package dev.sylvain.planning.service.health;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.service.backup.BackupRun;
import dev.sylvain.planning.service.health.InstanceReadiness.Check;
import dev.sylvain.planning.service.webhook.DeliveryStatus;
import dev.sylvain.planning.service.webhook.WebhookFormat;
import dev.sylvain.planning.service.webhook.WebhookService;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class InstanceReadinessTest {

    private static final Instant NOW = Instant.parse("2026-11-30T12:00:00Z");

    @Test
    void theShippedLocalMailerIsNotAConfiguredOne() {
        assertThat(InstanceReadiness.mailConfigured(false, "localhost", "planning-equipes@localhost"))
                .isFalse();
        assertThat(InstanceReadiness.mailConfigured(false, "smtp.example.org", "planning@localhost"))
                .isFalse();
        assertThat(InstanceReadiness.mailConfigured(true, "smtp.example.org", "planning@example.org"))
                .isFalse();
        assertThat(InstanceReadiness.mailConfigured(false, "smtp.example.org", "planning@example.org"))
                .isTrue();
    }

    @Test
    void onlyHttpsIsSecure() {
        assertThat(InstanceReadiness.httpsUrl("https://planning.example.org")).isTrue();
        assertThat(InstanceReadiness.httpsUrl("http://planning.example.org")).isFalse();
        assertThat(InstanceReadiness.httpsUrl(null)).isFalse();
    }

    @Test
    void aBackupIsRecentWhenItSucceededWithinThirtySixHours() {
        assertThat(InstanceReadiness.backupRecent(run(true, NOW.minusSeconds(3600 * 30)), NOW))
                .isTrue();
        assertThat(InstanceReadiness.backupRecent(run(true, NOW.minusSeconds(3600 * 40)), NOW))
                .isFalse();
        assertThat(InstanceReadiness.backupRecent(run(false, NOW.minusSeconds(60)), NOW))
                .isFalse();
        assertThat(InstanceReadiness.backupRecent(BackupRun.never(), NOW)).isFalse();
        assertThat(InstanceReadiness.backupRecent(null, NOW)).isFalse();
    }

    @Test
    void theLegalNoticeIsAskedOnAPublicInstanceOnly() {
        assertThat(InstanceReadiness.applicable(true)).contains(Check.LEGAL_NOTICE);
        assertThat(InstanceReadiness.applicable(false)).doesNotContain(Check.LEGAL_NOTICE);
    }

    @Test
    void aWebhookFailsWhenItIsActiveAndItsLastDeliveryGaveUp() {
        assertThat(InstanceHealthService.failing(webhook(true, DeliveryStatus.FAILED)))
                .isTrue();
        assertThat(InstanceHealthService.failing(webhook(true, DeliveryStatus.ABANDONED)))
                .isTrue();
        assertThat(InstanceHealthService.failing(webhook(true, DeliveryStatus.DELIVERED)))
                .isFalse();
        assertThat(InstanceHealthService.failing(webhook(true, DeliveryStatus.PENDING)))
                .isFalse();
        assertThat(InstanceHealthService.failing(webhook(false, DeliveryStatus.FAILED)))
                .isFalse();
        assertThat(InstanceHealthService.failing(webhook(true, null))).isFalse();
    }

    private static WebhookService.WebhookView webhook(boolean active, DeliveryStatus last) {
        return new WebhookService.WebhookView(
                "w1",
                "Slack",
                WebhookFormat.values()[0],
                "hooks.example.org",
                null,
                List.of(),
                active,
                null,
                null,
                last == null
                        ? null
                        : new WebhookService.WebhookDeliveryView(
                                "d1", "planning.publie", null, 1, 5, last, null, null, null, null, null));
    }

    private static BackupRun run(boolean ok, Instant at) {
        return new BackupRun(at, ok, ok ? "dump.sql" : null, null);
    }
}
