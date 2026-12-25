# AGENTS.md — Planning Équipes

Single source of repository memory for every AI agent (Copilot CLI, Copilot
coding agent, Claude Code, …), with one directory-scoped companion:
`src/main/webui/AGENTS.md`, the frontend's conventions, loaded when a session
works under that directory. **Do not recreate `CLAUDE.md` or
`.github/copilot-instructions.md`** — they were merged into this file. If an
instruction needs to change, change it here.

Custom reviewer agents are maintained for both ecosystems:
`.claude/agents/*.md` (Claude) and `.github/chatmodes/*.chatmode.md` (Copilot).
When one version changes, update the other one in the same commit to keep them
strictly synchronized.

This file is written in English; user-facing documentation is written in French and
in English, page for page (`README.fr.md` and `README.md`; `site/src/docs/` and its
English twin `site/src/docs-en/`), and domain identifiers stay in French business
vocabulary. In the English documentation an *animateur* is a **staff member**
(the English interface says so too); the code keeps `Animateur`.
A rule's *écart* is a **breach** on screen and in the English docs alike,
while the code keeps `violation`.
The Angular frontend UI (`src/main/webui`) is bilingual French/English via
`@angular/localize`, translated at runtime (`loadTranslations()`, no per-locale
build): French is the source language written directly in templates/components
(`i18n="@@id"` / `` $localize`:@@id:…` ``), and the English string for every
id lives in `public/i18n/messages.en.json` — a new user-visible string needs
both — and `npm run i18n-check` (job `frontend` of the Tests workflow) fails
the build when they drift: a missing id, an orphan key, or a placeholder
renamed between source and translation. A French source rewritten under its
id while its English string stayed put is not caught: it is a human review
matter. Never call `$localize` at module scope
(only from a method, a `computed()`, or a constructor): it must run after
`main.ts` has loaded translations, not at import time. See
`site/src/docs/comprendre/demarrer.md` for the full workflow. Code comments and non-domain identifiers stay in English.

A route `title` is a **function** returning a `$localize` string, never a
literal: evaluated after bootstrap, it is seen by `ng extract-i18n` and counted
by `i18n-check`, and the page name `admin-shell` announces to screen readers is
then in the reader's language. `app.routes.spec.ts` refuses a literal.

## Project overview

Quarkus + Timefold Solver application that schedules ~150 `Animateur`s (staff)
onto `Stand`s over the days of an event, under hard/medium/soft constraints.

**Read `docs/perimetre.md` before proposing a feature**: what the application
does, what it does not, and the test an idea must pass to enter. An idea out
of scope is sent to an existing tool, never built here.

Read before working on constraints or the domain model:

- `site/src/docs/regles/` (start with `fil-d-une-edition.md`) — functional scope and business capabilities, in business language
- `site/src/docs/comprendre/modele-des-donnees.md` — Timefold model and its invariants
- `site/src/docs/comprendre/pourquoi-ces-regles.md` — why each rule exists and what it costs (the list itself is `ConstraintCatalog`)
- `site/src/docs/comprendre/vue-d-ensemble.md` — backend/frontend module layout

## Build, test, run

- Full test suite (fast — excludes `scenario-lent`, see below): `./mvnw test`
- Inner loop, without a container: `./mvnw test -Punit` — every test that
  needs nothing but a JVM, with neither Docker nor PostgreSQL. The classes it leaves out are the ones that boot the application,
  listed in `src/test/container-tests.txt`; see *La boucle sans conteneur* in
  `site/src/docs/comprendre/tests.md`. It is the loop while writing, never the proof: CI
  plays the whole suite, and so should you before pushing.
- Integration tests (`*IT.java`, failsafe, `skipITs=true` by default):
  `./mvnw verify -DskipITs=false`
- Mutation tests on the constraint streams (PIT, nightly on `main` in CI,
  never on a pull request, ~4 min):
  `./mvnw -Pmutation test-compile pitest:mutationCoverage`. Below
  `mutationThreshold` the build fails; a surviving mutant is killed by a test
  case, never by lowering the threshold. See *Les tests de mutation* in
  `site/src/docs/comprendre/tests-de-scenarios.md`.

### Costly test jobs

Several scenario tests solve large fixtures to hard-feasibility and are tagged
`@Tag("scenario-lent")`, excluded from the default `./mvnw test`/`verify` and
from the main CI workflow; the scenario ladder (the `gamme-…` files) and the
extreme scenarios (the `extreme-…` files, `@Tag("scenario-extreme")`) sit
beside them. How to run each set, which profile clears which exclusion, what
the anonymised real-world fixtures need, and what to check on a Timefold bump
are the `heavy-tests` skill. Four rules hold without it:

- **Tag any future test in this weight class** `scenario-lent` (or
  `scenario-extreme`) instead of letting it slow down the default loop, and
  name a `scenario-lent` one in a `-Dtest` list of `scenario-tests.yml` —
  `ScenarioTestsWorkflowStructuralTest` refuses one no list runs, unless its
  absence is argued there.
- `.github/workflows/scenario-tests.yml` runs them only on the paths that can
  break convergence (`solver/`, `domain/`, `solverConfig.xml`,
  `application.properties`, the scenario files, `pom.xml`): keep that path
  list in step with any move of those files — a solver tuning that ships
  without these tests having run is the hole this workflow exists to close.
- Every scenario file lives **flat** in the single classpath folder
  `src/main/resources/scenarios/`: the examples of Fichiers › Importer list that folder and
  `ScenarioYamlReader.scenarioPath` refuses a path component, so a scenario in
  a subfolder — or in a second `scenarios/` directory, which `getResource`
  would hide entirely — is one nobody can pick. `ScenariosLivres` in the tests
  is what reads it.
- A job on the order of a minute or more (this profile, a `docker build`, a
  long solve) runs as a background command; let the harness notify on
  completion instead of blocking the turn or sleep-polling.

- Formatting is decided by tools, not in review (issue #392, C10). Java:
  `spotless:check` is bound to `validate`, so every
  `./mvnw test|package|verify` refuses an unformatted file — run
  `./mvnw spotless:apply`. Frontend: `npm run format` (prettier, the
  repository's `.prettierrc`) on the TypeScript, CSS and scripts, checked by
  `npm run format-check` in CI; the HTML templates are excluded — the
  `.html` files by `.prettierignore`, the inline `template:` literals by
  `embeddedLanguageFormatting: off` — since a blank between two inline
  elements is rendering there.
- Frontend commands run from `src/main/webui` (the `package.json` scripts;
  `proxy.conf.json` forwards `/api/*` to `:8080`). `quarkus:dev` already
  starts and proxies the dev server — but a direct navigation (curl, F5, deep
  link) to any route but `/` on `:8080` 404s in dev mode (upstream Quinoa bug,
  doesn't affect production); test deep links against `:4200` directly
  instead — see `site/src/docs/comprendre/tests.md`.
- `docs/licences-tierces.md` (the third-party licence inventory the AGPL image
  owes whoever deploys it) is **generated, never hand-edited**: the
  `dependency-update` skill regenerates it, and the `test` job of the Tests
  workflow fails on a stale file, the same ratchet as the committed OpenAPI
  contract.
- **A sandbox without `mise` and without Docker still runs the whole suite**
  (Claude Code on the web, a fresh container): JDK 25 from apt, PostgreSQL from
  apt in place of the dev-services container. The recipe, the `%test.` prefix
  that makes the override stick, and the `-DskipITs=false` trap under the
  shipped password are the `sandbox-tests` skill. **Do not report the suite
  as unrunnable** — a claim that the backend could not be tested is worth a
  lot less than the run itself.

## Architecture (essentials)

Single Quarkus service, no separate solver microservice. Package root:
`dev.sylvain.planning`.

- `domain/` — Timefold model: `Animateur`, `Stand`, `Creneau`, `PosteAffectation`
  (planning entity, **one instance per seat to fill**, not one per stand×slot),
  `ContrainteAdHoc`, `VerrouillagePlanning`, `DemandeEchange` (self-service
  swap proposals, issue #165), `PlanningEvenement` (`@PlanningSolution`,
  `HardMediumSoftScore`).
- `solver/PlanningConstraintProvider.java` — aggregates constraints; the actual
  rules live in `solver/constraints/` split by family (`AffectationConstraints`,
  `LegalConstraints`, `AdHocConstraints`, `QualiteConstraints`,
  `PreferenceConstraints`), one private method per constraint.
- `solver/handsearch/` — the **direct engine** (ADR 0087): a local search
  written by hand (`HandSearch`) over a score kept up to date move by move
  (`IncrementalScore`, on the problem laid flat by `FlatProblem`), where every
  rule of the catalogue is written **a second time**. The only engine of
  a full solve since 6.0 (ADR 0088 made it the default, ADR 0147 removed the
  choice: `SOLVER_ENGINE` is no longer read, `config/RetiredVariables` only
  warns). It is never believed:
  `service/solve/HandSearchSolver` has Timefold score the plan again and
  **fails the job on a different score — never a fallback**. Nothing in that
  package may import `ai.timefold.solver.core.impl`, inject a bean or read a
  configuration: it runs as is in the worker. **Every new or changed
  constraint is written there too** — its constant in `Rule`, its term in
  `IncrementalScore` (or `FlatProblem.staticTerms` when it reads one seat and
  its holder) — and `HandSearchCoverageStructuralTest` fails by name on a
  constraint only one engine knows, `HandSearchDifferentialTest` on a rule
  the two score differently, constraint by constraint, and on a rule it never
  compared on a non-zero score.
- `solver/ConstraintCatalog.java` — business description of every constraint,
  served by `GET /api/constraints`; **every new constraint must be registered
  there too**. It also carries the two indexes the rest of the application
  reads it through — `PAR_NOM` and `NOMS_DURS` — so nothing outside `solver/`
  rebuilds them.
- `service/` — one subpackage per capability (issue #392, A4), and a root that
  only holds what they all share. A class lives with the question it answers; a
  member another package needs is public, and its name is then English (the
  language policy reads public names only). The packages:
  - `service/solve/` — `PlanningService` (a façade over the classes next to
    it: its constructor builds `SolverConfiguration`, `SolveRunner`,
    `ProblemBuilder`, `PlanningWhatIf` and `PlanningDiagnosticService` from the
    beans it receives there — no field injection, no lazy supplier — and
    delegates; the scenario entry points it keeps are the only ones with a
    body of their own), `SolverConfiguration` (the `SolverFactory` from
    `solver/solverConfig.xml`, termination, constraint weights), `SolveRunner`
    (the solve, and the server-side preparation that always overwrites what a
    caller sent; `solvePrepared` is the search alone, which reads no reference
    data), `SolveExchange` (the form a prepared problem takes to be solved
    elsewhere and the form its plan comes back in — ADR 0085, no transport
    yet: what the public JSON hides from a caller travels, an animateur leaves
    as an allow-list under a pseudonym and a stand-in birth date, free text
    stays home, and the plan that comes back is scored again before it is
    believed), the remote solve of ADR 0086 — `RemoteSolves` (where a full
    solve runs when not here: a permanent worker's address, a solve left on
    it found again after a restart — no machine on demand, ADR 0103;
    **a remote failure fails the job, never falls back here**), `RemoteSolver` (a worker behind Timefold's `Solver`
    interface, so the queue, the stop and the score curve do not know where
    the search runs), `HandSearchSolver` (the direct engine of ADR 0087 behind
    the same interface, refereed by Timefold; `SolveRunner.solvePrepared`
    always runs it, whatever travels to a worker in `SearchSettings` (budget
    and plateau, no engine); a published plan is solved in one stage, and the
    solves until feasibility stay on Timefold; the staffing check
    solves a made-up team by default on this engine (`SolveRunner.solveCheck`)
    and can answer by the exact bound alone — ADR 0098),
    `WorkerClient` (every call to a worker, its certificate
    pinned), and the worker itself, `SolveWorker` behind `SolveWorkerServer`:
    **a plain Java program with no CDI container**, started from the same
    image by `docker/entrypoint.sh` under `SOLVER_WORKER_MODE=true` — nothing
    in those two classes may inject a bean, read the instance's
    configuration or open the database — `PlanningWhatIf` (everything the application answers about a
    plan without solving it again — explanation, repair, échange,
    availability; still four responsibilities in one class), `ProblemBuilder`
    (the edition's reference data turned into a problem to solve — from
    scratch, réamorcé (#174) or incremental (#86); the pieces needing no
    database stay static, which is what lets the PosteGeneration / Reamorcage /
    Incremental / Verrouillage tests run without a container),
    `SolverJobService` (async solves, plus the solver queue — **in memory
    only** (ADR 0110): a queued job is never written to `solver_job`, nothing is
    replayed at startup, and a restart loses the planned runs. A row a previous
    run left queued or holding the solver comes back `INTERROMPU` with the reason
    on the job and in the log, and only a full solve still running on a worker is
    followed again; `SolverJobTasks` and `SolverJobPersistence` carry what does
    not hold the lock), `ConstraintAnalysisStore` (the score breakdown the
    Règles du planning screen shows, written by every solve and re-derivable from the
    persisted plan alone — **nothing analyses by solving a plan it then throws
    away**; in memory, so the first read after a restart re-derives it from that
    plan instead of answering "never analysed"), `PlanningPersistenceService`,
    `PlanSnapshotService`, `SnapshotComparisonService`, `DeplacementService`,
    `WipeBackupService` (what is stored before a reset, an import or a restore
    empties an edition: one scenario export whose last `plan:` section carries
    the seats and locks, and the restore, which is the ordinary import of that
    file and the only import that applies `plan:` (any other one ignores it,
    with a warning) — non-atomic like the import, the plan found again by
    natural keys —
    ADR 0084, in part replaced by ADR 0112; the copies a 3.x release stored,
    their plan in a column of its own, were deleted with that column by `V171`),
    `StaffingVerificationService` (the staffing check: a made-up team solved
    until feasible on its own thread, outside the queue — it gives way to any
    solve that starts, on `SolveStarting`, and keeps every check in
    `verification_besoin`).
  - `service/analyse/` — what is read from a plan without solving it
    (equity, hours, the Besoin and the indicators of the solves).
  - `service/referentiel/` — `ReferenceDataService` (facade over one service
    per referential family — `StandService`, `AnimateurService`,
    `CreneauService`, … — over one repository per family, plus
    `ReferenceDataImportRepository` for the one write that spans all of them),
    the validators, the one timeslot generator (`GenerateurCreneaux` over
    `GabaritRepository`, ADR 0126: preview, apply and withdraw, from the
    stands' hours, the templates — the 3.x day templates — or a recurrence;
    every timeslot it creates goes through `CreneauRepository`, which unfolds
    the stands' model), the grid check (`CreneauGridService`), the stand-hours
    entry grid (`GrilleHorairesStands`), coherence, reference usage, and the
    animateurs' CSV import (the other CSV imports and the stand matrix were
    withdrawn in 4.0, ADR 0128, and their routes left in 5.0).
  - `service/scenario/` — `ScenarioYamlReader` / `ScenarioYamlWriter` (the
    scenario file format, both pure and static, so their tests exercise reading
    and writing without a database; `PlanningServiceScenarioAllerRetourTest`
    keeps them in step), `ScenarioDomainMapper`, `ScenarioDtoAssembler`,
    `ScenarioImportService`. The DTO itself is `scenario/` at the package root,
    with `ScenarioBinder` and the chain of `ScenarioMigrations`: a file older
    than the current `schemaVersion` is converted link by link, down to
    version 2 — **version 1, the format of 3.x (the key absent or equal to 1),
    is refused since 5.0**, with the sentence that sends the operator to a 4.x
    to convert it, and nothing is converted on reading outside a link (no rule
    alias, no retired lock or ad hoc type): a test fixture or a shipped
    scenario is written in the current version.
  - `service/validation/` — the state of a day: à relire, relue, figée
    (`domain/DayState`, ADR 0121). The state is **derived, never stored**:
    figée *is* the `JOUR` lock, relue a reading (`validation_journee`) without
    one — so the solver, the `plan:` section and the Verrouillages screen read
    a frozen day as they always did, and no migration was needed.
    `ValidationJourneeService` owns the rules — nothing but an explicit
    `FIGEE` (`PUT /api/etats-journee/{jour}`) lays a lock down (ADR 0039),
    only leaving that state lifts it, and a reading survives a solve only when
    its day was not recomputed: in the frozen past, frozen, or given back
    unchanged by a solve started from the plan in place — « Recommencer de
    zéro » withdraws every other one (ADR 0069); freezing without a comment keeps
    the reading's. The MCP tools are `consulter_etats_journee` and
    `modifier_etat_journee`; the 3.x `/api/validations` writes left in 5.0,
    and that root keeps only what is read before a reading (progression,
    prerequisites, cold-start readings). The state is open in every
    phase, but refused while a solve holds the edition (`@RefusedWhileSolving`,
    ADR 0132): the landing rewrites the day's seats and never saw the lock;
    `ValidationPrerequisService` narrows the Problèmes, Pauses and Fragilité
    reports to one date rather than recomputing them, so the panel and those
    three screens cannot tell two stories about the same day.
  - `service/journee/` — what the Journée page asks about one day and nothing
    else answers: `ChangementsJourneeService` reads what moved on a date
    against the last published plan or the pre-solve automatique snapshot,
    seat by seat on the natural key (stand, day, hours — ADR 0025) and person
    by person through `PublicationDiffService`, never a comparison of its own.
  - `service/mural/` — the wall display of the control room (ADR 0053):
    `AffichageMuralService` manages the links (a token handed out once,
    stored as its SHA-256) and builds the view a token opens, on the
    persisted plan and `JourJClock`, through the pure
    `AffichageMuralViewBuilder` — the day under way, the shifts of each open
    stand, the alerts.
  - `service/webhook/` — the outgoing webhooks of the instance (ADR 0074):
    `WebhookService` (CRUD, test, journal, resend), `WebhookEmitter` (facts
    to queued deliveries), `WebhookDeliverer` (HTTP over the Vert.x client,
    retries), `WebhookFormats` (one pure method per format, and the HMAC
    signature), `OutboundGuard` (SSRF) and `SecretCipher` (secrets at rest).
  - `service/weather/` — the weather alert (ADR 0074): `WeatherAlertService`
    (window, places, thresholds, claims; the pure rules are static),
    `OpenMeteoClient` (one JDK `HttpClient` request for every place),
    `WeatherAlertJob`, `WeatherRepository`.
  - `service/schema/` — the boot check against a database **ahead** of the
    binary (an image rolled back onto a schema a later version migrated):
    `SchemaCompatibilityGuard` reads `Flyway.info()` once migrate-at-start is
    done and refuses to boot on a migration the binary does not ship, unless
    `ALLOW_SCHEMA_AHEAD=true` — which is why `application.properties` sets
    `ignore-migration-patterns=*:future`: Flyway leaves those rows to it
    instead of failing validation and pointing at a repair that would delete
    them. That pattern spares only the *successful* rows from repair, which
    deletes every failed one and runs before the guard under
    `FLYWAY_REPAIR_AT_START`: `SchemaCompatibilityRepairGuard`, a Flyway
    callback registered as a `FlywayConfigurationCustomizer`, takes the same
    decision right before any repair. It also records each change of application version in the global
    `version_applicative` table, which the Débogage page lists. The decision
    itself is the pure `SchemaCompatibility`.
  - `service/profile/` — the fiche 360° of one animateur
    (`AnimateurProfileService`): an assembler over `EquiteService`,
    `FragiliteAnalyzer`, `ConfirmationPlanningService` and the referential,
    each report computed over the whole plan and only then narrowed to the
    person, so the fiche and the specialised screens cannot disagree.
  - `service/apikey/` — the named API keys (ADR 0136): a name, a role (lecteur or
    organisateur), the editions seen, an optional expiry, valid on `/api`
    (`X-Api-Key`) and on `/mcp`. **A key is an identity narrowed like an account,
    never a second authorisation logic**: `ApiKeyService.account` turns it into
    the `Compte` its rights would make, so `LecteurFilter`, `EditionContext`,
    `InstanceOnlyFilter` and the MCP interceptors read it as they read an account,
    and a rule added for accounts holds for keys. Never an administrator; no
    MCP tool makes or reads one. Only the SHA-256 is stored (value shown once,
    `cle_api`/`cle_api_edition`, instance tables outside the dump); unknown,
    expired and revoked answer alike and count in the lockout `McpRateLimiter`
    shares between both doors; the state is in memory and dropped on every write,
    so a revocation plays on the next request. Not a « header mode » (ADR 0102).
  - `service/responsable/` — the responsable de stand (`RESPONSABLE_STAND`
    right of an account, one edition and the stands it names): reads, and writes
    one thing only — « il manque quelqu'un » on a shift of its stand
    (`SignalementManqueService`, `POST /api/responsable/stands/{standId}/manques`); the
    **active** edition only (ADR 0072), the **published** plan, shifts and empty
    seats without a name unless `ReglagesResponsables` says so at this instant
    (the edition's default, a per-stand exception either way, each with an
    optional opening date). `ResponsableService` is the one door to the seats
    and returns a projection (`ResponsableView`, no domain type —
    `ResponsableProjectionStructurelleTest`); the sheet
    (`export/StandAffichettePdf`) is built from that same view. The role opens
    `/api/responsable/*` and nothing else (`role-responsable`); the right's
    stands live in `habilitation_stand`, with no key to `stand` (a dump import
    recreates the stands). `ResponsableResourceTest` sweeps every `GET` of the
    contract with such an account and refuses any other stand's or person's name.
  - `service/push/` — the experimental push notifications of the espace (ADR
    0139): `WebPushCrypto` (RFC 8291/8188 encryption and the VAPID ES256
    token, **JDK only, no library**, pure, tested against the RFCs' own example
    values — change it only with those tests green), `PushService` (register and
    withdraw a device, `PushChannel.notify` — best-effort, never throws, never
    in a mail's way), `WebPushSender` behind `PushTransport` (the call to a
    URL **a browser gave**: `OutboundGuard.checkPublicForSend`, which the
    operator's `WEBHOOKS_RESEAUX_AUTORISES` never opens), `PushCoalescer` (one
    notification per person and minute) and two repositories
    (`abonnement_push`, addresses encrypted by `SecretCipher`; `envoi_push`, the
    outcomes, no address). Absent without a coherent VAPID pair, without
    `INSTANCE_SECRET_KEY`, or on a demo instance. It tells a fact and a link,
    never a name; a new `Notification` case is decided in
    `NotificationDispatcher.pushKind` (exhaustive). The routes
    (`EspacePushResource`) live under the espace's session; `/sw.js` is the only
    service worker — no `fetch`, no cache (`EspaceInstallationTest`).
  - `service/consigne/` — what an authority imposes on the whole event for
    one date (ADR 0043): a band every stand is shut on, and the compensation
    chosen stand by stand. Since ADR 0125 a consigne is **written**, not laid
    on read: `ConsignePlages` (pure and static) computes the dated plages it
    puts on every stand of its date — a closure over the band, one over each
    timeslot it added, an opening per window outside the band — each marked
    `PlageStand.consigne`, and lifting removes exactly the marked ones (a plage
    edited by hand loses the mark and stays, through `carryOrigins`).
    `HoraireStandResolver` reads them **above** the stand's own plages: their
    closures carve its own hours, their openings are added whatever its own
    plages say. `ConsigneService` proposes, previews, lays down, changes and
    lifts consignes and their presets — the only grid write it makes is adding
    the timeslots an opening needs, and lifting removes those alone;
    `ConsigneRepository` owns the six tables and the marked plages, and moves
    every stand's stamp on a lay or a lift. A YAML file and an edition copy
    never carry the marked plages: the import writes them again from the
    consigne. Every reading of a stand's plages goes through
    `StandService.resolve` / `ReferenceData.resolveHoraires` (or
    `resolveOwnHours` for the stand's own hours, the consigne left out):
    `ConsigneCoucheStructurelleTest` refuses any other production caller of
    `HoraireStandResolver.apply` / `applyOwnHours` that is not argued in its
    lists, the same net as the edition-scoping tests.
  - `service/rgpd/` — the requests of one person (ADR 0146): access (article
    15) and erasure (article 17), for the administrator alone (`@InstanceOnly`
    `PersonRequestResource`, refused to organiser, lecteur, demo — every method of
    `PersonRequestService` is `@RefusedOnDemoInstance`; **no MCP tool**, names
    never leave that way). `PersonDataCatalogue` is the inventory of what holds
    one person — table, column, what the PDF export (`export/PersonDataPdf`)
    prints, what each outcome does (`RowFate`) — and `PersonDataInventoryTest`
    reads the database and fails by name on a column naming a person that is
    neither there nor excluded with a reason: **a new table with an `animateur_id`
    (or `demandeur_id`, an address, a phone…) is written there, with its export
    and its fate, or the build fails**. The search goes edition by edition
    through `EditionContext.executeIn` (never without an edition predicate) and
    only proposes; the administrator confirms the fiches. **Neither anonymisation
    nor deletion is a default**: the preview shows both, the administrator chooses
    each time, and who asked and how the identity was checked (two closed lists)
    are required before an export or an outcome. Anonymisation keeps the fiche,
    its hours and its birth date; deletion empties the seats, lifts the locks
    and takes the person out of the snapshots (`version_plan`, a seat's id becomes
    `null`) and the publication recipients; the pre-wipe copies that hold the
    person are deleted by both. Every operation writes one line per edition to
    `journal_conservation` (`EXPORT_PERSONNE`, `ANONYMISATION_PERSONNE`,
    `SUPPRESSION_PERSONNE`: counts, never a name) and to the action journal.
    Open in every phase (`GelReferentielStructuralTest` argues it) and refused
    while a solve holds an edition it covers: `PersonRequestGuard` makes the
    explicit `refuseIfSolving` call edition by edition, since the annotation
    resolves the one edition of a call and this one designates none.
  - `service/edition/`; `service/publication/` (publishing, delivery,
    confirmations, `MailService`); `service/export/` (`PlanningExportService`
    over `AnimateurPlanningPdf`, `AnimateurFeuillePdf`, `GlobalPlanningPdf`
    and `PlanningIcs`, sharing `PdfTheme` — server-side only; the two
    individual layouts render one `AnimateurPlanningView`, which is what keeps
    them saying the same thing, colour their bars from `TypologiePalette` and
    carry the espace's link as a QR code (`QrCodeEspace` over `zxing-core`,
    the module grid the HTML templates draw). **Every PDF is written in HTML**
    (ADR 0151): the booklet is `templates/pdf/planning-individuel.html`,
    rendered as PDF/UA-1 by `HtmlPdf` over openhtmltopdf, its structure read
    off the HTML — a data table only for data, no letter spacing, every
    sentence computed in Java; no PDF is written with OpenPDF any more, and
    none may be (it is no dependency). Its
    tests read what a screen reader reads (`ReadingOrder`, the structure
    tree), and veraPDF checks the files left in `target/apercu/`;
    `ArchiveEvenementService`, the
    end-of-event ZIP, which writes each part through the generator of its own
    export and never a copy of it; `DatabaseDumpService`, test tooling only: its
    two routes answer 404 unless `planning.outillage-test.dump-sql` is true,
    which `%test`, `%dev` and the E2E stack set); `service/espace/`
    (`DemandeEchangeService` / `EspaceAnimateurService`, the foire au planning
    of issue #165; `ApplicationLinks`, every public URL printed in a mail or a
    PDF); and the ones that predate the split — `service/diagnostic/`,
    `service/journal/`, `service/mail/`, `service/notification/`,
    `service/backup/` (nightly `pg_dump` — see below).
- **The phase of the edition freezes the referential, and a frozen family
  refuses every write, by annotation** (ADR 0115, replacing the per-family
  freeze of ADR 0052). `edition.phase` is `PREPARATION` (all open), `CALCUL`
  and `TERMINEE` (the four families frozen) or `PUBLIEE` (the structure —
  stands, timeslots, game categories/locations — frozen unless
  `structure_debloquee`, the animateurs' competences open); the first
  publication moves the edition to `PUBLIEE` and every publication refreezes
  an unblocked structure (`EditionPhaseService`, the one writer of the phase).
  `service/referentiel/GelReferentielService` reads the phase; a service method
  writing stands, timeslots, game categories/locations or competences carries
  `@RefusedWhileFrozen(ReferentialFamily.X)` (interceptor,
  `409 REFERENTIEL_FIGE`), or compares with its before-image and calls
  `gel.refuseIfFrozen` itself when only some fields are frozen.
  `GelReferentielStructuralTest` fails on a method of those services in neither
  case nor argued as open — and on an annotated method called on `this`: ArC
  intercepts that call too, so the guard would run a second time (see *ArC
  intercepts a call on `this`* below). Consignes stay open: their grid write
  goes through the in-transaction timeslot methods, which only `ConsigneService`
  calls. The
  3.x per-family freeze writes left in 5.0 (the MCP tool is
  `modifier_phase_edition`; `GET /api/editions/courant/gel/{famille}` stays),
  and the table `gel_referentiel` was dropped in 5.0 (`V171`). The screen side is one
  component, `shared/phase-edition-control`, unfolded by the home checklist and
  Administrer › Éditions, over `PhaseEditionActions`; the padlocks read the
  server's per-family state (`GET /api/editions/courant/gel`, from the phase).
  A test that publishes leaves its edition `PUBLIEE`: the `PhaseReset` test
  callback puts every edition back in preparation before each `@QuarkusTest`.
- **ArC intercepts a call on `this`** (Quarkus self-interception): a
  non-private, non-static method called from inside its own bean crosses its
  interceptors like a call from outside; a `private` one never does. So an
  annotated method called on `this` does **not** bypass its guard, it runs it
  again — which is the bug for a `@Tool`, where `JournalOutilInterceptor`
  writes a second journal line (`EchangeJournalMcpTest`). A tool that
  delegates (a grouped tool dispatching on its `vue`, `section` or `mode`, a
  method shared by two tools) calls a `private` method, never another `@Tool`
  or annotated method — reads included, although a read is never journalled
  (`McpToolCallOnThisStructuralTest`).
- **A write a running solve would undo is refused, by annotation too.** A
  solve's landing re-upserts the stands, timeslots and animateurs its problem
  names and rewrites every seat, so a service method writing them carries
  `@RefusedWhileSolving` (`service/solve/`, interceptor calling
  `SolverJobService.refuseIfSolving`: `409` with the job, `SolverOccupeMapper`)
  — on the service, so the MCP tool, which never crosses JAX-RS, meets it as
  the REST route does. Never write `refuseIfSolving()` by hand at the head of a
  method: the explicit call is kept only where the refusal is conditional (a
  dry run reads freely) or no interceptor can run. `RefusedWhileSolvingStructuralTest`
  fails on a write method of the referential, consigne or plan-writing services
  (and of any bean holding the guard) that is neither annotated, nor argued
  open or imperative, on an unargued explicit call anywhere, and on an annotated
  method called on `this` (intercepted again, so the guard runs twice).
- **Only the active edition reaches outside** (ADR 0072). At most one edition
  is `active` (`edition.active`, unique partial index); none is a valid state.
  It alone publishes, mails animateurs and opens the espace, the ICS feed and
  the wall display; every edition is born inactive (creation, duplication,
  import) and stays fully usable inside. A service method that mails or
  publishes carries `@RequiresActiveEdition` (`service/edition/`, `409
  EDITION_INACTIVE`); `NotificationDispatcher` drops every edition-scoped
  `Notification` of an inactive edition (`editionScoped` is an exhaustive
  `switch`: a new case does not compile until somebody decides); the token
  filters answer an inactive edition's token exactly like an unknown one.
  `ActiveEditionEmissionStructuralTest` fails on a `MailService` send or an
  outward MCP tool that is neither guarded nor argued.
- **A demo instance changes no account and lets nothing out** (ADR 0130).
  `DEMO_INSTANCE=true` forces, through the config interceptor
  `config/DemoInstance`, the settings it implies (public instance, mocked
  mailer, webhooks, weather and MCP OAuth off; `McpKeyService` accepts no key) — add one there, never a
  check beside the flag. A service method that changes an account, a right, a
  password or an MCP key, or configures or sends a webhook, carries `@RefusedOnDemoInstance` (`service/demo/`,
  `409`); `DemoInstanceStructuralTest` fails on a public method of
  `CompteService`, `CompteAccesService`, `CompteTotpService` (the authenticator-app second factor, ADR 0137), `McpKeyService` or `WebhookService` that is neither
  annotated nor argued open.
- **Mails follow two opposite failure policies, and the split is structural.**
  `MailService` holds only what an admin explicitly asks for (an animateur's
  planning, an espace access code, the Débogage test mail): the mail *is* the
  operation, so a failure **propagates** and the caller reports who could not
  be reached. Everything best-effort — échange notifications, end-of-solve —
  goes through `service/notification/`: business code fires a `Notification`
  (a sealed interface; `NotificationWriter` switches over it exhaustively,
  so a new case does not compile until its wording exists), and
  `NotificationDispatcher` observes it and owns the single `catch`. Do not add
  a `notifierXxx` to `MailService`: that would put two opposite policies behind
  identically-shaped methods again, which is what this split removed.
  Neither policy hides the outcome: `MailMetrics`, the one place a mail
  leaves, records every send to an animateur in `envoi_mail` (id, template,
  state, `MailFailureCategory` — never the address), and the two nightly jobs
  read the outcome through `NotificationDispatcher.deliver`, which returns it
  instead of throwing — a failed night reminder leaves an alert, not a
  `RELANCE`.
- **A mail's wording lives in a Qute template, never in Java.** One pair per
  mail under `src/main/resources/templates/mail/` — `<name>.txt` and
  `<name>.html`, the latter built on the shared `layout.html` (deployment logo,
  palette, product name). `service/mail/MailTemplates` renders both parts and
  assembles the `Mail`: the text part is **always** sent, the HTML one is an
  alternative, and the logo travels as an inline `cid:` attachment — never a
  remote `<img src>`, which mail clients block and spam filters penalise. It
  comes from the `pdf-logo` key of `BRANDING_IMAGES` (bytes the application holds), not
  its `logo` key (a URL only a browser can resolve). Java names the
  template, decides the subject and passes values; adding a mail means adding
  the two files. Unit tests keep asserting on the wording without a container
  through `MailTemplates.standalone()`, which builds the same engine over the
  same classpath templates.
- **Every action is journalled, and a new entry point cannot opt out by
  omission** (issue #406). `service/journal/CatalogueActions` is the business
  inventory of what the application does — the same role `ConstraintCatalog`
  plays for the solver's rules — and it is read by three seams, because there
  is no single one: `api/JournalActionFilter` (a response filter, so a refusal
  is recorded too), `mcp/JournalOutilInterceptor` — bound to `@Journalise`,
  **its own** binding, because the cross-edition tool classes carry no
  `@EditionCiblee` and reusing it left six write tools uncovered — and
  `recordSystemAction` from the nightly job.
  `JournalCoverageStructurelleTest` fails on any write route or write tool that
  is in neither the catalogue nor its **argued** exclusion list, on a tool class
  missing `@Journalise`, and on a catalogue entry nothing can reach — a `POST`
  that only computes is not an action, and saying so with a reason is what keeps
  the list honest. Two things never enter the table: a **value** (an edit records
  the field *names* it changed, from the before-image
  `ReferenceDataService` already reads) and an **identity** (an id only; the
  name is joined at read time, so a deleted fiche leaves a line naming nobody).
  Adding a route means adding its line to the catalogue.
- **Never call `SolutionManager.analyze()` again.** Breaking a score down per
  constraint goes through `service/diagnostic/`
  (`ConstraintDiagnosticService` → `PlanningAnalysis`), and nothing else. That
  method is Enterprise-only from Timefold 2.x, and it used to be called from a
  dozen places — including after every solve, which turned a missing licence
  into "no solve ever completes" rather than "one screen is empty". The default
  implementation reaches one layer lower, into the score director, which needs
  no licence; the `analyze()` one is kept as the oracle
  `ConstraintDiagnosticServiceContractTest` compares against. That test is the
  only thing making a dependency on `ai.timefold.solver.core.impl` tenable —
  **run it on every Timefold bump**, and read its result rather than the build's:
  on a Community 2.x build the oracle is gated, so the test reports itself
  **skipped** instead of failing, and a green build then proves nothing about
  the diagnostic. A licence restores the comparison with no configuration
  change. See `docs/decisions/0013-diagnostic-par-le-score-director.md`.
  The four move filters
  (`EligibleAnimateurMoveFilter`, `HoleNeighbourPosteFilter`,
  `UnassignedPosteFilter`, `DoubleBookedPosteFilter`) and the two move factories
  (`WeekRelocationMoveIteratorFactory`, `DaySwapMoveIteratorFactory`) depend
  on `core.impl` too — the filter and factory SPIs only exist there, the
  moves themselves are the public preview API, and what the factories share
  (`MoveFactorySupport`) stays on it — with a different net: a bump that reshapes the types
  does not compile, and one that silently stops asking them shows up in
  `-Pscenario-tests` as a solve that no longer converges.
  `TimefoldInternalApiStructuralTest` keeps the inventory: a new file
  importing `core.impl` fails the build until it names what will catch its
  next break.
- `api/` — JAX-RS resources, one per capability and one per referential
  family, plus `ReferenceDataResource` for scenario import;
  `EspaceAnimateurResource` and `AbonnementIcsResource` are
  token-authenticated, the only public parts of the API. A resource holds
  transport only — status codes and payload shapes; anything that decides
  something belongs to a service. The scenario import is the worked example:
  the order its sections are applied in lives in `ScenarioImportService`, and
  `ReferenceDataResource` is left turning the outcome into a body. The endpoint
  list is the published OpenAPI.
- HTTP security (issue #165): everything under `/api` requires the admin form
  login (single `admin` account from config) **except**
  `/api/espace-animateur/*` (its URL token is the credential and resolves the
  edition by itself), `/api/abonnements/*`, `/api/mural/*`, `/api/auth/*` and
  `/api/config`; `/mcp` keeps its own API-key mechanism.
  **`/api/abonnements/{token}/planning.ics` is the one route a URL alone
  opens** (issue #324): a calendar client subscribed to a feed carries no
  cookie and cannot answer a challenge, so the espace's e-mail-code session is
  out of reach there. It therefore uses a **second, separate token**
  (`animateur.abonnement_token`, rotated from the espace itself) and lives
  under a prefix of its own — that prefix is what an access proxy excepts from
  its authentication, and it must keep naming nothing else. Do not widen it,
  and do not bind `@AbonnementTokenRequired` to a second route: the perimeter
  of that token is "one document, read-only", and it is readable only as long
  as one route carries it. See
  `docs/decisions/0019-jeton-et-chemin-dedies-pour-l-abonnement-ics.md`.
  **`/api/mural/{token}` is the second one**, on the same reasoning (ADR 0053):
  the control room's television reads it every minute with a third token,
  stored hashed in `lien_affichage_mural`, created and revoked by the admin,
  good for that one read of one edition. The same two rules hold — the prefix
  names that route alone, and `AffichageMuralSecurityTest` asserts the token
  opens nothing else.
  **A `LECTEUR` right reads and never writes** (ADR 0099): `api/LecteurFilter` refuses every
  non-`GET` (calculations included) and every `@NotForLecteur` raw export per edition, the MCP
  interceptor every tool but `readOnlyHint = true` without `@Computes`, and `api/LecteurTokenMask`
  serialises an animateur's `accessToken` — and the phone, e-mail and birth date, which
  stay the organiser's — as `null` to them; a new route is classified by
  `RoutesLecteurStructuralTest` (`routes-lecteur.txt`). There is **no header mode**:
  an access proxy never authenticates in the application's place (ADR 0102,
  `REMOTE_USER_*` removed in 4.0). **A removed variable warns, never refuses
  to boot**: `config/RetiredVariables` names at startup the variables the last
  major stopped reading — today the `BRANDING_*` and `LEGAL_*` names 4.0
  grouped, no longer read since 5.0 (`config/GroupedVariables` is the table) —
  and that warning goes with the next major, as the one of the 4.0 removals
  went with 5.0. Hardening for an
  Internet-facing deployment — browser security headers
  (`SecurityHeadersFilter`), HTTP limits, the rate limiters
  (`AdminLoginLimiter` on `/j_security_check`, which also writes the
  instance's admin login journal — logins, failures, lockouts, never what was
  typed, ADR 0076 —,
  `CodeRequestLimiter` on the espace access codes, `McpRateLimiter` on the
  `/mcp` transport, which carries two guards of its own — a rate ceiling on
  every request and a lockout on a run of refused keys —, and
  `AffichageMuralRateLimiter` on `/api/mural/`, and the espace's per-animateur
  `DeclarationRateLimiter` and `ColleagueLookupLimiter`; the three address-keyed
  classes share `ClientAddress`, which reads `X-Forwarded-For` from the right
  and is the half that makes any of them count anything), the production compose
  stack and what is left to the reverse proxy — lives in `site/src/docs/installer/securite.md`;
  a change to any of them belongs there. The `%test`
  profile opens the API (`permit`) so
  functional tests skip the session; `AuthentificationAdminTest` restores and
  covers the real policy.
- `mcp/` — MCP tools (`@Tool`) exposing the same capabilities to an AI
  assistant, delegating to the services above — **to the services, never to a
  resource**: MCP and REST are two callers of the same rules, and a tool that
  injects a resource can only read a business outcome through a JAX-RS
  `Response` it never actually received over HTTP
  (`LayeringStructuralTest`). Five hard rules, all enforced over every tool so
  a new one cannot opt out by omission:
  1. animateur nom/prénom/dateNaissance never leave over MCP (issue #107) —
     return dedicated view records, never domain objects, and run violation
     messages through `AnonymisationViolations`
     (`McpConfidentialiteStructurelleTest`);
  2. a tool that works inside an edition takes an `edition` argument marked
     `@EditionArg`, on a class annotated `@EditionCiblee` (issue #181) — an MCP
     call carries no `X-Edition-Id`, so the argument is the edition, and a
     call without it is refused (`EDITION_REQUISE`, ADR 0072) rather than run
     in an edition nobody named (`McpEditionStructurelleTest`). A tool that
     names no edition is `@InstanceOnlyTool` — refused to an organiser who
     reaches `/mcp` by OAuth (ADR 0097) — or argued in that same test, with
     what keeps it inside the organiser's editions. A tool never calls
     another `@Tool` on `this`: see the ArC paragraph above.
  3. every tool declares the four MCP hints, and only the tools that **send
     mail** (`publier_planning`, `envoyer_planning_animateur`,
     `envoyer_relance_animateurs`,
     `modifier_collecte_disponibilites`) may
     declare `openWorldHint = true`, each a
     verb of its own — a mail send is
     never a `mode` of another tool, so a forgotten argument cannot write to the
     whole team instead of one person (ADR 0127). They are enumerated in
     `McpAnnotationsStructurelleTest`, which also derives the other hints from
     the tool's own name.
  4. a tool class carries `@RefusMetier`, so a refusal from the domain comes
     back as a tool result in error carrying its sentence instead of
     « Internal error » (issue #529) — `RefusMetierInterceptor` is the MCP
     counterpart of `api/BusinessErrorMapper` and translates `BusinessError`
     and nothing else, a bug keeping its generic answer as it keeps its 500.
     The message travels as-is, so **no `BusinessError` may name a person**:
     designate an animateur by id, never by nom/prénom
     (`McpRefusMetierStructurelleTest` holds both halves).
  5. a write tool says what happens while a solve holds its edition: refused
     in 409 by `@RefusedWhileSolving` on the service method — every write the
     landing would undo: the stand, animateur and créneau edits and deletes,
     the seat writes (`reaffecterPoste`, `applyEchange`, moves, restores),
     consignes, imports and reset; the test reads the annotation back on the
     service methods it names (or the argued explicit call of a conditional
     refusal) — or accepted and annotated
     `@WarnsWhileSolving` — its answer, a `WarningCarrier`, then carries
     `RESOLUTION_EN_COURS` (`mcp/WarningCodes`) — or excluded with its reason
     (`McpWarnsWhileSolvingStructuralTest`). Never turn a refused write into
     a warned one: the refusal protects against the landing resurrecting data.

  See `site/src/docs/comprendre/mcp-connexion.md` (keys, OAuth, limits) and `mcp-conventions-des-outils.md` (what every tool follows).
- **`service/backup/` is the only place the application writes to disk**: a
  nightly `pg_dump` of the whole cluster into
  `BACKUP_DIR`, keeping the `BACKUP_RETENTION` most recent copies. Three rules
  it is built on, and none of them is an oversight to fix later —
  **restoring is out of scope** (an infrastructure operation with
  `pg_restore`; a "restore everything" button would be the very gesture the
  backup exists to undo), the dumps are **never downloadable** (they carry
  every animateur's name, birth date and e-mail, minors included), and the
  destination and retention are **environment variables**, not screen
  settings — the one thing the Paramètres screen writes is the boolean that
  *suspends* the run. A failure is recorded and shown rather than propagated.
  `PgDump` is a bean of its own solely so the suite can replace it: nothing in
  a test may shell out to that binary, whose presence and version belong to the
  machine. The client is pinned to `postgresql-client-19` in the runtime image
  and must move with the `postgres:` image of the production stack. See
  `docs/decisions/0015-sauvegarde-par-pg-dump-restauration-hors-application.md`.
- **`service/notification/NotificationsPlanifieesService` is the application's
  second `@Scheduled`**, and the single entry point of the
  nightly sends — day-before reminder, reminder of the unconfirmed, alert on
  stale swap requests, availability-collection reminder, stand leads' summary. It follows the `backup` conventions (configurable cron
  and zone, `SKIP` on overlap, failure logged rather than propagated) and adds
  two rules of its own. It **serves the active edition only** (ADR 0072),
  entered through `EditionContext.executeIn` — there is no `X-Edition-Id` on a
  scheduler thread: an `Edition` carries neither dates nor an "ongoing" flag,
  so activating one is the only thing between the job and last year's
  volunteers, and no edition active means nothing leaves. And **idempotence
  is claimed, not checked**:
  `JournalNotificationsRepository` takes a `(edition_id, type, cle)` key with
  `INSERT … ON CONFLICT DO NOTHING` and the message goes out only for the call
  that won the insert, so an hourly cron writes to nobody twice. Reading then
  acting would let two runs both read "not yet".
  **The same sweep carries the retention of the instance, with no fifth
  `@Scheduled`** (ADR 0145, replacing 0016): `EDITION_RETENTION` and
  `ACCOUNT_RETENTION` (`ConfigRetention`, empty by default — **unset means
  nothing is deleted**, forced empty on a demo instance) decide it. It is the
  one job here that serves the **whole instance**, not the active edition.
  `service/edition/EditionConservationService` announces an edition thirty days
  before (claim `PURGE_ANNONCEE` first, then the `Notification.PurgeAnnoncee`
  mail, instance-scoped) and deletes it, whole, **through `EditionService.delete`**
  — the Delete button's path, its refusals respected — once the retention has
  run from its **last timeslot** and thirty days have passed since the notice;
  **never the active edition, never an edition without a timeslot, never
  without a notice**. `CompteConservationService` pseudonymises a deactivated
  account (never a `DELETE`). Both write `journal_conservation` through
  `ConservationJournalRepository`: an **instance table** (no `edition_id`, so it
  outlives the edition, out of the dump), a nature, a date, counts and an id —
  **never a name or an address**; `ConservationNature` is the list of natures,
  which the person-level requests will extend, and the administrator reads the
  table on Paramètres › Instance. What an edition's deletion takes is the
  catalogue's business, not a list: `EditionDataInventoryTest` fails on any
  table with an `edition_id` that is neither an `ON DELETE CASCADE` chain from
  `edition` nor argued (`SURVIVORS`, `DELETED_BY_THE_SERVICE`) — a new
  edition-partitioned table needs no line when its key cascades.
- **`mesure_edition` holds the indicators of every solve, and nothing else**
  (V148 folded the former `kpi_historique` into it, `INDICATEURS`; 6.0 removed
  the « Réalisé vs planifié » measure that shared the table, ADR 0149, and `V191`
  deleted its `REALISE` rows, `V192` the columns only they filled; `nature` stays,
  one value left, for a later kind of measure). It carries no foreign key and keeps the names it shows: a
  row outlives the deletion of its edition. Its routes are
  `/api/mesures-edition/indicateurs*`; nothing computes, serves or stores the
  realised, and a publication is deleted like any version but the last one (and
  the one somebody still waits to hear the changes of). The application has four
  `@Scheduled`, none of them for a measure.
- **`service/webhook/WebhookDeliverer` is the third `@Scheduled`** (ADR
  0074): every minute (`WEBHOOKS_CRON`) it re-delivers the outgoing webhook
  deliveries whose retry is due (1 min, 5 min, 30 min, 2 h, 12 h), and resumes
  after a restart what was pending; the first attempt leaves at once on a
  small pool of its own, never on the caller's thread, and a lease column keeps
  the two from sending one row twice. Webhooks are configured **for the
  instance** (`webhook`, `webhook_livraison`: no `edition_id`, both in
  `TABLES_HORS_EDITION` and `DELIBERATELY_NOT_DUMPED`); the payload names the
  edition, and **whether an edition may emit outward is asked of
  `service/notification/OutboundEditionPolicy` and nowhere else** — the
  active edition (ADR 0072), as everywhere else; the failed nightly backup is
  an instance event and always leaves. `WebhookEmitter` observes the sealed `Notification`
  through an exhaustive `switch` (each case mapped to an event or explicitly to
  none) and `publication/PlanningPublished`, with a plain `@Observes` that
  only inserts rows inside a `try/catch` — no `AFTER_SUCCESS`, there is no JTA.
  Payloads carry counts and ids, never a person (`WebhookFormatsTest`). Every
  call goes through `OutboundGuard` (https, ports 443/8443, no internal
  address unless `WEBHOOKS_RESEAUX_AUTORISES`) and connects to the address it
  checked; secrets are AES-GCM-encrypted with `INSTANCE_SECRET_KEY`, without
  which the boot is refused once a webhook exists. No MCP tool configures them.
- **`service/weather/WeatherAlertJob` is the fourth `@Scheduled`** (ADR 0074):
  once a morning (`METEO_CRON`, an instance hour in `NOTIFICATIONS_TIMEZONE`)
  it queries Open-Meteo for the active edition — the one
  `OutboundEditionPolicy` lets emit, none between two events — when its
  `parametres_meteo.actif` is on, and **suggests a consigne preset —
  it never writes a consigne**. Its dates are the event's within
  `[JourJClock today ; + horizon] ∩ [real today ; + 15]` (an empty window
  queries nothing: « hors prévision »), its places the located places of the
  stands open those days, read through `listSolvedStands()`. An alert is a
  `notification_planifiee` row (`METEO_ALERTE`, key `date|PHENOMENON|level`,
  lower levels claimed as locks so only a worsening speaks again), an admin
  mail (`Notification.WeatherAlert`) and a `meteo.alerte` webhook event; an
  unreachable service is recorded in `meteo_etat` (not dumped) and said once on
  the second day. `parametres_meteo` is dumped and copied by a duplication with
  `actif` excused, so a copy is switched off. `METEO_URL` is the operator's:
  the webhook SSRF guard does not apply to it.
- Persistence: PostgreSQL + Flyway migrations in
  `src/main/resources/db/migration/`. Schema change = **new versioned file**;
  never edit an applied migration. `FlywayMigrationsFrozenTest` holds both
  halves: a new file needs its line in
  `src/test/resources/migrations-empreintes.txt`, in version order (the
  failure prints it), and an applied file whose fingerprint moved is refused.
  **Nobody reserves a migration number**: a branch takes the next one above
  `main` when it pushes, and right before merging it the coordinator runs
  `.github/scripts/renumeroter-migration.py`, which moves the branch's
  migrations above `main` again if another merge took the number, with their
  references in the lines the branch added (fingerprint, `Vnnn`, Flyway
  targets of the tests). `check-reserved-numbers.sh` therefore only warns on
  a migration in a pull request, fails on one the push to `main` added below
  `main`, and still fails on a decision record number already taken.
- **Every referential row carries `modifie_le`** (issue #362), and every write
  of one carries its own precondition: the `ON CONFLICT DO UPDATE` clause
  compares the caller's `modifieLe` with the stored one and returns no row when
  they differ, which is the `409`. A new referential table must add the column,
  write the same clause, and bind it through `WriteStamp.bindPrecondition`;
  `WriteStampStructurelleTest` fails on a table that has neither. A read before
  the write would not do: two saves a millisecond apart would both pass.
- **Everything is partitioned by `edition`** ("Année 2025", "Année
  2026"). Every business table carries an `edition_id`, business ids have a
  composite `(edition_id, id)` primary key, and the edition a request works in
  comes from its `X-Edition-Id` header via `EditionContext`. **Off a request,
  `EditionContext` throws rather than guess**: work that outlives its request —
  a solver job, the notification scheduler — must name its edition through
  `executeIn`, because answering "the default one" to a write on a thread that
  designated nothing is how one edition's data ends up in another. **Inside a
  request there is no fallback either** (ADR 0072): a client request whose
  `X-Edition-Id` is absent or names a deleted edition is refused
  (`EDITION_REQUISE` / `EDITION_INCONNUE`, `400`), and the frontend chooses
  before any screen loads (`editionChosenGuard`). Only a request context no
  client opened — the MCP transport's around a tool that is not
  edition-targeted, the test harness's — resolves to the **active** edition;
  every `given()` of a REST test therefore carries `X-Edition-Id`
  explicitly. A new reference
  table must follow the same convention, and its SQL must go through
  `JdbcEditionScope` — the single helper that binds the edition to the
  statement's first placeholder and owns the transaction dance.
  **Nobody counts a placeholder**: a statement is a `BoundStatement`
  (`scope.prepare(connection, sql)`, or `BoundStatement.prepare` for a table
  outside any edition), whose `setXxx(value)` binds the next `?` in the order
  the SQL writes them; `BoundStatementStructuralTest` refuses a
  `prepareStatement` or a written index anywhere in the backend, and the
  isolation test a `?` written before the edition's in a scoped statement.
  **The invariant is the helper, not one class.** It used to say "all SQL goes
  through `ReferenceDataRepository`", a 1 600-line class holding eight
  referentials; the referential SQL now lives in one repository per family in
  the `service` package, which keeps the predicate auditable by a `grep` over
  the package instead of over a file. What makes that safe is not the reader's
  diligence: `IsolationEditionStructurelleTest` reads the backend's SQL and
  fails on any business-table statement without an `edition_id` predicate. It
  **resolves the statement through indirection** — a `static final String`
  constant, a local variable, a concatenation of those, the SQL parameter of a
  private helper — so moving the SQL into a variable first hides nothing from
  it. A form it cannot follow (`StringBuilder`, `String.join`, a constant of
  another class, a literal followed by a method call, a variable reassigned
  after its declaration) **fails the test** unless it is named in
  `INDIRECTIONS_ASSUMEES` with a written reason, and every table **named by a
  prepared statement the scan resolves** must be declared either partitioned
  (`TABLES_METIER`) or global with its motive (`TABLES_HORS_EDITION`). That net
  is narrower than "every table": SQL run through a plain `Statement`
  (`DatabaseDumpService`, the temporary table of `EditionRepository`) is not an
  anchor, and a statement whose table name is itself a variable has no name to
  classify. See
  `docs/decisions/0001-cloisonnement-par-edition.md`.
- **The database is the second barrier** (ADR 0150, 7.0 — a breaking change).
  The application runs as a **limited account** (`DB_USER`, member of the group
  role `planning_application`), which owns nothing, is neither superuser nor
  `BYPASSRLS`; the schema **owner** (`DB_OWNER_USER`, `quarkus.flyway.username`)
  migrates and runs `pg_dump`. Every table of `TABLES_METIER` carries
  `ENABLE ROW LEVEL SECURITY` (never `FORCE`: the owner, the data migrations and
  the cascade of an edition's deletion must see everything) and a policy
  `edition_courante` on `edition_id = current_setting('app.edition_id', true)`,
  so a connection sees **one edition at a time, none by default** — a forgotten
  predicate returns nothing instead of leaking, and a write into another edition
  is refused. `EditionConnectionHook` (an `AgroalPoolInterceptor`) binds the
  edition at **every borrow** from `EditionContext.editionIdIfAny(connection)` (never
  throws; its active-edition fallback reads on the connection being lent, never a second one: `PoolSatureCacheFroidTest`), so:
  **borrow the connection inside `executeIn`, never before it** — one borrowed
  earlier keeps the previous edition. Consequences to hold:
  - **a new business table** carries an `edition_id` and gets its policy **in its
    own migration** (copy `V194`'s `CREATE POLICY`), and joins `TABLES_METIER`;
    `CloisonnementBaseStructuralTest` reads `pg_class`/`pg_policy` and fails on a
    business table without it, on a table with an `edition_id` that is neither
    business nor argued in `DatabaseBarrierGuard.INSTANCE_TABLES_WITH_EDITION_ID`,
    and on a `FORCE`. `DatabaseBarrierGuard` refuses to boot on a limited account
    that is not;
  - **no code may span editions**: a job over every edition loops with
    `EditionContext.inEachEdition` / `sumOverEditions` (nightly purges,
    `StaffingVerificationService.closeInterrupted`, the snapshot comparator);
    copying an edition (`EditionRepository.duplicate`) reads the source into
    temporary tables under the source, then writes the target, in one transaction.
    The **only** passes over the barrier are the three `SECURITY DEFINER` token
    functions of `V194` (`resoudre_jeton_espace`, `resoudre_jeton_abonnement`,
    `resoudre_lien_mural`): anything else that needs the owner is the dump tooling,
    through `OwnerDatabase`, which `OwnerDatabaseStructuralTest` lets only
    `DatabaseDumpService` inject (and `PgDump` reads the owner's credentials from
    the configuration, since `pg_dump` refuses to run under the policies);
  - **tests run as the limited account too** (the dev services container keeps
    its superuser as owner, `devservices-roles.sql` creates `planning_app`): a
    test that prepares or cleans rows across editions with raw SQL goes through
    `testing/OwnerSql`, never through the application's `DataSource`, which sees
    nothing without an edition. Also reset any session setting a test changes
    (`RESET row_security`): the pool keeps it.
- Solver tuning: `planning.solver.seconds-limit` /
  `planning.solver.unimproved-seconds-limit` in `application.properties`
  (`SOLVER_SECONDS_LIMIT`, `SOLVER_UNIMPROVED_SECONDS_LIMIT`). **The solve
  budget is an instance setting, never an edition's** (ADR 0110): no table, no
  `PUT`, no scenario field carries it, `SolveBudgetPolicy` reads the two
  properties and `SOLVER_SECONDS_LIMIT_MAX` bounds only a duration asked for at
  launch. The `calcul` section of the settings holds the edition's end-of-solve
  mail and shows the instance budget read-only.
  The hourly quota and queue cap (`service/solve/SolverQuota`, ADR 0075) apply
  **only on a public instance** (`PUBLIC_INSTANCE=true`; elsewhere `consume()`
  and `checkQueue` do nothing and boot warns if the limits are set) and are
  checked at submission in the services, never in a resource: a new way to
  start a solve calls `consume()` (and `checkQueue` if it can wait). The same
  flag decides `RequiredMentionsLegales`: an empty required legal notice
  refuses to boot a public instance and is a warning on any other.

### Frontend

The frontend's conventions (components and state, Material theme, the shell
and every route, the `core/` layout, keyboard handling, URL view state, the
solver stream, CSS loading, tests) are `src/main/webui/AGENTS.md`, loaded when
a session works under that directory. Two rules hold everywhere, next to the
i18n rule at the top of this file:

- **No additional frontend dependency** — UI kit, state library, CSS
  framework, i18n library, charting library, runtime or dev — without explicit
  sign-off. Plain Angular served by Quinoa is a deliberate choice, and the
  inventory of what is there and why is in that file.
- **One question = one screen, its variants as tabs or views in the URL**:
  adding a functional block means adding a route, an `app/pages/<block>/`
  folder and its line in `shell/nav-groups.ts`, never a new section inside an
  existing page; a variant of the same question is a tab (`?onglet=`) or a
  view (`?vue=`) of that page. A route may be served without a menu entry.
  Every route is listed in that file, and `DocumentationStructuralTest` fails
  on one that is not.

## Domain invariants (never break these)

- `PosteAffectation` is generated **per seat** (respecting
  `Stand.effectifMin/Max`) at scenario/seed time; effectif min/max is enforced by
  counting non-null `animateur` assignments grouped by stand+créneau, not by a
  dedicated constraint class.
- **A stand's schedule is a list of dated plages, nothing else** (ADR 0104):
  `Stand.plages`, each an opening or a closure on one day (the two live in the
  `stand_ouverture` and `stand_indisponibilite` tables; `getOuvertures()` and
  `getIndisponibilites()` are read-only views of the one list, in Java only:
  the wire carries `plages` alone since 5.0, and a body that still sends the
  per-mode keys of 3.x is refused by `StandService`). No recurring
  rule is stored: a recurrence is a generator that writes plages, and
  `HorairesRecurrents` is the one frozen reading of the 3.x rules (migration
  `V159`, the scenario-file link 4 → 5, the `creer_horaire_stand` tool). A
  day carries one mode, never both; no plage means open all day.
  `ShippedSchedulesDigestTest` holds the windows of every shipped scenario to
  what 3.x resolved, day by day.
- Minor/adult status (`isMineurOn(LocalDate)` / `isMajeurOn(LocalDate)`) is
  always derived from `dateNaissance` at the créneau's date — never stored as a
  boolean flag.
- Availability is opt-out: an animateur is available unless the date is listed in
  `joursIndisponibles` (`isIndisponibleOn(LocalDate)`).
- **An edition's dates are derived, never stored.** An `Edition` carries neither
  dates nor an "ongoing" flag, so the event runs from the first to the last
  créneau of the edition (`service/referentiel/JoursEvenement`, read by the availability
  collection and by the write-time warnings). An edition with no créneau has no
  bounds at all, and anything reasoning on them must stay silent rather than
  invent one. Being *inside* those bounds is not the same as being usable: the
  availability circuit keeps only the exact dates carrying a créneau
  (`JoursEvenement.hasCreneauOn`), so an off day on a gap day is written and
  then erased by the first applied declaration — the warnings say so instead of
  staying silent.
- **A write-time warning names an animateur by their id, never by their
  identity.** No nom, no prénom, no date de naissance in an `Avertissement`
  message: the browser copies every notification into a `localStorage` log that
  stays until the next logout (`site/src/docs/installer/rgpd.md` §7). The sentence saying somebody is a
  minor goes one step further — shown, never logged
  (`models.ts`/`AVERTISSEMENTS_HORS_JOURNAL`).
- **A warning is only raised on what the write changed.** An edit compares
  against the fiche as it stood before; the bulk edit sends the whole merged
  fiche one row at a time, so anything else re-shouts on data nobody touched,
  and a warning that fires on correct data stops being read.
- `ContrainteAdHoc` has three types since 4.0 (ADR 0117): `INCOMPATIBILITE` is
  evaluated as `HardScore`, at the same priority as legal/minor hard
  constraints — never demote it to medium/soft. `AFFINITE` (issue #80) is the
  deliberate exception: a soft *reward* for co-assigning a preferred pair on
  the same stand — never promote it to hard (that would be a forced assignment
  in disguise); `ARRIVEE_GROUPEE` is soft too. The forced assignment and the
  forced unavailability are gone, converted by `V161` into an animateur +
  timeslot lock and a day off of the fiche (a scenario file that still names
  one is refused since 5.0): do not bring them back, and do not add a rule
  that pins or bars one person on a seat.
- Two ad hoc exceptions that **cannot both hold** are refused when written —
  `ContrainteAdHocContradictions`, applied by `ContrainteAdHocService` to a
  single entry and by `ReferenceDataService.importFromPlanning` to a whole
  scenario. It refuses only what is *certainly* unsatisfiable, read against the
  semantics each type has in `AdHocConstraints`: widening it to "suspicious"
  combinations would cost a user a legitimate exception with no way around it.
  A numeric budget on how many exceptions may exist was explicitly rejected —
  `docs/decisions/0010-contraintes-ad-hoc-contradiction-plutot-que-budget.md`.
- **A constraint exists twice** (ADR 0087): in the constraint streams, which
  define it, and in the direct engine (`solver/handsearch`), which must score
  it alike. Changing what a rule counts, its level or the facts it reads means
  changing both; the differential test is what says the second writing is
  right, so a change is not done while it fails.
- Every constraint has an isolated unit test in the matching
  `solver/constraints/*ConstraintsTest` (Timefold `ConstraintVerifier`, no
  Quarkus/DB, shared `ConstraintTestBase`): at least one penalized case and one
  valid case. A new constraint isn't done without one.
- Hard constraints must never be violated in a valid solved plan.
  `PlanningHardConstraintsTest` asserts `solved.getScore().hardScore()` is zero on
  the nominal scenario — extend this style of test whenever a new hard constraint
  is introduced, and don't consider the change done until it passes.
- Domain class/field names stay in French business vocabulary (`Animateur`,
  `Creneau`, `typologie`, `joursIndisponibles`) to match the spec; code
  comments and non-domain identifiers are in English.
- Typologies de jeu are a CRUD referential (`typologie` table, `/api/typologies`),
  not a Java enum — `Stand.typologiesProposees`/`Animateur.competences` reference
  ids validated against that table (FK-enforced), so new categories can be
  created from the `/typologies` admin page without a code change.

## Documentation rules (keep this structure)

The doc layout is intentional — respect it when adding or updating docs.

1. **One root memory file**: this `AGENTS.md`, plus the directory-scoped
   `src/main/webui/AGENTS.md` for the frontend and nothing else. Never split
   repository memory across `CLAUDE.md`, `.github/copilot-instructions.md`,
   or similar files.
2. **`README.md` (English) and `README.fr.md` (French) are an introduction and a local quickstart, nothing more**: a
   short presentation of the application, then the quick start (*Démarrage rapide*) — « Essayer »
   (the published image through `docker-compose.yml`) and « Développer »
   (`./mvnw quarkus:dev`) — and a pointer to the documentation. A short intro
   and a closing documentation index table are allowed; the functional
   inventory, the configuration and everything else technical go to `docs/`.
3. **All written documentation is a section of the showcase site**, under
   `site/src/docs/`, and the site publishes it under `/docs`. It is written for
   the person who reads the site, never as a copy of repository files: a guide
   speaks to its reader ("vous"), is named after what they want to do
   (« Préparer votre première édition »), and never says anything about the
   documentation itself ("cette page", "voir la doc"). Three parts, one folder
   each; the folder's `index.md` is the part's home, and its front matter
   (`titre`, `pour`, `docs:`) names the part, says whom it is for and lists its
   pages in reading order — a page missing from that list fails the site build and
   `DocumentationStructuralTest`:
   - **Les règles du jeu** (`regles/`) — for the organiser, the stand lead, the
     person discovering the product: task guides, with no class name, route or
     variable, naming the screens as the interface does;
   - **Installer chez vous** (`installer/`) — for whoever hosts the application:
     install, configure, secure, back up, update; `variables-environnement.md`
     is the complete inventory, checked against `application.properties`
     (a new variable is added there);
   - **Comprendre comment c'est fait** (`comprendre/`) — for whoever develops or
     audits: architecture, model, constraints, API, MCP, import/export, build.
   A link between pages is a relative `.md` link; a link to anything outside the
   site (code, an ADR, the OpenAPI contract, this file) is written
   `repo:path/from/the/repository/root` and becomes a GitHub link; a screenshot is
   `![alt](/images/fr/x.webp "caption")` from `site/src/images/`; a diagram is
   `![alt](repo:docs/diagrammes/x.svg)`. A link to a page that does not exist
   fails the build. The design of these pages is the « Documentation » section of
   `site/design.md`. **`docs/` keeps only what serves contributors and tools**:
   `decisions/` (never published; linked on GitHub), `schema/` (the OpenAPI
   contract and the scenario schema), `diagrammes/` (PlantUML sources and SVGs;
   the pages show the SVGs), `licences-tierces.md` (generated; the site shows it
   in the hosting part), `memoire-du-projet.md` and `perimetre.md` (the product's
   scope). Adding a topic means adding a
   page to the right part and its slug to that part's `index.md` — not a new
   root-level file and not a new README section.
4. Docs are written in **French and in English**, page for page. The French
   page is the source: `site/src/docs-en/<part>/<page>.md` is its twin, named
   by the `twin: <fr part>/<fr page>` of its front matter, with the same
   headings, lists, tables, code blocks and **link targets byte for byte** (only
   the link text is translated; the build turns the targets and anchors into
   the English pages' and fails on a page without twin or on a different shape,
   `site/scripts/docs-twins.mjs`). The English parts are `rules/`, `install/`
   and `build/`, published under `/en/docs/`; their `index.md` lists the English
   page names in `docs:`. Changing a French page means changing its twin in the
   same commit. Keep the existing tone and Markdown style (tables for
   enumerable facts, fenced code blocks for commands).
5. When behaviour changes, update the doc that owns it. Two owners are **not**
   Markdown files, and writing prose instead of touching them is the mistake
   this rule exists to prevent:
   - **new endpoint → the OpenAPI the application publishes**, which is the
     contract (audit #392, question 12). The `site/src/docs/comprendre/api-*.md` pages do not list endpoints
     and must not start: they carry what a schema cannot express — the
     cross-cutting invariants, the business trade-offs, and the traps that cost
     half a day. Add to them only when there is such a thing to say. The
     committed `docs/schema/openapi.json` is refreshed by `npm run api-schema`
     (from `src/main/webui`, like every npm command here), and `npm run
     api-types-check` fails when the frontend's hand-written models drift from
     it;
   - **new constraint → `ConstraintCatalog`**, which `GET /api/constraints`
     serves and which is therefore the documentation the application itself
     hands out. `site/src/docs/comprendre/pourquoi-ces-regles.md` no longer enumerates the constraints and
     must not go back to it: it answers *why* a rule exists and what it costs,
     which the catalogue's one-line description cannot carry;
   - new business capability → the guide of `site/src/docs/regles/` that owns it
     (or a new guide, for a new task); new command/CI/tooling →
     `site/src/docs/comprendre/demarrer.md` or `ci-et-livraison.md`; anything touching the version contract, the
     release flow or the Docker image tags → `site/src/docs/installer/versioning.md`.
   - a flow, a lifecycle or the model drawn in `docs/diagrammes/` → its
     `.puml` (PlantUML), then `./mvnw validate -Pgenerate-diagrams` and commit
     the regenerated `.svg` with it. `DiagramsStructuralTest` fails on a
     stale SVG, a participant or method that no longer exists, a cited route
     that does not, and a state diagram that drifted from its enum — the
     conventions it relies on are in `site/src/docs/comprendre/conventions-du-depot.md`.
6. **Architecture decisions go to `docs/decisions/`**, one file per decision,
   named `NNNN-short-title.md` and listed in `docs/decisions/README.md`. A
   decision record answers *why*, where the pages of the site answer *what*
   and *how*.
   Write one when a choice closes off alternatives that a future reader would
   otherwise reopen — a schema shape, a solver mechanism, a classification
   rule. Never rewrite a past decision: when it is revised, set its status and
   link forward to the one that replaces it. The chain of revisions is the
   value; the latest state alone is not.
   Two rules keep these records publishable: **no issue references** (they
   point at a backlog that stays private; `DocumentationStructuralTest`
   refuses a `#123`) and **no client operating data** —
   figures are allowed only when they are reproducible on a scenario versioned
   under `src/main/resources/scenarios/`.
7. Don't create planning/notes/tracking Markdown files in the repository.
   `site/design.md` is not one of them: it is the specification of the
   showcase's design system (tokens, faces, rules, controls), read before any
   change to `site/`, and it changes with the design it describes.

## Dependency updates

Renovate manages them (`renovate.json`, one file — keep the config there, and
document behaviour changes in `site/src/docs/comprendre/renovate-et-dependances.md`). What a Quarkus or
Timefold bump must be validated with, how a Renovate PR regenerates the licence
inventory and re-dispatches its own checks, and which labels trigger the
scenario workflow are the `dependency-update` skill.

## Working conventions

- Code and comments in English, domain names in French business vocabulary —
  the glossary and the test that enforces it are in *Language of the code*
  below.
- **Commit messages are short.** Subject under 72 characters, conventional
  prefix, no trailing period. Subjects become the body of the GitHub release
  (git-cliff, `cliff.toml`, written by `release.yml`), so write them for the
  operator who will read those notes; three things file an entry under « ⚠️ Attention » — a `!` after the
  prefix, which means a MAJOR rupture, and the two reserved scopes that warn
  without bumping the major: `contraintes-legales` for a new or hardened legal
  constraint, `attention` for any other change an operator must act on at
  upgrade time (a rescaled setting, a value to convert by hand). See
  `site/src/docs/installer/versioning.md`. A body only when it carries what the diff
  cannot — the why, an option rejected on the way, a consequence at
  deployment — and then three to five lines, not thirty. No body at all is a
  perfectly good outcome. Never restate the diff, never narrate the work that
  produced it, never list the files touched: the reader has `git show`. Two
  trailers and no others: `Signed-off-by` (`git commit -s`) and
  `Co-Authored-By: Claude <noreply@anthropic.com>` where an
  assistant helped — without a model version, which ages badly and teaches
  nobody anything. `.github/scripts/check-commits.sh` holds these rules on
  every pull request.
- **A file several branches extend is cut so that they do not collide**
  (`site/src/docs/comprendre/conventions-du-depot.md`): a section of the guide
  « Passer de la 3.x à la 4.0 » is a file of its own under
  `site/src/docs/installer/passer-a-la-4-0/` (and its twin under
  `site/src/docs-en/install/moving-to-4-0/`, same file name, same `ordre:`);
  a page never writes the number of rules out, it writes
  `{{ regles.total }}`, and code says « every rule of the catalogue »
  (`DocumentationStructuralTest`); the fingerprints, the decision index, the
  JSON contract (one key per line) and the MCP renames are sorted lists merged
  as a union of lines (`.gitattributes`), their test putting the order back;
  `messages.en.json` is sorted by id (`npm run i18n-check`).
- **Public links go through `ApplicationLinks`, never through concatenation.**
  URLs printed outside the app (notification mails, individual PDFs) target
  **Angular SPA routes** (`src/main/webui/src/app/app.routes.ts`), not JAX-RS
  paths: the API is mounted under `quarkus.rest.path=/api`, so
  `UriBuilder.fromResource(...)` would yield `/api/echanges` — the JSON
  endpoint instead of the screen — and two of the three links have no resource
  to derive from. One method per link there; renaming an Angular route means
  renaming it there too.
- **A refused request throws `BusinessError`; a resource never writes a
  `try/catch` for it.** The sealed hierarchy (`Invalid` → 400, `NotFound`
  → 404, `Conflict` → 409, `Stale` → 409 with a `code` the frontend switches
  on — a write based on an out-of-date read, issue #362) carries the status,
  and `BusinessErrorMapper` switches over it exhaustively. It extends `IllegalArgumentException`, so a
  plain one — thrown by a library, or by nobody on purpose — still falls
  through to its 500 and its Sentry alert; that difference is the point.
  Choose the variant by where the id came from: a path segment that names
  nothing is `NotFound`, a body field that names nothing is `Invalid`.
- **Inject `ObjectMapper`, never `new ObjectMapper()`** — a bare one lacks the
  modules Quarkus registers (JSR-310), which forces records to flatten
  `LocalDate`/`Instant` fields to `String` and only fails at write time.

## Language of the code

Three rules, and a glossary that settles what "domain vocabulary" means. The
first is checked by `LanguagePolicyStructuralTest`, which reads the backend
sources and fails on a French comment block or a French declared name. The
other two are conventions this file owns — and the test only catches the most
visible half of the third, a French word that carries an accent.

1. **Prose is English, business names are French.** A verb is always English
   (`construire` → `build`, `verifier` → `check`), a common noun is always
   English (`cible` → `target`, `charte` → `theme`), word order is always
   English (`PlanningPdfGlobal` → `GlobalPlanningPdf`). Only the words of the
   glossary below stay French, because they name a row of the staffing workbook or
   a legal notion. `listCreneaux()`, `getAnimateur()` and `animateurId` are
   therefore already correct and must not be "fixed".
2. **Touch a test, rename its method to English.** The 600-odd French test
   method names are deliberately left alone — they are read in a surefire
   report and nowhere else — but a test whose body you change leaves with an
   English name. The debt shrinks where the work happens instead of being
   paid in one indigestible commit.
3. **The glossary below is the vocabulary of the English prose.** Writing
   "créneau" in a javadoc is as wrong as writing `verifierHoraire`: the prose
   says *timeslot* while the code says `Creneau`, and that pairing is what
   makes the two readable together.

| Java / SQL | English prose | Note |
| --- | --- | --- |
| `PlanningEvenement` | *the planning solution* | `Evenement` because the product schedules any event, not one festival ; the YAML section and `dateDebutFestival` keep their name, they are on the wire |
| `Animateur` | *animateur* | **not translated** — "volunteer", "staff" and "instructor" each drop something the French word carries, and the minor/adult regime hangs on it |
| `Stand` | *stand* | same word in both languages |
| `Creneau` | *timeslot* | |
| `PosteAffectation` | *seat* | one instance per seat to fill, never "assignment slot" |
| `Emplacement` | *location* | the physical place a stand sits on |
| `VerrouillagePlanning` | *lock* | |
| `DemandeEchange` | *swap request* | |
| `Typologie` | *game category* | a CRUD referential, not an enum |
| `Polyvalent` | *polyvalent* | the animateur holding the one typologie flagged `polyvalent` (formerly `ninja`, renamed in 4.0): eligible on any stand, a reinforcement and never a specialist |
| `Horaire` | *opening hours* | |
| `ConsigneEdition` | *consigne* | **not translated** — "directive" and "instruction" both lose what the French word carries: an order received from outside (an arrêté) and relayed as such to the whole event. Its *bande* is *the band* in prose; `PrereglageConsigne` is *a preset* |
| `Vacation` | ***shift*** | false friend: English *vacation* means holidays |
| `Amplitude` | ***opening span*** | false friend: English *amplitude* is about oscillations |

The last two matter more than they look. `Vacation` and `Amplitude` are the
words of the staffing workbook and stay in the code, but an English sentence that
uses them bare says something else entirely — "the animateur works two
vacations" reads as two holidays. Write *shift* and *opening span* in the
prose, keep `Vacation` and `Amplitude` in the identifiers.

**Both public tokens say `token` all the way down.** Java, the SQL column
(`animateur.access_token`, since `V52`), the JSON key (`accessToken`) and the
HTTP path (`POST /api/animateurs/{id}/token`) were aligned together in issue
#186 — before that, one thing carried three names and each one had to be
explained where it showed. What stays French is the **path parameter** of the
espace itself (`@Path("/{jeton}")`, route `animateur/:jeton`): it names a
variable, never a published segment, so the links already printed on the PDFs
are unaffected. `jeton` is in the glossary for that reason, and for that scope:
the espace's path parameter and the identifiers that carry it. The credential
itself is `token` everywhere it is stored or serialised — a `jetonAcces` would
be as wrong after this as before. The subscription token of issue #324 carries no such history,
so it says `token` everywhere the credential appears — column
`animateur.abonnement_token`, JSON key `abonnementToken`, path parameter
`@Path("/{token}")` — while the *concept* is named `abonnement` in the
identifiers and the URL (`/api/abonnements`), as `Alerte` and `Fragilite`
already are, and *subscription* in the English prose.

A JSON key is a contract, not an identifier: `JsonContractTest` freezes the
keys of every exposed type in `src/test/resources/json-contract.txt`. Renaming
an accessor or a record component moves a key on the wire, and that test is
what makes it loud instead of silent.

**A response key is present and holds a value, unless its field says
otherwise** — the contract declares it so, by one rule and two spellings.
`api/PresentUnlessDeclared` (an OpenAPI build filter) makes every property of
a schema that is only ever a response `required`: never write
`requiredProperties` on such a type. A field that may be `null` on the wire
carries `@Schema(nullable = true)` on its record component or field; a key its
type drops instead (`@JsonInclude(NON_NULL)`) carries the `x-absent-when-null`
extension. A schema a request body reaches — alone or also returned — keeps
`required` as "the server refuses the request without it", which only its
`@Schema(requiredProperties = …)` can say; never put `@NotNull` there, the
description must not start refusing requests. `NullabilityContractStructuralTest`
holds what the Java type gives away (a boxed value or an `Optional` is declared
nullable or argued never null, a primitive never is, a dropped key carries the
extension), and `testing/ContractNullabilityCheck` — a RestAssured filter on
every `@QuarkusTest` — fails the very call whose response holds a `null`, or
misses a key, the published contract forbids: that is the net for what no type
can tell, so a nullable field needs a test that receives it null.
`npm run api-types-check` then holds `models.ts` to the same two facts, on the
schemas a response reaches; a field the frontend knowingly types without
`null` is argued in `nullAssume` of `scripts/api-types-mapping.json`.
A row another row carries emptied of all but its id (the animateurs and the
stand of a `ContrainteAdHoc`) is described as `ContrainteAdHoc.IdReference`
(`@Schema(implementation = …)`), not by making the keys of `Animateur` nullable.
