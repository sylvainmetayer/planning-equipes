---
ordre: 200
---

### The reference data freeze becomes the phase of the edition

- **After (4.0)**: an edition has a **phase**, Preparation, Solving, Published or Finished ([ADR 0115](repo:docs/decisions/0115-la-phase-de-l-edition-remplace-le-gel.md)), and the phase is what freezes. In Solving and Finished, the four families are frozen. In Published, the structure (stands, timeslots, game categories, locations) is frozen but the staff records, skills included, stay editable; the structure can be **unblocked** for a last-minute change without leaving the phase, and the next publication freezes it again. **The first publication moves the edition to Published**; other phase changes are explicit gestures (`PUT /api/editions/courant/phase`). Consignes, availabilities, adjustments and locks stay free in every phase, and `PASSE_FIGE` remains an instance setting, unrelated to the phase.
- **Migration `V155` derives the phase from the state of each edition, and this mapping loses information**:

| 3.x state | 4.0 phase |
| --- | --- |
| At least one publication, no structure family frozen | Published, structure unblocked: nothing closes at the upgrade, the next publication freezes it |
| At least one publication, a structure family frozen | Published, structure frozen **as a whole** |
| No publication, at least one family frozen | Solving: the **four** families frozen |
| No publication, no family frozen | Preparation |

  The per-family detail is lost: an edition that had frozen only its stands sees its timeslots, game categories, locations and skills frozen too; a published edition that had frozen its skills finds them editable again; the freeze date of each family becomes a single phase date. The `gel_referentiel` table stays in place, unread and out of the SQL export, for a return to 3.x; 5.0 drops it.
- **What you do**: after the upgrade, open each ongoing edition and check its phase (home screen, "Phase of the edition" line, or Administer › Editions). If a family is frozen while you wanted it open, go back to Preparation to reopen the four families or, in Published, click "Unblock the structure" (a banner reminds you). The "Reference data freeze" card of Settings is gone. `figer_referentiel` and `lever_gel` are replaced, with no alias, by `modifier_phase_edition` (argument `phase`, or `structure` to unblock and refreeze). Until 5.0, `PUT` and `DELETE /api/editions/courant/gel/{famille}` remain aliases of the phase (freezing one family in Preparation freezes them all): move to `PUT /api/editions/courant/phase` and `/api/editions/courant/deblocage-structure`. After a publication, a script or an import that edits stands or timeslots is refused with `409 REFERENTIEL_FIGE` until the structure is unblocked.
