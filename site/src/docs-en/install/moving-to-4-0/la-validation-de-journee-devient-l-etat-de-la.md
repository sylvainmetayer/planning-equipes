---
ordre: 210
---

### The day validation becomes the state of the day

- **After (4.0)**: each day has a state, **to review**, **reviewed** or **frozen** ([ADR 0121](repo:docs/decisions/0121-l-etat-de-la-journee-se-lit-sur-la-relecture-et-le-verrou.md)). Frozen means carrying a day lock: a solve no longer touches it. Reviewed freezes nothing, and the review is lost when a solve recomputes the day, as in 3.x. The state is read with `GET /api/etats-journee` and changed with `PUT /api/etats-journee/{jour}` (`A_RELIRE`, `RELUE`, `FIGEE`): only `FIGEE` lays the lock, only `RELUE` and `A_RELIRE` remove it. It depends neither on the phase nor on the active edition. Nothing is migrated. **What changes**: a day locked as a whole without having been accepted now counts as reviewed in the progress ("3 days out of 12"), the publication panel and the summary of a solve.
- **On screen**: "Reviewed and accepted" and the day lock are no longer two gestures. The review bar shows the state and opens a three-value control (To review, Reviewed, Frozen) with the review comment; "Frozen" asks for confirmation, and freezing without a comment keeps the review's. A reader sees the state, with no button.
- **What you do**: the tools `lister_validations_journee`, `ajouter_validation_journee` and `retirer_validation_journee` have no alias: `consulter_etats_journee` lists the state and the progress, `modifier_etat_journee` (`jour`, `etat`, `commentaire`) replaces the other two (`RELUE` or `FIGEE` to add, `A_RELIRE` to remove; only `FIGEE` lays the lock). Until 5.0, `GET`, `POST /api/validations` and `DELETE /api/validations/{id}` remain aliases that write the same review and lock, never removing a lock: move to `/api/etats-journee` before.
