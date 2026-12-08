---
twin: comprendre/api-conventions
---

# API conventions: edition, authentication, errors

> **In short**
>
> - What holds for every API call: how a client names its edition (`X-Edition-Id`), how it authenticates, how to read a refusal (the status, then the `code`) and what the contract says about a present, null or absent field.
> - Read it before writing a client or a route: the generated specification is authoritative for shape, the API pages carry only invariants and traps.
> - Trap: the status is not enough for a `409`, read `code` (`MODIFICATION_CONCURRENTE`, `REFERENTIEL_FIGE`, `EDITION_INACTIVE`…); an unauthenticated call answers `401`, never a redirect.

You will learn how a client designates the edition it works in, how it authenticates (session, public tokens), and how to read the server's refusals: the HTTP status, then the `code` that tells apart two `409`s of the same status. What holds for every call is here; the list of routes and schemas is in the generated specification.

Everything is under `/api`, in JSON. The specification is authoritative for the shape: [`openapi.json`](repo:docs/schema/openapi.json) in the repository, `/q/openapi` on a running instance, `/q/swagger-ui` to explore it. The API pages of this part carry only what a schema cannot say: invariants, business trade-offs, traps. The MCP server has its own door, presented in [the MCP connection](mcp-connexion.md).

## The edition, designated on every request

The reference data is partitioned by edition ("Year 2025", "Year 2026"), and nothing flows from one to the other ([ADR 0001](repo:docs/decisions/0001-cloisonnement-par-edition.md), [partitioning](cloisonnement-par-edition.md)). The client names the edition with the `X-Edition-Id` header, on all endpoints except those that work in no edition (`/api/editions`, `/api/config`, `/api/auth/*`) and the SQL dump (`/api/database/*`, test tooling), which ignores the header and carries all editions. Two tabs can therefore work on two editions at once: the designation lives in the request, never in a global state.

| Situation | Response |
| --- | --- |
| Header absent | `400`, code `EDITION_REQUISE` |
| Header naming a deleted or unknown edition | `400`, code `EDITION_INCONNUE` |
| Action that leaves the instance (publish, send an e-mail, open the staff espace, the ICS feed or the wall display) on an inactive edition | `409`, code `EDITION_INACTIVE` |

There is no fallback to a "default edition": the frontend answers the refusal by making the user choose the edition before displaying anything. Only one edition is **active** (`active` field of `GET /api/editions`, [ADR 0072](repo:docs/decisions/0072-une-seule-edition-active.md)). `PUT /api/editions/{id}/active` and `DELETE /api/editions/{id}/active` activate or deactivate it, and `GET /api/editions/{id}/activation` first says what the switch closes.

The "one solver at a time" lock stays **global to the instance**, whatever the edition ([the solve](api-calcul.md)).

The SQL dump is not a database backup. It restores the tables that describe the dataset, and nine tables deliberately stay out: the clock, the backup settings, espace access and sessions, the job queue, the action journal, among others. The journal is excluded for a reason of its own: a dump deletes what it carries, and including it would wipe the local journal at every import. The copy that covers everything is the nightly `pg_dump` ([ADR 0015](repo:docs/decisions/0015-sauvegarde-par-pg-dump-restauration-hors-application.md)).

## What the contract says about a field: present, null, absent

The contract says two things about each field, and a generated client relies on them: whether it is always there, and whether it may hold `null`. Jackson writes every property of a type, `null` included, so a response field is present by construction. The rule is written once, in [`PresentUnlessDeclared`](repo:src/main/java/dev/sylvain/planning/api/PresentUnlessDeclared.java), a filter applied to the contract when the build produces it: every property of a schema that is only ever a response is `required`. What is left to the Java type is what no rule can know.

| What the server does | What the field carries | What the contract says |
| --- | --- | --- |
| Always writes a value | Nothing | `required`, plain type |
| Sometimes writes `null` | `@Schema(nullable = true)` | `required`, type that admits `null` |
| Leaves the key out when it has no value (`@JsonInclude(NON_NULL)`) | The `x-absent-when-null` extension | Optional, never `null` |

A schema a request body reaches, alone or also returned, keeps `required` as "the server refuses the request without this field", which only its `@Schema(requiredProperties = …)` can say. A type read and written under one schema (`Animateur`, `Stand`) therefore declares less than what a response always carries: loose, never false. A row another row carries reduced to its id (the staff members and the stand of an exception) is described as a reference, `IdReference`, instead of making the fields of `Animateur` nullable. No `@NotNull` is added for the sake of the description: it must not start refusing requests.

Three nets hold the rule:

- [`NullabilityContractStructuralTest`](repo:src/test/java/dev/sylvain/planning/api/NullabilityContractStructuralTest.java) reads what the Java type gives away, without starting the application: a boxed value (`Long`, `Boolean`) or an `Optional` is declared nullable or argued never null, a primitive never is, a key left out carries the extension;
- [`ContractNullabilityCheck`](repo:src/test/java/dev/sylvain/planning/testing/ContractNullabilityCheck.java) confronts every JSON response of every test that starts the application with the contract: a forbidden `null` or a missing key fails the call that received it, with the place in the body. It is the net for what no type tells, a string or a date that is sometimes missing: a nullable field therefore needs a test that receives it as `null`;
- `npm run api-types-check` holds `models.ts` to the same two facts: a field the contract calls nullable admits `null` on the frontend side, a field left out is optional there.

`-Dcontract.nullability.report=<file>` replaces the failure with a line appended to the file, to survey every breach of a run instead of stopping at the first one of each test.

## Reading a refusal

A deliberate refusal is a `BusinessError` (a sealed hierarchy) that [`BusinessErrorMapper`](repo:src/main/java/dev/sylvain/planning/api/BusinessErrorMapper.java) turns into a response, once for all routes. The body is `{ "message": "…" }`, a sentence written for the person, which the frontend displays as is. An ordinary exception (an `IllegalArgumentException` thrown by a library, or by accident) does not go through there: it stays a `500` and triggers the alert. That is what distinguishes "refused on purpose" from "broken".

| Status | Case | Body |
| --- | --- | --- |
| `400` | malformed request, business rule broken, body field that names nothing | `message` |
| `404` | path segment that names nothing | `message` |
| `409` | state that refuses the request (e.g. a busy solver, a publication with no recipient) | `message` |
| `409` | write based on a stale read: `code: "MODIFICATION_CONCURRENTE"` | `message`, `code`, `modifieLe` (the real date of the last write, to send back to overwrite knowingly) |
| `409` | reference data family frozen by the phase of the edition: `code: "REFERENTIEL_FIGE"` | `message`, `code`, `familles` |
| `400` / `409` | edition refusal, see above | `message`, `code` |
| `409` | session too old for a sensitive action: `RECONNEXION_REQUISE_<mode>` | `code`, `mode`, `message` |
| `429` | too many attempts (sign-in, access codes) | `Retry-After` header |
| `400` / `429` / `500` | refusal of the espace access code, which the screen words itself: `code` `ESPACE_*` (no address, wrong code, expired, too many requests, sending failed) | `message`, `code` |

Three consequences for a client:

- **the status is not enough for a `409`**. You must read `code` (`MODIFICATION_CONCURRENTE` calls for "reload or overwrite", `REFERENTIEL_FIGE` calls for "change the phase or unblock the structure"), and, for a refusal to start a solve, the shape of the body ([the solve](api-calcul.md#un-seul-calcul-à-la-fois));
- **the variant is chosen by where the identifier came from**: a path segment that designates nothing is a `404`, a body field that designates nothing is a `400`;
- **a write that a running solve would undo is refused with `409`** with the job at issue in the body, by the service itself: a REST route and an MCP tool meet the same refusal.
- **the contract declares `400`, `401`, `403`, `404` and `409` on every operation**, through a build filter ([`RefusalsDeclared`](repo:src/main/java/dev/sylvain/planning/api/RefusalsDeclared.java)): none of these refusals belongs to one family of routes, and a generated client never meets a status it was not told about. A method a known path does not serve answers `405` with the `Allow` header, and `OPTIONS` names the methods of that path, not those of the whole resource.

Almost the whole API requires a session; an unauthenticated call answers **`401`, never an HTML redirect**. The scope depends on the session's role:

| Prefix | Who opens it |
| --- | --- |
| `/api/*` | the `admin` and `organisateur` roles (the organiser sees only their editions); routes that set something for the whole instance are reserved to `admin` (`@InstanceOnly` annotation) |
| `/api/responsable/*` | the `responsable_stand` role, and this prefix only |
| `/api/rh/*` | the `rh` and `admin` roles, the edition being named in the path |
| `/mcp` | the MCP key or an OAuth sign-in, see [the MCP connection](mcp-connexion.md) |

Accounts, roles and rights are presented in [accounts, roles and access](acces-et-comptes.md). The public exceptions are deliberate and listed one by one in `application.properties`:

- the staff espace, `/api/espace-animateur/*`: the URL token is the key, and it resolves the edition itself;
- the ICS subscription, `/api/abonnements/*`, and the wall display, `/api/mural/*`: each has its dedicated token and opens only a read ([the event day and staff page](api-jour-j-et-animateurs.md));
- the session routes (`/api/auth/me`, `/api/auth/connexion`, `/api/auth/mot-de-passe`, `/api/auth/logout`), `/api/config`, `/api/branding` and `/api/mentions-legales`, which the frontend reads before it starts, sign-in page included.

![Coordinator sign-in through the built-in form](repo:docs/diagrammes/authentification.svg)

<sub>Source: [`diagrammes/authentification.puml`](repo:docs/diagrammes/authentification.puml).</sub>

The `/j_security_check` form answers `429` after five failures from the same address, including with the right password ([security](../installer/securite.md)). Sign-in through an OIDC provider and local accounts are described in [OIDC sign-in](../installer/oidc.md) and [local accounts](../installer/comptes-locaux.md).

### The MCP key

`POST /api/mcp/cle` reveals the configured key and `POST /api/mcp/cle/rotation` generates a new one, shown only once, the old one remaining valid for `recouvrementMinutes` (zero: it stops at once). Both require a recent sign-in (`AUTH_RECENT_WINDOW`, ten minutes by default): a key gives full write access and outlives the session it was copied from, so revealing it must be tied to someone present at the keyboard. A session that is too old receives the `409 RECONNEXION_REQUISE_<mode>` of the table, where `mode` says by which route to sign in again. A generated key is never read back: only its fingerprint is kept, and `POST /api/mcp/cle` then answers `409`. The context is in [ADR 0097](repo:docs/decisions/0097-mcp-par-oauth-et-rotation-de-la-cle.md).

`GET /api/mcp/prompts` serves the prompts the MCP server announces (name, description, text), so that the MCP screen can offer them to clients that cannot fetch them. It reads them instead of copying them.

A key is used in the `X-Api-Key` header of any `/api` route its role opens, with `X-Edition-Id` like an account. A Reader key gets the answers of the Reader right (`403` on every write, calculation included), an organiser key those of an organiser of its editions; an edition outside its scope is `EDITION_INCONNUE`. An unknown, expired or revoked key gets the `401` of a request with no key, never a reason. Beyond the key's ceiling (`API_KEYS_MAX_REQUESTS` per window), `429` with `Retry-After`. The context is in [ADR 0136](repo:docs/decisions/0136-cles-d-api-nommees-et-pas-un-mode-en-tete.md).

Quarkus builds the sign-in redirect as an absolute URL, from the scheme of the request received. Behind a proxy that terminates TLS, that request arrives in clear: without precautions, the redirect goes out as `http://`, which the browser refuses from an `https` page, and signing in is impossible.

`PROXY_ADDRESS_FORWARDING` (enabled by default) makes the `X-Forwarded-*` headers apply: scheme, host and encryption match what the visitor asked for, and the session cookie is marked `Secure`. With no proxy upstream, nothing changes. Two additions:

- `QUARKUS_HTTP_PROXY_TRUSTED_PROXIES`, to be set as soon as the origin is reachable without going through the proxy: otherwise any client announces the scheme and address of its choice;
- `QUARKUS_HTTP_PROXY_ENABLE_FORWARDED_HOST` if the proxy rewrites `Host`.

### Named API keys

`GET /api/cles-api` lists the keys (never a value: the prefix, the name, the role, the editions, the dates of creation, last use, last refusal and expiry, the state), `POST /api/cles-api` creates one and `POST /api/cles-api/{id}/rotation` renews its value; `DELETE /api/cles-api/{id}` revokes it, the row staying in the list. These routes are reserved to administrators (`@InstanceOnly`): a key reaches none of them. Creating and renewing require a recent sign-in, with the MCP key's `409 RECONNEXION_REQUISE_<mode>`, and are the only answers carrying the value (`valeur`), once.
