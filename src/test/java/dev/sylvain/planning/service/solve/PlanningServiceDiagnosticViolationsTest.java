package dev.sylvain.planning.service.solve;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.ContrainteAdHoc;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.NiveauCompetence;
import dev.sylvain.planning.domain.ParametresQualite;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.domain.TypeContrainteAdHoc;
import dev.sylvain.planning.service.EmptyReferenceData;
import dev.sylvain.planning.service.analyse.FeasibilityAnalyzer;
import dev.sylvain.planning.service.analyse.PlanningDiagnosticService;
import dev.sylvain.planning.service.analyse.PlanningDiagnosticService.ConstraintDiagnostic;
import dev.sylvain.planning.solver.ConstraintFloorRules;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.api.Test;

/**
 * {@code diagnose()} must turn a hard-constraint match into a
 * human-readable line (so the Contraintes page can show "who/what/when" to a
 * non-technical user), but must not bother doing that for medium/soft
 * constraints, whose match counts can run into the thousands.
 *
 * <p>It must also say <em>which hand-entered exception</em> a violated ad hoc
 * rule is about (issue #84): "incompatibiliteAdHoc: 12" is where a reader stops,
 * and the exceptions are the only thing anyone can act on.</p>
 *
 * <p>And it must read a rule that penalises everything for lack of data as a
 * <em>floor</em> (issue #495): on a real edition two such rules made 68 % of
 * the medium score, and nothing said those points would never move.</p>
 */
class PlanningServiceDiagnosticViolationsTest {

    @Test
    void aViolatedAdHocRuleNamesTheExceptionItIsAbout() {
        PlanningService planningService = planningService();

        Stand stand = new Stand("STAND-1", "Stand tir à l'arc", Set.of(), 1, 1, false);
        Creneau creneau = new Creneau(1L, 1, LocalDate.of(2026, 7, 16), LocalTime.of(12, 30), LocalTime.of(15, 30));
        Animateur animateur = new Animateur("A1", "Alice", "Martin", LocalDate.of(1990, 1, 1), false);
        // Both sit on the same timeslot, so the incompatibility of A1 and A2
        // matches: incompatibiliteAdHoc, on C1.
        Animateur occupant = new Animateur("A2", "Bob", "Durand", LocalDate.of(1990, 1, 1), false);
        PosteAffectation poste = new PosteAffectation("P1", stand, creneau);
        poste.setAnimateur(occupant);
        PosteAffectation posteAlice = new PosteAffectation("P2", stand, creneau);
        posteAlice.setAnimateur(animateur);
        ContrainteAdHoc forcee = new ContrainteAdHoc("C1", TypeContrainteAdHoc.INCOMPATIBILITE);
        forcee.setAnimateursConcernes(List.of(animateur, occupant));
        forcee.setCreneau(creneau);
        forcee.setRaison("Promesse faite en juin");

        PlanningDiagnosticService.PlanningDiagnostic diagnostic = planningService.diagnose(new PlanningEvenement(
                creneau.getDate(), List.of(animateur, occupant), List.of(poste, posteAlice), List.of(forcee)));

        assertThat(diagnostic.contraintesAdHocEnCause()).singleElement().satisfies(contribution -> {
            assertThat(contribution.contrainteId()).isEqualTo("C1");
            assertThat(contribution.type()).isEqualTo("INCOMPATIBILITE");
            assertThat(contribution.raison()).isEqualTo("Promesse faite en juin");
            assertThat(contribution.violations()).isEqualTo(1);
            assertThat(contribution.contraintes()).containsExactly("incompatibiliteAdHoc");
        });

        // The per-match line names it too: the id is what the ad hoc screen shows.
        assertThat(diagnostic.contraintes())
                .filteredOn(c -> c.name().equals("incompatibiliteAdHoc"))
                .singleElement()
                .satisfies(c -> assertThat(c.violations())
                        .singleElement()
                        .asString()
                        .startsWith("INCOMPATIBILITE C1 (Promesse faite en juin)"));
    }

    @Test
    void aPlanHonouringItsExceptionsBlamesNone() {
        PlanningService planningService = planningService();

        Stand stand = new Stand("STAND-1", "Stand tir à l'arc", Set.of(), 1, 1, false);
        Creneau creneau = new Creneau(1L, 1, LocalDate.of(2026, 7, 16), LocalTime.of(12, 30), LocalTime.of(15, 30));
        Animateur animateur = new Animateur("A1", "Alice", "Martin", LocalDate.of(1990, 1, 1), false);
        Animateur autre = new Animateur("A2", "Bob", "Durand", LocalDate.of(1990, 1, 1), false);
        PosteAffectation poste = new PosteAffectation("P1", stand, creneau);
        poste.setAnimateur(animateur);
        ContrainteAdHoc forcee = new ContrainteAdHoc("C1", TypeContrainteAdHoc.INCOMPATIBILITE);
        forcee.setAnimateursConcernes(List.of(animateur, autre));
        forcee.setCreneau(creneau);

        PlanningDiagnosticService.PlanningDiagnostic diagnostic = planningService.diagnose(
                new PlanningEvenement(creneau.getDate(), List.of(animateur, autre), List.of(poste), List.of(forcee)));

        assertThat(diagnostic.contraintesAdHocEnCause()).isEmpty();
    }

    @Test
    void posteNonPourvuProduitUneLigneLisibleDeViolation() {
        PlanningService planningService = planningService();

        Stand stand = new Stand("STAND-1", "Stand tir à l'arc", Set.of(), 1, 1, false);
        Creneau creneau = new Creneau(1L, 1, LocalDate.of(2026, 7, 16), LocalTime.of(12, 30), LocalTime.of(15, 30));
        PosteAffectation posteNonPourvu = new PosteAffectation("P1", stand, creneau);

        PlanningEvenement evenement = new PlanningEvenement(creneau.getDate(), List.of(), List.of(posteNonPourvu));

        PlanningDiagnosticService.PlanningDiagnostic diagnostic = planningService.diagnose(evenement);

        ConstraintDiagnostic posteDoitEtrePourvu = diagnostic.contraintes().stream()
                .filter(c -> c.name().equals("posteDoitEtrePourvu"))
                .findFirst()
                .orElseThrow();
        assertThat(posteDoitEtrePourvu.matchCount()).isEqualTo(1);
        assertThat(posteDoitEtrePourvu.violations())
                .containsExactly("Stand tir à l'arc, jeudi 16 juillet, 12:30-15:30");
        // The same line with the ids it names, so a screen can open the stand
        // or the timeslot instead of making the reader retype a name.
        assertThat(posteDoitEtrePourvu.references()).hasSize(1);
        assertThat(posteDoitEtrePourvu.references().getFirst().texte())
                .isEqualTo("Stand tir à l'arc, jeudi 16 juillet, 12:30-15:30");
        assertThat(posteDoitEtrePourvu.references().getFirst().standId()).isEqualTo("STAND-1");
        assertThat(posteDoitEtrePourvu.references().getFirst().creneauId()).isEqualTo(1L);
        assertThat(posteDoitEtrePourvu.references().getFirst().animateurId()).isNull();

        // A soft/medium constraint, if it matches at all here, must not carry a
        // per-match dump — that's reserved for hard constraints (see
        // ConstraintCatalog.NOMS_DURS).
        assertThat(diagnostic.contraintes())
                .filteredOn(c -> !c.name().equals("posteDoitEtrePourvu"))
                .allSatisfy(c -> assertThat(c.violations()).isEmpty());
    }

    // --- Floors (issue #495) --------------------------------------------------

    /**
     * Twelve stands on one timeslot, two seats each: twelve stand × timeslot
     * groups and twenty-four filled seats, each animateur holding exactly one.
     * Above {@code FLOOR_MIN_SAMPLE} on both grains, which a two-seat plan is
     * not — a ratio over one or two items is silence, not a floor.
     */
    private static PlanningEvenement filledSeats(int stands, NiveauCompetence first, NiveauCompetence second) {
        Creneau creneau = new Creneau(1L, 1, LocalDate.of(2026, 7, 16), LocalTime.of(9, 0), LocalTime.of(12, 0));
        List<Animateur> animateurs = new java.util.ArrayList<>();
        List<PosteAffectation> postes = new java.util.ArrayList<>();
        for (int index = 0; index < stands; index++) {
            Stand stand = new Stand("STAND-" + index, "Stand " + index, Set.of("STRAT"), 2, 2, false);
            Animateur un = animateur("A" + (2 * index), first);
            Animateur deux = animateur("A" + (2 * index + 1), second);
            animateurs.add(un);
            animateurs.add(deux);
            PosteAffectation p1 = new PosteAffectation("P" + (2 * index), stand, creneau);
            p1.setAnimateur(un);
            PosteAffectation p2 = new PosteAffectation("P" + (2 * index + 1), stand, creneau);
            p2.setAnimateur(deux);
            postes.add(p1);
            postes.add(p2);
        }
        return new PlanningEvenement(creneau.getDate(), animateurs, postes);
    }

    private static Animateur animateur(String id, NiveauCompetence niveau) {
        Animateur animateur = new Animateur(id, "Prénom " + id, "Nom", LocalDate.of(1990, 1, 1), false);
        animateur.setCompetences(Map.of("STRAT", niveau));
        return animateur;
    }

    private static ConstraintDiagnostic constraint(
            PlanningDiagnosticService.PlanningDiagnostic diagnostic, String name) {
        return diagnostic.contraintes().stream()
                .filter(c -> c.name().equals(name))
                .findFirst()
                .orElseThrow();
    }

    @Test
    void aRuleMatchingEverySeatForLackOfDataIsReportedAsAFloorNamingThatData() {
        // A referent and a beginner: appreciation, referent and level mixing are
        // all satisfied. Nobody declared a wish, so souhaitsIncompatibles
        // matches both seats — a floor no solve will ever move.
        PlanningEvenement plan = filledSeats(12, NiveauCompetence.REFERENT, NiveauCompetence.DEBUTANT);

        PlanningDiagnosticService.PlanningDiagnostic diagnostic =
                planningService().diagnose(plan);

        ConstraintDiagnostic souhaits = constraint(diagnostic, "souhaitsIncompatibles");
        assertThat(souhaits.matchCount()).isEqualTo(24);
        assertThat(souhaits.postesEvalues()).isEqualTo(24);
        assertThat(souhaits.plancher()).isNotNull().satisfies(plancher -> {
            assertThat(plancher.ratio()).isEqualTo(1.0);
            assertThat(plancher.motif()).isEqualTo("SOUHAITS");
            assertThat(plancher.libelle()).contains("souhait");
            assertThat(plancher.lien()).isEqualTo(ConstraintFloorRules.ROUTE_ANIMATEURS);
        });
        // Only that rule is a floor here — and the score net of it is what the solve can move.
        assertThat(diagnostic.contraintes())
                .filteredOn(c -> !c.name().equals("souhaitsIncompatibles"))
                .allSatisfy(c -> assertThat(c.plancher()).as(c.name()).isNull());
        assertThat(diagnostic.plancherMedium()).isNegative();
        assertThat(diagnostic.plancherSoft()).isZero();
        assertThat(diagnostic.scoreHorsPlancher()).isEqualTo("0hard/0medium/0soft");
        assertThat(diagnostic.score()).isNotEqualTo(diagnostic.scoreHorsPlancher());
    }

    @Test
    void aRuleWhoseDataIsEnteredIsNotAFloor() {
        PlanningEvenement plan = filledSeats(12, NiveauCompetence.REFERENT, NiveauCompetence.DEBUTANT);
        // Half the roster declared the wish their seat honours: 50 %, well under
        // the threshold, and the rule is measuring the plan rather than a hole.
        for (int index = 0; index < plan.getAnimateurs().size(); index += 2) {
            plan.getAnimateurs().get(index).setSouhaits(Set.of("STRAT"));
        }

        PlanningDiagnosticService.PlanningDiagnostic diagnostic =
                planningService().diagnose(plan);

        ConstraintDiagnostic souhaits = constraint(diagnostic, "souhaitsIncompatibles");
        assertThat(souhaits.matchCount()).isEqualTo(12);
        assertThat(souhaits.postesEvalues()).isEqualTo(24);
        assertThat(souhaits.plancher()).isNull();
        assertThat(diagnostic.plancherMedium()).isZero();
        assertThat(diagnostic.scoreHorsPlancher()).isEqualTo(diagnostic.score());
    }

    /** A hard rule is respected or the plan is invalid: it is never read as a floor. */
    @Test
    void aHardRuleCarriesNoFloorReading() {
        PlanningEvenement plan = filledSeats(12, NiveauCompetence.REFERENT, NiveauCompetence.DEBUTANT);

        PlanningDiagnosticService.PlanningDiagnostic diagnostic =
                planningService().diagnose(plan);

        ConstraintDiagnostic pourvu = constraint(diagnostic, "posteDoitEtrePourvu");
        assertThat(pourvu.postesEvalues()).isNull();
        assertThat(pourvu.plancher()).isNull();
        // And a rule whose single match is an aggregate has no per-item reading either.
        assertThat(constraint(diagnostic, "equilibrerCharge").postesEvalues()).isNull();
    }

    /**
     * A ratio over one item is not a measurement — unless the referential
     * itself explains it. On a plan of one staffed group, « nobody declared a
     * wish » is still a fact and is still reported; « no missing data
     * identified » is an inference from the ratio alone, and that one stays
     * unsaid until there is a sample to draw it from.
     */
    @Test
    void aBareFloorNeedsASampleWhereANamedOneDoesNot() {
        PlanningEvenement plan = filledSeats(1, NiveauCompetence.REFERENT, NiveauCompetence.AUTONOME);

        PlanningDiagnosticService.PlanningDiagnostic diagnostic =
                planningService().diagnose(plan);

        ConstraintDiagnostic mixite = constraint(diagnostic, "favoriserMixiteDesNiveaux");
        assertThat(mixite.matchCount()).isEqualTo(1);
        assertThat(mixite.postesEvalues()).isEqualTo(1);
        assertThat(mixite.plancher())
                .as("one group out of one says nothing about the edition")
                .isNull();

        ConstraintDiagnostic souhaits = constraint(diagnostic, "souhaitsIncompatibles");
        assertThat(souhaits.postesEvalues()).isEqualTo(2);
        assertThat(souhaits.plancher())
                .isNotNull()
                .satisfies(plancher -> assertThat(plancher.motif()).isEqualTo("SOUHAITS"));
    }

    /**
     * Nothing evaluated, nothing to divide by: a plan whose seats are all empty
     * reports every per-seat rule at zero items, and no floor at all.
     */
    @Test
    void aPlanWithNoFilledSeatReportsNoFloorAndDividesByNothing() {
        Stand stand = new Stand("STAND-1", "Stand stratégie", Set.of("STRAT"), 1, 1, false);
        Creneau creneau = new Creneau(1L, 1, LocalDate.of(2026, 7, 16), LocalTime.of(9, 0), LocalTime.of(12, 0));
        PlanningEvenement plan = new PlanningEvenement(
                creneau.getDate(),
                List.of(animateur("A1", NiveauCompetence.DEBUTANT)),
                List.of(new PosteAffectation("P1", stand, creneau)));

        PlanningDiagnosticService.PlanningDiagnostic diagnostic =
                planningService().diagnose(plan);

        ConstraintDiagnostic souhaits = constraint(diagnostic, "souhaitsIncompatibles");
        assertThat(souhaits.matchCount()).isZero();
        assertThat(souhaits.postesEvalues()).isZero();
        assertThat(diagnostic.contraintes())
                .allSatisfy(c -> assertThat(c.plancher()).as(c.name()).isNull());
        assertThat(diagnostic.plancherMedium()).isZero();
        assertThat(diagnostic.scoreHorsPlancher()).isEqualTo(diagnostic.score());
    }

    /**
     * A floor no missing data explains is still a floor: reported bare, with
     * the ratio and without a screen to send the user to. Here the single
     * staffed group has a referent and no beginner, which is all
     * {@code favoriserMixiteDesNiveaux} penalises — 100 % of what it saw.
     */
    @Test
    void aFloorNoMissingDataExplainsIsReportedWithoutACause() {
        PlanningEvenement plan = filledSeats(12, NiveauCompetence.REFERENT, NiveauCompetence.AUTONOME);
        plan.getAnimateurs().forEach(animateur -> animateur.setSouhaits(Set.of("STRAT")));

        PlanningDiagnosticService.PlanningDiagnostic diagnostic =
                planningService().diagnose(plan);

        ConstraintDiagnostic mixite = constraint(diagnostic, "favoriserMixiteDesNiveaux");
        assertThat(mixite.matchCount()).isEqualTo(12);
        assertThat(mixite.postesEvalues()).isEqualTo(12);
        assertThat(mixite.plancher()).isNotNull().satisfies(plancher -> {
            assertThat(plancher.ratio()).isEqualTo(1.0);
            assertThat(plancher.motif()).isNull();
            assertThat(plancher.libelle()).isEqualTo(PlanningDiagnosticService.LIBELLE_PLANCHER_SANS_MOTIF);
            assertThat(plancher.lien()).isNull();
        });
        assertThat(diagnostic.plancherSoft()).isNegative();
    }

    private static PlanningService planningService() {
        return new PlanningService(
                3L,
                2L,
                ParametresQualite.EMPLACEMENTS_DISTINCTS_PAR_JOUR_MAX_PAR_DEFAUT,
                new EmptyReferenceData(),
                new FeasibilityAnalyzer(),
                null,
                null,
                ConfigProvider.getConfig());
    }
}
