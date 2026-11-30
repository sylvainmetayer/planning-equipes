package dev.sylvain.planning.service;

import dev.sylvain.planning.config.ConfigBranding;
import dev.sylvain.planning.service.edition.EditionRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * The name this deployment answers to, and the single reader of
 * {@code planning.branding.product-name} in the service layer.
 *
 * <p>It exists for the same reason {@link AdminAddress} does: a value read from
 * the configuration in five places is a value that ends up trimmed in four of
 * them and not in the fifth. Every mail subject, the SQL dump header and the
 * calendar producer id go through here, so they cannot drift apart.</p>
 *
 * <p>Never blank: an empty product name would produce subjects starting with a
 * dash, so it falls back to the neutral default rather than to nothing.</p>
 */
@ApplicationScoped
public class ProductName {

    private static final String NEUTRAL = "Planning Équipes";

    private final String value;

    /** The name of the edition being served, {@code null} outside one. */
    private final Supplier<String> event;

    @Inject
    public ProductName(ConfigBranding branding, EditionContext context, EditionRepository editions) {
        this(branding.productName(), () -> {
            try {
                return editions.nameOf(context.editionIdCourant());
            } catch (RuntimeException e) {
                // A mail of the instance (account, backup) is written outside any edition.
                return null;
            }
        });
    }

    /** Direct constructor, for the callers that live outside CDI (the service tests). */
    public ProductName(String value) {
        this(value, () -> null);
    }

    /** Direct constructor naming the event, for the tests of the mails that speak of it. */
    public ProductName(String value, Supplier<String> event) {
        String trimmed = value == null ? "" : value.trim();
        this.value = trimmed.isEmpty() ? NEUTRAL : trimmed;
        this.event = event;
    }

    /** Neutral default, for the callers that have no configuration at hand. */
    public static ProductName neutral() {
        return new ProductName(NEUTRAL);
    }

    public String value() {
        return value;
    }

    /**
     * The event the mail is about: the name of the edition being served, empty
     * outside one (the instance's own mails).
     */
    public Optional<String> event() {
        String name = event.get();
        return name == null || name.isBlank() ? Optional.empty() : Optional.of(name.trim());
    }

    /**
     * A mail subject: what the mail says first — the news, the action — then
     * the event it is about, or this deployment's name outside any edition.
     * The product never opens a subject: on a phone, forty-five of them would
     * read the same truncated start. Built here so every subject of the
     * application ends the same way.
     */
    public String subject(String about) {
        String head = about.isEmpty() ? about : Character.toUpperCase(about.charAt(0)) + about.substring(1);
        return head + " — " + event().orElse(value);
    }
}
