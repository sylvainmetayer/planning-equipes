---
twin: installer/mettre-a-jour
---

# Upgrade to a new version

> **In short**
>
> - You move to a newer version without breaking open browsers or the database, and you know how to unblock an interrupted migration.
> - You need a backup made beforehand, and the named version to deploy in `APP_VERSION` (never `:main` or `:latest`).
> - To remember: the schema only moves forward; going back to the previous image is not enough to go back.

You move the instance to a newer version without breaking open browsers or the database, and you know how to go back or unblock an interrupted migration. Before you start, make a [backup](sauvegarde-et-restauration.md#2-sauvegarder-à-la-main): the schema only moves forward, and going back to the previous image is not enough to go back.

## Know that a newer version exists

On a build **placed on a tag**, the administration toolbar shows, next to the bell, an icon whose tooltip names the latest published release when it is newer than the one running; clicking opens its release notes. It is the browser of a **signed-in** administrator (session confirmed on `/api/auth/me` before any outgoing call) that queries GitHub's public API (`/releases/latest`, once per page load), never the server, which may be deployed with no outgoing network. A build on a SHA queries nothing. GitHub unreachable, quota exhausted or unexpected answer: the icon stays absent, with no message. If you name endpoints in `CSP` ([the browser headers](securite-navigateur.md)), leave `https://api.github.com` there to keep it, or omit it to disable it. What each number promises is in [version numbers](versioning.md).

## 1. Choose the version to deploy

A production deployment references a **named version** (`1.2.0`), never `:main` or `:latest`, through the `APP_VERSION` variable of `.env.prod`. The version is also read in `GET /api/config` (`version` field: `X.Y.Z` on a release image, the short SHA on an acceptance image, `999-SNAPSHOT` locally). Read the release notes before upgrading: the "⚠️ Attention" entry flags what needs action from you, such as a new legal constraint that may make a schedule that used to pass unsatisfiable, or a value to convert by hand.

## 2. Deploy

1. Set `APP_VERSION` to the new version in `.env.prod`.
2. Pull the image and recreate the stack:

   ```bash
   docker compose -f docker-compose.prod.yml --env-file .env.prod up -d
   ```

3. Check: `scripts/verifier-deploiement.sh https://<domain>` compares the exposed version with `APP_VERSION`, together with availability and the legal notices ([the script](installation.md#mettre-la-pile-en-route)).

Every successful start of a version **other** than the previous one is recorded in the database (`version_applicative`: version, first start, last migration at that time; under `ALLOW_SCHEMA_AHEAD`, the last migration that version knows, so it does not pass for the one that migrated the database).

## 3. Redeploy without breaking open browsers

Nothing to clear or to ask users: after an upgrade, the application reloads its files by itself, on the next visit or at the first click of a tab left open. The mechanism, useful only to diagnose a blank screen, is in [The Angular frontend](../comprendre/frontend.md#redéployer-sans-casser-les-navigateurs-ouverts).

## 4. Upgrades that need an action

- **`V126` and the time zone**: the migration converts five zone-less timestamps to `timestamptz`, reading them in the instance's zone at migration time. It must be the one the rows were written under (the JVM's zone, `TZ`): under another, these dates shift. The repeated hour of the change to winter time is ambiguous in every case. The migration refuses to start, naming the table, if rows point at a timeslot of another edition: this is a data incident to examine, never repaired automatically.
- **The weight scale**: `V108` multiplies by five the weights of each edition, the importance of a rule reading weak 1, normal 5, strong 25 ([decision 0057](repo:docs/decisions/0057-importance-d-une-regle-en-trois-positions.md)). It only rewrites the database: what carries a weight elsewhere keeps the old scale, and the rule would weigh five times less than the others. A `planning.constraint-weights.<rule>` override is multiplied by five, or removed if it repeated the old default `1`; an SQL export of the application taken before the upgrade is corrected (`ponderation_contrainte` weights × 5) before being imported, or the importances are set again on the Planning rules screen; a scenario file written before has its `contraintes.poids` × 5 ([format](../comprendre/scenario-yaml.md)). A `pg_dump` restored by `scripts/restaurer.sh` is not concerned: the application replays `V108` at startup.
- **The legal notices and the active edition**: a public instance (`PUBLIC_INSTANCE=true`) in service that never filled in its legal notices does not restart, and any other warns ([fill them in](mentions-legales.md#monter-de-version-avec-une-instance-déjà-en-service)). With `V118`, the active edition is chosen automatically ([automatic sends](envois-automatiques.md#2-activer-lédition-qui-doit-écrire)).
- **4.0.1 and the origin of requests**: a browser request whose `Origin` header is not the application's address is refused with 403. Your reverse proxy must pass the visitor's `Host` header and `X-Forwarded-Proto`, otherwise screens display but every save fails with 403. Fix the proxy ([a single origin](securite-navigateur.md#une-seule-origine)), or set `QUARKUS_HTTP_CORS_ENABLED=false` while you do.
- **`V186` and the collation of identifiers**: identifier columns (every key) move to `COLLATE "C"`, compared byte by byte rather than by the locale of the `postgres:` image; labels (names, first names) keep the database's and their alphabetical order. No table is rewritten, but every index carrying a key is rebuilt, and the application does not answer until it is done: under a second (0.6 to 0.8 s measured, 42,730 seats) on a database the size of the `extreme-09` scenario (1,000 staff members, 400 stands, 120 days). The time grows with the database: upgrade outside an event, after a backup. Nothing else is required of you: a future image built on another glibc no longer touches the order of keys. Only the label indexes still depend on it; after a major glibc version change of the `postgres:` image, a `REINDEX DATABASE festival;` puts them right. **A fresh install** creates its database off glibc (`POSTGRES_INITDB_ARGS: --locale-provider=builtin --builtin-locale=C.UTF-8` in the Compose files provided): nothing to redo after an image change. The variable is only read when the volume is created; an existing database keeps its locale, and only its label indexes are left to rebuild (`REINDEX DATABASE`) if the image's glibc changes.

## The PostgreSQL version

The `postgres:` image of `docker-compose.prod.yml` and the `pg_dump` client of the application image are at **version 19** and always move together: a `pg_dump` older than the server refuses to run ("server version mismatch") and the nightly backup would fail without the application stopping. At startup, Flyway writes "Using PostgreSQL 19.0 which is newer than the version Flyway has been verified with (18)": an expected warning with no effect.

## Unblock an interrupted migration

A startup cut in the middle of a migration leaves a failed row in Flyway's history, and every following migration refuses to start. `FLYWAY_REPAIR_AT_START=true` removes that row at the next start. **Set it back to `false` once the instance is up**: at `true`, the repair also realigns the history's checksums on the shipped files, and a migration modified afterwards would pass without a word. It does **not** touch successful migrations the image does not know: a database ahead of the binary is not an interrupted migration, and on such a database the repair is even **refused** (message of the next section), because it would erase the interrupted migration of a newer version.

## A database ahead of the image

**An older image refuses to start on a newer database.** At startup, the application compares the database's Flyway history with its embedded migrations; if the database carries one the binary does not know, it **stops** with a message naming its version, the last migration it knows, the last one applied and the version that applied it (`docker compose -f docker-compose.prod.yml --env-file .env.prod logs app`). Two ways out, and neither is to touch the schema by hand:

| Way out | When |
| --- | --- |
| Redeploy the version that migrated the database (`APP_VERSION`) | the ordinary case: the rollback was a mistake, or the expected fix exists in an at least as recent version |
| Restore a backup from before the upgrade, with `scripts/restaurer.sh` ([the procedure](sauvegarde-et-restauration.md#3-restaurer)) | you really need the old version, at the cost of the writes made since the upgrade. The script warns when the dump is newer than the image |

`ALLOW_SCHEMA_AHEAD=true` forces the start, with a `WARN` in the log and to Sentry, for whoever knows the migration ahead is additive and the old code supports it; the readiness probe then no longer counts the failed migrations of the newer version, otherwise the instance would never be ready. **Set it back to `false` afterwards**: at `true`, it would silently let the next rollback through, the one nobody checked. The check rests on migrations, never on the version number: a local `999-SNAPSHOT` build on a copy of the production database follows the same rule. The *Debug* page lists the versions that opened the database, with the last migration applied at their first start.

![The Debug page: version, migrations and versions that opened the database](/images/fr/docs/debug.webp "The Debug page")
