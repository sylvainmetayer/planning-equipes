---
twin: installer/comptes-locaux
---

# Create the administration accounts

You give each administrator a named account, protected by a password and a code received by e-mail, and you keep an emergency door. Local accounts work with or without an identity provider ([sign-in through a provider](oidc.md)); the reasoning is in [ADR 0094](repo:docs/decisions/0094-comptes-locaux-par-mot-de-passe.md).

## Add an account

1. Open *Settings › Accounts* and add the account, leaving the invitation ticked.
2. The person receives a single-use link, valid 72 hours, to choose their password (twelve characters at least, hashed with bcrypt).

**The application must therefore be able to send mail** (`MAIL_*`, and `PUBLIC_URL` to write the link: outside development, with no reachable `PUBLIC_URL` the link points to `localhost`, with a warning at startup). See [Get your e-mails delivered](courriels.md). "Reset password" (same tab) and "Forgot password" (sign-in page) send a link valid one hour. The administrator never sees the link or the password.

## The second sign-in step

A **six-digit code received by mail** follows the password (ten minutes, five tries), on by default. `AUTH_LOCAL_SECONDE_ETAPE=false` switches it off: keep it for an instance with no mail, or behind an access proxy that imposes its own second factor. Local accounts stay open behind an OIDC provider. Link, challenge and code are stored only hashed, in global tables (`compte_jeton`, `compte_defi`), outside the SQL export.

## What the account protects

- **Lockout**: the form is locked by address like `admin`'s (`CONNEXION_MAX_ECHECS`), but the counter is finer. It counts per **(IP address, account) pair** at the form's threshold, per **address alone at ten times that threshold** and per **account**, all addresses together, **also at ten times that threshold**. Behind a festival's shared wifi, several people's typos do not block everybody, but one password tried on many accounts, or many passwords on one account, meet a wall (ten addresses in the same window to lock an account: fifty tries per `CONNEXION_DUREE_BLOCAGE` with default settings). A successful sign-in resets only the failures of its own pair. During a block the owner is refused too, even with the right password: the accepted price, lifted by itself when the block duration ends.
- **No hint**: a response never says whether an address has an account, and code and link requests are limited per account.
- **Sessions**: deactivating an account cuts its session at the next request, and **choosing a new password closes every session opened with the old one** (the owner is told by mail). A session whose password changed, or whose account was deactivated then reactivated, is anonymous (`401`): the session epoch (`sessions_depuis`) moves at each of these events. Every sign-in, successful or not, is in *Settings › Sign-ins* (IP address and time, never what was typed).

## Never lock yourself out

Behind an OIDC provider, the configuration's `admin` account is **closed by default**. Before connecting the provider, create your own administrator account and check that it opens the administration: otherwise, the day the provider stops answering, only the database is left. The full procedure (preparation, reopening with `ADMIN_LOCAL_SECOURS=true`, rereading the sign-in log) is in [the emergency account](securite-acces-administration.md#le-compte-de-secours--ne-jamais-senfermer-dehors). Lost password of the last administrator: same procedure.
