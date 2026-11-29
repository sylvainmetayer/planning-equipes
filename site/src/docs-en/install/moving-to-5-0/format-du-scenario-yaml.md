---
ordre: 30
---

### Scenario YAML: the format of 3.x is no longer read

- **Before (4.x)**: the application wrote `schemaVersion: 7` and still read the format of 3.x (the `schemaVersion` key absent or equal to 1) through a chain of conversions. It also converted on reading, whatever the version, what 4.0 had retired: the merged rule names, the locks of type `ANIMATEUR`, `STAND` and `CRENEAU` of the `plan:` section, the `INDISPONIBILITE_FORCEE` and `AFFECTATION_FORCEE` exceptions, the `ninja` key of the game categories.
- **After (5.0)**: a file without `schemaVersion`, or with `schemaVersion: 1`, is **refused** at import, at validation and by the MCP tools, with a message that says how to convert it; it is never half read. `schemaVersion` becomes required. A file in the current format that still carries an old lock type, a forced exception, an old rule name or the `ninja` key is refused too, the message naming the value or the key. The shipped scenarios are all in `schemaVersion: 7`.
- **What you do**: convert your 3.x files **before upgrading**, while you still have a 4.x: import each one into an edition (Files, "Import"), then export it ("Export the current data as a scenario"); the resulting file reads in 5.0. This applies to your hand-written scenarios, the exports you kept as a way back and the `scenario.yaml` of your end-of-event archives. A file you write by hand now starts with `schemaVersion: 7`. If you no longer have a 4.x, start one for the time of the conversion ([the image of the last 4.x](versioning.md) stays published).
