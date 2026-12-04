# Brancher un assistant IA sur le serveur MCP

> **En bref**
>
> - Comment un client MCP s'authentifie auprès de l'instance (clé, clé nommée ou OAuth), comment renouveler la clé, ce qui borne le rythme et les essais, comment passer un proxy d'accès et ce qui ne sort jamais vers l'assistant.
> - À lire avant de brancher un assistant ou d'exposer `/mcp` : tant qu'aucune clé n'est configurée ou générée, `/mcp` répond `401` à tout le monde, et derrière un proxy `CONNEXION_PROXYS_FIABLES` doit être renseigné.
> - Invariant : nom, prénom et date de naissance d'un animateur ne sortent jamais par MCP, seulement des vues dédiées, des messages anonymisés et des textes libres réduits à « renseigné ou non ».

Vous savez comment un client MCP (Claude, Le Chat, un outil maison) s'authentifie auprès de l'instance, comment renouveler la clé, ce qui borne le rythme et les essais, comment passer un proxy d'accès, et ce qui ne sort jamais vers l'assistant. Ce que l'assistant peut faire une fois connecté est dans [les outils du serveur MCP](mcp-outils.md) ; l'organisateur trouvera l'essentiel dans [les outils de l'organisateur](../regles/outils-de-l-organisateur.md).

Le serveur répond sur `POST /mcp` (streamable HTTP) et `GET /mcp/sse` (`quarkus-mcp-server-http`). Presque tout ce que fait l'administration est exposé ; la seule restriction de fond est la confidentialité des données animateur.

![Un appel d'outil MCP, de la clé au service](repo:docs/diagrammes/mcp.svg)

<sub>Source : [`diagrammes/mcp.puml`](repo:docs/diagrammes/mcp.puml).</sub>

## Choisir la clé ou OAuth

Deux portes, au choix du client ([ADR 0097](repo:docs/decisions/0097-mcp-par-oauth-et-rotation-de-la-cle.md)). La **clé** se présente dans un en-tête configurable (`X-MCP-Api-Key` par défaut, `PLANNING_MCP_API_KEY_HEADER`) ou en `Authorization: Bearer` ; c'est le choix des clients sans OAuth et des instances derrière un proxy d'accès qui consomme `Authorization`. **OAuth** s'ajoute dès que le fournisseur d'identité est configuré (`OIDC_ENABLED`, [la connexion OIDC](../installer/oidc.md)). Tant que `PLANNING_MCP_API_KEY` est vide et qu'aucune clé n'a été générée, `/mcp` répond `401` à tout le monde : le serveur peut vider la base, un refus de servir vaut mieux qu'une exposition sans authentification.

La politique de `/mcp` exige le rôle `mcp`, que porte seule l'identité construite à partir de la clé : une session admin de navigateur reçoit `403`, car avec une politique `authenticated` le cookie de l'authentification par formulaire aurait laissé un navigateur connecté atteindre `/mcp` sans clé. Quand un client envoie `Authorization: Bearer`, une valeur à trois segments séparés par des points est tenue pour un jeton OAuth : elle ne compte pas comme un essai de clé dans le verrou plus bas, sans quoi un jeton expiré bloquerait l'adresse.

## Se connecter par OAuth

Avec le fournisseur configuré, `/mcp` est une ressource protégée au sens de la spécification d'autorisation MCP : le `401` porte `WWW-Authenticate: Bearer resource_metadata=…` et `/.well-known/oauth-protected-resource` nomme le fournisseur, de quoi laisser un client découvrir seul où ouvrir la connexion. `OIDC_MCP_AUDIENCE` (défaut `planning-mcp`) est l'audience que le jeton doit porter, à déclarer chez le fournisseur.

Le jeton ne vaut que pour **un compte actif** de l'application qui a un droit d'administrateur ou d'organisateur en vigueur ; ses rôles chez le fournisseur ne comptent pas. Un compte inconnu, désactivé ou seulement responsable de stand reçoit `403`.

- Un **administrateur** dispose des mêmes outils qu'avec la clé.
- Un **organisateur** ne désigne que les éditions de ses droits : une autre est refusée comme inconnue. Il n'a pas les outils d'instance (création, renommage, duplication, activation, suppression d'éditions, sauvegardes), et les outils de jobs se limitent à ses éditions. `McpEditionStructurelleTest` impose que tout outil sans édition soit `@InstanceOnlyTool` ou justifié.
- Un **lecteur** n'a que les outils `readOnlyHint = true` sans calculer (`@Computes` : simulations, prévisualisations, réparations…), sur ses éditions ([ADR 0099](repo:docs/decisions/0099-le-lecteur-voit-sans-rien-ecrire.md)).

Le journal des actions garde l'assistant comme auteur, comme avec la clé.

## Renouveler la clé sans toucher au serveur

L'écran MCP propose **Générer une nouvelle clé**. L'action exige un administrateur **connecté depuis moins de 10 minutes** (`AUTH_RECENT_WINDOW`, `PT10M` par défaut), exigence que partage la révélation de la clé de configuration, et remplace une re-saisie de mot de passe. Sinon le serveur répond `409` avec le code `RECONNEXION_REQUISE_<mode>` et l'écran propose de se reconnecter :

| Mode | Reconnexion |
| --- | --- |
| `OIDC` | chez le fournisseur, rappelé avec `prompt=login` et `max_age=0`, puis retour sur l'écran |
| `LOCAL` | page de connexion : mot de passe et code |
| `BREAK_GLASS` | formulaire du secours |

L'instant de connexion est le `auth_time` du jeton d'identité : un fournisseur qui ne l'envoie pas, ou qui ignore `max_age` et `prompt`, ne permet pas la reconnexion. Pour un formulaire, c'est l'instant noté en mémoire par empreinte du cookie de session : un redémarrage demande à chacun de se reconnecter.

La clé n'est montrée **qu'une fois** : seule son empreinte (SHA-256) est conservée. On choisit combien de temps l'ancienne reste valable : aucun, 15 minutes, 1 heure ou 24 heures sur l'écran, 7 jours au plus par l'API (`POST /api/mcp/cle/rotation`). Le journal garde l'action (`CLE_MCP_ROTEE`), jamais la clé. `PLANNING_MCP_API_KEY` marche tant qu'aucune clé n'a été générée ; à la première génération elle devient « l'ancienne », puis ne rouvre plus rien : vous pouvez la retirer du déploiement. Une clé générée n'est plus révélable (`409` sur `POST /api/mcp/cle`) : en cas de perte, on en génère une autre.

## Une clé nommée, limitée à un rôle et à des éditions

Pour un assistant qui analyse sans écrire, un tableau de bord d'une seule édition ou un script de lecture, la clé de l'instance donne trop : elle ouvre tout, réinitialisation comprise. Paramètres › MCP › **Clés d'API nommées** (administrateur seulement) en crée de plus étroites ([ADR 0136](repo:docs/decisions/0136-cles-d-api-nommees-et-pas-un-mode-en-tete.md)) : un nom, un rôle, les éditions vues, une expiration facultative.

- **Lecteur** : lit dans ses éditions, refuse l'écriture et le calcul comme le droit Lecteur d'un compte, par les mêmes filtres (`LecteurFilter`, l'intercepteur MCP) ; il ne voit jamais le jeton d'espace d'un animateur ;
- **Organisateur** : écrit dans ses éditions seulement, et ne rencontre ni les routes d'instance (`@InstanceOnly`) ni les outils `@InstanceOnlyTool` ;
- une clé n'est jamais administrateur : elle ne crée pas de clé et ne touche ni aux comptes ni aux webhooks. Aucun outil MCP ne crée ni ne lit une clé.

Elle se présente comme la clé de l'instance sur `/mcp` (`X-MCP-Api-Key` ou `Authorization: Bearer`) et, sur `/api`, dans l'en-tête `X-Api-Key`. La valeur (`apk_…`) n'est montrée **qu'une fois**, à la création ou au renouvellement, qui exigent comme la clé MCP une connexion récente ; seul son SHA-256 est conservé. L'écran n'affiche que le préfixe, le nom, les dates de création, de dernière utilisation (écrite une fois par minute au plus) et d'expiration. Un renouvellement garde l'ancienne valeur le temps du recouvrement choisi, sept jours au plus.

Une clé inconnue, expirée ou révoquée reçoit la réponse d'une requête sans clé (`401`), sans rien dire de la raison, et compte dans [le verrou](#verrouiller-après-des-clés-refusées) comme une clé devinée. Une édition hors de son périmètre est refusée comme une édition inexistante. Une révocation joue dès la requête suivante. Avec OIDC, rien ne change pour les comptes nommés : l'en-tête d'une clé ne donne rien d'un compte.

## Borner le rythme

`/mcp` est la seule surface authentifiée dont l'identifiant est une clé partagée à longue durée de vie, sans session ni second facteur. `McpRateLimiter` compte **toutes** les requêtes sous `/mcp`, authentifiées ou non, par adresse source, dans une fenêtre fixe ouverte à la première requête. Passé le plafond (`PLANNING_MCP_MAX_REQUESTS`, `120` ; `0` désactive), la réponse est `429` avec un `Retry-After`, **y compris avec la bonne clé** : un plafond qui ne compterait que les échecs laisserait une clé volée appeler à la vitesse du réseau. La fenêtre (`PLANNING_MCP_RATE_WINDOW`, `PT1M`) se referme à l'heure, une requête refusée ne la repousse pas. `PLANNING_MCP_TRUSTED_PROXIES` (par défaut `CONNEXION_PROXYS_FIABLES`) liste les proxys inverses dont `X-Forwarded-For` est cru, adresses ou blocs CIDR ; l'en-tête se lit par la droite ([limites de débit](../installer/securite-limites-de-debit.md#débit-du-serveur-mcp)).

Cent vingt requêtes par minute suffisent à un assistant piloté par une personne ; un script qui parcourt le référentiel les dépasse : relevez alors le plafond, et ne le désactivez que si `/mcp` n'est joignable que depuis la machine. Il ne remplace pas la limitation par IP du reverse proxy.

> **Derrière un proxy, renseignez `CONNEXION_PROXYS_FIABLES` en même temps que la clé.** Sans elle, tous les appels qui arrivent par le proxy tombent sur un seul compteur, et un appelant anonyme (le filtre passe avant l'authentification) y tient votre client MCP en `429` à deux requêtes par seconde.

## Verrouiller après des clés refusées

Le plafond ne limite pas le devinage : 120 requêtes par minute font plus de sept mille essais par heure. L'entropie de la clé reste sa protection ; ce second garde fait seulement coûter du temps. Au-delà de `PLANNING_MCP_MAX_FAILURES` (`5`, `0` désactive) clés refusées consécutives, l'adresse reçoit `429` pendant `PLANNING_MCP_LOCKOUT_DURATION` (`PT10M`), y compris avec la bonne clé de la configuration, sans quoi il suffirait d'attendre son tour. Une clé générée depuis l'écran passe le verrou sans effacer la série : 256 bits aléatoires n'ont pas besoin d'être freinés, et l'adresse verrouillée peut être un NAT partagé avec celui qui devine. La durée court depuis le **dernier** échec. Les clés nommées ([plus haut](#une-clé-nommée-limitée-à-un-rôle-et-à-des-éditions)) y comptent aussi, et le verrou est le même pour l'en-tête `X-Api-Key` de `/api`.

- **Configurer un client ne verrouille pas** : une requête sans clé reçoit son `401` sans rien compter, et une requête qui s'authentifie efface la série. Seule une clé présentée et refusée compte.
- **Une tentative se compte avant d'être faite** : une requête qui présente une clé réserve sa place d'échec avant l'authentification et la rend dès que le statut est écrit ; tant que ces places sont prises, la suivante reçoit `429` avec un `Retry-After` d'une seconde.

## Passer un proxy d'accès

`PLANNING_MCP_REQUIRED_HEADERS` exige des paires `Nom=valeur` **en plus** de la clé, par comparaison exacte à temps constant : défense en profondeur qui protège l'origine si elle reste joignable sans passer par le proxy, facultative et vide par défaut. Côté client, préférez l'en-tête dédié à `Authorization: Bearer`, qu'un proxy d'accès consomme souvent. Deux pièges :

- ne listez que des en-têtes que le proxy **retransmet** : un proxy qui les consomme et les retire ferait échouer toutes les requêtes ;
- une entrée sans `=`, ou à valeur vide, n'est **jamais** satisfaite (échec fermé, comme pour la clé) : elle ne permet pas d'exiger la simple présence d'un en-tête.

La page MCP de l'interface détecte le proxy par l'en-tête de réponse `X-Pangolin`, que Pangolin n'ajoute pas lui-même : `PangolinHeaderFilter` renvoie sur la réponse tout `X-Pangolin` reçu sur la requête, il suffit de le déclarer côté proxy.

## Se connecter depuis une offre gratuite

Le connecteur MCP est payant chez la plupart des assistants grand public. Ce qui départage les offres gratuites est **ce que le client sait présenter comme authentification** : un client qui n'envoie ni un en-tête libre ni `Authorization: Bearer` ne peut pas porter la clé, et ne se connecte que par OAuth. Vérifiez ce que votre client présente avant de vous y fier.

Un **client hébergé** (Le Chat, Claude sur le web) ouvre la connexion depuis ses serveurs : l'instance doit être joignable depuis l'Internet public, ce que `PLANNING_MCP_REQUIRED_HEADERS` durcit. Sans adresse stable, il est bloqué par un proxy qui filtre par pays, plage ou SSO : ouvrez `/mcp` par une règle sur le chemin, pas sur l'appelant, et laissez la clé faire la garde. Un **client local** (Claude Desktop avec `mcp-remote`, VS Code) appelle depuis le poste : une instance ouverte sur le seul réseau de l'organisation reste joignable, au prix d'une installation par personne et d'un Node pour le pont.

## Ce qui ne sort jamais

**Nom, prénom et date de naissance d'un animateur ne sortent jamais par MCP.** Sortent l'id, le statut majeur ou mineur et moins de 16 ans, dérivés de la date mais jamais la date, et les attributs de planification non identifiants.

L'id ne dit rien de la personne, structurellement : l'application l'attribue (`A1`, `A2`… dans chaque édition, [ADR 0050](repo:docs/decisions/0050-identifiants-generes-par-edition.md)), jamais un appelant ni un import à partir du nom. Les outils de création (`creer_animateur`, `creer_stand`, `creer_emplacement`, `creer_typologie`, `creer_contrainte_ad_hoc`, `creer_edition`) ne prennent donc aucun id et rendent celui qu'ils ont attribué. Un stand, une typologie ou un emplacement se crée avec un `code` lisible facultatif, et les outils qui les citent acceptent l'id comme le code.

Trois mécanismes tiennent la règle, et `McpConfidentialiteStructurelleTest` fait échouer le build si un outil expose `Animateur` ou un champ personnel :

1. **Des vues, jamais les objets du domaine.** Chaque outil renvoie un `record` dédié sans accesseur vers un champ personnel.
2. **Des messages d'écart anonymisés.** `ViolationFormatter` écrit « Prénom Nom (id) » pour l'interface web ; `AnonymisationViolations` le réécrit en « animateur id » et retire la raison d'une contrainte ad hoc avant toute sortie MCP. Elle part des fiches de l'édition : le libellé exact de chaque animateur connu est remplacé, quelle que soit la forme du nom, puis une reconnaissance par la forme prend ce que le référentiel ne connaît plus. Son pire cas est un libellé abîmé, jamais un nom qui sort.
3. **Les textes libres sortent en « renseigné ou non ».** Motif d'un échange, commentaire d'une déclaration, réponse de l'organisation, raison d'un verrou ou d'une contrainte ad hoc : c'est là qu'un nom ou un rendez-vous médical revient (« je remplace Marie D. »), et aucun filtre ne le distingue d'une phrase anodine. Les vues portent `motifRenseigne`, `commentaireRenseigne`, `raisonRenseignee`. L'écriture reste ouverte : refuser une demande prend toujours le commentaire que l'animateur lira. Le motif de fermeture d'un stand sort tel quel.

`modifier_animateur` **fusionne** au lieu de remplacer, contrairement au `PUT` REST : un assistant qui ne lit pas nom, prénom et date de naissance ne peut pas les renvoyer, et un remplacement complet les effacerait. Les outils qui créent ou modifient un animateur, un stand ou un créneau passent par le même `write*` de `ReferenceDataService` que le REST (relecture de la fiche, champs modifiés pour le journal, avertissements de cohérence), et ces avertissements traversent en **codes** (`INDISPONIBILITE_HORS_EVENEMENT`, `MINEUR_PENDANT_EVENEMENT`…), jamais en phrases : celle d'un mineur date sa majorité. `LayeringStructuralTest` interdit un `create*` ou `update*` nu hors de la façade.
