---
twin: regles/importer-exporter
---
# Import and export files

> **In short**
>
> - You fill an edition from your spreadsheets, export what you want to correct or share, and archive the finished edition.
> - On which screen: *Files*, *Import*, *Export* and *Archive* tabs.
> - To have done before: have your staff spreadsheet or your scenario file at hand.

You fill an edition from your spreadsheets, export what you want to correct or share, and archive the edition at the end of the event. It all happens in *Files* (menu entry), with three tabs: *Import*, *Export*, *Archive*; the staff screen also has its own "Import" button, which opens the same CSV. The whole cycle takes three gestures: export, correct, import again.

## Import

The *Import* tab offers four cards:

1. the **YAML scenario**, the complete workbook of an edition (game categories, locations, stands and their hours, timeslots, templates, staff, adjustments, settings), **the only one that replaces the edition** instead of completing it;
2. the **staff**, from a CSV spreadsheet;
3. the **examples** shipped with the application, filed "to discover" and "to test a case";
4. the **check of a scenario file**, which writes nothing.

![The file import screen](/images/fr/docs/fichiers.webp "The Files screen, Import tab")

The CSV imports of game categories, locations, stands, timeslots and day templates, and that of the stand grid, no longer exist since 4.0: the YAML file replaces them. To take over your stand grid, export the edition as YAML, rewrite the stands' hours in that file, then import it again: [Moving from 3.x to 4.0](../installer/passer-a-la-4-0.md#les-imports-csv-des-référentiels-et-de-la-grille-des-stands-sont-retirés) gives the exact writing. Before replacing an edition with a scenario, the application keeps a copy ([Chain editions](enchainer-les-editions.md#repartir-de-zéro)).

Common rules: no identifier is entered or read in a CSV, the application assigns its own (A1, A2... for staff, S1... for stands) within each edition, and a staff member is designated by e-mail address, otherwise by last and first name; an absent column erases nothing and a row already known is updated.

### Import your staff from a spreadsheet

The volunteers' spreadsheet arrives as it is, cells copied from a spreadsheet included.

1. Say which column is which field.
2. Read, row by row, what the import would do: accepted, or rejected with the reason and the row number. Nothing is written until you validate.
3. Validate; a link then opens the staff list on the imported rows.

By default the import adds and updates without deleting anyone, and completes the unavailable days already declared instead of erasing them. A sample CSV can be downloaded from the screen.

## Export

The *Export* tab offers two forms: the ZIP archive, one CSV per reference set (game categories, locations, stands, timeslots, templates, staff), each one tickable, of which only the staff's can be imported again; and the scenario file, the whole edition in a single file, which allows copying an edition onto another, replaying one year's calendar the next, or correcting in bulk then importing again. Each reference data list also offers "Export the rows shown", which downloads as CSV what the table shows, filters included.

## Archive a finished edition

The *Archive* tab keeps a trace of a finished edition in one click; the edition status offers it once the last day has passed. A single ZIP gathers, as you choose, the overall schedule, fairness, hours worked, reference data, the scenario that can be imported again, the publication review and individual schedules, with a manifest readable without the application (which plan the files come from, when it was solved and published, how many days were reviewed). The files are those each screen would have downloaded, with no access token, and the download is recorded in the history.

The exact columns of the staff CSV are in [the CSV imports](../comprendre/imports-csv.md), the scenario schema in [the scenario file](../comprendre/scenario-yaml.md) and how to go back on an import in [restore an edition](../comprendre/restaurer-une-edition.md).
