package dev.sylvain.planning.api;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.deser.DeserializationProblemHandler;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.referentiel.TypologieItem;
import io.quarkus.jackson.ObjectMapperCustomizer;
import jakarta.inject.Singleton;
import java.util.Map;

/**
 * The body keys 5.0 retired and refuses by name, where every other unknown key
 * is ignored: a client still sending one believes it asks for something the
 * application no longer does — leaving somebody out of a publication, making a
 * game category polyvalent — and a silent {@code 200} would let it believe so.
 * A stand's per-mode schedule keys are refused the same way by
 * {@code StandService}, which needs the whole fiche to say it.
 */
// @Singleton, as Quarkus documents for an ObjectMapperCustomizer: it runs while the mapper is built.
@Singleton
public class RetiredJsonKeys implements ObjectMapperCustomizer {

    /** For each type read from a body, its retired keys and what replaces each. */
    private static final Map<Class<?>, Map<String, String>> RETIRED = Map.of(
            PublicationResource.DemandePublication.class,
            Map.of(
                    "exclusions",
                    "une publication prévient toutes les personnes concernées, ou les seules personnes de \"cibles\""),
            TypologieItem.class,
            Map.of("ninja", "la clé s'appelle \"polyvalent\""));

    @Override
    public void customize(ObjectMapper mapper) {
        mapper.addHandler(new DeserializationProblemHandler() {
            @Override
            public boolean handleUnknownProperty(
                    DeserializationContext context,
                    JsonParser parser,
                    JsonDeserializer<?> deserializer,
                    Object beanOrClass,
                    String propertyName) {
                refuse(beanOrClass instanceof Class<?> type ? type : beanOrClass.getClass(), propertyName);
                return false;
            }
        });
    }

    /** Throws when {@code key} is a retired key of {@code type}; any other unknown key stays ignored. */
    static void refuse(Class<?> type, String key) {
        String replacement = RETIRED.getOrDefault(type, Map.of()).get(key);
        if (replacement != null) {
            throw new BusinessError.Invalid("La clé \"" + key + "\" a été retirée en 5.0 : " + replacement);
        }
    }
}
