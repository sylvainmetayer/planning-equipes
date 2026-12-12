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
                .isInstanceOf(RuleBatchFailure.class)
                .hasMessageContaining("laQuiLeve")
                .hasMessageContaining("IllegalArgumentException")
                // the batch's own text stays in the server log: it may name anything
                .hasMessageNotContaining("boom");
        assertThatThrownBy(() -> RuleBatches.penalty(ruleOf("laNegative", "Préférences", () -> -1), poste, animateur))
                .hasMessageContaining("laNegative")
                .hasMessageContaining("-1");
        assertThatThrownBy(() -> RuleBatches.penalty(
                        ruleOf("laDemesuree", "Préférences", () -> RuleBatches.MAX_PENALTY + 1), poste, animateur))
                .hasMessageContaining("laDemesuree")
                .hasMessageContaining("hors de 0.." + RuleBatches.MAX_PENALTY);
        assertThat(RuleBatches.penalty(
                        ruleOf("laLimite", "Préférences", () -> RuleBatches.MAX_PENALTY), poste, animateur))
                .isEqualTo(RuleBatches.MAX_PENALTY);
    }

    /**
     * A jar missing a dependency, built against another contract or recursing
     * without end throws an {@code Error}: a refusal naming the rule too, or it
     * would escape the job and hold the queue. Running out of memory is not the
     * rule's to answer for, and goes through as it is.
     */
    @Test
    void aRuleThatThrowsALinkageErrorOrOverflowsItsStackFailsNamingTheRule() {
        PosteAffectation poste = new PosteAffectation(
                "P1",
                new Stand("s1", "s1", new HashSet<>(List.of("jeu")), 1, 3, false),
                new Creneau(1L, 1, LocalDate.of(2026, 7, 6), LocalTime.of(9, 0), LocalTime.of(13, 0)));
        Animateur animateur = new Animateur("a1", "a1", "a1", LocalDate.of(2000, 1, 1), false);

        for (Error error : List.of(
                new NoClassDefFoundError("com/absent/Dependance"),
                new AbstractMethodError("penalty"),
                new StackOverflowError())) {
            assertThatThrownBy(() -> RuleBatches.penalty(
                            ruleOf("laQuiCasse", "Préférences", () -> {
                                throw error;
                            }),
                            poste,
                            animateur))
                    .isInstanceOf(RuleBatchFailure.class)
                    .hasMessageContaining("laQuiCasse")
                    .hasMessageContaining(error.getClass().getSimpleName())
                    .hasCause(error);
        }
        OutOfMemoryError memory = new OutOfMemoryError("test");
        assertThatThrownBy(() -> RuleBatches.penalty(
                        ruleOf("laGourmande", "Préférences", () -> {
                            throw memory;
                        }),
                        poste,
                        animateur))
                .isSameAs(memory);
    }

    /** One seat per day, from {@code first} on, for {@code days} days, held by nobody in particular. */
    private static List<PosteAffectation> seatsFrom(LocalDate first, int days) {
        Stand stand = new Stand("s1", "s1", new HashSet<>(List.of("jeu")), 1, 3, false);
        return java.util.stream.IntStream.range(0, days)
                .mapToObj(i -> new PosteAffectation(
                        "P" + i,
                        stand,
                        new Creneau((long) i, i, first.plusDays(i), LocalTime.of(9, 0), LocalTime.of(13, 0))))
                .toList();
    }

    /** What a rule on a person's seats sees: 1 when the person is a minor, on the days of the event {@code day1..day5}. */
    private static int minorSeenByPersonRule(LocalDate birth, int firstSeatDay) {
        LocalDate day1 = LocalDate.of(2026, 7, 6);
        List<LocalDate> event =
                seatsFrom(day1, 5).stream().map(p -> p.getCreneau().getDate()).toList();
        PersonWeekRule rule = new PersonWeekRule() {
            public String name() {
                return "laMineure";
            }

            public Niveau defaultLevel() {
                return Niveau.SOFT;
            }

            public String category() {
                return "Préférences";
            }

            public String descriptionFrench() {
                return "a";
            }

            public String descriptionEnglish() {
                return "b";
            }

            public String shortLabelFrench() {
                return "c fr";
            }

            public String shortLabelEnglish() {
                return "c en";
            }

            public int penalty(PersonView person, List<SeatView> seats, List<LocalDate> eventDays) {
                return person.minor() ? 1 : 0;
            }
        };
        List<PosteAffectation> held = seatsFrom(day1.plusDays(firstSeatDay), 5 - firstSeatDay);
        return RuleBatches.penalty(rule, held, new Animateur("a1", "a1", "a1", birth, false), event);
    }

    @Test
    void aPersonIsAMinorForARuleOnTheirSeatsWhenOneDayOfTheEventSaysSo() {
        LocalDate day1 = LocalDate.of(2026, 7, 6);
        // 18 on the third day, seats only from the fourth on: minor on day 1 and 2, so a minor for the event
        LocalDate birthDay3 = day1.plusDays(2).minusYears(18);
        assertThat(minorSeenByPersonRule(birthDay3, 3)).isEqualTo(1);
        // ... and not on the day of a seat of the single-seat form, which reads the day of the seat
        SingleSeatRule single = new SingleSeatRule() {
            public String name() {
                return "laMineureDuPoste";
            }

            public Niveau defaultLevel() {
                return Niveau.SOFT;
            }

            public String category() {
                return "Préférences";
            }

            public String descriptionFrench() {
                return "a";
            }

            public String descriptionEnglish() {
                return "b";
            }

            public String shortLabelFrench() {
                return "c fr";
            }

            public String shortLabelEnglish() {
                return "c en";
            }

            public int penalty(SeatView seat, PersonView person) {
                return person.minor() ? 1 : 0;
            }
        };
        Animateur animateur = new Animateur("a1", "a1", "a1", birthDay3, false);
        assertThat(RuleBatches.penalty(single, seatsFrom(day1.plusDays(3), 1).get(0), animateur))
                .isZero();
        assertThat(RuleBatches.penalty(single, seatsFrom(day1, 1).get(0), animateur))
                .isEqualTo(1);
        // the 18th birthday on the first day: never a minor during the event; on the last day: a minor before it
        assertThat(minorSeenByPersonRule(day1.minusYears(18), 0)).isZero();
        assertThat(minorSeenByPersonRule(day1.plusDays(4).minusYears(18), 4)).isEqualTo(1);
        // the day after the last day: a minor on all of them
        assertThat(minorSeenByPersonRule(day1.plusDays(5).minusYears(18), 4)).isEqualTo(1);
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
