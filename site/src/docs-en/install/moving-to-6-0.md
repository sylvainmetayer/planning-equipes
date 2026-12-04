---
twin: installer/passer-a-la-6-0
---

# Moving from 5.x to 6.0

> **In short**
>
> - You move from 5.x to 6.0, which removes four features: the comparison of two editions, the choice of the solving engine, the message to the team and the realised against planned view.
> - You need a backup before upgrading and, if you are still on 4.x, to move to 5.x first.
> - The trap: the upgrade deletes data for good, and a database migrated to 6.0 does not go back under a 5.x image.

You run a 5.x instance and want to move to 6.0. 6.0 removes four features, so that the application stays centred on the schedule of an event, from its preparation to the event day. This page says, removal by removal, what you have to do.

## Before upgrading

1. Make a [backup](sauvegarde-et-restauration.md#2-sauvegarder-à-la-main). The upgrade deletes data for good (the sections below say which), and the schema only moves forward: a database migrated to 6.0 does not go back under a 5.x image.
2. An instance still on 4.x moves to 5.x first ([Moving from 4.x to 5.0](passer-a-la-5-0.md)).
3. Read the "⚠️ Attention" entry of the 6.0 release notes, then the sections below.

## What changes

Each paragraph says *before*, *after* and *what you do*.
