---
ordre: 20
---

### Les anciens noms de règles ne sont plus lus

- **Avant (4.x)** : un nom de règle fusionné ou retiré en 4.0 était lu, avec un avertissement, sous le nom qui le remplaçait : dans la section `contraintes` d'un YAML, dans `planning.constraint-weights.<ancien nom>`, dans les routes `PUT /api/constraints/{name}…` et dans l'outil MCP `modifier_contrainte`. `maxJoursConsecutifsTravaillesDur` se lisait comme un niveau : l'allumer rendait `maxJoursConsecutifsTravailles` obligatoire.
- **Après (5.0)** : seuls les noms du catalogue (`GET /api/constraints`) existent. Un ancien nom est une règle inconnue, partout :

| Où | Ce que répond la 5.0 à un ancien nom |
| --- | --- |
| section `contraintes` d'un YAML (`desactivees`, `activees`, `poids`, `niveaux`) | l'import est refusé (`400`), le message cite le nom |
| `PUT /api/constraints/{name}`, `…/poids`, `…/niveau` | `404` |
| outil MCP `modifier_contrainte` | refus « Contrainte inconnue » |
| `planning.constraint-weights.<ancien nom>` | ignoré, sans avertissement : la règle prend son poids par défaut |

- **Ce que vous faites** : renommez avant de monter, d'après le tableau ci-dessous. Vos éditions enregistrées n'ont rien à convertir, les migrations de la 4.0 l'ont fait. Pour la forme dure des jours d'affilée, écrivez le niveau : `niveaux: {maxJoursConsecutifsTravailles: OBLIGATOIRE}` dans un YAML, `PUT /api/constraints/maxJoursConsecutifsTravailles/niveau` par l'API.

| Ancien nom | S'écrit désormais |
| --- | --- |
| `dureeQuotidienneMaxMajeur`, `dureeQuotidienneMaxMineur` | `dureeQuotidienneMax` |
| `travailContinuMaxMajeur`, `travailContinuMaxMineur` | `travailContinuMax` |
| `dureeHebdomadaireMaxMineur` | `dureeHebdomadaireMax` |
| `reposHebdomadaireMineur` | `reposHebdomadaireMinimal` |
| `maxJoursConsecutifsTravaillesDur` | `maxJoursConsecutifsTravailles`, au niveau `OBLIGATOIRE` |
| `animateurVerrouilleFige`, `indisponibiliteForcee`, `affectationForcee` | rien : la règle n'existe plus, retirez la clé |
