---
ordre: 60
---

### Le niveau d'une règle d'organisation se choisit par édition

- **Après (4.0)** : une règle d'organisation a un niveau choisi par édition : **obligatoire** (niveau dur, comme une règle légale : un plan qui la viole n'est pas livrable) ou **préférence** (niveau medium, forte, normale ou légère selon son poids). Sont concernées les règles moyennes de « Qualité d'organisation », la coupure repas (`coupureRepasObligatoire`) et l'encadrement des mineurs par un majeur (`mineurNecessiteEncadrementMajeur`). Les règles légales, d'affectation, ad hoc, de verrou et les préférences souples n'ont pas de niveau à choisir. API : `PUT /api/constraints/{name}/niveau` (`GET /api/constraints` ajoute `niveauReglable` et `niveauChoisi`), outil MCP `modifier_contrainte`, section `contraintes.niveaux` du scénario YAML (format v4, [le détail](../comprendre/scenario-yaml.md)). La migration `V149` ajoute la colonne `obligatoire` à `ponderation_contrainte` sans rien réécrire : le poids devient facultatif pour qu'une ligne ne porte que le niveau.
- **Ce que vous faites** : rien. **Chaque édition garde exactement son niveau et son poids, donc ses scores**, et les anciens exports se lisent comme avant. La règle des jours d'affilée rejoint ce mécanisme, voir la rubrique suivante. Une règle rendue obligatoire sur une édition qui ne peut pas la tenir donne un plan infaisable : lancez l'analyse de faisabilité avant de calculer ([ADR 0111](repo:docs/decisions/0111-le-niveau-d-une-regle-est-le-niveau-de-son-poids.md)).
