package dev.sylvain.planning.scenario;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The chain that turns an older scenario document into the shape this build
 * reads, applied to the parsed map before binding (ADR 0101).
 *
 * <p>Each link is one pure function from version {@code n} to {@code n + 1},
 * with its own test: a model change that renames or reshapes a key adds its
 * link here, so a file written by an earlier build of the same major stays
 * importable. What a link cannot carry over is dropped <b>and said</b>,
 * through {@code warnings} (they reach the import report), never silently.</p>
 *
 * <p>The chain starts at {@link #OLDEST_READ}: version 1, the format of 3.x,
 * was read through the whole 4.x and is refused since 5.0 ({@code
 * ScenarioBinder}), and with it went what was converted on reading whatever
 * the version — the rule names 4.0 merged or retired, the hard form of the run
 * of days, the forced ad hoc exceptions and, in a file's {@code plan:}
 * section, the lock types 4.0 withdrew. A file that still carries one of
 * those is refused by the binding, by name.</p>
 */
public final class ScenarioMigrations {

    /** One link of the chain: reads a document of version {@code from()} and returns it as {@code from() + 1}. */
    public record Link(int from, Conversion conversion) {}

    @FunctionalInterface
    public interface Conversion {
        /**
         * @param warnings receives one French sentence per thing that could not be converted, naming a key or an
         *     id, never a person: it reaches the import report and the browser's notification log
         */
        Map<String, Object> apply(Map<String, Object> document, List<String> warnings);
    }

    /** Ordered by {@code from}; the last link must end at {@link ScenarioBinder#SCHEMA_VERSION}. */
    static final List<Link> CHAIN = List.of(
            new Link(2, ScenarioParametresLink::convert),
            new Link(3, ScenarioMigrations::v3ToV4),
            new Link(4, ScenarioPlagesLink::convert),
            new Link(5, ScenarioMigrations::v5ToV6),
            new Link(6, ScenarioMigrations::v6ToV7));

    /** The oldest {@code schemaVersion} still read: the first one 4.x builds wrote. */
    public static final int OLDEST_READ = 2;

    private ScenarioMigrations() {}

    /**
     * The document as the current version, plus what was dropped on the way.
     * The input is not modified. {@code fromVersion} is at least {@link
     * #OLDEST_READ}: the caller refuses anything older.
     */
    public static Migrated migrate(Map<String, Object> document, int fromVersion) {
        List<String> warnings = new ArrayList<>();
        Map<String, Object> current = new LinkedHashMap<>(document);
        for (Link link : CHAIN) {
            if (link.from() >= fromVersion) {
                current = link.conversion().apply(current, warnings);
            }
        }
        current.put("schemaVersion", ScenarioBinder.SCHEMA_VERSION);
        return new Migrated(current, List.copyOf(warnings));
    }

    public record Migrated(Map<String, Object> document, List<String> warnings) {}

    /**
     * 3 → 4: {@code contraintes.niveaux} (the level an edition chooses per
     * organisation rule, ADR 0106) joins the file. Nothing to convert: a v3 file
     * names no level, and a rule with none follows the catalogue's own — what
     * every v3 edition scored under. The version is raised all the same, so that
     * a file carrying levels is refused by a reader that does not know them
     * (« format plus récent ») rather than read with them silently dropped.
     */
    static Map<String, Object> v3ToV4(Map<String, Object> document, List<String> warnings) {
        return document;
    }

    /**
     * 5 → 6: the day templates are the templates of the one timeslot generator
     * (ADR 0126), so the {@code journeesTypes:} section is now {@code gabarits:},
     * entry for entry — name, vacations and dates unchanged. A file carrying
     * both keeps {@code gabarits}, and says the other one was dropped.
     */
    static Map<String, Object> v5ToV6(Map<String, Object> document, List<String> warnings) {
        if (!document.containsKey("journeesTypes")) {
            return document;
        }
        Map<String, Object> result = new LinkedHashMap<>();
        document.forEach((key, value) -> {
            if (!"journeesTypes".equals(key)) {
                result.put(key, value);
            } else if (!document.containsKey("gabarits")) {
                result.put("gabarits", value);
            } else {
                warnings.add("La section « journeesTypes » est ignorée : le fichier porte déjà « gabarits », qui la"
                        + " remplace depuis la 4.0.");
            }
        });
        return result;
    }

    /**
     * 6 → 7: {@code couverturePause}, the flag that halved the seats of a meal
     * relay, leaves the model — no rule ever read it. It is dropped from every
     * {@code creneaux} entry and every {@code gabarits[].vacations} entry that
     * carries it, and said once with the number of entries: the file is read, the
     * stand is then staffed at its full headcount on those shifts.
     */
    @SuppressWarnings("unchecked")
    static Map<String, Object> v6ToV7(Map<String, Object> document, List<String> warnings) {
        Map<String, Object> result = new LinkedHashMap<>(document);
        int[] dropped = {0};
        result.computeIfPresent("creneaux", (key, list) -> withoutFlag(list, dropped));
        result.computeIfPresent("gabarits", (key, list) -> {
            if (!(list instanceof List<?> gabarits)) {
                return list;
            }
            List<Object> converted = new ArrayList<>();
            for (Object gabarit : gabarits) {
                if (gabarit instanceof Map<?, ?> map && map.get("vacations") != null) {
                    Map<String, Object> copy = new LinkedHashMap<>((Map<String, Object>) map);
                    copy.put("vacations", withoutFlag(map.get("vacations"), dropped));
                    converted.add(copy);
                } else {
                    converted.add(gabarit);
                }
            }
            return converted;
        });
        if (dropped[0] > 0) {
            warnings.add("La clé « couverturePause » est ignorée sur " + dropped[0] + " créneau(x) ou vacation(s) : le"
                    + " relais repas à effectif réduit n'existe plus depuis la 4.0, le stand y est servi à son effectif"
                    + " plein.");
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    private static Object withoutFlag(Object list, int[] dropped) {
        if (!(list instanceof List<?> entries)) {
            return list;
        }
        List<Object> converted = new ArrayList<>();
        for (Object entry : entries) {
            if (entry instanceof Map<?, ?> map && map.containsKey("couverturePause")) {
                Map<String, Object> copy = new LinkedHashMap<>((Map<String, Object>) map);
                if (Boolean.TRUE.equals(copy.remove("couverturePause"))) {
                    dropped[0]++;
                }
                converted.add(copy);
            } else {
                converted.add(entry);
            }
        }
        return converted;
    }
}
