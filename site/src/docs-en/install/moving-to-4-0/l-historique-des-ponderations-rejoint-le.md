---
ordre: 170
---

### The weighting history joins the action journal

- **After (4.0)**: a single journal. *Settings › History*, "Rules" filter (`GET /api/historique?nature=regles`), says which rule changed its activation, weight or level, when and by whom, **without the value**: the journal keeps none, and it expires like the rest. The two old routes and the tool are removed, with no alias. A scenario import or an edition duplication no longer leaves one line per rule, only the import or the duplication.
- **What you do**: migration `V158` **does not migrate** the old rows, which carry values the journal refuses: it renames the table `ponderation_contrainte_historique_avant_4_0`, which the application neither reads nor exports and 5.0 drops. To keep those values, export the table before upgrading; once a return to 3.x is ruled out, `DROP TABLE ponderation_contrainte_historique_avant_4_0` removes it with no effect. A script that read the two routes or the tool reads the journal, or does without the values.
