# Choisir et protéger la connexion à l'administration

> **En bref**
>
> - Vous choisissez par quelle porte entrent vos administrateurs, gardez le compte de secours fermé et réglez le verrou de connexion.
> - Il vous faut l'application derrière https, et `CONNEXION_MAX_ECHECS` et `CONNEXION_DUREE_BLOCAGE` si vous réglez le verrou.
> - Le piège : fermer le secours vous expose à vous enfermer dehors le jour où le fournisseur tombe ; `ADMIN_LOCAL_SECOURS=true` le rouvre, puis retirez la variable et redémarrez.

Avant d'ouvrir l'instance à d'autres personnes que vous, choisissez par quelle porte entrent vos administrateurs, gardez le compte de secours fermé sans vous enfermer dehors, et réglez le verrou de connexion derrière votre reverse proxy ou votre tunnel.

## Les quatre portes de l'administration

De la plus forte à la plus faible :

1. **Un fournisseur d'identité OIDC** ([mise en place](oidc.md), [ADR 0093](repo:docs/decisions/0093-connexion-par-un-fournisseur-oidc-et-secours-ferme.md)) : chaque organisateur se connecte sous son nom, avec le second facteur du fournisseur. Un compte inconnu ou désactivé n'a aucun rôle et `/api/*` répond `403` ; seul un droit `ADMIN` en vigueur donne le rôle `admin`. `/q/openapi` et `/q/swagger-ui` suivent la même règle.
2. **Un compte local** ([comptes locaux](comptes-locaux.md)) : adresse et mot de passe choisi par son propriétaire seul, puis un code reçu par mail. Ouvert **même derrière un fournisseur** : seul le secours est fermé.
3. **Le compte `admin` de la configuration** : un mot de passe partagé, sans second facteur ni nom dans le journal des actions (l'acteur y est `admin`). Sans fournisseur c'est la porte ordinaire ; derrière un fournisseur, c'est le **secours**, fermé par défaut ([plus bas](#le-compte-de-secours--ne-jamais-senfermer-dehors)).
4. **La clé d'API du `/mcp`**, qui n'ouvre que le MCP : renouvelable depuis l'écran MCP (hachée, montrée une fois, recouvrement choisi), ou jeton OAuth du fournisseur pour un compte actif ([ADR 0097](repo:docs/decisions/0097-mcp-par-oauth-et-rotation-de-la-cle.md), [`mcp-connexion.md`](../comprendre/mcp-connexion.md)).

**Exécutez l'application derrière https** : les cookies de session n'ont de sens que chiffrés en transit. Derrière un proxy qui termine le TLS, posez `OIDC_FORCE_HTTPS=true` et, si le proxy ne transmet pas le schéma, `QUARKUS_OIDC_AUTHENTICATION_COOKIE_FORCE_SECURE=true` pour que le cookie ne parte jamais en clair. Les tentatives de mot de passe sur le secours fermé sont journalisées comme des échecs (adresse seulement), sans compter dans le verrou.

**La session du formulaire.** Le compte `admin` et les comptes locaux ouvrent le même cookie, `planning-session` : chiffré, valable 8 h après le dernier geste de la personne, `SameSite=Strict` et `HttpOnly`. Seuls les gestes (un clic, une touche, un toucher, un défilement, une écriture) prolongent la session : l'interrogation automatique d'un écran resté ouvert (calcul en cours, flux, état du menu) et la lecture du temps restant ne la prolongent pas. Huit heures sans geste, l'avertissement s'affiche deux minutes avant la fin puis la session se ferme ; le délai se règle par `SESSION_IDLE_TIMEOUT`. Un écran de régie affiché toute la journée sera donc déconnecté : pour cet usage, utilisez l'[affichage mural](../regles/suivre-le-jour-j.md), qui a son propre lien. « Se déconnecter » ne se contente pas de l'effacer : l'instance retient que cette session est fermée, et une copie du cookie (poste partagé, cookie volé) reçoit `403` jusqu'à son expiration, sans fermer les autres appareils du compte. Ce souvenir est en mémoire de l'instance : un redémarrage l'oublie, et une copie déconnectée avant lui redevient valable si `SESSION_ENCRYPTION_KEY` est conservée. Pour fermer toutes les sessions d'un compte local, changez son mot de passe ou désactivez-le.

### Le compte de secours : ne jamais s'enfermer dehors

Le compte `admin` est un mot de passe partagé sans second facteur : le laisser ouvert derrière un fournisseur annule ce que le fournisseur apporte, le fermer expose au verrouillage de tous les administrateurs le jour où le fournisseur tombe ou où son URL change (le compte est lié au couple émetteur + sujet, [`oidc.md`](oidc.md#changer-lurl-du-fournisseur)).

« Fermé » veut dire `409` sur `/j_security_check` (sous un préfixe aussi) et session préexistante dépouillée de son rôle. `ADMIN_LOCAL_SECOURS=true` le rouvre ; l'ouverture au démarrage et chaque connexion par lui (`Connexion par le compte de secours`) sont dans le journal des connexions admin (Historique, onglet Connexions), et un avertissement est journalisé tant qu'il est ouvert. `ADMIN_PASSWORD` reste contrôlé même fermé (valeur d'exemple refusée au démarrage).

**Avant de brancher le fournisseur** (ou avec le secours ouvert) :

1. Connectez-vous en `admin`, créez votre compte (votre adresse) dans le référentiel des comptes et accordez-lui le droit `ADMIN`. Au démarrage suivant, un avertissement est journalisé si le secours est fermé et qu'aucun administrateur actif n'existe.
2. Connectez-vous **par le fournisseur** avec ce compte : cette première connexion le lie à votre identité chez lui. Constatez que l'administration s'ouvre.
3. Laissez `ADMIN_LOCAL_SECOURS` absent (ou `false`).

**Le jour où le fournisseur ne répond plus, ou où l'accès administrateur est perdu** : posez `ADMIN_LOCAL_SECOURS=true`, redémarrez, connectez-vous en `admin` avec `ADMIN_PASSWORD`, corrigez (réactivez le compte, rendez-lui son droit), puis **retirez la variable et redémarrez**, et relisez le journal des connexions. Si c'est l'URL du fournisseur qui a changé, déliez aussi les comptes ([`oidc.md`](oidc.md#changer-lurl-du-fournisseur)). Sans accès à l'environnement de déploiement, la seule issue est la base (`desactive_le` ou une ligne `habilitation`) : tenez `ADMIN_PASSWORD` et ce paragraphe à portée de l'opérateur.

## Verrouiller le formulaire de connexion de l'admin

Une seule paire d'identifiants (`admin`, sans second facteur) ouvre les données personnelles de ~150 personnes, mineurs compris. Au-delà de `CONNEXION_MAX_ECHECS` échecs consécutifs, l'adresse reçoit `429` + `Retry-After` pendant `CONNEXION_DUREE_BLOCAGE`, **y compris avec le bon mot de passe** (sans quoi il suffirait d'attendre son tour). Une connexion réussie efface le compteur, et la fenêtre court depuis le dernier échec réel.

| Variable | Défaut | Usage |
| --- | --- | --- |
| `CONNEXION_MAX_ECHECS` | `5` | Échecs consécutifs tolérés par adresse |
| `CONNEXION_DUREE_BLOCAGE` | `PT15M` | Durée du verrouillage, comptée depuis le dernier échec |

Succès et échec répondent une redirection vers la **même page** : le verrou lit l'échec dans l'`AuthenticationFailureEvent` de Quarkus (qui porte le contexte HTTP, donc l'adresse) et le succès sur la requête elle-même, l'événement correspondant n'ayant aucun contexte.

**L'adresse retenue est l'entrée la plus à droite de `X-Forwarded-For` qui n'est pas un proxy déclaré**, et l'en-tête n'est lu que si la connexion vient d'un proxy déclaré dans `CONNEXION_PROXYS_FIABLES`. Sans cette liste (le défaut), il est ignoré et l'adresse de connexion compte : sûr, et correct sans proxy. **Renseignez-la** avec les adresses de vos proxys inverses telles que l'application les voit : sinon tous les visiteurs derrière le proxy partagent un compteur, et le premier attaquant verrouille la connexion de tout le monde. Elle accepte des **adresses littérales et des blocs CIDR** séparés par des virgules (`172.18.0.0/16`, ou `127.0.0.1,10.0.0.0/8`) ; une entrée mal formée empêche le démarrage plutôt que d'être ignorée. Déclarer un bloc, c'est faire confiance à toutes les machines qu'il contient : bon pour un réseau privé de vos services, mauvais pour une plage publique.

> **Derrière un tunnel (Pangolin, Cloudflare Tunnel, `newt`…)**, l'adresse à déclarer est celle du client de tunnel **tel que votre application le voit**, un conteneur sur un réseau bridge. Cette adresse bouge au redémarrage ; le sous-réseau est fixé à la création du réseau, d'où le bloc :
>
> ```bash
> docker network inspect <réseau> -f '{{(index .IPAM.Config 0).Subnet}}'
> # → 172.18.0.0/16, la valeur à passer en CONNEXION_PROXYS_FIABLES
> ```
>
> Vérifiez d'abord que l'en-tête arrive : si votre client de tunnel relaie en TCP sans que rien n'ait posé `X-Forwarded-For` en amont, ce réglage n'apporte rien et il faut d'abord le faire ajouter côté proxy.
>
> **Ce bloc fait confiance à tous les conteneurs du réseau, pas au seul tunnel.** Si d'autres applications y sont branchées, l'une d'elles, compromise, joint l'application sans passer par le proxy et écrit l'adresse qu'elle veut dans `X-Forwarded-For` : elle échappe au verrou, ou verrouille quelqu'un d'autre. Donnez au client de tunnel et à l'application un réseau à eux deux, retirez l'application du réseau partagé, et déclarez le sous-réseau du nouveau.

Ce verrou ne remplace pas la limitation de débit par IP du proxy, qui vaut pour tout le reste.

### La trace qu'il laisse

Chaque issue du formulaire est consignée dans le **journal des connexions** de l'instance (table `journal_connexion`, onglet « Connexions » de *Historique*, quelle que soit l'édition ; [ADR 0076](repo:docs/decisions/0076-journal-des-connexions-admin-par-instance.md)) : la connexion réussie, **chaque échec** et **le verrouillage**, une fois, sur l'échec qui atteint `CONNEXION_MAX_ECHECS`. Chaque ligne porte l'horodatage et l'adresse que le verrou compte, et **ni le mot de passe ni l'identifiant saisis** (un identifiant faux est souvent un mot de passe tapé dans le mauvais champ). Un refus en `429` pendant le verrou n'écrit rien, sinon quiconque martèle le formulaire remplirait la table. Les lignes suivent `JOURNAL_RETENTION` et ne voyagent pas dans l'export SQL.

Le verrou étant par adresse, une attaque depuis beaucoup d'adresses n'est jamais bloquée longtemps et chaque échec serait une ligne de plus : la trace est bornée, pour l'instance entière.

| Plafond | Valeur | Au-delà |
| --- | --- | --- |
| Tentatives échouées journalisées | 1 000 par heure | comptées, non écrites (l'échec et son éventuel verrouillage ensemble) |
| Écritures en attente d'un travailleur | 64 | comptées, non écrites (connexions réussies comprises) |

Une connexion réussie n'est jamais retenue par le premier plafond. Une fenêtre saturée le dit en **un seul** avertissement, puis leur nombre à l'ouverture de la suivante. Seule la trace est bornée : le verrou compte toujours chaque échec. Une adresse seule reste loin du plafond (une vingtaine d'échecs par heure par défaut) : l'atteindre signale une attaque distribuée.

## Derrière un proxy d'accès

Un proxy d'accès (service qui authentifie ses visiteurs, ou tunnel partagé) reste une bonne première barrière, mais depuis la 4.0 il **ne connecte plus personne** : le mode en-tête de proxy est retiré ([ADR 0102](repo:docs/decisions/0102-retrait-du-mode-en-tete-de-proxy.md)) et aucun en-tête d'identité (`Remote-Email`, `Remote-User`, `X-Forwarded-User`…) n'est lu. Ce qui protège l'instance derrière lui :

| Protection | Ce qu'elle fait |
| --- | --- |
| La connexion de l'application | Toute route de `/api` hors des exceptions publiques exige une session ouverte par l'une des [quatre portes](#les-quatre-portes-de-ladministration) |
| L'espace animateur | Son jeton d'URL **et** la session que seul ouvre le code à six chiffres envoyé par mail |
| Le `/mcp` | La clé ou un jeton OAuth ; `PLANNING_MCP_REQUIRED_HEADERS` peut exiger en plus un en-tête que seul le proxy pose ([la connexion MCP](../comprendre/mcp-connexion.md#passer-un-proxy-daccès)) |
| Les verrous par adresse | Ils ne croient `X-Forwarded-For` que des proxys déclarés (`CONNEXION_PROXYS_FIABLES`) |
| L'origine fermée | Le port de l'application n'est joignable que depuis le proxy (réseau privé, pare-feu) : sans cela on contourne le proxy |

Côté proxy, n'exceptez de son authentification que les préfixes à jeton dédié, `/api/abonnements/*` et `/api/mural/*` ([les jetons publics](securite-jetons-publics.md)). Un second facteur imposé par le proxy peut justifier `AUTH_LOCAL_SECONDE_ETAPE=false` ([comptes locaux](comptes-locaux.md)) ; il ne remplace pas la connexion.
