# Brancher le suivi d'erreurs et les métriques

> **En bref**
>
> - Vous reliez l'instance à un suivi d'erreurs (Bugsink), à une mesure d'audience facultative (Cloudflare Web Analytics) et à un Prometheus.
> - Rien à poser pour démarrer : le suivi d'erreurs et l'audience sont désactivés tant que vous ne les configurez pas ; les métriques tournent toujours.
> - À ne jamais laisser sortir : le jeton de l'espace animateur ; et `/q/metrics`, sans authentification, ne doit être joignable que du réseau interne.

Vous reliez l'instance à un suivi d'erreurs ([Bugsink](https://www.bugsink.com/), protocole et SDK Sentry), à une mesure d'audience facultative ([Cloudflare Web Analytics](https://www.cloudflare.com/web-analytics/)) et à un Prometheus, en sachant ce que chacun voit et ce qu'il ne doit jamais voir. Les deux premières briques sont **désactivées** tant que vous ne leur donnez pas de clé, et en développement comme en test.

## Ce qui tourne toujours

Les **sondes de santé** `/q/health/live` et `/q/health/ready` sont publiques et muettes sur tout détail de connexion ; leur usage est dans [Surveiller l'instance](surveillance.md). La disponibilité repose sur un seul contrôle, l'historique Flyway, qui dit d'abord la base injoignable ; une migration en attente ou en échec rend aussi l'instance non prête (défense en profondeur contre un historique modifié sous une instance en marche). Une fois l'historique lu à jour, le verdict est gardé : chaque appel ne fait plus qu'un `SELECT 1`, et passe `DOWN` sans message du pilote si la base ne répond plus (le détail va au journal du serveur, une fois par panne), relu au plus toutes les 5 s. Le contrôle de source de données de Quarkus est **coupé** : en échec, il recopierait dans la réponse publique le message du pilote, donc l'hôte de la base.

Les **métriques de fonctionnement**, au format Prometheus, sont servies sur un port à part que la pile de production ne publie pas ([Métriques](#métriques)).

## Le point qui n'est pas négociable : le jeton de l'espace animateur

L'URL de l'espace porte le jeton d'accès, **un identifiant unique de personne, souvent mineure**. Celle de l'affichage mural porte aussi le sien, qui ouvre à qui le détient le planning nominatif du jour. Trois garde-fous, pour les deux :

- le beacon Cloudflare **n'est pas chargé du tout** sur `/animateur/*` ni sur `/mural/*` ;
- les rapports d'erreur sont expurgés **des deux côtés**, pour les pages (`/animateur/…`, `/mural/…`) comme pour les appels d'API (`/api/espace-animateur/…`, `/api/mural/…`). Côté navigateur, `maskTokensEverywhere` parcourt le rapport **entier** (`beforeSend`, `beforeBreadcrumb`) plutôt qu'une liste de champs : ne masquer que `request.url` et `data.url` laissait passer un changement de page interne (`data.from` / `data.to`) et un échec HTTP dont le message contient l'URL. Côté serveur, `maskTokensInReport` fait de même, et masque aussi toute adresse e-mail (le refus d'un relais cite souvent celle du destinataire) ;
- un envoi refusé consigne **sa catégorie** (adresse refusée, relais injoignable…), jamais la trace de l'exception ni, donc, l'adresse que le relais y cite ; une défaillance qui n'est pas un refus du relais (un bogue) garde sa classe et sa trace, sans le message de l'exception ;
- `Referrer-Policy: same-origin` ferme le canal des liens sortants.

C'est ce qui rend vraie la phrase que la politique de confidentialité adresse aux animateurs. **Toute nouvelle voie d'envoi doit préserver cette propriété.**

## Ce qu'une résolution qui meurt ne racontait à personne

Un calcul est lancé en `202` : la résolution tourne à part et son échec arrive plus tard **dans la tâche**, sans traverser `GlobalExceptionMapper`. C'est la seule panne que l'organisateur voit sur son écran et que personne d'autre ne voit. `SolverJobService.reportFailure` la signale là où l'exception est encore en main, avec sa pile, pour l'écran, l'API et MCP ; l'événement porte le type de la tâche, son identifiant, l'édition et le périmètre. Si le traqueur est absent ou en panne, la ligne de journal reste. Une tâche **annulée** n'est pas une panne et ne remonte pas.

## Métriques

Sentry dit ce qui a cassé ; les métriques disent comment ça tourne. Micrometer, registre Prometheus, toujours actif.

### Où, et pourquoi pas ailleurs

L'endpoint est **`/q/metrics` sur l'interface de management**, port **9000**, un second serveur HTTP distinct du port applicatif. Il n'a **aucune authentification** (un scraper n'ouvre pas de session) : sa seule protection est de n'être joignable que du réseau interne. `docker-compose.prod.yml` ne publie que `127.0.0.1:8080`, le reverse proxy ne connaît que ce port, l'image ne déclare pas 9000 en `EXPOSE` (un `docker run -P` le publierait), et sur le port applicatif `/q/metrics` répond `404`. Un Prometheus ajouté à la pile lit `http://app:9000/q/metrics` ; hors conteneur (`quarkus:dev`), `localhost:9000`. Les sondes `/q/health/*` et la documentation d'API (`/q/openapi`, `/q/swagger-ui`) **restent sur le port applicatif**, où le `healthcheck` du compose, les scripts de déploiement et les sondes externes les cherchent.

### Ce qui est mesuré

| Métrique | Type | Étiquettes | Ce qu'elle dit |
| --- | --- | --- | --- |
| `planning_solver_duration_seconds` | timer | `type` (`full`, `incremental`), `outcome` (`completed`, `failed`, `refused`, `cancelled`, `interrupted`) | durée d'une résolution, du démarrage à son état final ; `refused` = refus métier (rien à planifier), pas une panne |
| `planning_solver_failures_total` | compteur | `type` | résolutions mortes sur une erreur inattendue, exactement celles que `reportFailure` envoie à Sentry |
| `planning_solver_queue_size` | jauge | — | tâches en file (en mémoire : vide après un redémarrage) |
| `planning_solver_active` | jauge (0/1) | — | une tâche tient le solveur |
| `planning_mail_sent_total`, `planning_mail_failures_total` | compteurs | `template` (`code-acces`, `planning-publie`, `rappel-veille`…) | mails remis au serveur SMTP, ou refusés, notifications comprises |
| `planning_backup_duration_seconds` | timer | `outcome` (`success`, `failure`) | durée de chaque `pg_dump` |
| `planning_backup_last_success_timestamp_seconds` | jauge | — | date de la dernière sauvegarde réussie (secondes epoch) |
| `planning_backup_size_bytes` | jauge | — | taille de ce dernier dump |
| `http_server_requests_seconds` | timer | `uri` (gabarit de route), `method`, `status`, `outcome` | latence de l'API |

S'y ajoutent ce que l'extension et Timefold publient d'office : JVM, Vert.x, pool de connexions (`agroal_*`) et compteurs du solveur (`timefold_solver_*`). Trois comportements à connaître pour écrire une alerte :

- **au redémarrage, les compteurs repartent de zéro** (règle Prometheus : `increase()` et `rate()` en tiennent compte) ; la date de dernière sauvegarde réussie est relue en base, la taille sur le dump encore présent ;
- **sans `BACKUP_DIR`, les deux jauges de sauvegarde n'existent pas**, ni sur une instance qui n'a jamais réussi de sauvegarde : une date absente plutôt qu'un zéro qui dirait « 1970 » ;
- **`MAIL_MOCK=true` compte quand même** : en recette, « le mail serait parti » est ce qu'on veut voir.

### Cardinalité bornée : le jeton, encore

Aucune étiquette ne porte une édition, un animateur, un jeton, une adresse ou un identifiant : chaque étiquette est un ensemble fermé. Pour `uri`, c'est la même exigence que pour les rapports d'erreur : **le jeton de l'espace et celui de l'abonnement ICS voyagent dans le chemin**, et une étiquette qui le recopierait l'enverrait à la supervision. Trois réglages d'`application.properties` :

- une route REST est étiquetée par son **gabarit** (`/espace-animateur/{jeton}`, `/abonnements/{token}/planning.ics`, sans le préfixe `/api`), jamais par le chemin appelé ;
- une réponse 4xx/5xx sans route reconnue (connexion refusée, limiteur de débit, robot qui essaie `/wp-admin`) est étiquetée `UNKNOWN` (`suppress4xx-errors`), un 404 `NOT_FOUND` ;
- tout ce que sert le frontend Angular, lien d'espace `/animateur/<jeton>` et fichiers à empreinte compris, est replié en une seule valeur, `/{frontend}` (`match-patterns`).

Le nombre de valeurs d'`uri` est borné par le nombre de routes (environ deux cents) : le plafond par défaut de l'extension, 100, écarterait sans le dire toutes les routes au-delà de la centième, d'où `max-uri-tags` à 500. **Toute nouvelle métrique doit préserver cette propriété.**

## Deux pièges de configuration

**La mesure d'audience est éteinte tant qu'on ne lui donne pas de token.** Le profil `%prod` fournissait autrefois un repli (celui du compte de l'éditeur) : toute instance déployée sans y penser envoyait son audience dans ce compte, tout en déclarant un transfert hors UE dans ses mentions légales. Le défaut est vide depuis ; poser `CLOUDFLARE_WEB_ANALYTICS_TOKEN` est le seul moyen d'allumer la mesure.

**La collecte du SDK Sentry est fixée explicitement** (`dataCollection`), et le SDK n'est chargé que si un DSN est configuré. Laisser l'option vide depuis la version 11 joindrait aux erreurs l'utilisateur, les cookies, les en-têtes et les corps HTTP ; la configuration reprend la base restrictive de la version 10 : ni utilisateur, ni cookie, ni corps, en-têtes et paramètres d'URL filtrés.

## Variables

| Variable | Défaut | Usage |
| --- | --- | --- |
| `SENTRY_DSN` | vide | DSN Bugsink, ou tout endpoint compatible Sentry. Vide = désactivé des deux côtés |
| `SENTRY_ENVIRONMENT` | `local` | Étiquette jointe à chaque erreur |
| `CLOUDFLARE_WEB_ANALYTICS_TOKEN` | vide | Token du compte Cloudflare qui reçoit l'audience. Vide = désactivé |

Le frontend est construit **une seule fois** et servi tel quel : il ne peut pas recevoir ces clés au build sans dupliquer le bundle par environnement, donc le backend les expose par `/api/config`, lu avant `bootstrapApplication()`. Un DSN et un token de beacon sont des identifiants publics par construction : les exposer ne crée pas de fuite. La page Débogage (onglet *Vérifications*) lève une exception de test de chaque côté pour vérifier un DSN fraîchement configuré.

## RGPD

Bugsink est consommé en **offre hébergée** : c'est un **sous-traitant**, ce que la politique de confidentialité doit dire. L'éditeur annonce un hébergement UE, donc pas de transfert hors UE à déclarer, contrairement à Cloudflare. La politique ne le dit **que si l'outil tourne** : `/api/mentions-legales` renvoie `mesureAudience` et `suiviErreurs`, calculés sur la **valeur effective** de ces deux clés, et la page n'affiche que les paragraphes correspondants. Poser une variable allume l'outil et ajoute sa déclaration ; la vider retire les deux, si bien qu'un déploiement qui n'envoie rien à Cloudflare n'annonce aucun transfert hors UE. Une troisième brique suppose un troisième drapeau, pas un paragraphe de plus en dur.
