package dev.sylvain.planning.service.publication;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.service.publication.PlanPublicationService.ApercuPublication;
import dev.sylvain.planning.service.publication.PlanPublicationService.DestinatairePublication;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The list of Diffuser leaves as a file without any phone number: the number is read on screen, to call, and stays there. */
class PublicationCsvTelephoneTest {

    @Test
    void theExportedListCarriesNoPhoneNumber() {
        assertThat(Arrays.stream(DestinatairePublication.class.getRecordComponents())
                        .map(RecordComponent::getName))
                .noneMatch(nom -> nom.toLowerCase().contains("tel"));
        DestinatairePublication alice = new DestinatairePublication(
                "A1",
                "Alice Martin",
                "alice@example.org",
                false,
                List.of("x"),
                List.of(),
                1,
                0,
                0,
                false,
                false,
                null,
                null,
                List.of());

        String csv = PlanPublicationService.generateCsv(
                new ApercuPublication(false, false, false, null, 1, 0, List.of(alice), 0, 0, 0, false));

        assertThat(csv.toLowerCase()).doesNotContain("tel").doesNotContain("06 12");
    }
}
