# Intégrer l'application : journal, alertes, webhooks, exports et sauvegarde

> **En bref**
>
> - Comment lire le journal des actions et ce qu'il refuse de contenir, régler les envois de nuit et l'alerte météo, brancher un outil extérieur sur les webhooks en vérifiant leur signature, et connaître les contours de la marque, des exports, de la sauvegarde et de l'import de scénario côté API.
> - À lire avant de brancher un outil extérieur : les codes d'événement des webhooks ne se renomment pas, la signature se vérifie sur le corps brut et `X-Planning-Livraison` est la clé d'idempotence du récepteur.
> - Invariant : le journal ne contient ni valeur ni identité (un identifiant seul, le nom est joint à la lecture), et aucun événement de webhook ne porte une personne.

Vous saurez lire le journal des actions et ce qu'il refuse de contenir, régler les envois de nuit et l'alerte météo, brancher un outil extérieur sur les webhooks en vérifiant leur signature, et connaître les contours de la marque, des exports, de la sauvegarde et de l'import de scénario côté API.

## Journal des actions

`GET /api/historique?limite=200` rend ce qui a été fait dans l'édition courante, du plus récent au plus ancien, par pages de 500 lignes au plus. Filtres : `nature=exports` (fichiers sortis), `nature=donnees` (modifications qu'un calcul recevrait), `nature=regles` (activation, poids ou niveau d'une règle, sans la valeur), `depuis`/`jusqua` (**`depuis` exclu, `jusqua` inclus**) et `avant`, curseur (l'id de la dernière ligne affichée).

| Paramètre | Effet |
| --- | --- |
| `nature=exports` | ne rend que les fichiers sortis de l'application |
| `nature=donnees` | ne rend que les modifications qu'un calcul recevrait |
| `nature=regles` | ne rend que les changements d'activation, de poids ou de niveau d'une règle (`entiteId` : la règle), sans la valeur |
| `depuis`, `jusqua` | bornent une période (deux instants ISO-8601), **`depuis` exclu, `jusqua` inclus** |
| `avant` | curseur : l'id de la dernière ligne affichée, pour la page suivante |

La recherche par `nature` est **choisie par la base** et porte sur toute la rétention : un export enfoui sous deux cents modifications plus récentes est retrouvé. Les bornes sont celles de `GET /api/historique/changements` : `nature=donnees&depuis=<fin de la résolution>` rend exactement les lignes que l'onglet Calculer a comptées (abouties seulement). Un curseur dont la ligne a disparu rend une page vide plutôt qu'un refus (seule la purge de nuit retire une ligne, et toutes les plus anciennes avec). `GET /api/historique/actions` rend l'inventaire des actions décrites, dont le drapeau `export` que tient `CatalogueActions`. Le journal est en lecture seule, définitivement ; la table est bornée par une **rétention** (`JOURNAL_RETENTION`, 90 jours par défaut) appliquée par la tâche de nuit.

### Ce qu'une ligne porte, et ce qu'elle ne portera jamais

Une ligne dit quand, qui, l'action et sa phrase en français, ce qu'elle visait, **les noms des champs qu'une modification a réellement changés** (pour l'archive CSV des référentiels, les noms des référentiels emportés) et si elle a abouti ou été refusée, avec son code HTTP. L'auteur est :

| Auteur | Quand |
| --- | --- |
| `ADMIN` | une action de l'administration |
| `ANIMATEUR` | l'appel a **prouvé** l'être : session ouverte par le code e-mail, code juste échangé contre elle, adresse attestée par le proxy, ou jeton d'abonnement dédié |
| `ANONYME` | une route ouverte sans cette preuve |
| `ASSISTANT` | un appel MCP |
| `SYSTEME` | la tâche de nuit |

L'auteur se décide sur cette preuve, jamais sur le code HTTP : un mauvais code est un 400, une demande de code bridée un 429. Le lien de l'espace seul ne prouve pas qui le tient ; l'animateur désigné par le jeton reste la cible de la ligne.

Deux choses n'y figurent pas, et c'est le contrat :

- **aucune valeur** : « nom, email » dit ce qui a bougé, jamais ce que c'est devenu ;
- **aucune identité** : la table stocke un identifiant ; `acteurNom` et `entiteNom` sont résolus depuis le référentiel **à la lecture**, si bien qu'une fiche supprimée laisse une ligne qui ne nomme plus personne.

### Ce qui est tracé

Les écritures et les sorties de données (exports PDF, ICS, CSV, archive, scénario YAML, dump, envois de courriel) sont tracées, jamais les simples consultations. Un `POST` qui ne fait que calculer est déclaré **sans trace, avec son motif**, dans `CatalogueActions`. Un téléchargement est un `GET` tracé quand même, car il emporte des données de personnes ; les actions `EXPORT_*` et `TELECHARGEMENT_ESPACE_*` ne comptent **pas** dans `/api/historique/changements` : sortir une copie ne périme aucune résolution.

Un téléchargement d'espace n'est tracé **qu'une fois l'identité prouvée** : refusé avant (404, 401), il n'écrit rien, car une ligne par tentative livrerait la table au premier venu. Deux familles de `GET` restent sans trace, avec leur motif : les fichiers d'exemple, et `/api/abonnements/{token}/planning.ics`, relu seul par l'agenda toutes les quelques heures.

## Notifications planifiées

`GET` et `PUT /api/parametres/notifications` règlent les délais des envois de nuit **de cette édition**. Qu'ils partent ou non ne se règle pas ici : seule l'édition active envoie ([ADR 0072](repo:docs/decisions/0072-une-seule-edition-active.md)).

| Champ | Rôle |
| --- | --- |
| `heureRappelVeille` | heure locale à partir de laquelle le rappel J-1 peut partir, **23h00 au plus tard** : la tâche s'exécute une fois par heure et la fenêtre se ferme à minuit ; une heure plus tardive ne partirait jamais, elle est refusée (`400`) |
| `delaiRelanceHeures` | silence toléré après la publication avant une relance (1 à 720) |
| `ancienneteEchangeJours` | attente d'une demande d'échange avant alerte (1 à 60) |

Une édition neuve, dupliquée ou importée naît inactive. Le rythme de la machine n'est pas dans l'API : `NOTIFICATIONS_CRON` et `NOTIFICATIONS_TIMEZONE`, voir [l'exploitation](../installer/exploitation.md). Le mécanisme des tâches est décrit dans [tâches de fond et notifications](taches-de-fond-et-notifications.md).

`GET /api/alertes` rend ce que ces tâches ont laissé sur le bureau, plus récent d'abord. `limite` s'applique **par type** (50 par défaut, 500 au maximum) : un plafond global laisserait une poignée de fiches sans adresse (une alerte chaque soir) enterrer les `ALERTE_ECHANGE`, les seules qui appellent une **décision**. Une alerte se referme en traitant ce qu'elle signale. **Chaque envoi est réservé en base avant de partir**, sur une clé primaire `(edition_id, type, cle)` : la tâche insère et n'envoie que si l'insertion a écrit une ligne ; tourner toutes les heures, redémarrer ou rejouer à la main n'écrit donc à personne deux fois, et une demande d'échange n'est signalée **qu'une fois**.

## Alerte météo

`GET` et `PUT /api/parametres/meteo` portent les réglages de l'édition : `actif`, `horizonJours` (1 à 14), les seuils de température et de rafales, l'orage et un préréglage de consigne suggéré par phénomène, plus l'état de la dernière interrogation (`state.outcome` : `READ`, `OUT_OF_FORECAST`, `NO_PLACE`, `UNREACHABLE`), `serviceEnabled` (`METEO_ENABLED`) et `editionMayEmit`. Le `PUT` porte `modifieLe` comme précondition. `POST /api/parametres/meteo/test` interroge **maintenant**, avec les seuils de l'édition, alerte active ou non, et résume la prévision par date sans lever d'alerte : c'est la seule façon d'essayer l'alerte sur une date simulée, la tâche du matin ne gardant que les dates qu'Open-Meteo prévoit (les seize jours à venir), si bien qu'une recette figée loin de la date réelle répond `outOfForecast`.

Une alerte ne pose jamais de consigne. Elle est une ligne de `GET /api/alertes` (`type` `METEO_ALERTE`, clé `date|PHÉNOMÈNE|palier`) dont `lien` mène à `/regles?onglet=consignes&date=…&nouvelle=1&prereglage=…` : le formulaire s'ouvre rempli, et l'admin relit les stands et enregistre lui-même.

- Une consigne déjà posée sur la date est nommée par l'alerte au lieu d'une suggestion.
- Une alerte sur **aujourd'hui** (à l'horloge du jour J) ne suggère rien et n'a pas de `lien` : une consigne ne se pose que sur un jour à venir.
- Une prévision stable ne relève pas d'alerte ; une prévision qui s'aggrave d'un palier (deux degrés, dix km/h, la grêle avec l'orage) en lève une nouvelle.

L'outil MCP `consulter_alertes_meteo` lit les mêmes alertes. Le choix de ces deux tâches : [ADR 0074](repo:docs/decisions/0074-deux-jobs-planifies-de-plus-webhooks-et-meteo.md).

## Webhooks sortants

`/api/webhooks` (administration) configure ce que l'application annonce à un outil extérieur. La configuration est **d'instance**, pas d'édition : le payload dit de quelle édition il parle, et seule l'édition active émet ([ADR 0072](repo:docs/decisions/0072-une-seule-edition-active.md)). Les formats et la garde anti-SSRF sont dans [la sécurité des appels sortants](../installer/securite-appels-sortants.md).

| Code d'événement | Quand | `donnees` |
| --- | --- | --- |
| `planning.publie` | une publication est partie | `instantaneId` (l'id de la version publiée : la clé garde son nom de la 3.x, que lisent des intégrations extérieures), `destinataires`, `envoyes`, `sansEmail`, `echecs`, `differes`, `planningsChanges` |
| `echange.soumis` | une demande d'échange arrive sur le bureau | `nombre` |
| `echanges.en_attente` | la tâche de nuit signale des demandes qui dorment | `nombre`, `ancienneteMaxJours` |
| `disponibilites.declaree` | une déclaration attend d'être appliquée | `joursIndisponibles`, `souhaits` |
| `resolution.terminee` | une résolution est finie (écran, MCP ou file) | `score`, `faisable` |
| `sauvegarde.echec` | la sauvegarde nocturne a échoué (événement d'instance, `edition` vaut `null`) | `tentativeLe`, `raison`, `echecsConsecutifs` |
| `meteo.alerte` | l'interrogation du matin a levé des alertes | `nombre`, `alertes` : pour chacune `date`, `phenomene` (`chaleur`, `rafales`, `orage`), `valeur`, `seuil`, `palier`, `lieux` (un nombre), `prereglageSuggere` |
| `absence.signalee` | un animateur a signalé depuis son espace qu'il ne viendra pas | `jour`, `portee` (`journee` ou `siege`), `poste` (le stand et les horaires du siège, `null` pour la journée) |
| `absence.traitee` | l'organisation a classé ou accepté un signalement (deux événements distincts si les deux arrivent) | `jour`, `portee`, `poste`, `issue` (`classee` ou `acceptee`) |
| `echange.arbitre` | l'organisation a accepté ou refusé une demande d'échange | `issue` (`acceptee` ou `refusee`) |
| `remplacement.applique` | un siège a été donné à quelqu'un à la main (assistant de réparation, panneau Siège, MCP) ; vider un siège n'en est pas un | `jour`, `poste` |
| `consigne.posee` | des consignes ont été posées ou levées, un message par opération | `issue` (`posee` ou `levee`), `jours` |
| `envois.echec` | un lot de courriels (publication, relance des confirmations) a eu des échecs ; un lot sans échec n'émet rien | `modele` (`publication` ou `relance`), `echecs`, `total` |
| `test` | « Envoyer un test » | aucune |

Un flux n8n filtre sur ces codes : ils ne se renomment pas. **Aucun ne porte de personne**, seulement des comptes et des identifiants. Un webhook choisit ses événements un par un : ceux ajoutés dans une version ne sont jamais envoyés à un webhook existant tant que l'organisateur ne les a pas cochés. Chaque fait part dans son propre message, sans regroupement des rafales ; l'échec d'un webhook n'empêche jamais l'action qu'il annonce. Le service météo injoignable n'émet aucun événement. La `raison` d'une sauvegarde en échec est une **catégorie** (« pg_dump a échoué »), jamais le message de `pg_dump`, qui nomme l'hôte, l'utilisateur et des chemins du serveur.

### Format générique et signature

```http
POST /webhook/planning HTTP/1.1
Content-Type: application/json
X-Planning-Evenement: planning.publie
X-Planning-Livraison: 7d1e…-…
X-Planning-Horodatage: 1752343380
X-Planning-Signature: sha256=2c6d5dd0…

{"id":"7d1e…","evenement":"planning.publie","survenuLe":"2026-07-12T18:03:00Z",
 "edition":{"id":"2026","nom":"Année 2026"},"donnees":{…},"lien":"https://…/publication?edition=2026"}
```

- `X-Planning-Signature` vaut `sha256=` suivi du HMAC-SHA256 hexadécimal de `horodatage + "." + corps`, avec le secret affiché **une fois** à la création du webhook ou à sa régénération. Le corps signé est, à l'octet près, celui reçu : vérifiez sur le corps brut, jamais sur un JSON re-sérialisé.
- `X-Planning-Horodatage` est en secondes Unix et fait partie de ce qui est signé. **Refusez au-delà de cinq minutes d'écart** : un corps rejoué plus tard ne passe plus.
- `X-Planning-Livraison` (et `id` dans le corps) identifie la livraison, **pas la tentative** : un réessai et un « Renvoyer » gardent le même. C'est la clé d'idempotence du récepteur.
- `survenuLe` est l'heure **réelle** de l'événement, même quand l'instance simule une autre date (mode jour J de démonstration).

Vérification en Python :

```python
import hashlib, hmac, time

def verifier(secret: str, horodatage: str, signature: str, corps: bytes) -> bool:
    if abs(time.time() - int(horodatage)) > 300:
        return False
    attendu = hmac.new(secret.encode(), horodatage.encode() + b"." + corps,
                       hashlib.sha256).hexdigest()
    return hmac.compare_digest("sha256=" + attendu, signature)
```

### Livraison et journal

Chaque événement crée une livraison par webhook actif abonné. Un premier essai part aussitôt, hors du fil de l'opération. Ensuite, une erreur réseau, un `408`, un `429` (dont le `Retry-After` est respecté, plafonné à 12 h) ou un `5xx` sont réessayés après 1 min, 5 min, 30 min, 2 h et 12 h : six tentatives au plus, puis `FAILED`. Un nom qui ne se résout pas (DNS) est réessayé de même.

Toute autre réponse, une redirection comprise, est définitive : `ABANDONED`. Il en va de même d'une adresse que la garde refuse, d'un secret que la clé n'ouvre plus et d'une livraison sur une édition qui n'est plus active : chaque essai, réessai et « Renvoyer » compris, repose la question.

| Route | Rôle |
| --- | --- |
| `GET /api/webhooks/{id}/livraisons` | le journal : les 100 dernières, gardées 30 jours (statut, tentative, code, durée, phrase fixe en cas d'erreur, jamais le corps de la réponse) |
| `POST /api/webhooks/livraisons/{id}/renvoi` | remet une livraison au début de son calendrier, sous le même identifiant |
| `POST /api/webhooks/{id}/test` | envoie l'événement `test` et attend la réponse, sans réessai : le seul appel synchrone (`maxAttempts` vaut `1`) |
| `POST /api/webhooks/{id}/secret` | régénère le secret HMAC |

Les secrets ne se relisent jamais : le secret HMAC est dans la réponse de l'appel qui l'a généré (`POST /api/webhooks`, `POST /api/webhooks/{id}/secret`, ou un `PUT` passant un webhook au format générique), et l'adresse d'un webhook Slack, Discord ou Matrix revient réduite à son hôte. Sur un `PUT`, une adresse ou un jeton laissé vide **conserve** le précédent.

## Marque et mentions légales

`GET /api/branding` et `GET /api/mentions-legales` sont **publics**, comme `/api/config` : une mention légale réservée aux connectés manque ses lecteurs (celui qui décide s'il fait confiance au site, l'animateur dont le lien a expiré). Le frontend lit la marque **une fois, avant son démarrage**.

- `productName` n'est jamais vide ; **`logoUrl` vide signifie « aucun logo »**, jamais « le logo par défaut » : aucun client n'hérite de la marque d'un autre.
- Les champs légaux valent la chaîne vide quand la clé de `LEGAL_MENTIONS` manque, et la page affiche alors **ce qui manque** plutôt qu'un éditeur inventé. Ils vivent en configuration, non dans le code : le dépôt est public, et l'adresse d'un éditeur personne physique est une donnée personnelle.
- `mesureAudience` et `suiviErreurs` sont vrais quand le token Cloudflare et le DSN Sentry ont une valeur ; la politique de confidentialité y accroche les paragraphes qui nomment Cloudflare et Bugsink. Ils passent par cet endpoint et non par `/api/config`, dont la lecture échoue en silence vers une configuration désactivée et **masquerait** ces paragraphes là où les outils tournent.
- `demoInstance` dit si l'instance s'est déclarée de démonstration (`LEGAL_DEMO_INSTANCE`) : `scripts/verifier-deploiement.sh` le demande à l'instance pour savoir si des mentions obligatoires vides sont un défaut.

## Exports

La génération se fait côté serveur. Le planning est envoyé dans le corps de la requête (`POST /api/planning/export/pdf/animateur/{animateurId}`, `.../ics/animateur/{animateurId}`, `.../pdf/all`, `.../ics/all`, `.../bundle/all`), **sauf l'export global** `GET /api/planning/export/pdf/global` et les deux archives `GET /api/planning/export/pdf/all` et `GET /api/planning/export/bundle/all` (mêmes chemins, sans corps) : un planning de la taille de l'événement pèse plusieurs mégaoctets en JSON, que l'appelant n'a pas à téléverser, ces exports lisent donc la même source que les calendriers. L'envoi par courriel est le renvoi individuel `POST /api/planning/envoi/animateur/{animateurId}` ; l'envoi collectif est la publication ([API de publication](api-planning-et-publication.md)). Formats et archive de fin d'événement : [exports et archives](exports-et-archives.md).

## Sauvegarde automatique

La sauvegarde de nuit est réglée par l'hébergeur, pas par l'API. `GET /api/backups` rend l'état complet (emplacement et rétention, interrupteur, prochaine exécution, dernière tentative, dumps présents) ; `PUT /api/backups/active` avec `{ "active": false }` **suspend** la sauvegarde, `true` la reprend : c'est la seule valeur que l'écran écrit. Comme le dump SQL, ces routes ignorent `X-Edition-Id` : une sauvegarde prend l'instance entière.

Trois absences sont voulues et durables ([ADR 0015](repo:docs/decisions/0015-sauvegarde-par-pg-dump-restauration-hors-application.md)) : pas de téléchargement d'un dump (il porte les noms, dates de naissance et adresses de tous les animateurs, mineurs compris), pas de restauration ([la sauvegarde et la restauration](../installer/sauvegarde-et-restauration.md)), pas d'écriture de l'emplacement ni de la rétention (`BACKUP_DIR`, `BACKUP_RETENTION`).

## Import de scénario

L'import est un diff, non un remplacement aveugle. Les stands et animateurs du fichier sont mis à jour **en place** : un animateur conservé garde son `access_token` (les liens imprimés survivent), ses sessions, ses demandes hors créneaux remplacés et son e-mail si le fichier n'en porte pas. Seuls les absents du fichier sont supprimés, en cascade. Sont en revanche **toujours** effacés le planning résolu, les verrous, les contraintes ad hoc et la trace de résolution ; les créneaux sont remplacés par ceux du fichier.

`GET /api/reference-data/impact-import` chiffre ce périmètre **avant** d'importer : c'est ce qu'affiche le dialogue de confirmation, qui enregistre aussi un instantané quand un planning résolu existe. Les sections optionnelles du fichier (`parametres`, avec ses sections `legal` et `organisation`, `typologies`, `contraintes`, `edition`) sont appliquées si présentes et laissées telles quelles sinon ; un ancien `parametresSolveur` est lu et ignoré, l'import le disant. `edition:` route l'import vers l'édition désignée, créée vide au besoin. Les routes d'import sont `POST /api/reference-data/import-scenario` et `POST /api/reference-data/import-scenario-fichier`; le format est décrit dans [le scénario YAML](scenario-yaml.md).

Le validateur, `POST /api/reference-data/valider-scenario-fichier`, joue tout ce qu'un import vérifie avant d'écrire, références croisées comprises, sans rien importer, et répond **toujours 200**, y compris pour un fichier vide ou mal formé : le verdict est dans le corps. `erreurs` dit ce que l'import refuserait ; `avertissements` ce qu'il accepterait en le signalant, dont les indices d'un fichier tronqué (dernière ligne sans retour à la ligne, sections obligatoires absentes après la dernière présente, dernière entrée d'une liste arrêtée avant les clés que portent toutes les autres). L'import renvoie ces mêmes avertissements. Une coupure tombée pile entre deux entrées ou deux sections facultatives ne laisse aucun indice. Les autres formats d'import sont dans [les imports CSV](imports-csv.md) et la reprise d'une édition dans [restaurer une édition](restaurer-une-edition.md).

## Deux pièges

**Un dump pris avant la migration `V52` ne se réimporte plus.** Le dump nomme ses colonnes une à une, et `V52` a renommé `animateur.jeton_acces` en `access_token` : l'import refuse avec `column "jeton_acces" ... does not exist`. Pour récupérer un tel fichier, remplacez cette chaîne avant de le charger : c'est sa seule occurrence.

**`POST /api/planning/reset` vide l'édition courante**, pas la base. Les autres éditions ne sont pas touchées.
