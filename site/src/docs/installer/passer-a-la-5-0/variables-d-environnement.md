---
ordre: 10
---

### Variables d'environnement : les anciens noms ne sont plus lus

- **Avant (4.x)** : les vingt-deux variables `BRANDING_*` et `LEGAL_*` que la 4.0 avait regroupées étaient encore lues, avec un avertissement au démarrage par variable, la clé groupée l'emportant. Les variables retirées en 4.0 (`REMOTE_USER_*`, `SOLVER_WORKER_HOOK_URL`, `SOLVER_WORKER_HOOK_SECRET`, `SOLVER_WORKER_INSTANCE`, `SOLVER_WORKER_START_TIMEOUT`, `SOLVER_WORKER_IDLE_TIMEOUT`, `SOLVER_UNIMPROVED_SECONDS_LIMIT_MAX`) n'avaient plus d'effet et le démarrage les nommait.
- **Après (5.0)** : seules les quatre variables groupées sont lues (`BRANDING_IMAGES`, `BRANDING_COLORS`, `LEGAL_MENTIONS`, `LEGAL_ACCESSIBILITE`), avec `BRANDING_PRODUCT_NAME`, `BRANDING_ORGANISATION`, `BRANDING_SUPPORT_EMAIL` et `LEGAL_DEMO_INSTANCE`, qui n'ont pas changé. Un ancien nom encore posé n'a plus aucun effet : le démarrage le nomme dans un avertissement, avec la clé qui le remplace, et continue ; il ne refuse jamais de démarrer pour cela. L'avertissement des variables retirées en 4.0 a disparu : elles sont ignorées en silence.
- **Ce que vous faites** : avant de monter, lisez le journal de démarrage de votre 4.x et remplacez chaque ancienne variable par sa clé. **Un piège** : sur une instance publique, les cinq mentions exigées se lisent désormais dans `LEGAL_MENTIONS` seule ; si vous les posiez encore par `LEGAL_EDITEUR`, `LEGAL_HEBERGEUR`, `LEGAL_CONTACT`, `LEGAL_BASE_LEGALE` et `LEGAL_CONSERVATION`, la 5.0 refuse de démarrer tant que la variable groupée ne les porte pas. Sur une autre instance, la page des mentions légales, le logo et la palette reviennent à leurs valeurs par défaut.

| Ancienne variable, plus lue | Variable groupée, clé |
| --- | --- |
| `BRANDING_LOGO_URL`, `BRANDING_MASCOT_URL`, `BRANDING_MASCOT_ICON_URL` | `BRANDING_IMAGES` : `logo`, `mascot`, `mascot-icon` |
| `BRANDING_PDF_LOGO`, `BRANDING_PDF_STRIP` | `BRANDING_IMAGES` : `pdf-logo`, `pdf-strip` |
| `BRANDING_ACCENT_COLOR` | `BRANDING_COLORS` : `accent` |
| `BRANDING_PDF_HEADLINE`, `BRANDING_PDF_MUTED`, `BRANDING_PDF_ACCENT`, `BRANDING_PDF_HIGHLIGHT`, `BRANDING_PDF_PILL` | `BRANDING_COLORS` : `pdf-headline`, `pdf-muted`, `pdf-accent`, `pdf-highlight`, `pdf-pill` |
| `LEGAL_EDITEUR`, `LEGAL_HEBERGEUR`, `LEGAL_CONTACT`, `LEGAL_BASE_LEGALE`, `LEGAL_CONSERVATION`, `LEGAL_RESPONSABLE_TRAITEMENT`, `LEGAL_DIRECTEUR_PUBLICATION` | `LEGAL_MENTIONS` : `editeur`, `hebergeur`, `contact`, `base-legale`, `conservation`, `responsable-traitement`, `directeur-publication` |
| `LEGAL_ACCESSIBILITE_ETAT`, `LEGAL_ACCESSIBILITE_DATE_AUDIT`, `LEGAL_ACCESSIBILITE_CONTENUS`, `LEGAL_ACCESSIBILITE_SIGNALEMENT` | `LEGAL_ACCESSIBILITE` : `etat`, `date-audit`, `contenus`, `signalement` |

Le détail et un exemple sont dans [les variables d'environnement](variables-environnement.md#marque-et-documents) et [les mentions légales](mentions-legales.md).
