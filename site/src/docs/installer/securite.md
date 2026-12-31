# Exposer l'instance sur Internet sans mauvaise surprise

> **En bref**
>
> - Vous parcourez la liste courte, démarrez la pile de production et réglez votre reverse proxy avant d'ouvrir l'instance au public.
> - Il vous faut `ADMIN_PASSWORD`, `DB_PASSWORD` et `SESSION_ENCRYPTION_KEY` propres à ce déploiement, et `PUBLIC_URL` en `https://`.
> - À retenir : l'application refuse de démarrer en production si les mots de passe sont restés sur l'exemple ; ce qu'elle ne peut pas faire seule reste à la charge du reverse proxy.

Avant d'ouvrir l'instance au public, parcourez la liste courte, démarrez la pile de production et réglez votre reverse proxy : ces trois gestes couvrent ce que l'application ne peut pas faire à votre place. Pour un aperçu de ce qu'on attend d'un hébergeur, voir [héberger Planning Équipes soi-même](/heberger/).

## Avant d'ouvrir : la liste courte

- [ ] `ADMIN_PASSWORD` long, généré, propre à ce déploiement : l'application **refuse de démarrer** en production s'il est resté sur l'exemple, `DB_PASSWORD` compris ;
- [ ] `DB_PASSWORD` et `DB_OWNER_PASSWORD` changés, et différents l'un de l'autre ;
- [ ] `SESSION_ENCRYPTION_KEY` définie (≥ 16 caractères) et gardée ;
- [ ] `PUBLIC_URL` en `https://` ;
- [ ] `PLANNING_MCP_API_KEY` vide tant que le serveur MCP ne sert à personne (vide, `/mcp` répond `401` à tout ; renseignée, elle appelle `CONNEXION_PROXYS_FIABLES` avec elle : [débit du serveur MCP](securite-limites-de-debit.md#débit-du-serveur-mcp)) ;
- [ ] `CONNEXION_PROXYS_FIABLES` renseignée avant de créer un lien d'affichage mural, derrière un proxy ([le verrou de connexion](securite-acces-administration.md#verrouiller-le-formulaire-de-connexion-de-ladmin)) ;
- [ ] derrière un fournisseur OIDC : un compte administrateur nominatif créé et essayé **avant** de laisser le secours fermé, `ADMIN_LOCAL_SECOURS` absent ou `false` en exploitation courante, `OIDC_CLIENT_SECRET` d'au moins 32 caractères ;
- [ ] aucune variable `REMOTE_USER_*` : le mode en-tête de proxy est retiré en 4.0, et depuis la 5.0 le démarrage les ignore sans plus les signaler ;
- [ ] `LEGAL_MENTIONS` renseignée : `/mentions-legales` est public, et une page vide vaut absence de mentions. Cinq clés (éditeur, hébergeur, contact, base légale, conservation) **font échouer le démarrage d'une instance publique** (`PUBLIC_INSTANCE=true`) et l'avertissent sinon ([mentions légales](mentions-legales.md)) ;
- [ ] jeu de données de production chargé, jamais les fixtures de test.

## Démarrer la pile de production

`docker-compose.yml` est une pile de **développement** : elle publie PostgreSQL sur l'hôte, ajoute pgAdmin en `admin/admin`, un puits SMTP qui n'envoie rien et des mots de passe `festival`/`admin`. « On changera les mots de passe » n'enlève ni pgAdmin ni le port 5432. `docker-compose.prod.yml` est la pile correspondante :

```bash
docker compose -f docker-compose.prod.yml --env-file .env.prod up -d
```

- **une version nommée** : `APP_VERSION` est obligatoire (un `vX.Y.Z`, jamais `:main` ni `:latest`, voir [`versioning.md`](versioning.md)) ;
- **un seul port publié**, sur la boucle locale (`127.0.0.1:8080`) : le reverse proxy est le seul chemin d'entrée ; PostgreSQL n'est pas publié du tout ; ni pgAdmin ni Mailpit ;
- **aucune valeur par défaut sur les secrets** : `DB_PASSWORD`, `DB_OWNER_PASSWORD`, `ADMIN_PASSWORD`, `SESSION_ENCRYPTION_KEY`, `PUBLIC_URL`, `MAIL_HOST` et `MAIL_FROM` font échouer le démarrage s'ils manquent ;
- **un répertoire de sauvegarde** de l'hôte (`./backup`) monté sur `BACKUP_DIR`, où la tâche de nuit écrit ses `pg_dump`, seul endroit où l'application écrit sur le disque. Ces fichiers sont le jeu de données complet en clair, mineurs compris : accès restreint sur l'hôte, recopie hors machine chiffrée, jamais dans un ticket ni sur une instance de démonstration, et jamais servis par le reverse proxy (l'application ne les expose par aucun endpoint) ;
- **deux sondes publiques**, `/q/health/live` et `/q/health/ready`, sans session (une sonde ne sait pas s'authentifier) : elles ne rendent que `UP`/`DOWN`, le nom de leurs contrôles et deux compteurs de migrations. Le contrôle de source de données de Quarkus est coupé : en échec, il recopiait le message du pilote, donc l'hôte et le port de la base ([`exploitation.md`](exploitation.md)) ;
- **le port 9000 n'est pas publié** : l'interface de management sert les métriques Prometheus (`/q/metrics`) **sans authentification**, sa seule protection est de n'être joignable que du réseau interne. L'image ne le déclare pas en `EXPOSE`, pour qu'un `docker run -P` ne le publie pas. Le port applicatif ne sert pas les métriques (`404`) et aucune étiquette ne porte jeton, adresse ni identifiant ([`observabilite.md`](observabilite.md)).

## La base refuse aussi de mélanger les éditions

Chaque requête de l'application porte déjà l'édition qu'elle lit ou écrit. Depuis la 7.0, PostgreSQL le vérifie lui aussi : l'application se connecte avec un compte **limité** (`DB_USER`, `planning_app`), et sur chaque table par édition une politique de ligne ne lui montre que l'édition de la requête en cours. Sans édition désignée, une requête ne voit aucune ligne ; une écriture dans une autre édition est refusée par la base.

| Compte | Variables | Sert à | Soumis aux politiques |
| --- | --- | --- | --- |
| Application | `DB_USER`, `DB_PASSWORD` | toutes les requêtes | oui |
| Propriétaire du schéma | `DB_OWNER_USER`, `DB_OWNER_PASSWORD` | migrations, sauvegarde nocturne (`pg_dump`) | non |

- **Ce que cela protège** : l'oubli d'un `WHERE edition_id = …` dans une requête à venir ne fait plus fuiter une autre édition, il ne rend rien. C'est une seconde barrière contre une erreur de code, pas une protection contre une prise de contrôle de l'application.
- **Ce que cela ne protège pas** : le mot de passe du propriétaire reste dans l'environnement du conteneur de l'application, pour les migrations et la sauvegarde. Qui prendrait la main sur le processus de l'application pourrait le lire.
- **Le démarrage est refusé** si le compte de l'application est un super-utilisateur, a l'attribut `BYPASSRLS`, possède une table, n'est pas membre du rôle `planning_application`, ou si une table par édition n'a pas sa politique. Le message dit quoi faire.
- **Les trois lectures par jeton** (espace animateur, abonnement ICS, affichage mural) passent par trois fonctions de la base qui ne rendent que l'édition et l'identifiant : un lien public arrive sans édition à croire, c'est lui qui la désigne.
- **Une sauvegarde reste complète** : `pg_dump` tourne sous le propriétaire et emporte toutes les éditions. Pour la restaurer dans une base neuve, créez d'abord les deux rôles (le conteneur `db-roles` du compose le fait) : les droits de la sauvegarde les nomment.

Le compose de production crée le compte limité lui-même, à chaque démarrage, par un conteneur qui s'arrête aussitôt. Sans compose, une ligne SQL suffit : voir [Passer de la 6.x à la 7.0](passer-a-la-7-0.md).

## Ce qui reste à la charge du reverse proxy

L'application ne peut pas s'en occuper, et ces points sont des **prérequis** de ce qui précède :

| À faire | Pourquoi |
| --- | --- |
| Terminer le TLS et rediriger tout le http vers https | HSTS et le flag `Secure` du cookie de l'espace ne s'activent que sur une visite HTTPS |
| Transmettre `Host` du visiteur et `X-Forwarded-Proto` | L'application compare l'origine d'une requête à ce schéma et à cet hôte : sans eux, l'administration voit chacune de ses écritures refusée en 403 ([une seule origine](securite-navigateur.md#une-seule-origine)) |
| **Renseigner `CONNEXION_PROXYS_FIABLES`** avec vos proxys (adresses ou blocs CIDR) | Sans elle, les plafonds par adresse ignorent `X-Forwarded-For` et comptent tous les visiteurs sur un seul compteur : sûr, mais le premier attaquant verrouille tout le monde. **Obligatoire dès que `/mcp` sert** (ce plafond compte chaque requête) **et dès qu'un lien d'affichage mural existe** : quelques requêtes au hasard verrouilleraient l'adresse du proxy, et un écran branché ou relancé n'afficherait rien jusqu'à la fin du verrou. `QUARKUS_HTTP_PROXY_TRUSTED_PROXIES` ne la remplace pas : il décide si l'en-tête est lu, jamais quel élément est retenu |
| **Rendre l'origine injoignable autrement que par le proxy** (pare-feu, réseau) | Sinon `X-Forwarded-Proto` reste forgeable, et un attaquant qui joint l'origine est compté sur sa vraie adresse mais sans le bénéfice de la liste ci-dessus |
| Limiter le débit par adresse IP sur tout le site | Les plafonds de l'application sont ciblés (connexion admin, codes de l'espace, MCP, affichage mural) ; exports et API n'en ont pas. Le calcul a un [quota d'instance](securite-limites-de-debit.md#quota-de-calcul) facultatif, qu'une limite par adresse ne remplace pas |
| **Laisser passer `X-Api-Key` sur `/api`, ou le retirer** | Les [clés d'API nommées](../comprendre/mcp-connexion.md#une-clé-nommée-limitée-à-un-rôle-et-à-des-éditions) ouvrent `/api` sans session ni second facteur, comme `/mcp` : une règle de proxy qui exige une session humaine devant `/api` arrête aussi un script. Ouvrez par une règle sur l'en-tête ou le chemin des appels qui portent `X-Api-Key` et laissez la clé faire la garde — et si vous posez `PLANNING_MCP_REQUIRED_HEADERS`, l'exigence s'applique aussi à une clé nommée sur `/api` : sans ces en-têtes, la clé est refusée comme une clé inconnue, et l'origine reste fermée à qui la joindrait sans passer par le proxy ; si aucun script n'en a besoin, ne créez pas de clé et supprimez l'en-tête au proxy. Plus il y a de clés, plus la surface exposée derrière le proxy est large : une par usage, éditions nommées, expiration posée |
| Journaliser sans les URL de l'espace animateur, **de l'abonnement ICS ni de l'affichage mural**, ou purger ces journaux | Les trois jetons voyagent **dans le chemin** ; l'abonnement revient à chaque synchronisation d'un agenda, l'affichage mural chaque minute |
| Ne jamais router ni publier le port 9000 | Sans authentification : protégé par le réseau, pas par un mot de passe. Un scraper hors de la pile passe par un tunnel ou un réseau privé |
| Réserver `/q/health/*` à la source de la supervision, si connue | Rien de sensible n'y est lu, mais une sonde n'a pas à être joignable du monde entier ; le `healthcheck` du compose passe par la boucle locale |
| Ne pas réintroduire le site dans un index (page d'accueil du proxy, sitemap, annuaire interne) | L'application dit [trois fois](securite-navigateur.md#ne-pas-être-référencé-dit-trois-fois) qu'elle ne veut pas être référencée ; un lien depuis une page publique se remarque |

## Plafonds du serveur HTTP

| Variable | Défaut | Ce qu'elle borne |
| --- | --- | --- |
| `MAX_BODY_SIZE` | `10M` | Taille maximale d'un corps de requête. Le plus gros corps attendu est un scénario YAML : un déploiement gagne à la descendre franchement |
| `MAX_CONNECTIONS` | `500` | Connexions simultanées ; ce plafond empêche d'épuiser le serveur en ouvrant des connexions muettes |
| `HTTP_IDLE_TIMEOUT` | `PT16M` | Délai au bout duquel une connexion muette est fermée et libère sa place |

Le délai de Quarkus (30 min) est ramené à 16 min, juste au-dessus du plus long appel synchrone : un calcul lancé par `POST /api/solve`, qui n'écrit rien avant sa fin (900 s par défaut). Qui autorise des calculs synchrones plus longs relève `HTTP_IDLE_TIMEOUT` d'autant ; le reverse proxy reste le bon endroit pour couper plus tôt les clients inactifs.

Deux imports ont des bornes écrites dans le code :

- **CSV des animateurs** : 1 000 000 de caractères et 5 000 lignes de données, lu en mémoire d'un seul tenant et jamais écrit sur disque ([`rgpd.md`](rgpd.md)) ;
- **scénario YAML** : il borne ce que le fichier représente, pas seulement ce qu'il pèse. Un alias (`*nom`) répète une liste sans la recopier : quelques centaines d'octets d'alias imbriqués peuvent représenter des milliards d'éléments. Un fichier qui dépasse 2 000 000 d'éléments une fois ses alias résolus, ou dont un alias se contient lui-même, est refusé avant d'être lu plus loin (le plus gros scénario livré en compte environ 85 000).

Ces plafonds ne remplacent pas ceux du reverse proxy, première ligne (débit par IP, connexions par client, délais d'attente). L'application **compresse** ses réponses JSON et les fichiers de l'interface (gzip) pour tout client qui l'annonce, jamais le flux de progression du calcul, qui doit partir événement par événement.

## L'heure du serveur, pour le second facteur

Le code d'une application d'authentification se calcule à partir de l'heure : **le serveur doit avoir une horloge juste**, synchronisée par NTP (`timedatectl status` doit afficher `System clock synchronized: yes`, avec `systemd-timesyncd` ou `chrony` actif sur l'hôte ; un conteneur lit l'horloge de son hôte). L'application accepte un décalage d'un pas de 30 secondes dans un sens ou dans l'autre ; au-delà, tous les codes sont refusés, et la panne ressemble à un mauvais code. Un compte qui ne passe plus : vérifiez d'abord l'heure du serveur, puis celle du téléphone. Le secret est chiffré avec `INSTANCE_SECRET_KEY` (la clé des secrets de webhooks) : sans elle, personne ne peut activer le second facteur, et la changer rend illisibles les secrets déjà enregistrés. Les comptes concernés se font alors réinitialiser le second facteur par un autre administrateur ([les comptes locaux](comptes-locaux.md#le-second-facteur-par-application)). Au démarrage, **l'application refuse de démarrer** dès qu'un second facteur existe et que `INSTANCE_SECRET_KEY` est absente ou n'ouvre pas son secret : remettez la clé d'origine ou, si elle est perdue, supprimez les lignes des tables `compte_totp` et `compte_totp_secours` (chaque compte devra réactiver son second facteur).

## Charger des règles sur mesure

`RULE_BATCHES_DIR` (expérimental) charge les jars d'un dossier dans la JVM de l'application et du worker : leur code s'exécute avec **tous les droits du processus**, base de données, `INSTANCE_SECRET_KEY` et réseau compris, sans aucun bac à sable. Ne posez dans ce dossier que des jars que vous avez construits ou relus, et montez-le en lecture seule pour le compte qui fait tourner l'application : qui peut y écrire peut exécuter du code chez vous.

## Aller plus loin

| Pour… | Lisez |
| --- | --- |
| Régler `CSP` et `HSTS`, comprendre un blocage du navigateur | [Régler les en-têtes de sécurité du navigateur et la CSP](securite-navigateur.md) |
| Limiter les abus (codes, déclarations, MCP, quota de calcul) | [Limiter les abus : débit, verrous et quota de calcul](securite-limites-de-debit.md) |
| Choisir la porte de l'administration, garder le secours fermé | [Choisir et protéger la connexion à l'administration](securite-acces-administration.md) |
| Brancher votre annuaire d'entreprise | [Brancher votre annuaire d'entreprise (OIDC)](oidc.md) |
| Savoir ce que chaque rôle ouvre | [Savoir ce que chaque rôle peut appeler](securite-roles-et-droits.md) |
| Publier un agenda ou un écran mural sans session | [Ouvrir un agenda ou un écran sans ouvrir l'administration](securite-jetons-publics.md) |
| Maîtriser webhooks, météo et calcul déporté | [Maîtriser ce qui sort de l'instance](securite-appels-sortants.md) |
| Savoir ce que la chaîne de publication vérifie | [Les contrôles de sécurité qui tournent à chaque version](securite-analyses-automatiques.md) |
| Authentification et jetons côté API et MCP | [`api-conventions.md`](../comprendre/api-conventions.md), [`mcp-connexion.md`](../comprendre/mcp-connexion.md) |
