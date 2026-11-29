---
ordre: 10
---

### Environment variables: the old names are no longer read

- **Before (4.x)**: the twenty-two `BRANDING_*` and `LEGAL_*` variables that 4.0 had grouped were still read, with one startup warning per variable, the grouped key winning. The variables retired in 4.0 (`REMOTE_USER_*`, `SOLVER_WORKER_HOOK_URL`, `SOLVER_WORKER_HOOK_SECRET`, `SOLVER_WORKER_INSTANCE`, `SOLVER_WORKER_START_TIMEOUT`, `SOLVER_WORKER_IDLE_TIMEOUT`, `SOLVER_UNIMPROVED_SECONDS_LIMIT_MAX`) no longer had any effect and the startup named them.
- **After (5.0)**: only the four grouped variables are read (`BRANDING_IMAGES`, `BRANDING_COLORS`, `LEGAL_MENTIONS`, `LEGAL_ACCESSIBILITE`), with `BRANDING_PRODUCT_NAME`, `BRANDING_ORGANISATION`, `BRANDING_SUPPORT_EMAIL` and `LEGAL_DEMO_INSTANCE`, which did not change. An old name still set no longer has any effect: the startup names it in a warning, with the key that replaces it, and goes on; it never refuses to start over it. The warning of the variables retired in 4.0 is gone: they are ignored silently.
- **What you do**: before upgrading, read the startup log of your 4.x and replace each old variable with its key. **One trap**: on a public instance, the five required notices are now read from `LEGAL_MENTIONS` alone; if you still set them through `LEGAL_EDITEUR`, `LEGAL_HEBERGEUR`, `LEGAL_CONTACT`, `LEGAL_BASE_LEGALE` and `LEGAL_CONSERVATION`, 5.0 refuses to start until the grouped variable carries them. On any other instance, the legal notice page, the logo and the palette fall back to their defaults.

| Old variable, no longer read | Grouped variable, key |
| --- | --- |
| `BRANDING_LOGO_URL`, `BRANDING_MASCOT_URL`, `BRANDING_MASCOT_ICON_URL` | `BRANDING_IMAGES`: `logo`, `mascot`, `mascot-icon` |
| `BRANDING_PDF_LOGO`, `BRANDING_PDF_STRIP` | `BRANDING_IMAGES`: `pdf-logo`, `pdf-strip` |
| `BRANDING_ACCENT_COLOR` | `BRANDING_COLORS`: `accent` |
| `BRANDING_PDF_HEADLINE`, `BRANDING_PDF_MUTED`, `BRANDING_PDF_ACCENT`, `BRANDING_PDF_HIGHLIGHT`, `BRANDING_PDF_PILL` | `BRANDING_COLORS`: `pdf-headline`, `pdf-muted`, `pdf-accent`, `pdf-highlight`, `pdf-pill` |
| `LEGAL_EDITEUR`, `LEGAL_HEBERGEUR`, `LEGAL_CONTACT`, `LEGAL_BASE_LEGALE`, `LEGAL_CONSERVATION`, `LEGAL_RESPONSABLE_TRAITEMENT`, `LEGAL_DIRECTEUR_PUBLICATION` | `LEGAL_MENTIONS`: `editeur`, `hebergeur`, `contact`, `base-legale`, `conservation`, `responsable-traitement`, `directeur-publication` |
| `LEGAL_ACCESSIBILITE_ETAT`, `LEGAL_ACCESSIBILITE_DATE_AUDIT`, `LEGAL_ACCESSIBILITE_CONTENUS`, `LEGAL_ACCESSIBILITE_SIGNALEMENT` | `LEGAL_ACCESSIBILITE`: `etat`, `date-audit`, `contenus`, `signalement` |

The detail and an example are in [the environment variables](variables-environnement.md#marque-et-documents) and [the legal notices](mentions-legales.md).
