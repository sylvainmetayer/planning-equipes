---
ordre: 40
---

### The 4.0 archives are dropped

- **Before (4.x)**: the 4.0 migrations kept under an archive name what they removed from the model, for a return to 3.x on a copy of the database. The application neither read nor exported these tables; they stayed in the nightly backup.
- **After (5.0)**: migration `V171` drops them all, rows included. **This is irreversible**: the schema does not go back, and only a backup taken before the upgrade gives them back.

  | Dropped table | What it kept |
  | --- | --- |
  | `declaration_coequipier_avant_4_0` | carpool requests rejected or cancelled in 3.x, **free-text reason included** |
  | `solve_budget_avant_4_0` | solve duration and plateau set per edition |
  | `kpi_historique_avant_4_0`, `kpi_realise_avant_4_0` | the two tables `mesure_edition` replaced, already copied |
  | `ponderation_contrainte_historique_avant_4_0` | weight history from before the action journal |
  | `exclusion_publication_avant_4_0` | people a 3.x publication had deferred |
  | `contrainte_ad_hoc_avant_4_0` | forced assignments and unavailabilities, free-text reason included |
  | `journee_type_avant_4_0` | day templates the generator could not apply |
  | `gel_referentiel` | the 3.x per-family freeze, replaced by the phase of the edition |
  | `machine_calcul` | machines of the on-demand launcher, removed in 4.0 |

- **What you do**: nothing for the application, which read none of these tables. If one of them still serves you (an unconverted day template to enter again, a reason to read back), export it **before** upgrading; the full backup asked for above is enough. After the upgrade, remove these archives from your record of processing: their retention period ended with 5.0 ([retention periods](conservation-des-donnees.md)). They remain in the backups taken before the upgrade, until those rotate out.
