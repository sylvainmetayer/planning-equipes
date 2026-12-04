---
twin: installer/passer-a-la-4-0
---

# Moving from 3.x to 4.0

> **In short**
>
> - You move from 3.x to 4.0: the page says, change by change, what 4.0.0 breaks and what you have to do.
> - You need to stay on the last 3.x, read its release notes and make a backup.
> - The trap: the schema only moves forward; a database migrated to 4.0 does not go back under a 3.x image.

You run a 3.x instance and want to move to 4.0. This page says, change by change, what 4.0.0 breaks compared with 3.5 and what you have to do.

## Where things stand

- **4.0.0** is published, and **5.0.0** after it: to go further up, [move from 4.x to 5.0](passer-a-la-5-0.md). The `3.x` line no longer receives fixes.
- Only the current version is fixed: see [the maintenance policy](versioning.md#combien-de-temps-une-ligne-est-corrigée).

## Before upgrading

1. Stay on the latest 3.x and read its release notes: a 3.x release may already warn about what 4.0 removes.
2. Make a [backup](sauvegarde-et-restauration.md#2-sauvegarder-à-la-main). The schema only moves forward: a database migrated to 4.0 does not go back under a 3.x image.
3. Read the "⚠️ Attention" entry of the 4.0 release notes, then the sections below.

## What changes

Each paragraph says *before*, *after* and *what you do*.
