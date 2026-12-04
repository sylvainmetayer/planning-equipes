# Savoir ce que chaque rôle peut appeler

> **En bref**
>
> - Vous savez quel périmètre de routes ouvre chaque rôle : administrateur, organisateur, lecteur, responsable de stand, droit RH.
> - Il vous faut accorder les droits dans *Paramètres › Comptes*, à des comptes venus de l'annuaire OIDC ou de comptes locaux.
> - À retenir : le responsable de stand lit `/api/responsable/*` et n'y écrit qu'un signalement (« il manque quelqu'un ») ; le droit RH porte sur une édition et n'ouvre que `/api/rh/*`.

Chaque rôle (administrateur, organisateur, lecteur, responsable de stand, droit RH) ouvre un périmètre précis de routes. Les droits s'accordent dans Paramètres › Comptes ; les comptes viennent de [l'annuaire OIDC](oidc.md) ou de [comptes locaux](securite-acces-administration.md#les-quatre-portes-de-ladministration).

## Ce que le rôle organisateur n'ouvre pas

- **`organisateur`** : ouvre `/api` dans les seules éditions que ses droits en vigueur nomment (un droit « toutes éditions » les couvre toutes). Une autre édition est refusée comme une édition inexistante (`EDITION_INCONNUE`, 400) et absente de la liste. Il n'ouvre pas les routes d'instance, réservées à `admin` (403) : comptes, webhooks, clé MCP, clés d'API, sauvegardes, export et import de toute la base, écran Débogage, machine de calcul, journal des connexions, demande d'une personne (RGPD), horloge simulée, création, renommage, duplication, activation et suppression d'une édition. L'écran ne propose ces gestes qu'à un administrateur, renvoie les autres vers lui, et l'adresse du Débogage le leur dit en une phrase. L'import de scénario lui reste ouvert, dans son édition courante seulement : une section `edition:` qui en désigne une autre, ou une à créer, est refusée (400).
- **`lecteur`** (une édition) : voit comme un organisateur, sans le jeton d'espace, le téléphone, l'adresse e-mail ni la date de naissance des animateurs (il lit seulement qui est mineur au premier jour de l'événement), mais le serveur refuse toute écriture, tout calcul et tout export de données brutes ; seuls les PDF et ICS passent. Le refus se juge édition par édition : `GET /api/auth/me` dit (`lectureSeule`) si l'édition que la requête nomme est en lecture seule pour ce compte, et l'écran suit ce champ, de sorte qu'un compte lecteur d'une édition et organisateur d'une autre écrit dans la seconde ([ADR 0099](repo:docs/decisions/0099-le-lecteur-voit-sans-rien-ecrire.md), inventaire : `RoutesLecteurStructuralTest`).
- **`responsable_stand`** : n'ouvre que `/api/responsable/*` ([ADR 0095](repo:docs/decisions/0095-le-responsable-de-stand-lit-son-stand.md), plus bas).
- Le `/mcp` accepte aussi un jeton OAuth du fournisseur, sous les mêmes droits ([`mcp-connexion.md`](../comprendre/mcp-connexion.md)) ; sa clé d'API reste.
- **Une clé d'API nommée** (rôle lecteur ou organisateur, éditions nommées) : lue comme un compte qui porterait ce droit sur ces éditions, par les mêmes filtres, sur `/api` (`X-Api-Key`) et sur `/mcp` ; jamais administrateur, donc jamais les routes d'instance ni la gestion des clés ([`mcp-connexion.md`](../comprendre/mcp-connexion.md#une-clé-nommée-limitée-à-un-rôle-et-à-des-éditions), [ADR 0136](repo:docs/decisions/0136-cles-d-api-nommees-et-pas-un-mode-en-tete.md)). Le balayage `LecteurCanariTest` la passe comme un compte lecteur.

## Le classement des routes par rôle

| Fichier (`src/test/resources/`) | Ce qu'il liste |
| --- | --- |
| `routes-organisateur.txt` | Chaque route d'une ressource « par édition » qui n'est pas `@InstanceOnly` |
| `routes-responsable.txt` | Les routes de `ResponsableResource` (lecture seule) |

## Le responsable de stand : un droit de lecture, pas une porte de plus

Un compte (OIDC ou local) peut porter un droit `RESPONSABLE_STAND` (Paramètres › Comptes) : **une édition, un ou plusieurs de ses stands**, une expiration facultative. Il donne le rôle `responsable_stand` : `/api/*` hors `/api/responsable/*` lui répond `403` (`role-gestion` ne le contient pas, et `@RolesAllowed` double la règle HTTP sur chaque méthode).

- **Lecture seule, à une exception** : les deux routes de lecture sont des `GET`, et une seule écriture existe, « il manque quelqu'un » (`POST /api/responsable/stands/{standId}/manques`) : une vacation en cours d'un de ses stands, sans nom ni texte, qui ne change pas le plan et que l'organisation classe sur l'écran Aujourd'hui. Elle est limitée en débit par compte et journalisée ; `ResponsableProjectionStructurelleTest` refuse toute autre méthode.
- **Édition active seulement** (ADR 0072) : la requête ne nomme ni édition ni stand. Le service lit l'édition active et les stands des droits en vigueur, et rend une vue vide quand rien ne s'ouvre (droit expiré ou retiré, compte désactivé, édition inactive) : la réponse ne distingue pas « pas à vous » de « n'existe pas ».
- **Une projection, jamais le domaine** : horaires, places pourvues et vides et, selon le réglage, prénom et nom. Pas d'adresse, de téléphone, d'âge ni de statut mineur. Le plan lu est le plan **publié**, jamais le plan de travail.
- **Pas de cache** : `Cache-Control: no-store`.
- **Seuls les administrateurs règlent la visibilité des noms** (`@InstanceOnly`), et l'affichette, construite de la même vue, suit le même réglage.

## Le droit RH : le rapport de conformité, une édition à la fois

Un compte peut porter un droit `RH` (Paramètres, onglet *Comptes*), **pour une édition** (la base refuse un droit RH sans édition). Il donne le rôle `rh`, qui n'ouvre que `/api/rh/*` (`role-rh`, aussi ouvert à `admin`) ; tout le reste de l'API lui répond `403`. Il s'ajoute aux autres droits du compte : un RH qui est aussi organisateur garde la portée d'organisateur.

- **L'édition est dans le chemin**, jamais dans `X-Edition-Id` : un compte qui n'est que RH n'est organisateur d'aucune édition. `RhService` décide du droit édition par édition ; une édition sans droit et une édition inconnue répondent **le même `404`**.
- **Chaque consultation et chaque export (PDF, CSV) est journalisé** par `RhService` dans l'édition du rapport (le filtre de réponse classerait sous l'édition de l'en-tête), avec l'identifiant du compte, jamais son adresse : les deux routes de fichier sont dans la liste argumentée de `CatalogueActions` pour cette raison.
- **Le rapport lit le plan publié**, jamais un brouillon (`409` sans publication), sans date de naissance ni adresse : un nom, le statut mineur. **Pas d'outil MCP** : il ne sort jamais vers un assistant.
- **Les contacts d'urgence et représentants légaux** (`/api/rh/editions/{id}/contacts`) suivent les mêmes règles (droit RH ou administrateur, une édition par droit, `404` indistinct, lecture et écriture journalisées). L'administrateur et l'organisateur lisent aussi ceux d'une seule personne (`/api/animateurs/{id}/contacts`, journalisé, fermé au compte en lecture seule et au responsable de stand), jamais dans une liste. L'animateur lit et écrit les siens par son espace (`/api/espace-animateur/{jeton}/contacts`, session par code requise), jamais ceux d'un autre ; il corrige de même son propre numéro de téléphone (`/api/espace-animateur/{jeton}/telephone`), seule écriture de la fiche que l'espace ouvre. Ils vivent dans `animateur_contact`, pas dans `Animateur` : `ContactsEspaceTest` cherche le numéro saisi dans l'espace d'un collègue, les fiches et le scénario exporté, et ne le trouve nulle part.
