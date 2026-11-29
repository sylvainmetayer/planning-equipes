---
ordre: 150
---

### The copy before a wipe becomes a YAML export

- **After (4.0)**: the copy is **a single YAML export** whose last section, `plan:`, carries the seats and locks; restoring is the normal import of that file, which puts the planning back ([ADR 0112](repo:docs/decisions/0112-la-copie-avant-vidage-est-un-export-yaml-avec-son-plan.md)). Migration `V147` only makes the `plan` column optional: **no row is copied, rewritten or deleted**. The 3.x copies stay restorable and downloadable, their column being read as the `plan:` section. The file of a recent copy remains a valid v3 scenario; imported by hand, it restores only the scenario (`plan:` is ignored with a warning), only the restoration puts the planning back. Rights (administrator only) and duration (the edition's, no purge) do not change.
- **What you do**: your record of processing ("scenario and planning by identifiers") stays accurate; add that the file is a complete YAML export, to keep like the database ([the copies before a wipe](rgpd-limites-a-consigner.md#les-copies-avant-vidage)). Reading the old column is removed in 5.0: before then, restore or delete the 3.x copies you still need.
