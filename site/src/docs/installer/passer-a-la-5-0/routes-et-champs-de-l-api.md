---
ordre: 65
---

### Les routes et les champs de la 3.x quittent l'API

- **Avant (4.x)** : les routes de la 3.x répondaient encore à côté des nouvelles, marquées dépréciées dans le contrat OpenAPI, et quelques champs de la 3.x étaient encore lus ou rendus. Les imports CSV retirés en 4.0 répondaient `410 Gone` avec un message.
- **Après (5.0)** : ces routes n'existent plus ; le contrat publié ne décrit plus que les routes courantes. Trois champs partent avec elles : `exclusions` (corps de `POST /api/planning/publication`, refusé en `400`), `avertissements` (réponse de la même route) et `automatique` (une version du plan : lisez `origine`, qui vaut `AVANT_CALCUL`). Quatre remplacements ne sont pas de simples renommages :
  - une section des paramètres refuse en `400` un champ d'une autre section, et son `PUT` lit `modifieLe` : renvoyez celui du `GET`, ou n'en envoyez pas (`409 MODIFICATION_CONCURRENTE` sur une lecture périmée) ;
  - l'état d'une journée se déclare en entier (`A_RELIRE`, `RELUE`, `FIGEE`) : `RELUE` et `A_RELIRE` retirent le verrou du jour, là où l'ancienne validation ne retirait jamais un verrou ;
  - la phase fige ou rouvre les quatre familles du référentiel ensemble, et seule une édition publiée débloque sa structure ;
  - le générateur de créneaux prend la source dans le corps (`{"source": "GABARITS"}`, `"RECURRENCE"` avec `recurrence`, `"STANDS"` avec `derivation`), nomme `gabarits` et `gabaritId` ce que les journées types nommaient `journeesTypes` et `journeeTypeId`, et rend le rapport d'une application sous `application`.
- **Ce que vous faites** : cherchez les chemins de la première colonne dans vos scripts et vos intégrations, et passez à ceux de la seconde. Vérifiez qu'aucun client ne lit `avertissements` ou `automatique`. Les écrans de l'application n'appelaient déjà plus aucune de ces routes.

| Route retirée | Route de la 5.0 |
| --- | --- |
| `GET /api/validations`, `POST /api/validations`, `DELETE /api/validations/{id}` | `GET /api/etats-journee`, `PUT /api/etats-journee/{jour}` |
| `PUT /api/editions/courant/gel/{famille}`, `DELETE /api/editions/courant/gel/{famille}` | `PUT /api/editions/courant/phase` ; en édition publiée, `PUT` et `DELETE /api/editions/courant/deblocage-structure` |
| `GET /api/kpi/historique`, `DELETE /api/kpi/historique/{id}` | `GET /api/mesures-edition/indicateurs`, `DELETE /api/mesures-edition/indicateurs/{id}` |
| `GET /api/planning/realise`, `/detail`, `/export`, `/precedente` | `GET /api/mesures-edition/realise`, mêmes suffixes |
| `/api/planning/snapshots` et tout ce qui suit | `/api/planning/versions`, mêmes suffixes |
| `GET /api/journees-types`, `PUT /api/journees-types/calendrier` | `GET /api/generateur-creneaux`, `PUT /api/generateur-creneaux/calendrier` |
| `POST /api/journees-types`, `PUT` et `DELETE /api/journees-types/{id}` | `POST /api/generateur-creneaux/gabarits`, `PUT` et `DELETE /api/generateur-creneaux/gabarits/{id}` |
| `POST /api/journees-types/application`, `/application/apercu` | `POST /api/generateur-creneaux/application`, `/apercu`, source `GABARITS` |
| `POST /api/journees-types/reconnaissance`, `/reconnaissance/apercu` | `POST /api/generateur-creneaux/reconnaissance`, `/reconnaissance/apercu` |
| `POST /api/creneaux/recurrence`, `/recurrence/apercu` | `POST /api/generateur-creneaux/application`, `/apercu`, source `RECURRENCE` |
| `POST /api/creneaux/derivation`, `/derivation/apercu` | `POST /api/generateur-creneaux/application`, `/apercu`, source `STANDS` |
| `GET` et `PUT /api/parametres-legaux` | `GET` et `PUT /api/parametres/legal` |
| `GET` et `PUT /api/parametres-qualite` | `GET` et `PUT /api/parametres/organisation` |
| `GET` et `PUT /api/parametres-solveur` | `GET` et `PUT /api/parametres/calcul` |
| `GET` et `PUT /api/parametres-notifications` | `GET` et `PUT /api/parametres/notifications` |
| `POST /api/postes/{posteId}/simulation-swap` | `GET /api/postes/{posteId}/simulation?animateur=`, sur le plan enregistré, sans corps |
| `POST /api/postes/{posteId}/deplacement/simulation` | `GET /api/postes/{posteId}/simulation`, mêmes paramètres |
| les imports CSV des typologies, emplacements, stands, créneaux et journées types, et la matrice des stands (`410` en 4.x) | aucune : `POST /api/reference-data/import-scenario-fichier` |
