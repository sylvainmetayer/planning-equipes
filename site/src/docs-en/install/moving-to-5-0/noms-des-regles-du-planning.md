---
ordre: 20
---

### The old rule names are no longer read

- **Before (4.x)**: a rule name merged or retired in 4.0 was read, with a warning, under the name that replaced it: in the `contraintes` section of a YAML, in `planning.constraint-weights.<old name>`, in the `PUT /api/constraints/{name}…` routes and in the MCP tool `modifier_contrainte`. `maxJoursConsecutifsTravaillesDur` was read as a level: switching it on made `maxJoursConsecutifsTravailles` mandatory.
- **After (5.0)**: only the names of the catalogue (`GET /api/constraints`) exist. An old name is an unknown rule, everywhere:

| Where | What 5.0 answers to an old name |
| --- | --- |
| `contraintes` section of a YAML (`desactivees`, `activees`, `poids`, `niveaux`) | the import is refused (`400`), the message quotes the name |
| `PUT /api/constraints/{name}`, `…/poids`, `…/niveau` | `404` |
| MCP tool `modifier_contrainte` | refused, "Contrainte inconnue" (unknown rule) |
| `planning.constraint-weights.<old name>` | ignored, without a warning: the rule takes its default weight |

- **What you do**: rename before upgrading, from the table below. Your saved editions have nothing to convert, the migrations of 4.0 did it. For the hard form of the run of days, write the level: `niveaux: {maxJoursConsecutifsTravailles: OBLIGATOIRE}` in a YAML, `PUT /api/constraints/maxJoursConsecutifsTravailles/niveau` through the API.

| Old name | Now written |
| --- | --- |
| `dureeQuotidienneMaxMajeur`, `dureeQuotidienneMaxMineur` | `dureeQuotidienneMax` |
| `travailContinuMaxMajeur`, `travailContinuMaxMineur` | `travailContinuMax` |
| `dureeHebdomadaireMaxMineur` | `dureeHebdomadaireMax` |
| `reposHebdomadaireMineur` | `reposHebdomadaireMinimal` |
| `maxJoursConsecutifsTravaillesDur` | `maxJoursConsecutifsTravailles`, at the `OBLIGATOIRE` level |
| `animateurVerrouilleFige`, `indisponibiliteForcee`, `affectationForcee` | nothing: the rule no longer exists, remove the key |
