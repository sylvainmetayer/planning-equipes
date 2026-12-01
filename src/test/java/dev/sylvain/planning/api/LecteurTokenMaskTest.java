package dev.sylvain.planning.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import dev.sylvain.planning.service.EditionContext;
import dev.sylvain.planning.service.publication.PlanPublicationService.DestinatairePublication;
import dev.sylvain.planning.service.publication.PublicationTraceRepository.Destinataire;
import dev.sylvain.planning.service.publication.PublicationTraceRepository.StatutEnvoi;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The recipients of a publication, previewed or sent, name their address to whoever writes and to no
 * lecteur. The canary sweep reads an edition whose preview is empty, so the two types are serialised here.
 */
class LecteurTokenMaskTest {

    private static final String EMAIL = "destinataire@example.org";

    private static ObjectMapper mapper(boolean readsOnly) {
        ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());
        new LecteurTokenMask(new EditionContext(null, null) {
                    @Override
                    public boolean callerReadsOnly() {
                        return readsOnly;
                    }
                })
                .customize(mapper);
        return mapper;
    }

    @Test
    void theRecipientsOfAPublicationKeepTheirAddressFromALecteur() throws Exception {
        List<Object> recipients = List.of(
                new DestinatairePublication(
                        "a1", "A B", EMAIL, true, List.of(), List.of(), 0, 0, 0, false, false, null, null, List.of()),
                new Destinataire(1L, "a1", "A B", EMAIL, StatutEnvoi.ENVOYE, null, List.of(), List.of(), true));
        for (Object recipient : recipients) {
            assertThat(mapper(true).writeValueAsString(recipient))
                    .as(recipient.getClass().getSimpleName())
                    .contains("\"email\":null")
                    .doesNotContain(EMAIL);
            assertThat(mapper(false).writeValueAsString(recipient))
                    .as(recipient.getClass().getSimpleName())
                    .contains(EMAIL);
        }
    }
}
