# Régler les en-têtes de sécurité du navigateur et la CSP

> **En bref**
>
> - Vous savez quels en-têtes de sécurité et quelle CSP l'application envoie d'elle-même sur toute réponse.
> - Rien à poser de votre côté ; ne renseignez surtout pas `QUARKUS_HTTP_CORS_ORIGINS`, qui ouvrirait toute l'API d'administration à une origine tierce.
> - À retenir : la CSP refuse tout attribut `on*=""`, et le filtre CORS ne nomme aucune origine tierce.

L'application envoie d'elle-même des en-têtes de sécurité sur toute réponse, sans rien à poser de votre côté.

## En-têtes de sécurité navigateur

`SecurityHeadersFilter` ajoute à **toute** réponse, fichiers statiques du SPA compris :

| En-tête | Valeur | Pourquoi ici |
| --- | --- | --- |
| `Content-Security-Policy` | `planning.securite.csp` (voir ci-dessous) | Le SPA ne charge aucun script tiers hormis la balise Cloudflare Web Analytics, et seulement quand son jeton est posé : tout ce qui serait injecté est refusé à l'exécution |
| `Referrer-Policy` | `no-referrer` | Les jetons de l'espace animateur, de l'abonnement ICS **et** de l'affichage mural voyagent **dans l'URL** ; sans cet en-tête ils partiraient dans le `Referer` de chaque navigation sortante (OpenStreetMap, dépôt). Une exception pour les tuiles, plus bas |
| `X-Frame-Options` | `DENY` | Rien n'est prévu pour être encadré, et détourner un clic dans une session qui peut réécrire tout le planning n'a pas de contrepartie |
| `Cross-Origin-Opener-Policy` | `same-origin` | Isole la fenêtre de tout `window.opener` ouvert depuis un autre site |
| `X-Content-Type-Options` | `nosniff` | Les exports (PDF, ICS, SQL, CSV) sont servis avec leur type |
| `Permissions-Policy` | `geolocation=(), camera=(), microphone=(), payment=()` | Aucune de ces API n'est utilisée |
| `Strict-Transport-Security` | `planning.securite.hsts`, **seulement sur une visite HTTPS** | Un an, sous-domaines compris. Absent sur la pile locale, en clair |
| `X-Robots-Tag` | `noindex, nofollow` | La seule URL qu'un robot atteint sans compte (l'espace d'un animateur) **est** son jeton d'accès. Non réglable : il n'y a pas de page à référencer |

### Ne pas être référencé, dit trois fois

`robots.txt` (recopié depuis `src/main/webui/public/`) interdit tout à tous les robots, une balise `<meta name="robots">` de `index.html` le répète dans la page, l'en-tête ci-dessus sur **chaque réponse**. Les trois ne font pas double emploi :

- le **fichier** est une consigne qu'un robot peut ignorer, et muette sur une URL déjà connue ;
- la **balise** n'existe qu'une fois la page lue comme du HTML : ni PDF exporté, ni flux ICS, ni réponse d'API ;
- l'**en-tête** est le seul qui *désindexe* une adresse déjà atteinte, le cas qui compte : un lien d'espace circule par courriel, et il suffit qu'il soit collé une fois sur une page publique.

### `script-src` interdit tout `on*=""`

Pas d'`'unsafe-inline'`, pas d'`'unsafe-hashes'` : le navigateur refuse **tout attribut `on*=""`**. Une optimisation d'Angular devient alors silencieusement destructrice : quand la CSP bloque ce gestionnaire, **la feuille reste en `print`**, rien ne lève d'erreur et tout ce que l'extraction n'a pas retenu disparaît (une police d'icônes, par exemple). `inlineCritical` est donc **désactivé**, et `scripts/check-csp-index.js` échoue le build si l'`index.html` produit contient le moindre gestionnaire inline.

Trois exceptions volontaires :

- **la CSP s'arrête au seuil de `/q/*`** : Swagger UI y sert des scripts inline que le projet ne contrôle pas ; les autres en-têtes s'y appliquent ;
- **HSTS n'est envoyé que sur une visite HTTPS** : un navigateur l'ignorerait en clair, et le poser en local épinglerait `localhost` en https ;
- **les tuiles de la carte échappent au `no-referrer`** : `tile.openstreetmap.org` [bloque le trafic sans `Referer`](https://osm.wiki/blocked) et la carte resterait grise. `MapPicker` pose `referrerPolicy: 'strict-origin-when-cross-origin'` sur sa seule couche de tuiles ; le jeton ne fuit pas, cette politique n'envoyant que l'origine.

### Une seule origine

Le filtre CORS est allumé et ne nomme **aucune** origine tierce : une requête dont l'en-tête `Origin` n'est pas l'adresse de l'application est refusée en 403, sur `/mcp`, `/api` et la connexion. Les pages de l'application passent, et un client sans `Origin` (client MCP hors navigateur, agenda abonné, `curl`) n'est pas concerné. C'est la validation d'`Origin` que la spécification MCP demande ; elle ne protège pas du *DNS rebinding*, inutile ici puisque `/mcp` exige une clé ou un jeton dans un en-tête qu'une page piégée n'a pas.

« La même origine » se lit sur le schéma et l'hôte de la requête, donc derrière le reverse proxy sur `X-Forwarded-Proto` et `Host`, dont la connexion admin dépend déjà. Un proxy qui réécrit `Host` demande `QUARKUS_HTTP_PROXY_ENABLE_FORWARDED_HOST=true` ; une instance en https sur un port autre que 443 demande en plus `X-Forwarded-Port`.

Aucune variable n'ouvre une origine tierce, exprès : ne renseignez pas `QUARKUS_HTTP_CORS_ORIGINS`, que Quarkus lit seul, car l'ouvrir pour un client MCP dans un navigateur l'ouvrirait à toute l'API d'administration. `QUARKUS_HTTP_CORS_ENABLED=false` éteint le filtre et rend le comportement de la 4.0.0, le temps de corriger un proxy qui ne transmet pas ces en-têtes.

### Le service worker des notifications

Un seul fichier de l'application, `/sw.js`, est un service worker : il reçoit une notification push, l'affiche, et un toucher dessus ouvre l'espace. Il n'a **aucun gestionnaire `fetch`, aucun cache et aucun mode hors ligne**, et n'est enregistré que sur le geste d'une personne qui active les notifications depuis son espace, sur la portée `/animateur/`. La CSP par défaut le permet sans rien élargir (`worker-src 'self' blob:`, `default-src 'self'` pour le manifeste du raccourci et les icônes). Le fichier est servi comme `index.html`, revalidé à chaque visite, pour qu'un correctif l'atteigne aussitôt.

### Réglage

| Variable | Défaut | Usage |
| --- | --- | --- |
| `CSP` | politique ci-dessus | Politique complète. **Vide = en-tête désactivé** |
| `HSTS` | `max-age=31536000; includeSubDomains` | **Vide = en-tête désactivé**. N'ajoutez `preload` qu'après avoir décidé que le domaine ne resservira jamais en clair : irréversible à l'échelle du navigateur |

La CSP par défaut ne nomme que ce que l'application contacte d'elle-même :

| Directive | Origines tierces | Quand |
| --- | --- | --- |
| `script-src` | `https://static.cloudflareinsights.com` | seulement si `CLOUDFLARE_WEB_ANALYTICS_TOKEN` est posé |
| `connect-src` | `https://cloudflareinsights.com` | seulement si `CLOUDFLARE_WEB_ANALYTICS_TOKEN` est posé |
| `connect-src` | l'origine de `SENTRY_DSN` (`https://bugsink.exemple.org`) | seulement si `SENTRY_DSN` est posé |
| `connect-src` | `https://api.github.com` | toujours : l'indication « nouvelle version disponible », demandée une fois la session d'administration confirmée ([`versioning.md`](versioning.md)) |
| `img-src` | `https:` | toujours : tuiles OpenStreetMap et logo de `BRANDING_IMAGES` (clé `logo`), propres à chaque déploiement |

L'application ajoute les origines Cloudflare et Sentry au démarrage, d'après ces variables, y compris à une `CSP` que vous écrivez vous-même, dans les directives `script-src` et `connect-src` qu'elle porte (une politique sans ces directives reste telle quelle). Pour éteindre la vérification de nouvelle version, retirez `https://api.github.com` de `connect-src`. `style-src` garde `'unsafe-inline'` : Angular Material écrit ses styles dans la page.

## Mise en cache des pages

Le navigateur doit redemander la page d'entrée à chaque visite : elle désigne les fichiers de la version en place. `index.html` (à la racine comme sur chaque adresse de l'interface) et les fichiers sous un nom fixe (catalogues de traduction, polices, favicon, `robots.txt`) partent en `Cache-Control: no-cache` : le navigateur garde sa copie et la revalide, une requête répondue `304` tant que rien n'a changé. Les fichiers dont le nom porte une empreinte (`main-*.js`, `chunk-*.js`) gardent leur cache long.

Sans cela, une mise à jour, correctif de sécurité compris, peut laisser l'ancienne interface en place jusqu'à un jour chez un visiteur déjà venu. Si votre reverse proxy ajoute ses propres en-têtes de cache, laissez-lui ceux de l'application sur ces adresses.
