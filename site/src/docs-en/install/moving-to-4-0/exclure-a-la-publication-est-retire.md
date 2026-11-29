---
ordre: 190
---

### "Exclude from the publication" is removed

- **After (4.0)**: a publication notifies **everyone** concerned. The boxes, the "Defer" button, the `exclusions` field and the MCP argument disappear; a client that still sends `exclusions` gets a `200`, the field is ignored and the answer carries `avertissements` (until 5.0). "Notify only a few people" remains (`cibles`, the two people of an accepted swap, a replacement), which defers the others as before. Exclusions in progress are **ignored**: the deferred person was already to be notified, the next publication writes to them. The home alert closes, person by person, when a publication has really notified that person; a person with no address, whose send fails or whom the publication defers, keeps it. Migration `V160` files every person whose last publication send was a deferral into `exclusion_publication_avant_4_0` (which 5.0 will drop), and the home screen shows one alert per person, recorded **by identifier only**. 3.x did not tell a deferral by exclusion from one by "notify only a few people": the archive keeps them all.
- **What you do**: before the first publication of 4.0, read the home alerts (or `SELECT animateur_id FROM exclusion_publication_avant_4_0`): these people will receive their planning, call them first if need be. A script that sent `exclusions` uses `cibles`. Add the archive to your record of processing ([retention](conservation-des-donnees.md#larchive-des-exclusions-de-publication-3x)); `DROP TABLE exclusion_publication_avant_4_0;` removes it with no effect.
