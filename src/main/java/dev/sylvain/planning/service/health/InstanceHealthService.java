package dev.sylvain.planning.service.health;

import dev.sylvain.planning.config.ConfigRetention;
import dev.sylvain.planning.config.RequiredMentionsLegales;
import dev.sylvain.planning.service.EditionContext;
import dev.sylvain.planning.service.backup.BackupService;
import dev.sylvain.planning.service.edition.EditionConservationService;
import dev.sylvain.planning.service.health.InstanceReadiness.Check;
import dev.sylvain.planning.service.health.InstanceReadiness.ReadinessLine;
import dev.sylvain.planning.service.health.InstanceReadiness.State;
import dev.sylvain.planning.service.notification.NotificationsPlanifieesService;
import dev.sylvain.planning.service.publication.AdminAddress;
import dev.sylvain.planning.service.publication.PlanPublieService;
import dev.sylvain.planning.service.rh.AutorisationsMineurService;
import dev.sylvain.planning.service.rh.ContactsService;
import dev.sylvain.planning.service.webhook.DeliveryStatus;
import dev.sylvain.planning.service.webhook.SecretCipher;
import dev.sylvain.planning.service.webhook.WebhookService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/**
 * « Prêt pour l'événement »: assembles the answers of the checks of
 * {@link InstanceReadiness}, each from a read the application already makes —
 * <b>no outgoing call</b>, nothing read from a backup file, and no
 * configuration value in what comes back (an address, a path, a URL or a key
 * is asked about, never returned).
 */
@ApplicationScoped
public class InstanceHealthService {

    private final BackupService backups;
    private final AdminAddress adminAddress;
    private final WebhookService webhooks;
    private final SecretCipher cipher;
    private final EditionContext editionContext;
    private final PlanPublieService published;
    private final RequiredMentionsLegales legalNotice;
    private final ContactsService contacts;
    private final EditionConservationService conservation;
    private final NotificationsPlanifieesService schedule;
    private final ConfigRetention retention;
    private final AutorisationsMineurService authorisations;
    private final boolean mailMock;
    private final String mailHost;
    private final String mailFrom;
    private final String publicUrl;
    private final boolean publicInstance;

    @Inject
    public InstanceHealthService(
            BackupService backups,
            AdminAddress adminAddress,
            WebhookService webhooks,
            SecretCipher cipher,
            EditionContext editionContext,
            PlanPublieService published,
            RequiredMentionsLegales legalNotice,
            ContactsService contacts,
            EditionConservationService conservation,
            NotificationsPlanifieesService schedule,
            ConfigRetention retention,
            AutorisationsMineurService authorisations,
            @ConfigProperty(name = "quarkus.mailer.mock", defaultValue = "false") boolean mailMock,
            @ConfigProperty(name = "quarkus.mailer.host") Optional<String> mailHost,
            @ConfigProperty(name = "quarkus.mailer.from") Optional<String> mailFrom,
            @ConfigProperty(name = "planning.public-url") Optional<String> publicUrl,
            @ConfigProperty(name = "planning.public-instance") Optional<Boolean> publicInstance) {
        this.backups = backups;
        this.adminAddress = adminAddress;
        this.webhooks = webhooks;
        this.cipher = cipher;
        this.editionContext = editionContext;
        this.published = published;
        this.legalNotice = legalNotice;
        this.contacts = contacts;
        this.conservation = conservation;
        this.schedule = schedule;
        this.retention = retention;
        this.authorisations = authorisations;
        this.mailMock = mailMock;
        this.mailHost = mailHost.orElse(null);
        this.mailFrom = mailFrom.orElse(null);
        this.publicUrl = publicUrl.orElse(null);
        this.publicInstance = publicInstance.orElse(false);
    }

    /** The checks that apply to this instance, each with its state: a handful of light reads. */
    public List<ReadinessLine> lines() {
        var webhookList = webhooks.list();
        Optional<String> active = editionContext.activeEditionId();
        return InstanceReadiness.applicable(publicInstance).stream()
                .map(check -> line(check, webhookList, active))
                .toList();
    }

    private ReadinessLine line(Check check, List<WebhookService.WebhookView> webhookList, Optional<String> active) {
        if (check == Check.PURGE_ANNOUNCED) {
            return purgeLine();
        }
        if (check != Check.MINORS_EMERGENCY_CONTACT && check != Check.MINORS_AUTHORISATIONS) {
            return ReadinessLine.of(check, state(check, webhookList, active));
        }
        // Minors are read in the active edition: none active, nothing to count yet.
        if (active.isEmpty()) {
            return ReadinessLine.of(check, State.NOT_APPLICABLE);
        }
        int missing = editionContext.executeIn(
                active.get(),
                check == Check.MINORS_EMERGENCY_CONTACT
                        ? contacts::minorsWithoutEmergencyContact
                        : authorisations::missingCount);
        return ReadinessLine.of(check, InstanceReadiness.state(missing == 0), missing);
    }

    /**
     * The editions announced for purge: each by its name and the day it falls
     * due. Nothing to watch while no edition retention is set.
     */
    private ReadinessLine purgeLine() {
        if (conservation.retention().isEmpty()) {
            return ReadinessLine.of(Check.PURGE_ANNOUNCED, State.NOT_APPLICABLE);
        }
        var announced = conservation.announced(LocalDate.now(schedule.zoneId()), schedule.zoneId());
        String detail = announced.isEmpty()
                ? null
                : announced.stream()
                        .map(a -> a.editionNom() + " : " + a.purgeLe())
                        .collect(Collectors.joining(" ; "));
        return ReadinessLine.of(
                Check.PURGE_ANNOUNCED, InstanceReadiness.state(announced.isEmpty()), announced.size(), detail);
    }

    private State state(Check check, List<WebhookService.WebhookView> webhookList, Optional<String> active) {
        return switch (check) {
            case MAIL_CONFIGURED ->
                InstanceReadiness.state(InstanceReadiness.mailConfigured(mailMock, mailHost, mailFrom));
            case MAIL_ADMIN -> InstanceReadiness.state(adminAddress.resolue().isPresent());
            case PUBLIC_URL_HTTPS -> InstanceReadiness.state(InstanceReadiness.httpsUrl(publicUrl));
            case BACKUP_RECENT ->
                InstanceReadiness.state(InstanceReadiness.backupRecent(backups.lastConfiguredRun(), Instant.now()));
            case BACKUP_SPACE ->
                backups.freeSpaceSufficient().map(InstanceReadiness::state).orElse(State.NOT_APPLICABLE);
            case LEGAL_NOTICE -> InstanceReadiness.state(legalNotice.complete());
            case WEBHOOKS ->
                webhookList.isEmpty()
                        ? State.NOT_APPLICABLE
                        : InstanceReadiness.state(webhookList.stream().noneMatch(InstanceHealthService::failing));
            case EDITION_ACTIVE -> InstanceReadiness.state(active.isPresent());
            case PLAN_PUBLISHED ->
                active.isEmpty()
                        ? State.NOT_APPLICABLE
                        : InstanceReadiness.state(!editionContext.executeIn(active.get(), published::jamaisPublie));
            case MINORS_EMERGENCY_CONTACT, MINORS_AUTHORISATIONS, PURGE_ANNOUNCED ->
                throw new IllegalStateException("counted by line()");
            case RETENTION_CONFIGURED ->
                InstanceReadiness.state(
                        retention.edition().isPresent() && retention.account().isPresent());
            case SECRET_KEY ->
                cipher.available()
                        ? State.OK
                        // The boot refuses a missing key once a webhook exists: absent, it matters only if one does.
                        : webhookList.isEmpty() ? State.NOT_APPLICABLE : State.ATTENTION;
        };
    }

    /** An active webhook whose latest delivery gave up. */
    static boolean failing(WebhookService.WebhookView webhook) {
        var last = webhook.lastDelivery();
        return webhook.active()
                && last != null
                && (last.status() == DeliveryStatus.FAILED || last.status() == DeliveryStatus.ABANDONED);
    }
}
