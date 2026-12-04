---
twin: installer/passer-a-la-5-0
---

# Moving from 4.x to 5.0

> **In short**
>
> - You move from 4.x to 5.0, which removes the old names 4.x kept for you and tightens the API contract.
> - You need to go through the last 4.x first, whose start-up log lists what 5.0 will no longer read, and make a backup.
> - The trap: a database migrated to 5.0 does not go back under a 4.x image; an instance still on 3.x moves to 4.x first.

You run a 4.x instance and want to move to 5.0. 5.0 adds no new break: it removes what 4.x kept to give you time to move to the new names, and tightens the API contract. This page says, removal by removal, what you have to do.

## Before upgrading

1. Go through the latest 4.x first and read its startup log: every old name still read leaves a warning there, and that is the list of what 5.0 will no longer read.
2. Make a [backup](sauvegarde-et-restauration.md#2-sauvegarder-à-la-main). The schema only moves forward: a database migrated to 5.0 does not go back under a 4.x image.
3. An instance still on 3.x moves to 4.x first ([Moving from 3.x to 4.0](passer-a-la-4-0.md)): 5.0 can no longer read what 3.x wrote.
4. Read the "⚠️ Attention" entry of the 5.0 release notes, then the sections below.

## What changes

Each paragraph says *before*, *after* and *what you do*.
