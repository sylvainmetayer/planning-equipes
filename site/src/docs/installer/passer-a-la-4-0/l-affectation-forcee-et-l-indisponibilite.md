---
ordre: 220
---

### L'affectation forcée et l'indisponibilité forcée sont converties

- **Après (4.0)** : trois types d'exception ([ADR 0117](repo:docs/decisions/0117-deux-types-d-exception-les-forcees-sont-converties.md)) : incompatibilité, affinité, arrivée groupée. Les règles `indisponibiliteForcee` et `affectationForcee` sont retirées ; leurs noms sont lus avec un avertissement dans un fichier ou une copie de la 3.x. La migration `V161` convertit chaque exception, sans toucher au plan enregistré :

| Exception de la 3.x | Devient |
| --- | --- |
| affectation forcée sur un créneau | un verrou animateur + créneau pour chaque personne nommée qui tient une place du périmètre sur le plan enregistré |
| indisponibilité forcée sur un créneau | le **jour entier** ajouté aux jours indisponibles de la fiche |
| indisponibilité forcée sans créneau | tous les jours qui portent un créneau, ajoutés aux jours indisponibles de la fiche |
| indisponibilité forcée sur un stand ; affectation forcée sans créneau, ou que personne ne tient | rien : signalée au journal de migration, gardée dans l'archive `contrainte_ad_hoc_avant_4_0` |

- **Ce qui se perd** : une indisponibilité forcée sur **un seul créneau** devient un **jour entier**, la fiche ne connaissant pas le créneau. Si le plan enregistré place la personne sur un autre créneau ce jour-là, il porte un écart dur de disponibilité (page Problèmes) que le prochain calcul corrige. Chaque cas est signalé au journal de migration (`RAISE WARNING`, un message par exception) : lisez-le avant le premier calcul. Le mode jour J marque lui aussi une absence en ajoutant le **jour entier** aux jours indisponibles de la fiche.
- **Ce que vous faites** : rien pour vos données. L'archive `contrainte_ad_hoc_avant_4_0` (colonne `convertie`) n'est ni lue ni exportée et la 5.0 la supprime ; une fois le retour à la 3.x exclu, `DROP TABLE` la supprime sans effet. Un script, une invite ou un outil MCP qui créait une exception `INDISPONIBILITE_FORCEE` ou `AFFECTATION_FORCEE` est refusé : verrouillez le créneau de la personne (`verrouiller`, type `ANIMATEUR_CRENEAU`) ou ajoutez le jour à ses `joursIndisponibles` (`modifier_animateur`). Un YAML de la 3.x qui porte l'un de ces types est lu avec la même conversion (une affectation forcée n'est convertie que si le fichier porte un `plan:` où la personne tient la place), chaque cas en avertissement du rapport d'import. L'aide intégrée donne le geste : « Comment faire sans affectation forcée ».
