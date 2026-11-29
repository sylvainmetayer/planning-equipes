---
ordre: 246
---

### The CSV imports of the reference sets and of the stand grid are removed

- **After (4.0)**: **the YAML is the complete workbook of an edition, and the CSV is only for staff** ([decision 0128](repo:docs/decisions/0128-le-yaml-est-le-classeur-complet-le-csv-ne-sert-qu-aux-animateurs.md)). The Import tab has only four cards (Scenario, Staff, Examples, Check a file); a bookmark on a removed card (`/fichiers?cible=stands`) lands on the Scenario card. The eighteen removed routes answer **`410 Gone`**, whatever the body, with a message pointing to `POST /api/reference-data/import-scenario-fichier`: `…/typologies`, `…/emplacements`, `…/stands`, `…/creneaux` and `…/journees-types`, each as `/import-csv`, `/import-csv/analyse` and `/import-csv/exemple`, and `/api/stands/import-grille` with its siblings `/analyse` and `/exemple`. They disappear in 5.0. **The CSV exports do not change** (the *Files › Export* archive keeps its six files), nor does the skills entry grid. No MCP tool carried these imports. The removed import actions no longer have a label in the history: lines already written show under their code.
- **What you do**:
  - **A script that called one of these routes** moves to the YAML. For the five reference sets, write the `typologies`, `emplacements`, `stands`, `creneaux` and `gabarits` sections ([scenario format](../comprendre/scenario-yaml.md), [schema](repo:docs/schema/scenario-schema.json); the "Check a file" card checks without writing anything). A YAML import **replaces** the edition instead of completing it: start from an export (*Files › Export*, "Export the current data as a scenario"), edit it, import it again; a copy of the edition is kept before writing. CSVs exported by 3.x can be read again in a spreadsheet to copy their rows into the YAML, never into the application.
  - **Redoing a stand grid in YAML.** Each non-empty cell of the matrix (stands in rows, timeslots in columns, one headcount per cell) is written as one opening plage in the stand's `plages` list: the column's `date` and hours, and the cell's `effectif`.

    ```yaml
    stands:
      - id: LUDOTHEQUE
        nom: Ludothèque
        typologiesProposees: [JEUX_DE_SOCIETE]
        effectifMin: 1
        effectifMax: 3
        plages:
          - { date: 2027-07-03, mode: OUVERTURE, heureDebut: '10:00', heureFin: '12:30', effectif: 2 }
          - { date: 2027-07-03, mode: OUVERTURE, heureDebut: '14:00', heureFin: '18:00', effectif: 3 }
    ```

    A column that spans several timeslots is written as one plage per timeslot, or as a single plage as wide as the column. A spreadsheet produces these lines with a column of formulas pasted under `plages:`. For a stand open every day at the same hours, write its **model** under `horaires` instead (`mode: OUVERTURE`, `jours: TOUS`, `fenetres`): the application unfolds it into plages on the days of the timeslots.
  - **Without writing YAML**, the grid is redone on screen: *Prepare › Calendar*, the hours tab, "Entry" view (stand × timeslot, one headcount per cell), or each stand's sheet. The five reference sets likewise: create the rows on screen.
