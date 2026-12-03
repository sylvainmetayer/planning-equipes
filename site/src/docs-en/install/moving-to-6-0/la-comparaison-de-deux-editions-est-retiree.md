---
ordre: 30
---

### The comparison of two editions is removed

- **Before (5.x)**: the *Editions* view of the *Compare two versions* screen (`/comparer?vue=editions`, "Compare two editions" button of the *Editions* page) put two editions side by side: stands, team, volumes. It relied on `GET /api/editions/{id}/delta/{cible}`, its export `GET /api/editions/{id}/delta/{cible}/export.csv` and the MCP tool `comparer_editions`.
- **After (6.0)**: the *Compare two versions* screen only compares two plan versions, of the same edition or of two editions; a `/comparer?vue=editions…` address opens that comparison. The two routes and the `comparer_editions` tool no longer exist: a call is refused like an unknown route or tool.
- **What you do**: look for these two routes and this tool name in your scripts, your prompts and your bookmarks, and remove them. To see what changed from one year to the next, compare the plan versions of each edition, or read the *Solve indicators* view of the *Edition measures* screen.
