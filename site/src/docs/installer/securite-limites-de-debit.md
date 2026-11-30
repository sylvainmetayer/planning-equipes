# Limiter les abus : débit, verrous et quota de calcul

Chaque route ouverte à Internet porte un plafond posé par l'application : codes d'accès, déclarations, consultation des collègues, serveur MCP, plus un quota de calcul à régler si la machine est partagée. Les compteurs vivent en mémoire (une seule instance) ; derrière un reverse proxy, ceux qui comptent par adresse supposent `CONNEXION_PROXYS_FIABLES` renseignée ([le verrou de connexion](securite-acces-administration.md#verrouiller-le-formulaire-de-connexion-de-ladmin), où figure aussi le verrou du formulaire). Celui de l'affichage mural est dans [les jetons publics](securite-jetons-publics.md#débit-cache-et-journaux).

## Les demandes de code de l'espace animateur

`POST /api/espace-animateur/{jeton}/code` est le seul endpoint public qui **déclenche un envoi de mail**. Ce qui est compté, ce sont les codes **jamais utilisés** : ouvrir la session avec le code reçu efface le compteur. Un animateur qui se connecte normalement, même souvent, n'atteint donc jamais le plafond ; seule l'accumulation de demandes sans suite, l'abus même, y mène. Au-delà : `429` avec `Retry-After`.

| Variable | Défaut | Usage |
| --- | --- | --- |
| `ESPACE_CODE_MAX_DEMANDES` | `3` | Codes non utilisés tolérés par animateur et par fenêtre |
| `ESPACE_CODE_FENETRE` | `PT10M` | Durée de la fenêtre, calée sur la validité d'un code |

## Les messages de l'organisation à l'équipe

Écrire à toute l'équipe est la seule action de l'organisation qui envoie du texte libre à des dizaines de personnes sans relecture : un mauvais périmètre ou une boucle sur l'API se paie en boîtes de réception. Deux plafonds, qui répondent `409` avec la raison : le nombre de personnes d'un message, et le nombre de messages qu'une édition envoie sur la fenêtre. Une demande refusée n'est pas comptée, et un double clic sur « Envoyer » ne part qu'une fois.

| Variable | Défaut | Usage |
| --- | --- | --- |
| `MESSAGE_EQUIPE_MAX_DESTINATAIRES` | `500` | Personnes atteintes par un seul message |
| `MESSAGE_EQUIPE_MAX_ENVOIS` | `6` | Messages par édition et par fenêtre |
| `MESSAGE_EQUIPE_FENETRE` | `PT1H` | Durée de la fenêtre |

## Débit des écritures de l'espace

L'espace est ouvert sur Internet avec une URL pour tout justificatif, et trois routes y écrivent : les déclarations de disponibilités (`POST …/disponibilites`), les demandes de covoiturage (`…/covoiturage`) et le signalement d'un empêchement (`…/signalements`, ouvert **toute l'édition**, collecte et foire fermées comprises, chaque envoi écrivant à l'organisation). Deux bornes qui ne se remplacent pas :

- le **volume** est borné par le métier : une seule proposition en attente par animateur (index unique partiel, `V59`), une seule demande de covoiturage en attente, un seul signalement ouvert par personne et par objet (`V111`). Renvoyer mille fois laisse une ligne, et l'admin n'a jamais deux versions contradictoires à arbitrer ;
- le **rythme** est borné ici : sans plafond, une session ouverte écrit et notifie à la vitesse du réseau.

| Variable | Défaut | Usage |
| --- | --- | --- |
| `ESPACE_DECLARATION_MAX_ENVOIS` | `20` | Écritures tolérées par animateur et par fenêtre |
| `ESPACE_DECLARATION_FENETRE` | `PT10M` | Durée de la fenêtre |

Chacune des trois routes a **son propre compteur** (se corriger d'un côté n'épuise pas les autres), compté avant toute validation pour qu'une boucle de refus s'arrête aussi. Au-delà : `429` avec `Retry-After`. Le compte est tenu **par animateur** et non par adresse IP : la session nomme déjà l'animateur, et une IP est ce qu'un téléphone change entre deux cellules.

Côté contenu, un jour hors des dates de l'événement et une typologie inconnue sont refusés, et la déclaration **n'écrit rien dans le référentiel** : elle attend une décision explicite de l'admin. Un porteur de jeton ne peut donc pas modifier les données d'entrée du solveur, seulement proposer. Un signalement n'écrit rien au planning.

## Consultation des postes d'un collègue

`GET /api/espace-animateur/{jeton}/collegues/{id}/postes` alimente le choix « son créneau que je veux en échange ». L'accès est **large par conception** : l'espace remet déjà à chaque animateur la liste nominative de ses collègues, une réponse ne dit que des créneaux et des stands (ce que le planning global imprimé fait circuler), et un échange dirigé peut viser n'importe qui : un filtre viderait la liste au moment où l'animateur en a besoin.

Ce qui est borné, c'est **l'énumération** : sans plafond, une session reconstituerait toute la grille, mineurs compris. Le plafond compte les **collègues différents**, pas les requêtes : revoir le même, recharger la page ou hésiter entre trois ne coûte rien.

| Variable | Défaut | Usage |
| --- | --- | --- |
| `ESPACE_COLLEGUES_MAX` | `40` | Collègues différents consultables par animateur et par fenêtre |
| `ESPACE_COLLEGUES_FENETRE` | `PT1H` | Durée de la fenêtre |

Au-delà, `429` + `Retry-After`, compté par animateur. Un id inexistant compte comme un vrai : sonder les ids coûte autant que les lire. Le refus **ne bloque jamais la demande d'échange** : la liste reste vide avec le délai affiché, et la demande part sans créneau souhaité en retour. Deux gardes de plus, qui ne comptent rien mais ferment la route :

- **la foire doit être ouverte** : la règle est déclarée **sur la route** (`@FoireOpenRequired`), dans la forme des deux gardes voisines, et le filtre tourne **après** l'authentification, donc un appelant anonyme reçoit son `401` sans apprendre si la foire est ouverte. Les écritures de la foire gardent leur contrôle dans le service et portent leur autorisation dans le `WHERE` de leur requête ;
- **le collègue doit exister dans l'édition**, sinon `404` nu : un `200 []` laisserait sonder les identifiants existants.

Reste ouvert : remplacer le trombinoscope entier par une recherche à la frappe.

## Débit du serveur MCP

`/mcp` est la seule surface authentifiée dont l'identifiant est une **clé partagée à longue durée de vie**, dans un en-tête, sans session ni second facteur. `McpRateLimiter` compte **toutes** les requêtes sous `/mcp`, authentifiées ou non, par adresse. Au-delà du plafond : `429` + `Retry-After`, **y compris avec la bonne clé** (ne compter que les échecs laisserait une clé volée appeler au rythme du réseau, et une clé collée dans un assistant hébergé voyage plus loin qu'un mot de passe).

| Variable | Défaut | Usage |
| --- | --- | --- |
| `PLANNING_MCP_MAX_REQUESTS` | `120` | Requêtes tolérées par adresse et par fenêtre ; `0` ou moins désactive le plafond |
| `PLANNING_MCP_RATE_WINDOW` | `PT1M` | Durée de la fenêtre |
| `PLANNING_MCP_TRUSTED_PROXIES` | *(la valeur de `CONNEXION_PROXYS_FIABLES`)* | Proxys inverses dont `X-Forwarded-For` est cru |

La fenêtre est **fixe, ouverte à la première requête** : passé le plafond, elle se referme quand même à l'heure, une requête refusée ne la repousse pas. C'est l'inverse des verrous (clés refusées, connexion), dont la fenêtre court depuis le dernier échec : un verrou veut qu'une tentative de plus ne rapporte rien, un plafond de débit veut qu'un client légitime sache quand revenir.

### Le verrou sur les clés refusées

Le plafond **ne rend pas la clé difficile à deviner** (à 120 requêtes par minute, plus de sept mille essais par heure) : c'est l'entropie qui le fait, et ce second garde fait qu'une **série d'essais coûte du temps**. Au-delà de `PLANNING_MCP_MAX_FAILURES` clés refusées consécutives, l'adresse reçoit `429` pendant `PLANNING_MCP_LOCKOUT_DURATION`, comptées séparément du débit.

Exception : **une clé générée depuis l'écran MCP, et en vigueur, passe le verrou.** L'adresse n'est pas l'appelant : derrière un NAT ou un proxy non déclaré, les mauvaises clés d'un inconnu verrouillaient aussi l'assistant légitime, et une clé générée porte 256 bits aléatoires que le verrou ne protège de rien. Elle passe sans prendre de place ni effacer la série. La clé de la configuration (`PLANNING_MCP_API_KEY`), dont personne n'a vérifié la force, reste derrière le verrou, **y compris quand elle est juste** : générez une clé depuis l'écran pour en sortir.

| Variable | Défaut | Usage |
| --- | --- | --- |
| `PLANNING_MCP_MAX_FAILURES` | `5` | Clés refusées consécutives tolérées par adresse ; `0` ou moins désactive le verrou |
| `PLANNING_MCP_LOCKOUT_DURATION` | `PT10M` | Durée du blocage, comptée depuis le **dernier** échec |

Deux garde-fous évitent qu'il se retourne contre un client légitime : **une requête sans clé ne compte pas** (un client pas encore configuré sonde avant d'être réglé : elle reçoit son `401` et rien d'autre), et **une requête qui s'authentifie efface la série**. Un `403` (la session admin d'un navigateur, sans le rôle `mcp`) ne compte ni n'efface : aucune clé n'y a été essayée.

> **Le succès se lit sur le statut, jamais sur `context.user()`.** Quarkus pose une identité sur le contexte de routage même pour une requête qu'il s'apprête à refuser : `user() != null` est vrai sur les `401` aussi.

L'adresse retenue est celle du [verrou de connexion](securite-acces-administration.md#verrouiller-le-formulaire-de-connexion-de-ladmin), calculée par le même code (`ClientAddress`) : `X-Forwarded-For` **par la droite**, et seulement si la connexion vient d'un proxy déclaré. `PLANNING_MCP_TRUSTED_PROXIES` reprend par défaut `CONNEXION_PROXYS_FIABLES`, et une valeur **vide** compte comme absente (un fichier compose qui transmet la variable non renseignée la pose à la chaîne vide, que le repli `${A:${B:}}` ne tient pas pour manquante). Le réglage du plafond selon l'usage : [`mcp-connexion.md`](../comprendre/mcp-connexion.md#borner-le-rythme).

> **Derrière un proxy, cette liste n'est pas facultative ici.** Le verrou de connexion ne compte que des échecs, et un déploiement qui n'a rien déclaré reste utilisable. Ce plafond-ci compte **chaque requête** : sans la liste, tous les appels arrivant par le proxy tombent sur un seul compteur, et un appelant anonyme tient le client MCP légitime en `429` à deux requêtes par seconde, sans clé, le filtre passant avant l'authentification. Renseignez `CONNEXION_PROXYS_FIABLES` en même temps que `PLANNING_MCP_API_KEY`.

### Les clés d'API nommées

Une clé nommée ([ADR 0136](repo:docs/decisions/0136-cles-d-api-nommees-et-pas-un-mode-en-tete.md)) passe par les mêmes gardes que la clé de l'instance, plus un plafond **par clé** : ses requêtes sur `/api` (en-tête `X-Api-Key`) et sur `/mcp` se comptent ensemble, quelle que soit l'adresse, et au-delà `429` avec `Retry-After`. Le verrou sur les clés refusées est **le même sur `/api` et sur `/mcp`**, avec les mêmes `PLANNING_MCP_MAX_FAILURES` et `PLANNING_MCP_LOCKOUT_DURATION` : une clé inconnue, expirée ou révoquée compte dans la série, sans que rien dise à l'appelant laquelle de ces trois raisons l'a refusé, et une clé nommée en vigueur passe le verrou comme une clé générée. Le plafond par adresse de `/mcp` reste, lui, propre à `/mcp`.

| Variable | Défaut | Usage |
| --- | --- | --- |
| `API_KEYS_MAX` | `20` | Clés en vigueur (ni révoquées ni expirées) en même temps ; au-delà, la création est refusée |
| `API_KEYS_MAX_REQUESTS` | `600` | Requêtes tolérées par clé et par fenêtre ; `0` ou moins désactive le plafond |
| `API_KEYS_RATE_WINDOW` | `PT1M` | Durée de la fenêtre |

## Quota de calcul

Une instance publique (`PUBLIC_INSTANCE=true`), par exemple exposée avec un mot de passe partagé pour une démonstration, laisse quiconque lancer des calculs, et un calcul occupe la machine des minutes durant. Si elle porte aussi une production, deux gardes d'exploitant bornent ce qu'un visiteur peut lui coûter : `SOLVER_MAX_SOLVES_PER_HOUR` (calculs acceptés sur 60 minutes glissantes) et `SOLVER_MAX_QUEUED_JOBS` (tâches en file), avec `SOLVER_SECONDS_LIMIT_MAX` pour la durée de chacun. Ils comptent pour **toute l'instance**, pas par adresse : c'est la machine qu'on protège, et un visiteur qui change d'adresse ne repart pas à zéro. Le refus est un `409` qui dit quand revenir, pas un `429`. Coupés par défaut, ignorés hors instance publique ; réglage et périmètre dans [le réglage du calcul](calcul-du-planning.md#borner-le-nombre-de-calculs-dune-instance-publique), choix dans l'[ADR 0075](repo:docs/decisions/0075-quota-de-calcul-de-l-instance-dans-l-application.md) et l'[ADR 0110](repo:docs/decisions/0110-budget-de-calcul-d-instance-file-en-memoire-quota-public.md).
