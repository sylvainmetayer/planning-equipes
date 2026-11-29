---
ordre: 230
---

### Les écrans se regroupent, les anciennes adresses suivent

Ces changements ne touchent ni donnée, ni variable, ni migration. Les anciennes adresses du tableau ci-dessous sont lues jusqu'en 5.0 : reprenez vos signets et vos pages d'aide internes avant.

- **Menu** : neuf entrées, dans l'ordre du cycle : **Accueil**, **Préparer** (Stands, Calendrier, Animateurs), **Fichiers**, **Planning**, **Diagnostic**, **Règles**, **Diffuser** (Diffuser le planning, Échanges), **Aujourd'hui** et **Administrer** (Paramètres, Éditions, Mesures d'édition, Débogage, proposé au seul compte administrateur). Aucune adresse ne change ; *Préparer*, *Diffuser* et *Administrer* gardent l'état replié ou déplié donné en 3.x ; *Planifier* et le groupe *Aujourd'hui* n'existent plus. Les raccourcis « g » puis une lettre ne changent pas.
- **Calendrier** : il s'ouvre à `/calendrier`, `/creneaux` redirige en gardant ses paramètres. L'API (`/api/creneaux`) ne change pas.
- **Page Planning** : quatre vues sous une seule clé, `?vue=jour|stand|personne|carte`. *Jour* a deux modes, `mode=rail|tableau`, et **le rail est le mode par défaut** : une adresse sans `vue` ni `mode` ouvre le rail, là où elle ouvrait le tableau. *Stand* et *Personne* gardent leur rendu dans `?rendu=` (`treemap`, `frise`). Deux onglets s'y ajoutent : **Calculer** (`?onglet=calculer`, l'ancienne page *Solveur*, dont l'entrée et le raccourci quittent le menu) et **Versions du plan** (`?onglet=versions`). Deux boutons de calcul : « Calculer le planning » (depuis le plan en place, avec confirmation dès qu'un plan existe) et « Corriger après un changement » (les seuls sièges en écart). « Recommencer de zéro » devient une case, décochée par défaut, de la confirmation du premier, suivie d'une seconde confirmation. L'avancement de la relecture s'affiche dès qu'un plan existe. L'API et les outils MCP ne changent pas.
- **Cinq lectures quittent la page Planning** : « Comparer deux jours » est supprimée ; la synthèse par personne, le besoin par typologie et les pauses et repas passent au Diagnostic ; ce qui a bougé depuis la dernière publication se lit dans *Diffuser*, onglet *Envoyer*, et ce que le dernier calcul a réécrit dans le résultat de l'onglet *Calculer*.
- **Diagnostic** : cinq onglets hors Conformité.
  - **Problèmes** garde la faisabilité et ses causes.
  - **Besoin en animateurs** réunit la borne exacte, la marge par jour, le besoin et le planning typologie par typologie, et la volumétrie du problème (qui n'est plus dans le Solveur).
  - **Risques** empile *Fragilité*, « À former » et *Tension*, chacune avec ses filtres dans l'adresse.
  - **Charge** (`?onglet=charge`) garde la synthèse telle quelle : mêmes colonnes, même choix du plan publié ou enregistré pour les heures, mêmes deux exports CSV (heures pour la paie, équité).
  - **Repas et pauses** (`?onglet=repas-pauses`, un jour à la fois) réunit les pauses légales par stand avec le relais, la coupure repas due, l'intendance (qui mange, quand, où, avec l'export CSV de l'événement) et les enchaînements serrés, par les mêmes calculs lus sur le planning enregistré. Le placement de la coupure se règle dans *Paramètres › Organisation*, la règle dans *Règles du planning*.
- **Accueil** : un seul fil sous « À traiter aujourd'hui » réunit les alertes du plan (envois de nuit, alerte météo, personnes à prévenir après une exclusion retirée, échanges qui dorment), les règles dures que le dernier calcul n'a pas tenues (une ligne par règle, lien vers Diagnostic › Problèmes), les anomalies de cohérence du référentiel et les messages. Il est trié par gravité puis du plus récent au plus ancien, et se filtre par `/?type=alertes`, `blocages`, `coherence` ou `messages`. La cloche y mène ; un signet vers `/#alertes-nuit` ou `/notifications` arrive en haut de l'accueil, remplacez-le par `/?type=alertes#a-traiter` pour les seules alertes.
- **Panneau Siège** : deux gestes « et si ». « Simuler un changement » réunit les suggestions de réparation, le déplacement et le banc, montre l'avant et l'après, et « Appliquer » l'écrit avec les mêmes contrôles qu'avant ; « Expliquer » dit pourquoi cette personne est sur ce siège ; Libérer, Marquer absent et Verrouiller restent. La simulation et les suggestions sont des lectures ouvertes au lecteur (`GET /api/postes/{posteId}/simulation?cible=|animateur=` et `GET …/suggestions`), qui ne peut toujours pas appliquer. Les routes `POST …/deplacement/simulation` et `POST …/simulation-swap` marchent jusqu'en 5.0 : passez les scripts à `GET …/simulation`, qui lit le plan enregistré avec les réglages de l'édition.
- **Aide** : chaque page du menu et chaque onglet qui répond à une question a son aide courte (icône « ? »), avec le lien vers le guide ; les sections détaillées du mode d'emploi restent. *Nouveautés* devient la liste des versions, la plus récente en haut, une préversion `-rc.N` étant marquée « Pré-version » ; le filtre et la recherche disparaissent (`type` et `q` sont ignorés).

| Ancienne adresse | Mène à |
| --- | --- |
| `/solveur`, `/solver` | `/journee?onglet=calculer` |
| `/solveur?onglet=versions`, `/versions` | `/journee?onglet=versions` |
| `?vue=calendrier` (tableau), `?vue=rail`, `/day-calendar`, `/rail-jour` | la vue Jour, mode `tableau` ou `rail` |
| `?axe=stand\|personne` et le `vue` de la grille (`treemap`, `frise`) | la forme 4.0 (`?vue=` et `?rendu=`) |
| `?vue=personne&rendu=synthese`, `?axe=personne&vue=synthese`, `/hours`, `/equite` | `?onglet=charge`, avec `sort`, `dir`, `colonnes`, `sansRepos`, `source` et le filtre `q` (écrit `nom`) ; les autres paramètres de la page Planning sont abandonnés |
| `?axe=typologie`, `/typologies-planning` | `?onglet=besoin&section=typologie` (`section=volumetrie` pour la volumétrie) |
| `?vue=pauses`, `/pauses`, `/intendance` | `?onglet=repas-pauses`, le jour de `jour` ou `date` gardé ; `relais` et `repas` sont abandonnés |
| `?vue=changements` | *Diffuser*, le jour de `date` gardé |
| `?onglet=fragilite\|former\|tension`, `?onglet=besoin&section=former`, `/fragilite`, `/marge?mode=apres\|tension` | `?onglet=risques&section=fragilite\|former\|tension`, autres paramètres gardés |
| `?comparer=` et ses clés (`ecarts`) | ignorées |
| `/notifications` | le fil de l'accueil, filtré sur les messages |
