---
twin: installer/keycloak
---
# Connect Keycloak

You declare the application in Keycloak, the provider we recommend to start with: a dedicated realm, a confidential client, the audience that lets an AI assistant connect over OAuth, the users, then the variables and the switchover order that keep you from locking yourself out. The principles (what the provider does, what the application does) are in [sign-in through an identity provider](oidc.md); this guide is the step-by-step implementation for Keycloak.

## Create the realm

Create a realm reserved for the application (**Realm settings**), separate from Keycloak's `master` realm.

The **issuer** is the public URL of the realm, in the form `https://<host>/realms/<realm>`. It is the value of `OIDC_AUTH_SERVER_URL`, and it must be **the same address** seen from the browser and from the application container: never put an internal Docker network name there, the provider signs its tokens with the address by which it was reached. Two layouts work:

- Keycloak on a **subpath of the application's domain** (`<PUBLIC_URL>/auth`, the issuer is then `<PUBLIC_URL>/auth/realms/<realm>`);
- Keycloak on a **separate host** (`https://auth.exemple.org/realms/<realm>`).

> **Choose the issuer once and for all.** The application's account is bound to the issuer + subject pair: if the address changes, nobody can sign in any more, administrators included. The change goes through the procedure [Change the provider URL](oidc.md#changer-lurl-du-fournisseur).

In the realm settings:

- leave **open registration closed** (User registration disabled): accounts are created by an administrator;
- enable **brute force protection** (Realm settings › Security defenses › Brute force detection).

## Declare the `planning-app` client

In **Clients**, create an OpenID Connect client named `planning-app` (the default value of `OIDC_CLIENT_ID`):

| Setting | Value |
| --- | --- |
| Client authentication | enabled (**confidential** client) |
| Flow | Standard flow only |
| PKCE | method `S256` (Proof Key for Code Exchange Code Challenge Method) |
| Valid redirect URIs | `<PUBLIC_URL>/api/auth/oidc/login`, exact, no wildcard |
| Valid post logout redirect URIs | `<PUBLIC_URL>/login`, exact, no wildcard |

Both addresses are exact because the `redirect_uri` sent follows the request's `Host` header: a wildcard would let an unexpected host receive the authorisation code.

In the **Credentials** tab, set a secret of **at least 32 characters** (for example `openssl rand -base64 48`): this will be `OIDC_CLIENT_SECRET`, and startup is refused below that, since the application encrypts the PKCE state with it. The client must have the `profile` and `email` scopes (these are the ones the application requests by default, `OIDC_SCOPES`).

## Open the AI assistant (MCP) over OAuth

This step is only useful if you want an assistant (Claude, Le Chat) to connect to the instance over OAuth, without an API key. Without it, the assistant keeps the key; see [Connecting an AI assistant to the MCP server](../comprendre/mcp-connexion.md).

### The `planning-mcp` audience

The application accepts at `/mcp` only tokens that carry the `OIDC_MCP_AUDIENCE` audience (`planning-mcp` by default): without this check, a token obtained for any other client of the realm would open the tools. Make the tokens carry this audience:

1. In **Clients**, create a client named `planning-mcp`. Nobody uses it to sign in: it is the "resource" that the tokens designate.
2. In **Client scopes**, create a scope `planning-mcp` of type `Default`, then, in its **Mappers**, add a mapper of type **Audience**: *Included Client Audience* `planning-mcp`, added to the access token.
3. Add this scope to the **realm's default scopes** (Client scopes › type `Default`, or Realm settings), so that clients registered later receive it too.

### Dynamic client registration

Claude on the web and Le Chat register themselves with the provider (dynamic client registration, DCR). Keycloak closes it by default, through its **Trusted Hosts** policy. To open it without leaving it wide open, go through **Clients › Client registration › Anonymous access policies**:

- **Allowed Client Scopes**: keep only the scopes useful to an assistant, including `planning-mcp`;
- **Trusted Hosts**: limit the redirect URIs to the domains of the assistants you use (`claude.ai`, `claude.com`, `chat.mistral.ai`), and enable mandatory matching of the client's URIs ("Client URIs Must Match");
- **Max Clients**: set a maximum number of registered clients;
- **Consent Required**: keep consent, so that the person sees what they are authorising;
- **offline_access**: do not grant it if it is not useful, so that an assistant does not keep an authorisation with no time limit.

Then check that a registered client does receive the audience: connect the assistant, then decode the access token it obtains (or look at a client's evaluation in **Client scopes › Evaluate**) and look for `planning-mcp` in `aud`. A token without it is refused with a `401` by the application.

The token is valid only for an active application account that has a current administrator or organiser right; Keycloak roles change nothing about it.

## Create the users

One Keycloak user per person (**Users**):

- tick **Email verified**: the application links an account to an address only if the provider declares it verified (`OIDC_REQUIRE_EMAIL_VERIFIED=true`, the default value);
- enter the **same address** as the account's in the application's Settings › **Accounts**;
- set a password (or let the person choose it) and, if you wish, a second factor.

The first sign-in binds the account to the issuer + subject pair. **Keycloak roles grant no right in the application**: the rights (`ADMIN`, `ORGANISATEUR`, `RESPONSABLE_STAND`) are given in Settings › **Accounts**.

## Switch over without locking yourself out

Follow this order:

1. **Create your `ADMIN` account first** in the application and check that it signs in locally (password and code, see [local accounts](comptes-locaux.md)).
2. **Fill in the instance variables**:

   | Variable | Value |
   | --- | --- |
   | `OIDC_ENABLED` | `true` |
   | `OIDC_AUTH_SERVER_URL` | the issuer, `https://<host>/realms/<realm>` |
   | `OIDC_CLIENT_ID` | `planning-app` |
   | `OIDC_CLIENT_SECRET` | the client's secret, at least 32 characters |
   | `OIDC_FORCE_HTTPS` | `true` behind a proxy that terminates TLS |
   | `OIDC_MCP_AUDIENCE` | `planning-mcp` (the default value) |
   | `ADMIN_LOCAL_SECOURS` | absent, or `false` |

3. **Redeploy**, then test a sign-in through Keycloak with your address: the administration must open. At startup, the application retries the provider discovery for `OIDC_CONNECTION_DELAY` (30 seconds by default), enough to let Keycloak start after it.

Local accounts stay open: your other people can keep signing in as before during the transition. The details of the emergency account are in [Choose and protect the administration sign-in](securite-acces-administration.md#le-compte-de-secours--ne-jamais-senfermer-dehors).

## Plan the resources

- **Memory.** Keycloak needs about 0.5 GiB. Bound its heap (for example `JAVA_OPTS_KC_HEAP`) and the memory limit of its container, and make it give way before the application when memory runs short: on a small host, it is better for the kernel to kill Keycloak, which restarts, than the application in the middle of a solve.
- **Database.** Give Keycloak its **own database**, separate from the application's, and back it up: without it, the users, the secrets and the registered clients disappear with the server. The application's backup does not cover it ([Back up and restore](sauvegarde-et-restauration.md)).
- **Exposure.** Do not expose the administration console on the Internet. At the proxy, only `/realms/<realm>/` and the static resources (`/resources/`) must be reachable; neither `/admin/` nor the `master` realm.

## A complete example

Here is a real deployment, anonymised: Keycloak 26 on the `/auth` subpath of the application's domain, with its own small PostgreSQL database, behind a reverse proxy that terminates TLS. The domain is `planning.exemple.org`, the secrets are `<PLACEHOLDER>`s. Reuse the structure, not the values.

### Keycloak and its database (Docker Compose)

This compose file starts Keycloak and its database. The comments say why each setting is there; three are worth remembering: the public address (`KC_HOSTNAME`, which signs the issuer), the subpath (`KC_HTTP_RELATIVE_PATH`) and the memory limits, which lose the sign-in page before a solve.

```yaml
services:
  keycloak:
    image: quay.io/keycloak/keycloak:26.8.2
    restart: unless-stopped
    # `start`, not `start --optimized`: the official image is built neither for
    # PostgreSQL nor for /auth (BUILD options). `start` rebuilds at every
    # startup (a few seconds of CPU); --optimized requires an image built with
    # these options.
    command: ["start"]
    mem_limit: 768m
    # No mem_reservation, and first to be killed on OOM: on a host shared with
    # the app, better to lose the sign-in page than a solve.
    oom_score_adj: 500
    security_opt: ["no-new-privileges:true"]
    environment:
      KC_DB: postgres
      KC_DB_URL: jdbc:postgresql://keycloak-db:5432/keycloak
      KC_DB_USERNAME: keycloak
      KC_DB_PASSWORD: <KEYCLOAK_DB_PASSWORD>
      # Subpath: without it, issuer, endpoints and stylesheets are built from
      # the root, where the proxy routes the app.
      KC_HTTP_RELATIVE_PATH: /auth
      # PUBLIC URL with the prefix: it is what signs the issuer.
      KC_HOSTNAME: https://planning.exemple.org/auth
      # TLS terminated at the reverse proxy: Keycloak speaks http and reads the
      # scheme from X-Forwarded-*.
      KC_HTTP_ENABLED: "true"
      KC_PROXY_HEADERS: xforwarded
      KC_HEALTH_ENABLED: "true"
      # Heap at 50% of the container (image default: 70%). Beware:
      # MaxHeapFreeRatio under 40 requires MinHeapFreeRatio <= it, otherwise the
      # JVM refuses to start.
      JAVA_OPTS_KC_HEAP: "-XX:MaxRAMPercentage=50 -XX:InitialRAMPercentage=10 -XX:MinHeapFreeRatio=10 -XX:MaxHeapFreeRatio=30"
      KC_BOOTSTRAP_ADMIN_USERNAME: admin
      KC_BOOTSTRAP_ADMIN_PASSWORD: <KEYCLOAK_ADMIN_PASSWORD>
      TZ: Europe/Paris
    depends_on:
      keycloak-db:
        condition: service_healthy
    healthcheck:
      # Management port 9000, also prefixed by /auth. No curl in the image:
      # bash redirection.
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
    networks: [keycloak-internal]   # never on the proxy network

networks:
  keycloak-internal:
    internal: true                  # database reachable by Keycloak alone
  proxy:
    external: true                  # the reverse proxy's network
volumes:
  keycloak_data:
```

- The application shares no network with Keycloak: it reaches it through its public address, the same as the browser's. Otherwise the issuer differs and the tokens are refused.
- Keycloak's database is separate from the application's (about 40 to 80 MiB). **Back it up**: passwords and second factors exist only there.

### The application's variables

Once the realm is created, the application needs only these variables. The issuer is the public URL of the realm, subpath included.

```dotenv
OIDC_ENABLED=true
OIDC_AUTH_SERVER_URL=https://planning.exemple.org/auth/realms/planning
OIDC_CLIENT_ID=planning-app
OIDC_CLIENT_SECRET=<SECRET_CLIENT_48_CARACTERES>
OIDC_MCP_AUDIENCE=planning-mcp
OIDC_FORCE_HTTPS=true
ADMIN_LOCAL_SECOURS=false
```

The secret is at least 32 characters (48 here, generated by `openssl rand -hex 24`): the application refuses to start below that. It does not check `OIDC_AUTH_SERVER_URL` itself: with `OIDC_ENABLED=true`, it is the provider discovery, retried for `OIDC_CONNECTION_DELAY`, that fails if the address is empty or wrong. With OIDC off, write only `OIDC_ENABLED=false`: the other variables stay absent (or empty, as in `.env.prod.example`).

### The reverse proxy

Two families of addresses. The first are **public**, with no proxy authentication or geo-filtering: hosted MCP clients call from abroad, and the application itself queries the discovery at startup.

- `/auth/realms/planning/*`: discovery, keys (JWKS), authorisation, token, logout, dynamic registration;
- `/auth/resources/*`: the CSS and JavaScript of the sign-in page.

The second are **never public**: behind the proxy's authentication, a VPN, or closed.

- `/auth/admin/*`: the console and the administration API;
- `/auth/realms/master/*`: the administrator's sign-in;
- everything else under `/auth`.

Port 9000 (health, metrics) is never published. Everything not under `/auth` goes to the application, including `/.well-known/oauth-protected-resource`, by which an assistant discovers where to open its connection.

With nginx, each `location` sends to Keycloak, and `keycloak_proxy.conf` forwards the original host and scheme, which Keycloak reads in `X-Forwarded-*`:

```nginx
location ^~ /auth/realms/planning/ { proxy_pass http://keycloak:8080; include keycloak_proxy.conf; }
location ^~ /auth/resources/       { proxy_pass http://keycloak:8080; include keycloak_proxy.conf; }
location ^~ /auth/admin/ {
    allow 192.0.2.0/24;   # administration network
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
proxy_buffer_size 16k;           # Keycloak headers are sometimes large
proxy_buffers 8 16k;
```

With Caddy, the same split fits in a single site block:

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

### Checks after deployment

Check these points before announcing the sign-in. The last ones were observed on the real deployment, once the trusted hosts were set:

- the public discovery (`/auth/realms/planning/.well-known/openid-configuration`) answers 200, with the exact issuer;
- the console and the `master` realm answer 401 outside the administration network;
- Keycloak refuses a foreign `redirect_uri` with a 400;
- anonymous registration answers 403 as long as the trusted hosts list is empty;
- a registration whose redirects are on the three domains answers 201;
- the client thus created carries `planning-mcp-audience` in its default scopes, so its tokens have `aud=planning-mcp`, and consent is required;
- 403 for a URI outside the list, for a good URI accompanied by a URI outside the list, and for `claude.ai.evil.example`;
- 403 for an `offline_access` request ("Allowed Client Scopes" policy);
- 20 anonymous clients at most.

## Later: a directory, then an ADFS

The provider is a support point that can change without touching the application's accounts, as long as the addresses stay the same:

- **Federate an AD or LDAP directory** in Keycloak (**User federation**): Keycloak imports or queries the directory and keeps issuing the tokens, the issuer does not change. Check that each user's address is filled in, and marked verified.
- **Switch to a customer's ADFS**: the issuer changes, so the procedure [Change the provider URL](oidc.md#changer-lurl-du-fournisseur) applies. An ADFS never sends `email_verified`: set `OIDC_REQUIRE_EMAIL_VERIFIED=false` for it, never for a provider where anyone can register an address (see [the variables](oidc.md#renseigner-les-variables)).
