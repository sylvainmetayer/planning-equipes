package dev.sylvain.planning.service.analyse;

import dev.sylvain.planning.service.rh.AutorisationsMineur;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * The compliance report of one edition, read from its <b>published</b> plan —
 * what the animateurs were told, therefore what binds the organisation — and
 * meant to be shown to a labour inspector.
 *
 * <p>It measures nothing of its own: the hours are {@link PlanningHoursService}'s,
 * the ceilings those of {@code ParametresLegaux} that the legal rules read, and
 * the breaches are the matches of the legal rules themselves. A figure here and
 * the same figure on the Heures page are the one number.</p>
 *
 * @param publieLe  when the plan it reads was published
 * @param genereLe  when this report was written
 * @param semaines  the ISO weeks of the plan, sorted, the keys of every {@code heuresParSemaine}
 * @param regles    every legal rule, with its number of breaches (zero is the expected value)
 * @param personnes every animateur holding at least one seat, by name
 * @param mineursSansRepresentant the minors among them whose legal representative is not recorded
 * @param autorisationsManquantes the authorisations still to obtain (L4153-3, D4153-5) for those of them under 16 on
 *     the first day of the edition, one line per authorisation: nothing the plan or the solver knows
 */
public record RapportConformite(
        String editionId,
        @Schema(nullable = true) String editionNom,
        Instant publieLe,
        Instant genereLe,
        Plafonds plafonds,
        Synthese synthese,
        List<String> semaines,
        List<Regle> regles,
        List<Personne> personnes,
        List<MinorWithoutRepresentative> mineursSansRepresentant,
        List<MissingAuthorisation> autorisationsManquantes) {

    /** The same report with the minors whose legal representative is missing — known to the contacts, not to the plan. */
    public RapportConformite withMinorsWithoutRepresentative(List<MinorWithoutRepresentative> manquants) {
        return new RapportConformite(
                editionId,
                editionNom,
                publieLe,
                genereLe,
                plafonds,
                synthese,
                semaines,
                regles,
                personnes,
                manquants,
                autorisationsManquantes);
    }

    /** The same report with the authorisations still to obtain — known to the follow-up, not to the plan. */
    public RapportConformite withMissingAuthorisations(List<MissingAuthorisation> manquantes) {
        return new RapportConformite(
                editionId,
                editionNom,
                publieLe,
                genereLe,
                plafonds,
                synthese,
                semaines,
                regles,
                personnes,
                mineursSansRepresentant,
                manquantes);
    }

    /**
     * One authorisation still to obtain for an animateur under 16 on the first day of the edition: an id and a
     * name, with the state it stands at and the date of that state ({@code null} while nothing was asked).
     */
    @Schema(name = "MissingAuthorisation")
    public record MissingAuthorisation(
            String animateurId,
            String nom,
            AutorisationsMineur.Type type,
            AutorisationsMineur.Etat etat,
            @Schema(nullable = true) java.time.LocalDate date) {

        /** « autorisation de l'inspection du travail : demandée le 12/03/2026 », the way the CSV and the PDF say it. */
        public String label() {
            String quoi = type == AutorisationsMineur.Type.INSPECTION_TRAVAIL
                    ? "autorisation de l'inspection du travail"
                    : "accord écrit du représentant légal";
            String ou = etat == AutorisationsMineur.Etat.DEMANDEE
                    ? "demandée" + (date == null ? "" : " le " + date.format(DATE_FR))
                    : "à demander";
            return quoi + " : " + ou;
        }
    }

    private static final java.time.format.DateTimeFormatter DATE_FR =
            java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy");

    /** A minor of the plan with no legal representative recorded: an id and a name, nothing of the contact itself. */
    @Schema(name = "MinorWithoutRepresentative")
    public record MinorWithoutRepresentative(String animateurId, String nom) {}

    /** A ceiling as a reader writes it: « 44 h », « 10,5 h » — never « 44.0 h ». */
    public static String hoursLabel(double heures) {
        java.text.DecimalFormat format = new java.text.DecimalFormat(
                "0.##", java.text.DecimalFormatSymbols.getInstance(java.util.Locale.FRANCE));
        return format.format(heures) + " h";
    }

    /**
     * The ceilings the report was checked against, in hours, as the edition sets them.
     *
     * @param ecartsAuxDefauts what differs from the legal default, one sentence each; empty when nothing does
     */
    @Schema(name = "PlafondsConformite")
    public record Plafonds(
            double hebdomadaireMajeurHeures,
            double hebdomadaireMineurHeures,
            double vacationHeures,
            double reposQuotidienHeures,
            List<String> ecartsAuxDefauts) {}

    /**
     * @param ecarts                breaches of the legal rules, all together
     * @param semainesEnDepassement weeks over the ceiling that applied, all people together
     * @param heuresTravail         effective work over the whole plan
     * @param heuresDimanche        opening span on Sundays
     * @param heuresFerie           opening span on public holidays
     * @param heuresNuit            opening span after 22:00
     */
    @Schema(name = "SyntheseConformite")
    public record Synthese(
            int personnes,
            int mineurs,
            int ecarts,
            int semainesEnDepassement,
            double heuresTravail,
            double heuresDimanche,
            double heuresFerie,
            double heuresNuit) {}

    /** One legal rule: its name (the catalogue's), how it reads, and how many times the plan breaks it. */
    @Schema(name = "RegleConformite")
    public record Regle(String nom, String libelle, boolean mineurs, int ecarts) {}

    /**
     * One animateur.
     *
     * @param mineur                  a minor on at least one day they hold a seat — the weekly ceiling then is the minors'
     * @param heuresParSemaine        effective work per ISO week of {@code semaines}
     * @param plafondHebdomadaire     the ceiling that applies to them, in hours
     * @param semainesEnDepassement   the weeks over it
     * @param reposQuotidienMinHeures the shortest rest observed between two worked days, {@code null} under two days
     * @param ecartsDetail            one line per breach of a legal rule naming them
     */
    @Schema(name = "PersonneConformite")
    public record Personne(
            String animateurId,
            String nom,
            boolean mineur,
            Map<String, Double> heuresParSemaine,
            double heuresTotal,
            double plafondHebdomadaire,
            List<String> semainesEnDepassement,
            double heuresDimanche,
            double heuresFerie,
            double heuresNuit,
            @Schema(nullable = true) Double reposQuotidienMinHeures,
            List<Breach> ecartsDetail) {}

    /** One breach of a legal rule, as a sentence. */
    @Schema(name = "BreachConformite")
    public record Breach(String regle, String libelle, String texte) {}
}
