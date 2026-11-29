---
ordre: 45
---

### Les copies avant vidage de la 3.x sont supprimées

- **Avant (4.x)** : une copie avant vidage rangée par une 3.x gardait son planning dans une colonne à part (`plan`), à côté d'un scénario au format de la 3.x. La 4.x la relisait à la volée comme un fichier récent : elle restait restaurable et téléchargeable.
- **Après (5.0)** : cette lecture est retirée, avec celle du format de la 3.x. La migration `V171` **supprime les copies rangées par une 3.x**, puis la colonne `plan` de `sauvegarde_avant_vidage` ; elle écrit leur nombre au journal de démarrage. **C'est irréversible.** Les copies prises en 4.x, qui portent leur planning en dernière section du fichier, ne sont pas touchées. Une copie « avant restauration » qui visait une copie supprimée reste, sans cette référence.
- **Ce que vous faites** : **avant** de monter, en 4.x, comptez ces copies :

  ```sql
  SELECT edition_id, id, origine, cree_le FROM sauvegarde_avant_vidage WHERE plan IS NOT NULL ORDER BY cree_le;
  ```

  Aucune ligne : rien à faire. Sinon, pour chacune dont vous avez encore besoin, restaurez-la (`POST /api/planning/sauvegardes-avant-vidage/{id}/restauration` : l'état qu'elle remplace est sauvegardé au format récent) ou téléchargez-la (`GET /api/planning/sauvegardes-avant-vidage/{id}`) : le fichier obtenu est un export YAML complet, son planning en section `plan:`, à garder comme la base ([les copies avant vidage](rgpd-limites-a-consigner.md#les-copies-avant-vidage)). Réimporté à la main, ce fichier ne remet que le scénario. Les autres disparaissent à la montée ; notez-le au registre comme une purge.
