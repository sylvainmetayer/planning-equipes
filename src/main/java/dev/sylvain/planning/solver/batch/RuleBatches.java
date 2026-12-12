package dev.sylvain.planning.solver.batch;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.NiveauCompetence;
import dev.sylvain.planning.domain.NiveauEffort;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.solver.ConstraintCatalog;
import dev.sylvain.planning.solver.ConstraintCatalog.Niveau;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.function.IntSupplier;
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
        List<BatchRule> rules = validate(batches, reserved);
        Map<String, String> owners = new HashMap<>();
        List<String> loaded = new ArrayList<>();
        for (RuleBatch batch : batches) {
            Stream.concat(batch.rules().stream(), batch.personWeekRules().stream())
                    .forEach(rule -> {
                        owners.put(rule.name(), batch.name());
                        loaded.add(batch.name() + "/" + rule.name());
                    });
        }
        batchOf = Map.copyOf(owners);
        fingerprint = loaded.stream().sorted().toList();
        return rules;
    }

    /**
     * What the last {@link #load} found, as sorted {@code batch/rule} entries:
     * what the application sends with a problem and the worker compares with
     * its own, so that both score with the same rules.
     */
    public static List<String> fingerprint() {
        return fingerprint;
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
        String category = requireText(rule.category(), where, "category");
        // A batch may not dress a rule as a rule of law: those categories carry the confirmation
        // before a rule is switched off, and the legal wording of the screens (no closed list of
        // categories exists, hence this refusal by the catalogue's own protected ones).
        if (ConstraintCatalog.CATEGORIES_PROTEGEES.stream()
                .anyMatch(protectedOne -> protectedOne.equalsIgnoreCase(category.strip()))) {
            throw new IllegalStateException("The " + where + " claims the protected category '" + category
                    + "': only the catalogue's own rules are legal or protected");
        }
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
     * The largest penalty one call may return. A penalty is a count of
     * breaches, charged at the rule's weight into a score the direct engine
     * keeps in a bounded number: both engines refuse above it, in the same
     * words, rather than one accepting what the other overflows on (the order
     * of the flat cost the engine already charges for a breach of a legal cap).
     */
    public static final int MAX_PENALTY = 10_000;

    /** The batch each loaded rule came from, for the messages; set by {@link #load}. */
    private static volatile Map<String, String> batchOf = Map.of();

    private static volatile List<String> fingerprint = List.of();

    /**
     * What {@code rule} charges for {@code animateur} holding {@code poste}: the
     * one call both engines make, so that the rule is written once.
     */
    public static int penalty(SingleSeatRule rule, PosteAffectation poste, Animateur animateur) {
        return checked(
                rule,
                () -> rule.penalty(
                        seat(poste), person(animateur, poste.getCreneau().getDate())));
    }

    /**
     * What {@code rule} charges for the seats {@code animateur} holds: the one
     * call both engines make. The views are sorted, so that the order the
     * caller found the seats in cannot change the answer.
     *
     * @param eventDays the dates the problem's seats fall on, in any order
     */
    public static int penalty(
            PersonWeekRule rule, List<PosteAffectation> postes, Animateur animateur, Collection<LocalDate> eventDays) {
        List<SeatView> seats = postes.stream()
                .map(RuleBatches::seat)
                .sorted(Comparator.comparing(SeatView::date)
                        .thenComparing(SeatView::start)
                        .thenComparing(SeatView::end)
                        .thenComparing(SeatView::seatId))
                .toList();
        List<LocalDate> days = eventDays.stream().distinct().sorted().toList();
        return checked(rule, () -> rule.penalty(person(animateur, seats.get(0).date()), seats, days));
    }

    /** A rule's answer, or an error naming the rule and its batch when it throws or answers out of range. */
    private static int checked(BatchRule rule, IntSupplier call) {
        String where = "Rule '" + rule.name() + "' of batch '" + batchOf.getOrDefault(rule.name(), "?") + "'";
        int n;
        try {
            n = call.getAsInt();
        } catch (RuntimeException e) {
            throw new IllegalStateException(where + " failed: " + e, e);
        }
        if (n < 0 || n > MAX_PENALTY) {
            throw new IllegalStateException(
                    where + " returned " + n + ", outside 0.." + MAX_PENALTY + " (a count of breaches)");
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
        return new PersonView(skills, animateur.isPolyvalent(), animateur.isMineurOn(date));
    }
}
