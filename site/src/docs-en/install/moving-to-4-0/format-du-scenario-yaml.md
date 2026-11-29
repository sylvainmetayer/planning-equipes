---
ordre: 50
---

### YAML scenario format

- **After**: the application writes `schemaVersion: 7` (1 in 3.x). It still reads v1 files (key absent or equal to 1) through a chain of conversions; what it cannot convert is ignored, and every ignored element appears in the warnings of the import report, never silently. The links:
  - 1 → 2: the `ninja` key of the game categories becomes `polyvalent`;
  - 2 → 3: `parametresLegaux` and `parametresQualite` move under `parametres:` (`legal` and `organisation`), `parametresSolveur` is ignored;
  - 3 → 4: opens `contraintes.niveaux`;
  - 4 → 5: the stands' opening hours become plages;
  - 5 → 6: `journeesTypes` becomes `gabarits`;
  - 6 → 7: `couverturePause` is ignored.

  Whatever the version, a key of `contraintes:` that names a merged or removed rule is read under the name that replaces it, on the most protective reading, and locks of a removed type, forced ad hoc exceptions and the hard form of the days-in-a-row rule are converted, each with a warning.
- **What you do**: nothing to read your old files, end-of-event archives or copies before a wipe. A v2 to v7 scenario cannot be imported into a 3.x ("newer format"): keep a v1 export before upgrading, it is your way back. The v1 reader is removed in 5.0.
