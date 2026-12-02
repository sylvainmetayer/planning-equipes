package dev.sylvain.planning;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.solver.ConstraintCatalog;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * What the documentation enumerates, checked against what the code declares.
 *
 * <p>Issue #392 measured the drift: {@code api.md} cited three endpoints
 * that do not exist, {@code AGENTS.md} listed 31 of the 48 routes and
 * {@code site/src/docs/comprendre/pourquoi-ces-regles.md} named 13 of the 40 constraints — and the
 * repository had already proved its own theorem, <em>only the tested rule
 * survives</em>. Each test here holds one enumeration, in the direction that
 * costs nothing to keep: a cited path must exist (the reverse — every path
 * cited — is what the OpenAPI contract is for), every route must be listed,
 * and the constraints table is generated from the catalogue so it cannot be
 * wrong, only stale, and stale fails.</p>
 */
class DocumentationStructuralTest {

    private static final Path COMPRENDRE = Path.of("site/src/docs/comprendre");
    private static final Path AGENTS_MD = Path.of("src/main/webui/AGENTS.md");
    private static final Path CONTRAINTES_MD = Path.of("site/src/docs/comprendre/pourquoi-ces-regles.md");
    private static final Path RESOURCES = Path.of("src/main/java/dev/sylvain/planning/api");
    private static final Path ROUTES_TS = Path.of("src/main/webui/src/app/app.routes.ts");

    /** {@code quarkus.rest.path} — every resource path hangs under it. */
    private static final String ROOT = "/api";

    /* ------------------------------ api pages ------------------------------ */

    /**
     * A cited endpoint exists. the {@code api-*.md} pages of {@code site/src/docs/comprendre/} are the narrated reading of
     * the API (rule 5 of AGENTS.md: the contract is the OpenAPI), so it need
     * not cite everything — but what it cites must be real, otherwise a reader
     * follows it to a 404.
     */
    @Test
    void everyEndpointCitedInApiMdExists() throws IOException {
        Set<String> declarees = declaredRoutes();
        Set<String> inexistantes = new TreeSet<>();
        for (String[] citation : citations(apiPages())) {
            if (!declarees.contains(citation[0] + " " + normalise(citation[1]))) {
                inexistantes.add(citation[0] + " " + citation[1]);
            }
        }
        assertThat(inexistantes)
                .as(
                        "endpoints cited in site/src/docs/comprendre/api-*.md that no resource declares — a typo, a renamed route, "
                                + "or shorthand like `PUT /api/stands` for `PUT /api/stands/{id}`")
                .isEmpty();
    }

    /** The text of every {@code api-*.md} page, the ones that narrate the HTTP contract. */
    private static String apiPages() throws IOException {
        StringBuilder text = new StringBuilder();
        try (Stream<Path> pages = Files.list(COMPRENDRE)) {
            for (Path page : pages.filter(p -> p.getFileName().toString().matches("api-.*\\.md"))
                    .sorted()
                    .toList()) {
                text.append(Files.readString(page, StandardCharsets.UTF_8)).append('\n');
            }
        }
        return text.toString();
    }

    /**
     * Every « verb path » the document cites, whatever the markdown around it:
     * one inline span, the verb and the path in two spans, a table row, a
     * fenced block, or a citation cut by a line break. Backticks, pipes and
     * newlines are flattened first — the first version of this check wanted
     * both in one span, and `PUT` … `/api/stands`, split over two lines, was
     * exactly the shorthand it existed to catch.
     */
    static List<String[]> citations(String markdown) {
        String flat = markdown.replaceAll("[`|\\r\\n]", " ");
        Pattern citation = Pattern.compile("\\b(GET|POST|PUT|DELETE|PATCH)\\s+(/api/[^\\s?,;)]+)");
        Matcher matcher = citation.matcher(flat);
        List<String[]> found = new ArrayList<>();
        while (matcher.find()) {
            String path = matcher.group(2);
            while (path.endsWith(".") || path.endsWith(":")) {
                path = path.substring(0, path.length() - 1);
            }
            found.add(new String[] {matcher.group(1), path});
        }
        return found;
    }

    @Test
    void aCitationSplitOverTwoSpansOrTwoLinesIsStillRead() {
        String markdown = """
                `POST` et `PUT
                /api/stands` répondent `400`.

                | `GET` | `/api/animateurs/import-csv/exemple` | Rend le CSV |

                ```
                DELETE /api/creneaux/{id}
                ```
                """;

        assertThat(citations(markdown))
                .extracting(c -> c[0] + " " + c[1])
                .containsExactly(
                        "PUT /api/stands", "GET /api/animateurs/import-csv/exemple", "DELETE /api/creneaux/{id}");
    }

    /**
     * Verb + path of every JAX-RS method, read off the sources: the class
     * {@code @Path} joined to the method's, placeholders neutralised.
     */
    static Set<String> declaredRoutes() throws IOException {
        Set<String> routes = new TreeSet<>();
        try (Stream<Path> files = Files.list(RESOURCES)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                routes.addAll(routesOf(Files.readString(file, StandardCharsets.UTF_8)));
            }
        }
        return routes;
    }

    /**
     * The class-level annotation sits in column 0, a method's is indented;
     * both may be written fully qualified ({@code @jakarta.ws.rs.Path}), which
     * a resource does when it also imports {@code java.nio.file.Path}. Missing
     * that form once registered {@code GET /api/planning/export}, a route that
     * does not exist, and lost {@code /pdf/global}, which does.
     */
    static Set<String> routesOf(String source) {
        Pattern classPath = Pattern.compile("^@(?:jakarta\\.ws\\.rs\\.)?Path\\(\"([^\"]*)\"\\)", Pattern.MULTILINE);
        Pattern verbe = Pattern.compile("^\\s*@(?:jakarta\\.ws\\.rs\\.)?(GET|POST|PUT|DELETE|PATCH)\\b");
        Pattern methodPath = Pattern.compile("^\\s+@(?:jakarta\\.ws\\.rs\\.)?Path\\(\"([^\"]*)\"\\)");
        Pattern declaration = Pattern.compile("^\\s*(public|protected|private)?\\s*[\\w.<>,\\[\\] ]+\\s+\\w+\\s*\\(");
        Set<String> routes = new TreeSet<>();
        Matcher racine = classPath.matcher(source);
        if (!racine.find()) {
            return routes;
        }
        String base = racine.group(1);
        String verb = null;
        String chemin = "";
        for (String line : source.split("\n")) {
            Matcher v = verbe.matcher(line);
            if (v.find()) {
                verb = v.group(1);
                continue;
            }
            Matcher p = methodPath.matcher(line);
            if (p.find()) {
                chemin = p.group(1);
                continue;
            }
            if (verb != null && declaration.matcher(line).find()) {
                routes.add(verb + " " + normalise(ROOT + "/" + base + "/" + chemin));
                verb = null;
                chemin = "";
            }
        }
        return routes;
    }

    @Test
    void aFullyQualifiedPathAnnotationDeclaresItsRoute() {
        String source = """
                @Path("/planning/export")
                public class PlanningExportResource {
                    @GET
                    @jakarta.ws.rs.Path("/pdf/global")
                    public Response pdfGlobal() {
                        return null;
                    }

                    @jakarta.ws.rs.GET
                    @Path("/ics/all")
                    public Response icsAll() {
                        return null;
                    }
                }
                """;

        assertThat(routesOf(source))
                .containsExactly("GET /api/planning/export/ics/all", "GET /api/planning/export/pdf/global");
    }

    /** Placeholders neutralised, slashes collapsed, no trailing slash: what makes two spellings the same route. */
    static String normalise(String path) {
        String normalised = path.replaceAll("\\{[^}]*\\}", "{}").replaceAll("/+", "/");
        return normalised.length() > 1 && normalised.endsWith("/")
                ? normalised.substring(0, normalised.length() - 1)
                : normalised;
    }

    /* ------------------------ .git-blame-ignore-revs ---------------------- */

    /**
     * Every revision listed is a full SHA. `git blame` refuses a short one
     * loudly, and ignores an unknown full one silently — which is how a
     * branch SHA, replaced by the rebase that merged it, would put the
     * reformatting back on every line's blame without a word (#467). This
     * holds the form; `.github/scripts/check-blame-ignore-revs.sh`, run
     * where the clone has its history, holds that each one is an ancestor.
     */
    @Test
    void everyIgnoredRevisionIsAFullSha() throws IOException {
        List<String> malformees = new ArrayList<>();
        for (String line : Files.readAllLines(Path.of(".git-blame-ignore-revs"), StandardCharsets.UTF_8)) {
            String nue = line.trim();
            if (nue.isEmpty() || nue.startsWith("#")) {
                continue;
            }
            if (!nue.matches("[0-9a-f]{40}")) {
                malformees.add(nue);
            }
        }
        assertThat(malformees)
                .as("lines of .git-blame-ignore-revs that are not a full 40-character SHA")
                .isEmpty();
    }

    /* ---------------------------- docs/decisions --------------------------- */

    private static final Path DECISIONS = Path.of("docs/decisions");

    /**
     * {@code #123} written in prose: not a Markdown anchor ({@code ](#…)}), not
     * an {@code href="#…"}, not an HTML entity ({@code &#123;}), not the
     * fragment of a URL, not a hex colour ({@code #123abc} runs on past the
     * digits). Code — fenced blocks and inline spans — is not prose and is
     * skipped before this runs, which is what keeps {@code `#333`} out.
     */
    private static final Pattern ISSUE_REFERENCE = Pattern.compile("(?<!\\]\\()(?<![\\w&/\"'])#\\d+\\b");

    /** An inline code span, removed from a line before it is scanned. */
    private static final Pattern CODE_SPAN = Pattern.compile("`[^`]*`");

    /**
     * No decision record cites an issue (rule 6 of AGENTS.md): the records are
     * published, the backlog they would point at is not, so a reference is a
     * dead link to a reader and a leak of what the backlog holds. What the
     * issue named is written out instead.
     */
    @Test
    void noDecisionRecordCitesAnIssue() throws IOException {
        List<String> references = new ArrayList<>();
        try (Stream<Path> files = Files.list(DECISIONS)) {
            for (Path file :
                    files.filter(f -> f.toString().endsWith(".md")).sorted().toList()) {
                List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
                boolean inFence = false;
                for (int i = 0; i < lines.size(); i++) {
                    if (lines.get(i).strip().startsWith("```")) {
                        inFence = !inFence;
                        continue;
                    }
                    if (inFence) {
                        continue;
                    }
                    for (String reference : issueReferences(lines.get(i))) {
                        references.add(file + ":" + (i + 1) + " " + reference);
                    }
                }
            }
        }
        assertThat(references)
                .as("issue references in docs/decisions — write out what the issue named instead")
                .isEmpty();
    }

    /**
     * Two records never share a number. Two branches both taking the next one
     * is the usual way it happens; {@code check-reserved-numbers.sh} refuses
     * the second branch against its base, this holds the tree once both landed.
     */
    @Test
    void noTwoDecisionRecordsShareANumber() throws IOException {
        Map<String, List<String>> byNumber;
        try (Stream<Path> files = Files.list(DECISIONS)) {
            byNumber = files.map(f -> f.getFileName().toString())
                    .filter(name -> name.matches("\\d{4}-.*\\.md"))
                    .sorted()
                    .collect(Collectors.groupingBy(name -> name.substring(0, 4), TreeMap::new, Collectors.toList()));
        }
        assertThat(byNumber.values().stream().filter(names -> names.size() > 1).toList())
                .as("decision records sharing a number — the one merged last renumbers")
                .isEmpty();
    }

    @Test
    void anIssueReferenceIsToldFromAnAnchorAnEntityAndAColour() {
        assertThat(issueReferences("refusé (#123), puis issue #45 et #6.")).containsExactly("#123", "#45", "#6");
        assertThat(issueReferences("voir [la section](#2-contexte), &#160; et `#1f2a3b`"))
                .isEmpty();
        assertThat(issueReferences("https://example.org/page#12 et C#")).isEmpty();
        assertThat(issueReferences("<a href=\"#12\">, `#000` et `#333333`")).isEmpty();
    }

    static List<String> issueReferences(String line) {
        List<String> references = new ArrayList<>();
        Matcher matcher = ISSUE_REFERENCE.matcher(CODE_SPAN.matcher(line).replaceAll(""));
        while (matcher.find()) {
            references.add(matcher.group());
        }
        return references;
    }

    /* ------------------------------ AGENTS.md ----------------------------- */

    /**
     * "One route = one page = one block", and the frontend's directory-scoped
     * memory file ({@code src/main/webui/AGENTS.md}, where the Frontend section
     * of the root file moved) lists the routes — all of them, since the list
     * is what a reader uses to find the page behind a screen. Seventeen were
     * missing when #392 counted.
     */
    @Test
    void everyFrontendRouteIsListedInAgentsMd() throws IOException {
        String agents = Files.readString(AGENTS_MD, StandardCharsets.UTF_8);
        List<String> absentes = new ArrayList<>();
        for (String route : frontendRoutes(Files.readString(ROUTES_TS, StandardCharsets.UTF_8))) {
            if (!agents.contains("`" + route + "`")) {
                absentes.add(route);
            }
        }
        assertThat(absentes)
                .as("routes of app.routes.ts that src/main/webui/AGENTS.md does not list as `/route`")
                .isEmpty();
    }

    /**
     * Every `path:` of the routes file, a child prefixed by its parent. Read
     * flat, the four screens of the espace animateur asked for `/echanges`,
     * `/disponibilites` and `/aide` — which the admin routes of the same
     * name already satisfied — and were never listed. The file is
     * prettier-formatted: `children: [` opens at one indentation, its `]`
     * closes at the same one.
     */
    static List<String> frontendRoutes(String routesTs) {
        Pattern path = Pattern.compile("path: '([^']*)'");
        List<String> routes = new ArrayList<>();
        Deque<String> parents = new ArrayDeque<>();
        Deque<Integer> indents = new ArrayDeque<>();
        String dernier = null;
        for (String line : routesTs.split("\n")) {
            int indent = line.length() - line.stripLeading().length();
            if (!indents.isEmpty() && line.trim().startsWith("]") && indent == indents.peek()) {
                indents.pop();
                parents.pop();
            }
            Matcher matcher = path.matcher(line);
            if (matcher.find()) {
                dernier = matcher.group(1);
                if (dernier.equals("**")) {
                    continue;
                }
                StringBuilder route = new StringBuilder();
                for (var it = parents.descendingIterator(); it.hasNext(); ) {
                    String parent = it.next();
                    if (!parent.isEmpty()) {
                        route.append('/').append(parent);
                    }
                }
                if (!dernier.isEmpty()) {
                    route.append('/').append(dernier);
                }
                // A parent with an '' child is one route, listed once.
                if (!route.isEmpty() && !routes.contains(route.toString())) {
                    routes.add(route.toString());
                }
            }
            if (line.contains("children: [")) {
                indents.push(indent);
                parents.push(dernier);
            }
        }
        return routes;
    }

    @Test
    void aChildRouteIsListedUnderItsParent() {
        String routes = """
                export const routes = [
                  {
                    path: 'animateur/:jeton',
                    children: [
                      { path: '', loadComponent: () => a },
                      { path: 'echanges', loadComponent: () => b },
                    ],
                  },
                  {
                    path: '',
                    children: [
                      { path: 'echanges', loadComponent: () => c },
                      { path: '**', redirectTo: '' },
                    ],
                  },
                ];
                """;

        assertThat(frontendRoutes(routes))
                .containsExactly("/animateur/:jeton", "/animateur/:jeton/echanges", "/echanges");
    }

    /* ----------------------------- constraints table ----------------------------- */

    private static final String DEBUT = "<!-- catalogue:debut -->";
    private static final String FIN = "<!-- catalogue:fin -->";

    /**
     * The table of constraints in {@code site/src/docs/comprendre/pourquoi-ces-regles.md} is the catalogue,
     * rendered — kept between two markers so the prose around it stays
     * hand-written. When it is stale the failure prints the block to paste.
     */
    @Test
    void theConstraintsTableIsTheCatalogueRendered() throws IOException {
        String doc = Files.readString(CONTRAINTES_MD, StandardCharsets.UTF_8);
        int debut = doc.indexOf(DEBUT);
        int fin = doc.indexOf(FIN);
        assertThat(debut)
                .as("marker %s in site/src/docs/comprendre/pourquoi-ces-regles.md", DEBUT)
                .isNotNegative();
        assertThat(fin)
                .as("marker %s in site/src/docs/comprendre/pourquoi-ces-regles.md", FIN)
                .isGreaterThan(debut);

        String attendu = tableau();
        String actuel = doc.substring(debut + DEBUT.length(), fin).strip();
        assertThat(actuel)
                .as(
                        "the constraints table of site/src/docs/comprendre/pourquoi-ces-regles.md is not the catalogue any more. "
                                + "Replace what stands between the markers with:\n\n" + attendu + "\n")
                .isEqualTo(attendu);
    }

    private static final Path CONTRAINTES_MD_EN = Path.of("site/src/docs-en/build/why-these-rules.md");

    /**
     * The catalogue carries no English, so the twin's table is translated by
     * hand: it cannot be compared word for word, but it lists the same rules,
     * in the same order, at the same level — a rule added to the catalogue
     * without its English row fails here.
     */
    @Test
    void theEnglishConstraintsTableListsTheCatalogueRules() throws IOException {
        String doc = Files.readString(CONTRAINTES_MD_EN, StandardCharsets.UTF_8);
        int debut = doc.indexOf(DEBUT);
        int fin = doc.indexOf(FIN);
        assertThat(debut).as("marker %s in %s", DEBUT, CONTRAINTES_MD_EN).isNotNegative();
        assertThat(fin).as("marker %s in %s", FIN, CONTRAINTES_MD_EN).isGreaterThan(debut);

        List<String> actuel = doc.substring(debut + DEBUT.length(), fin)
                .strip()
                .lines()
                .skip(2)
                .map(line -> line.split(" \\| ", 3))
                .map(cells -> cells[0].replace("| ", "") + " " + cells[1])
                .toList();
        List<String> attendu = shippedDefinitions().stream()
                .map(definition -> "`" + definition.name() + "` " + definition.niveau())
                .toList();
        assertThat(actuel)
                .as("rule names and levels of the table in %s, against the catalogue", CONTRAINTES_MD_EN)
                .containsExactlyElementsOf(attendu);
    }

    /** The rules the product ships: the catalogue less the rules of a batch (ADR 0145), which the pages do not describe. */
    private static List<ConstraintCatalog.ConstraintDefinition> shippedDefinitions() {
        return ConstraintCatalog.definitions().stream()
                .filter(definition -> ConstraintCatalog.batchRules().stream()
                        .noneMatch(rule -> rule.name().equals(definition.name())))
                .toList();
    }

    private static String tableau() {
        String lignes = shippedDefinitions().stream()
                .map(definition ->
                        "| `" + definition.name() + "` | " + definition.niveau() + " | " + definition.categorie()
                                + " | " + definition.description().replace("|", "\\|") + " |")
                .collect(Collectors.joining("\n"));
        return "| Contrainte | Niveau | Catégorie | Ce qu'elle dit |\n|---|---|---|---|\n" + lignes;
    }

    /* ----------------------- variables-environnement.md ----------------------- */

    private static final Path VARIABLES_MD = Path.of("site/src/docs/installer/variables-environnement.md");
    private static final Path VARIABLES_MD_EN = Path.of("site/src/docs-en/install/environment-variables.md");
    private static final Path PROPERTIES = Path.of("src/main/resources/application.properties");
    private static final Path DOCS = Path.of("docs");
    private static final Path SITE_DOCS = Path.of("site/src/docs");

    /** A placeholder of a property value, {@code ${NAME:default}}: the environment variable it reads. */
    private static final Pattern ENVIRONMENT_VARIABLE = Pattern.compile("\\$\\{([A-Z][A-Z0-9_]*):");

    /**
     * Every variable {@code application.properties} reads is in the inventory
     * of {@code site/src/docs/installer/variables-environnement.md}: the page claims to be complete,
     * and a variable added to the configuration without a line there is the
     * drift that made the README's own table incomplete.
     */
    @Test
    void everyEnvironmentVariableOfTheConfigurationIsDocumented() throws IOException {
        // The French page and its English twin each claim to be complete
        for (Path file : List.of(VARIABLES_MD, VARIABLES_MD_EN)) {
            String page = Files.readString(file, StandardCharsets.UTF_8);
            Set<String> missing = new TreeSet<>();
            for (String line : Files.readAllLines(PROPERTIES, StandardCharsets.UTF_8)) {
                if (line.startsWith("#")) {
                    continue;
                }
                Matcher m = ENVIRONMENT_VARIABLE.matcher(line);
                while (m.find()) {
                    if (!page.contains("`" + m.group(1) + "`")) {
                        missing.add(m.group(1));
                    }
                }
            }
            assertThat(missing)
                    .as("variables read by application.properties and absent from " + file)
                    .isEmpty();
        }
    }

    /**
     * Every French page of {@code site/src/docs/} has an English twin in {@code site/src/docs-en/}
     * (its front matter names the French page in {@code twin:}), and every English page names
     * a French page that exists. The site build holds the same thing, and the shape of each pair;
     * this one runs where the backend tests run. The generated licence inventory is not translated.
     */
    @Test
    void everyFrenchPageHasItsEnglishTwin() throws IOException {
        Pattern twin = Pattern.compile("\\A---\\n(?:.*\\n)*?twin: *(\\S+)\\n(?:.*\\n)*?---\\n");
        Set<String> french = new TreeSet<>();
        try (Stream<Path> files = Files.walk(SITE_DOCS)) {
            files.filter(f -> f.toString().endsWith(".md") && !isSection(f))
                    .forEach(f -> french.add(SITE_DOCS.relativize(f).toString().replaceAll("\\.md$", "")));
        }
        Set<String> twinned = new TreeSet<>();
        Set<String> problems = new TreeSet<>();
        try (Stream<Path> files = Files.walk(Path.of("site/src/docs-en"))) {
            for (Path f : files.filter(p -> p.toString().endsWith(".md") && !isSection(p))
                    .toList()) {
                Matcher m = twin.matcher(Files.readString(f, StandardCharsets.UTF_8));
                if (!m.find()) {
                    problems.add(f + " has no `twin:` in its front matter");
                } else if (!french.contains(m.group(1))) {
                    problems.add(f + " names " + m.group(1) + ", which is not a French page");
                } else if (!twinned.add(m.group(1))) {
                    problems.add(f + ": " + m.group(1) + " already has a twin");
                }
            }
        }
        for (String page : french) {
            if (!twinned.contains(page)) {
                problems.add(page + " has no English twin in site/src/docs-en/");
            }
        }
        assertThat(problems).as("French pages and their English twins").isEmpty();
    }

    /**
     * A section of a page rather than a page: a file of the folder {@code x/} that sits next to
     * {@code x.md}, which the site appends to that page (in the order of its {@code ordre:}).
     */
    private static boolean isSection(Path file) {
        Path folder = file.getParent();
        return Files.exists(folder.resolveSibling(folder.getFileName() + ".md"));
    }

    /** « 42 règles », « 39 rules »: a count of the catalogue written out, across a line break too. */
    private static final Pattern RULE_COUNT = Pattern.compile("\\b\\d+\\s+(?:\\*\\s+)?(?:règles|rules)\\b(?! a11y)");

    /**
     * No page, memory file or javadoc writes the number of rules of the catalogue out: it was
     * 39 in one place, 40 in another and 46 in a third, each true the day it was written. A page
     * writes {@code {{ regles.total }}}, which the site counts from the catalogue table; the code
     * and {@code AGENTS.md} say « every rule of the catalogue ». The rules of {@code angular-eslint}
     * are not the catalogue's.
     */
    @Test
    void noRuleCountIsWrittenOut() throws IOException {
        List<Path> roots = List.of(
                SITE_DOCS, Path.of("site/src/docs-en"), Path.of("AGENTS.md"), AGENTS_MD, Path.of("src/main/java"));
        List<String> found = new ArrayList<>();
        for (Path root : roots) {
            try (Stream<Path> files = Files.walk(root)) {
                for (Path file : files.filter(f -> f.toString().matches(".*\\.(md|java)$"))
                        .sorted()
                        .toList()) {
                    Matcher m = RULE_COUNT.matcher(Files.readString(file, StandardCharsets.UTF_8));
                    while (m.find()) {
                        found.add(file + ": « " + m.group().replaceAll("\\s+", " ") + " »");
                    }
                }
            }
        }
        assertThat(found)
                .as("a number of rules written out — for the catalogue, write {{ regles.total }} in a page "
                        + "of the site, or « every rule of the catalogue »; any other count, in words "
                        + "(« deux règles »)")
                .isEmpty();
    }

    @Test
    void aRuleCountIsFoundAcrossALineBreakAndTheLintRulesAreNot() {
        assertThat(RULE_COUNT.matcher("les 39 règles sont").find()).isTrue();
        assertThat(RULE_COUNT.matcher("the 46\n * rules as").find()).isTrue();
        assertThat(RULE_COUNT.matcher("les {{ regles.total }} règles").find()).isFalse();
        assertThat(RULE_COUNT.matcher("12 règles a11y d'angular-eslint").find()).isFalse();
    }

    /**
     * The index of {@code docs/decisions/README.md} is one row per record, in the order of the
     * numbers, and ends the file: a new record adds its row at the end, {@code .gitattributes}
     * merges the file as a union of lines, and this puts the order back after one — two branches
     * that both change a row leave two rows of one number, refused here.
     */
    @Test
    void theDecisionIndexIsOneRowPerRecordInNumberOrder() throws IOException {
        String readme = Files.readString(DECISIONS.resolve("README.md"), StandardCharsets.UTF_8);
        List<String> lines = readme.lines().toList();
        int header = lines.indexOf("| --- | --- | --- |");
        assertThat(header).as("the header of the index table").isPositive();
        List<String> rows = lines.subList(header + 1, lines.size());
        assertThat(rows).as("the index table ends the file, one row per line").allMatch(l -> l.startsWith("| ["));
        assertThat(readme).endsWith("\n").doesNotEndWith("\n\n");
        List<Integer> numbers =
                rows.stream().map(l -> Integer.valueOf(l.substring(3, 7))).toList();
        assertThat(numbers)
                .as("numbers of the index rows")
                .isSortedAccordingTo(Integer::compare)
                .doesNotHaveDuplicates();
        Set<Integer> records;
        try (Stream<Path> files = Files.list(DECISIONS)) {
            records = files.map(f -> f.getFileName().toString())
                    .filter(name -> name.matches("\\d{4}-.*\\.md"))
                    .map(name -> Integer.valueOf(name.substring(0, 4)))
                    .collect(Collectors.toCollection(TreeSet::new));
        }
        assertThat(new TreeSet<>(numbers))
                .as("every record has its row, every row its record")
                .isEqualTo(records);
    }

    /**
     * Every page of {@code site/src/docs/<part>/} is listed in the front matter
     * ({@code docs:}) of its part's {@code index.md}: the site builds the part's
     * guide list and the previous/next links from that list, and refuses a page
     * missing from it. This holds the same thing without a build, where the
     * backend tests run — and the other direction, a name listed that has no
     * page. The licence inventory is generated and lives in {@code docs/}: the
     * hosting part still lists it.
     */
    @Test
    void everyPageIsListedInTheIndexOfItsPart() throws IOException {
        Set<String> problems = new TreeSet<>();
        for (String part : List.of("regles", "installer", "comprendre")) {
            Path dir = SITE_DOCS.resolve(part);
            String index = Files.readString(dir.resolve("index.md"), StandardCharsets.UTF_8);
            Matcher front =
                    Pattern.compile("\\A---\\n(.*?)\\n---\\n", Pattern.DOTALL).matcher(index);
            assertThat(front.find()).as(part + "/index.md has a front matter").isTrue();
            Set<String> listed = new TreeSet<>();
            Matcher list = Pattern.compile("(?s)docs:\\s*(\\[.*?]|(?:\\n\\s*-\\s*[\\w-]+)+)")
                    .matcher(front.group(1));
            assertThat(list.find())
                    .as(part + "/index.md lists its pages in `docs:`")
                    .isTrue();
            Matcher name = Pattern.compile("[a-z][a-z0-9-]*").matcher(list.group(1));
            while (name.find()) {
                listed.add(name.group());
            }
            Set<String> present = new TreeSet<>();
            try (Stream<Path> files = Files.list(dir)) {
                files.map(f -> f.getFileName().toString())
                        .filter(f -> f.endsWith(".md") && !f.equals("index.md"))
                        .forEach(f -> present.add(f.substring(0, f.length() - 3)));
            }
            if (part.equals("installer")) {
                assertThat(Files.exists(DOCS.resolve("licences-tierces.md"))).isTrue();
                present.add("licences-tierces");
            }
            for (String page : present) {
                if (!listed.contains(page)) {
                    problems.add(part + "/" + page + " is not listed in " + part + "/index.md");
                }
            }
            for (String page : listed) {
                if (!present.contains(page)) {
                    problems.add(part + "/index.md lists " + page + ", which does not exist");
                }
            }
        }
        assertThat(problems)
                .as("pages and the `docs:` list of their part's index.md must agree")
                .isEmpty();
    }
}
