package dev.sylvain.planning.api;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.BeanDescription;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationConfig;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.BeanPropertyWriter;
import com.fasterxml.jackson.databind.ser.BeanSerializerModifier;
import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.service.EditionContext;
import dev.sylvain.planning.service.espace.JourJService;
import dev.sylvain.planning.service.espace.StandClosureService;
import dev.sylvain.planning.service.profile.AnimateurProfile;
import dev.sylvain.planning.service.publication.PlanPublicationService;
import dev.sylvain.planning.service.publication.PublicationTraceRepository;
import io.quarkus.arc.Arc;
import io.quarkus.jackson.ObjectMapperCustomizer;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * An animateur's espace token never reaches a lecteur (ADR 0099): whoever holds it opens that animateur's
 * espace, which is a door to write through. Every response serialises the {@link Animateur} with its
 * {@code accessToken} as {@code null} when the caller only reads the edition of the request — the list, the
 * plan, the snapshots, a job's result, and the PDF rendered from what the lecteur sends back, which then
 * carries no espace link. The key stays, so the JSON contract does not move.
 *
 * <p>The animateur's phone number goes the same way, on the fiche, on the roster Aujourd'hui names and on the people a closure freed: it is
 * the administrator's and the organiser's to read, no one else's. So does the e-mail address, on the fiche and
 * on the recipients of a publication, previewed or sent. And the birth date, with the age of the fiche's legal
 * regime: a lecteur reads who is a minor through the derived {@code mineur} of every animateur, written here
 * for every caller — a minor on the event's first day, {@code null} while the edition has no timeslot.</p>
 *
 * <p>At the serialiser rather than in each view: a new route that returns an animateur is covered without
 * anybody remembering. Off a request ({@link EditionContext#callerReadsOnly}) nothing is masked, so a job,
 * a snapshot or a solve exchange keeps the token.</p>
 */
// @Singleton, as Quarkus documents for an ObjectMapperCustomizer: it runs while the mapper is built.
@Singleton
public class LecteurTokenMask implements ObjectMapperCustomizer {

    static final String PROPERTY = "accessToken";

    static final String TELEPHONE = "telephone";

    static final String EMAIL = "email";

    static final String NAISSANCE = "dateNaissance";

    /** The derived key {@link Animateur#getMineur()} declares, and this class fills. */
    static final String MINEUR = "mineur";

    /** What a lecteur reads as {@code null}, per serialised type; an {@link Animateur} subclass counts as one. */
    private static final Map<Class<?>, Set<String>> MASKED = Map.of(
            Animateur.class, Set.of(PROPERTY, TELEPHONE, EMAIL, NAISSANCE),
            AnimateurProfile.LegalRegime.class, Set.of("age"),
            JourJService.AnimateurNomme.class, Set.of(TELEPHONE),
            StandClosureService.FreedPerson.class, Set.of(TELEPHONE),
            PlanPublicationService.DestinatairePublication.class, Set.of(EMAIL),
            PublicationTraceRepository.Destinataire.class, Set.of(EMAIL));

    private final EditionContext editionContext;

    private final Supplier<LocalDate> firstDay;

    @Inject
    public LecteurTokenMask(EditionContext editionContext, Instance<EventFirstDay> firstDay) {
        // Off a request there is no request-scoped reading, and nobody's response: no answer.
        this(
                editionContext,
                () -> Arc.container().requestContext().isActive()
                        ? firstDay.get().value()
                        : null);
    }

    LecteurTokenMask(EditionContext editionContext, Supplier<LocalDate> firstDay) {
        this.editionContext = editionContext;
        this.firstDay = firstDay;
    }

    @Override
    public void customize(ObjectMapper mapper) {
        mapper.registerModule(new SimpleModule("lecteur-token-mask")
                .setSerializerModifier(new BeanSerializerModifier() {
                    @Override
                    public List<BeanPropertyWriter> changeProperties(
                            SerializationConfig config, BeanDescription description, List<BeanPropertyWriter> writers) {
                        Class<?> type = description.getBeanClass();
                        boolean animateur = Animateur.class.isAssignableFrom(type);
                        Set<String> masked = MASKED.get(animateur ? Animateur.class : type);
                        if (masked == null) {
                            return writers;
                        }
                        // In place: Jackson filters this list afterwards (a mix-in's include list), so it stays
                        // mutable.
                        writers.replaceAll(w -> masked.contains(w.getName())
                                ? new Masked(w)
                                : animateur && MINEUR.equals(w.getName()) ? new Minor(w) : w);
                        return writers;
                    }
                }));
    }

    /** {@link Animateur#getMineur()}: a minor on the event's first day, for whoever reads. */
    private final class Minor extends BeanPropertyWriter {

        Minor(BeanPropertyWriter base) {
            super(base);
        }

        @Override
        public void serializeAsField(Object bean, JsonGenerator gen, SerializerProvider prov) throws Exception {
            Animateur animateur = (Animateur) bean;
            LocalDate day = animateur.getDateNaissance() == null ? null : firstDay.get();
            if (day == null) {
                gen.writeNullField(getName());
            } else {
                gen.writeBooleanField(getName(), animateur.isMineurOn(day));
            }
        }
    }

    private final class Masked extends BeanPropertyWriter {

        Masked(BeanPropertyWriter base) {
            super(base);
        }

        @Override
        public void serializeAsField(Object bean, JsonGenerator gen, SerializerProvider prov) throws Exception {
            if (editionContext.callerReadsOnly()) {
                gen.writeNullField(getName());
            } else {
                super.serializeAsField(bean, gen, prov);
            }
        }
    }
}
