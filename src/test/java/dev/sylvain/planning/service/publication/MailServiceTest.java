package dev.sylvain.planning.service.publication;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.sylvain.planning.service.ProductName;
import dev.sylvain.planning.service.mail.MailMetrics;
import dev.sylvain.planning.service.mail.MailTemplates;
import dev.sylvain.planning.service.mail.MailTemplates.MailContent;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.Mailer;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The mails an administrator <b>asks for</b>, over a {@code MailService} built
 * by hand with a capturing {@code Mailer}: no SMTP, no Quarkus context.
 *
 * <p>The invariant of this class is the opposite of the one of the
 * notifications: here a failure <b>must propagate</b>. The mail does not
 * accompany an operation, it <i>is</i> the operation — without it the animateur
 * has no code and cannot get in, or the administrator believes they have
 * delivered a planning that never left. The best-effort policy is tested
 * separately, in {@code NotificationDispatcherTest}.</p>
 */
class MailServiceTest {

    private final List<Mail> envoyes = new ArrayList<>();
    private static final String LIEN = "https://planning.example.org/animateur/jeton-1";

    /** 13:32 UTC, 14:32 in Paris in winter: the hour a code is said to stop working. */
    private static final java.time.Instant EXPIRE = java.time.Instant.parse("2026-01-15T13:32:00Z");

    private final MailTemplates templates = MailTemplates.standalone(ProductName.neutral());
    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private MailService service;

    @BeforeEach
    void buildService() {
        service = service(mails -> envoyes.addAll(List.of(mails)), new AdminAddress(Optional.of("admin@example.org")));
    }

    private MailService service(Mailer mailer, AdminAddress adminAddress) {
        return new MailService(mailer, adminAddress, ProductName.neutral(), templates, new MailMetrics(registry));
    }

    /** A service whose SMTP refuses everything. */
    private MailService failingService() {
        return service(
                mails -> {
                    throw new IllegalStateException("SMTP down");
                },
                new AdminAddress(Optional.of("admin@example.org")));
    }

    /** Each send is counted under the template that wrote it, never under a recipient. */
    @Test
    void aSentMailIsCountedUnderItsTemplate() {
        service.sendAccessCode("A1", "alice@example.org", "Alice", "042137", LIEN, EXPIRE);

        assertThat(registry.get("planning.mail.sent")
                        .tag("template", "code-acces")
                        .counter()
                        .count())
                .isEqualTo(1.0);
        assertThat(registry.find("planning.mail.failures").counters()).isEmpty();
    }

    /** An SMTP failure is counted, and still reaches the caller. */
    @Test
    void aFailedSendIsCountedAndStillPropagates() {
        MailService failing = failingService();

        assertThatThrownBy(() -> failing.sendAccessCode("A1", "alice@example.org", "Alice", "042137", LIEN, EXPIRE))
                .isInstanceOf(IllegalStateException.class);

        assertThat(registry.get("planning.mail.failures")
                        .tag("template", "code-acces")
                        .counter()
                        .count())
                .isEqualTo(1.0);
        assertThat(registry.find("planning.mail.sent").counters()).isEmpty();
    }

    /**
     * The organisation's words leave as typed: escaped in the HTML part, whole in
     * the text part, with the subject on one line and a link to the espace.
     */
    @Test
    void theTeamMessageLeavesAsTypedAndEscapedInTheHtmlPart() {
        service.sendTeamMessage(
                "A1",
                "alice@example.org",
                "Alice",
                "Les portes ouvrent à 8 h 30",
                "Soyez là à 8 h.\nAvec <b>votre</b> badge.\n\nMerci & à demain.",
                LIEN);

        Mail mail = envoyes.get(0);
        assertThat(mail.getSubject()).isEqualTo("Les portes ouvrent à 8 h 30 — Planning Équipes");
        assertThat(mail.getText())
                .contains("Bonjour Alice,")
                .contains("Soyez là à 8 h.\nAvec <b>votre</b> badge.")
                .contains("Merci & à demain.")
                .contains(LIEN);
        assertThat(mail.getHtml())
                .contains("Avec &lt;b&gt;votre&lt;/b&gt; badge.")
                .contains("Merci &amp; à demain.")
                .doesNotContain("<b>votre</b>");
        assertThat(registry.get("planning.mail.sent")
                        .tag("template", "message-equipe")
                        .counter()
                        .count())
                .isEqualTo(1.0);
    }

    @Test
    void theTeamMessageIsAnExplicitSendWhoseFailurePropagates() {
        MailService failing = failingService();

        assertThatThrownBy(() -> failing.sendTeamMessage("A1", "alice@example.org", "Alice", "Sujet", "Texte", LIEN))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void theTextIsCutAtItsBlankLinesAndItsLines() {
        assertThat(MailService.paragraphs("a\nb\n\n  \nc")).containsExactly(List.of("a", "b"), List.of("c"));
        assertThat(MailService.paragraphs("a\r\nb")).containsExactly(List.of("a", "b"));
    }

    @Test
    void thePlanningMailAttachesThePdfAndTheEspaceLink() {
        byte[] pdf = {1, 2, 3};

        service.sendIndividualPlanning(
                "A1",
                "alice@example.org",
                "Alice",
                "https://planning.example.org/animateur/jeton-1",
                new MailService.PremierCreneau("mardi 10/08", "9h", "Stand jeux"),
                pdf,
                "planning-Alice-Martin.pdf");

        assertThat(envoyes).hasSize(1);
        Mail mail = envoyes.get(0);
        assertThat(mail.getTo()).containsExactly("alice@example.org");
        assertThat(mail.getSubject()).isEqualTo("Votre planning est prêt — Planning Équipes");
        assertThat(mail.getText())
                .contains("Bonjour Alice,")
                .contains("Votre premier créneau : mardi 10/08 à 9h, Stand jeux. Tout le planning est en pièce jointe.")
                .contains("https://planning.example.org/animateur/jeton-1");
        assertThat(mail.getAttachments()).hasSize(1);
        assertThat(mail.getAttachments().get(0).getName()).isEqualTo("planning-Alice-Martin.pdf");
        assertThat(mail.getAttachments().get(0).getContentType()).isEqualTo("application/pdf");
    }

    /** With no public URL (no espace link), the mail leaves without the link. */
    @Test
    void thePlanningMailWithoutAnEspaceLinkIsStillComplete() {
        service.sendIndividualPlanning("A1", "alice@example.org", null, null, null, new byte[] {1}, "planning.pdf");

        assertThat(envoyes).hasSize(1);
        assertThat(envoyes.get(0).getText())
                .contains("Bonjour,")
                .doesNotContain("Votre espace")
                .doesNotContain("premier créneau");
    }

    /** The access code leaves in clear in the body, with how long it is valid. */
    @Test
    void theAccessCodeIsSentWithItsValidity() {
        service.sendAccessCode("A1", "alice@example.org", "Alice", "042137", LIEN, EXPIRE);

        assertThat(envoyes).hasSize(1);
        // The code stays out of the subject: it would show on a locked screen.
        assertThat(envoyes.get(0).getSubject())
                .isEqualTo("Votre code d'accès — Planning Équipes")
                .doesNotContain("042137");
        assertThat(envoyes.get(0).getText())
                .contains("Bonjour Alice")
                .contains("042137")
                .contains("valable jusqu'à 14h32")
                .contains("Ouvrir mon espace : " + LIEN);
    }

    /** No mail, no access: a failure to send the code must propagate. */
    @Test
    void theAccessCodeValidityIsSaidInTheInstanceZone() {
        var tokyo = new MailService(
                mails -> envoyes.addAll(List.of(mails)),
                new AdminAddress(Optional.of("admin@example.org")),
                ProductName.neutral(),
                MailTemplates.standalone(java.time.ZoneId.of("Asia/Tokyo"), ProductName.neutral()),
                new MailMetrics(registry));

        tokyo.sendAccessCode("A1", "alice@example.org", "Alice", "042137", LIEN, EXPIRE);

        assertThat(envoyes.get(0).getText()).contains("valable jusqu'à 22h32");
    }

    @Test
    void aFailedAccessCodeSendPropagatesToTheCaller() {
        service = failingService();

        assertThatThrownBy(() -> service.sendAccessCode("A1", "alice@example.org", "Alice", "042137", LIEN, EXPIRE))
                .isInstanceOf(IllegalStateException.class);
    }

    /**
     * Unlike the notifications, sending the planning is an explicit admin
     * action: a failure must propagate to be shown, not be swallowed.
     */
    @Test
    void aFailedPlanningSendPropagatesToTheCaller() {
        service = failingService();

        assertThatThrownBy(() -> service.sendIndividualPlanning(
                        "A1", "alice@example.org", "Alice", null, null, new byte[] {1}, "planning.pdf"))
                .isInstanceOf(IllegalStateException.class);
    }

    /**
     * The manual reminder is an explicit click, not a nightly best effort: a
     * failure must reach the organiser, who is then told who was missed.
     */
    @Test
    void aFailedManualReminderPropagates() {
        service = failingService();

        assertThatThrownBy(() -> service.sendRelanceConfirmation("A1", "alice@example.org", "Alice", null))
                .isInstanceOf(IllegalStateException.class);
    }

    /**
     * The hand writes exactly what the night writes: the mail is held to the
     * shared rendering of {@link RelanceConfirmationMail}, as the night's
     * draft is in {@code RelanceConfirmationMailTest}.
     */
    @Test
    void theManualReminderIsTheSharedRenderingWithTheEspaceLink() {
        String lien = "https://planning.example.org/animateur/jeton-1";
        service.sendRelanceConfirmation("A1", "alice@example.org", "Alice", lien);
        MailContent partage = RelanceConfirmationMail.render(templates, ProductName.neutral(), "Alice", lien);

        assertThat(envoyes).hasSize(1);
        Mail mail = envoyes.get(0);
        assertThat(mail.getTo()).containsExactly("alice@example.org");
        assertThat(mail.getSubject()).isEqualTo(partage.subject()).contains("Merci de confirmer votre planning");
        assertThat(mail.getText())
                .isEqualTo(partage.text())
                .contains("Bonjour Alice,")
                .contains(lien);
        assertThat(mail.getHtml()).isEqualTo(partage.html());
    }

    /** The test mail of the Débogage screen exists to reveal a broken SMTP. */
    @Test
    void theTestMailPropagatesItsFailure() {
        service = failingService();

        assertThatThrownBy(() -> service.sendTestMail()).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void withoutAnAdminAddressTheTestMailSaysSoInsteadOfLeaving() {
        service = service(mails -> envoyes.addAll(List.of(mails)), new AdminAddress(Optional.empty()));

        assertThatThrownBy(() -> service.sendTestMail())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("MAIL_ADMIN");
        assertThat(envoyes).isEmpty();
    }

    /**
     * The explicit sends are recorded against the animateur too, and the
     * failure still propagates: recording is next to the policy, not a
     * replacement for it.
     */
    @Test
    void aFailedExplicitSendIsRecordedByIdAndStillPropagates() {
        List<String> recorded = new ArrayList<>();
        MailService failing = new MailService(
                mails -> {
                    throw new IllegalStateException("535 5.7.8 Authentication failed");
                },
                new AdminAddress(Optional.of("admin@example.org")),
                ProductName.neutral(),
                templates,
                new MailMetrics(
                        registry,
                        (animateurId, template, outcome) ->
                                recorded.add(animateurId + " " + template + " " + outcome.category())));

        assertThatThrownBy(() -> failing.sendRelanceConfirmation("A1", "alice@example.org", "Alice", null))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(failing::sendTestMail).isInstanceOf(IllegalStateException.class);

        assertThat(recorded).containsExactly("A1 mail/relance-confirmation AUTHENTIFICATION");
    }

    @Test
    void theSubjectOfAChangedPlanningNamesTheDaysAndNeverStartsWithTheProduct() {
        LocalDate mardi = LocalDate.of(2026, 8, 11);

        assertThat(MailService.subjectChanged(List.of(mardi))).isEqualTo("votre planning a changé : mardi 11/08");
        assertThat(MailService.subjectChanged(List.of(mardi, mardi.plusDays(1))))
                .isEqualTo("votre planning a changé : mardi 11/08 et mercredi 12/08");
        assertThat(MailService.subjectChanged(List.of(mardi, mardi.plusDays(1), mardi.plusDays(2))))
                .isEqualTo("votre planning a changé : mardi 11/08 et 2 autres jours");
        assertThat(ProductName.neutral().subject(MailService.subjectChanged(List.of(mardi))))
                .startsWith("Votre planning a changé")
                .doesNotStartWith("Planning Équipes");
    }

    @Test
    void theAttachmentIsDatedAsciiAndNamesNobody() {
        assertThat(MailService.planningAttachmentName(LocalDate.of(2026, 8, 11)))
                .isEqualTo("planning-2026-08-11.pdf");
    }
}
