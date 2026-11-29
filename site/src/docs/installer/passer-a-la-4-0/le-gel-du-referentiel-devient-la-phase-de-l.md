---
ordre: 200
---

### Le gel du référentiel devient la phase de l'édition

- **Après (4.0)** : une édition a une **phase**, Préparation, Calcul, Publiée ou Terminée ([ADR 0115](repo:docs/decisions/0115-la-phase-de-l-edition-remplace-le-gel.md)), et c'est elle qui fige. En Calcul et en Terminée, les quatre familles sont figées. En Publiée, la structure (stands, créneaux, typologies, emplacements) est figée mais les fiches des animateurs, compétences comprises, restent modifiables ; la structure peut être **débloquée** pour un changement de dernière minute sans quitter la phase, et la publication suivante la refige. **La première publication fait passer l'édition en Publiée** ; les autres changements de phase sont des gestes explicites (`PUT /api/editions/courant/phase`). Consignes, disponibilités, ajustements et verrous restent libres dans toutes les phases, et `PASSE_FIGE` reste un réglage d'instance, sans lien avec la phase.
- **La migration `V155` déduit la phase de l'état de chaque édition, et cette correspondance perd de l'information** :

| État 3.x | Phase 4.0 |
| --- | --- |
| Au moins une publication, aucune famille de structure figée | Publiée, structure débloquée : rien ne se ferme à la mise à jour, la prochaine publication la refige |
| Au moins une publication, une famille de structure figée | Publiée, structure figée **en entier** |
| Aucune publication, au moins une famille figée | Calcul : les **quatre** familles figées |
| Aucune publication, aucune famille figée | Préparation |

  Le détail par famille est perdu : une édition qui n'avait figé que ses stands voit aussi ses créneaux, typologies, emplacements et compétences figés ; une édition publiée qui avait figé ses compétences les retrouve modifiables ; la date de gel de chaque famille devient une seule date de phase. La table `gel_referentiel` reste en place, non lue et hors de l'export SQL, pour un retour à la 3.x ; la 5.0 la supprime.
- **Ce que vous faites** : après la mise à jour, ouvrez chaque édition en cours et vérifiez sa phase (accueil, ligne « Phase de l'édition », ou Administrer › Éditions). Si une famille est figée alors que vous la vouliez ouverte, repassez en Préparation pour rouvrir les quatre familles ou, en Publiée, cliquez sur « Débloquer la structure » (un bandeau le rappelle). La carte « Gel du référentiel » de Paramètres n'existe plus. `figer_referentiel` et `lever_gel` sont remplacés, sans alias, par `modifier_phase_edition` (argument `phase`, ou `structure` pour débloquer et refiger). Jusqu'en 5.0, `PUT` et `DELETE /api/editions/courant/gel/{famille}` restent des alias de la phase (figer une famille en Préparation les fige toutes) : passez à `PUT /api/editions/courant/phase` et `/api/editions/courant/deblocage-structure`. Après une publication, un script ou un import qui modifie des stands ou des créneaux est refusé en `409 REFERENTIEL_FIGE` tant que la structure n'est pas débloquée.
