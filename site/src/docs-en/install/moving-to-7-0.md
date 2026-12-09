---
twin: installer/passer-a-la-7-0
---

# Moving from 6.x to 7.0

> **In short**
>
> - You move from 6.x to 7.0, which separates two database accounts: a limited one for the application, the owner for the migrations and the backup.
> - You need a backup before upgrading, 6.3 already installed, and a `planning_app` account to create in PostgreSQL.
> - The trap: without that account, 7.0 refuses to start; it never falls back on the old one.

You run a 6.x instance and want to move to 7.0. 7.0 adds a second barrier between editions, inside PostgreSQL itself. This page says what you have to do.

## Before upgrading

1. Make a [backup](sauvegarde-et-restauration.md#2-sauvegarder-à-la-main). The schema only moves forward: a database migrated to 7.0 does not go back under a 6.x image without `ALLOW_SCHEMA_AHEAD=true`.
2. An instance still on 5.x moves to 6.x first ([Moving from 5.x to 6.0](passer-a-la-6-0.md)), then to 6.3: it is the last version that accepts the old configuration.
3. Read the "⚠️ Attention" entry of the 7.0 release notes, then the section below.

## What changes

Each paragraph says *before*, *after* and *what you do*.
