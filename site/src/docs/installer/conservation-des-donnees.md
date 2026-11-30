# Purger et conserver les données

Vous savez ce que l'application efface seule, ce qu'elle garde jusqu'à ce que vous le supprimiez, et vous tenez la purge annuelle qui fait respecter la durée annoncée aux animateurs.

## Ce qui s'efface tout seul

L'historique des actions, le journal des connexions administrateur et le résultat des courriels aux animateurs ([ce qu'on en garde](courriels.md#4-lire-ce-qui-est-gardé-de-chaque-envoi)). `JOURNAL_RETENTION` (90 jours par défaut, ISO 8601 : `P30D`, `P1Y`) borne les tables `journal_action`, `journal_connexion`, `envoi_mail` et `envoi_push` (l'issue des notifications push), que la tâche de nuit purge. Les appareils abonnés aux notifications, eux, ne se purgent pas par l'âge : ils partent avec la fiche de la personne ou avec l'édition, et se retirent d'un geste depuis l'espace. Hors des bornes admises, un jour au minimum et dix ans au maximum, **l'application refuse de démarrer** plutôt que de rogner la valeur en silence, comme pour `BACKUP_RETENTION` : à `P0D`, chaque nuit viderait l'historique entier.

La page *Historique* la lit ; personne ne l'écrit à la main et rien ne l'efface au bouton. Le bouton *Exporter en CSV* de la page *Historique* (administrateur seulement, par période) **sort ces lignes de la purge** : le fichier ne s'efface pas avec elles, et sa durée de conservation est la vôtre, à consigner comme celle des tables. Les adresses de connexion y sont tronquées. Allonger cette durée est un choix à assumer : la table entre dans chaque sauvegarde, et c'est un traitement consigné au registre ([ce qu'un hébergeur doit tenir](rgpd.md)).

## Ce qui reste jusqu'à ce que vous le supprimiez

Pour tout le reste, la durée de la clé `conservation` de `LEGAL_MENTIONS` s'affiche dans la politique de confidentialité et **rien dans le code ne l'applique**. Un engagement écrit non tenu expose plus qu'une absence d'engagement : la purge se fait donc à la main, à date fixe. C'est voulu ; ce que l'automatisation devra porter est écrit dans la [décision 0016](repo:docs/decisions/0016-purge-manuelle-avant-automatisation.md).

### La purge annuelle

Une fois par an, après l'événement :

1. exportez un dump ([sauvegarder à la main](sauvegarde-et-restauration.md#2-sauvegarder-à-la-main)) et archivez-le **chiffré** : c'est la trace ;
2. supprimez, depuis l'écran *Éditions*, les **éditions** dont la durée est échue : la cascade sur `edition_id` emporte animateurs, plannings, instantanés et jetons ;
3. vérifiez que l'espace animateur d'un jeton supprimé répond `404` ;
4. notez la date et le périmètre dans le [journal des purges](rgpd.md#tenir-le-journal-des-purges-et-des-restaurations).

### L'effacement demandé en cours d'édition

Pour un animateur d'une édition **encore active**, supprimez sa fiche à la main, **puis les copies avant vidage de son édition qui la portent encore**, soit toutes celles prises avant la suppression de la fiche : listez-les par `GET /api/planning/sauvegardes-avant-vidage`, supprimez-les une à une par `DELETE /api/planning/sauvegardes-avant-vidage/{id}` (journalisé). Le cadre RGPD est dans [les limites à consigner](rgpd-limites-a-consigner.md#les-copies-avant-vidage).

Ces copies ne sont **jamais purgées automatiquement** ([décision 0084](repo:docs/decisions/0084-sauvegarder-l-edition-avant-de-la-vider.md)) : une par vidage, hors état identique au précédent, gardée jusqu'à la suppression de l'édition, que la purge annuelle couvre donc. Chacune pèse de quelques centaines de kilooctets à un mégaoctet ; supprimer celles qui ne servent plus est un geste d'administrateur, par la même route.

### L'archive du covoiturage 3.x

La migration de la 4.0 avait rangé les demandes de covoiturage écartées ou annulées en 3.x, motif libre compris, dans `declaration_coequipier_avant_4_0` ([ce qu'elle contenait](rgpd-limites-a-consigner.md#les-demandes-de-covoiturage)). **La 5.0 supprime cette table** à sa première mise en route (migration `V171`) : il n'en reste rien dans la base, seulement dans les sauvegardes prises avant la montée, jusqu'à leur rotation. Notez la montée au registre comme une purge.

### L'archive des exclusions de publication 3.x

La migration de la 4.0 avait rangé dans `exclusion_publication_avant_4_0` les personnes dont le dernier envoi de publication était un report : l'identifiant de la personne, de l'édition et de la version publiée, et la date, sans nom ni texte libre. Même régime : **la 5.0 supprime cette table** (migration `V171`), avec les autres archives de la 4.0 ([ce que la 5.0 supprime](passer-a-la-5-0.md)).

## La mesure du réalisé

Aucune tâche planifiée ne la calcule : l'écran « Mesures d'édition » le fait à la demande ([ADR 0092](repo:docs/decisions/0092-le-realise-se-calcule-a-la-demande.md)). La première lecture faite une fois le dernier créneau terminé, quand quelque chose a été publié, écrit la mesure dans `mesure_edition` (nature `REALISE`) : absences, remplacements, sièges vides et heures perdues, par typologie, sans aucune personne. L'édition suivante la lit sur son écran Versions et l'onglet Besoin, en calculant d'abord celle de chaque édition terminée et publiée qui n'en a pas ; la suppression d'une édition écrit la sienne avant de l'effacer.

La mesure **n'est écrite qu'une fois** : une correction faite après coup (une absence saisie le lendemain) ne la modifie pas. Elle n'est pas écrite, et le journal applicatif le dit, tant que le passé figé est désactivé (`PASSE_FIGE=false`). Elle **survit à la suppression de l'édition**, c'est son objet.

Pour la **refiger** après une correction qui doit compter, il n'y a pas de bouton : supprimez ses lignes, la prochaine lecture les réécrit à partir du plan du moment.

```sql
DELETE FROM mesure_edition WHERE nature = 'REALISE' AND edition_id = '<id de l''édition>';
```

L'identifiant se lit sur l'écran Éditions. La mesure supprimée disparaît aussi de l'écran Versions de l'édition suivante jusqu'à la lecture qui la réécrit ; une édition supprimée entre-temps ne sera plus jamais refigée.
