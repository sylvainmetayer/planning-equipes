# Purger et conserver les données

Vous savez ce que l'application efface seule, ce qu'elle garde jusqu'à ce que vous le supprimiez, et vous réglez la purge qui fait respecter la durée annoncée aux animateurs.

## Ce qui s'efface tout seul

L'historique des actions, le journal des connexions administrateur et le résultat des courriels aux animateurs ([ce qu'on en garde](courriels.md#4-lire-ce-qui-est-gardé-de-chaque-envoi)). `JOURNAL_RETENTION` (90 jours par défaut, ISO 8601 : `P30D`, `P1Y`) borne les tables `journal_action`, `journal_connexion`, `envoi_mail` et `envoi_push` (l'issue des notifications push), que la tâche de nuit purge. Les appareils abonnés aux notifications, eux, ne se purgent pas par l'âge : ils partent avec la fiche de la personne ou avec l'édition, et se retirent d'un geste depuis l'espace. Hors des bornes admises, un jour au minimum et dix ans au maximum, **l'application refuse de démarrer** plutôt que de rogner la valeur en silence, comme pour `BACKUP_RETENTION` : à `P0D`, chaque nuit viderait l'historique entier.

La page *Historique* la lit ; personne ne l'écrit à la main et rien ne l'efface au bouton. Le bouton *Exporter en CSV* de la page *Historique* (administrateur seulement, par période) **sort ces lignes de la purge** : le fichier ne s'efface pas avec elles, et sa durée de conservation est la vôtre, à consigner comme celle des tables. Les adresses de connexion y sont tronquées. Allonger cette durée est un choix à assumer : la table entre dans chaque sauvegarde, et c'est un traitement consigné au registre ([ce qu'un hébergeur doit tenir](rgpd.md)).

## Ce que la purge automatique supprime

La durée de la clé `conservation` de `LEGAL_MENTIONS` s'affiche dans la politique de confidentialité : deux variables la font tenir, **vides par défaut**, et vide veut dire que rien n'est supprimé (une montée de version n'efface jamais une édition par surprise ; la carte *Prêt pour l'événement* de Paramètres, onglet Instance, signale les durées non renseignées). Elles se posent en jours ISO 8601 (`P1095D`, trois ans), de `P30D` à `P3650D` : hors de ces bornes, **l'application refuse de démarrer**. La tâche de nuit des envois automatiques les applique, sur une instance de démonstration jamais.

| Variable | Ce qu'elle supprime | Conseillé |
| --- | --- | --- |
| `EDITION_RETENTION` | une édition entière, une fois cette durée écoulée depuis son **dernier créneau** | trois ans, `P1095D` |
| `ACCOUNT_RETENTION` | l'identité d'un compte **désactivé** (pseudonymisé), une fois cette durée écoulée depuis sa désactivation | deux ans, `P730D` |

### Les éditions échues

L'édition est supprimée **par le chemin du bouton *Supprimer* de l'écran *Éditions*** : animateurs, plannings, publications, copies avant vidage, liens d'accès et portée des clés d'API partent avec elle, et un test vérifie que la suppression n'oublie aucune table qui porte ses données. Ce qui survit est dit : la mesure du réalisé (`mesure_edition`, sans aucune personne, décrite plus bas) et les droits des comptes qui visaient l'édition, retirés et datés. Quatre garde-fous :

- **l'édition active n'est jamais purgée**, quelles que soient ses dates, ni une édition encore en **préparation** (la copie de l'an dernier, jamais activée : ses créneaux datés ne sont pas ceux d'un événement) : seulement signalée dans le journal applicatif ;
- **une édition sans créneau n'a pas de date** : elle n'est jamais purgée, seulement signalée dans le journal applicatif ;
- **jamais sans préavis** : trente jours avant, la carte *Prêt pour l'événement* annonce l'édition et le jour de sa purge, et un courriel part aux administrateurs (`MAIL_ADMIN`), avec le nom de l'édition et aucune personne. Le délai de trente jours ne court qu'une fois l'avis parti : un envoi en échec est retenté au passage suivant. **Sans adresse `MAIL_ADMIN`**, aucun courriel ne peut partir et la carte est le seul avis : renseignez-la avant de poser la durée. Une durée posée sur d'anciennes éditions les annonce d'abord : la première purge tombe trente jours après le premier avis, jamais le soir même ;
- **un refus est respecté** : une édition qu'un calcul occupe encore, ou la dernière qui reste, est laissée au passage suivant.

**La purge ne prend pas de dump avant de supprimer.** Le préavis est fait pour cela : pendant ces trente jours, téléchargez l'archive de fin d'événement et sortez un dump de la rotation ([sauvegarder à la main](sauvegarde-et-restauration.md#2-sauvegarder-à-la-main)), chiffré, hors machine. Allonger `EDITION_RETENTION` avant l'échéance annule l'avis : un nouveau message annonce la nouvelle date.

### Les comptes désactivés

La ligne du compte est **pseudonymisée**, jamais supprimée, comme le décrivent [les limites à consigner](rgpd-limites-a-consigner.md#les-comptes-des-organisateurs). Un compte actif n'est jamais touché.

### Le journal de conservation

Chaque opération de la tâche écrit une ligne dans `journal_conservation` : la **nature** (`EDITION_PURGEE`, `COMPTE_PSEUDONYMISE`, et pour les demandes d'une personne `EXPORT_PERSONNE`, `ANONYMISATION_PERSONNE`, `SUPPRESSION_PERSONNE`), la date, le **nombre d'objets** supprimés (au total et par table) et l'identifiant de l'édition. **Jamais un nom ni une adresse.** La table est de l'instance, sans `edition_id` : la ligne survit à l'édition qu'elle décrit, n'est pas purgée (elle ne contient aucune donnée personnelle) et n'entre pas dans l'export SQL. L'administrateur la lit dans Paramètres, onglet Instance, carte *Journal de conservation* : c'est elle que vous reportez au [registre](rgpd.md#tenir-le-journal-des-purges-et-des-restaurations).

## Ce qui reste jusqu'à ce que vous le supprimiez

Tant que les variables ne sont pas posées, **rien dans le code n'applique la durée annoncée**, et un engagement écrit non tenu expose plus qu'une absence d'engagement : la purge se fait alors à la main, à date fixe. Ce qu'aucune des deux ne couvre : l'effacement demandé par une personne (plus bas), les archives de la 3.x, les copies avant vidage qu'on supprime à part. Le raisonnement est dans la [décision 0145](repo:docs/decisions/0145-purge-automatique-de-la-conservation.md), qui remplace la [0016](repo:docs/decisions/0016-purge-manuelle-avant-automatisation.md).

### La purge manuelle

Variables absentes, une fois par an, après l'événement :

1. exportez un dump ([sauvegarder à la main](sauvegarde-et-restauration.md#2-sauvegarder-à-la-main)) et archivez-le **chiffré** : c'est la trace ;
2. supprimez, depuis l'écran *Éditions*, les **éditions** dont la durée est échue : la cascade sur `edition_id` emporte animateurs, plannings, instantanés et jetons ;
3. vérifiez que l'espace animateur d'un jeton supprimé répond `404` ;
4. notez la date et le périmètre dans le [journal des purges](rgpd.md#tenir-le-journal-des-purges-et-des-restaurations).

### L'effacement demandé en cours d'édition

Une personne qui demande à être effacée, ou à savoir ce que l'application détient d'elle, se traite à l'écran *Demande d'une personne* (*Administrer*, réservé aux administrateurs), quelle que soit la phase de l'édition : le choix entre anonymiser et supprimer est le vôtre, après un aperçu, et les copies avant vidage qui la portent sont supprimées avec elle. Les copies d'une autre fiche se listent par `GET /api/planning/sauvegardes-avant-vidage` et se suppriment une à une par `DELETE /api/planning/sauvegardes-avant-vidage/{id}` (journalisé). Le cadre RGPD est dans [les limites à consigner](rgpd-limites-a-consigner.md#les-copies-avant-vidage).

Ces copies ne sont **jamais purgées automatiquement** ([décision 0084](repo:docs/decisions/0084-sauvegarder-l-edition-avant-de-la-vider.md)) : une par vidage, hors état identique au précédent, gardée jusqu'à la suppression de l'édition, que la purge couvre donc. Chacune pèse de quelques centaines de kilooctets à un mégaoctet ; supprimer celles qui ne servent plus est un geste d'administrateur, par la même route.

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
