package dev.sylvain.planning.service.mail;

import dev.sylvain.planning.config.ConfigBranding;
import dev.sylvain.planning.domain.ContactOrganisation;
import dev.sylvain.planning.service.ProductName;
import dev.sylvain.planning.service.referentiel.ParametresService;
import io.quarkus.mailer.Mail;
import io.quarkus.qute.Engine;
import io.quarkus.qute.HtmlEscaper;
import io.quarkus.qute.ReflectionValueResolver;
import io.quarkus.qute.TemplateInstance;
import io.quarkus.qute.TemplateLocator;
import io.quarkus.qute.Variant;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

/**
 * Where every mail body comes from: a pair of Qute templates under
 * {@code resources/templates/mail/}, {@code <name>.txt} for the plain-text
 * part and {@code <name>.html} for the HTML alternative, the latter built on
 * the shared {@code mail/layout.html} — the deployment's logo, palette and
 * name around the message. The wording lives in the templates and nowhere
 * else; the Java side names the template and hands it its values.
 *
 * <p>Two engines, one contract. Under Quarkus the injected {@link Engine} is
 * the one the extension validated at build time; {@link #standalone} builds
 * the same thing from the classpath for the unit tests, which assert on the
 * wording without a container. Both remove standalone lines and escape HTML
 * in {@code .html} templates, so a name typed with a {@code <} renders as
 * text, never as markup.</p>
 *
 * <p>The HTML part is an alternative, never a replacement: {@link #toMail}
 * always sends the text part as well, which is what the tests read and what a
 * client refusing HTML shows.</p>
 */
@ApplicationScoped
public class MailTemplates {

    private static final Logger LOG = Logger.getLogger(MailTemplates.class);

    private static final String HTML_SUFFIX = ".html";
    private static final String TEXT_SUFFIX = ".txt";

    /** Content id of the inlined logo, referenced as {@code cid:} by the layout. */
    static final String LOGO_CID = "logo@planning-equipes";

    /** The instance's wall clock, which an hour written in a mail is read on. */
    private final ZoneId zone;

    private final Engine engine;

    private final ProductName productName;

    private final MailBranding branding;

    /** Who to call or write to about the edition being served; read at each mail, edition-scoped. */
    private final Supplier<ContactOrganisation> contact;

    private final MailSender sender;

    @Inject
    MailTemplates(
            Engine engine,
            ProductName productName,
            ConfigBranding config,
            ParametresService parametres,
            @ConfigProperty(name = "quarkus.mailer.from") Optional<String> from,
            @ConfigProperty(name = "planning.mail.from-name") Optional<String> fromName,
            @ConfigProperty(name = "planning.mail.reply-to") Optional<String> replyTo,
            @ConfigProperty(name = "planning.notifications.zone", defaultValue = "Europe/Paris") String zone) {
        this(
                ZoneId.of(zone),
                engine,
                productName,
                MailBranding.of(config),
                parametres::getContactOrganisation,
                new MailSender(from.orElse(null), fromName.orElse(null), replyTo.orElse(null)));
        if (from.filter(f -> f.contains("<")).isPresent()
                && fromName.filter(n -> !n.isBlank()).isPresent()) {
            LOG.warn("MAIL_FROM already carries a name: MAIL_FROM_NAME is ignored."
                    + " Put the bare address in MAIL_FROM, or leave MAIL_FROM_NAME empty.");
        }
    }

    private MailTemplates(
            ZoneId zone,
            Engine engine,
            ProductName productName,
            MailBranding branding,
            Supplier<ContactOrganisation> contact,
            MailSender sender) {
        this.zone = zone;
        this.engine = engine;
        this.productName = productName;
        this.branding = branding;
        this.contact = contact;
        this.sender = sender;
    }

    /** The engine of a unit test: the same templates, read from the classpath, no branding image. */
    public static MailTemplates standalone(ProductName productName) {
        return standalone(productName, MailBranding.NEUTRAL);
    }

    public static MailTemplates standalone(ProductName productName, MailBranding branding) {
        return standalone(productName, branding, ContactOrganisation::empty, MailSender.NONE);
    }

    public static MailTemplates standalone(
            ProductName productName, MailBranding branding, Supplier<ContactOrganisation> contact, MailSender sender) {
        return standalone(ZoneId.of("Europe/Paris"), productName, branding, contact, sender);
    }

    /** The same, on an instance whose zone is not Paris. */
    public static MailTemplates standalone(ZoneId zone, ProductName productName) {
        return standalone(zone, productName, MailBranding.NEUTRAL, ContactOrganisation::empty, MailSender.NONE);
    }

    private static MailTemplates standalone(
            ZoneId zone,
            ProductName productName,
            MailBranding branding,
            Supplier<ContactOrganisation> contact,
            MailSender sender) {
        return new MailTemplates(zone, standaloneEngine(), productName, branding, contact, sender);
    }

    public ZoneId zone() {
        return zone;
    }

    /**
     * A subject, and the text and HTML bodies of one mail.
     */
    public record MailContent(String subject, String text, String html) {}

    /**
     * Renders both parts of {@code template} ({@code mail/xxx}, without a
     * suffix) with {@code values} — keys the templates read, {@code null}
     * allowed and read as absent by {@code {#if}}.
     */
    public MailContent render(String template, String subject, Map<String, Object> values) {
        Map<String, Object> data = new HashMap<>(values);
        data.put("sujet", subject);
        data.put("productName", productName.value());
        data.put("organisation", branding.organisation());
        data.put("headline", branding.headline());
        data.put("muted", branding.muted());
        data.put("accent", branding.accent());
        data.put("highlight", branding.highlight());
        data.put("pill", branding.pill());
        data.put("logoCid", branding.logo() == null ? null : LOGO_CID);
        putFooter(data, template);
        String text = render(template + TEXT_SUFFIX, data);
        String footer = render("mail/pied" + TEXT_SUFFIX, data).strip();
        return new MailContent(
                subject,
                footer.isEmpty() ? text : text.stripTrailing() + "\n\n" + footer + "\n",
                render(template + HTML_SUFFIX, data));
    }

    /**
     * The mails written to an animateur: only they are "in the team" the footer speaks of. Any other
     * template — an administrator's, an account's — carries no footer, so a new one is born without.
     */
    private static final Set<String> TO_ANIMATEUR = Set.of(
            "mail/planning-individuel",
            "mail/planning-publie",
            "mail/code-acces",
            "mail/invitation-declaration",
            "mail/rappel-veille",
            "mail/relance-collecte",
            "mail/relance-confirmation",
            "mail/echange-propose",
            "mail/echange-decline",
            "mail/signalement-accepte",
            "mail/signalement-classe",
            "mail/covoiturage-valide");

    /** What the footer says: which event the reader is part of, and who to tell when the address is wrong. */
    private void putFooter(Map<String, Object> data, String template) {
        if (!TO_ANIMATEUR.contains(template)) {
            data.put("piedContact", false);
            return;
        }
        ContactOrganisation who = ContactOrganisation.empty();
        try {
            who = contact.get();
        } catch (RuntimeException e) {
            // Outside an edition (account, backup): no contact, no footer sentence.
        }
        String email = who == null ? null : blankToNull(who.email());
        String telephone = who == null ? null : blankToNull(who.telephone());
        String event = productName.event().orElse(null);
        data.put("evenement", event);
        data.put("contactEmail", email);
        data.put("contactTelephone", telephone);
        data.put("piedContact", event != null && (email != null || telephone != null));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private String render(String id, Map<String, Object> data) {
        TemplateInstance instance = engine.getTemplate(id).instance();
        data.forEach(instance::data);
        return instance.render();
    }

    /** The values of a template, in {@code key, value} pairs; {@code null} values are kept. */
    public static Map<String, Object> values(Object... keyValues) {
        if (keyValues.length % 2 != 0) {
            throw new IllegalArgumentException("Template values come in key/value pairs");
        }
        Map<String, Object> values = new HashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            values.put((String) keyValues[i], keyValues[i + 1]);
        }
        return values;
    }

    public Mail toMail(String to, MailContent content) {
        return toMail(to, content.subject(), content.text(), content.html());
    }

    /** A mail carrying both parts, the logo inlined when the deployment has one. */
    public Mail toMail(String to, String subject, String text, String html) {
        Mail mail = Mail.withText(to, subject, text);
        sender.applyTo(mail, productName.event().orElse(productName.value()));
        if (html != null && !html.isBlank()) {
            mail.setHtml(html);
            if (branding.logo() != null) {
                mail.addInlineAttachment(
                        "logo." + branding.logoExtension(),
                        branding.logo(),
                        branding.logoContentType(),
                        "<" + LOGO_CID + ">");
            }
        }
        return mail;
    }

    /** The one engine of {@link #sentence}: the sentences need no bean, no branding and no edition. */
    private static final Engine SENTENCES = standaloneEngine();

    /**
     * Renders one sentence of {@code templates/phrases/} — a line of a
     * message that is also shown on a screen, such as the changes of a
     * planning — from its own template, never from a string built in Java.
     */
    public static String sentence(String template, Map<String, Object> values) {
        TemplateInstance instance =
                SENTENCES.getTemplate("phrases/" + template + TEXT_SUFFIX).instance();
        values.forEach(instance::data);
        return instance.render().strip();
    }

    /** The engine the mails are rendered with outside a container, shared by the documents written as HTML. */
    public static Engine standaloneEngine() {
        return Engine.builder()
                .addDefaults()
                .addValueResolver(new ReflectionValueResolver())
                .removeStandaloneLines(true)
                .addResultMapper(new HtmlEscaper(List.of(Variant.TEXT_HTML)))
                .addLocator(MailTemplates::locate)
                .build();
    }

    /** Resolves {@code mail/xxx.txt} directly, and a suffix-less {@code mail/layout} the way Quarkus does. */
    private static Optional<TemplateLocator.TemplateLocation> locate(String id) {
        List<String> candidates = id.contains(".") ? List.of(id) : List.of(id + HTML_SUFFIX, id + TEXT_SUFFIX);
        for (String candidate : candidates) {
            URL url = MailTemplates.class.getClassLoader().getResource("templates/" + candidate);
            if (url != null) {
                String contentType = candidate.endsWith(HTML_SUFFIX) ? Variant.TEXT_HTML : Variant.TEXT_PLAIN;
                return Optional.of(new TemplateLocator.TemplateLocation() {
                    @Override
                    public Reader read() {
                        try {
                            return new InputStreamReader(url.openStream(), StandardCharsets.UTF_8);
                        } catch (IOException e) {
                            throw new UncheckedIOException(e);
                        }
                    }

                    @Override
                    public Optional<Variant> getVariant() {
                        return Optional.of(Variant.forContentType(contentType));
                    }
                });
            }
        }
        return Optional.empty();
    }
}
