---
ordre: 230
---

### Screens are grouped, old addresses follow

These changes touch no data, variable or migration. The old addresses in the table below are read until 5.0: update your bookmarks and internal help pages before then.

- **Menu**: nine entries, in the order of the cycle: **Home**, **Prepare** (Stands, Calendar, Staff), **Files**, **Planning**, **Diagnostic**, **Rules**, **Share** (Share the planning, Swaps), **Today** and **Administer** (Settings, Editions, Edition measures, Debug, offered to the administrator account only). No address changes; *Prepare*, *Share* and *Administer* keep the folded or unfolded state given in 3.x; *Plan* and the *Today* group are gone. The "g" then a letter shortcuts do not change.
- **Calendar**: it opens at `/calendrier`, `/creneaux` redirects and keeps its parameters. The API (`/api/creneaux`) does not change.
- **Planning page**: four views under a single key, `?vue=jour|stand|personne|carte`. *Day* has two modes, `mode=rail|tableau`, and **the rail is the default mode**: an address with neither `vue` nor `mode` opens the rail, where it used to open the table. *Stand* and *Person* keep their rendering in `?rendu=` (`treemap`, `frise`). Two tabs are added: **Calculate** (`?onglet=calculer`, the former *Solver* page, whose menu entry and shortcut are gone) and **Plan versions** (`?onglet=versions`). Two solve buttons: "Calculate the schedule" (from the plan in place, with confirmation as soon as a plan exists) and "Fix after a change" (only the seats in breach). "Start over from scratch" becomes a box, unticked by default, in the confirmation of the first, followed by a second confirmation. How far the review has got shows as soon as a plan exists. The API and the MCP tools do not change.
- **Five readings leave the Planning page**: "Compare two days" is removed; the summary by person, the need by game category and the breaks and meals move to the Diagnostic; what moved since the last publication is read in *Share*, *Send* tab, and what the last solve rewrote in the result of the *Calculate* tab.
- **Diagnostic**: five tabs besides Compliance.
  - **Problems** keeps feasibility and its causes.
  - **Staffing need** gathers the exact bound, the margin per day, the need and the schedule game category by game category, and the problem's volumetry (no longer in the Solver).
  - **Risks** stacks *Fragility*, "To train" and *Tension*, each with its own filters in the address.
  - **Workload** (`?onglet=charge`) keeps the summary as it was: same columns, same choice of published or saved plan for the hours, same two CSV exports (hours for payroll, fairness).
  - **Meals and breaks** (`?onglet=repas-pauses`, one day at a time) gathers the legal breaks per stand with the relay, the meal break owed, the catering (who eats, when, where, with the CSV export of the event) and the tight walks, by the same computations read on the saved plan. The placement of the meal break is set in *Settings › Organisation*, the rule in *Planning rules*.
- **Home**: a single feed under "To handle today" gathers the plan's alerts (nightly sends, weather alert, people to notify after a removed exclusion, sleeping swaps), the hard rules the last solve did not keep (one line per rule, link to Diagnostic › Problems), the referential coherence anomalies and the messages. It is sorted by gravity then newest first, and filtered with `/?type=alertes`, `blocages`, `coherence` or `messages`. The bell leads there; a bookmark to `/#alertes-nuit` or `/notifications` lands at the top of the home screen, replace it with `/?type=alertes#a-traiter` for the alerts only.
- **Seat panel**: two "what if" gestures. "Simulate a change" brings together the repair suggestions, the move and the bench, shows the before and the after, and "Apply" writes it with the same checks as before; "Explain" says why this person is on this seat; Free, Mark absent and Lock stay. The simulation and the suggestions are reads open to a read-only user (`GET /api/postes/{posteId}/simulation?cible=|animateur=` and `GET …/suggestions`), who still cannot apply. The `POST …/deplacement/simulation` and `POST …/simulation-swap` routes work until 5.0: move scripts to `GET …/simulation`, which reads the saved plan with the edition's settings.
- **Help**: every page of the menu and every tab that answers a question has its short help ("?" icon), with the link to the guide; the detailed sections of the user guide remain. *What's new* becomes the list of versions, newest first, an `-rc.N` pre-release being marked "Pre-release"; the filter and the search are gone (`type` and `q` are ignored).

| Old address | Leads to |
| --- | --- |
| `/solveur`, `/solver` | `/journee?onglet=calculer` |
| `/solveur?onglet=versions`, `/versions` | `/journee?onglet=versions` |
| `?vue=calendrier` (table), `?vue=rail`, `/day-calendar`, `/rail-jour` | the Day view, `tableau` or `rail` mode |
| `?axe=stand\|personne` and the grid's `vue` (`treemap`, `frise`) | the 4.0 form (`?vue=` and `?rendu=`) |
| `?vue=personne&rendu=synthese`, `?axe=personne&vue=synthese`, `/hours`, `/equite` | `?onglet=charge`, with `sort`, `dir`, `colonnes`, `sansRepos`, `source` and the `q` filter (written `nom`); the other parameters of the Planning page are dropped |
| `?axe=typologie`, `/typologies-planning` | `?onglet=besoin&section=typologie` (`section=volumetrie` for the volumetry) |
| `?vue=pauses`, `/pauses`, `/intendance` | `?onglet=repas-pauses`, the day of `jour` or `date` kept; `relais` and `repas` are dropped |
| `?vue=changements` | *Share*, the day of `date` kept |
| `?onglet=fragilite\|former\|tension`, `?onglet=besoin&section=former`, `/fragilite`, `/marge?mode=apres\|tension` | `?onglet=risques&section=fragilite\|former\|tension`, other parameters kept |
| `?comparer=` and its keys (`ecarts`) | ignored |
| `/notifications` | the home feed, filtered on messages |
