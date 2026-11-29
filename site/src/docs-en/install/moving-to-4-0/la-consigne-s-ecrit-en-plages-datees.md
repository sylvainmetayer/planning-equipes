---
ordre: 235
---

### The consigne is written as dated plages

- **After (4.0)**: laying a consigne **writes dated plages** on every stand of its date, marked as its own: a closure over the band, one over each timeslot added, an opening per compensation window ([decision 0125](repo:docs/decisions/0125-la-consigne-s-ecrit-en-plages-datees.md)). They are read above the stand's own, and the resulting day is the same. Lifting the consigne removes exactly its plages; a consigne plage edited by hand loses its mark and stays. The gestures, the Consignes screen and the MCP tools (`appliquer_consigne`, `supprimer_consigne`, `simuler_consigne`, `simuler_levee_consigne`) do not change. Migration `V168` writes the plages of consignes already laid, past ones included; a test compares, on every shipped scenario placed under two consignes, the windows and seats with those of 3.x.
- **What you do**: nothing for your data. A stand sheet opened before a consigne was laid or lifted is refused on save (reload it). A consigne's plages appear among the stand's (`consigne: true` in the API): a script that reads a stand's hours must read them with those. A YAML export does not carry them, it carries the consigne, and the import writes them again.
