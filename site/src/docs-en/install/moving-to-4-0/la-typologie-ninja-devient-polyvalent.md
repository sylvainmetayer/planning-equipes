---
ordre: 110
---

### The "ninja" game category becomes "all-rounder"

- **After**: it is called "polyvalent" (all-rounder). Migration `V140` renames the column and its index and fixes the field names in the action journal. The `preserverBufferPolyvalents` rule, its weights and its switch do not change. The API, the YAML and CSV exports and the MCP tools say `polyvalent`, the derived keys follow (`polyvalentConfigure`, `typologiePolyvalenteDefinie`), the screens say "All-rounder game category". The stands' `premium` flag keeps its name.
- **What you do**: nothing for your data or files. The old names are read for the whole 4.x (`ninja` JSON and YAML key, `ninja` CSV header, flagged line by line in the import report) and removed in 5.0. Only scripts that *read* a `ninja` key of an answer or an export must change.
