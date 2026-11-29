---
ordre: 130
---

### Carpooling is reduced to validated or not

- **After (4.0)**: a request is not validated (`EN_ATTENTE`) or validated (`VALIDEE`). Rejecting a request or cancelling a group arrival deletes it, with no reason and no e-mail; the only e-mail left is the validation, sent to each member. The `arriveeGroupee` rule does not change. Migration `V142` removes the rejected or cancelled requests and the reason column from the table, and keeps them in the `declaration_coequipier_avant_4_0` archive, which the application no longer reads and 5.0 will drop ([retention period](conservation-des-donnees.md#larchive-du-covoiturage-3x)). The API no longer returns `reason`, the `.../ecart` and `.../annulation` routes answer `204` with no body, and `lister_demandes_covoiturage` has only two statuses.
- **What you do**: after a cancellation, tell the group yourself, since no e-mail goes out. A script that read `ECARTEE`, `ANNULEE` or `reason` must do without. Add the archive to your record of processing, with its period ([the limits to record](rgpd-limites-a-consigner.md#les-demandes-de-covoiturage)).
