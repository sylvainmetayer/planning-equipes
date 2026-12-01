package dev.sylvain.planning.service.scenario;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.ProfilOuverture;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.scenario.ScenarioBinder;
import dev.sylvain.planning.scenario.dto.ScenarioDto;
import dev.sylvain.planning.service.referentiel.HoraireStandResolver;
import dev.sylvain.planning.service.scenario.ScenarioYamlReader.ReferenceScenario;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * What every stand opens on every timeslot of every shipped scenario — the open
 * segments and their headcount, as {@link ProfilOuverture} computes them — must
 * not move when that computation is made faster.
 *
 * <p>{@code profils-ouverture-livres.txt} holds one line per shipped file: the
 * SHA-256 of the segments of every stand on every timeslot. It was written by
 * running this class with {@code -Dprofils.ouverture.generer=...} on the code
 * that refiltered every plage of the event for each question, before the plages
 * were picked once per timeslot; a line that moves means a stand opens, on some
 * timeslot, otherwise than it did. Regenerate it only for a change meant to move
 * the opening hours, and say so.</p>
 */
class ShippedOpeningProfilesDigestTest {

    private static final Path EMPREINTES = Path.of("src/test/resources/profils-ouverture-livres.txt");

    @Test
    void everyShippedScenarioOpensItsStandsOnTheSameSegments() throws IOException {
        List<String> lines = new ArrayList<>();
        for (Path scenario : ScenariosLivres.all()) {
            lines.add(line(scenario));
        }
        String generate = System.getProperty("profils.ouverture.generer");
        if (generate != null) {
            List<String> file = new ArrayList<>(List.of(
                    "# Digest des segments ouverts de chaque stand sur chaque créneau de chaque scénario livré.",
                    "# Généré par ShippedOpeningProfilesDigestTest (-Dprofils.ouverture.generer=...).",
                    "# nom sha256 stands créneaux segments"));
            file.addAll(lines);
            Files.write(Path.of(generate), file, StandardCharsets.UTF_8);
            return;
        }
        List<String> expected = Files.readAllLines(EMPREINTES, StandardCharsets.UTF_8).stream()
                .filter(l -> !l.isBlank() && !l.startsWith("#"))
                .toList();
        assertThat(lines).containsExactlyElementsOf(expected);
    }

    /** {@code name sha256 stands timeslots segments}. */
    private static String line(Path scenario) throws IOException {
        List<Stand> stands;
        List<Creneau> creneaux;
        try {
            ScenarioDto dto = ScenarioBinder.bind(Files.readString(scenario));
            ReferenceScenario reference = ScenarioDomainMapper.reference(dto);
            stands = new ArrayList<>(reference.standsById().values());
            creneaux = new ArrayList<>(reference.creneauxParId().values());
        } catch (RuntimeException e) {
            return ScenariosLivres.nom(scenario) + " ERREUR";
        }
        HoraireStandResolver.apply(stands, creneaux);
        stands.sort(Comparator.comparing(Stand::getId));
        creneaux.sort(Comparator.comparing(Creneau::getId));
        StringBuilder text = new StringBuilder();
        int segments = 0;
        for (Stand stand : stands) {
            for (Creneau creneau : creneaux) {
                var open = ProfilOuverture.of(creneau, stand).segments();
                segments += open.size();
                text.append(stand.getId())
                        .append('|')
                        .append(creneau.getId())
                        .append('|')
                        .append(open)
                        .append('\n');
            }
        }
        return ScenariosLivres.nom(scenario) + " " + ShippedSchedulesDigestTest.sha256(text.toString()) + " "
                + stands.size() + " " + creneaux.size() + " " + segments;
    }
}
