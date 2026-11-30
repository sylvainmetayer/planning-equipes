package dev.sylvain.planning.service.mail;

import io.quarkus.mailer.Mail;

/**
 * Who a mail says it comes from, and where a reply goes: the instance's
 * settings, laid over the mailer's own {@code quarkus.mailer.from}.
 *
 * <p>The name defaults to « &lt;event&gt; – organisation », so the inbox shows
 * a sender rather than a technical address; the reply address is left unset
 * (the mailer's address answers) until the instance sets one.</p>
 *
 * @param address  the mailer's {@code from}, an address alone or already a
 *                 « Name &lt;address&gt; » the operator wrote
 * @param name     the display name the instance chose, {@code null} for the default
 * @param replyTo  where « Reply » goes, {@code null} for the sender itself
 */
public record MailSender(String address, String name, String replyTo) {

    /** Touches nothing: what a unit test sends with. */
    public static final MailSender NONE = new MailSender(null, null, null);

    void applyTo(Mail mail, String eventOrProduct) {
        String from = from(eventOrProduct);
        if (from != null) {
            mail.setFrom(from);
        }
        if (replyTo != null && !replyTo.isBlank()) {
            mail.setReplyTo(replyTo.trim());
        }
    }

    /** « "Event – organisation" &lt;address&gt; », or the address as the operator wrote it. */
    String from(String eventOrProduct) {
        if (address == null || address.isBlank() || address.contains("<")) {
            return null;
        }
        String shown = name == null || name.isBlank() ? eventOrProduct + " – organisation" : name.trim();
        // Quoted, with what would end the quote or the line removed: the name is typed by an operator.
        return "\"" + shown.replaceAll("[\"\\\\\\r\\n]", "") + "\" <" + address.trim() + ">";
    }
}
