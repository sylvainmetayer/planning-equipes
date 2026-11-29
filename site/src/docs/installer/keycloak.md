# Brancher Keycloak

Vous déclarez l'application chez Keycloak, le fournisseur que nous recommandons pour commencer : un realm dédié, un client confidentiel, l'audience qui laisse un assistant IA se connecter en OAuth, les utilisateurs, puis les variables et l'ordre de bascule qui évitent de s'enfermer dehors. Les principes (ce que fait le fournisseur, ce que fait l'application) sont dans [la connexion par fournisseur d'identité](oidc.md) ; ce guide en est la mise en œuvre pas à pas pour Keycloak.

## Créer le realm

Créez un realm réservé à l'application (**Realm settings**), distinct du realm `master` de Keycloak.

L'**émetteur** est l'URL publique du realm, de la forme `https://<hôte>/realms/<realm>`. C'est la valeur de `OIDC_AUTH_SERVER_URL`, et ce doit être **la même adresse** vue du navigateur et du conteneur de l'application : n'y mettez jamais un nom de réseau Docker interne, le fournisseur signe ses jetons avec l'adresse par laquelle on l'a joint. Deux dispositions conviennent :

- Keycloak sur un **sous-chemin du domaine de l'application** (`<PUBLIC_URL>/auth`, l'émetteur est alors `<PUBLIC_URL>/auth/realms/<realm>`) ;
- Keycloak sur un **hôte à part** (`https://auth.exemple.org/realms/<realm>`).

> **Choisissez l'émetteur une fois pour toutes.** Le compte de l'application est lié au couple émetteur + sujet : si l'adresse change, plus personne ne se connecte, administrateurs compris. Le changement passe par la procédure [Changer l'URL du fournisseur](oidc.md#changer-lurl-du-fournisseur).

Dans les réglages du realm :

- laissez l'**inscription libre fermée** (User registration désactivée) : les comptes se créent par un administrateur ;
- activez la **protection contre la force brute** (Realm settings › Security defenses › Brute force detection).

## Déclarer le client `planning-app`

Dans **Clients**, créez un client OpenID Connect nommé `planning-app` (la valeur par défaut de `OIDC_CLIENT_ID`) :

| Réglage | Valeur |
| --- | --- |
| Client authentication | activée (client **confidentiel**) |
| Flux | flux standard (Standard flow) seul |
| PKCE | méthode `S256` (Proof Key for Code Exchange Code Challenge Method) |
| Valid redirect URIs | `<PUBLIC_URL>/api/auth/oidc/login`, exacte, sans joker |
| Valid post logout redirect URIs | `<PUBLIC_URL>/login`, exacte, sans joker |

Les deux adresses sont exactes parce que le `redirect_uri` envoyé suit l'en-tête `Host` de la requête : un joker laisserait un hôte inattendu recevoir le code d'autorisation.

Dans l'onglet **Credentials**, posez un secret d'**au moins 32 caractères** (par exemple `openssl rand -base64 48`) : ce sera `OIDC_CLIENT_SECRET`, et le démarrage est refusé en dessous, l'application chiffrant l'état PKCE avec lui. Le client doit disposer des scopes `profile` et `email` (ce sont ceux que l'application demande par défaut, `OIDC_SCOPES`).

## Ouvrir l'assistant IA (MCP) en OAuth

Cette étape n'est utile que si vous voulez qu'un assistant (Claude, Le Chat) se connecte à l'instance par OAuth, sans clé d'API. Sans elle, l'assistant garde la clé ; voir [Brancher un assistant IA sur le serveur MCP](../comprendre/mcp-connexion.md).

### L'audience `planning-mcp`

L'application n'accepte à `/mcp` que les jetons qui portent l'audience `OIDC_MCP_AUDIENCE` (`planning-mcp` par défaut) : sans ce contrôle, un jeton obtenu pour n'importe quel autre client du realm ouvrirait les outils. Faites porter cette audience par les jetons :

1. Dans **Clients**, créez un client nommé `planning-mcp`. Il ne sert à personne pour se connecter : c'est la « ressource » que les jetons désignent.
2. Dans **Client scopes**, créez un scope `planning-mcp` de type `Default`, puis, dans ses **Mappers**, ajoutez un mappeur par type **Audience** : *Included Client Audience* `planning-mcp`, ajouté à l'access token.
3. Ajoutez ce scope aux **scopes par défaut du realm** (Client scopes › type `Default`, ou Realm settings), pour que les clients enregistrés plus tard le reçoivent aussi.

### L'enregistrement dynamique des clients

Claude sur le web et Le Chat s'enregistrent eux-mêmes auprès du fournisseur (enregistrement dynamique, DCR). Keycloak le ferme par défaut, par sa politique **Trusted Hosts**. Pour l'ouvrir sans le laisser grand ouvert, passez par **Clients › Client registration › Anonymous access policies** :

- **Allowed Client Scopes** : ne gardez que les scopes utiles à un assistant, dont `planning-mcp` ;
- **Trusted Hosts** : limitez les URI de redirection aux domaines des assistants que vous utilisez (`claude.ai`, `claude.com`, `chat.mistral.ai`), et activez la correspondance obligatoire des URI du client (« Client URIs Must Match ») ;
- **Max Clients** : fixez un nombre maximal de clients enregistrés ;
- **Consent Required** : gardez le consentement, pour que la personne voie ce qu'elle autorise ;
- **offline_access** : ne l'accordez pas s'il n'est pas utile, afin qu'un assistant ne garde pas une autorisation sans limite de durée.

Vérifiez ensuite qu'un client enregistré reçoit bien l'audience : connectez l'assistant, puis décodez l'access token qu'il obtient (ou regardez l'évaluation d'un client dans **Client scopes › Evaluate**) et cherchez `planning-mcp` dans `aud`. Un jeton sans elle est refusé en `401` par l'application.

Le jeton ne vaut que pour un compte actif de l'application qui a un droit d'administrateur ou d'organisateur en vigueur ; les rôles Keycloak n'y changent rien.

## Créer les utilisateurs

Un utilisateur Keycloak par personne (**Users**) :

- cochez **Email verified** : l'application ne rattache un compte à une adresse que si le fournisseur la déclare vérifiée (`OIDC_REQUIRE_EMAIL_VERIFIED=true`, la valeur par défaut) ;
- saisissez la **même adresse** que celle du compte dans Paramètres › **Comptes** de l'application ;
- posez un mot de passe (ou laissez la personne le choisir) et, si vous le souhaitez, un second facteur.

La première connexion lie le compte au couple émetteur + sujet. **Les rôles Keycloak ne donnent aucun droit dans l'application** : les droits (`ADMIN`, `ORGANISATEUR`, `RESPONSABLE_STAND`) se donnent dans Paramètres › **Comptes**.

## Basculer sans s'enfermer dehors

Respectez cet ordre :

1. **Créez d'abord votre compte `ADMIN`** dans l'application et vérifiez qu'il se connecte en local (mot de passe et code, voir [les comptes locaux](comptes-locaux.md)).
2. **Renseignez les variables** de l'instance :

   | Variable | Valeur |
   | --- | --- |
   | `OIDC_ENABLED` | `true` |
   | `OIDC_AUTH_SERVER_URL` | l'émetteur, `https://<hôte>/realms/<realm>` |
   | `OIDC_CLIENT_ID` | `planning-app` |
   | `OIDC_CLIENT_SECRET` | le secret du client, 32 caractères au moins |
   | `OIDC_FORCE_HTTPS` | `true` derrière un proxy qui termine le TLS |
   | `OIDC_MCP_AUDIENCE` | `planning-mcp` (la valeur par défaut) |
   | `ADMIN_LOCAL_SECOURS` | absent, ou `false` |

3. **Redéployez**, puis testez une connexion par Keycloak avec votre adresse : l'administration doit s'ouvrir. Au démarrage, l'application retente la découverte du fournisseur pendant `OIDC_CONNECTION_DELAY` (30 secondes par défaut), de quoi laisser Keycloak démarrer après elle.

Les comptes locaux restent ouverts : vos autres personnes peuvent continuer à se connecter comme avant pendant la transition. Le détail du compte de secours est dans [Choisir et protéger la connexion à l'administration](securite-acces-administration.md#le-compte-de-secours--ne-jamais-senfermer-dehors).

## Prévoir les ressources

- **Mémoire.** Keycloak demande environ 0,5 Gio. Bornez son tas (par exemple `JAVA_OPTS_KC_HEAP`) et la limite mémoire de son conteneur, et faites-le céder avant l'application en cas de manque : sur un petit hôte, mieux vaut que le noyau tue Keycloak, qui redémarre, que l'application en plein calcul.
- **Base.** Donnez à Keycloak sa **propre base**, distincte de celle de l'application, et sauvegardez-la : sans elle, les utilisateurs, les secrets et les clients enregistrés disparaissent avec le serveur. La sauvegarde de l'application ne la couvre pas ([Sauvegarder et restaurer](sauvegarde-et-restauration.md)).
- **Exposition.** N'exposez pas la console d'administration sur Internet. Au proxy, seuls `/realms/<realm>/` et les ressources statiques (`/resources/`) doivent être joignables ; ni `/admin/`, ni le realm `master`.

## Un exemple complet

Voici un déploiement réel, anonymisé : Keycloak 26 sur le sous-chemin `/auth` du domaine de l'application, avec sa propre petite base PostgreSQL, derrière un reverse proxy qui termine le TLS. Le domaine est `planning.exemple.org`, les secrets sont des `<PLACEHOLDER>`. Reprenez la structure, pas les valeurs.

### Keycloak et sa base (Docker Compose)

Ce fichier compose lance Keycloak et sa base. Les commentaires disent pourquoi chaque réglage est là ; trois sont à retenir : l'adresse publique (`KC_HOSTNAME`, qui signe l'émetteur), le sous-chemin (`KC_HTTP_RELATIVE_PATH`) et les limites de mémoire, qui font perdre la page de connexion avant un calcul.

```yaml
services:
  keycloak:
    image: quay.io/keycloak/keycloak:26.8.2
    restart: unless-stopped
    # `start`, pas `start --optimized` : l'image officielle n'est construite ni
    # pour PostgreSQL ni pour /auth (options de BUILD). `start` reconstruit à
    # chaque démarrage (quelques secondes de CPU) ; --optimized exige une image
    # construite avec ces options.
    command: ["start"]
    mem_limit: 768m
    # Pas de mem_reservation, et premier tué en cas d'OOM : sur un hôte partagé
    # avec l'appli, mieux vaut perdre la page de connexion qu'un calcul.
    oom_score_adj: 500
    security_opt: ["no-new-privileges:true"]
    environment:
      KC_DB: postgres
      KC_DB_URL: jdbc:postgresql://keycloak-db:5432/keycloak
      KC_DB_USERNAME: keycloak
      KC_DB_PASSWORD: <KEYCLOAK_DB_PASSWORD>
      # Sous-chemin : sans ça, émetteur, endpoints et feuilles de style sont
      # construits depuis la racine, là où le proxy route l'appli.
      KC_HTTP_RELATIVE_PATH: /auth
      # URL PUBLIQUE avec le préfixe : c'est elle qui signe l'émetteur.
      KC_HOSTNAME: https://planning.exemple.org/auth
      # TLS terminé au reverse proxy : Keycloak parle http et lit le schéma
      # dans X-Forwarded-*.
      KC_HTTP_ENABLED: "true"
      KC_PROXY_HEADERS: xforwarded
      KC_HEALTH_ENABLED: "true"
      # Tas à 50 % du conteneur (défaut de l'image : 70 %). Attention :
      # MaxHeapFreeRatio sous 40 exige MinHeapFreeRatio ≤ lui, sinon la JVM
      # refuse de démarrer.
      JAVA_OPTS_KC_HEAP: "-XX:MaxRAMPercentage=50 -XX:InitialRAMPercentage=10 -XX:MinHeapFreeRatio=10 -XX:MaxHeapFreeRatio=30"
      KC_BOOTSTRAP_ADMIN_USERNAME: admin
      KC_BOOTSTRAP_ADMIN_PASSWORD: <KEYCLOAK_ADMIN_PASSWORD>
      TZ: Europe/Paris
    depends_on:
      keycloak-db:
        condition: service_healthy
    healthcheck:
      # Port de gestion 9000, préfixé lui aussi par /auth. Pas de curl dans
      # l'image : redirection bash.
      test: ["CMD-SHELL", "exec 3<>/dev/tcp/127.0.0.1/9000 && echo -e 'GET /auth/health/ready HTTP/1.1\\r\\nHost: localhost\\r\\nConnection: close\\r\\n\\r\\n' >&3 && grep -q '\"UP\"' <&3"]
      interval: 15s
      timeout: 5s
      retries: 20
      start_period: 120s
    networks: [keycloak-internal, proxy]

  keycloak-db:
    image: postgres:19
    restart: unless-stopped
    mem_limit: 256m
    mem_reservation: 64m
    stop_grace_period: 60s
    security_opt: ["no-new-privileges:true"]
    environment:
      POSTGRES_DB: keycloak
      POSTGRES_USER: keycloak
      POSTGRES_PASSWORD: <KEYCLOAK_DB_PASSWORD>
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U keycloak -d keycloak"]
      interval: 5s
      timeout: 5s
      retries: 12
    volumes:
      - keycloak_data:/var/lib/postgresql
    networks: [keycloak-internal]   # jamais sur le réseau du proxy

networks:
  keycloak-internal:
    internal: true                  # base joignable de Keycloak seul
  proxy:
    external: true                  # celui du reverse proxy
volumes:
  keycloak_data:
```

- L'application ne partage aucun réseau avec Keycloak : elle le joint par son adresse publique, la même que celle du navigateur. Sinon l'émetteur diffère et les jetons sont refusés.
- La base de Keycloak est séparée de celle de l'application (environ 40 à 80 Mio). **Sauvegardez-la** : les mots de passe et les seconds facteurs n'existent que là.

### Les variables de l'application

Une fois le realm créé, l'application n'a besoin que de ces variables. L'émetteur est l'URL publique du realm, sous-chemin compris.

```dotenv
OIDC_ENABLED=true
OIDC_AUTH_SERVER_URL=https://planning.exemple.org/auth/realms/planning
OIDC_CLIENT_ID=planning-app
OIDC_CLIENT_SECRET=<SECRET_CLIENT_48_CARACTERES>
OIDC_MCP_AUDIENCE=planning-mcp
OIDC_FORCE_HTTPS=true
ADMIN_LOCAL_SECOURS=false
```

Le secret fait au moins 32 caractères (48 ici, générés par `openssl rand -hex 24`) : l'application refuse de démarrer en dessous. Elle ne contrôle pas `OIDC_AUTH_SERVER_URL` elle-même : avec `OIDC_ENABLED=true`, c'est la découverte du fournisseur, retentée pendant `OIDC_CONNECTION_DELAY`, qui échoue si l'adresse est vide ou fausse. OIDC éteint, n'écrivez que `OIDC_ENABLED=false` : les autres variables restent absentes (ou vides, comme dans `.env.prod.example`).

### Le reverse proxy

Deux familles d'adresses. Les premières sont **publiques**, sans authentification du proxy ni géo-filtrage : les clients MCP hébergés appellent depuis l'étranger, et l'application elle-même interroge la découverte au démarrage.

- `/auth/realms/planning/*` : découverte, clés (JWKS), autorisation, jeton, déconnexion, enregistrement dynamique ;
- `/auth/resources/*` : le CSS et le JavaScript de la page de connexion.

Les secondes ne sont **jamais publiques** : derrière l'authentification du proxy, un VPN, ou fermées.

- `/auth/admin/*` : la console et l'API d'administration ;
- `/auth/realms/master/*` : la connexion de l'administrateur ;
- tout le reste de `/auth`.

Le port 9000 (santé, métriques) n'est jamais publié. Tout ce qui n'est pas sous `/auth` va à l'application, y compris `/.well-known/oauth-protected-resource`, par où un assistant découvre où ouvrir sa connexion.

Avec nginx, chaque `location` envoie vers Keycloak, et `keycloak_proxy.conf` transmet l'hôte et le schéma d'origine, que Keycloak lit dans `X-Forwarded-*` :

```nginx
location ^~ /auth/realms/planning/ { proxy_pass http://keycloak:8080; include keycloak_proxy.conf; }
location ^~ /auth/resources/       { proxy_pass http://keycloak:8080; include keycloak_proxy.conf; }
location ^~ /auth/admin/ {
    allow 192.0.2.0/24;   # réseau d'administration
    deny all;
    proxy_pass http://keycloak:8080; include keycloak_proxy.conf;
}
location ^~ /auth/realms/master/ {
    allow 192.0.2.0/24;
    deny all;
    proxy_pass http://keycloak:8080; include keycloak_proxy.conf;
}
location ^~ /auth/ { return 404; }
location / { proxy_pass http://planning-app:8080; include keycloak_proxy.conf; }

# keycloak_proxy.conf
proxy_set_header Host              $host;
proxy_set_header X-Forwarded-For   $proxy_add_x_forwarded_for;
proxy_set_header X-Forwarded-Proto $scheme;
proxy_set_header X-Forwarded-Host  $host;
proxy_set_header X-Forwarded-Port  $server_port;
proxy_buffer_size 16k;           # en-têtes de Keycloak parfois gros
proxy_buffers 8 16k;
```

Avec Caddy, le même découpage tient en un seul bloc de site :

```caddy
planning.exemple.org {
    @kc_public path /auth/realms/planning/* /auth/resources/*
    handle @kc_public { reverse_proxy keycloak:8080 }
    @kc_admin {
        path /auth/admin/* /auth/realms/master/*
        remote_ip 192.0.2.0/24
    }
    handle @kc_admin { reverse_proxy keycloak:8080 }
    handle /auth/* { respond 404 }
    handle { reverse_proxy planning-app:8080 }
}
```

### Les contrôles après déploiement

Vérifiez ces points avant d'annoncer la connexion. Les derniers ont été constatés sur le déploiement réel, une fois les hôtes de confiance posés :

- la découverte publique (`/auth/realms/planning/.well-known/openid-configuration`) répond 200, avec l'émetteur exact ;
- la console et le realm `master` répondent 401 hors du réseau d'administration ;
- Keycloak refuse en 400 une `redirect_uri` étrangère ;
- l'enregistrement anonyme répond 403 tant que la liste des hôtes de confiance est vide ;
- un enregistrement dont les redirections sont sur les trois domaines répond 201 ;
- le client ainsi créé porte `planning-mcp-audience` dans ses scopes par défaut, donc ses jetons ont `aud=planning-mcp`, et le consentement est exigé ;
- 403 pour une URI hors liste, pour une bonne URI accompagnée d'une URI hors liste, et pour `claude.ai.evil.example` ;
- 403 pour une demande d'`offline_access` (politique « Allowed Client Scopes ») ;
- 20 clients anonymes au plus.

## Plus tard : un annuaire, puis un ADFS

Le fournisseur est un point d'appui qui peut changer sans toucher aux comptes de l'application, tant que les adresses restent les mêmes :

- **Fédérer un annuaire AD ou LDAP** dans Keycloak (**User federation**) : Keycloak importe ou interroge l'annuaire et continue d'émettre les jetons, l'émetteur ne change pas. Vérifiez que l'adresse de chaque utilisateur est renseignée, et marquée vérifiée.
- **Basculer sur un ADFS du client** : l'émetteur change, donc la procédure [Changer l'URL du fournisseur](oidc.md#changer-lurl-du-fournisseur) s'applique. Un ADFS n'envoie jamais `email_verified` : posez `OIDC_REQUIRE_EMAIL_VERIFIED=false` pour lui, jamais pour un fournisseur où n'importe qui enregistre une adresse (voir [les variables](oidc.md#renseigner-les-variables)).
