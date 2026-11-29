---
ordre: 1000
---

### Data and migrations

On its first start, 4.0.0 applies migrations `V140` to `V170`, described in the section of their change. A `…_avant_4_0` archive is neither read nor exported by the application and 5.0 will drop it: until then it allows a return to 3.x on a copy of the database, and it belongs in your record of processing ([retention periods](conservation-des-donnees.md)).

| Migration | What it changes in the schema | Archive kept until 5.0 |
| --- | --- | --- |
| `V140` | column `typologie.ninja` renamed `polyvalent` | none |
| `V142` | rejected or cancelled carpool requests deleted, column `motif` removed | `declaration_coequipier_avant_4_0` |
| `V143` | `plan_snapshot` renamed `version_plan`, column `automatique` replaced by the origin | none |
| `V145` | solve duration and plateau removed from the edition's settings and from the jobs | `solve_budget_avant_4_0` |
| `V147` | `plan` column of the copy before a wipe made optional | none |
| `V148` | `kpi_historique` and `kpi_realise` merged into `mesure_edition` | `kpi_historique_avant_4_0`, `kpi_realise_avant_4_0` |
| `V149` | level chosen per edition for each organisation rule, no score changes | none |
| `V150` | `modifie_le` column on the four settings tables | none |
| `V151` | `ANIMATEUR`, `STAND` and `CRENEAU` locks converted into staff member + timeslot and stand + day locks | none |
| `V152`, `V154` | adult / minor rule settings merged on the most protective reading | none |
| `V155` | reference data freeze replaced by the phase of the edition | `gel_referentiel`, kept under its name, neither read nor exported |
| `V158` | weighting history moved out of the tables that are read | `ponderation_contrainte_historique_avant_4_0` |
| `V159` | recurring stand rules unfolded into dated plages | none (the rules remain the stand's model) |
| `V160` | pending publication exclusions ignored | `exclusion_publication_avant_4_0` |
| `V161` | forced assignments and unavailabilities converted into locks and unavailable days | `contrainte_ad_hoc_avant_4_0` |
| `V162` | hard form of the days-in-a-row rule merged into the adjustable-level rule | none |
| `V165` | meal-break placement switch taken up as an edition setting | none |
| `V168` | consignes already laid rewritten as dated closure plages | none |
| `V169` | `journee_type` and its tables renamed `gabarit` | `journee_type_avant_4_0` (what cannot be converted) |
| `V170` | `couverture_pause` column removed from timeslots and templates | none (the number of shifts affected is written to the migration log) |

**What you do**: a full backup before upgrading, and a YAML export of each edition; the schema does not go back. After the upgrade, read the startup log: `V161` names there each forced exception it could not convert or that it widened to the whole day, and `V170`, if there are any, the number of shifts that lost their meal relay.
