# Maîtriser ce qui sort de l'instance

> **En bref**
>
> - Vous savez ce qui part de l'instance, vers qui, ce que la garde anti-SSRF refuse et comment couper chaque sortie.
> - Il vous faut `WEBHOOKS_RESEAUX_AUTORISES` seulement si un récepteur est sur votre réseau, un n8n sur le même réseau Docker par exemple.
> - À retenir : tant que vous ne configurez rien, l'application ne joint que le relais SMTP ; le suivi d'erreurs ne sort que si vous posez `SENTRY_DSN`.

Tant que vous ne configurez rien, l'application ne joint que le relais SMTP ; le suivi d'erreurs ne sort que si vous posez `SENTRY_DSN`. Les webhooks, l'alerte météo et la machine de calcul déportée ajoutent des sorties : cette page dit ce qui part vers qui, ce que la garde anti-SSRF refuse et comment couper chaque sortie.

## Appels sortants

Les **webhooks** visent une adresse **tapée par un administrateur** : le cas d'école du SSRF, qui consiste à se servir du serveur pour joindre ce que lui seul peut joindre (le port de PostgreSQL, le service de métadonnées d'un cloud en `169.254.169.254`, une interface d'administration sur la boucle locale). [ADR 0074](repo:docs/decisions/0074-deux-jobs-planifies-de-plus-webhooks-et-meteo.md).

### Ce que la garde refuse

`OutboundGuard` décide à l'**enregistrement** du webhook puis **à chaque envoi** (un nom qui se résolvait vers l'extérieur hier peut viser l'intérieur aujourd'hui) :

| Règle | Détail |
| --- | --- |
| `https://` seulement | `http://` n'est accepté que vers un réseau autorisé |
| Ports 443 et 8443 | tout port vers un réseau autorisé |
| Aucune adresse interne | bouclage (`127.0.0.0/8`, `::1`), privé RFC 1918, lien local (`169.254.0.0/16`, métadonnées cloud ; `fe80::/10`), ULA `fc00::/7`, CGNAT `100.64.0.0/10`, multicast, non spécifiée (`0.0.0.0`, `::`), réservée ; une adresse IPv6 qui embarque une IPv4 (`::ffff:a.b.c.d`, `::a.b.c.d`, NAT64 `64:ff9b::/96`, 6to4 `2002::/16`, Teredo `2001::/32`) est jugée sur l'IPv4 qu'elle porte, et le NAT64 local `64:ff9b:1::/48` est refusé |
| Pas d'identifiants dans l'URL | `utilisateur:motdepasse@` refusé |

La garde **résout le nom** et vérifie toutes ses adresses, et la connexion part vers **l'adresse vérifiée** : le client HTTP (Vert.x) ne résout pas une seconde fois, ce qui ferme la fenêtre du *DNS rebinding*. TLS vérifie toujours le certificat contre le **nom** d'hôte.

**Réseaux autorisés.** Un n8n sur le même réseau Docker est légitime : `WEBHOOKS_RESEAUX_AUTORISES` liste les adresses et blocs CIDR qui échappent à la garde (même écriture que `CONNEXION_PROXYS_FIABLES`, une entrée mal formée empêche le démarrage). Ouvrir un bloc, c'est ouvrir **toutes** ses machines à un administrateur de l'application : déclarez le sous-réseau du seul conteneur visé, pas `10.0.0.0/8`.

### Ce que le récepteur ne peut pas faire

- **Rediriger** : une redirection n'est jamais suivie (l'adresse qu'elle nomme n'a pas été vérifiée), la livraison est abandonnée.
- **Être lu** : le corps de la réponse est vidé et jeté. Le journal des livraisons ne garde qu'un code, une durée et une phrase fixe, jamais le message d'une exception, qui peut recopier la ligne de requête et donc une adresse Slack secrète. Un webhook ne sert pas à *lire* un service interne.
- **Faire attendre** : résolution du nom 5 s, connexion 5 s, puis 10 s pour tout l'échange, après quoi la connexion est coupée. L'envoi part d'un fil à lui, jamais de celui de la publication ou de la résolution qui l'a causé.

### Les notifications push : une adresse donnée par un navigateur

Une notification push part vers l'adresse qu'**un navigateur** a fournie à l'abonnement : c'est, elle aussi, une requête du serveur vers une URL choisie par un tiers. La même garde `OutboundGuard` la juge **à l'abonnement puis à chaque envoi**, avec une différence : `WEBHOOKS_RESEAUX_AUTORISES` ne s'applique **jamais** à elle, car aucun service de push légitime ne se trouve sur un réseau interne. Elle exige donc `https://`, les ports 443 et 8443 et aucune adresse interne ; la requête part vers l'adresse vérifiée (pas de seconde résolution), le certificat est vérifié contre le nom, une redirection n'est jamais suivie et la réponse est jetée. Une adresse que la garde refuse à l'envoi supprime l'abonnement. Aucune liste de services de push n'est tenue : la garde décide de l'adresse, pas du fournisseur. Un abonnement n'est donné qu'à une personne connectée à son espace, et ses adresses sont chiffrées au repos comme les secrets de webhook. Les journaux ne nomment qu'une issue, jamais une adresse, une clé ni un message.

### Les secrets au repos

Le secret HMAC d'un webhook générique, l'adresse d'un webhook Slack, Discord ou Matrix (qui **est** le secret : la détenir suffit à écrire dans le salon) et le jeton d'un bot Telegram sont **chiffrés** en base (AES-256-GCM, clé `INSTANCE_SECRET_KEY`). L'export SQL ne les contient pas ; la sauvegarde nocturne, qui prend tout le cluster, n'en contient que le chiffré. L'écran ne les réaffiche jamais : le secret HMAC est montré une fois, une adresse de salon réduite à son hôte. Le journal des actions note les **noms** des champs modifiés, jamais leur valeur. Gestion de la clé : [Retrouver une variable d'environnement](variables-environnement.md).

### Couper les webhooks

`WEBHOOKS_ENABLED=false` coupe toute sortie : rien n'est mis en file ni envoyé, le test est refusé ; les livraisons en attente reprennent quand la variable revient à `true` (dans la limite de leurs 30 jours). Aucun outil MCP ne configure un webhook : une adresse de salon est un secret, et ouvrir une sortie réseau depuis une conversation est une voie d'exfiltration ([`mcp-connexion.md`](../comprendre/mcp-connexion.md)).

### L'alerte météo

Chaque matin, l'édition active interroge Open-Meteo (`METEO_URL`) sur les lieux de ses stands ouverts. Partent des **coordonnées de lieux** arrondies à 0,01° (environ un kilomètre), des dates et l'adresse IP du serveur : aucune donnée personnelle. Le navigateur n'appelle jamais le service (la CSP n'a rien à ouvrir).

`METEO_URL` est réglée par l'exploitant, pas tapée par un utilisateur : la garde des webhooks **ne s'y applique pas** (sinon une instance Open-Meteo auto-hébergée sur le réseau Docker serait refusée). Redirections non suivies, échange borné à 10 s et réponse à 2 Mo. Une réponse illisible ou un service muet n'est jamais propagé : il est noté (« injoignable depuis… ») et dit une fois à l'administrateur au deuxième jour. `METEO_ENABLED=false` coupe la fonctionnalité.

## Calcul déporté : ce qui sort, et vers qui

Une instance peut confier ses résolutions à un *worker* sur une autre machine ([ADR 0086](repo:docs/decisions/0086-le-calcul-deporte-un-worker-sans-conteneur-et-un-crochet.md), mise en place dans [Résoudre sur une autre machine](calcul-sur-une-autre-machine.md)). Sans configuration, rien ne sort.

| Sujet | Ce qui est fait |
| --- | --- |
| Sens des connexions | Toutes partent de l'application ; le worker n'appelle personne |
| Authentification du worker | Un secret partagé sur chaque appel, comparé en temps constant |
| Chiffrement | HTTPS, certificat **épinglé** par son empreinte SHA-256. Un worker sans certificat n'écoute que la boucle locale, et l'application refuse de démarrer sur une adresse `http://` qui n'y est pas |
| Ce que le worker reçoit | Le problème sous pseudonymes : ni nom, ni adresse, ni téléphone, ni jeton, ni texte libre (voir [ce que l'instance conserve](rgpd-limites-a-consigner.md#le-calcul-déporté-envoie-un-problème-pseudonymisé)) |
| Ce que le worker garde | Rien sur disque ; un problème et son plan en mémoire, remplacés par le suivant |
| Le plan qui revient | Rescoré par l'application sur son propre problème ; un score différent de celui annoncé, un siège inconnu ou épinglé déplacé, et le plan est refusé |
| Adresse du worker | Celle de l'exploitant, en variable d'instance : la garde anti-SSRF ne s'y applique pas, comme pour `METEO_URL` |

Limite à connaître : le worker ne limite pas le débit des appels refusés. Sa protection est un secret de 256 bits et un pare-feu qui n'ouvre son port qu'à l'application.
