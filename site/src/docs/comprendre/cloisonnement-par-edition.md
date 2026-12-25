# Une édition, une partition des données

> **En bref**
>
> - Aucune requête ne lit ni n'écrit l'édition d'une autre : le prédicat `edition_id` est posé par `JdbcEditionScope` et vérifié par un test qui lit tout le SQL du backend.
> - À lire avant d'ajouter une table, une requête ou un travail de fond : hors requête, `EditionContext` lève une exception, il faut nommer l'édition par `executeIn`.
> - Au plus une édition est active, et elle seule publie, envoie des courriels et ouvre l'espace animateur.

Aucune requête ne peut lire ou écrire l'édition d'une autre, et ce n'est pas une affaire de discipline : le prédicat d'édition est posé par un assistant unique et vérifié par un test qui lit tout le SQL du backend. Vous saurez comment l'édition d'une requête est résolue, comment une écriture traverse le code jusqu'au commit, comment on compare des versions de deux éditions sans jamais les mélanger, et ce que change le fait qu'une seule soit active.

Les choix de départ, et ce qui les a fait évoluer, sont dans [l'ADR 0001](repo:docs/decisions/0001-cloisonnement-par-edition.md).

## Le principe

Toutes les tables métier portent `edition_id`, et leurs identifiants métier une clé primaire composite `(edition_id, id)`. Une édition est un référentiel complet, une grille de créneaux et un planning résolu : « Année 2025 » et « Année 2026 » coexistent sans que rien ne circule de l'une à l'autre.

Le client désigne son édition par l'en-tête `X-Edition-Id`, requête par requête. Ce n'est pas un état global : deux onglets travaillent sur deux éditions en même temps. Les routes qui ne travaillent dans aucune édition (liste des éditions, configuration, authentification) s'en passent ; le détail HTTP est dans [les conventions de l'API](api-conventions.md).

## Comment l'édition d'une requête est résolue

`EditionContext` répond à la seule question que pose toute requête SQL du référentiel : dans quelle édition suis-je ? Il tranche dans cet ordre :

1. une édition forcée sur le fil courant par `EditionContext.executeIn` : un calcul ou une tâche planifiée écrit dans l'édition pour laquelle il a été lancé, même si le navigateur a changé d'édition depuis ;
2. l'édition du jeton d'espace animateur que porte la requête ;
3. l'en-tête `X-Edition-Id`, qui doit désigner une édition connue, sinon `400 EDITION_INCONNUE` ;
4. rien d'autre : sans en-tête, `400 EDITION_REQUISE`.

Il n'y a aucun repli sur une « édition par défaut ». Le frontend choisit son édition avant tout écran (`editionChosenGuard`).

Hors requête, `EditionContext` lève une exception au lieu de deviner. Un travail qui survit à sa requête, comme un calcul ou le planificateur de notifications, doit nommer son édition par `executeIn`. Seul un contexte de requête qu'aucun client n'a ouvert (le transport MCP autour d'un outil non ciblé sur une édition, le harnais de test) se résout à l'édition active ; un outil MCP ciblé refuse d'abord l'appel qui n'a pas son argument `edition`.

![Une écriture du référentiel, de l'en-tête X-Edition-Id au commit](repo:docs/diagrammes/edition-requete.svg)

<sub>Source : [`diagrammes/edition-requete.puml`](repo:docs/diagrammes/edition-requete.puml).</sub>

## Le prédicat est posé par un assistant, vérifié par un test

`JdbcEditionScope` prépare chaque requête avec l'édition courante déjà liée à son premier paramètre (`scope.prepare`) : le prédicat `edition_id = ?` s'écrit avant tout autre `?`, et les autres paramètres se lient dans l'ordre où la requête les écrit (`BoundStatement`), sans index à compter ; un test refuse un `?` placé avant celui de l'édition et tout index écrit à la main. Il ouvre aussi les transactions (voir plus bas).

Ce n'est pas l'assistant qui garantit le prédicat, c'est `IsolationEditionStructurelleTest`. Il lit le SQL de tout le backend et échoue sur toute requête visant une table métier sans `edition_id`. Il suit l'indirection : constante `static final`, variable locale, concaténation, paramètre d'un assistant privé.

Une forme qu'il ne sait pas suivre (`StringBuilder`, `String.join`, une constante d'une autre classe, une variable réaffectée après sa déclaration) fait échouer le test, sauf si elle figure dans `INDIRECTIONS_ASSUMEES` avec une raison écrite. Toute table nommée par une requête préparée qu'il résout doit être déclarée soit partitionnée (`TABLES_METIER`), soit globale avec son motif (`TABLES_HORS_EDITION`).

Le filet a des bords, qu'il faut connaître : le SQL passé par un `Statement` simple (`DatabaseDumpService`, la table temporaire d'`EditionRepository`) n'est pas ancré, et une requête dont le nom de table est elle-même une variable n'a pas de nom à classer.

Une nouvelle table du référentiel suit la même convention et passe par cet assistant. Il y a un dépôt par famille (`StandRepository`, `AnimateurRepository`…) plutôt qu'un dépôt unique, pour que le prédicat reste auditable d'un `grep` sur le paquet. La seule écriture qui traverse toutes les familles, remplacer le référentiel par celui d'un scénario, passe par `ReferenceDataImportRepository`, qui emprunte une connexion et la passe à chaque dépôt.

`ReferenceData` est l'interface étroite que la construction d'un problème lit du référentiel, et rien d'autre. C'est ce qui permet aux tests qui n'ont ni conteneur ni base de construire des problèmes.

## La base le vérifie aussi

Depuis la 7.0, le prédicat n'est plus la seule barrière ([ADR 0150](repo:docs/decisions/0150-seconde-barriere-de-cloisonnement-dans-la-base.md)). L'application se connecte avec un compte limité, membre du rôle `planning_application`, et chaque table de `TABLES_METIER` porte une politique de ligne `edition_courante` : le compte n'y voit que les lignes de l'édition liée à sa connexion (`app.edition_id`), aucune si elle est vide. Le propriétaire du schéma, qui migre et sauvegarde, n'est pas soumis aux politiques (pas de `FORCE`), si bien que les migrations de données et la suppression en cascade d'une édition voient tout.

L'édition est liée en un seul point : `EditionConnectionHook`, un intercepteur du pool de connexions, la pose à chaque emprunt d'après `EditionContext.editionIdIfAny(connexion)` (vide hors requête et hors `executeIn`, jamais une exception). Son repli sur l'édition active lit sur la connexion prêtée, jamais sur une seconde, qui affamerait un pool saturé. Une conséquence à garder en tête : une connexion empruntée avant un `executeIn` garde l'édition d'avant ; on emprunte à l'intérieur.

Un traitement qui veut plusieurs éditions les parcourt une à une dans `executeIn` (`EditionContext.inEachEdition`, `sumOverEditions`) ; la copie d'une édition lit la source dans des tables temporaires puis écrit la cible, dans la même transaction. Les trois seuls passages par-dessus la barrière sont les fonctions `SECURITY DEFINER` qui résolvent un jeton public (espace animateur, abonnement ICS, affichage mural) en une édition et un identifiant. Une table nouvelle à `edition_id` reçoit sa politique dans sa migration, et `CloisonnementBaseStructuralTest` lit le catalogue de la base pour le refuser autrement.

## Une transaction est un `scope.write`

Il n'y a pas de gestionnaire de transactions. Chaque `JdbcEditionScope.write` ou `writeAndReturn` ouvre une transaction, la valide ou l'annule, et restaure l'autocommit de la connexion avant de la rendre au pool.

Une unité de travail qui doit tout écrire ou rien (un stand avec les typologies et l'emplacement qu'il nomme, un import) fait ses écritures sous un seul `write` et passe sa `Connection` aux dépôts et services qui en prennent une. Une méthode qui prend une `Connection` rejoint la transaction de l'appelant ; une qui n'en prend pas valide seule. La règle est dans la signature, et c'est la raison pour laquelle `@Transactional` n'a pas été retenu : un intercepteur donnerait au même appel l'un ou l'autre sens selon une annotation posée plusieurs cadres plus haut, et le `commit()` manuel du scope lèverait sous JTA.

## Comparer des versions de deux éditions sans les mélanger

Comparer deux versions du plan, même de deux éditions, ne demande aucune requête inter-éditions. Chaque côté est lu dans son édition, par `EditionContext.executeIn` et les services ordinaires, puis la comparaison se fait en mémoire.

## Une seule édition parle à l'extérieur

Au plus une édition est active (`edition.active`, index unique partiel) ; aucune est un état valide, entre deux événements ([ADR 0072](repo:docs/decisions/0072-une-seule-edition-active.md)). Toute édition naît inactive (création, duplication, import) et reste pleinement utilisable en interne. La seule édition active publie, envoie des courriels aux animateurs et ouvre l'espace animateur, le flux ICS et l'affichage mural.

Quatre mécanismes portent cette règle, pour qu'un nouveau chemin ne puisse pas l'oublier :

- une méthode de service qui envoie un courrier ou publie porte `@RequiresActiveEdition` (`service/edition/`), et l'intercepteur répond `409 EDITION_INACTIVE` ;
- `NotificationDispatcher` écarte toute `Notification` d'une édition inactive ; `editionScoped` y est un `switch` exhaustif, si bien qu'un nouveau cas ne compile pas tant que quelqu'un n'a pas décidé ;
- les filtres de jeton répondent pour une édition inactive exactement comme pour un jeton inconnu ;
- les webhooks et l'alerte météo interrogent `OutboundEditionPolicy`, et nulle part ailleurs ([tâches de fond](taches-de-fond-et-notifications.md)).

`ActiveEditionEmissionStructuralTest` échoue sur tout envoi de `MailService` ou tout outil MCP sortant qui n'est ni gardé ni justifié.

Le verrou « un seul calcul à la fois » est, lui, global à l'instance, pas par édition.
