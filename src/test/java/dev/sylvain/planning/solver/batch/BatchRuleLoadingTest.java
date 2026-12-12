package dev.sylvain.planning.solver.batch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.NiveauCompetence;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.solver.ConstraintCatalog;
import dev.sylvain.planning.solver.ConstraintCatalog.Niveau;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntSupplier;
import org.junit.jupiter.api.Test;

/**
 * The mechanism of the rule batches: loading, metadata, collisions, and the
 * example's place in the catalogue. Played in the {@code batch-rules} surefire
 * execution (see {@code pom.xml}), the only JVM whose classpath carries the
 * example's {@code META-INF/services}: the other tests never see a batch.
 */
class BatchRuleLoadingTest {

    private static final Set<String> NO_NAMES = Set.of();

    private static final PersonView ANYONE = new PersonView(Map.of(), false, false);

    @Test
    void theExampleBatchOfTheTestClasspathReachesTheCatalogue() {
        BatchExecution.requireBatch();
        ConstraintCatalog.ConstraintDefinition definition = ConstraintCatalog.PAR_NOM.get("eviterDebutantLeDimanche");

        assertThat(definition).isNotNull();
        assertThat(definition.niveau()).isEqualTo(Niveau.MEDIUM);
        assertThat(definition.niveauReglable()).isTrue();
        assertThat(definition.activeByDefault()).isTrue();
        assertThat(definition.levers()).containsExactly(ConstraintCatalog.Lever.RULE);
        assertThat(ConstraintCatalog.definitions()).contains(definition);
        assertThat(ConstraintCatalog.NOMS_DURS).doesNotContain(definition.name());
        assertThat(ConstraintCatalog.batchRules())
                .extracting(BatchRule::name)
                .contains("eviterDebutantLeDimanche", "eviterSemaineDispersee");
    }

    @Test
    void aRuleOnTheSeatsOfAPersonReachesTheCatalogueAndReadsSortedViews() {
        BatchExecution.requireBatch();
        ConstraintCatalog.ConstraintDefinition definition = ConstraintCatalog.PAR_NOM.get("eviterSemaineDispersee");
        PersonWeekRule rule = new ExampleWeekBatch().personWeekRules().get(0);
        LocalDate day = LocalDate.of(2026, 7, 6);

        assertThat(definition).isNotNull();
        assertThat(definition.levers()).containsExactly(ConstraintCatalog.Lever.RULE);
        assertThat(rule.penalty(ANYONE, List.of(seat(day), seat(day.plusDays(1)), seat(day.plusDays(2))), List.of()))
                .isZero();
        assertThat(rule.penalty(
                        ANYONE,
                        List.of(seat(day), seat(day.plusDays(1)), seat(day.plusDays(2)), seat(day.plusDays(3))),
                        List.of()))
                .isEqualTo(1);
    }

    @Test
    void theExampleRuleChargesABeginnerOnASundayOnly() {
        SingleSeatRule rule = new ExampleSundayBatch().rules().get(0);
        LocalDate sunday = LocalDate.of(2026, 7, 5);
        PersonView beginner = new PersonView(Map.of("jeu", NiveauCompetence.DEBUTANT), false, false);
        PersonView minorBeginner = new PersonView(Map.of("jeu", NiveauCompetence.DEBUTANT), false, true);
        PersonView expert = new PersonView(Map.of("jeu", NiveauCompetence.REFERENT), false, false);

        assertThat(rule.penalty(seat(sunday), beginner)).isEqualTo(1);
        assertThat(rule.penalty(seat(sunday), minorBeginner)).isEqualTo(2);
        assertThat(rule.penalty(seat(sunday), expert)).isZero();
        assertThat(rule.penalty(seat(sunday.plusDays(1)), beginner)).isZero();
    }

    @Test
    void aRuleWithIncompleteMetadataRefusesTheStartup() {
        assertThatThrownBy(() -> RuleBatches.validate(List.of(batch("b", rule("uneRegle", null, "x", "y"))), NO_NAMES))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("uneRegle")
                .hasMessageContaining("descriptionFrench");
        assertThatThrownBy(() -> RuleBatches.validate(List.of(batch("b", rule("uneRegle", "x", " ", "y"))), NO_NAMES))
                .hasMessageContaining("descriptionEnglish");
        assertThatThrownBy(() -> RuleBatches.validate(List.of(batch("b", rule("une_regle", "x", "y", "z"))), NO_NAMES))
                .hasMessageContaining("camelCase");
    }

    @Test
    void aRuleNamedLikeAnotherOfTheSameBatchOrOfAnotherBatchRefusesTheStartup() {
        SingleSeatRule first = rule("memeNom", "a", "b", "c");
        SingleSeatRule second = rule("memeNom", "a", "b", "c");

        assertThatThrownBy(() ->
                        RuleBatches.validate(List.of(batch("lot-un", first), batch("lot-deux", second)), NO_NAMES))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("memeNom")
                .hasMessageContaining("lot-un")
                .hasMessageContaining("lot-deux");
    }

    @Test
    void aRuleNamedLikeARuleOfTheCatalogueRefusesTheStartup() {
        Set<String> shipped = Set.of("posteDoitEtrePourvu");

        assertThatThrownBy(() -> RuleBatches.validate(
                        List.of(batch("lot-un", rule("posteDoitEtrePourvu", "a", "b", "c"))), shipped))
                .hasMessageContaining("posteDoitEtrePourvu")
                .hasMessageContaining("the catalogue")
                .hasMessageContaining("lot-un");
    }

    @Test
    void aRuleFiledUnderALegalOrProtectedCategoryRefusesTheStartup() {
        for (String category : List.of(
                "Légal (mineurs)",
                "Légal (temps de travail)",
                " sécurité (mineurs) ",
                "Légale",
                "Legal",
                "LEGAL - mineurs",
                "securite",
                "organisation (repas)")) {
            assertThatThrownBy(() -> RuleBatches.validate(
                            List.of(batch("lot-un", ruleOf("uneRegle", category, () -> 0))), NO_NAMES))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("uneRegle")
                    .hasMessageContaining("lot-un")
                    .hasMessageContaining("protected category");
        }
    }

    @Test
    void aRuleThatThrowsOrAnswersOutOfRangeFailsNamingTheRule() {
        PosteAffectation poste = new PosteAffectation(
                "P1",
                new Stand("s1", "s1", new HashSet<>(List.of("jeu")), 1, 3, false),
                new Creneau(1L, 1, LocalDate.of(2026, 7, 6), LocalTime.of(9, 0), LocalTime.of(13, 0)));
        Animateur animateur = new Animateur("a1", "a1", "a1", LocalDate.of(2000, 1, 1), false);

        assertThatThrownBy(() -> RuleBatches.penalty(
                        ruleOf("laQuiLeve", "Préférences", () -> {
                            throw new IllegalArgumentException("boom");
                        }),
                        poste,
                        animateur))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("laQuiLeve")
                .hasMessageContaining("boom");
        assertThatThrownBy(() -> RuleBatches.penalty(ruleOf("laNegative", "Préférences", () -> -1), poste, animateur))
                .hasMessageContaining("laNegative")
                .hasMessageContaining("-1");
        assertThatThrownBy(() -> RuleBatches.penalty(
                        ruleOf("laDemesuree", "Préférences", () -> RuleBatches.MAX_PENALTY + 1), poste, animateur))
                .hasMessageContaining("laDemesuree")
                .hasMessageContaining("outside 0.." + RuleBatches.MAX_PENALTY);
        assertThat(RuleBatches.penalty(
                        ruleOf("laLimite", "Préférences", () -> RuleBatches.MAX_PENALTY), poste, animateur))
                .isEqualTo(RuleBatches.MAX_PENALTY);
    }

    @Test
    void aBatchWithNoRuleCostsNothing() {
        assertThat(RuleBatches.validate(List.of(batch("vide")), NO_NAMES)).isEmpty();
    }

    private static SeatView seat(LocalDate date) {
        return new SeatView("p1", "s1", Set.of("jeu"), false, false, date, null, null);
    }

    private static RuleBatch batch(String name, SingleSeatRule... rules) {
        return new RuleBatch() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public List<SingleSeatRule> rules() {
                return List.of(rules);
            }
        };
    }

    /** A rule of a stub batch: {@code descriptionFrench} is what the cases blank out. */
    private static SingleSeatRule rule(String name, String descriptionFrench, String descriptionEnglish, String label) {
        return ruleOf(name, "Préférences", descriptionFrench, descriptionEnglish, label, () -> 0);
    }

    private static SingleSeatRule ruleOf(String name, String category, IntSupplier penalty) {
        return ruleOf(name, category, "a", "b", "c", penalty);
    }

    private static SingleSeatRule ruleOf(
            String name,
            String category,
            String descriptionFrench,
            String descriptionEnglish,
            String label,
            IntSupplier penalty) {
        return new SingleSeatRule() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public Niveau defaultLevel() {
                return Niveau.SOFT;
            }

            @Override
            public String category() {
                return category;
            }

            @Override
            public String descriptionFrench() {
                return descriptionFrench;
            }

            @Override
            public String descriptionEnglish() {
                return descriptionEnglish;
            }

            @Override
            public String shortLabelFrench() {
                return label + " fr";
            }

            @Override
            public String shortLabelEnglish() {
                return label + " en";
            }

            @Override
            public int penalty(SeatView seat, PersonView person) {
                return penalty.getAsInt();
            }
        };
    }
}
