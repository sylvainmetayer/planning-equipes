package dev.sylvain.planning.service.export;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.Emplacement;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.service.analyse.PauseAnalyzer;
import dev.sylvain.planning.service.edition.EtiquetteEdition;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The display alarm written on each shift of the calendar (RFC 5545 §3.6.6). */
class PlanningIcsAlarmeTest {

    private static PlanningEvenement planning(String standNom, String lieu) {
        Creneau creneau = new Creneau();
        creneau.setId(1L);
        creneau.setJour(1);
        creneau.setDate(LocalDate.of(2026, 2, 8));
        creneau.setHeureDebut(LocalTime.of(9, 0));
        creneau.setHeureFin(LocalTime.of(13, 0));
        Stand stand = new Stand();
        stand.setId("S");
        stand.setNom(standNom);
        if (lieu != null) {
            Emplacement emplacement = new Emplacement();
            emplacement.setNom(lieu);
            stand.setEmplacement(emplacement);
        }
        Animateur animateur = new Animateur();
        animateur.setId("A1");
        animateur.setPrenom("Alice");
        animateur.setNom("Secrete");
        PosteAffectation poste = new PosteAffectation();
        poste.setId("42");
        poste.setCreneau(creneau);
        poste.setStand(stand);
        poste.setAnimateur(animateur);
        PlanningEvenement planning = new PlanningEvenement();
        planning.setPostes(List.of(poste));
        planning.setAnimateurs(List.of(animateur));
        return planning;
    }

    private static String ics(PlanningEvenement planning, int minutes) {
        return new PlanningIcs()
                .exportAnimateurIcs(
                        planning,
                        "A1",
                        List.<PauseAnalyzer.PauseAnimateurView>of(),
                        EtiquetteEdition.INCONNUE,
                        minutes);
    }

    /** A form check, no parser: every VALARM is inside a VEVENT and holds ACTION, TRIGGER and DESCRIPTION once. */
    @Test
    void everyShiftCarriesOneWellFormedAlarm() {
        String ics = ics(planning("Stand A", "Hall"), 30);

        assertThat(ics)
                .contains("BEGIN:VEVENT\r\n")
                .contains("BEGIN:VALARM\r\nACTION:DISPLAY\r\nTRIGGER:-PT30M\r\n"
                        + "DESCRIPTION:Stand Stand A à 09:00 (Hall)\r\nEND:VALARM\r\nEND:VEVENT\r\n");
        assertThat(ics.split("BEGIN:VALARM", -1)).hasSize(2);
        assertThat(ics.indexOf("BEGIN:VEVENT")).isLessThan(ics.indexOf("BEGIN:VALARM"));
        assertThat(ics.indexOf("END:VALARM")).isLessThan(ics.indexOf("END:VEVENT"));
    }

    @Test
    void noAlarmWhenDisabled() {
        assertThat(ics(planning("Stand A", null), 0)).doesNotContain("VALARM");
    }

    @Test
    void theAlarmNamesNobodyAndOmitsAMissingPlace() {
        String ics = ics(planning("Stand A", null), 15);

        String alarme = ics.substring(ics.indexOf("BEGIN:VALARM"), ics.indexOf("END:VALARM"));
        assertThat(alarme)
                .contains("TRIGGER:-PT15M")
                .contains("DESCRIPTION:Stand Stand A à 09:00\r\n")
                .doesNotContain("Alice")
                .doesNotContain("Secrete");
    }

    @Test
    void restDaysCarryNoAlarm() {
        PlanningEvenement planning = planning("Stand A", null);
        // A second day of the event on which A1 holds no seat is a rest day.
        Creneau autreJour = new Creneau();
        autreJour.setId(2L);
        autreJour.setJour(2);
        autreJour.setDate(LocalDate.of(2026, 2, 9));
        autreJour.setHeureDebut(LocalTime.of(9, 0));
        autreJour.setHeureFin(LocalTime.of(13, 0));
        Animateur autre = new Animateur();
        autre.setId("A2");
        PosteAffectation poste = new PosteAffectation();
        poste.setId("43");
        poste.setCreneau(autreJour);
        poste.setStand(planning.getPostes().get(0).getStand());
        poste.setAnimateur(autre);
        List<PosteAffectation> postes = new ArrayList<>(planning.getPostes());
        postes.add(poste);
        planning.setPostes(postes);
        planning.setAnimateurs(List.of(planning.getAnimateurs().get(0), autre));

        String ics = ics(planning, 30);

        assertThat(ics).contains("SUMMARY:Repos");
        assertThat(ics.split("BEGIN:VEVENT", -1)).hasSize(3);
        assertThat(ics.split("BEGIN:VALARM", -1)).hasSize(2);
    }

    /** RFC 5545 §3.1: no line over 75 octets, a fold is CRLF and one space, and unfolding gives the text back. */
    @Test
    void longLinesAreFoldedAt75OctetsWithoutCuttingACharacter() {
        String nom = "Grand tournoi de jeux de société à l'ancienne, édition spéciale été";
        String ics = ics(planning(nom, "Salle des fêtes — rez-de-chaussée"), 30);

        for (String line : ics.split("\r\n")) {
            assertThat(line.getBytes(StandardCharsets.UTF_8).length).isLessThanOrEqualTo(75);
        }
        assertThat(ics).contains("\r\n ");
        assertThat(ics.replace("\r\n ", ""))
                .contains("DESCRIPTION:Stand " + nom.replace(",", "\\,") + " à 09:00 (Salle des fêtes");
    }

    @Test
    void aShiftOnAStandClosedInTheDaySaysSo() {
        PlanningEvenement planning = planning("Stand A", null);
        Stand referentiel = new Stand();
        referentiel.setId("S");
        referentiel.setPlages(List.of(dev.sylvain.planning.domain.PlageStand.fermeture(
                1L, LocalDate.of(2026, 2, 8), LocalTime.of(11, 30), null, "Orage")));

        String ics = new PlanningIcs()
                .exportAnimateurIcs(
                        planning,
                        "A1",
                        List.<PauseAnalyzer.PauseAnimateurView>of(),
                        EtiquetteEdition.INCONNUE,
                        0,
                        java.util.Map.of("S", referentiel));

        assertThat(ics).contains("Stand fermé depuis 11 h 30 — Orage");
        assertThat(ics(planning, 0)).doesNotContain("fermé depuis");
    }

    @Test
    void aSeatEntirelyLostToAClosureIsSaidOnItsDay() {
        PlanningEvenement planning = planning("Stand A", null);
        Stand closed = new Stand();
        closed.setId("S-FERME");
        closed.setNom("Stand B");
        closed.setPlages(List.of(dev.sylvain.planning.domain.PlageStand.fermeture(
                1L, LocalDate.of(2026, 2, 9), LocalTime.of(15, 0), null, "Orage")));

        String ics = new PlanningIcs()
                .exportAnimateurIcs(
                        planning,
                        "A1",
                        List.<PauseAnalyzer.PauseAnimateurView>of(),
                        EtiquetteEdition.INCONNUE,
                        0,
                        java.util.Map.of("S-FERME", closed),
                        List.of(new dev.sylvain.planning.service.espace.StandClosureService.LostSeat(
                                LocalDate.of(2026, 2, 9), "S-FERME", LocalTime.of(14, 0), LocalTime.of(18, 0))));

        assertThat(ics.replace("\r\n ", ""))
                .contains("DTSTART;VALUE=DATE:20260209")
                .contains("SUMMARY:Stand B fermé")
                .contains("Stand B fermé depuis 15 h 00 — Orage : votre poste de 14 h 00 à 18 h 00 n'a plus lieu");
    }
}
