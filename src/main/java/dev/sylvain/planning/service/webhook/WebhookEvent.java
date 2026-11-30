package dev.sylvain.planning.service.webhook;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * What a webhook can subscribe to — the published vocabulary of the payload's
 * {@code evenement} field, documented in {@code site/src/docs/comprendre/api-integrations.md}. The codes are a
 * contract with whoever filters on them in an n8n flow: never rename one.
 *
 * <p>Each event carries counts and ids, never a person (see
 * {@code site/src/docs/installer/rgpd.md}): a chat platform, often outside the EU, is no place
 * for an animateur's name, a minor's above all.</p>
 */
public enum WebhookEvent {
    PLANNING_PUBLISHED("planning.publie", false),
    SWAP_SUBMITTED("echange.soumis", false),
    SWAPS_PENDING("echanges.en_attente", false),
    AVAILABILITY_DECLARED("disponibilites.declaree", false),
    SOLVE_FINISHED("resolution.terminee", false),
    /**
     * The nightly backup covers the whole database, every edition at once: an
     * event of the instance, delivered whatever edition may emit.
     */
    BACKUP_FAILED("sauvegarde.echec", true),
    /** The morning weather query raised alerts: dates, phenomena, levels — a suggestion, never applied. */
    WEATHER_ALERT("meteo.alerte", false),
    /** An animateur reported from their espace that they will not come: the date and the seat, never who. */
    ABSENCE_REPORTED("absence.signalee", false),
    /** The organisation filed or accepted such a report: the date, the seat and the {@code issue}. */
    ABSENCE_HANDLED("absence.traitee", false),
    /** The organisation accepted or refused a swap request: only the {@code issue}. */
    SWAP_ARBITRATED("echange.arbitre", false),
    /** A seat was handed over by hand: the date and the seat, never who. */
    REPLACEMENT_APPLIED("remplacement.applique", false),
    /** Consignes laid down or lifted: the dates concerned. */
    CONSIGNE_CHANGED("consigne.posee", false),
    /** A batch of mails (publication, reminders) had failures: counts and the template, never an address. */
    MAIL_BATCH_FAILED("envois.echec", false),
    /** « Envoyer un test »: sent to one webhook on demand, never subscribed to. */
    TEST("test", true);

    private final String code;

    private final boolean instanceLevel;

    WebhookEvent(String code, boolean instanceLevel) {
        this.code = code;
        this.instanceLevel = instanceLevel;
    }

    /** The published code, {@code planning.publie}. */
    public String code() {
        return code;
    }

    /**
     * Whether the event belongs to the instance rather than to one edition: no
     * edition in its payload, and no edition policy to answer to.
     */
    public boolean instanceLevel() {
        return instanceLevel;
    }

    public static Optional<WebhookEvent> ofCode(String code) {
        return Arrays.stream(values()).filter(event -> event.code.equals(code)).findFirst();
    }

    /** The events a webhook may subscribe to, in the order the form lists them. */
    public static List<WebhookEvent> subscribable() {
        return Arrays.stream(values()).filter(event -> event != TEST).toList();
    }
}
