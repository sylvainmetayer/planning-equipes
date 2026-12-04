# Écrire les référentiels par l'API

> **En bref**
>
> - Comment les identifiants sont attribués, ce que renvoie une écriture refusée (modification concurrente, calcul en cours), comment contrôler et dériver la grille de créneaux par le générateur, et comment importer un fichier.
> - À lire avant d'écrire un client des référentiels : un identifiant n'est jamais choisi par l'appelant, et `modifieLe` renvoyé tel quel protège deux onglets de s'écraser en silence.
> - Piège : pendant un calcul, supprimer ou modifier un stand, un animateur ou un créneau est refusé en `409`, car l'atterrissage réécrit les sièges ; les autres écritures passent mais le calcul en cours ne les verra pas.

Les référentiels (stands, animateurs, créneaux, typologies, emplacements, ajustements) suivent le même schéma CRUD, cloisonné par édition. Vous saurez comment les identifiants sont attribués, ce que renvoie une écriture refusée (modification concurrente, calcul en cours), comment contrôler et dériver la grille de créneaux, et comment importer un fichier. Les [horaires des stands](api-horaires-des-stands.md) et les [avertissements de saisie](api-avertissements-de-saisie.md) ont leur page.

## Identifiants et codes

Un identifiant n'est jamais choisi par l'appelant ([ADR 0050](repo:docs/decisions/0050-identifiants-generes-par-edition.md)) : le `POST` de création l'attribue et le rend (`A1`… pour un animateur, `S…` stand, `T…` typologie, `L…` emplacement, `C…` ajustement, numérotés par édition ; `E1`… pour une édition). Un `id` dans le corps d'une création est ignoré, et un numéro libéré par une suppression ne sert plus. Un ajustement fait exception : on le modifie en renvoyant son `POST` avec son identifiant, qui doit exister (`400` sinon). Les stands, typologies et emplacements portent un `code` facultatif (`STRATEGIE`), unique dans l'édition (`409`) et jamais de la forme d'un identifiant (`400`) : c'est la clé que les fichiers d'import citent. Une typologie citée par un stand ou un animateur s'écrit par identifiant ou par code ; l'identifiant est enregistré. Un nom d'édition de la forme `E` suivi d'un nombre est refusé (`400`).

Les typologies sont référencées par clé étrangère : un `id` inconnu répond `400`, supprimer une typologie encore utilisée aussi. `polyvalent` désigne la typologie des profils polyvalents, au plus une à la fois : la poser sur une autre retire le drapeau de la précédente.

## Ce qu'une écriture exige

- Un stand porte au moins une typologie : `typologiesProposees` vide répond `400` en nommant le stand (le contrôle ne joue qu'à l'écriture : une ancienne ligne sans typologie se lit et se résout encore).
- Un créneau requiert une date, un début et une fin (`400` sinon). Une fin antérieure ou égale au début est acceptée : c'est ainsi que s'écrit un créneau qui franchit minuit (20:00 à 00:00 dure quatre heures), et lui seul lit une fenêtre de stand datée du lendemain.
- Les contraintes ad hoc et les verrouillages sont des états : on les supprime et on les recrée. Une paire d'animateurs ne peut pas être à la fois en incompatibilité et en affinité (`400`) ; une cible déjà verrouillée renvoie `200` sans doublon ([exceptions ad hoc](exceptions-ad-hoc.md), [verrous](plan-verrous-et-publication.md)).

## Modification concurrente

Chaque ligne des six référentiels porte `modifieLe`, la date de sa dernière écriture, que le `GET` renvoie et que le formulaire renvoie telle quelle : sans garde, deux onglets qui enregistrent la même fiche laisseraient le second écraser le premier en silence ([ADR 0023](repo:docs/decisions/0023-modification-concurrente-par-horodatage.md)).

| `modifieLe` envoyé | Effet |
| --- | --- |
| égal à celui de la ligne | écrit |
| différent | `409` sans rien écrire, corps `{ message, code: "MODIFICATION_CONCURRENTE", modifieLe }` avec la valeur courante |
| absent ou `null` | écrit sans contrôle (un import, un script, un écrasement délibéré) |

Le `code` distingue ce `409` de celui du solveur occupé. L'IHM propose Recharger (rien n'est écrit) ou Écraser quand même (le même payload repart sans `modifieLe`).

Les autres écritures qui portent la précondition :

- l'édition en masse envoie un `PUT` par ligne : une ligne modifiée ailleurs est refusée seule ;
- `PUT /api/ouvertures-stands/grille` en porte un par stand (`stands[].modifieLe`) ; `PUT /api/animateurs/competences/grille` un par fiche (`animateurs[].modifieLe`), mais répond `200` avec un compte rendu par ligne : `WRITTEN`, `STALE` (le `409` de la fiche) ou `REJECTED` avec son motif, une ligne périmée n'annulant pas les autres ;
- un webhook la lit dans `modifiedAt`, un préréglage de consigne dans `modifieLe`. Une consigne posée sur plusieurs dates porte une table `date → horodatage` : une date sans entrée n'est pas contrôlée, une entrée pour une date que la demande ne pose pas est refusée (`400`), et le refus d'une date annule toute la pose ;
- le `PUT` de chacune des quatre sections des paramètres (`/api/parametres/legal`, `organisation`, `notifications`, `calcul`) lit `modifieLe` dans le corps ; les anciennes racines de la 3.x, qui l'ignoraient à l'écriture, ont quitté l'API en 5.0 ;
- les outils MCP `modifier_*` l'acceptent en argument facultatif ; omis, ils relisent la ligne juste avant d'écrire.

Les imports ne la portent pas : ils remplacent ou fusionnent un référentiel entier. La vérification fait partie de l'écriture : un seul ordre SQL dont le `ON CONFLICT DO UPDATE` porte la précondition et ne renvoie aucune ligne quand elle échoue (lire puis écrire laisserait passer deux enregistrements séparés d'une milliseconde). La persistance d'un calcul ne touche pas `modifieLe`, sinon toute fiche ouverte entrerait en conflit après chaque résolution.

## Supprimer, et ce que la suppression emporte

`GET /api/stands/usages`, `GET /api/animateurs/usages` et `GET /api/creneaux/usages` chiffrent ce qui référence une sélection, pour que la confirmation le dise avant de supprimer : postes pourvus du plan enregistré, ajustements manuels, verrouillages, consignes (toujours zéro pour un animateur). Répéter `id` renvoie un total agrégé, ce qui laisse une suppression en lot à un seul appel. Le décompte informe sans bloquer ; un `id` inconnu compte pour zéro (pas de `404`) ; une requête sans `id`, ou avec un `id` de créneau non numérique, répond `400` ; un siège vide ne compte pas. Les quatre compteurs ne forment pas un inventaire : zéro partout ne veut jamais dire « rien ne le référence », car d'autres tables suivent en cascade sans être comptées (échanges, horaires d'un stand, compétences et souhaits).

Supprimer un créneau ou un stand emporte les postes qui s'y trouvaient et eux seuls. Supprimer un animateur vide ses postes sans les supprimer : un poste sans animateur est une place non pourvue, visible dans `postesNonPourvus` et les écrans de couverture au lieu de faire paraître le plan mieux couvert qu'il ne l'est. En lot, chaque suppression est sa propre transaction.

## Écrire pendant un calcul

Tant qu'une résolution tient le solveur de l'édition, écrire est refusé (`409`, le corps portant le job et un `message` lisible tel quel) pour : supprimer et modifier un stand, un animateur ou un créneau, réinitialiser l'édition, importer un scénario, réaffecter un poste (réparation, jour J, `modifier_affectation`) et accepter un échange. L'atterrissage du calcul supprime et réinsère tous les sièges, réécrit date et heures des créneaux, et réenregistre stands et animateurs depuis les objets capturés au démarrage ; les créations passent, une entité absente au démarrage n'étant nommée par aucun poste du résultat.

L'atterrissage du calcul supprime et réinsère tous les sièges depuis le plan de départ, réécrit date et heures des créneaux, et réenregistre stands et animateurs depuis les objets capturés au démarrage. Les créations passent : une entité absente au démarrage n'est nommée par aucun poste du résultat.

- Le refus est cantonné à l'édition du job : un calcul lancé sur A bloque A même si l'onglet est passé sur B ; une résolution seulement en file ne bloque rien.
- Il passe avant tout le reste de la méthode : un `404`, un `400` ou un `409 REFERENTIEL_FIGE` s'effacent derrière lui.
- Il se pose sur la méthode de service par `@RefusedWhileSolving`, jamais dans la ressource : la route REST et l'outil MCP rencontrent le même garde.

Les autres écritures passent (typologies, emplacements, contraintes ad hoc, paramètres légaux, verrouillages, poids des contraintes, créations) : l'atterrissage ne les défait pas, mais le calcul en cours ne les reflétera pas. L'IHM verrouille ces saisies le temps du calcul (`editingLocked`) ; un assistant MCP, sans écran, reçoit `RESOLUTION_EN_COURS` dans `avertissements` ([ADR 0020](repo:docs/decisions/0020-avertir-dans-la-reponse-d-ecriture.md)), avec le même périmètre que le refus. Voir [les outils MCP](mcp-outils.md) et [le calcul](api-calcul.md).

## La grille de créneaux

Un créneau se crée seul (`POST /api/creneaux`) ou en lot par **le générateur de créneaux** ([ADR 0126](repo:docs/decisions/0126-un-generateur-de-creneaux-unique.md)), depuis l'une de trois sources : les gabarits (journées types de la 3.x), les horaires des stands, ou un motif récurrent. Trois gestes valent pour toutes : `POST /api/generateur-creneaux/apercu` n'écrit rien et rend le verdict sur la grille qui résulterait, `.../application` écrit, `.../retrait` retire des dates du calendrier des gabarits (leurs créneaux restent).

```json
POST /api/generateur-creneaux/apercu
{ "source": "RECURRENCE",
  "recurrence": { "jours": "JOURS_SEMAINE", "dateDebut": "2026-07-06", "dateFin": "2026-07-19",
    "joursSemaine": ["MONDAY","TUESDAY","WEDNESDAY","THURSDAY","FRIDAY"],
    "exclusions": ["2026-07-14"],
    "fenetres": [ { "heureDebut": "09:00", "heureFin": "12:00" },
                  { "heureDebut": "14:00", "heureFin": "18:00" } ] } }
→ { "source": "RECURRENCE", "nombreGeneres": 18, "creneaux": [ … ], "controle": { … } }
```

`jours` reprend le sélecteur des horaires de stand (`TOUS`, `JOURS_SEMAINE`, `PLAGE`, `DATES`) ; une récurrence ajoute sans jamais remplacer. Une génération qui répète un créneau existant ressort en `DOUBLON` (`ERREUR`) ; `400` sur une demande mal formée. Un créneau est une vacation : un chevauchement le même jour est la forme normale de deux relèves décalées ([ADR 0037](repo:docs/decisions/0037-une-grille-est-toujours-des-vacations.md)). Les routes de la 3.x (récurrence, dérivation et journées types) ont quitté l'API en 5.0 : le générateur est la seule porte.

`GET /api/creneaux/controle` rend les anomalies de la grille (`severite` `ERREUR` ou `AVERTISSEMENT`, `type`, `date`, `message`), celles d'ouverture des stands et le rapport de faisabilité (`null` sans stand ou sans créneau). Deux plafonds de durée s'y lisent : au-delà de `parametresLegaux.dureeVacationMaxMinutes` (6 h par défaut, art. L3121-16) un avertissement `VACATION_TROP_LONGUE`, au-delà de ce que laisse le repos quotidien une erreur `REPOS_QUOTIDIEN_IMPOSSIBLE`. `GET /api/creneaux/diagnostic` décrit la grille en place (vacations, dates, `joursFeries`). **Jours fériés** : le contrôle ajoute `VACATION_JOUR_FERIE` (une ligne par date) quand des vacations tombent un jour férié et que l'édition compte au moins un mineur disponible ce jour-là (art. L3164-6) ; sans mineur disponible il se tait (un festival ouvre légitimement le 14 juillet), rien n'est bloqué, et le message compte les mineurs sans les nommer. `GET /api/jours-feries?debut=AAAA-MM-JJ&fin=AAAA-MM-JJ` rend les fériés d'une plage.

**La source `STANDS` : dériver la grille des horaires de stands.** Chaque heure où un stand ouvre ou ferme est une coupure, et chaque tranche entre deux coupures où un stand au moins est ouvert devient un créneau. La demande porte `derivation: { dateDebut, dateFin, heureFermeture, dureeMinimaleMinutes, remplacer }` :

- `heureFermeture` donne une fin aux fenêtres « jusqu'à la fermeture » (`00:00` pour minuit : le dernier créneau franchit minuit).
- Une tranche plus courte que `dureeMinimaleMinutes` (15 par défaut) rejoint la suivante, ou la précédente à défaut ; un trou plus court est refermé plutôt que de couper le créneau en deux.
- `remplacer` juge et, à l'écriture, remplace toute la grille, le plan résolu partant avec elle ; sinon les créneaux s'ajoutent.

Seuls les jours qu'un stand déclare « ouvert sur ces fenêtres » participent : un stand muet sur un jour est ouvert quand les autres le sont. La réponse porte les créneaux, les `coupures`, les `joursSansFenetre` et le verdict `controle` ; `400` sans aucune fenêtre.

**La source `GABARITS`.** Les gabarits se gèrent sous `/api/generateur-creneaux/gabarits` et leur calendrier sous `PUT /api/generateur-creneaux/calendrier` ; `GET /api/generateur-creneaux` rend les deux et les dates en écart. L'application matérialise le calendrier par différence (créneaux conservés, mis à jour, créés, supprimés avec leurs sièges) ; une date sans gabarit n'est jamais touchée. `.../reconnaissance` fait le chemin inverse : elle remplace les gabarits par ceux que la grille implique. Un créneau créé sur un jour que l'édition ne comptait pas déplie le modèle des stands ([ADR 0104](repo:docs/decisions/0104-les-horaires-d-un-stand-sont-une-liste-de-plages-datees.md)).

## Imports par fichier

Les imports sont partiels et prévisualisés : `…/analyse` rend un rapport sans ouvrir de transaction, puis la route d'écriture relit le même fichier, rejoue toutes les vérifications et écrit les lignes acceptées en une transaction. L'écriture reçoit le fichier et jamais le rapport affiché (un rejeu ou un corps fabriqué repasse par les mêmes contrôles) ; le fichier n'est jamais écrit sur disque ([ADR 0021](repo:docs/decisions/0021-import-tabulaire-partiel-et-previsualise.md)). Seul l'import des animateurs a ce contrat depuis la 4.0 : les imports CSV des typologies, emplacements, stands, créneaux et journées types, et celui de la grille des stands, répondent `410 Gone` avec un renvoi vers l'import YAML (`POST /api/reference-data/import-scenario-fichier`) ([ADR 0128](repo:docs/decisions/0128-le-yaml-est-le-classeur-complet-le-csv-ne-sert-qu-aux-animateurs.md)).

| Import | Routes | Corps |
| --- | --- | --- |
| Animateurs | `POST /api/animateurs/import-csv/analyse`, `POST /api/animateurs/import-csv`, `GET /api/animateurs/import-csv/exemple` | `{ fileName, content, mapping, replaceAnimateurs, replaceJoursIndisponibles }` |

Pour les animateurs, `mapping` associe un champ à un index de colonne (`null` : champ absent, jamais écrasé) ; un `mapping` absent demande la correspondance proposée d'après les en-têtes, un mapping fourni mais vide est pris tel quel. Le rapport est le même pour l'aperçu et l'écriture (`applied` les distingue) : `rows[]` porte par ligne son numéro physique, son verdict (`CREATED`, `UPDATED`, `REJECTED`), ses motifs de refus et ses avertissements.

Refus portant sur le fichier entier, avant toute écriture : `400` pour un fichier vide, `.xlsx`, `.xls`, `.ods`, binaire, de plus de 1 000 000 caractères ou 5 000 lignes, non UTF-8, pour un mapping ne désignant ni identifiant, ni prénom, ni nom, et pour un remplacement complet demandé alors qu'une ligne est rejetée ; `409` sans créneau dans l'édition ou pendant une résolution. Les formats de fichier sont dans [les imports CSV](imports-csv.md).
