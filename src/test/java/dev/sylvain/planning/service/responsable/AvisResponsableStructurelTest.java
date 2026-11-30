package dev.sylvain.planning.service.responsable;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.service.notification.Notification;
import java.io.IOException;
import java.lang.reflect.RecordComponent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The mails of a responsable de stand carry what {@code ResponsableView} shows, and no more. */
class AvisResponsableStructurelTest {

    @Test
    void theMailRecordsHoldOnlyTextDatesAndTheirOwnLists() {
        for (Class<?> type : List.of(
                Notification.ResumeStandDemain.class,
                Notification.PublicationStandChangee.class,
                Notification.AvisStand.class,
                Notification.AvisVacation.class)) {
            for (RecordComponent composant : type.getRecordComponents()) {
                Class<?> c = composant.getType();
                assertThat(c == String.class || c == LocalDate.class || c == List.class)
                        .as(type.getSimpleName() + "." + composant.getName())
                        .isTrue();
            }
        }
    }

    @Test
    void theServiceReadsAnimateursThroughTheResponsableViewOnly() throws IOException {
        String source = Files.readString(
                Path.of("src/main/java/dev/sylvain/planning/service/responsable/AvisResponsableService.java"));
        assertThat(source)
                .doesNotContain(
                        "domain.Animateur;", "getTelephone", "getDateNaissance", "getEmail()", "listAnimateurs");
    }
}
