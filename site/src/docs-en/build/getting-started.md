---
twin: comprendre/demarrer
---
# Running the application locally and following the screen conventions

> **In short**
>
> - Installing the toolchain, running the backend and frontend with hot reload, then adding or changing a screen text without breaking translation or accessibility.
> - Read it before your first change: in dev, an F5 or a deep link on `:8080` returns 404 (open `:4200`), and mails really go out to `localhost:1025`.
> - Rule: every new string has its id and its English translation in `messages.en.json`, checked by `npm run i18n-check`, and `$localize` is never called at module level.

You will know how to install the toolchain, start the backend and the frontend with hot reload, avoid the traps of the development environment, then add or change a screen text without breaking the translation or accessibility.

## Setting up the environment

`mise install` reads `mise.toml` and installs Java 25 (Temurin), Maven and Node 26. You also need a container runtime: PostgreSQL and the Quarkus dev services require one. Node is needed only to work directly on the frontend, since Quinoa downloads its own during the build.

```bash
./mvnw quarkus:dev                     # backend + frontend, hot reload, :8080
./mvnw test                            # unit and integration tests, without the slow scenarios
./mvnw verify -DskipITs=false          # including the *IT (skipITs is true by default)
cd src/main/webui && npm test          # Vitest
```

`quarkus:dev` is enough: Quinoa starts `ng serve` and proxies it. The frontend is disabled under the `%test` profile. The local account is `admin` / `admin`.

### The C2 compiler stays on

By default, Quarkus dev mode stops the JVM at the C1 compiler (`-XX:TieredStopAtLevel=1`) to start faster. The solver then runs two to four times slower than in the packaged application, and a timed solve in dev measures dev mode, not the solver. The `forceC2` property in `pom.xml` is therefore `true`. To get a fast startup back during a session that launches no solve: `./mvnw quarkus:dev -DforceC2=false`.

### JDK 25 warnings

JDK 25 restricts native access (JEP 472) and flags `sun.misc.Unsafe` (JEP 498). Both sources are dealt with: `.mvn/jvm.config` silences what the Maven wrapper embeds (jansi, guava), and `--enable-native-access=ALL-UNNAMED` is in the `jvm.args` of `pom.xml` because the interactive console of `quarkus:dev` loads JNA. The production image carries no JVM flag.

## Local environment variables

`mise.toml` carries the variables everyone shares (`MAIL_ADMIN`). Those that depend on the machine go in `mise.local.toml`, at the root: mise loads it on top and `.gitignore` excludes it, so it is the only place to write a value that must not reach a public repository. Example to see the `/mentions-legales` page filled in (the notices are set by `LEGAL_MENTIONS`, described in [the environment variables](../installer/variables-environnement.md) and in [the legal notice](../installer/mentions-legales.md)):

```toml
[env]
LEGAL_MENTIONS = """\
editeur=Association Les Bénévoles du Jeu, 12 rue des Pions, 79000 Niort, RNA W791234567;\
directeur-publication=Camille Exemple, présidente;\
hebergeur=Hébergeur Fictif SAS, 1 avenue des Serveurs, 75000 Paris;\
contact=planning@exemple.invalid;\
responsable-traitement=Association Les Bénévoles du Jeu, représentée par sa présidente;\
base-legale=Exécution du contrat de bénévolat et intérêt légitime de l'organisateur (art. 6.1.b et 6.1.f RGPD);\
conservation=Jusqu'au 31 décembre de l'année suivant l'édition, puis suppression"""
```

A `quarkus:dev` that is already running does not reread the environment: restart it. The rest of the variables is in [running the instance](../installer/exploitation.md).

## Two traps of dev mode

**An F5 or a deep link on `:8080` returns 404.** Quinoa removes the `Accept` header from its requests to `ng serve` ([upstream bug #666](https://github.com/quarkiverse/quarkus-quinoa/issues/666)), which disables Angular CLI's SPA fallback. Production is not affected. Open `:4200` directly: `proxy.conf.json` redirects `/api/*` there to `:8080`.

**Mails really are sent**, to `localhost:1025`. `docker compose up mailpit` provides the sink and its interface on `:8025`. Only the test profile mocks unconditionally; `MAIL_MOCK=true` restores the mock elsewhere.

## Metrics locally

Prometheus metrics are on a second port, the management interface: `http://localhost:9000/q/metrics` in dev. The detail of what is measured is in [observability](../installer/observabilite.md).

## Files generated before each build

Two frontend files are not in the repository. `npm run generate` writes them, and `prestart`, `prebuild`, `prewatch`, `pretest` and `i18n-check` already call it: there is nothing to run by hand.

| File | Script | Content |
| --- | --- | --- |
| `src/app/version.ts` | `scripts/generate-version.js` | `APP_VERSION`: the exact tag if there is one, otherwise the short SHA ([versions and releases](../installer/versioning.md)) |
| `src/app/pages/nouveautes/news-data.ts` | `scripts/generate-news.js` | the git history (commit subject, date, version tag) that the What's new screen displays |

Both are in `.gitignore`, and `news-data.ts` also in `.prettierignore`: `JSON.stringify` writes it, a reformatting would not survive the next regeneration.

A shallow clone shortens the What's new screen, and a tree without `.git` leaves it empty and says so. For the same reason, `docker-ghcr.yml`, which builds the published image, uses `fetch-depth: 0`: with the default depth of 1, the screen of each image would list only one commit.

## Translating: i18n at runtime

The frontend is a single build, with no bundle per language. French is written directly in the templates; if English is chosen, `loadTranslations()` loads `public/i18n/messages.en.json` before `bootstrapApplication()`. Changing language reloads the page, because messages are resolved only once, at startup.

To add a string:

1. put `i18n="@@page.section.role"` in a template, or `` $localize`:@@id:…` `` in TypeScript;
2. add the translation in `messages.en.json`, with the same placeholders in the same order;
3. run `npm run i18n-check`.

A route's title is a function that returns a `$localize` string, never a literal: evaluated after startup, it is seen by `ng extract-i18n` and counted by `i18n-check`, and the page name that the screen reader announces is in its language. `app.routes.spec.ts` refuses a literal.

> Never call `$localize` at module level. The file would be evaluated before `loadTranslations()` and would stay frozen in French. Go through a `computed()`, a method or a function called from the constructor.

### What `i18n-check` refuses

Each of these discrepancies is invisible otherwise:

| Discrepancy | What would happen |
| --- | --- |
| An id without translation | the screen is displayed in French for an English speaker: `$localize` falls back to the source without saying anything |
| An orphan key | usually the forgotten half of a rename |
| Diverging placeholders | the literal token is displayed instead of the value, on that screen only and in that language only; neither the build nor the tests see it |
| A quoted label that matches nothing | when a message quotes another message word for word ("Opening collection", "Stop solver"), its translation must quote the English label of that id and not a paraphrase; the comparison covers only quotations of at least two words |
| The same id on two different French texts | the extractor keeps only one and the English catalogue has only one string: one of the two places shows the other in English |

None of these checks looks at the text itself. Rewriting a French source under the same id leaves the English saying the old version, and the check stays green: human review checks, on every pull request, that the English of an id has followed its French.

## Writing a screen text

A screen answers a question, it does not explain it. These rules keep prose from coming back hint by hint:

- Screen subtitle: one sentence that says what the screen answers, without saying how it computes it or its caveats.
- `mat-hint`: twelve words at most. Beyond that, it is a tooltip or the Help.
- No repetition in text of what the table, the form or the buttons already show.
- The why lives in the Help (`pages/aide/content/*`, and the staff espace help), anchored from the screen. The screen keeps the what.
- Ceiling of 200 characters per message, except the Help, the espace help, the legal pages and the liability warning of the dialog for disabling a legal rule. `npm run i18n-check` refuses it. The one exception, recognised from the text: a message that names a rule with its article ("art. L3132-1", "L4153-3") stays whole, because that is what makes the tool defensible.
- A confirmation says what happens and what is lost, in one or two sentences. A short message that reads well is not rewritten.

## Accessibility

These conventions apply to all screens: those of the administration and the four of the staff espace, the only scope read outside the organisation, on a phone, by people some of whom are minors. Following them costs little when writing and a lot to catch up on.

### Structure and announcements

- Skip link and focus returned to the page. The administration shell and the staff espace shell start with `<a class="skip-link" href="#contenu">` (style shared in `pages.css`) and wrap the screen in `<main id="contenu" tabindex="-1">`, refocused at each page change.
- A single `<h1>` per screen. `mat-card-title` renders a `<div>`: write `<h1 mat-card-title>` on the main title and `<h2>` on the following cards.
- The result of an action is announced through `app-status-message`, never through an inert `<p>`: `tone="error"` produces a `role="alert"`, the others a `role="status"`. The component renders nothing on an empty text, so do not wrap it in an `@if`: it is its creation with the text that makes the region announce. A verdict whose layout depends on its class (`marge-message`, `pauses-message`) keeps its element and carries `role="status"`.
- A form error is tied to its field: `mat-error` in the `mat-form-field`, and `role="alert"` when it covers several fields.
- Focus survives the deletion of a row: `focusApresSuppression(...)` gives it back to the "Add" button.

### Icons, tooltips, colour

- A `<mat-icon>` that carries information writes `aria-hidden="false"` literally. `MatIcon` rereads the attribute through `inject(new HostAttributeToken('aria-hidden'))`, which does not see an Angular binding, and an element with `aria-hidden="true"` leaves the accessibility tree with its `aria-label` and the `aria-describedby` that `MatTooltip` adds to it. An icon that merely repeats the neighbouring text stays decorative, and then loses its `aria-label` and its `matTooltip`.
- A tooltip is not a name. `MatIcon` imposes `role="img"`, a role that does not take its name from its content: an icon with only a tooltip is announced as an anonymous graphic. The `matTooltip` is the description, the `aria-label` the name, and the two go together.
- Colour is never alone: pair it with text, an icon or an initial. A tooltip does not exist on touch, nor on keyboard for an element that does not take focus (`<span>`, `<td>`): its text is doubled there by a `<span class="visually-hidden">`, because an `aria-label` on an element without a role is not reliably read.
- Every colour is written in `src/styles/tokens.css`, as a light/dark pair, and nowhere else; a colour that carries text adds its text/background pair to `TEXT_PAIRS` of `scripts/check-colour-tokens.js`, which `npm run colour-tokens-check` measures. The threshold is 4.5:1 for text and 3:1 for a component or a focus ring, measured on both surfaces, light and dark, since the theme compiles both. An opacity on text is a measurement to redo, not a styling detail (an `opacity: 0.5` on an already muted ink once dropped a grid cell to 2.2:1).

### Tables, links, gestures

- A table carries a hidden `<caption>` that says what it counts and over what scope, and its headers carry their `scope`, including a `<th mat-header-cell>`, whose `scope` Material never writes.
- A link that opens a new window says so. The `NewWindowLink` directive (`shared/new-window-link.ts`, selector `a[target="_blank"]`) adds "(new window)" as hidden text, and `pages.css` draws an arrow after a text link. A link named by an `aria-label`, which hides its content, carries the mention in that label through `newWindowLabel(…)`. Do not touch the `rel`: the `noreferrer` of the staff espace links keeps the token in its URL from leaving in the `Referer`.
- A line break between text and a link is not a space: Angular drops a whitespace-only node. End the first line with `&ngsp;`.
- Every mouse gesture has a keyboard twin (WCAG 2.5.7). Moving an assignment goes only through "To another seat…" of "Replace" in the seat panel, which opens `shared/deplacement-dialog.ts`; there is no drag and drop. A cell that opens a detail is a keyboard stop (the constraint cross table: roving tabindex, Enter), never a `(click)` on a lone `<td>`.
- Single-key shortcuts can be turned off (WCAG 2.1.4): a checkbox in the "?" dialog and in Settings, Instance tab, a browser setting (`core/single-key-shortcuts.ts`). A new shortcut goes through `KeyboardShortcutsService`, which respects this setting.
- A long list is filtered, not scrolled: `app-selection-recherche` beyond a few dozen entries.
- A grid is traversed with the arrows (roving tabindex). Write `role="grid"` only if the row/cell structure exists and the arrows traverse it: the attribute switches the screen reader to application mode, and a grid that does not move with the arrows reads worse than an ordinary table.

### What holds these conventions

The checks are listed in [the accessibility statement](../installer/accessibilite.md): the twelve a11y rules of `angular-eslint` at `error` (the three deactivations are commented at their line), five scripts of the `frontend` job (`headings-check`, `icon-labels-check`, `status-messages-check`, `table-headers-check`, `new-window-check`) and `e2e/accessibilite.spec.ts`, which runs axe-core on the representative screens, the four of the staff espace replayed in the `mobile` project. This spec compares against a frozen baseline that can only shrink: a screen that enters it with a *serious* or *critical* anomaly fixes it or lists it in `LIGNE_DE_BASE` with its reason.
