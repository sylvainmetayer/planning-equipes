---
ordre: 45
---

### The 3.x copies before a wipe are deleted

- **Before (4.x)**: a copy before a wipe stored by a 3.x release kept its planning in a column of its own (`plan`), next to a scenario in the 3.x format. 4.x read it on the fly as a recent file: it stayed restorable and downloadable.
- **After (5.0)**: that reading is removed, along with the reading of the 3.x format. Migration `V171` **deletes the copies stored by a 3.x release**, then the `plan` column of `sauvegarde_avant_vidage`; it writes their number to the startup log. **This is irreversible.** The copies taken under 4.x, which carry their planning as the last section of the file, are not touched. A "before restoration" copy that pointed at a deleted copy stays, without that reference.
- **What you do**: **before** upgrading, under 4.x, count these copies:

  ```sql
  SELECT edition_id, id, origine, cree_le FROM sauvegarde_avant_vidage WHERE plan IS NOT NULL ORDER BY cree_le;
  ```

  No row: nothing to do. Otherwise, for each one you still need, restore it (`POST /api/planning/sauvegardes-avant-vidage/{id}/restauration`: the state it replaces is backed up in the recent format) or download it (`GET /api/planning/sauvegardes-avant-vidage/{id}`): the file you get is a complete YAML export, its planning in the `plan:` section, to keep like the database ([the copies before a wipe](rgpd-limites-a-consigner.md#les-copies-avant-vidage)). Imported again by hand, that file restores only the scenario. The others disappear at the upgrade; note it in your record as a purge.
