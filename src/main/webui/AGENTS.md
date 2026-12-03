# AGENTS.md — Frontend (`src/main/webui`)

Directory-scoped memory for the Angular frontend, loaded when a session works
under `src/main/webui`. The root `AGENTS.md` holds everything else — the i18n
rules, the language policy, the domain invariants, the documentation rules —
and this file does not repeat them. When one of the three frontend rules the
root file keeps changes (no new dependency, one question = one screen, both i18n
halves), change it there.

Angular 22 application in `src/main/webui`, built during `mvn package` and served
as Quarkus static resources by the **Quinoa** extension (`quarkus.quinoa.*` in
`application.properties`). Single deployment, no Node server in production; in
`quarkus:dev` Quinoa runs `ng serve` and proxies it on port 8080.

- Standalone components only (no `NgModule`), `signal()` / `computed()` for
  state, new control flow (`@if` / `@for`) in templates, lazy-loaded routes in
  `app/app.routes.ts`. A read-only screen loads through `resource()` — the
  loading and error states are the resource's, not hand-written signals, and a
  superseded request is discarded by it; `core/resource-state.ts` keeps the
  last good value on screen across a failed reload and words the failure.
  The stores and services of `core/` expose **read-only signals** only
  (`private readonly _x = signal(…)` and `readonly x = this._x.asReadonly()`):
  a page reads, the store writes, and a write from outside goes through a
  method of the store. `scripts/check-readonly-stores.js` (`npm run
  stores-check`, run in CI) refuses a public writable signal in `core/`; a
  spec that needs a store holding fixtures seeds it through
  `core/testing/seed-store.ts`, never by writing the signal.
- UI built with **Angular Material** (Material Design 3). The theme lives in
  `src/material-theme.scss` (`mat.theme()`, azure/blue palettes, Inter
  self-hosted under the OFL); **every colour is a `light-dark()` pair of
  `src/styles/tokens.css`**, onto which that file maps every `--mat-sys-*`
  colour, the head weight and the corners (pill buttons, rounded cards, the
  white page sheet on the faint blue shell). Custom CSS reads `--mat-sys-*`
  or `--color-*`, never a literal: `npm run colour-tokens-check` (CI) refuses
  one outside the token file and measures its text pairs at 4.5:1 on both
  schemes. The app has
  no `@angular/animations` dependency: Material components animate through CSS,
  so don't add `provideAnimations*()` back.
- **Light and dark come from the same `mat.theme()` call** (issue #317): with no
  explicit `theme-type` the mixin emits every `--mat-sys-*` colour as a
  `light-dark(light, dark)` pair, and the CSS `color-scheme` of `<html>` picks
  the half. `core/theme-preference.ts` writes it (`light dark` = follow the
  machine, the default; `light`; `dark`), `core/theme.service.ts` exposes it as
  signals to the toolbar's three-state button, and `main.ts` applies it
  synchronously before bootstrap so no frame paints the wrong scheme. There is
  **no second theme block and no parallel stylesheet** — which is exactly why a
  hard-coded colour in `src/styles/` is now a dark-mode bug, not a nit. Three
  colours have no `--mat-sys-*` role and read their own tokens:
  `styles/typologie-colors.css` (a categorical palette has no
  `--mat-sys-*` equivalent), `--app-positive` in `styles/branding.css` (the
  "better" green of an écart or an affinity: Material 3 has no success role,
  so a page needing it reads that variable instead of writing its own pair),
  and `--app-accent` once `BRANDING_COLORS (accent)`
  fills it — `core/branding.ts` writes it as a pair, the configured colour on
  light and an OKLCH-lightened twin on dark, because it is a *text* colour on
  `--mat-sys-surface` in a dozen partials. Deliberately outside the switch: the
  brand toolbar, the OpenStreetMap tiles of the maps, and the
  server-side PDFs — see `site/src/docs/comprendre/frontend.md`.
- Shell: `app/app.ts` is a bare `<router-outlet/>`; the admin chrome
  (`mat-toolbar` + `mat-sidenav`, the solver `app-job-monitor`, the account
  menu holding the logout) lives in `app/shell/admin-shell.ts`, a layout route wrapping every
  admin page. The drawer is **one menu for everybody** in **nine entries**,
  in the order of the edition's cycle (Q48, 4.0) — Accueil, Préparer
  (`/stands`, `/calendrier`, `/animateurs`), Fichiers, Planning (with its
  « Calculer » tab), Diagnostic, Règles, Diffuser (`/publication`,
  `/echanges`), Aujourd'hui, Administrer (`/parametres`, `/editions`,
  `/mesures`, `/demande-personne`, `/debug` — the last two offered to an admin
  only, like the palette): an entry that is one page is drawn as its link, one gathering
  several as a disclosure button (`aria-expanded`, `aria-controls`) over a
  `role="group"` named after it, folded and remembered by `core/nav-collapse`;
  a lecteur sees the same entries. Préparer, Planning, Diagnostic, Diffuser
  and Aujourd'hui carry a step mark — done, under way, to do, a shape each —
  read by `shell/pastilles-etapes.ts` from the home checklist's own states
  (`core/etat-edition.store`, re-read after a solve, a day read, a
  publication), never judged a second time. The pages kept their 3.x addresses, so no
  bookmark moved; `nav-groups.spec.ts` holds the nine and their sub-pages, and
  a screen answering a variant of another's question is one of its tabs, hosted through
  `core/onglet-hote.ts` (the tab read from `?onglet=` and followed, written
  once when the reader moves, a hosted screen with unsaved entries asked
  before it is left — on the tab as on the route's `canDeactivate`; a hosted
  screen whose own tabs write `onglet` names the host's tab instead of the
  bare address). The help is the toolbar's « ? » icon, the editions open from
  the edition's menu in the top bar too — its name, an « inactive » pill and
  the counter of the reminders that unfold under the bar
  (`shared/edition-actuelle-bar.ts`); at most one band sits above the content. **An expert's setting is folded, never
  unreachable** (ADR 0090): each screen puts what only an expert sets —
  thresholds and weights, the compute machine, the instance's plumbing, a
  grid's layers — behind its « Réglages avancés » button
  (`shared/reglages-avances.ts` over `core/reglages-avances.ts`), closed by
  default and opened by `?avance=1`; a folded tab still shows when the
  address names it, a folded filter while it filters, and the palette finds
  every tab. Its foot lists the news and the
  four legal pages in text (the accessibility statement must be one click
  away from every page). While this browser has not opened the news of the
  running version (`core/news-seen`, a chrome preference), the foot's news
  link carries a dot.
  `shell/nav-groups.ts` is the one
  table behind the drawer, the command palette and the `g`+letter shortcuts:
  `buildNavGroups()` the menu, each entry and page with its icon (never shared
  by two), its letter and the tabs or views the palette indexes;
  `buildOffMenuLinks()` the **routes served but listed in no entry** —
  `/aide` (the toolbar's icon),
  `/nouveautes` (the foot of the menu), `/compte` (« Mon compte », opened from the
  toolbar's account menu: the second factor by authenticator app of the signed-in local
  account — the secret, the QR code and the backup codes live in signals only, and the
  gestures that change the factor ask for a recent sign-in), `/comparer` (opened from the
  Versions and Éditions pages) and the Quarkus Dev UI in development; `buildLegalLinks()` the legal pages.
  `nav-groups.spec.ts` fails on a route of `app.routes.ts` that none of the
  three knows. The standalone routes `/login`, `/mot-de-passe` (the page of the mailed single-use link,
  ADR 0094: the token rides in the URL fragment, the page makes the one call that
  chooses the password), `/responsable` (« Mon stand » — what a
  responsable de stand reads outside the administration: the published shifts
  and empty seats of the stands their right covers on the active edition, the
  names only when the server says so, each stand's sheet to print; a
  `responsableGuard` on the shell sends a session holding that right alone
  here, the shell's every call being refused to it; the setting is the card
  « Responsables de stand » of Paramètres › Édition, the right itself the
  Comptes tab's, edition and stands of the edition this browser works in),
  `/rh` (« Conformité RH » — the one screen of an account whose only right is an
  RH one, ADR 0096: it picks among the editions its rights name and shows the
  compliance report, which administrators and RH rights read in the Diagnostic's
  Conformité tab; the same `ConformiteRapport` component, the edition in the
  path of `/api/rh/*`, never `X-Edition-Id`; `responsableGuard` sends an RH-only
  session here), `/mon-compte` (« Mon compte » for those two doors: the same page as
  `/compte` without the shell, linked from `/rh` and `/responsable`; the one route of
  the API they open besides their own prefix is `/api/mon-compte/totp`, a dedicated
  permission naming no other path),
  `/animateur/:jeton` (espace animateur, issue
  #165) and `/mural/:jeton` (« Affichage mural » — the control room's
  television, opened by a dedicated token and no session, ADR 0053: the stands
  of the day with the shift under way and the next one, over the pure
  `pages/mural/mural.ts`; it reads the server every minute and keeps its last
  state offline, turns its pages every fifteen seconds — as many tiles as the
  tiles measured let fit, the closed stands on one line out of the rotation —,
  and `?impression=1` lays the whole day out for print as a table of stands ×
  shifts) render outside it — no admin navigation,
  no admin polling. So does `/impression/:date` (« Impression de la journée »
  — « Imprimer » of the Planning page: the same print layout of
  `pages/mural`, route data `apercu`, read under the admin session from
  `GET /api/affichage-mural/apercu`, never through a token; a 401 sends to
  `/login` like any admin call). The espace has
  five child routes of its own: `/animateur/:jeton` (« Mon planning » — three
  tabs chosen by `?onglet=jour|apercu|coequipiers`, the day on screen carried by
  `?jour=`: the day with its strip, its state band and its seat cards; the
  whole planning as four figures and a frieze coloured by typologie; and « suis-je
  avec quelqu'un ? », the teammates ranked by shared shifts and searched by
  name), `/animateur/:jeton/echanges`, `/animateur/:jeton/disponibilites`,
  `/animateur/:jeton/contacts` (« En cas d'urgence » — the animateur's own emergency
  contact and legal representative, read and written through the token's own
  routes, never a colleague's; optional, ADR 0096),
  `/animateur/:jeton/covoiturage` (« Covoiturage » — « Je viens avec… », asked
  for apart from the declaration on the same collection window, read-only
  outside it) and `/animateur/:jeton/aide`. The espace's navigation is one row
  — Planning · Échanges · Urgence · Aide, short labels so four fit a 360 px
  phone, scrolling sideways beyond — and offers the two collection pages
  only while the collection is open (`collecteOuverte` of the espace view; the
  routes stay served, for a link already sent). « En ce moment / prochain
  poste », the confirmation band and what changed sit above the planning's
  tabs, « Emporter » is one menu button on their row, and
  `espace-contact.ts` puts the organisation's contact at the foot of every
  page and after each « adressez-vous à l'organisation », rendering nothing
  while the view carries none.
- **One question = one screen, its variants as tabs or views in the URL.**
  A functional block is one route and one `app/pages/<block>/` folder; a
  variant of the same question (`?onglet=`, `?vue=`) is a tab of that page,
  never a second route, and a route may be served without a menu entry. The
  palette indexes the tabs and views declared in `shell/nav-groups.ts`, not
  only the routes. Admin routes (children of the shell):
  `/` (default, « État de l'édition » — read in one call from
  `GET /api/editions/courant/etat`, its form decided by the server's phase:
  while preparing, the checklist of the cycle, one line per step with its
  state and a link to the screen that moves it — the solve read in sentences,
  identical coherence anomalies merged with their count, the phase of the
  edition a line that unfolds `shared/phase-edition-control` — the same
  component as Administrer › Éditions, whose gestures (change the phase,
  « Débloquer la structure », « Refiger ») `PhaseEditionActions` confirms and
  runs, a lecteur seeing the phase and no button, and the shell showing
  a band while a published edition's structure is unblocked; during the event, the day under way first, opening
  `/aujourdhui`, and the checklist folded; after it, the archive first; on an
  empty edition, a « Démarrer » block. « À traiter aujourd'hui »
  (`#a-traiter`, where the toolbar's bell lands) is always drawn, and carries
  under it the single feed `pages/accueil/fil-accueil` over the pure `fil.ts`:
  the plan's alerts (`AlerteView` — the night's, a weather alert carrying its
  « Préparer la consigne » link, `lien` of the server), the hard rules the
  last solve broke (`GET /api/constraints`, the rule and its count, never a
  person, linking to Diagnostic › Problèmes), the anomalies of the
  referential (the checklist's « Cohérence du référentiel » line leads to it
  instead of unfolding) and the local history of the application's messages,
  sorted by gravity — blocking, to check, message — then newest first, and
  narrowed by `?type=alertes|blocages|coherence|messages` read from the address;
  only the messages are read and cleared),
  `/demande-personne` (« Demande d'une personne » — a page of Administrer
  offered to an admin only, one question and no tab: a person asks what the
  application holds of them (GDPR article 15) or to be erased (article 17).
  The search by address or name (`POST /api/demandes-personne/candidats`, edition
  by edition) only proposes; the administrator confirms the fiches, one per
  edition and possibly two spellings, reads the preview of both outcomes (rows
  per table, what stays, what is emptied, what goes; the copies before a wipe
  that would be deleted; what no outcome can reach), says who asks and how the
  identity was checked (two closed lists, which the server insists on and
  records, never a name), then exports one PDF, anonymises or deletes — the
  last two only once the preview was read, behind a confirmation;
  `pages/demande-personne/`, `core/api/demande-personne-api.ts`, ADR 0146),
  `/debug` (« Débogage » — the raw and the technical only, a page of
  Administrer offered to an admin, also reached by its address or Ctrl+K: two tabs chosen by
  `?onglet=resolution|verifications`, the raw analysis with the version, the
  application versions that opened the database (`GET /api/debug/versions`)
  and the API docs, and the checks — test notification, test exception, test
  mail, Mailpit, pgAdmin),
  `/parametres` (« Paramètres » — tabs chosen by
  `?onglet=edition|notifications|legal|organisation|calcul|mural|comptes|instance|historique|mcp`:
  the four sections of the edition's parameters, one per
  `/api/parametres/{section}` — « Notifications » (the e-mails it sends of
  itself, `parametres-notifications`), then, under « Réglages avancés »,
  « Légal » and « Organisation » (`parametres-section`: every threshold of the
  section on one form, the same values the rule rows of `/regles` edit, each
  save re-reading the record) and « Calcul » (`parametres-calcul`: the
  instance's solve budget shown, never edited — ADR 0110 —, the end-of-solve
  mail, the start of the evening, the polyvalent typologie) — and the last two, the
  journal (« Historique », its « Connexions » tab `?onglet=connexions`,
  described below) and « MCP »: the edition's own settings that no rule
  reads — its name, its guichets (the collection of availabilities, the foire au
  planning, the covoiturage that follows the collection — each opened and
  closed here with its dates, Échanges and Disponibilités keeping one line of
  their state, `shared/guichet-etat.ts`), the weather alert (`#meteo`, `pages/parametres/parametres-meteo`
  — thresholds, a preset suggested per phenomenon, the last query's state,
  « Tester maintenant » and the Open-Meteo attribution) and the
  organisation's contact shown in the espace —, the wall
  display links — created, shown once with their QR code, revoked —, and
  « Instance », what the operator configured and what holds for the whole
  database — nightly backup, « Prêt pour l'événement »
  (`pages/parametres/instance-sante-card`, which also announces an edition
  due for purge and its day) and the administrator's read-only « Journal de
  conservation » (`pages/parametres/journal-conservation-card`: what the
  instance purged or pseudonymised, never a name), the outgoing webhooks
  (`pages/parametres/webhooks-card`, its form and its delivery log in
  dialogs; a secret shown once, never read back), SQL dump, the single-key
  shortcuts of this browser, and « Date et heure simulées »
  (`pages/parametres/horloge-simulee-card`, over `PUT /api/horloge`), shown
  only where the server allows a simulated clock, which the toolbar's
  hourglass links to; `?onglet=globaux`, its former name, still reads as
  `instance`, for the backup mails already sent), `/regles`
  (« Règles du planning » — four tabs chosen by
  `?onglet=ajustements|verrouillages|consignes|regles`: first the three of
  the former « Consignes au solveur » (described below), the adjustments the
  default; then « Règles » (`legal` and `qualite`, its two former tabs, still
  read as it), in three blocks the catalogue files — `blocOfRule`, from
  `legale` and `niveauReglable`, never from a rule's name, since rules merge:
  « Obligations légales », read only, each row linking to Paramètres › Légal
  where the thresholds are written (they are edited nowhere else, here or in
  Organisation); « Politique de l'organisation », each rule with its level —
  obligatoire, forte, normale or légère, written by `PUT
  /api/constraints/{name}/niveau` (ADR 0106, 0111; the screen keeps the four,
  « normale » being every rule's default) — and its exact weight in the panel,
  offered to a preference only; and « Avancé », the rest, folded by
  `?avance=1` (ADR 0090) and opened by a `?regle=` it holds. The switches,
  levels and weights are written on the tab's « Enregistrer »; `?regle=<name>`
  opens that rule's panel — long text, exact weight, history of its
  settings —, the stable address the Diagnostic and the reading of the score
  link to),
  `/stands` (« Stands » — three tabs chosen by `?onglet=`, the third
  `?onglet=typologies`, « Typologies » (described below): the table, filtered
  by `q` and by the `?typologie=` and `?emplacement=` chips its « Filtrer » menu sets, every column
  sorted by `?sort=&dir=`, a name — or Entrée — leading to the fiche with
  that sort, a game category to `?onglet=typologies`, a location to the other tab,
  « Ouvert » the open days and seats read from the openings report and, once
  a plan holds somebody, « Couverture »; « Ajouter » the guided creation
  `stand-creation-dialog.ts` over the pure `stand-creation.ts`, whose last step
  writes the stand's row through `PUT /api/ouvertures-stands/grille`, with the
  pure grid reader `grille-horaires.ts` it keeps beside it — a
  failure of that second call keeping the stand, a retry sending the hours
  alone —, « Édition groupée » the bulk edit of the ticked stands or else of
  the rows shown, and « Dupliquer » the stand form on a copy; and `?onglet=lieux`, « Lieux »
  — the `pages/emplacements` component drawn in a
  `@defer`, a map of every located place drawn by `lieux-map.ts`, whose
  dragged marker saves the position with no dialog, a sorted table with the
  stands attached. The two tables write the same `q`, `sort` and `dir`, each
  only while it is on screen (`viewParams` of `core/reference-table-page.ts`);
  the page follows `queryParamMap`, a link to the Lieux tab from the table
  reusing it. `?edit=<id>` is sent by the route's `standEditToFiche` guard —
  run again on a query-only change (`runGuardsAndResolvers`) — to
  `/stands/<id>?modifier=1`, the Lieux tab keeping its own `edit`),
  `/stands/:id` (« Fiche stand » — the
  head of one stand, « Modifier l'identité » the stand form cut down to its
  identity, `?modifier=1` opening it on arrival; its recurring model and its
  dated plages edited in place (`stand-modele-editor.ts`, `stand-plages-editor.ts`);
  its seats after a solve, an empty one opened in the Siège panel of the
  Planning page — on a day of the event once the grid is frozen, the day's
  seats and who holds them first; its
  history; « Règles », folded, the condensed form, and the whole stand form
  behind « Modifier les règles ». « précédent / suivant » walk the table in
  the order of its `?sort=`, over the pure `pages/stands/stand-order.ts` the
  table reads too),
  `/animateurs` (« Animateurs » — three tabs chosen by `?onglet=`: the
  roster, `?onglet=competences` the grid of competences and
  `?onglet=disponibilites` what the animateurs declared, whose own
  `covoiturage` tab is `?onglet=covoiturage`; the roster: every name a link to the fiche, Entrée on a row too,
  carrying the list's view — `q`, `sort`/`dir`, the acknowledgement,
  category, wish, minor and manager filters — in the fiche's URL; the
  consultation dialog is gone), `/animateurs/:id` (« Fiche animateur »
  — one person on one page and every gesture on them: a head of actions — the
  espace link copied, the planning mailed through the service the MCP tool
  `envoyer_planning_animateur` uses, the reminder, the PDF and the ICS, the
  whole planning locked or released, the adjustment form pre-filled on the
  person, the fiche's form — and « précédent / suivant » through the list's
  view, rebuilt by the pure `pages/animateurs/animateur-roster.ts` the list
  itself reads; seven foldable sections read in one call from
  `GET /api/animateurs/{id}/fiche`, which narrows the Équité and Fragilité
  reports to that person rather than recomputing them, the first three open
  and `?section=` — or a `#fragment` — opening and scrolling to another:
  identity, the availability strip whose day, clicked, is made unavailable by
  `PUT /api/animateurs/{id}/jours-indisponibles/{date}` — its seats of that
  day freed in the same call and each offered to the bench dialog of the Siège
  panel, a locked one kept in place and named with a link to the locks, ADR
  0056 —, the planning read on time (`animateur-timeline.ts`, the former
  « Timeline animateur » screen, drawn only while its section is open and read again
  after every gesture of the fiche that moves the plan, every shift a link to
  `/journee?date=&siege=`), load and fairness with the radar
  (`equite-radar.ts` over the pure `radar.ts`, `?axes=` and `?comparer=`),
  the competences edited in place — one person's, the grid staying the bulk
  entry —, the fragility with « Verrouiller » and « Former », the follow-up.
  Every animateur name of the application links here),
  `/animateurs?onglet=competences` (« Compétences » — the animateur × typologie
  grid of appreciations and wishes — the heart of a cell, or S —, saved row by
  row; a spreadsheet block pastes from the current cell after a preview,
  `?animateur=` narrows it to the person the Animateurs form or the fiche sent
  — the only bulk entry of appreciations, the form shows them read-only, with
  no CSV export or import),
  `/fichiers` (« Fichiers » — the two halves of one gesture, export, correct
  in the spreadsheet, import back, and what closes an edition: three tabs
  chosen by `?onglet=importer|exporter|archive`. « Importer » is
  `pages/imports/importer-panel`, one card chosen by `?cible=` — the scenario
  file (the default, the workbook of a whole edition), the animateurs' CSV,
  « Exemples » (`pages/imports/exemples-card`, the bundled scenarios under a
  readable name and one sentence from the pure `exemples.ts`, never a file
  name) and « Vérifier un fichier » (the YAML validator). The CSV of every
  other referential and the stand matrix are gone (ADR 0128): a `?cible=`
  naming one falls back to the scenario card;
  the animateurs card takes cells pasted from a spreadsheet (`collage-tableur.ts`
  over the pure `collage.ts`, which reads the quoting of Excel and LibreOffice)
  and, once written, links to the Animateurs list narrowed to its rows —
  `?ids=` (`core/imported-rows.ts`).
  « Exporter » is `pages/exports/exporter-panel`, the CSV archive and the
  scenario file; « Archive » the end-of-event ZIP the server streams,
  `pages/exports/archive-evenement-card`, which the home screen links to once
  the event's last day is past. The Animateurs screen opens the same import
  card in a dialog through `shared/import-button.ts`, without leaving the
  list),
  `/publication` (« Diffuser » — what reaches real people, two tabs chosen by
  `?onglet=envoyer|documents`. « Envoyer »: the publish button with its count
  and the sentence saying both its effects, the review table — one row per
  person, ordered by `?tri=nom|ampleur`, minor changes folded by
  `?mineurs=masques`, each row a checkbox that **defers** that person's message
  rather than dropping it, ADR 0047 —, then the permanent table of every
  person (`envois-table.ts` over the pure `envois.ts`, read from
  `GET /api/planning/publication/etat`): the version they were last sent, the
  state of their latest mail — sent, failed with its cause, no address,
  deferred —, the night's reminder, the latest reminder of the silent, the
  acknowledgement, and per row « Renvoyer son planning », « Relancer »,
  « Différer »; filtered by `?filtre=a-prevenir|echec|sans-email|silencieux|differes`
  and `?jour=` (the day rule of the Journée's « Changements »). The deferral is
  shared by the two tables through the page-provided `PublicationSelection`,
  never the URL. « Documents »: the four files the plan becomes, each saying
  who it is for; a screen of its own since issue #320, so the solver page only
  solves), `/calendrier` (« Calendrier » — the timeslots, a stand's hours
  being the plages of its fiche; the
  generator's gabarits first — templates (the former
  journées types, ADR 0126) and their calendar, `pages/creneaux/gabarits-card`
  over `GenerateurCreneauxApi` (`/api/generateur-creneaux`, the one client of
  the generator: gabarits, calendar, `apercu`, `application`, `retrait`,
  recognition); the « Générer des créneaux » menu offers its three sources
  (gabarits, the stands' hours, a recurring pattern, each previewed before it
  writes) and the recognition, a single timeslot typed by hand being the
  « Ajouter un créneau » button beside it; withdrawing a date from the calendar
  keeps its timeslots; the grid check is a band read
  by itself on every visit and after every write),
  `/stands?onglet=typologies` (every count
  links to the list it counts, the polyvalent category is ticked in the table, and
  three columns read the computed plan: seats, hours, assigned without the
  skill),
  the first three tabs of `/regles` (the former « Consignes au solveur » —
  what the next solve must
  respect, chosen by `?onglet=ajustements|verrouillages|consignes`:
  the manual adjustments (the API path and the domain type keep the
  `ContrainteAdHoc` name; `?personne=` narrows the table to the rows naming
  someone, by name or id, and `?ids=` to the rows a problem named), the locks
  (`?animateur=`) and the consignes (a band an arrêté closes for every stand on
  a date, the compensation chosen, the presets; issue #4 / ADR 0043;
  `?date=…&nouvelle=1` opens the form on that date, `date=demain` on the day
  after the server's today, and `&prereglage=` fills it with that preset — the
  link of a weather alert; nothing is posed before « Enregistrer »). Each tab emits `changed` after a write, and the
  page then offers « Relancer le calcul » in place — incremental after a
  consigne only, the full solve once an adjustment or a lock was written: an
  incremental re-solve pins every seat still valid),
  `/journee` (« Planning », the former Journée, issue #712 — the plan at the
  top: the title on one line with the renderings beside it and the publication
  state — the people `GET /api/planning/publication` counts as to be told, read
  with the plan on every re-read, « Jamais publié », or nothing; « Publier »
  only leads to Diffuser, hidden to a lecteur —; the day chosen on
  a foldable mini-month, `pages/journee/mini-mois.ts` over the pure `mois.ts`,
  each day marked with its empty seats, its reading, its lock and its
  consigne, « aujourd'hui » being the server's date from `ConsignesStore`;
  the stand and animateur filters as `shared/selection-recherche` autocompletes;
  the relecture as one line (`relecture-barre.ts`) — one count of the empty
  seats and the breaks without relay, leading to the Diagnostic's problems
  (`?sieges=vides|verrous` still narrows the table from the address), and the state of the day — À relire, Relue
  (the date) or Figée (ADR 0121) — as a button opening the three-valued
  control with the comment (`relecture-dialog.ts` over `validation-panel.ts`;
  « Figée » asks first; a lecteur sees the state and no button; written
  through `PUT /api/etats-journee/{jour}`); the consigne in one line while the day has one (`consigne-ligne.ts`); « Imprimer »
  (`/impression/:date`) and a « Plus » menu — « Afficher sur la TV » (Paramètres ›
  Affichage mural), lay a consigne on the day, refresh —, the legend and the
  keyboard help of the rail and the table folded behind their « Légende »; a
  re-read keeps the rendering on screen, the bar over it. Beside the four views, two tabs in `?onglet=` through
  `ongletHote` (Q49, 4.0; the toggle carries both, and on either the plan is
  neither read nor written to the address, coming back re-reads it):
  `calculer`, « Calculer », `pages/solver/solver-page.ts`, the former
  Solveur page — feasibility first, then, as soon as a plan exists, the
  relecture's progress (`shared/validation-banner`, whether or not this browser
  solved it), « Ce calcul tiendra compte de » read from
  `GET /api/solve/entrees`, each counter a link and a zero muted, the **two**
  buttons each with its sentence on the page — « Calculer le planning », the
  full solve from the plan in place, which asks first once a plan exists with
  « Recommencer de zéro » as an unticked box of that question
  (`ConfirmService.askWithOption`, the cold start then asking once more), and
  « Corriger après un changement », the incremental repair with its perimeter
  dialog —, the queue, the stop, the result in sentences with « Voir le
  planning », « Relire » and « Publier » under it; and `versions`, « Versions du
  plan » (below). Four views chosen by
  `?vue=jour|stand|personne|carte` (ADR 0018: written by the page's one
  `keepViewInQueryParams`, nothing for the default, the rail), « Jour » having
  two modes in `?mode=rail|tableau` (the default — the rail, the table under 600 px,
  where the filters fold behind « Filtrer » — is the absence of both, `journee.ts`' `readView`): « Jour », one day — the table stands ×
  timeslots across the whole width (`calendar-day-vue`, one name per chip,
  empty seats in red, a closed timeslot in a neutral « fermé », a partial
  opening as its hours) or the rail animateur by animateur —, both with « À pourvoir » pinned under the
  hours: the day's empty seats read from the plan the page holds, each opening
  the Siège panel —, the rail with « Pourvus / besoin » pinned at its foot (the
  seats held over the seats open at each hour's peak, the stand filter followed,
  the animateur one ignored: `rail-jour.ts`' `pourvusParHeure`) —, « Carte », the
  day replayed on the emplacement map with one time cursor — and under it the
  load per emplacement, place × span or `?charge=evenement` place × day, over
  the pure `carte-jour/charge-emplacement.ts` —, and « Stand » and
  « Personne », the whole event as two grids (below). A grid's own rendering is
  `?rendu=`. **Four readings left the page in 4.0** — the table by game
  category (the Diagnostic's Besoin), the breaks and the meals (its « Repas et
  pauses »), the synthesis per person (its Charge), what moved since the
  publication (Diffuser › Envoyer) — and « Comparer deux jours » is gone; 5.0
  withdrew the redirections of their addresses and of every 3.x key (`axe`,
  `vue=calendrier|rail`, a rendering in `vue`), read like any unknown one. One
  day selector (`date`, and `jour` read as a date or as the number of the
  former screens; with neither, the server's today when the event holds it,
  else the first day — and the date is always written back, the links to
  Problèmes and Diffuser carrying it as `jour`) and the
  same `stand`, `animateur` and `q` filters in the URL — with `emplacement`
  and `typologie`, the four kept across the views: « Jour » and the two grids
  turn the page from one day to the whole event; the bar
  shows only the filters the rendering on screen reads, and keeps the value of
  a hidden one. « Stand »
  and « Personne » are two readings of the shared
  `pages/planning-grille` (a frozen first column, one tab stop moved by the
  arrows, templates for the header and the cell, a sort asked of the caller),
  as wide as the page — the days share its width and their text wraps, so a
  reading scrolls sideways only on a screen too narrow for its shrunk
  columns —, shown over
  the week of the page's day unless `?portee=jour|evenement` asks for the
  day alone or the whole event, where every cell holds its colour alone
  whatever the density; the summary columns stay the event's whatever the
  span, the frise and the treemap ignore it:
  per stand, a density in `?densite=noms|compteurs|couverture`, closed told
  from empty, a total per day, and the treemap of the former Répartition des
  heures as `?rendu=treemap` (`pages/repartition-heures`, its day in
  `?jourTreemap=`); per person, the days alone in the grid and the frise as
  `?rendu=frise` — the Équité and payroll columns, the always-empty ones hidden
  until `?colonnes=toutes`, and the two CSV files are the Diagnostic's Charge
  (below). The one evening is `EquiteService`'s settable start; the
  fixed 22:00 is the payroll's night alone (ADR 0055). The plan and the breaks
  read once by the page and handed to the rendering on screen — the views under
  `pages/calendar-day`, `pages/rail-jour`, `pages/carte-jour`,
  `pages/planning-stand` and `pages/planning-personne` are its components, not
  routes; a click on any cell of them — a name or a free seat, a shift, a
  stand of the map — opens beside
  the rendering the **Siège panel** (`shared/siege-panel/`, an `aside` labelled
  by its title, focus moved to it and given back on close — to the cell drawn
  in the opener's place, found by its `data-siege-cle`, when a gesture re-read
  the plan meanwhile —, Escape handled on the panel itself; on the rail, whose
  shift labels and names are out of the tab order, Enter or Space on a line
  opens it; the table is one tab stop too, its names, free seats and stands
  walked by the arrows): « Remplacer » (« Pourvoir » on an empty seat; its
  reads a lecteur makes too — the repair suggestions of
  `GET /api/postes/{id}/suggestions`, each with « Affecter », written at once
  through the usual hand-over or placement, and « Aperçu », the before and
  after over the pure `suggestionPreview` of `seat.ts`, « Vers un autre
  siège… » through the move dialog scored by `GET …/simulation` and shown by
  `movePreview`, then « Appliquer » — the writes hidden to a lecteur, disabled
  while a solve or a lock holds the seat —, and « Voir tout le banc », `bench-dialog.ts`, whose
  « Placer » on an empty seat — offered to nobody a lock or a started
  timeslot would refuse — seats and, ticked by default, locks) and
  « Expliquer » (the rules the holder breaks, read on demand); beside them
  Libérer (ticked by default, it also locks the person off that timeslot, as
  an accepted échange does), Marquer absent, Verrouiller, the fiche; every
  write of the panel sends the holder shown as `occupant`, a precondition the
  write holds, and its result carries « Défaire » — the inverse gesture through
  the same routes, the absence undone whole (day off withdrawn, seats given
  back), valid while the panel stays on that seat and refused, with its
  reason, on a seat changed since.
  It reads the plan the page loaded, never one per cell, and asks for the
  candidates on demand; the seat is `?siege=<poste id>`, and `?creneau=` (with
  `stand=`), the bench's old keys, is resolved to a seat once the plan is read),
  `/diagnostic` (« Diagnostic » — what blocks, what is missing, what is at
  risk, as tabs chosen by
  `?onglet=problemes|besoin|risques|charge|conformite`. Problèmes: each card says
  « Où » (its hotspots, each opening the Planning page's Siège panel on that
  stand and timeslot), « Qui » (each name opening `/animateurs/:id`) and the
  gestures `ConstraintCatalog` gives the rule, in its order, « Baisser
  l'importance » last and hidden at the lowest importance
  (`core/importance.ts`); « Qui peut tenir ce siège ? » opens the bench dialog
  in place (`shared/siege-panel/seat-placement.ts`) and its « Placer » fills
  the seat without leaving — on a breach naming the seat's holder it reads
  « Qui peut remplacer ? » and opens the Planning page on that seat; « Où se concentrent les écarts »
  (`pages/problemes/ecarts-pivot*`) sits under the cards, open — `?jour=`,
  sent by the Planning, keeping the cards whose places name that day, a
  removable chip saying it —, narrowed by
  `?regle=` and read along `?axe=`. Besoin: every bound and every day links to
  the screen that changes it, the « avant » margin is a column and a grid
  (`pages/marge/margin-before-grid.ts`), the game category table a column
  « Édition précédente » — the previous edition's absence rate and lost hours,
  for information, matched by id then by name in `pages/realise/mesure.ts` —
  while one exists. Risques (`pages/diagnostic/risques-tab.ts`) stacks three
  screens, each kept as it was and landed on by `?section=fragilite|former|tension`
  (obeyed once the sections above are loaded, then dropped): Fragilité, « À former »
  (`pages/formation`) and Tension (`pages/marge/tension-tab.ts`): the « après » margin
  crossed with the fragility, one column per start hour of the grid, the fill
  the margin's sign and the grade a frame, each cell opening the Siège panel
  of its timeslot. Fragilité: « Verrouiller », « Qui peut remplacer »,
  « Former » per person. The tab components keep their own view state in the
  URL next to the page's key).
  Charge (`pages/diagnostic/charge-tab.ts`) hosts the synthesis of the person
  axis as it was — `PlanningPersonneView` with `view="synthese"`, the Équité and
  Heures reports joined person by person, the two CSV files, the plan the hours
  are read on — and keeps its own state (`nom`, `sort`/`dir`, `colonnes`,
  `sansRepos`, `source`) in the address. The classes of the axis
  bar and legend are the shared partial `styles/planning-axe.css`, attached
  by both pages; its name filter is `nom` because `q` is the fragility's). « Repas et pauses »
  (`pages/diagnostic/repas-pauses-tab.ts`, `?onglet=repas-pauses`, one day at a
  time in `?jour=`) stacks the legal breaks and the meal breaks owed
  (`pages/pauses`), the intendance counted per emplacement
  (`pages/intendance`) and the tight walks (`repas-pauses.ts`), each the
  server's analysis read on the persisted plan; it links to Paramètres ›
  Organisation, where the meal placement is set, and to the « Coupure repas »
  rule of Règles; « Ouvrir le siège » opens the Journée on the seat), `/echanges` (« Échanges » —
  opens on the queue, under the foire's one-line state (`shared/guichet-etat`);
  an accepted swap offers « Prévenir les 2 personnes », a publication
  aimed at those two through `PlanningApi.publishTo`, and « Corriger le
  reste », the incremental solve, on its card; the header counts the requests
  arrived since this browser's last visit, `core/derniere-visite`, a chrome
  preference; `?onglet=stats`, « Statistiques », the aggregates of the foire
  over its window, the edition or two dates (`?periode=`), every figure
  linking back to the queue narrowed by the URL — creation period `du`/`au`
  and `mesure` (what a figure counts beyond a statut: the colleague's answer,
  the requests a delay was measured over) read by the server, `statuts`,
  `dirigees`, `prevalidee`, `jour`, `stand`, `contrainte` — shown as removable
  chips; opened on that tab, the page loads no list), `/aujourdhui` (« Aujourd'hui » — the day-of hub,
  `pages/jour-j/`, `/jour-j` redirecting to it with its query params, for the
  absence mails already sent: a
  search over the whole roster — name, id or phone —, mark somebody absent,
  repair the seats they held — the timeslot under way included, split at
  « now » server-side (ADR 0066) —, « Chercher plus loin » when the first
  twenty candidates hold nobody viable, the new holes told from the published ones, « Prévenir les N
  personnes » through the targeted publication, « Fermer des stands demain »,
  the TV link), `/mesures` (« Mesures d'édition », issue #272, ADR 0113 —
  two views chosen by `?vue=`, hosted by `pages/mesures/`: `realise`, the
  default, and `indicateurs`, the history of every finished solve across
  editions with its delete; the API is
  `/api/mesures-edition`).
  « Réalisé vs planifié » — the gap between the
  published plan and the plan held over the elapsed days, read from
  `GET /api/mesures-edition/realise`: the declared-realised notice, the event's
  figures, the shared `pages/planning-grille` with one line per stand and one
  column per counted day, each cell coloured by its worst gap and opening its
  shifts under the grid — holders named, on this admin screen only — kept as
  `?jour=&stand=`, the totals per game category, and the CSV without any
  person), `/journee?onglet=versions` (the
  Planning's tab: « Versions du
  plan » — the finished solves and the versions of the edition (each saying
  its `origine`: manual, before a solve, published; ADR 0108, read from
  `/api/planning/versions`) in one
  chronology over the pure `versions.ts`, `?editions=toutes` for every
  edition's; two ticked rows, or one and « Plan en place », open
  `/comparer?vue=versions&comparer=a,b`;
  under the table, `pages/versions/edition-precedente.ts` says the Réalisé vs
  planifié measure the previous edition froze, and nothing when there is none),
  `/editions`, `/comparer` (« Comparer deux versions » — one screen,
  `pages/comparer-editions/comparer-page.ts`, two views chosen by `?vue=`
  through `ongletHote`'s `vue` key: `versions` (default,
  `comparer-versions-view.ts`, two lists over `GET /api/planning/versions/comparables`
  and the A/B comparator of `pages/versions/comparaison-panel.ts`, the pair in
  `?comparer=a,b`, the older side the reference) and `editions` — the
  referential delta of `GET /api/editions/{a}/delta/{b}`, the pair in `?a=&b=`,
  served without a menu entry and opened from the Versions and Éditions pages: a summary
  sentence, the banner of a duplication without the people, the two Volumétries
  side by side, one foldable panel per family, each line saying what matched it
  and opening its fiche in the edition holding it through `EditionStore.openIn`,
  which switches the browser's edition),
  `/parametres?onglet=historique` (« Historique des actions » — the nature
  (`?nature=exports|donnees`) and the period (`?depuis=&jusqua=`, instants,
  `depuis` exclusive as the server counts) and one fiche (`?entite=&fiche=`,
  the link of the fiche animateur, of a timeslot's form, of the Siège panel and
  of the concurrent-write dialog) asked of the server, the other filters
  applied to the lines loaded, « Charger plus » asking the next page by
  the cursor of the last line shown; « Calculer »'s « N modification(s) depuis
  la dernière résolution » lands on `?nature=donnees&depuis=<the solve>`;
  `?onglet=connexions`, « Connexions », the admin form login journal of the
  instance — logins, failures, lockouts, with time and address, the same
  whatever edition is selected —, `pages/historique/connexions-admin`, paged
  the same way),
  `/nouveautes` (« Nouveautés » — what the running version brought, read from
  the repository's commit subjects collected at build time by
  `scripts/generate-news.js` into a gitignored `news-data.ts`, and sorted
  under the headings of `cliff.toml`: no endpoint, no stored page, and
  nothing to keep up to date by hand — a plain list of versions, newest first,
  each with its number, date and highlights, a `-rc.N` tag shown as a
  pre-release), the
  four public legal pages `/mentions-legales`, `/conditions-utilisation`,
  `/politique-confidentialite` and `/declaration-accessibilite` (the
  accessibility statement, filled from `planning.legal.accessibilite.*` by the
  deployment it describes), and `/aide`. **5.0 withdrew
  every redirection of a former screen address and every guard translating a
  former query param** (the table is the guide « Passer de la 4.x à la 5.0 »):
  such an address falls through to the wildcard, such a param is ignored like
  any unknown one. Three readings are kept, each for a mail already sent:
  `/problemes` (a redirect to `/diagnostic?onglet=problemes`, the end-of-solve
  mail), `/jour-j` and `/parametres?onglet=globaux`. `/stands?edit=<id>` is not
  one of them: it is a live link, sent to the fiche by `standEditToFiche`. Do
  not add a redirect for a screen that moves without a link already out to
  carry it.
  Adding a functional block means adding a route, a `app/pages/<block>/`
  folder and its line in `shell/nav-groups.ts` (a page of one of the nine
  entries, or the off-menu list), never a new section inside an existing page
  — and never a tenth entry.
- Layout: `app/core/` holds shared services (`api.service.ts` — the only place
  touching `HttpClient`: the verbs, the error mapping, `downloadFile` returning
  a status string and never touching the DOM; `core/api/` — one service per
  resource, owning the `/api/…` paths and the return types, so a page asks for
  the thing and never writes an address — `scripts/check-api-paths.js` fails
  on any literal outside `core/api/`, in `pages/`, `shell/`, `shared/` and
  `core/` alike; its exception list names the `core/` files still carrying
  one, and can only shrink;
  `scripts/check-api-contract.js` (`npm run api-contract-check`, run in CI)
  confronts every address of `core/api/` — path, verb, query parameters — to
  the OpenAPI contract, and refuses a URL it cannot resolve statically;
  `models.ts`; `date-utils.ts`, week starts Monday; `planning-state.service.ts`;
  `reference-data.store.ts`; `reference-crud.service.ts` — save/delete, single
  or in bulk, plus snack-bar feedback shared by the five reference pages;
  `reference-table-page.ts` — the shared half of a referential page: filter,
  sort kept in the URL (`?sort=&dir=`, over `table-sort.ts`: every column, ids
  in natural order, empty cells last), selection keyed on the sorted rows,
  roving tabindex, reload, open by the row's name, duplicate (`duplicate.ts`
  names the copy), « Exporter cette liste » (`csv-export.ts`, the server's CSV
  dialect, what the table shows, a formula-looking text behind a quote as
  the server's `CsvFormulaGuard` writes it; the nominative list of
  `animateurs` is announced to the history before it is
  saved, since the file never reaches the server), paste of a spreadsheet block
  (`paste-rows.ts`, then `shared/paste-preview-dialog.ts`, then one bulk save),
  the two deletes. `typologies`, `emplacements` and `stands`
  extend it and keep only a `ReferenceTableConfig` plus what they do
  differently; TypeScript only, the templates stay per page since that is what
  genuinely differs. `animateurs` stays out — its acknowledgement filters,
  chips and plan column go beyond a config — and `creneaux` because it
  generates and groups its own; both still use `table-sort.ts`, `csv-export.ts`,
  `paste-rows.ts` and the shared row menu, so the five tables behave alike;
  `table-selection.ts` — multi-row selection of those pages, always intersected
  with the displayed rows; `table-navigation.ts` — their keyboard navigation
  (roving tabindex over the rows: arrows, Home/End, Enter to open, Space to
  tick; given the page's injector, the controls of every row but the current
  one leave the tab order after each render), local to a table and never a
  `document` listener. **The way in is the
  quick filter**: arrow down from `table-filter.ts` calls `focusCurrent()` on
  the page's navigation. A roving tabindex is invisible — the row carrying
  `tabindex="0"` sits behind the "select all" checkbox and one stop per
  sortable header, so the Tab count changes whenever a column gains a sort, and
  a feature reached by guessing that count does not exist. Keep that entry
  working, and keep the E2E assertion on the count;
  `text-filter.ts` — accent/case-insensitive
  "contains every term" matching behind those pages' quick filter; `bulk-edit.ts` — the "leave unchanged / add / remove
  / replace" modes a bulk edit applies to one row; `grille-saisie.ts` — the two
  moves of repetitive entry of the entry grid (take the row above,
  apply one value down a column) and the paste of a spreadsheet block, planned
  then previewed then applied (`planCollage`, `applyPaste`), generic over the cell so a grid only says how
  it reads and writes one, and pure so the moves are tested without it;
  `competences/grille-competences.ts` pairs a pasted block by person when its
  first column names people (names or e-mails); `entity-labels.ts` — plural
  entity labels of the bulk actions;
  `solver-job.service.ts` — the poll and the job state, over
  `solver-stream.ts` (the SSE connection, its silence watchdog and its
  backoff) and `score-trace.ts` (the pure splice of score deltas);
  `notification.service.ts`, backed by `MatSnackBar`;
  `keyboard-shortcuts.ts` + `keyboard-shortcuts.service.ts` — the application's
  **only** global `keydown`, armed with the admin shell, see below),
  `app/shared/` holds cross-page components (`job-monitor.ts`,
  `confirm-dialog.ts` — replaces `window.confirm`, `output-panel.ts`,
  `help-blocks.ts` — the one block model and renderer of the two user guides
  (`pages/aide/content/*` and `espace-aide-content.ts` only choose their sections),
  **every page of the menu and every tab that is a screen has its short help**
  (`pages/aide/content/ecrans.ts`, ids `ecran-*`) named by the route's
  `data.aide` / `data.aideOnglets` — `aide-content.spec.ts` fails on a screen
  without one, a short help no route names, or a detailed section nothing leads to,
  `bulk-actions-bar.ts`, `table-filter.ts` — the reference pages' quick-filter
  field, `row-menu.ts` — a row's actions: « Modifier » as an icon named after
  the row, then the « ⋯ » (duplicate, delete, plus the page's own items), `filter-chips.ts` — the active filters as removable
  chips, `empty-state.ts` — an empty referential: what it holds, the previous
  step when it is missing, « Charger un exemple » on an empty edition,
  `row-warning.ts` — a save's warning kept on its row
  (`ReferenceCrudService.warningsOf`), `paste-preview-dialog.ts`,
  `detail-dialog.ts` — the read-only "consultation" view left to emplacements
  and stands (their « Détail » menu item), whose content each page builds in a
  plain `<entity>-detail.ts` next to it — animateurs have their fiche instead,
  `command-palette-dialog.ts` and `keyboard-shortcuts-dialog.ts` — Ctrl+K and
  `?`, `sort-header-name.ts` — the one directive: a `mat-sort-header` holding a
  control must name itself, or the generated sort button borrows that control's
  `aria-label`), and `app/pages/<page>/` holds one folder per route.
- **One global keyboard listener, and it already exists.** Ctrl+K (command
  palette), `g`+letter (navigation — a letter of the destination's label,
  its initial wherever it was free: `g s` the solver, `g a` Aujourd'hui, `g n`
  the animateurs, `g g` the home), `/`
  (the page's filter, marked by `data-page-filter`), `<` and `>` (the page's
  previous and next — the Planning page's day —, buttons marked
  `data-page-precedent` / `data-page-suivant`), `?` (the shortcut list,
  the `g`+letter table included) and Ctrl+Enter (submit the active form) all
  go through `core/keyboard-shortcuts.service.ts`; its destinations are read
  from `shell/nav-groups.ts` — the menu in its order on an empty query, the
  tabs, the off-menu routes and the legal pages on a query only. Single-key shortcuts are
  suppressed while the focus is in a text entry — modifier combinations are
  not, since Ctrl+Enter is meant to be pressed from inside a field — and can
  be turned off on a browser (WCAG 2.1.4: dictation fires one per word said
  outside a field), a chrome preference in `core/single-key-shortcuts.ts`
  offered by the `?` dialog and by Paramètres. Escape is
  deliberately not implemented: `MatDialog` already closes the topmost dialog.
  The four forms that keep an auto-saved draft (fiche animateur, stand,
  consigne, manual adjustment) are the one exception, and it stays inside the dialog: they set
  `disableClose` and route Escape and the backdrop through
  `shared/brouillon-dialog.ts`, which asks before throwing a modified form
  away — through the dialog's own `keydownEvents()`, never a `document`
  listener. Do not add a second `document`-level
  `keydown`; the Konami easter egg of the shell is the one accepted exception.
  Arrow navigation inside a widget — the calendars, the planning grid, the reference
  tables through `core/table-navigation.ts` — is *not* an exception: it is
  bound to that widget's own element, consumes only the keys it uses, and
  leaves everything else travelling up to the global listener, which stops at a
  `defaultPrevented` event. Add a keyboard behaviour that way, never with a
  second `document` listener.
- Bulk edits go through one dialog per entity (`<entity>-bulk-edit-dialog.ts`),
  whose rules live in a plain `<entity>-bulk-edit.ts` next to it so they are
  unit-tested without rendering. Every field defaults to "ne pas modifier": a
  bulk edit only writes what the user explicitly filled in. The **entry grid**
  (`/animateurs?onglet=competences`) is the other
  way in and follows the same law from the other end: a move writes only the
  cells it names — the row it fills, or the one column it runs down — and
  writes them locally, so « Enregistrer » stays the only thing that reaches the
  server and « Annuler les modifications » undoes a move like any keystroke.
  Its moves live in `core/grille-saisie.ts`; each grid contributes an
  `AccesGrille` saying how it reads and writes one cell.
- State flows one way: the solver page pushes the solved planning into
  `PlanningStateService`, calendars read it back read-only and never start a
  solve. Components don't call `fetch` directly.
- **View state — a sort, a quick filter, a chosen view — goes in the URL**, via
  `core/view-query-params.ts`: a refresh restores the screen and the link is
  shareable, with no schema and no browser storage. A **chrome preference** is
  not view state and does not go there — how much room a panel is allowed on
  *this* person's screen is neither shareable nor worth a param, and a param
  would be gone on the next plain navigation, which is the visit the preference
  has to survive. Those go to localStorage, through `core/nav-collapse` (the
  drawer's folded groups), `core/news-seen` (the news read),
  `core/derniere-visite` (a screen's previous visit, what « depuis votre
  dernière visite » counts from) or `core/panel-collapse` (a page panel, e.g. the
  solver's score curve). An unsaved entry is neither, and has its own module:
  `core/brouillon-formulaire.ts` keeps the draft of the four long forms,
  scoped by edition, 24 h at most, sessionStorage for the fiche animateur and
  the manual adjustment — they name people — and never localStorage — its bounds are `site/src/docs/installer/rgpd.md` §7. What is typed and not
  saved is asked of one place, `core/formulaires-modifies.ts`, which those
  forms register with and the « Calculer » tab reads before a solve. The default of a control is
  the *absence* of its param, reading is tolerant (an unknown value falls back
  to the default rather than failing the page), writing replaces the history
  entry through `Location.replaceState` and **never navigates** — a router
  navigation per keystroke costs the filter field its focus — and
  every such screen carries a one-action reset. A page made of several
  components — the Journée and its renderings, the Diagnostic and its tabs —
  has several writers on one URL, and **a writer owns only the keys it
  names**: `keepViewInQueryParams` starts from the query string as it stands
  and replaces its own keys, so the page's `vue` and a view's `lignes` never
  erase each other. See `docs/decisions/0012-etat-de-vue-dans-l-url.md`.
- The "a solver is running" state is never stored in the browser
  (`localStorage` / `sessionStorage`): `SolverJobService` reads it from the
  server, so a solve started from another browser or a private window also
  locks the buttons here, shows the server-computed elapsed time and delivers
  its result. It reads it **two ways, on purpose**: a server-sent events stream
  (`/api/jobs/stream`, one event carrying the active job *and* the queue) for
  latency, and a polling loop underneath as the safety net. **Do not remove the
  poll** — SSE fails silently (a buffering proxy, a cut that never reconnects)
  and the screen would freeze on a stale state without a word, which is worse
  than polling. The poll keeps the lead until the stream has proved it is alive
  (a `state` or a `heartbeat`), drops to 30 s while it is, and takes the lead
  back — fast pace, immediate refresh — after 45 s of silence. Without the
  stream the loop paces itself as before: every 2 s while a job runs or one is
  queued, every 30 s otherwise. That same stream also carries the running
  solve's **score curve** (issue #304) as `score` events — deltas, sampled and
  capped server-side by `SolverScoreTrace`, drawn on the « Calculer » tab by
  hand-written SVG polylines, one per score level and each on its own scale.
  **There is no charting dependency**, and adding one needs the same explicit
  sign-off as any other. Each event also carries `dureeMs`, and that is not a
  detail: Timefold announces a new best score **only when it strictly
  improves**, so a solve that plateaus records no point at all — and the
  plateau is what the screen is for. The elapsed time is what draws it, so a
  running solve beats every tick even with nothing new to send. That curve is
  not polled: the stream is already reopened on error and after 45 s of
  silence, and a new connection is sent the whole series. See `site/src/docs/comprendre/api-calcul.md`.
  Both loops are stopped with the shell that started
  them (the service is `providedIn: 'root'` and would outlive it).
- CSS is **unscoped, and loaded with the route** (issue #392, B9). Two
  kinds of stylesheet, and nothing else: `src/styles.css` aggregates the
  partials every screen needs (`pages.css` for the shared card/form/table
  scaffolding, `feedback.css` for the job monitor, snack-bar and summary-banner
  variants, `bulk-actions.css`, `detail.css`, `typologie-colors.css`, fonts and
  branding); everything a single route draws is that page's `styleUrl`
  (`pages/<block>/<block>-page.css`, or a shared file in `src/styles/` when two
  pages draw the same thing — the two calendars, the imports that Fichiers and
  the import dialog of the referential screens both host), declared
  with `encapsulation: ViewEncapsulation.None` so its selectors mean exactly
  what they did as a global partial, and shipped in the route's lazy chunk
  rather than in the initial bundle. Each file holds its own `@media` rules.
  A class used by several pages goes to `pages.css`, never to one page's file:
  `scripts/check-css-scope.js` (`npm run css-scope-check`, run in CI) refuses
  a page that uses a class only another route loads — the unit tests render
  without CSS and would never see it — and a class no template or TypeScript
  literal uses: drop a rule with the markup it styled. Don't restyle what a Material component
  already themes.
  A grid or flex rule on a Material host (`mat-card-content`, `mat-dialog-content`)
  is qualified by the tag name: Material's own `display: block` is injected later
  and wins at equal specificity.
- **Every `<input>`, `<select>` and `<textarea>` is a Material control** in a
  `mat-form-field` (`matInput`, or `matNativeControl` on a native list): nothing
  themes a bare one. `scripts/check-form-controls.js` (`npm run
  form-controls-check`, run in CI) refuses the others; a hidden file picker is
  accepted, anything else is argued in its `EXCEPTIONS_ASSUMEES`.
- **A lecteur meets no refusal by clicking** (ADR 0135): a command the server
  refuses them — a write, a computation, a raw export — carries `write-action`
  (or is the `matButton="filled"` primary action), and `styles/pages.css` hides
  it, in the page, its menus and its dialogs; a form they read lies in a
  disabled `fieldset.formulaire-lecteur` or binds its controls to
  `SessionStore.lectureSeule`. `scripts/check-lecture-seule.js` (`npm run
  lecture-seule-check`, run in CI) lists the commands whose label starts with a
  write verb, or whose click downloads raw data, without a marker.
- **A form never greys its submit out for a missing field**: the button stays
  live, the required fields carry `required` (Material's asterisk), and the
  save starts with `core/champs-requis.ts` — `ChampsRequis`, built in a field
  initialiser with the required fields (label, missing, control `name`) and
  what the form already flags elsewhere —, whose `verifier()` names what is
  missing aloud and next to the buttons and focuses the first. The animateur
  and stand forms follow it; a form that adopts it does the same.
- **A screen answers, it does not explain** (issue #417): a subtitle is one
  sentence, a `mat-hint` twelve words at most, nothing repeats what the table
  or the form shows, and the *why* lives in the help page. `npm run i18n-check`
  refuses a message over 200 characters outside the help and legal pages — a
  warning that names a legal rule with its article is the one exception, kept
  whole. The full rule is in `site/src/docs/comprendre/demarrer.md`.
- Keep the frontend dependency-light. What is actually there, and why: Angular
  + its CLI + Angular Material + `@angular/localize` (the stack proper);
  `@sentry/angular` (error reporting, loaded by a dynamic `import()` only when a
  DSN is configured — see `core/observability.ts`); `leaflet` + `@types/leaflet`
  (the maps, reached only by the `@defer` of the Lieux tab of `/stands`, by
  the location form a stand form loads with `import()` and by the `@defer`
  block of `/journee` around its map rendering — it is a
  150 kB chunk of its own and **must stay out of the initial bundle** and out
  of the chunk of the three other renderings of the day, so nothing eagerly
  loaded may import it and the map view is never referenced outside that
  `@defer`; the tile
  layer, the attribution and the bundled icon paths are shared by
  `shared/leaflet-base.ts`, which also links Leaflet's stylesheet — a
  non-injected `leaflet.css` bundle of `angular.json`, out of the initial one).
  Dev-only: `@playwright/test`, `@axe-core/playwright` (the axe-core sweep of
  `e2e/accessibilite.spec.ts`, against a frozen per-screen baseline — see
  `site/src/docs/installer/accessibilite.md`), `vitest`, `@vitest/coverage-v8`
  (`npm run test:coverage`, run in CI — the report is published as an artifact
  and nothing consumes it: no threshold, no external service), `jsdom`,
  `prettier` (`npm run format` / `format-check`, the latter run in CI — the
  formatting of the TypeScript, CSS and scripts is its decision, not a review
  topic; templates excluded), `typescript`,
  `angular-eslint` + `eslint` + `typescript-eslint` (`npm run lint`, run in CI —
  it is what mechanically defends the conventions of this section: OnPush,
  function-based `input()`/`output()`, `@for` with a `track`, no `any`).
  The rule is an intent, not that list: **no state-management library, no second
  UI kit, no CSS framework, no third-party i18n library** (`ngx-translate`,
  `transloco`, …) — and any other addition, runtime or dev, needs explicit
  sign-off. Keep this list correct when it changes: a rule that describes a
  false state stops being obeyed.
- Frontend tests are Vitest specs (`*.spec.ts` next to the code, `TestBed` for
  anything DI/rendering, `provideZonelessChangeDetection()` since the app is
  zoneless). They run via `npm test` in a Node/jsdom environment — no browser,
  not wired into the Maven `%test` phase (Quinoa stays disabled there), run by a
  dedicated CI job. Favour testing `core/` logic (services with a mocked
  `ApiService`, pure helpers) over heavy component-rendering tests. The spec
  files of a worker share one jsdom window and one module graph (the builder
  runs Vitest without isolation), so `core/testing/clean-browser.ts`, the
  setup file of every spec, starts each test from a clean browser — globals
  unstubbed, `vi.spyOn` spies restored, no edition in memory, both storages
  empty, the address at `/`; a spec sets the state it needs and no longer
  tidies up by hand what that file resets.
- **A page spec tests orchestration through typed fake services.** The
  services of `core/` (the `core/api/*` classes, the stores) are faked through
  `core/testing/fake.ts` — `fakeOf<T>({ method: impl })`, provided by
  `provideFake(T, fake)` — with only the methods the spec needs, each typed on
  the class: mock the method, not the URL, and read its calls back as
  `fake.method.mock.calls[0]`, the method's own parameter tuple. A component's
  protected member is read as `page['member']`, type-checked, never through a
  cast to a shape the spec declares. Material rendering is tested only where
  it is the subject (an accessible name, an NG01352). A cast that silences
  the compiler in a spec — `as unknown as`, `as any`, `as never`, one debt
  under three spellings, none of them held by eslint in a spec — is the debt
  this replaces, and it is paid off: `scripts/check-unknown-casts.js`
  (`npm run unknown-casts-check`, run in CI) fails on any of the three in a
  spec, comments included.
- End-to-end tests are Playwright specs in `src/main/webui/e2e` (`npm run
  e2e`): the issue #165 security perimeter (auth wall, espace animateur
  boundary, full échange flow with refusal and cancellation), a smoke sweep of
  every admin route plus the language and colour-scheme toggles, reference-data
  CRUD through the
  UI, the planning views over seeded data, locks, the help page, **real short
  solves** (ad hoc constraints respected and visible, a locked animateur
  unchanged by a re-solve, an accepted échange surviving regeneration),
  **contradictory ad hoc exceptions** (refused at entry, and — seeded straight
  through `/api/database/import`, the only way in left — reported by the
  pre-solve diagnostic), **the placements nobody can hold** (a forced
  assignment warned about and written anyway, reported by the feasibility
  endpoint and confirmed for before the solve; a seat written by hand refused,
  and freeing one never refused — on a fixture built there, since no shipped
  scenario carries a minor, a night and an adults-only stand) and
  **seeded invariant fuzzing** (random referentials solved for real, replayed
  with `E2E_FUZZ_SEED`). CI runs them on every pull request (job `e2e` of
  `tests.yml`, on a stack `e2e-suite.yml` starts and throws away, serving the
  application the `test` job packaged) — **except the specs tagged
  `@lourd`**: the organiser's heatwave week on `festival-hivernal` solves three
  times for real and weighed 13 of the suite's 20 minutes, so `e2e-lourd.yml`
  plays those on the changes that can break them (its `paths` list, kept in
  step like the scenario one) and every night, the way `scenario-tests.yml`
  does. Tag a spec that way when it solves a real-world fixture, or when it
  needs what that stack alone offers — the simulated clock
  `passe-fige.spec.ts` sets (`e2e-suite.yml`'s `horloge-simulee` input,
  refused on the ordinary stack, where `jour-j.spec.ts` checks the refusal) —
  never to hide a slow test. `tests.yml` also skips a push that touches
  only `docs/` and Markdown — minus the files a backend test reads or the
  `test` job compares to its build, which are re-included by name; its `e2e`
  job skips those too. Locally
  they **erase the database
  they target**: run them only against a disposable stack (see
  `site/src/docs/comprendre/tests.md`).
