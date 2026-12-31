# Retrouver une variable d'environnement

> **En bref**
>
> - Vous retrouvez le nom, le défaut et l'effet de chaque variable que lit l'application, par famille.
> - Il vous faut votre `.env.prod` ; le fichier `.env.prod.example` en donne la version à copier, commentée.
> - À retenir : l'application se règle par l'environnement, jamais par un écran, sauf ce qui change d'une édition à l'autre ; une valeur vide n'est pas une valeur absente.

Vous cherchez le nom, le défaut et l'effet d'un réglage de l'instance : chaque variable que lit l'application, le compose de production ou le script d'entrée de l'image est listée ici, par famille. L'application se règle **par l'environnement**, jamais par un écran, à une exception près : ce qui change d'une édition à l'autre (durées, rappels, poids des règles) se règle dans *Paramètres*, et les variables ci-dessous ne donnent que le défaut ou le plafond de l'instance. Le fichier [`.env.prod.example`](repo:.env.prod.example) en donne la version à copier, commentée, pour le compose de production.

Trois conventions :

- une durée est écrite au format ISO-8601 (`PT15M` : quinze minutes, `P90D` : quatre-vingt-dix jours) ;
- une valeur vide n'est pas une valeur absente : `BACKUP_DIR=` désactive la sauvegarde, comme l'indique la colonne *Défaut* ;
- tout réglage Quarkus qui n'a pas de variable propre se pose aussi par l'environnement, en majuscules et soulignés (`quarkus.http.port` devient `QUARKUS_HTTP_PORT`). Le compose de production en utilise deux (`QUARKUS_HTTP_AUTH_SESSION_ENCRYPTION_KEY`, `QUARKUS_HTTP_PROXY_TRUSTED_PROXIES`), et [le guide de l'accès à l'administration](securite-acces-administration.md) en cite un troisième pour le cookie de session OIDC.

| Famille | Pour la mettre en œuvre |
| --- | --- |
| Obligatoires, mentions légales | [Installer l'application sur votre serveur](installation.md), [Renseigner les mentions légales](mentions-legales.md) |
| Réseau, limites, en-têtes | [le durcissement](securite.md) |
| Connexion et comptes | [la connexion par un fournisseur d'identité](oidc.md), [les comptes locaux](comptes-locaux.md) |
| Calcul du planning, machine de calcul | [Régler le calcul du planning](calcul-du-planning.md), [Résoudre sur une autre machine](calcul-sur-une-autre-machine.md) |
| Courriels, envois de nuit | [Faire arriver vos e-mails](courriels.md), [Régler les envois automatiques](envois-automatiques.md) |
| Sauvegarde, conservation | [Sauvegarder et restaurer](sauvegarde-et-restauration.md), [Purger et conserver les données](conservation-des-donnees.md) |
| Webhooks, météo | [Autoriser les webhooks et l'alerte météo](appels-sortants.md) |
| Suivi d'erreurs, audience | [Brancher le suivi d'erreurs et les métriques](observabilite.md) |
| Serveur MCP | [le serveur MCP](../comprendre/mcp-connexion.md) |

## Obligatoires en production

Le `docker-compose.prod.yml` refuse de démarrer sans elles (`?` dans le compose), et l'application refuse de démarrer sur les deux mots de passe d'exemple.

L'application, elle, refuse aussi de démarrer en production, quel que soit le
compose, dans les cas suivants, chacun détaillé à sa ligne plus bas :

- une des cinq clés exigées de `LEGAL_MENTIONS` est vide (`editeur`,
  `hebergeur`, `contact`, `base-legale`, `conservation`) sur une instance
  publique (`PUBLIC_INSTANCE=true`), sauf `LEGAL_DEMO_INSTANCE=true` ; sur une
  autre, c'est un avertissement ;
- `ADMIN_PASSWORD` ou `DB_PASSWORD` vaut la valeur d'exemple ou est vide ;
- le compte de la base de l'application (`DB_USER`) est un super-utilisateur, a l'attribut `BYPASSRLS`, possède une table, n'est pas membre du rôle `planning_application`, ou une table par édition n'a pas sa politique de ligne ([la seconde barrière](securite.md#la-base-refuse-aussi-de-mélanger-les-éditions)) ;
- `QUARKUS_DATASOURCE_JDBC_MAX_SIZE` (taille du pool de connexions, 20 par défaut) vaut moins de 2 : lire la liste des éditions, à froid et connexion en main, en emprunte une seconde : un pool d'une seule ne peut pas démarrer, et avec 2 des requêtes simultanées peuvent s'attendre l'une l'autre (laissez le défaut) ;
- aucune porte n'ouvre l'administration (`OIDC_ENABLED=false` et
  `ADMIN_LOCAL_SECOURS=false`), ou `OIDC_CLIENT_SECRET` fait moins de 32
  caractères quand OIDC est actif ;
- un webhook ou un second facteur par application existe et `INSTANCE_SECRET_KEY` est absente ou n'ouvre pas son secret ;
- `BACKUP_ENCRYPTION_KEY` est posée mais n'est pas du base64 de 32 octets, `BACKUP_RETENTION` sort de 1 à 30, `SOLVER_SECONDS_LIMIT_MAX` est sous
  `SOLVER_SECONDS_LIMIT` (900 par défaut) ;
- une entrée de `CONNEXION_PROXYS_FIABLES` ou de `WEBHOOKS_RESEAUX_AUTORISES`
  est mal formée ;
- la machine de calcul distante est mal décrite (voir *Calcul du planning*).

| Variable | Défaut | Rôle |
| --- | --- | --- |
| `APP_VERSION` | *(aucun : obligatoire)* | Version de l'image à déployer, une version nommée (`1.2.0`), jamais `main` ni `latest`. Lue par le compose seul, pas par l'application |
| `DB_PASSWORD` | *(aucun : obligatoire)* | Mot de passe du compte limité de l'application (`DB_USER`). Le mot de passe d'exemple refuse le démarrage. Défaut hors compose : `festival` (en dev : celui du `docker-compose.yml`) |
| `DB_OWNER_PASSWORD` | *(aucun : obligatoire)* | Mot de passe du propriétaire du schéma (`DB_OWNER_USER`), qui migre la base et lance la sauvegarde. Dans le compose, c'est aussi le `POSTGRES_PASSWORD` du conteneur de base |
| `ADMIN_PASSWORD` | *(aucun : obligatoire)* | Mot de passe du compte `admin`. Défaut hors compose : `admin`, qui refuse le démarrage en production, comme une valeur vide |
| `SESSION_ENCRYPTION_KEY` | *(aucun : obligatoire)* | Clé d'au moins 16 caractères qui chiffre le cookie de session. Le compose la transmet à l'application sous le nom `QUARKUS_HTTP_AUTH_SESSION_ENCRYPTION_KEY` ; sans clé fixe, les sessions tombent à chaque redémarrage |
| `SESSION_IDLE_TIMEOUT` | `8H` | Délai sans geste de la personne au-delà duquel la session du formulaire se ferme (`8H`, `90M`…). L'interrogation automatique d'un écran ouvert ne la prolonge pas |
| `PUBLIC_URL` | `http://localhost:8080` | URL publique de l'instance, imprimée comme lien « espace animateur » sur les PDF et dans les mails. Obligatoire dans le compose de production |
| `MAIL_HOST` | `localhost` | Serveur SMTP. Obligatoire dans le compose de production |
| `MAIL_FROM` | `planning-equipes@localhost` | Adresse expéditrice. Obligatoire dans le compose de production |

## Base de données

| Variable | Défaut | Rôle |
| --- | --- | --- |
| `DB_URL` | `jdbc:postgresql://localhost:5432/festival` | URL JDBC de PostgreSQL. Le compose de production la fixe sur le conteneur `postgres` |
| `DB_USER` | `planning_app` | Compte limité de l'application : toutes ses requêtes passent par lui, soumises aux politiques de ligne par édition. Il se crée à la main sur une base existante, le compose le crée seul ([Passer de la 6.x à la 7.0](passer-a-la-7-0.md)) |
| `DB_OWNER_USER` | *(aucun : obligatoire)* | Propriétaire du schéma (`festival` dans le compose) : il applique les migrations et lance `pg_dump`. L'application ne s'en sert jamais pour ses requêtes |
| `FLYWAY_REPAIR_AT_START` | `false` | `true` : réparer l'historique des migrations au démarrage (supprime la ligne d'une migration restée à moitié). Pour un seul démarrage, en connaissance de cause |
| `ALLOW_SCHEMA_AHEAD` | `false` | `true` : démarrer sur une base plus récente que l'image (retour arrière), avec un avertissement. Pour un seul démarrage |

## Réseau et reverse proxy

| Variable | Défaut | Rôle |
| --- | --- | --- |
| `HTTP_PORT` | `8080` | Port HTTP de l'application |
| `PROXY_ADDRESS_FORWARDING` | `true` | Suivre les en-têtes `X-Forwarded-*` d'un reverse proxy qui termine le TLS (redirection de connexion en `https`, cookie `Secure`) |
| `TRUSTED_PROXIES` | *(vide)* | Lue par le compose de production et transmise sous le nom `QUARKUS_HTTP_PROXY_TRUSTED_PROXIES` : les adresses dont les en-têtes `X-Forwarded-*` sont acceptés. Vide : ceux de tout appelant ; à poser dès que l'application est joignable sans passer par le proxy |
| `CONNEXION_PROXYS_FIABLES` | *(vide)* | Proxys inverses dont l'en-tête `X-Forwarded-For` est cru, pour compter par adresse les échecs de connexion administrateur, les lectures refusées de l'affichage mural et, par défaut, les appels MCP. Vide : l'adresse de la connexion est comptée, donc tous les visiteurs derrière un proxy partagent un compteur. Une entrée mal formée empêche le démarrage |
| `CSP` | (politique par défaut) | Politique de sécurité du contenu envoyée à chaque réponse ; vide : en-tête désactivé |
| `HSTS` | `max-age=31536000; includeSubDomains` | En-tête HSTS, envoyé sur une visite HTTPS ; vide : désactivé |
| `MAX_BODY_SIZE` | `10M` | Taille maximale d'un corps de requête |
| `MAX_CONNECTIONS` | `500` | Connexions HTTP simultanées acceptées |
| `HTTP_IDLE_TIMEOUT` | `PT16M` | Délai avant fermeture d'une connexion inactive, à tenir au-dessus du plus long calcul synchrone |
| `TZ` | `Europe/Paris` (compose de production) | Fuseau des conteneurs, lu par le compose |
| `LOG_MAX_SIZE` | `20m` (compose de production) | Taille maximale d'un fichier de journal de conteneur, lue par le compose |
| `LOG_MAX_FILE` | `5` (compose de production) | Nombre de fichiers de journal conservés par conteneur, lu par le compose |

## Connexion et comptes

| Variable | Défaut | Rôle |
| --- | --- | --- |
| `OIDC_ENABLED` | `false` | Activer la connexion par un fournisseur d'identité OpenID Connect |
| `OIDC_AUTH_SERVER_URL` | *(vide)* | URL de l'émetteur du fournisseur, la même vue du navigateur et de l'application |
| `OIDC_CLIENT_ID` | `planning-app` | Identifiant du client déclaré chez le fournisseur |
| `OIDC_CLIENT_SECRET` | *(vide)* | Secret du client, d'au moins 32 caractères : plus court, démarrage refusé en production quand OIDC est actif |
| `OIDC_REQUIRE_EMAIL_VERIFIED` | `true` | Exiger que le fournisseur affirme l'adresse vérifiée ; `false` pour un annuaire qui n'envoie pas cette information |
| `OIDC_SCOPES` | `profile,email` | Périmètres demandés au fournisseur |
| `OIDC_SESSION_AGE_EXTENSION` | `30M` | Prolongation de la session après expiration du jeton d'identité |
| `OIDC_POST_LOGOUT_PATH` | `/login` | Chemin où l'on revient après la déconnexion |
| `OIDC_PRINCIPAL_CLAIM` | `email` | Revendication qui porte l'identité de la personne |
| `OIDC_CONNECTION_DELAY` | `30S` | Durée pendant laquelle la découverte du fournisseur est retentée au démarrage |
| `OIDC_MCP_AUDIENCE` | `planning-mcp` | Audience exigée des jetons présentés par un assistant IA connecté en OAuth : un jeton émis pour un autre client du fournisseur est refusé. Déclarez cette audience chez le fournisseur |
| `AUTH_RECENT_WINDOW` | `PT10M` | Ancienneté maximale de la connexion d'un administrateur pour générer ou afficher la clé de l'assistant IA, ou pour activer, désactiver ou réinitialiser un second facteur par application |
| `OIDC_FORCE_HTTPS` | `false` | `true` derrière un proxy qui termine le TLS : redirections en `https` |
| `ADMIN_LOCAL_SECOURS` | *(vide)* | Compte `admin` de la configuration. Vide : ouvert sans OIDC, fermé derrière un fournisseur OIDC ; `true` le garde ouvert comme compte de secours. `false` sans OIDC refuse le démarrage (aucune porte n'ouvrirait l'administration) |
| `AUTH_LOCAL_SECONDE_ETAPE` | `true` | Les comptes locaux reçoivent un code à six chiffres par mail après leur mot de passe ; `false` coupe cette seconde étape (un compte qui a choisi une application d'authentification la garde) |
| `CONNEXION_MAX_ECHECS` | `5` | Échecs de connexion tolérés avant verrouillage |
| `CONNEXION_DUREE_BLOCAGE` | `PT15M` | Durée du verrouillage, depuis le dernier échec |
| `ESPACE_CODE_MAX_DEMANDES` | `3` | Codes d'accès non utilisés tolérés par animateur avant refus |
| `ESPACE_CODE_FENETRE` | `PT10M` | Fenêtre sur laquelle ce plafond se compte |
| `ESPACE_DECLARATION_MAX_ENVOIS` | `20` | Déclarations de disponibilités qu'un animateur peut envoyer depuis son espace sur la fenêtre |
| `ESPACE_DECLARATION_FENETRE` | `PT10M` | Fenêtre de ce plafond |
| `ESPACE_COLLEGUES_MAX` | `40` | Collègues différents dont un animateur peut consulter les postes (choix d'un échange) sur la fenêtre |
| `ESPACE_COLLEGUES_FENETRE` | `PT1H` | Fenêtre de ce plafond |
| `AFFICHAGE_MURAL_MAX_REFUS` | `30` | Lectures refusées (lien inconnu ou révoqué) de l'affichage mural tolérées par adresse sur la fenêtre |
| `AFFICHAGE_MURAL_MAX_LECTURES_PAR_LIEN` | `120` | Lectures permises par lien d'affichage mural sur la fenêtre |
| `AFFICHAGE_MURAL_FENETRE` | `PT1M` | Fenêtre de ces deux plafonds |

## Serveur MCP

| Variable | Défaut | Rôle |
| --- | --- | --- |
| `PLANNING_MCP_API_KEY` | *(vide)* | Clé d'API attendue pour authentifier le serveur MCP ; vide : MCP inutilisable |
| `PLANNING_MCP_API_KEY_HEADER` | `X-MCP-Api-Key` | En-tête qui porte la clé (ou `Authorization: Bearer <clé>`) |
| `PLANNING_MCP_REQUIRED_HEADERS` | *(vide)* | En-têtes exigés en plus de la clé, `Nom=valeur` séparés par des virgules |
| `PLANNING_MCP_PANGOLIN_ACCESS_TOKEN_ID` | *(vide)* | Identifiant du jeton d'accès Pangolin, révélable depuis la page MCP |
| `PLANNING_MCP_PANGOLIN_ACCESS_TOKEN` | *(vide)* | Jeton d'accès Pangolin correspondant |
| `PLANNING_MCP_MAX_REQUESTS` | `120` | Requêtes tolérées par adresse et par fenêtre ; `0` ou moins désactive le plafond |
| `PLANNING_MCP_RATE_WINDOW` | `PT1M` | Durée de la fenêtre, au format ISO-8601 |
| `PLANNING_MCP_TRUSTED_PROXIES` | (valeur de `CONNEXION_PROXYS_FIABLES`) | Proxys dont `X-Forwarded-For` est cru pour compter les appels |
| `PLANNING_MCP_MAX_FAILURES` | `5` | Clés refusées consécutives tolérées par adresse avant blocage ; `0` ou moins désactive le verrou |
| `PLANNING_MCP_LOCKOUT_DURATION` | `PT10M` | Durée de ce blocage |
| `API_KEYS_MAX` | `20` | Clés d'API nommées en vigueur en même temps ; au-delà, la création est refusée |
| `API_KEYS_MAX_REQUESTS` | `600` | Requêtes tolérées par clé et par fenêtre, sur `/api` et `/mcp` ensemble ; `0` ou moins désactive le plafond |
| `API_KEYS_RATE_WINDOW` | `PT1M` | Durée de la fenêtre, au format ISO-8601 |

## Calcul du planning

| Variable | Défaut | Rôle |
| --- | --- | --- |
| `SOLVER_SECONDS_LIMIT` | `900` | Budget de calcul de l'instance : durée maximale d'un calcul, en secondes. Le même pour toutes les éditions |
| `SOLVER_UNIMPROVED_SECONDS_LIMIT` | `180` | Arrêt si le plan, déjà faisable, ne progresse plus depuis ce temps, en secondes ; `0` : jamais |
| `SOLVER_SECONDS_LIMIT_MAX` | `3600` | Plafond, en secondes, du temps qu'un lancement peut demander (`?seconds=`, MCP) ; sous `SOLVER_SECONDS_LIMIT`, démarrage refusé |
| `PUBLIC_INSTANCE` | `false` | `true` : instance publique. Applique le quota de calcul ci-dessous et refuse de démarrer sans mentions légales. Sans elle, le quota est ignoré (avec un avertissement) et les mentions manquantes sont un avertissement. Non posée du tout, l'avertissement dit aussi qu'une instance publique en 3.x ne l'est plus ; `false` le fait taire |
| `DEMO_INSTANCE` | `false` | `true` : [instance de démonstration](instance-de-demo.md) publique et jetable. Implique `PUBLIC_INSTANCE=true` et `LEGAL_DEMO_INSTANCE=true`, accepte les mots de passe d'exemple, refuse tout changement de compte, de droit ou de mot de passe et toute clé MCP, simule les e-mails, coupe webhooks, météo et OAuth MCP, et affiche un bandeau sur chaque page. Ces réglages priment sur les variables posées à côté |
| `SOLVER_MAX_SOLVES_PER_HOUR` | `0` (aucune limite) | Instance publique seulement : calculs acceptés sur les 60 dernières minutes glissantes, toutes éditions et tous appelants confondus ; au-delà, refus qui dit quand revenir |
| `SOLVER_MAX_QUEUED_JOBS` | `0` (aucune limite) | Instance publique seulement : tâches qui peuvent attendre derrière le calcul en cours |
| `PASSE_FIGE` | `true` | `false` : le solveur peut de nouveau réécrire les journées déjà travaillées. À réserver à une recette qui rejoue une édition ancienne |
| `JOBS_STREAM_HEARTBEAT` | `PT20S` | Battement du flux de suivi des calculs, qui garde les proxys ouverts |
| `JOBS_STREAM_SCORE` | `PT1S` | Fréquence d'envoi de la courbe de score d'un calcul en cours |
| `SOLVER_WORKER_URL` | *(vide)* | Adresse d'un worker permanent qui reçoit les calculs complets. En `https`, sauf sur la boucle locale ; exige `SOLVER_WORKER_SECRET`. Sinon, démarrage refusé |
| `SOLVER_WORKER_SECRET` | *(vide)* | Secret partagé avec le worker, la même valeur des deux côtés : obligatoire avec `SOLVER_WORKER_URL`, et pour démarrer l'image en mode worker |
| `SOLVER_WORKER_TLS_FINGERPRINT` | *(vide)* | Empreinte du certificat du worker, épinglée |
| `SOLVER_WORKER_DEFAULT` | `local` | `remote` : un calcul part sur la machine de calcul quand son lancement ne dit rien ; `local` sinon |
| `SOLVER_WORKER_MODE` | `false` | `true` : l'image démarre le worker de calcul au lieu de l'application. Lue par `docker/entrypoint.sh` |
| `SOLVER_WORKER_PORT` | `8443` | Mode worker : port d'écoute |
| `SOLVER_WORKER_TLS_KEYSTORE` | (aucun) | Mode worker : fichier PKCS#12 du certificat TLS. Sans lui, le worker écoute en HTTP sur la seule boucle locale ; avec lui, en HTTPS sur toutes les interfaces |
| `SOLVER_WORKER_TLS_KEYSTORE_PASSWORD` | *(vide)* | Mode worker : mot de passe de ce fichier |
| `RULE_BATCHES_DIR` | *(vide)* | *Expérimental.* Dossier de jars qui portent des lots de règles sur mesure, en plus de ceux de la classpath ; vide : aucun lot, rien ne change. Lue directement de l'environnement, de la même façon par l'application et par le worker, qui doivent monter les mêmes jars : un worker dont les lots diffèrent (une règle en plus ou en moins, ou un jar reconstruit : l'empreinte porte le condensat de chaque jar) refuse le calcul en nommant la différence ; un lot de la classpath lu depuis des classes en dossier ne se distingue que par ses noms, comme un jar dont le condensat n'a pas pu être calculé (le journal le dit en avertissement). **Un jar du dossier s'exécute dans la JVM avec tous les droits de l'application** (base de données, `INSTANCE_SECRET_KEY`, réseau) : n'y posez que des jars que vous avez construits ou relus ([sécurité](securite.md#charger-des-règles-sur-mesure)). Dossier illisible, sans jar, ou jar sans lot : démarrage refusé |
| `JDK_JAVA_OPTIONS` | `-XX:MaxRAMPercentage=75 -XX:+UseParallelGC` (posé par l'image) | Options de la JVM ; les redéfinir remplace la valeur de l'image en entier ([la mémoire](calcul-du-planning.md#la-mémoire-de-lapplication)) |

## Courriels

| Variable | Défaut | Rôle |
| --- | --- | --- |
| `MAIL_HOST` | `localhost` | Serveur SMTP (Mailpit en local) |
| `MAIL_PORT` | `1025` | Port SMTP (587 dans le compose de production) |
| `MAIL_USERNAME` | *(vide)* | Identifiant SMTP |
| `MAIL_PASSWORD` | *(vide)* | Mot de passe SMTP |
| `MAIL_START_TLS` | `DISABLED` | `DISABLED`, `OPTIONAL` ou `REQUIRED` (`REQUIRED` dans le compose de production) |
| `MAIL_MOCK` | `false` | `true` : les mails sont journalisés au lieu d'être envoyés |
| `MAIL_FROM` | `planning-equipes@localhost` | Adresse expéditrice |
| `MAIL_FROM_NAME` | *(vide)* | Nom affiché de l'expéditeur ; vide : « <événement> – organisation », le nom de l'édition en cours. Ignoré (avec un avertissement au démarrage) quand `MAIL_FROM` porte déjà un nom, « Nom <adresse> » |
| `MAIL_REPLY_TO` | *(vide)* | Adresse où part « Répondre » à un mail de planning ; vide : celle de `MAIL_FROM` |
| `MAIL_MAX_PER_MINUTE` | `0` | Cadence des mails d'une publication, en mails par minute ; `0` : pas de limite, la publication est synchrone ; une valeur négative refuse le démarrage. Posée, la publication part en tâche de fond et reprend après un redémarrage ; relance, envoi individuel et invitation à déclarer ne sont pas freinés. Voir [Faire arriver vos e-mails](courriels.md) |
| `MAIL_ADMIN` | *(vide)* | Adresse de l'administrateur : demandes d'échange, fin de résolution si l'édition le demande, alerte météo, sauvegarde de nuit en échec puis rétablie ; vide : désactivé, et un échec de sauvegarde ne se voit que sur l'écran des paramètres |

## Sauvegarde, tâches de nuit et conservation

| Variable | Défaut | Rôle |
| --- | --- | --- |
| `BACKUP_DIR` | *(vide)* | Répertoire où la sauvegarde de nuit écrit ses `pg_dump` ; vide : sauvegarde désactivée (`/backup` dans le compose de production) |
| `BACKUP_RETENTION` | `10` | Nombre de sauvegardes conservées, de 1 à 30 ; hors bornes, démarrage refusé |
| `BACKUP_CRON` | `0 0 4 * * ?` | Horaire de la sauvegarde (expression cron Quarkus à six champs, secondes en tête) |
| `BACKUP_ENCRYPTION_KEY` | *(vide)* | Clé **dédiée** de chiffrement des sauvegardes (32 octets en base64, `openssl rand -base64 32`), distincte de `INSTANCE_SECRET_KEY`. Posée, chaque dump est chiffré avant d'atteindre le disque (`.dump.enc`) ; vide, il est écrit en clair, avec un avertissement au démarrage ; mal formée, démarrage refusé. **Clé perdue, sauvegardes chiffrées perdues** : voir [sauvegarder et restaurer](sauvegarde-et-restauration.md#chiffrer-les-sauvegardes) |
| `BACKUP_TIMEZONE` | `Europe/Paris` | Fuseau dans lequel se lit cet horaire |
| `PG_DUMP` | `pg_dump` | Binaire `pg_dump` à lancer |
| `PG_RESTORE` | `pg_restore` | Binaire `pg_restore` qui relit chaque dump après son écriture |
| `BACKUP_FREE_SPACE_FACTOR` | `3` | Place libre exigée sur le volume des sauvegardes, en multiples de la taille du dernier dump (`3` : la place de trois dumps de plus) ; en dessous, la sauvegarde compte comme un échec. `0` désactive le contrôle ; négatif, démarrage refusé |
| `BACKUP_TIMEOUT` | `PT30M` | Temps accordé à un dump |
| `JOURNAL_RETENTION` | `P90D` | Durée de conservation de l'historique des actions, du journal des connexions et du résultat des mails envoyés aux animateurs |
| `EDITION_RETENTION` | *(vide)* | Durée (ISO 8601 en jours, `P1095D` pour trois ans, de `P30D` à `P3650D`, hors bornes démarrage refusé) au-delà de laquelle une édition est supprimée en entier, depuis son dernier créneau. Vide : rien n'est purgé. L'édition active ne l'est jamais ; annoncée trente jours avant. Voir [purger et conserver les données](conservation-des-donnees.md) |
| `ACCOUNT_RETENTION` | *(vide)* | Durée (mêmes formats et bornes, `P730D` conseillé) au-delà de laquelle un compte désactivé est pseudonymisé, depuis sa désactivation. Vide : rien n'est pseudonymisé |
| `NOTIFICATIONS_CRON` | `0 5 * * * ?` | Rythme du réveil des envois de nuit (rappels, relances) |
| `NOTIFICATIONS_TIMEZONE` | `Europe/Paris` | Fuseau de l'instance : l'heure de ces envois et de l'alerte météo, et toute heure imprimée hors du navigateur (PDF, agenda, archive, courriels, « Publication en cours depuis … ») |
| `EDITIONS_RAPPEL_JOURS` | `7` | Nombre de jours avant le premier créneau où l'on rappelle d'activer l'édition |
| `HORLOGE_SIMULEE_AUTORISEE` | `false` | `true` : les Paramètres peuvent figer la date et l'heure lues par « Aujourd'hui » et l'espace animateur. Démonstration ou recette uniquement |

## Appels sortants : webhooks et météo

| Variable | Défaut | Rôle |
| --- | --- | --- |
| `WEBHOOKS_ENABLED` | `true` | `false` coupe toute sortie par webhook |
| `WEBHOOKS_CRON` | `0 * * * * ?` | Rythme de reprise des livraisons en attente de réessai |
| `INSTANCE_SECRET_KEY` | *(vide)* | Clé AES-256 (32 octets en base64, `openssl rand -base64 32`) qui chiffre les secrets des webhooks et ceux du second facteur par application. Sans elle, créer un webhook ou activer un second facteur est refusé, et le démarrage l'est dès qu'un webhook ou un second facteur existe ; une clé mal formée refuse le démarrage ; l'ancien nom `WEBHOOKS_SECRET_KEY` est encore lu, avec un avertissement au démarrage, et la nouvelle variable l'emporte si les deux sont posées |
| `WEBHOOKS_RESEAUX_AUTORISES` | *(vide)* | Réseaux (adresses ou CIDR, séparés par des virgules) qu'un webhook peut viser alors que la garde les refuse d'ordinaire (boucle locale, réseaux privés) ; `http://` n'est accepté que vers eux. Une entrée mal formée empêche le démarrage |
| `METEO_ENABLED` | `true` | `false` coupe l'alerte météo pour toute l'instance |
| `METEO_CRON` | `0 0 6 * * ?` | Heure de l'interrogation du service météo |
| `METEO_URL` | `https://api.open-meteo.com/v1/forecast` | Service de prévision interrogé (l'offre gratuite d'Open-Meteo est réservée à un usage non commercial) |
| `SENTRY_DSN` | *(vide)* | Suivi d'erreurs (Bugsink ou tout point d'entrée compatible Sentry) ; vide : désactivé |
| `SENTRY_ENVIRONMENT` | `local` | Étiquette d'environnement jointe aux erreurs (`production` dans le compose de production) |
| `CLOUDFLARE_WEB_ANALYTICS_TOKEN` | *(vide)* | Jeton Cloudflare Web Analytics, profil de production seulement ; vide : désactivé |

## Notifications push de l'espace (expérimental)

Sans la paire de clés VAPID, la fonction est **absente** de l'espace (aucun bouton) et rien ne change pour l'hébergeur ; elle est aussi coupée sur une [instance de démonstration](instance-de-demo.md).

| Variable | Défaut | Rôle |
| --- | --- | --- |
| `VAPID_PUBLIC_KEY` | *(vide)* | Clé publique de l'instance : le point P-256 non compressé de 65 octets, en base64url, auquel les navigateurs s'abonnent |
| `VAPID_PRIVATE_KEY` | *(vide)* | Clé privée correspondante : le scalaire de 32 octets, en base64url. À garder secrète ; le démarrage vérifie que les deux clés forment une paire et, sinon, désactive la fonction en le disant (sans jamais imprimer une clé) |
| `VAPID_SUBJECT` | *(vide)* | Contact que les services de push peuvent écrire, en `mailto:` ou en `https://` : exigé avec la paire |
| `PUSH_ENABLED` | `true` | `false` coupe la fonction, quelles que soient les clés |

Les adresses des appareils sont chiffrées au repos avec `INSTANCE_SECRET_KEY` : sans elle, la fonction est absente elle aussi. Pour générer la paire, une commande `openssl` suffit :

```bash
openssl ecparam -name prime256v1 -genkey -noout -out vapid.pem
# VAPID_PRIVATE_KEY
openssl ec -in vapid.pem -outform DER 2>/dev/null | tail -c +8 | head -c 32 | openssl base64 -A | tr '+/' '-_' | tr -d '='
# VAPID_PUBLIC_KEY
openssl ec -in vapid.pem -pubout -outform DER 2>/dev/null | tail -c 65 | openssl base64 -A | tr '+/' '-_' | tr -d '='
```

Les variables vont dans l'environnement du service, comme les autres. Changer la paire rend les abonnements existants inutilisables (les services de push les refusent) : chacun se réactive depuis son espace.

## Marque et documents

Les images et les couleurs se règlent par deux variables **groupées**, de la forme `clé=valeur;clé=valeur` (un point-virgule littéral dans une valeur s'écrit `\;`). Une clé inconnue est signalée au démarrage et ignorée.

| Variable | Défaut | Rôle |
| --- | --- | --- |
| `BRANDING_PRODUCT_NAME` | `Planning Équipes` | Nom du produit : onglet, titres, sujets des mails, PDF |
| `BRANDING_ORGANISATION` | *(vide)* | Client pour lequel l'instance est déployée, imprimé au pied des PDF et des mails |
| `BRANDING_SUPPORT_EMAIL` | `planning@sylvain.dev` | Adresse de support nommée par la page Aide ; vide : le paragraphe disparaît |
| `BRANDING_IMAGES` | *(vide)* | Les images, par clés : `logo` (logo affiché dans l'application : URL, ou fichier servi à la racine), `mascot` (mascotte en grand, montrée par le code Konami), `mascot-icon` (la même en petit), `pdf-logo` (logo de l'en-tête des PDF et des mails HTML, embarqué, jamais chargé à distance), `pdf-strip` (bandeau décoratif de la première page du planning individuel), `pwa-icon` (icône du raccourci « Ajouter à l'écran d'accueil » de l'espace : un fichier PNG, de préférence carré, mis à l'échelle en 192 et 512 pixels ; vide, une icône neutre est livrée) |
| `BRANDING_COLORS` | *(vide)* | Les couleurs, par clés : `accent` (accent de l'interface, toute couleur CSS), `pdf-headline` (encre principale des PDF, `#1f2933`), `pdf-muted` (texte secondaire, `#6b7280`), `pdf-accent` (accent des PDF et des mails HTML, `#3a6ea5`), `pdf-highlight` (fond des tuiles de statistiques et des en-têtes de tableau, `#e4eaf1`), `pdf-pill` (fond des pastilles d'horaire et filets de tableau, `#f1f4f8`) |

Exemple, entre guillemets (un shell lit le `;` comme une fin de commande) : `BRANDING_IMAGES="logo=logo.png;pdf-logo=classpath:/branding/logo.png"` et `BRANDING_COLORS="accent=#8b1e3f;pdf-accent=#8b1e3f"`.

Les anciennes variables `BRANDING_*` (`BRANDING_LOGO_URL`, `BRANDING_PDF_ACCENT`…), lues pendant toute la 4.x, **ne le sont plus depuis la 5.0** : le démarrage nomme celles qui sont encore posées, avec la clé qui les remplace. Voir [Passer de la 4.x à la 5.0](passer-a-la-5-0.md).

## Mentions légales

Cinq clés de `LEGAL_MENTIONS`, marquées **exigée**, refusent le démarrage en production d'une instance publique (`PUBLIC_INSTANCE=true`) quand elles sont vides, sauf `LEGAL_DEMO_INSTANCE=true` ; sur une autre instance, un avertissement. Elles s'affichent sur la page publique `/mentions-legales`. Les deux variables groupées ont la forme `clé=valeur;clé=valeur` (un point-virgule littéral dans une valeur s'écrit `\;`).

| Variable | Défaut | Rôle |
| --- | --- | --- |
| `LEGAL_DEMO_INSTANCE` | `false` | `true` : instance qui n'est pas en service, dispensée des mentions exigées (ni refus ni avertissement) |
| `LEGAL_MENTIONS` | *(vide)* | Les mentions, par clés : `editeur` (**exigée** : nom, forme juridique, adresse, immatriculation), `hebergeur` (**exigée** : nom et adresse), `contact` (**exigée** : adresse de contact, y compris pour exercer ses droits), `base-legale` (**exigée** : base légale du traitement des données personnelles), `conservation` (**exigée** : durée de conservation des données personnelles), `responsable-traitement` (quand il diffère de l'éditeur ; vide : l'éditeur), `directeur-publication` |
| `LEGAL_ACCESSIBILITE` | *(vide)* | La déclaration d'accessibilité, par clés : `etat` (`totale`, `partielle` ou `non`), `date-audit`, `contenus` (contenus non accessibles), `signalement` (voie de signalement ; vide : l'adresse de contact des mentions) |

Les anciennes variables `LEGAL_*`, lues pendant toute la 4.x, **ne le sont plus depuis la 5.0** : le démarrage nomme celles qui sont encore posées.

## Marque blanche

Le modèle de déploiement est **une instance par client** : l'identité se règle par déploiement, avec les variables `BRANDING_*` de la section *Marque et documents*, rien n'est stocké en base, et un redémarrage est le seul moment où un logo change. Le frontend les lit une fois, avant son démarrage, sur `GET /api/branding`. Sans aucune d'elles, l'application s'appelle « Planning Équipes », **n'affiche aucun logo** plutôt que celui d'un autre et imprime ses documents dans une palette gris-bleu neutre.

Deux limites à connaître :

- la **palette d'Angular Material** (boutons, barres, champs) est compilée par `mat.theme()` dans `src/main/webui/src/material-theme.scss` : la clé `accent` de `BRANDING_COLORS` ne pilote que `--app-accent`, lu par les feuilles de style propres à l'application. Recolorer les composants Material demande une recompilation du frontend ;
- les **images** ne sont pas téléversables. Un logo se fournit par une URL (clé `logo` de `BRANDING_IMAGES` ; la CSP par défaut accepte `https:` et `data:`), par un fichier monté à côté du conteneur (clé `pdf-logo`) ou par une image embarquée dans le jar (`classpath:/branding/…`). **Aucun visuel n'est livré avec le dépôt** : ceux d'un déploiement appartiennent à son client.

## Ce qui n'est pas une option d'exploitation

`OUTILLAGE_TEST_DUMP_SQL` ouvre deux routes d'export et d'import SQL de toute la base, par lesquelles les suites de tests s'amorcent. Elle reste à `false` en production et ne figure pas dans `.env.prod.example` : un outil de test, jamais un réglage d'exploitation.
