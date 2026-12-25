---
ordre: 10
---

### The database separates editions, with two accounts

- **Before (6.x)**: the application connected to PostgreSQL with the account that owns the tables (`festival`, `DB_USER`, the superuser of the `postgres` image). Only the application's code stopped a query from reading or writing an edition other than its own.
- **After (7.0)**: the application connects with a **limited** account, `planning_app` by default (`DB_USER`, `DB_PASSWORD`). On each per-edition table, a row policy shows it only the edition of the request in progress; with no edition designated, a query sees nothing. The owner (`DB_OWNER_USER`, `DB_OWNER_PASSWORD`, two **new, mandatory** variables) is now only used for the migrations and the nightly backup. The application **refuses to start** if its account is a superuser, ignores the policies (`BYPASSRLS`), owns a table, or is not a member of the `planning_application` role.
- **What you do**:
  1. With the 7.0 `docker-compose.prod.yml` stack: add `DB_OWNER_PASSWORD` to `.env.prod`, with **the old value of `DB_PASSWORD`** (it is the password PostgreSQL already knows for `festival`: the compose file also passes it as `POSTGRES_PASSWORD`, which has **no effect** on an existing volume, so any other value makes `db-roles` and the application fail to authenticate at the first start), then give `DB_PASSWORD` a **new** value. The `db-roles` container creates the `planning_app` account at every start and gives it that password; nothing else to do.
  2. Without that compose file, create the two roles **before** starting 7.0, with `psql` as the owner:

     ```sql
     CREATE ROLE planning_application NOLOGIN;
     CREATE ROLE planning_app LOGIN PASSWORD '…' IN ROLE planning_application;
     ```

     The migration then grants the rights to the `planning_application` role, and to it alone. Fill `DB_USER` / `DB_PASSWORD` with the new account and `DB_OWNER_USER` / `DB_OWNER_PASSWORD` with the old one.
  3. Start. If startup is refused, the message says what is missing.
  4. To go back: start the 6.x image you ran before (the return was played with 6.4.1) with `ALLOW_SCHEMA_AHEAD=true`, `DB_USER=festival` (the owner) and, in `DB_PASSWORD`, the value you had put in `DB_OWNER_PASSWORD` (the 7.0 `DB_PASSWORD` is the one of `planning_app`, which 6.x does not use). `DB_URL` does not change. 6.x does not read `DB_OWNER_USER` or `DB_OWNER_PASSWORD`, and the policies do not get in a superuser's way. The `planning_app` account and the policies stay in the database: going through 7.0 again has nothing to recreate.

  A `pg_dump` backup taken in 7.0 names these two roles: to restore it into a fresh database, create them first (the `db-roles` container does it). See [the second barrier](securite.md#la-base-refuse-aussi-de-mélanger-les-éditions).
