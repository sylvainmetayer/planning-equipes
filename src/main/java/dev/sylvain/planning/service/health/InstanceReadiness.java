package dev.sylvain.planning.service.health;

import dev.sylvain.planning.service.backup.BackupRun;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * « Prêt pour l'événement »: the list of what an operator checks before an
 * event, and the pure rules that read each answer. The list is the one source
 * of the Paramètres card <b>and</b> of the « Une semaine avant » table of the
 * operations guide — {@code InstanceReadinessDocumentationTest} holds the two
 * together — so a check added here is a row to write there, and the reverse.
 *
 * <p>Nothing here carries a configuration value: a check answers a state, and
 * the label says what was asked, never what was found.</p>
 */
public final class InstanceReadiness {

    private InstanceReadiness() {}

    /** How a check stands. {@code NOT_APPLICABLE}: nothing to watch yet (no webhook, no active edition). */
    public enum State {
        OK,
        ATTENTION,
        NOT_APPLICABLE
    }

    /**
     * One check of the list.
     *
     * @param label      what is asked, in French, as the guide's table words it
     * @param guide      the page of the {@code installer/} guide that explains it, anchor included
     * @param publicOnly whether it only means something on a public instance
     */
    public enum Check {
        MAIL_CONFIGURED("Le serveur de courriel est configuré", "courriels.md", false),
        MAIL_ADMIN("L'adresse d'administration (MAIL_ADMIN) est renseignée", "sauvegarde-et-restauration.md", false),
        PUBLIC_URL_HTTPS("L'adresse publique (PUBLIC_URL) est en https", "installation.md", false),
        BACKUP_RECENT("Une sauvegarde de nuit récente existe", "sauvegarde-et-restauration.md", false),
        BACKUP_SPACE("Le volume de sauvegarde a assez d'espace libre", "sauvegarde-et-restauration.md", false),
        LEGAL_NOTICE("Les mentions légales sont complètes", "mentions-legales.md", true),
        WEBHOOKS("Aucun webhook n'est en échec", "appels-sortants.md", false),
        EDITION_ACTIVE("L'édition de l'événement est active", "envois-automatiques.md", false),
        PLAN_PUBLISHED("Le plan est publié", "envois-automatiques.md", false),
        SECRET_KEY("La clé de chiffrement de l'instance est présente", "appels-sortants.md", false),
        MINORS_EMERGENCY_CONTACT("Chaque mineur a un contact d'urgence", "rgpd.md", false),
        RETENTION_CONFIGURED(
                "Les durées de conservation (EDITION_RETENTION, ACCOUNT_RETENTION) sont renseignées",
                "conservation-des-donnees.md",
                false),
        PURGE_ANNOUNCED("Aucune purge d'édition n'est annoncée", "conservation-des-donnees.md", false),
        MINORS_AUTHORISATIONS(
                "Aucune autorisation de mineur de moins de 16 ans ne manque", "rgpd-limites-a-consigner.md", false);

        private final String label;
        private final String guide;
        private final boolean publicOnly;

        Check(String label, String guide, boolean publicOnly) {
            this.label = label;
            this.guide = guide;
            this.publicOnly = publicOnly;
        }

        public String label() {
            return label;
        }

        /** The file of the guide, under {@code installer/}. */
        public String guide() {
            return guide;
        }

        public boolean publicOnly() {
            return publicOnly;
        }
    }

    /** A night's backup older than this is a backup that did not run. */
    static final Duration BACKUP_MAX_AGE = Duration.ofHours(36);

    /** Not the mocked mailer, not the shipped local relay, not the shipped sender address. */
    public static boolean mailConfigured(boolean mock, String host, String from) {
        if (mock || host == null || host.isBlank()) {
            return false;
        }
        String h = host.strip().toLowerCase(Locale.ROOT);
        boolean local = h.equals("localhost") || h.equals("127.0.0.1") || h.equals("::1") || h.equals("[::1]");
        boolean shippedSender = from == null
                || from.isBlank()
                || from.strip().toLowerCase(Locale.ROOT).endsWith("@localhost");
        return !local && !shippedSender;
    }

    public static boolean httpsUrl(String url) {
        return url != null && url.strip().toLowerCase(Locale.ROOT).startsWith("https://");
    }

    /** {@code run} is {@code null} when no backup is configured: nothing is planned, so nothing is recent. */
    public static boolean backupRecent(BackupRun run, Instant now) {
        return run != null
                && run.succeeded()
                && run.attemptedAt() != null
                && Duration.between(run.attemptedAt(), now).compareTo(BACKUP_MAX_AGE) <= 0;
    }

    public static State state(boolean ok) {
        return ok ? State.OK : State.ATTENTION;
    }

    /** One line as the screen and the API carry it: the code is the {@link Check} name. */
    public record ReadinessLine(
            String code,
            String libelle,
            State etat,
            String guide,
            @Schema(nullable = true) Integer compte,
            @Schema(nullable = true) String detail) {

        public static ReadinessLine of(Check check, State state) {
            return of(check, state, null, null);
        }

        /** {@code compte}: how many were found wanting, for the checks that count (a number, never a value). */
        public static ReadinessLine of(Check check, State state, Integer compte) {
            return of(check, state, compte, null);
        }

        /**
         * {@code detail}: what the check found, when it must say more than a number — an edition's name
         * and the day it is purged. Never a configuration value, never a person.
         */
        public static ReadinessLine of(Check check, State state, Integer compte, String detail) {
            return new ReadinessLine(check.name(), check.label(), state, check.guide(), compte, detail);
        }
    }

    /** The checks that apply to this instance, in order. */
    public static List<Check> applicable(boolean publicInstance) {
        return java.util.Arrays.stream(Check.values())
                .filter(check -> publicInstance || !check.publicOnly())
                .toList();
    }
}
