---
ordre: 65
---

### The 3.x routes and fields leave the API

- **Before (4.x)**: the 3.x routes still answered beside the new ones, marked deprecated in the OpenAPI contract, and a few 3.x fields were still read or returned. The CSV imports removed in 4.0 answered `410 Gone` with a message.
- **After (5.0)**: these routes no longer exist; the published contract only describes the current routes. Three fields go with them: `exclusions` (body of `POST /api/planning/publication`, refused with `400`), `avertissements` (answer of the same route) and `automatique` (a version of the plan: read `origine`, which is `AVANT_CALCUL`). Four replacements are not plain renames:
  - a settings section refuses with `400` a field of another section, and its `PUT` reads `modifieLe`: send back the one of the `GET`, or send none (`409 MODIFICATION_CONCURRENTE` on a stale read);
  - the state of a day is declared as a whole (`A_RELIRE`, `RELUE`, `FIGEE`): `RELUE` and `A_RELIRE` remove the day's lock, where the old validation never removed a lock;
  - the phase freezes or reopens the four referential families together, and only a published edition unblocks its structure;
  - the timeslot generator takes the source in the body (`{"source": "GABARITS"}`, `"RECURRENCE"` with `recurrence`, `"STANDS"` with `derivation`), names `gabarits` and `gabaritId` what the day templates named `journeesTypes` and `journeeTypeId`, and returns the report of an application under `application`.
- **What you do**: look for the paths of the first column in your scripts and your integrations, and move to those of the second. Check that no client reads `avertissements` or `automatique`. The screens of the application already called none of these routes.

| Removed route | 5.0 route |
| --- | --- |
| `GET /api/validations`, `POST /api/validations`, `DELETE /api/validations/{id}` | `GET /api/etats-journee`, `PUT /api/etats-journee/{jour}` |
| `PUT /api/editions/courant/gel/{famille}`, `DELETE /api/editions/courant/gel/{famille}` | `PUT /api/editions/courant/phase`; in a published edition, `PUT` and `DELETE /api/editions/courant/deblocage-structure` |
| `GET /api/kpi/historique`, `DELETE /api/kpi/historique/{id}` | `GET /api/mesures-edition/indicateurs`, `DELETE /api/mesures-edition/indicateurs/{id}` |
| `GET /api/planning/realise`, `/detail`, `/export`, `/precedente` | `GET /api/mesures-edition/realise`, same suffixes |
| `/api/planning/snapshots` and everything under it | `/api/planning/versions`, same suffixes |
| `GET /api/journees-types`, `PUT /api/journees-types/calendrier` | `GET /api/generateur-creneaux`, `PUT /api/generateur-creneaux/calendrier` |
| `POST /api/journees-types`, `PUT` and `DELETE /api/journees-types/{id}` | `POST /api/generateur-creneaux/gabarits`, `PUT` and `DELETE /api/generateur-creneaux/gabarits/{id}` |
| `POST /api/journees-types/application`, `/application/apercu` | `POST /api/generateur-creneaux/application`, `/apercu`, source `GABARITS` |
| `POST /api/journees-types/reconnaissance`, `/reconnaissance/apercu` | `POST /api/generateur-creneaux/reconnaissance`, `/reconnaissance/apercu` |
| `POST /api/creneaux/recurrence`, `/recurrence/apercu` | `POST /api/generateur-creneaux/application`, `/apercu`, source `RECURRENCE` |
| `POST /api/creneaux/derivation`, `/derivation/apercu` | `POST /api/generateur-creneaux/application`, `/apercu`, source `STANDS` |
| `GET` and `PUT /api/parametres-legaux` | `GET` and `PUT /api/parametres/legal` |
| `GET` and `PUT /api/parametres-qualite` | `GET` and `PUT /api/parametres/organisation` |
| `GET` and `PUT /api/parametres-solveur` | `GET` and `PUT /api/parametres/calcul` |
| `GET` and `PUT /api/parametres-notifications` | `GET` and `PUT /api/parametres/notifications` |
| `POST /api/postes/{posteId}/simulation-swap` | `GET /api/postes/{posteId}/simulation?animateur=`, on the saved plan, without a body |
| `POST /api/postes/{posteId}/deplacement/simulation` | `GET /api/postes/{posteId}/simulation`, same parameters |
| the CSV imports of game categories, locations, stands, timeslots and day templates, and the stand matrix (`410` in 4.x) | none: `POST /api/reference-data/import-scenario-fichier` |
