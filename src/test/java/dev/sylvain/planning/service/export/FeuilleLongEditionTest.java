package dev.sylvain.planning.service.export;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.domain.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.junit.jupiter.api.Test;

class FeuilleLongEditionTest {
    /** A 16-day edition starting on a Sunday (four calendar rows) stays on one sheet, recto and verso, whatever the shifts a day. */
    @Test
    void aSixteenDayEditionStaysOnTwoSides() throws Exception {
        for (int parJour : new int[] {2, 3, 4}) {
            LocalDate debut = LocalDate.of(2026, 8, 9); // a Sunday: 16 days over four calendar rows
            Emplacement[] lieux = {
                new Emplacement("E1", "Place du 11 Novembre – Village des Enfants", 46.65, -0.25),
                new Emplacement("E2", "Place du Drapeau – Village des Jeux", 46.651, -0.251),
                new Emplacement("E3", "Parc de la Meilleraye", null, null),
                new Emplacement("E4", "Salle des fêtes – Espace jeux de société experts", null, null)
            };
            String[] typos = {"ENFANCE", "ACCUEIL", "ANIMATION", "HOMME_JEU", "VIDEO", "LOGISTIQUE"};
            List<Stand> stands = new ArrayList<>();
            for (int s = 0; s < 12; s++) {
                Stand st = new Stand(
                        "S" + s,
                        "Stand très long numéro " + s + " – jeux",
                        Set.of(typos[s % typos.length]),
                        1,
                        8,
                        false);
                st.setEmplacement(lieux[s % lieux.length]);
                stands.add(st);
            }
            Animateur moi =
                    new Animateur("A-1", "Maximilienne", "De La Tour-Dauvergne", LocalDate.of(1998, 3, 4), false);
            List<Animateur> autres = new ArrayList<>();
            for (int i = 2; i <= 200; i++)
                autres.add(
                        new Animateur("A-" + i, "Prénomlong" + i, "Nomdefamille" + i, LocalDate.of(1999, 1, 1), false));
            List<PosteAffectation> miens = new ArrayList<>();
            Map<String, List<String>> equipes = new HashMap<>();
            long id = 1;
            int k = 0;
            int[][] heures = {{8, 10}, {10, 13}, {14, 17}, {17, 22}};
            for (int j = 0; j < 16; j++) {
                for (int v = 0; v < parJour; v++) {
                    int[] h = parJour == 2 ? (v == 0 ? new int[] {9, 13} : new int[] {14, 20}) : heures[v];
                    Creneau c =
                            new Creneau(id++, j + 1, debut.plusDays(j), LocalTime.of(h[0], 0), LocalTime.of(h[1], 0));
                    PosteAffectation p = new PosteAffectation("p" + id, stands.get((j * 3 + v) % stands.size()), c);
                    p.setAnimateur(moi);
                    miens.add(p);
                    List<String> eq = new ArrayList<>();
                    for (int t = 0; t < 5; t++)
                        eq.add(autres.get(k++ % autres.size()).getPrenom() + " "
                                + autres.get((k * 7) % autres.size()).getNom().charAt(0) + ".");
                    equipes.put(p.getId(), eq);
                }
            }
            Map<LocalDate, String> consignes = new LinkedHashMap<>();
            for (int j : new int[] {3, 4, 5, 10})
                consignes.put(debut.plusDays(j), "Horaires modifiés — arrêté préfectoral · canicule");
            byte[] pdf = new AnimateurFeuillePdf(new PdfTheme(), () -> Map.of())
                    .render(
                            new DocumentAnimateur.Contenu(
                                    moi.getPrenom() + " " + moi.getNom(),
                                    miens,
                                    equipes,
                                    List.of(),
                                    List.of(),
                                    List.of(),
                                    consignes,
                                    null),
                            "http://localhost:8080/animateur/jeton-de-demo",
                            new ExportProvenance.Provenance(null, Instant.now(), ExportProvenance.Nature.values()[0]));
            Files.createDirectories(Path.of("target/apercu"));
            Files.write(Path.of("target/apercu/feuille-16j-" + parJour + ".pdf"), pdf);
            try (PDDocument document = Loader.loadPDF(pdf)) {
                assertThat(document.getNumberOfPages())
                        .as(parJour + " shifts a day")
                        .isEqualTo(2);
            }
        }
    }
}
