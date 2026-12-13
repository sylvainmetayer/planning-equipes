package dev.sylvain.planning.solver.batch;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.NiveauCompetence;
import dev.sylvain.planning.domain.NiveauEffort;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.solver.ConstraintCatalog;
import dev.sylvain.planning.solver.ConstraintCatalog.Niveau;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.CodeSource;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.IntSupplier;
import java.util.jar.JarFile;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;

/**
 * Discovers, validates and evaluates the rules of the {@link RuleBatch}es on
 * the classpath. Pure Java: no bean, no configuration.
 */
public final class RuleBatches {

    private static final System.Logger LOG = System.getLogger(RuleBatches.class.getName());

    private static final Pattern CAMEL_CASE = Pattern.compile("[a-z][A-Za-z0-9]*");

    private RuleBatches() {}

    /**
     * The environment variable naming a folder of jars, each carrying batches
     * (experimental). Read from the environment itself, never from the
     * configuration: the application and the worker, which has no CDI
     * container, read it the same way, and must load the same jars.
     */
    public static final String DIRECTORY_VARIABLE = "RULE_BATCHES_DIR";

    /**
     * Every rule of every batch found by the {@link ServiceLoader}, in the
     * order found: those of the classpath, then those of the jars in the folder
     * {@value #DIRECTORY_VARIABLE} names, when it is set.
     *
     * @param reserved the names the catalogue already carries
     * @throws IllegalStateException on a rule with incomplete metadata or a name already taken,
     *     on a folder that cannot be read or holds no jar, and on a jar that carries no batch
     */
    public static List<BatchRule> load(Set<String> reserved) {
        Found found = find(reserved, System.getenv(DIRECTORY_VARIABLE));
        BATCH_OF.set(found.owners());
        FINGERPRINT.set(found.fingerprint());
        return found.rules();
    }

    /** What a search for batches found: the rules, the batch of each, and the sorted {@code batch/rule} entries. */
    record Found(List<BatchRule> rules, Map<String, String> owners, List<String> fingerprint) {}

    /** {@link #load(Set)} with the folder given instead of read, and nothing recorded; blank or {@code null}: the classpath alone. */
    static Found find(Set<String> reserved, String directory) {
        ClassLoader contract = RuleBatch.class.getClassLoader();
        ClassLoader loader = directory == null || directory.isBlank() ? contract : jarsOf(Path.of(directory), contract);
        List<RuleBatch> batches = new ArrayList<>();
        try {
            ServiceLoader.load(RuleBatch.class, loader).forEach(batches::add);
        } catch (ServiceConfigurationError e) {
            throw new IllegalStateException("Un lot de règles n'a pas pu être chargé : " + e.getMessage(), e);
        }
        List<BatchRule> rules = validate(batches, reserved);
        Map<String, String> owners = new HashMap<>();
        List<String> loaded = new ArrayList<>();
        for (RuleBatch batch : batches) {
            String build = build(batch);
            Stream.concat(batch.rules().stream(), batch.personWeekRules().stream())
                    .forEach(rule -> {
                        owners.put(rule.name(), batch.name());
                        loaded.add(batch.name() + "/" + rule.name() + "@" + build);
                    });
        }
        return new Found(rules, Map.copyOf(owners), loaded.stream().sorted().toList());
    }

    private static List<String> providersOf(JarFile file, ZipEntry entry) throws IOException {
        try (var in = file.getInputStream(entry);
                var reader = new java.io.BufferedReader(new java.io.InputStreamReader(in, StandardCharsets.UTF_8))) {
            return reader.lines()
                    .map(line -> line.replaceAll("#.*", "").strip())
                    .filter(line -> !line.isEmpty())
                    .toList();
        }
    }

    private static boolean isVisible(String className, ClassLoader loader) {
        try {
            Class.forName(className, false, loader);
            return true;
        } catch (ClassNotFoundException | LinkageError _) {
            return false;
        }
    }

    /**
     * What tells two builds of a batch apart: the first 12 hex digits of the
     * SHA-256 of the jar it comes from, so that a rule whose function changed
     * under the same names changes the fingerprint. A batch loaded from a
     * folder of classes (tests, a build in place) has no file to digest and
     * reads {@code classes}: two such sides are compared by names alone. So does
     * a batch whose code source is not a readable local file ({@code jar:},
     * {@code jrt:}, a failed read): the fingerprint then falls back to names
     * rather than refusing to start the application, with a warning in the log.
     */
    private static String build(RuleBatch batch) {
        return build(batch.getClass().getProtectionDomain().getCodeSource());
    }

    static String build(CodeSource source) {
        try {
            Path file = source == null ? null : Path.of(source.getLocation().toURI());
            if (file == null || !Files.isRegularFile(file)) {
                return "classes";
            }
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            try (InputStream in = new DigestInputStream(Files.newInputStream(file), sha)) {
                in.transferTo(OutputStream.nullOutputStream());
            }
            return HexFormat.of().formatHex(sha.digest()).substring(0, 12);
        } catch (IOException | URISyntaxException | NoSuchAlgorithmException | RuntimeException e) {
            LOG.log(
                    System.Logger.Level.WARNING,
                    "The jar of a rule batch could not be digested; its fingerprint falls back to its names: "
                            + source.getLocation(),
                    e);
            return "classes";
        }
    }

    /**
     * A loader over every jar of {@code directory}, whose parent sees the
     * contract: a batch reads the views and the catalogue's levels through it.
     * Never closed, on purpose: it lives as long as the process, like the classpath (a dev-mode reload
     * leaks one, the folder being read once per JVM).
     */
    @SuppressWarnings("java:S2095")
    private static ClassLoader jarsOf(Path directory, ClassLoader parent) {
        String where = DIRECTORY_VARIABLE + "=" + directory;
        List<Path> jars;
        try (Stream<Path> files = Files.list(directory)) {
            jars = files.filter(f -> f.getFileName().toString().endsWith(".jar"))
                    .sorted()
                    .toList();
        } catch (IOException | RuntimeException e) {
            throw new IllegalStateException(where + " n'est pas un dossier lisible : " + e, e);
        }
        if (jars.isEmpty()) {
            throw new IllegalStateException(where + " ne contient aucun .jar");
        }
        URL[] urls = new URL[jars.size()];
        Map<String, Path> providers = new HashMap<>();
        for (int i = 0; i < urls.length; i++) {
            Path jar = jars.get(i);
            try (JarFile file = new JarFile(jar.toFile())) {
                String service = "META-INF/services/" + RuleBatch.class.getName();
                ZipEntry entry = file.getEntry(service);
                if (entry == null) {
                    throw new IllegalStateException(where + " : " + jar.getFileName()
                            + " ne porte aucun lot de règles (pas de " + service + ")");
                }
                // The ServiceLoader keeps the first provider of a class name and drops the others
                // without a word: a batch of the folder shadowed by the classpath, or by an earlier jar.
                // (a service file naming one class twice is tolerated by the ServiceLoader)
                for (String provider :
                        providersOf(file, entry).stream().distinct().toList()) {
                    Path other = providers.put(provider, jar);
                    if (other != null || isVisible(provider, parent)) {
                        throw new IllegalStateException(where + " : " + provider + " de " + jar.getFileName()
                                + " est déjà fourni par "
                                + (other != null ? other.getFileName() : "la classpath de l'application"));
                    }
                }
                urls[i] = jar.toUri().toURL();
            } catch (IOException e) {
                throw new IllegalStateException(where + " : " + jar.getFileName() + " est illisible : " + e, e);
            }
        }
        return new URLClassLoader(urls, parent);
    }

    /**
     * What the last {@link #load} found, as sorted {@code batch/rule@build} entries
     * (see {@link #build}):
     * what the application sends with a problem and the worker compares with
     * its own, so that both score with the same rules.
     */
    public static List<String> fingerprint() {
        return FINGERPRINT.get();
    }

    /** The checks of {@link #load}, on batches already in hand. */
    public static List<BatchRule> validate(List<RuleBatch> batches, Set<String> reserved) {
        Map<String, String> owner = new HashMap<>();
        reserved.forEach(name -> owner.put(name, "le catalogue"));
        List<BatchRule> rules = new ArrayList<>();
        for (RuleBatch batch : batches) {
            String batchName = requireText(batch.name(), "d'un lot", "name");
            List<SingleSeatRule> singles = batch.rules();
            List<PersonWeekRule> weeks = batch.personWeekRules();
            if (singles == null || weeks == null) {
                throw new IllegalStateException("Le lot de règles « " + batchName + " » n'a pas de liste de règles");
            }
            for (BatchRule rule :
                    Stream.concat(singles.stream(), weeks.stream()).toList()) {
                String name = checkMetadata(batchName, rule);
                String previous = owner.put(name, "le lot « " + batchName + " »");
                if (previous != null) {
                    throw new IllegalStateException("La règle « " + name + " » est déclarée deux fois : par " + previous
                            + " et par le lot « " + batchName + " »");
                }
                rules.add(rule);
            }
        }
        return List.copyOf(rules);
    }

    private static String checkMetadata(String batch, BatchRule rule) {
        String name = requireText(rule.name(), "d'une règle du lot « " + batch + " »", "name");
        String where = "de la règle « " + name + " » du lot « " + batch + " »";
        if (!CAMEL_CASE.matcher(name).matches()) {
            throw new IllegalStateException("Le nom " + where + " doit être en camelCase");
        }
        if (rule.defaultLevel() == null) {
            throw new IllegalStateException("Le niveau par défaut " + where + " manque");
        }
        String category = requireText(rule.category(), where, "category");
        // A batch may not dress a rule as a rule of law: those categories carry the confirmation
        // before a rule is switched off, and the legal wording of the screens. The catalogue has no
        // closed list of categories, so the refusal reads the name without accents or case: it is
        // one of the protected ones, or it begins with the word « légal » or « sécurité » (« Légale »,
        // « Legal - mineurs » dress up the same way).
        String plain = plain(category);
        if (plain.startsWith("legal")
                || plain.startsWith("securite")
                || ConstraintCatalog.CATEGORIES_PROTEGEES.stream().anyMatch(p -> plain(p).equals(plain))) {
            throw new IllegalStateException("La catégorie " + where + " est la catégorie protégée « " + category
                    + " » : seules les règles du catalogue sont légales ou protégées");
        }
        requireText(rule.descriptionFrench(), where, "descriptionFrench");
        requireText(rule.descriptionEnglish(), where, "descriptionEnglish");
        String shortFr = requireText(rule.shortLabelFrench(), where, "shortLabelFrench");
        String shortEn = requireText(rule.shortLabelEnglish(), where, "shortLabelEnglish");
        if (CAMEL_CASE.matcher(shortFr).matches() || CAMEL_CASE.matcher(shortEn).matches()) {
            throw new IllegalStateException(
                    "Les libellés courts " + where + " doivent être des mots, pas un nom technique");
        }
        if (rule.levelAdjustable() && rule.defaultLevel() == Niveau.SOFT) {
            throw new IllegalStateException(
                    "Le niveau " + where + " est réglable alors qu'il est souple : une préférence l'est par nature");
        }
        return name;
    }

    private static String plain(String text) {
        return Normalizer.normalize(text.strip(), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT);
    }

    private static String requireText(String value, String where, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Le champ " + field + " " + where + " manque");
        }
        return value;
    }

    /**
     * The largest penalty one call may return: a count of breaches, charged at
     * the rule's weight (500 at most) into the soft points the direct engine
     * orders exactly up to 5e8 ({@code IncrementalScore.SOFT_LIMIT}), shared by
     * every soft rule. A rule on one seat is bound by this per call; a rule on a
     * person's seats by this per seat the person holds, so both spend at most
     * {@code MAX_PENALTY x 500} points per seat of the edition: 5e4 x 5 339 seats
     * (gamme-25) is 2.7e8, x 6 480 (extreme-02) 3.2e8, x 2 400 (extreme-04) 1.2e8, all
     * under the 5e8 soft limit, which 10 000 seats reach (the medium limit, 2.3e9,
     * 46 000). Past that a rule at its bound is refused by
     * {@code IncrementalScore.checkRange}, readably, corrupting nothing. A bound of
     * 10 000 would be refused from 100 seats on.
     */
    public static final int MAX_PENALTY = 100;

    /** The batch each loaded rule came from, for the messages; set by {@link #load}. */
    private static final AtomicReference<Map<String, String>> BATCH_OF = new AtomicReference<>(Map.of());

    private static final AtomicReference<List<String>> FINGERPRINT = new AtomicReference<>(List.of());

    /**
     * What {@code rule} charges for {@code animateur} holding {@code poste}: the
     * one call both engines make, so that the rule is written once.
     */
    public static int penalty(SingleSeatRule rule, PosteAffectation poste, Animateur animateur) {
        // The views are built outside the rule's call: a fault of the application there is a bug
        // to report, not a refusal of the batch.
        SeatView seat = seat(poste);
        PersonView person =
                person(animateur, animateur.isMineurOn(poste.getCreneau().getDate()));
        return checked(rule, MAX_PENALTY, () -> rule.penalty(seat, person));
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
        List<SeatView> seats =
                postes.stream().map(RuleBatches::seat).sorted(SEAT_ORDER).toList();
        List<LocalDate> days = eventDays.stream().distinct().sorted().toList();
        return penalty(rule, person(animateur, minorDuringEvent(animateur, days)), seats, days);
    }

    /**
     * The same call on views the caller already holds: {@code seats} sorted by
     * {@link #SEAT_ORDER}, {@code days} ascending and distinct, {@code person}
     * a minor when they are one on a day of the event ({@link #minorDuringEvent}). The direct engine builds the views
     * of every seat once and keeps them; the answer is the one of the
     * overload above on the same seats.
     */
    public static int penalty(PersonWeekRule rule, PersonView person, List<SeatView> seats, List<LocalDate> days) {
        // the budget of the seats it reads: MAX_PENALTY per seat held, as a rule on one seat has per call
        return checked(rule, MAX_PENALTY * seats.size(), () -> rule.penalty(person, seats, days));
    }

    /** The order a rule on a person's seats reads them in: date, start, end, then seat id. */
    public static final Comparator<SeatView> SEAT_ORDER = Comparator.comparing(SeatView::date)
            .thenComparing(SeatView::start)
            .thenComparing(SeatView::end)
            .thenComparing(SeatView::seatId);

    /** A rule's answer, or an error naming the rule and its batch when it throws or answers out of range. */
    private static int checked(BatchRule rule, int max, IntSupplier call) {
        int n;
        try {
            n = call.getAsInt();
        } catch (RuntimeException | LinkageError | StackOverflowError e) {
            // A jar missing a dependency, built against another contract, or recursing without end
            // throws an Error: caught here too, or it would escape the job and hold the queue.
            // Only the class of the exception reaches the sentence, which a screen and the job
            // show: its message is the batch's own text, which may name anything; the server log
            // keeps it whole.
            LOG.log(System.Logger.Level.WARNING, where(rule) + " a échoué", e);
            throw new RuleBatchFailure(
                    where(rule) + " a échoué (" + e.getClass().getSimpleName() + ")", e);
        }
        if (n < 0 || n > max) {
            throw new RuleBatchFailure(
                    where(rule) + " a rendu " + n + ", hors de 0.." + max + " (un nombre de manquements, au plus "
                            + MAX_PENALTY + " par poste lu)",
                    null);
        }
        return n;
    }

    private static String where(BatchRule rule) {
        return "La règle « " + rule.name() + " » du lot « " + BATCH_OF.get().getOrDefault(rule.name(), "?") + " »";
    }

    /** The read-only view of a seat; it does not depend on who holds it. */
    public static SeatView seat(PosteAffectation poste) {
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

    /** The view of a person; {@code minor} is decided by the caller, on the date or dates its form calls for. */
    public static PersonView person(Animateur animateur, boolean minor) {
        Map<String, NiveauCompetence> skills = Map.copyOf(animateur.getCompetences());
        return new PersonView(skills, animateur.isPolyvalent(), minor);
    }

    /** A minor on at least one day of the event: what a rule on a person's seats reads, whatever the seats held. */
    public static boolean minorDuringEvent(Animateur animateur, Collection<LocalDate> eventDays) {
        return eventDays.stream().anyMatch(animateur::isMineurOn);
    }
}
