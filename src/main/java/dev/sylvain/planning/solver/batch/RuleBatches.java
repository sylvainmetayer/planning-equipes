package dev.sylvain.planning.solver.batch;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.NiveauCompetence;
import dev.sylvain.planning.domain.NiveauEffort;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.solver.ConstraintCatalog.Niveau;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Discovers, validates and evaluates the rules of the {@link RuleBatch}es on
 * the classpath. Pure Java: no bean, no configuration.
 */
public final class RuleBatches {

    private static final Pattern CAMEL_CASE = Pattern.compile("[a-z][A-Za-z0-9]*");

    private RuleBatches() {}

    /**
     * Every rule of every batch found by the {@link ServiceLoader}, in the
     * order found.
     *
     * @param reserved the names the catalogue already carries
     * @throws IllegalStateException on a rule with incomplete metadata or a name already taken
     */
    public static List<BatchRule> load(Set<String> reserved) {
        List<RuleBatch> batches = new ArrayList<>();
        try {
            ServiceLoader.load(RuleBatch.class, RuleBatch.class.getClassLoader())
                    .forEach(batches::add);
        } catch (ServiceConfigurationError e) {
            throw new IllegalStateException("A rule batch could not be loaded: " + e.getMessage(), e);
        }
        return validate(batches, reserved);
    }

    /** The checks of {@link #load}, on batches already in hand. */
    public static List<BatchRule> validate(List<RuleBatch> batches, Set<String> reserved) {
        Map<String, String> owner = new HashMap<>();
        reserved.forEach(name -> owner.put(name, "the catalogue"));
        List<BatchRule> rules = new ArrayList<>();
        for (RuleBatch batch : batches) {
            String batchName = requireText(batch.name(), "a batch", "name");
            List<SingleSeatRule> singles = batch.rules();
            List<PersonWeekRule> weeks = batch.personWeekRules();
            if (singles == null || weeks == null) {
                throw new IllegalStateException("Rule batch '" + batchName + "' has no rule list");
            }
            for (BatchRule rule :
                    Stream.concat(singles.stream(), weeks.stream()).toList()) {
                String name = checkMetadata(batchName, rule);
                String previous = owner.put(name, "batch '" + batchName + "'");
                if (previous != null) {
                    throw new IllegalStateException("Rule '" + name + "' is declared twice: by " + previous
                            + " and by batch '" + batchName + "'");
                }
                rules.add(rule);
            }
        }
        return List.copyOf(rules);
    }

    private static String checkMetadata(String batch, BatchRule rule) {
        String name = requireText(rule.name(), "a rule of batch '" + batch + "'", "name");
        String where = "rule '" + name + "' of batch '" + batch + "'";
        if (!CAMEL_CASE.matcher(name).matches()) {
            throw new IllegalStateException("The name of " + where + " must be camelCase");
        }
        if (rule.defaultLevel() == null) {
            throw new IllegalStateException("The " + where + " has no default level");
        }
        requireText(rule.category(), where, "category");
        requireText(rule.descriptionFrench(), where, "descriptionFrench");
        requireText(rule.descriptionEnglish(), where, "descriptionEnglish");
        String shortFr = requireText(rule.shortLabelFrench(), where, "shortLabelFrench");
        String shortEn = requireText(rule.shortLabelEnglish(), where, "shortLabelEnglish");
        if (CAMEL_CASE.matcher(shortFr).matches() || CAMEL_CASE.matcher(shortEn).matches()) {
            throw new IllegalStateException("The short labels of " + where + " must be words, not a technical name");
        }
        if (rule.levelAdjustable() && rule.defaultLevel() == Niveau.SOFT) {
            throw new IllegalStateException("The " + where + " is adjustable but soft: a preference is one by nature");
        }
        return name;
    }

    private static String requireText(String value, String where, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("The " + field + " of " + where + " is missing");
        }
        return value;
    }

    /**
     * What {@code rule} charges for {@code animateur} holding {@code poste}: the
     * one call both engines make, so that the rule is written once.
     */
    public static int penalty(SingleSeatRule rule, PosteAffectation poste, Animateur animateur) {
        int n = rule.penalty(seat(poste), person(animateur, poste.getCreneau().getDate()));
        if (n < 0) {
            throw new IllegalStateException("Rule '" + rule.name() + "' returned a negative penalty (" + n + ")");
        }
        return n;
    }

    /**
     * What {@code rule} charges for the seats {@code animateur} holds: the one
     * call both engines make. The views are sorted, so that the order the
     * caller found the seats in cannot change the answer.
     */
    public static int penalty(PersonWeekRule rule, List<PosteAffectation> postes, Animateur animateur) {
        List<SeatView> seats = postes.stream()
                .map(RuleBatches::seat)
                .sorted(Comparator.comparing(SeatView::date)
                        .thenComparing(SeatView::start)
                        .thenComparing(SeatView::end)
                        .thenComparing(SeatView::seatId))
                .toList();
        int n = rule.penalty(animateur.getId(), seats);
        if (n < 0) {
            throw new IllegalStateException("Rule '" + rule.name() + "' returned a negative penalty (" + n + ")");
        }
        return n;
    }

    static SeatView seat(PosteAffectation poste) {
        Stand stand = poste.getStand();
        return new SeatView(
                poste.getId(),
                stand.getId(),
                Set.copyOf(stand.getTypologiesProposees()),
                stand.isPremium(),
                stand.getNiveauEffort() == NiveauEffort.EPUISANT,
                poste.getCreneau().getDate(),
                poste.heureDebutEffectif(),
                poste.heureFinEffectif());
    }

    static PersonView person(Animateur animateur, LocalDate date) {
        Map<String, NiveauCompetence> skills = Map.copyOf(animateur.getCompetences());
        return new PersonView(animateur.getId(), skills, animateur.isPolyvalent(), animateur.isMineurOn(date));
    }
}
