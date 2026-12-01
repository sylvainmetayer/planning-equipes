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

    private static final java.time.LocalDate FIRST_DAY = java.time.LocalDate.of(2031, 7, 10);

    private static ObjectMapper mapper(boolean readsOnly) {
        return mapper(readsOnly, FIRST_DAY);
    }

    private static ObjectMapper mapper(boolean readsOnly, java.time.LocalDate firstDay) {
        ObjectMapper mapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        new LecteurTokenMask(
                        new EditionContext(null, null) {
                            @Override
                            public boolean callerReadsOnly() {
                                return readsOnly;
                            }
                        },
                        () -> firstDay)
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

    /** Seventeen on the first day: a lecteur reads that, and neither the date nor the age it comes from. */
    @Test
    void aLecteurReadsWhoIsAMinorWithoutTheBirthDateNorTheAge() throws Exception {
        var animateur =
                new dev.sylvain.planning.domain.Animateur("a1", "Jeune", "Lecteur", FIRST_DAY.minusYears(17), false);

        var lecteur = mapper(true).readTree(mapper(true).writeValueAsString(animateur));
        assertThat(lecteur.get("dateNaissance").isNull()).isTrue();
        assertThat(lecteur.get("mineur").asBoolean()).isTrue();

        var organisateur = mapper(false).readTree(mapper(false).writeValueAsString(animateur));
        assertThat(organisateur.get("dateNaissance").asText()).isEqualTo("2014-07-10");
        assertThat(organisateur.get("mineur").asBoolean()).isTrue();

        animateur.setDateNaissance(FIRST_DAY.minusYears(18));
        assertThat(mapper(true).writeValueAsString(animateur)).contains("\"mineur\":false");
        // An edition with no timeslot has no bounds: no answer rather than a guess.
        assertThat(mapper(true, null).writeValueAsString(animateur)).contains("\"mineur\":null");

        var regime = new dev.sylvain.planning.service.profile.AnimateurProfile.LegalRegime(FIRST_DAY, 17, "MINEUR");
        assertThat(mapper(true).writeValueAsString(regime))
                .contains("\"age\":null")
                .contains("MINEUR");
        assertThat(mapper(false).writeValueAsString(regime)).contains("\"age\":17");
    }
}
