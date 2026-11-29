---
ordre: 160
---

### The measures of an edition have one table and one screen

- **After (4.0)**: a single table, `mesure_edition`, with a `nature` column (`INDICATEURS` or `REALISE`) ([ADR 0113](repo:docs/decisions/0113-une-table-et-un-ecran-pour-les-mesures-d-edition.md)), **with no foreign key**: the measure outlives the edition. The realised figures are still **written once** (`ON CONFLICT DO NOTHING`). One screen, *Edition measures* (`/mesures`, under *Administer*, with a link at the top of *Today*), has two views in the address: `?vue=realise` (default) and `?vue=indicateurs`. The API moves under `/api/mesures-edition` (`/indicateurs`, `/realise`, `/realise/detail`, `/realise/export`, `/realise/precedente`). The MCP tools become `lister_mesures_edition`, `supprimer_mesure_edition` and `comparer_realise_planifie`.
- **What you do**: nothing for your data. Migration `V148` copies every row (identifiers kept), then keeps the old tables as `kpi_historique_avant_4_0` and `kpi_realise_avant_4_0`: the application neither reads nor exports them and 5.0 drops them; once a return to 3.x is ruled out, `DROP TABLE` removes them with no effect. To freeze an edition again, a script writes `DELETE FROM mesure_edition WHERE nature = 'REALISE' AND edition_id = '…'`. `/api/kpi/historique` and `/api/planning/realise` answer as deprecated aliases during 4.x: move to the new paths before 5.0; the old screen addresses (`/realise`, `/aujourdhui?onglet=realise`) lead to the measures screen. For the MCP tools, see [the old tool names](../comprendre/mcp-outils.md#anciens-noms-doutils).
