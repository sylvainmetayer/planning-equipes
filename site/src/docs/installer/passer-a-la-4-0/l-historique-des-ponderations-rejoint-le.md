---
ordre: 170
---

### L'historique des pondérations rejoint le journal des actions

- **Après (4.0)** : un seul journal. *Paramètres › Historique*, filtre « Règles » (`GET /api/historique?nature=regles`), dit quelle règle a changé d'activation, de poids ou de niveau, quand et par qui, **sans la valeur** : le journal n'en garde aucune, et il expire comme le reste. Les deux anciennes routes et l'outil sont retirés, sans alias. Un import de scénario ou une duplication d'édition ne laisse plus une ligne par règle, seulement l'import ou la duplication.
- **Ce que vous faites** : la migration `V158` **ne migre pas** les anciennes lignes, qui portent des valeurs que le journal refuse : elle renomme la table en `ponderation_contrainte_historique_avant_4_0`, que l'application ne lit ni n'exporte et que la 5.0 supprime. Pour garder ces valeurs, exportez la table avant de monter ; une fois le retour à la 3.x exclu, `DROP TABLE ponderation_contrainte_historique_avant_4_0` la supprime sans effet. Un script qui lisait les deux routes ou l'outil lit le journal, ou se passe des valeurs.
