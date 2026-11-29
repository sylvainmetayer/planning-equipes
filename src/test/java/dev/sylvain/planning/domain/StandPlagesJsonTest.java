package dev.sylvain.planning.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.Test;

/** The wire form of a stand's schedule: {@code plages} and nothing else, the per-mode lists of 3.x gone in 5.0. */
class StandPlagesJsonTest {

    private static final ObjectMapper JSON = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    private static final String OPENING =
            "{\"mode\":\"OUVERTURE\",\"date\":\"2026-07-10\",\"heureDebut\":\"10:00:00\",\"heureFin\":\"12:00:00\"}";

    @Test
    void theScheduleIsPublishedAsPlagesAlone() throws Exception {
        Stand stand = JSON.readValue("{\"plages\":[" + OPENING + "]}", Stand.class);

        String json = JSON.writeValueAsString(stand);

        assertThat(json)
                .contains("\"plages\":[")
                .doesNotContain("\"ouvertures\"")
                .doesNotContain("\"indisponibilites\"")
                .doesNotContain("retiredKeysSent");
        assertThat(stand.getPlages()).extracting(PlageStand::isDepliee).containsExactly(false);
        assertThat(stand.getRetiredKeysSent()).isEmpty();
        // The per-mode views stay, in Java only.
        assertThat(stand.getOuvertures()).hasSize(1);
        assertThat(stand.getIndisponibilites()).isEmpty();
    }

    /** A retired key changes nothing of the stand and is remembered, for the service to refuse it by name. */
    @Test
    void aRetiredListIsNotReadAndIsRemembered() throws Exception {
        Stand stand = JSON.readValue(
                "{\"ouvertures\":[" + OPENING + "],\"plages\":[],\"indisponibilites\":[" + OPENING + "]}", Stand.class);

        assertThat(stand.getPlages()).isEmpty();
        assertThat(stand.getRetiredKeysSent()).containsExactly("indisponibilites", "ouvertures");
    }
}
