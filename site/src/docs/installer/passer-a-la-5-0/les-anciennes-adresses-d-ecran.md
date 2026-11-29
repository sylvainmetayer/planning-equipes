---
ordre: 90
---

### Les anciennes adresses d'écran ne redirigent plus

- **Avant (4.x)** : l'adresse d'un écran regroupé ou renommé (par la 4.0, ou par une 3.x avant elle) menait encore à l'écran qui l'a remplacé, et un ancien paramètre d'adresse (`?axe=`, `?vue=calendrier`, `?onglet=fragilite`) était traduit à l'arrivée.
- **Après (5.0)** : ces redirections sont retirées. Une ancienne adresse d'écran est une adresse inconnue : elle ouvre l'accueil. Un ancien paramètre est ignoré comme tout paramètre inconnu : la page s'ouvre sur sa vue ou son onglet par défaut, sans message. Trois adresses restent lues, parce que des courriels déjà envoyés les portent : `/problemes` (le courriel de fin de calcul), `/jour-j` (le signalement d'une absence) et `/parametres?onglet=globaux` (l'échec d'une sauvegarde) ; les courriels de la 5.0 écrivent les adresses courantes. Les liens de l'espace animateur, de l'abonnement d'agenda et de l'affichage mural ne changent pas.
- **Ce que vous faites** : avant de monter, reprenez vos signets, vos pages d'aide internes, vos modèles de message et les liens épinglés dans vos outils d'équipe avec le tableau ci-dessous. Rien n'est à faire pour les données, les variables ou l'API.

| Ancienne adresse | Adresse courante |
| --- | --- |
| `/solveur`, `/solver` | `/journee?onglet=calculer` |
| `/solveur?onglet=versions`, `/versions`, `/instantanes`, `/comparateur`, `/kpi` | `/journee?onglet=versions` (`&editions=toutes` pour `/kpi?edition=*`) |
| `/journee?onglet=versions&comparer=a,b` | `/comparer?vue=versions&comparer=a,b` |
| `/editions/comparer?a=…&b=…` | `/comparer?vue=editions&a=…&b=…` |
| `/day-calendar`, `/journee?vue=calendrier` | `/journee?vue=jour&mode=tableau` |
| `/rail-jour`, `/calendar`, `/journee?vue=rail` | `/journee` (les lignes du rail dans `lignes`, non plus `vue`) |
| `/carte-jour`, `/graphe` | `/journee?vue=carte` |
| `/heatmap`, `/journee?axe=stand` | `/journee?vue=stand` |
| `/repartition-heures`, `/journee?axe=stand&vue=treemap` | `/journee?vue=stand&rendu=treemap` (le jour dans `jourTreemap`) |
| `/repos`, `/heatmap?view=animateur`, `/journee?axe=personne` | `/journee?vue=personne` (`&rendu=frise` pour la frise) |
| `/hours`, `/equite`, `/journee?vue=personne&rendu=synthese` | `/diagnostic?onglet=charge` (le filtre `q` s'écrit `nom`) |
| `/equite?vue=fiche&animateur=X` | `/animateurs/X?section=equite` |
| `/timeline?animateur=X` | `/animateurs/X?section=timeline` |
| `/staffing`, `/marge` | `/diagnostic?onglet=besoin` |
| `/typologies-planning`, `/journee?axe=typologie` | `/diagnostic?onglet=besoin&section=typologie` |
| `/fragilite`, `/marge?mode=apres\|tension`, `/diagnostic?onglet=fragilite\|former\|tension`, `/diagnostic?onglet=besoin&section=former` | `/diagnostic?onglet=risques&section=fragilite\|former\|tension` |
| `/pauses`, `/intendance`, `/journee?vue=pauses` | `/diagnostic?onglet=repas-pauses` (le jour dans `jour`) |
| `/journee?vue=changements` | `/publication` (le jour dans `jour`) |
| `/banc-de-touche`, `/diagnostic?onglet=banc` | `/journee?creneau=…&stand=…` |
| `/notifications` | `/?type=messages#a-traiter` |
| `/realise`, `/aujourdhui?onglet=realise` | `/mesures` |
| `/creneaux`, `/decoupage` | `/calendrier` |
| `/ouvertures`, `/calendrier?onglet=horaires` | `/stands/<id>` (la fiche du stand), ou `/stands` |
| `/emplacements` | `/stands?onglet=lieux` |
| `/typologies` | `/stands?onglet=typologies` |
| `/competences` | `/animateurs?onglet=competences` |
| `/disponibilites` | `/animateurs?onglet=disponibilites` (`covoiturage` pour le covoiturage) |
| `/consignes-solveur`, `/ad-hoc-constraints` | `/regles` |
| `/verrouillages` | `/regles?onglet=verrouillages` |
| `/consignes` | `/regles?onglet=consignes` |
| `/constraints`, `/constraints#<règle>` | `/regles?onglet=regles`, `/regles?regle=<règle>` |
| `/regles?onglet=calcul` | `/parametres?onglet=calcul` |
| `/parametres?onglet=legaux` | `/parametres?onglet=legal` |
| `/parametres?onglet=emails`, `/parametres#emails` | `/parametres?onglet=notifications` |
| `/historique` | `/parametres?onglet=historique` (`connexions` pour les connexions) |
| `/mcp-client` | `/parametres?onglet=mcp` |
| `/data-transfer`, `/data-setup` | `/parametres` |
| `/debug?focus=date-du-jour` | `/parametres?onglet=instance&focus=date-du-jour` |
| `/imports`, `/imports?onglet=animateurs` | `/fichiers`, `/fichiers?cible=animateurs` |
| `/exports`, `/export-csv` | `/fichiers?onglet=exporter` |
| `/exports#archive-evenement`, `/fichiers#archive-evenement` | `/fichiers?onglet=archive` |
| `/validateur-yaml`, `/debug?onglet=yaml` | `/fichiers?cible=verifier` |
| `/debug?onglet=donnees` | `/fichiers?cible=exemples` |
