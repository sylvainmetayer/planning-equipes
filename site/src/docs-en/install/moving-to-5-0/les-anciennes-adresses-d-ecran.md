---
ordre: 90
---

### Old screen addresses no longer redirect

- **Before (4.x)**: the address of a screen that was grouped or renamed (by 4.0, or by a 3.x version before it) still led to the screen that replaced it, and an old address parameter (`?axe=`, `?vue=calendrier`, `?onglet=fragilite`) was translated on arrival.
- **After (5.0)**: these redirections are removed. An old screen address is an unknown address: it opens the home page. An old parameter is ignored like any unknown parameter: the page opens on its default view or tab, with no message. Three addresses are still read, because e-mails already sent carry them: `/problemes` (the end-of-solve e-mail), `/jour-j` (the report of an absence) and `/parametres?onglet=globaux` (a failed backup); the e-mails of 5.0 write the current addresses. The links of the staff space, of the calendar subscription and of the wall display do not change.
- **What you do**: before upgrading, go through your bookmarks, your internal help pages, your message templates and the links pinned in your team tools with the table below. Nothing is to be done for the data, the variables or the API.

| Old address | Current address |
| --- | --- |
| `/solveur`, `/solver` | `/journee?onglet=calculer` |
| `/solveur?onglet=versions`, `/versions`, `/instantanes`, `/comparateur`, `/kpi` | `/journee?onglet=versions` (`&editions=toutes` for `/kpi?edition=*`) |
| `/journee?onglet=versions&comparer=a,b` | `/comparer?vue=versions&comparer=a,b` |
| `/editions/comparer?a=…&b=…` | `/comparer?vue=editions&a=…&b=…` |
| `/day-calendar`, `/journee?vue=calendrier` | `/journee?vue=jour&mode=tableau` |
| `/rail-jour`, `/calendar`, `/journee?vue=rail` | `/journee` (the rail's lines in `lignes`, no longer `vue`) |
| `/carte-jour`, `/graphe` | `/journee?vue=carte` |
| `/heatmap`, `/journee?axe=stand` | `/journee?vue=stand` |
| `/repartition-heures`, `/journee?axe=stand&vue=treemap` | `/journee?vue=stand&rendu=treemap` (the day in `jourTreemap`) |
| `/repos`, `/heatmap?view=animateur`, `/journee?axe=personne` | `/journee?vue=personne` (`&rendu=frise` for the timeline) |
| `/hours`, `/equite`, `/journee?vue=personne&rendu=synthese` | `/diagnostic?onglet=charge` (the `q` filter is written `nom`) |
| `/equite?vue=fiche&animateur=X` | `/animateurs/X?section=equite` |
| `/timeline?animateur=X` | `/animateurs/X?section=timeline` |
| `/staffing`, `/marge` | `/diagnostic?onglet=besoin` |
| `/typologies-planning`, `/journee?axe=typologie` | `/diagnostic?onglet=besoin&section=typologie` |
| `/fragilite`, `/marge?mode=apres\|tension`, `/diagnostic?onglet=fragilite\|former\|tension`, `/diagnostic?onglet=besoin&section=former` | `/diagnostic?onglet=risques&section=fragilite\|former\|tension` |
| `/pauses`, `/intendance`, `/journee?vue=pauses` | `/diagnostic?onglet=repas-pauses` (the day in `jour`) |
| `/journee?vue=changements` | `/publication` (the day in `jour`) |
| `/banc-de-touche`, `/diagnostic?onglet=banc` | `/journee?creneau=…&stand=…` |
| `/notifications` | `/?type=messages#a-traiter` |
| `/realise`, `/aujourdhui?onglet=realise` | `/mesures` |
| `/creneaux`, `/decoupage` | `/calendrier` |
| `/ouvertures`, `/calendrier?onglet=horaires` | `/stands/<id>` (the stand's page), or `/stands` |
| `/emplacements` | `/stands?onglet=lieux` |
| `/typologies` | `/stands?onglet=typologies` |
| `/competences` | `/animateurs?onglet=competences` |
| `/disponibilites` | `/animateurs?onglet=disponibilites` (`covoiturage` for car sharing) |
| `/consignes-solveur`, `/ad-hoc-constraints` | `/regles` |
| `/verrouillages` | `/regles?onglet=verrouillages` |
| `/consignes` | `/regles?onglet=consignes` |
| `/constraints`, `/constraints#<règle>` | `/regles?onglet=regles`, `/regles?regle=<règle>` |
| `/regles?onglet=calcul` | `/parametres?onglet=calcul` |
| `/parametres?onglet=legaux` | `/parametres?onglet=legal` |
| `/parametres?onglet=emails`, `/parametres#emails` | `/parametres?onglet=notifications` |
| `/historique` | `/parametres?onglet=historique` (`connexions` for the logins) |
| `/mcp-client` | `/parametres?onglet=mcp` |
| `/data-transfer`, `/data-setup` | `/parametres` |
| `/debug?focus=date-du-jour` | `/parametres?onglet=instance&focus=date-du-jour` |
| `/imports`, `/imports?onglet=animateurs` | `/fichiers`, `/fichiers?cible=animateurs` |
| `/exports`, `/export-csv` | `/fichiers?onglet=exporter` |
| `/exports#archive-evenement`, `/fichiers#archive-evenement` | `/fichiers?onglet=archive` |
| `/validateur-yaml`, `/debug?onglet=yaml` | `/fichiers?cible=verifier` |
| `/debug?onglet=donnees` | `/fichiers?cible=exemples` |
