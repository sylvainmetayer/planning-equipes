---
ordre: 100
---

### The edition's settings in four sections

- **After (4.0)**: four sections, `legal`, `organisation` (the former "quality"), `notifications` and `calcul` (the former "solver", reduced to the end-of-solve mail, with the instance budget read-only). The API serves them under `GET /api/parametres` and `GET`/`PUT /api/parametres/<section>`, which refuses with 400 a field foreign to the section. Each section carries `modifieLe`, which the `PUT` returns: a section written since answers `409` (`MODIFICATION_CONCURRENTE`); without `modifieLe`, nothing is checked (migration `V150`, one column per table). Two MCP tools replace them: `consulter_parametres` and `modifier_parametres` (argument `section`). A scenario files them under `parametres:` (`legal` and `organisation`; notifications are not part of it, as before).
- **What you do**: nothing for your data or files: v1 and v2 scenarios are converted on reading. The old API roots answer as deprecated aliases (`deprecated` in the OpenAPI) for the whole 4.x: they ignore an unknown field, return `modifieLe` without checking it (the last writer wins) and go away in 5.0. For the old MCP tools, see [the old tool names](../comprendre/mcp-outils.md#anciens-noms-doutils).

On screen, *Settings* has one tab per section (*Notifications*, then *Legal*, *Organisation* and *Calculation* behind "Advanced settings"). Three addresses change, each one redirects: `/regles?onglet=calcul` becomes `/parametres?onglet=calcul`, `/parametres?onglet=emails` (and the `#emails` anchor of the *Edition* tab) becomes `/parametres?onglet=notifications`, `/parametres?onglet=legaux` becomes `/parametres?onglet=legal`. The *Legal* and *Quality* tabs of *Planning rules* merged into one *Rules* tab with three blocks, which their old addresses still open. Update your bookmarks.
