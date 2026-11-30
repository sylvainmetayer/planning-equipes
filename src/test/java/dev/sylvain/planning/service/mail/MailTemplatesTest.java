package dev.sylvain.planning.service.mail;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.domain.ContactOrganisation;
import dev.sylvain.planning.service.ProductName;
import dev.sylvain.planning.service.mail.MailTemplates.MailContent;
import io.quarkus.mailer.Mail;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * The HTML side of every mail, which the wording tests do not read: the shared
 * layout around the message, the branding it carries, and the escaping that
 * keeps a name from becoming markup. No container: the standalone engine reads
 * the very same templates from the classpath.
 */
class MailTemplatesTest {

    private static final MailBranding BRANDED = new MailBranding(
            new byte[] {1, 2, 3},
            "image/png",
            "png",
            "#111111",
            "#666666",
            "#aa0000",
            "#eeeeee",
            "#f5f5f5",
            "Les Bénévoles du Jeu");

    @Test
    void bothPartsSayTheSameThingAndTheHtmlOneWearsTheLayout() {
        MailTemplates templates = MailTemplates.standalone(new ProductName("Planning Machin"), BRANDED);

        MailContent content = templates.render(
                "mail/code-acces",
                "Planning Machin — votre code d'accès",
                MailTemplates.values("prenom", "Alice", "code", "123456", "lienEspace", null, "jusqua", "14h32"));

        assertThat(content.text())
                .startsWith("Bonjour Alice,\n\n")
                .contains("Voici votre code d'accès à votre espace : 123456")
                .doesNotContain("<");
        assertThat(content.html())
                // The subject is a value, so the layout escapes it like any other.
                .contains("<title>Planning Machin — votre code d&#39;accès</title>")
                .contains("Bonjour Alice,")
                .contains("123456")
                .contains("cid:" + MailTemplates.LOGO_CID)
                .contains("border-top:4px solid #aa0000")
                .contains("Les Bénévoles du Jeu — Planning Machin");
    }

    @Test
    void aNameTypedWithMarkupStaysTextInTheHtmlPart() {
        MailTemplates templates = MailTemplates.standalone(ProductName.neutral());

        MailContent content = templates.render(
                "mail/echange-propose",
                "sujet",
                MailTemplates.values(
                        "demandeur",
                        "<script>alert(1)</script> Dupont",
                        "nombre",
                        2,
                        "echanges",
                        List.of(),
                        "lienEspace",
                        null));

        assertThat(content.html()).doesNotContain("<script>").contains("&lt;script&gt;");
        assertThat(content.text()).contains("<script>alert(1)</script> Dupont vous propose 2 échanges de créneaux :");
    }

    @Test
    void theLogoTravelsInlineOnlyWhenTheDeploymentHasOne() {
        MailContent content = new MailContent("sujet", "texte", "<p>html</p>");

        Mail branded = MailTemplates.standalone(ProductName.neutral(), BRANDED).toMail("a@example.org", content);
        assertThat(branded.getText()).isEqualTo("texte");
        assertThat(branded.getHtml()).isEqualTo("<p>html</p>");
        assertThat(branded.getAttachments()).hasSize(1);
        assertThat(branded.getAttachments().get(0).isInlineAttachment()).isTrue();
        assertThat(branded.getAttachments().get(0).getContentId()).isEqualTo("<" + MailTemplates.LOGO_CID + ">");
        assertThat(branded.getAttachments().get(0).getContentType()).isEqualTo("image/png");

        Mail neutral = MailTemplates.standalone(ProductName.neutral()).toMail("a@example.org", content);
        assertThat(neutral.getHtml()).isEqualTo("<p>html</p>");
        assertThat(neutral.getAttachments()).isEmpty();
        assertThat(MailTemplates.standalone(ProductName.neutral())
                        .render("mail/test", "s", MailTemplates.values("horodatage", "x"))
                        .html())
                .doesNotContain("cid:");
    }

    /**
     * The hole moving the wording out of Java opens: the exhaustive
     * {@code switch} of {@code NotificationWriter} still forces a case per
     * notification, but a case naming a template nobody wrote compiles, and
     * only fails the day that mail goes out. So every {@code mail/x} the two
     * mail classes name must exist as both parts, and every part must have its
     * twin — a text-only mail would silently lose its HTML, and the reverse
     * would send nothing readable to a client refusing HTML.
     */
    @Test
    void everyTemplateNamedInTheCodeExistsInBothParts() throws IOException {
        List<Path> sources = List.of(
                Path.of("src/main/java/dev/sylvain/planning/service/publication/MailService.java"),
                Path.of("src/main/java/dev/sylvain/planning/service/notification/NotificationWriter.java"));
        Set<String> names = new TreeSet<>();
        for (Path source : sources) {
            Matcher matcher = Pattern.compile("\"mail/([a-z-]+)\"").matcher(Files.readString(source));
            while (matcher.find()) {
                names.add(matcher.group(1));
            }
        }
        assertThat(names).as("templates named by the mail classes").hasSizeGreaterThanOrEqualTo(12);

        Path folder = Path.of("src/main/resources/templates/mail");
        for (String name : names) {
            assertThat(folder.resolve(name + ".txt"))
                    .as("text part of %s", name)
                    .exists();
            assertThat(folder.resolve(name + ".html"))
                    .as("HTML part of %s", name)
                    .exists();
        }
        try (Stream<Path> files = Files.list(folder)) {
            for (Path file : files.toList()) {
                String fileName = file.getFileName().toString();
                // Shared pieces with one variant only: the HTML frame, its button, the text footer.
                if (Set.of("layout.html", "bouton.html", "pied.txt").contains(fileName) || Files.isDirectory(file)) {
                    continue;
                }
                String twin = fileName.endsWith(".txt")
                        ? fileName.replace(".txt", ".html")
                        : fileName.replace(".html", ".txt");
                assertThat(folder.resolve(twin)).as("twin of %s", fileName).exists();
            }
        }
    }

    @Test
    void listsAndConditionsRenderTheSameInBothParts() {
        MailTemplates templates = MailTemplates.standalone(ProductName.neutral());

        MailContent content = templates.render(
                "mail/planning-publie",
                "sujet",
                MailTemplates.values(
                        "prenom",
                        null,
                        "lienEspace",
                        null,
                        "premiereDiffusion",
                        false,
                        "changements",
                        List.of("samedi : A remplace B", "dimanche : libre"),
                        "demandes",
                        List.of(),
                        "journeesModifiees",
                        List.of()));

        assertThat(content.text())
                .startsWith("""
                        Bonjour,

                        Votre planning a changé depuis le dernier envoi. Voici ce qui vous concerne :

                        - samedi : A remplace B
                        - dimanche : libre

                        Le planning à jour est en pièce jointe.
                        """)
                .doesNotContain("Vos demandes d'échange")
                .doesNotContain("Votre espace en ligne")
                .endsWith("\nÀ bientôt,\nL'équipe d'organisation\n");
        assertThat(content.html())
                .contains("<p style=\"margin:0 0 6px;\">samedi : A remplace B</p>")
                .doesNotContain("Vos demandes d'échange")
                .doesNotContain("href");
    }

    private static MailTemplates templatesFor(String event, ContactOrganisation contact, MailSender sender) {
        return MailTemplates.standalone(
                new ProductName("Planning", () -> event), MailBranding.NEUTRAL, () -> contact, sender);
    }

    @Test
    void theFooterSaysWhyYouReceiveItAndWhoToTellOnlyWhenAContactExists() {
        MailTemplates templates = templatesFor(
                "Fête du jeu", new ContactOrganisation("01 02 03 04 05", "equipe@example.org"), MailSender.NONE);

        MailContent content = templates.render(
                "mail/code-acces",
                "s",
                MailTemplates.values("prenom", "Ada", "code", "123456", "jusqua", "12:00", "lienEspace", null));

        String phrase = "Vous recevez ce message car vous êtes dans l'équipe de Fête du jeu. "
                + "Ce n'est pas vous, ou l'adresse a changé ? Écrivez à equipe@example.org.";
        assertThat(content.text()).contains(phrase);
        assertThat(content.html())
                .contains("Vous recevez ce message car vous êtes dans l'équipe de Fête du jeu.")
                .contains("<a href=\"mailto:equipe@example.org\"");
        // A telephone alone is called, not written to.
        assertThat(templatesFor("Fête du jeu", new ContactOrganisation("01 02 03 04 05", null), MailSender.NONE)
                        .render(
                                "mail/code-acces",
                                "s",
                                MailTemplates.values(
                                        "prenom", "Ada", "code", "123456", "jusqua", "12:00", "lienEspace", null))
                        .text())
                .contains("Appelez le 01 02 03 04 05.");
        // No contact, or no event: no sentence at all, in either part.
        for (MailTemplates silent : List.of(
                templatesFor("Fête du jeu", ContactOrganisation.empty(), MailSender.NONE),
                templatesFor(null, new ContactOrganisation(null, "equipe@example.org"), MailSender.NONE))) {
            MailContent none = silent.render(
                    "mail/code-acces",
                    "s",
                    MailTemplates.values("prenom", "Ada", "code", "123456", "jusqua", "12:00", "lienEspace", null));
            assertThat(none.text()).doesNotContain("Vous recevez ce message");
            assertThat(none.html()).doesNotContain("Vous recevez ce message");
        }

        // A mail to an administrator is not "from the team": no footer, whatever the contact.
        MailTemplates withContact = templatesFor(
                "Fête du jeu", new ContactOrganisation("01 02 03 04 05", "equipe@example.org"), MailSender.NONE);
        for (String adminMail : List.of("mail/test")) {
            MailContent adminContent = withContact.render(adminMail, "s", MailTemplates.values("horodatage", "x"));
            assertThat(adminContent.text()).as(adminMail).doesNotContain("Vous recevez ce message");
            assertThat(adminContent.html()).as(adminMail).doesNotContain("Vous recevez ce message");
        }
    }

    @Test
    void theSenderNamesTheEventAndRepliesGoWhereTheInstanceSaidAndNowhereElse() {
        MailContent content = new MailContent("sujet", "texte", null);
        MailSender sender = new MailSender("planning@example.org", null, "humain@example.org");

        Mail mail =
                templatesFor("Fête du jeu", ContactOrganisation.empty(), sender).toMail("a@example.org", content);
        assertThat(mail.getFrom()).isEqualTo("\"Fête du jeu – organisation\" <planning@example.org>");
        assertThat(mail.getReplyTo()).isEqualTo("humain@example.org");

        // A name the operator chose wins, stripped of what would end its quote or its line.
        Mail named = templatesFor(
                        "Fête du jeu",
                        ContactOrganisation.empty(),
                        new MailSender("planning@example.org", "L'équipe \"Jeu\"\r\nBcc: x", null))
                .toMail("a@example.org", content);
        assertThat(named.getFrom()).isEqualTo("\"L'équipe JeuBcc: x\" <planning@example.org>");
        assertThat(named.getReplyTo()).isNull();

        // An address the operator already wrote with a name is left to the mailer.
        Mail own = templatesFor(
                        "Fête du jeu", ContactOrganisation.empty(), new MailSender("Moi <m@example.org>", null, null))
                .toMail("a@example.org", content);
        assertThat(own.getFrom()).isNull();
    }

    @Test
    void theHiddenPreviewTextSaysTheNewsInsteadOfRepeatingTheProductName() {
        MailTemplates templates = MailTemplates.standalone(ProductName.neutral());

        MailContent first = templates.render(
                "mail/planning-individuel",
                "sujet",
                MailTemplates.values(
                        "prenom",
                        "Alice",
                        "lienEspace",
                        null,
                        "premierJour",
                        "mardi 11/08",
                        "premiereHeure",
                        "9h",
                        "premierStand",
                        "Stand jeux"));

        assertThat(first.html())
                .contains("display:none")
                .contains("Votre premier créneau : mardi 11/08 à 9h, Stand jeux.");
        assertThat(first.text())
                .contains(
                        "Votre premier créneau : mardi 11/08 à 9h, Stand jeux. Tout le planning est en pièce jointe.");
        // A mail with no preview of its own falls back on its subject, never on the product line.
        assertThat(templates
                        .render("mail/test", "Mail de test — X", MailTemplates.values("horodatage", "x"))
                        .html())
                .contains(
                        "overflow:hidden;opacity:0;font-size:1px;line-height:1px;mso-hide:all;\">Mail de test — X</div>");
    }

    @Test
    void aMailAsksItsGestureWithAButtonAndKeepsTheLinkInClear() {
        MailTemplates templates = MailTemplates.standalone(ProductName.neutral());
        String lien = "https://planning.example.org/animateur/jeton";

        MailContent content = templates.render(
                "mail/rappel-veille",
                "sujet",
                MailTemplates.values(
                        "prenom",
                        "Alice",
                        "jour",
                        "mardi 11 août",
                        "postes",
                        List.of("Stand jeux 9h-12h"),
                        "lienEspace",
                        lien));

        assertThat(content.html())
                .contains("class=\"m-btn\" href=\"" + lien + "\"")
                .contains("Voir mon planning</a>")
                // 12 + 20 + 12 px: the 44 px of a finger.
                .contains("padding:12px 24px;font-size:15px;line-height:20px")
                .contains(">" + lien + "</p>");
        assertThat(content.text()).contains("Voir mon planning : " + lien);
    }

    @Test
    void theLayoutDeclaresBothColourSchemesAndRepaintsTheCardInTheDarkOne() {
        String html = MailTemplates.standalone(ProductName.neutral())
                .render("mail/test", "s", MailTemplates.values("horodatage", "x"))
                .html();

        assertThat(html)
                .contains("<meta name=\"color-scheme\" content=\"light dark\">")
                .contains("<meta name=\"supported-color-schemes\" content=\"light dark\">")
                .contains("@media (prefers-color-scheme: dark)")
                .contains(".m-card{ background:");
    }
}
