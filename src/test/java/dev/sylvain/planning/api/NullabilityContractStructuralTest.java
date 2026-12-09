package dev.sylvain.planning.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.introspect.AnnotatedMember;
import com.fasterxml.jackson.databind.introspect.BeanPropertyDefinition;
import java.io.IOException;
import java.lang.annotation.Annotation;
import java.lang.reflect.AnnotatedElement;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.eclipse.microprofile.openapi.annotations.extensions.Extension;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.junit.jupiter.api.Test;

/**
 * Every key of every exposed type says whether it is always there and whether
 * it may hold {@code null} — by the rule, or by a declaration this test can read.
 *
 * <p>The rule ({@link PresentUnlessDeclared}): a key is written, and holds a
 * value. A field departs from it in one of two ways, and each has one
 * spelling: {@code @Schema(nullable = true)} for a key that may hold
 * {@code null}, the {@value PresentUnlessDeclared#ABSENT_WHEN_NULL} extension
 * for a key its type leaves out. What the Java type itself gives away is held
 * here, over the inventory {@link JsonContractTest} freezes:</p>
 *
 * <ul>
 *   <li>a <b>primitive</b> is never null, so declaring it nullable is a lie;</li>
 *   <li>a <b>boxed</b> value or an {@code Optional} is how Java spells « maybe
 *       nothing »: such a key is declared nullable, or argued never null in
 *       {@link #BOXED_NEVER_NULL};</li>
 *   <li>a key under {@code @JsonInclude} is dropped rather than written
 *       {@code null}: it carries the extension, and nothing else does;</li>
 *   <li>a {@code requiredProperties} list names keys that exist, and sits only on a
 *       type a request body reaches — anywhere else the rule decides.</li>
 * </ul>
 *
 * <p>What no reading of the types can tell — a {@code String} or a date that
 * is sometimes {@code null} — is held at runtime: {@code ContractNullabilityCheck}
 * confronts every response of the suite with the contract.</p>
 */
class NullabilityContractStructuralTest {

    private static final Path PUBLISHED_CONTRACT = Path.of("docs/schema/openapi.json");

    private static final Set<Class<?>> BOXED = Set.of(
            Boolean.class,
            Byte.class,
            Short.class,
            Character.class,
            Integer.class,
            Long.class,
            Float.class,
            Double.class,
            Optional.class,
            OptionalInt.class,
            OptionalLong.class,
            OptionalDouble.class);

    private static final String PERSISTED_TIMESLOT =
            "the id of a timeslot read from the persisted plan: boxed only because Creneau.id is, which is null "
                    + "on a timeslot not stored yet — never the case of a seat somebody holds";

    /**
     * Boxed keys that never hold {@code null}, {@code <Type>.<key>} to the reason
     * the box is there at all.
     */
    private static final Map<String, String> BOXED_NEVER_NULL = Map.ofEntries(
            Map.entry(
                    "domain.ParametresQualite.amplitudeJourneeMaxMinutes",
                    "a response reads it from the stored column; boxed so that a request leaving it out keeps the "
                            + "edition's stored ceiling instead of being read as 0"),
            Map.entry(
                    "service.referentiel.JourneesTypesMaterialisation$Affectation.gabaritId",
                    "a response reads it from a stored key; boxed so that a request leaving it out is refused "
                            + "with a sentence instead of being read as 0"),
            Map.entry(
                    "api.DeclarationDisponibiliteResource$ConfigurationCollecte.relanceAutomatique",
                    "a response reads it from the stored boolean; boxed so that a request may leave it out, and "
                            + "a type read and written under one schema describes what it answers"),
            Map.entry("service.analyse.OuvertureStandsAnalyzer$CelluleCreneau.creneauId", PERSISTED_TIMESLOT),
            Map.entry("service.analyse.OuvertureStandsAnalyzer$ColonneCreneau.id", PERSISTED_TIMESLOT),
            Map.entry("service.analyse.WalkSequenceAnalyzer$WalkView.fromCreneauId", PERSISTED_TIMESLOT),
            Map.entry("service.analyse.WalkSequenceAnalyzer$WalkView.toCreneauId", PERSISTED_TIMESLOT),
            Map.entry("service.espace.EspaceAnimateurService$DemandeEchangeView.creneauId", PERSISTED_TIMESLOT),
            Map.entry("service.espace.EspaceAnimateurService$PosteAnimateurView.creneauId", PERSISTED_TIMESLOT),
            Map.entry("service.espace.EspaceAnimateurService$SuggestionsEchangeView.creneauId", PERSISTED_TIMESLOT),
            Map.entry("service.solve.PlanningWhatIf$CreneauSiege.id", PERSISTED_TIMESLOT));

    private static String name(Class<?> type, BeanPropertyDefinition property) {
        return type.getName().replace("dev.sylvain.planning.", "") + "." + property.getName();
    }

    /** The places a property's annotations may sit: its field, its accessor, its constructor parameter. */
    private static Stream<AnnotatedElement> declarations(BeanPropertyDefinition property) {
        return Stream.<AnnotatedMember>of(property.getField(), property.getGetter(), property.getConstructorParameter())
                .filter(member -> member != null && member.getAnnotated() != null)
                .map(AnnotatedMember::getAnnotated);
    }

    private static <A extends Annotation> Stream<A> annotations(BeanPropertyDefinition property, Class<A> type) {
        return declarations(property)
                .map(element -> element.getAnnotation(type))
                .filter(annotation -> annotation != null);
    }

    static boolean declaredNullable(BeanPropertyDefinition property) {
        return annotations(property, Schema.class).anyMatch(Schema::nullable);
    }

    static boolean declaredAbsentWhenNull(BeanPropertyDefinition property) {
        return annotations(property, Schema.class)
                .flatMap(schema -> Stream.of(schema.extensions()))
                .map(Extension::name)
                .anyMatch(PresentUnlessDeclared.ABSENT_WHEN_NULL::equals);
    }

    /** Whether Jackson leaves this key out on some value, by the property's own inclusion or its type's. */
    private static boolean droppedWhenEmpty(Class<?> type, BeanPropertyDefinition property) {
        JsonInclude onType = type.getAnnotation(JsonInclude.class);
        return Stream.concat(annotations(property, JsonInclude.class), Stream.ofNullable(onType))
                .anyMatch(include -> include.value() != JsonInclude.Include.ALWAYS
                        && include.value() != JsonInclude.Include.USE_DEFAULTS);
    }

    @Test
    void everyExposedKeyDeclaresWhatItsJavaTypeGivesAway() throws IOException {
        SortedMap<Class<?>, List<BeanPropertyDefinition>> exposed = JsonContractTest.exposedProperties();
        List<String> breaches = new ArrayList<>();
        Set<String> boxedSeen = new TreeSet<>();

        exposed.forEach((type, properties) -> {
            Set<String> keys = new TreeSet<>();
            for (BeanPropertyDefinition property : properties) {
                String name = name(type, property);
                keys.add(property.getName());
                Class<?> raw = property.getPrimaryType().getRawClass();
                boolean nullable = declaredNullable(property);
                boolean absent = declaredAbsentWhenNull(property);
                boolean dropped = droppedWhenEmpty(type, property);

                if (raw.isPrimitive() && (nullable || absent)) {
                    breaches.add(name + " is a primitive " + raw + ": it always holds a value, declare nothing");
                }
                if (BOXED.contains(raw)) {
                    boxedSeen.add(name);
                    if (!nullable && !dropped && !BOXED_NEVER_NULL.containsKey(name)) {
                        breaches.add(name + " is a " + raw.getSimpleName() + ", which says « maybe nothing »: "
                                + "declare it @Schema(nullable = true), make it a primitive, or argue it in "
                                + "BOXED_NEVER_NULL");
                    }
                    if (nullable && BOXED_NEVER_NULL.containsKey(name)) {
                        breaches.add(name + " is declared nullable and argued never null: choose one");
                    }
                }
                if (dropped && !raw.isPrimitive() && !absent) {
                    breaches.add(name + " is left out of the payload when it has no value (@JsonInclude): say so "
                            + "with @Schema(extensions = @Extension(name = \""
                            + PresentUnlessDeclared.ABSENT_WHEN_NULL
                            + "\", value = \"true\", parseValue = true))");
                }
                if (absent && !dropped) {
                    breaches.add(name + " carries " + PresentUnlessDeclared.ABSENT_WHEN_NULL
                            + " but no @JsonInclude drops it: Jackson writes it, null included");
                }
                if (absent && nullable) {
                    breaches.add(name + " is declared both nullable and absent when null: a dropped key is "
                            + "never written null");
                }
            }
            Schema onType = type.getAnnotation(Schema.class);
            if (onType != null) {
                for (String required : onType.requiredProperties()) {
                    if (!keys.contains(required)) {
                        breaches.add(type.getName() + " requires « " + required + " », a key it does not write");
                    }
                }
            }
        });

        assertThat(breaches)
                .as("exposed keys whose declaration contradicts their Java type — see PresentUnlessDeclared for "
                        + "the rule and its two spellings")
                .isEmpty();
        assertThat(BOXED_NEVER_NULL.keySet())
                .as("BOXED_NEVER_NULL entries that name no boxed key any more")
                .isSubsetOf(boxedSeen);
    }

    /**
     * {@link PresentUnlessDeclared} rewrites {@code required} on a schema only a response
     * carries: a list written on such a type is dead, and reads like a decision.
     */
    @Test
    void noTypeThatIsOnlyAnsweredListsItsRequiredProperties() throws IOException {
        JsonNode contract = new ObjectMapper().readTree(Files.readString(PUBLISHED_CONTRACT));
        JsonNode schemas = contract.path("components").path("schemas");
        Set<String> requested = schemasARequestReaches(contract);
        List<String> dead = new ArrayList<>();

        JsonContractTest.exposedProperties().keySet().forEach(type -> {
            Schema onType = type.getAnnotation(Schema.class);
            if (onType == null || onType.requiredProperties().length == 0) {
                return;
            }
            String schema = onType.name().isEmpty() ? type.getSimpleName() : onType.name();
            if (schemas.has(schema) && !requested.contains(schema)) {
                dead.add(type.getName());
            }
        });

        assertThat(dead)
                .as("types no request body reaches (" + PUBLISHED_CONTRACT + ") that still declare "
                        + "requiredProperties: every key of a response is required by rule, remove the list")
                .isEmpty();
        assertThat(requested)
                .as("the walk reaches a body sent bare and a type only reached through it")
                .contains("Animateur", "FenetreHoraire");
    }

    /** The component schemas a request body or a parameter reaches, as {@link PresentUnlessDeclared} reads them. */
    private static Set<String> schemasARequestReaches(JsonNode contract) {
        Deque<String> queue = new ArrayDeque<>();
        for (JsonNode path : contract.path("paths")) {
            for (JsonNode operation : path) {
                collectReferences(operation.path("requestBody"), queue);
                collectReferences(operation.path("parameters"), queue);
            }
        }
        Set<String> reached = new TreeSet<>();
        while (!queue.isEmpty()) {
            String name = queue.poll();
            if (reached.add(name)) {
                collectReferences(contract.path("components").path("schemas").path(name), queue);
            }
        }
        return reached;
    }

    private static void collectReferences(JsonNode node, Deque<String> names) {
        if (node.isObject() && node.path("$ref").isTextual()) {
            String ref = node.get("$ref").asText();
            names.add(ref.substring(ref.lastIndexOf('/') + 1));
        }
        node.forEach(child -> collectReferences(child, names));
    }

    /** A walk that stopped reading annotations would pass for the worst of reasons. */
    @Test
    void theDeclarationsAreReadWhereTheyAreWritten() throws IOException {
        SortedMap<Class<?>, List<BeanPropertyDefinition>> exposed = JsonContractTest.exposedProperties();

        assertThat(nullableKeys(exposed))
                .as("a class field, a record component and a key dropped when null")
                .contains("domain.Emplacement.code", "api.SolverJobResource$JobView.startedAt")
                .hasSizeGreaterThan(100);
        assertThat(exposed.get(SolverJobResource.JobView.class).stream()
                        .filter(NullabilityContractStructuralTest::declaredAbsentWhenNull)
                        .map(BeanPropertyDefinition::getName))
                .containsExactly("message");
    }

    static Set<String> nullableKeys(SortedMap<Class<?>, List<BeanPropertyDefinition>> exposed) {
        Set<String> names = new TreeSet<>();
        exposed.forEach((type, properties) -> properties.stream()
                .filter(NullabilityContractStructuralTest::declaredNullable)
                .forEach(property -> names.add(name(type, property))));
        return names;
    }
}
