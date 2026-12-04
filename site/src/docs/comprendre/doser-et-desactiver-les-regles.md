# Doser et désactiver les règles

> **En bref**
>
> - Comment une règle s'éteint ou se pondère (interrupteur, poids, niveau obligatoire ou préférence), ce que la confirmation garantit, quel geste l'écran propose quand elle est en défaut, et comment lire un plancher.
> - À lire avant d'exposer un réglage ou de désactiver une règle : l'écran dit à quoi chaque règle est réglée, et le catalogue porte les leviers (`Lever`), pas des phrases.
> - Piège : une règle dont le flux n'est pas enrobé par `ConstraintToggleSupport.actif` affiche un interrupteur sans effet, et désactiver une règle légale peut donner un plan illégal avec un score dur à zéro.

Vous savez comment une règle s'éteint ou se pondère, ce que la modale de confirmation garantit et ne garantit pas, comment l'écran dit à quoi une règle est réglée et quel geste proposer quand elle est en défaut, et comment lire un plancher, cette règle qui pénalise tout faute de donnée.

## L'écran dit à quoi la règle est réglée

Une description répond au *pourquoi*, jamais au *combien*. Chaque règle porte donc, **sur sa propre ligne**, les réglages qu'elle lit : le libellé du champ mot pour mot, et le champ lui-même à la valeur de l'édition. Un réglage lu par plusieurs règles (la pause, la fenêtre repas) apparaît sur chacune et se modifie à n'importe laquelle : c'est une seule valeur. Le serveur envoie la clé du réglage (`cle`) avec son libellé ; rien ne s'écrit avant « Enregistrer ». Une règle liste **tous** les réglages qu'elle lit (`dureeHebdomadaireMax` en est la raison : son plafond est hebdomadaire, mais la semaine se mesure en travail effectif, qui dépend de la pause). Trois choses n'y figurent pas : le **poids**, qui a sa colonne ; une **constante du Code du travail** (10 h quotidiennes, 11 h de repos, six jours avant le repos hebdomadaire), que la description nomme ; une **donnée de référentiel** (plafond d'une typologie, stand premium, appréciations), où l'écran renvoie par le plancher. L'inventaire est [`ConstraintParameters`](repo:src/main/java/dev/sylvain/planning/solver/ConstraintParameters.java), à côté de `ConstraintCatalog`.

## Quand une règle est en défaut : le geste, pas le poids

**Le catalogue dit le geste, l'écran le rend** ([ADR 0064](repo:docs/decisions/0064-le-geste-d-une-regle-en-defaut-vient-du-catalogue.md)). `ConstraintCatalog` porte, pour chaque règle medium et soft (et les règles dures au levier précis), la liste ordonnée de ses **leviers** (`Lever`, un type, jamais une phrase), et `BlockerPlaybook` traduit chaque levier en navigation positionnée sur le premier écart ; la liste est dans `GET /api/constraints` (champ `actions`). Quatre invariants, testés par `BlockerPlaybookTest` :

- aucune règle medium ou soft n'a le poids pour seul geste : chacune nomme d'abord un levier qui change le plan ou le référentiel ;
- « Baisser l'importance » vient toujours en dernier, jamais sur une règle dure, et plus du tout quand le poids est déjà au plus bas ;
- seul ce bouton parle du poids : le premier geste reprend le conseil de la règle, sauf s'il propose de baisser l'importance ;
- « Régler le plafond » ou « les seuils » n'existe que sur une règle qui lit un réglage (`ConstraintParameters`).

Le « où » vient de la même analyse : `BreachHotspots` croise stand et créneau pour les trois endroits qui rassemblent le plus d'écarts de chaque règle (`hotspots`, des identifiants), et chacun ouvre la page Planning sur ce siège (le passé figé en est exclu). Une règle agrégée sans lieu se rabat sur les stands, puis les jours, les plus touchés. Quand l'écart tombe sur un siège tenu par une seule personne, « Qui peut tenir ce siège ? » devient « Qui peut remplacer ? ».

## Activer et désactiver

La désactivation vaut pour le prochain solve et ne touche ni au poids ni à la logique. Une ligne de `constraint_toggle` porte l'**état explicite** d'une règle (`nom`, `actif`) ; son absence vaut ce que dit le catalogue. Presque toutes les règles sont actives par défaut ; celle que le catalogue livre **éteinte** est dans `ConstraintCatalog.DESACTIVEES_PAR_DEFAUT` : `mineurNecessiteEncadrementMajeur` ([ADR 0041](repo:docs/decisions/0041-encadrement-des-mineurs-eteint-par-defaut.md)), dont l'allumage écrit une ligne. Demander l'état que le catalogue donne déjà **efface la ligne**. Un scénario dit les deux directions : `contraintes.desactivees` et `contraintes.activees`.

L'état est consulté par `ConstraintToggleSupport.actif(...)` **en queue de flux, sur les écarts**, juste avant la pénalité : les écarts se comptent en dizaines là où les sièges se comptent en milliers, et un gardien en tête rendrait la tête impartageable entre règles (`SeatStreams`). Le défaut du catalogue est lu là, pas seulement dans le service : un harnais Java obtient ce qu'obtient une édition intacte. **Une règle dont le flux n'est pas enrobé par `actif` affiche un interrupteur sans effet** : `ConstraintToggleStructurelleTest` échoue sur toute règle du catalogue dans ce cas, et `ConstraintToggleTest` vérifie le mécanisme par famille (même jeu de données pénalisé sans le toggle, exactement zéro avec).

### Qui est présent sur une ligne stand × créneau

Trois règles lisent qui tient un stand à une heure (`standComplexeAvecReferent`, `repartitionMineursParCreneau`, `favoriserMixiteDesNiveaux`) : toutes lisent la même ligne (`SeatStreams`), les places **encore tenues** sur le reste du créneau. La place d'origine d'une place scindée ([ADR 0066](repo:docs/decisions/0066-le-passe-est-fige-a-la-minute.md)) s'arrête là où sa suite commence : celui qui est parti à 9 h 20 n'est ni référent, ni majeur, ni débutant pour l'après-midi.

### Désactiver une règle légale

Le solveur peut alors produire un planning **contraire au Code du travail tout en affichant un score dur à zéro**. Quatre catégories sont protégées (`CATEGORIES_PROTEGEES`, champ `protegee`) : « Légal (mineurs) », « Légal (temps de travail) », « Sécurité (mineurs) » et « Organisation (repas) » ; les autres se décochent sans friction. **Deux seulement sont fondées en droit** (`CATEGORIES_LEGALES`, champ `legale`) : les deux « Légal (…) » ; lever les deux autres engage l'organisateur sans rendre le planning illégal, et la modale ne doit pas le prétendre : elle choisit sa formulation sur `legale`, décidé par le serveur.

L'écran demande une confirmation qui nomme la règle, rappelle ce qui la fonde et reprend la formule des conditions d'utilisation : **l'organisateur reste l'employeur et le responsable** du planning produit. Réactiver ne demande rien. **L'API ne demande rien** : un client MCP ou un `curl` désactive sans la modale, la garde est ergonomique, pas contractuelle. **Confirmation seule, décision assumée** : pas de motif, pas de journal d'auteur (sans notion d'utilisateur, une trace ne serait pas imputable) ; l'écran Règles du planning montre en permanence ce qui est désactivé, et le bandeau partagé le répète là où un solve se lance ou se juge.

## Pondérer une règle

Chaque règle pénalise d'un poids littéral dans son code ; ce défaut est surchargeable par `ConstraintWeightOverrides` sans toucher au Java, en trois couches, la plus proche l'emportant : le déploiement (`planning.constraint-weights.*`, **1 pour une règle dure, 5 pour une règle medium ou soft**, 25 pour la stabilité du plan publié), l'édition (`ponderation_contrainte`), et le scénario quand le fichier épingle son dosage. Le poids va de 1 à 500 ; `0` est refusé. Il se pose par `PUT /api/constraints/{name}/poids` ou l'outil `modifier_contrainte` ([API des règles](api-regles-et-diagnostic.md)).

### L'importance en trois positions

L'écran ne demande pas un nombre : le bloc « Politique de l'organisation » de Règles du planning offre à chaque règle un niveau (obligatoire, ou une préférence **forte, normale ou légère**, de poids 25, 5 et 1) et le bloc « Avancé » trois positions aux préférences (`core/importance.ts`, `ConstraintCatalog.POIDS_FAIBLE/NORMAL/FORT`). Le défaut livré est la position du milieu, pour que « baisser l'importance » ait toujours un sens. Un facteur cinq entre deux positions voisines suffit pour qu'une règle forte passe avant une normale sans écraser les autres de son niveau ([ADR 0057](repo:docs/decisions/0057-importance-d-une-regle-en-trois-positions.md)). Un autre poids reste permis (champ numérique du panneau, « personnalisée »).

### Le niveau : obligatoire ou préférence

Une règle d'organisation a un **niveau choisi par édition** ([ADR 0111](repo:docs/decisions/0111-le-niveau-d-une-regle-est-le-niveau-de-son-poids.md), qui applique [0106](repo:docs/decisions/0106-obligatoire-est-un-niveau-reglable-par-edition.md)). **Obligatoire** : la règle compte au niveau dur, au rang des règles légales ; un plan qui la viole est infaisable et le diagnostic la nomme. **Préférence** : elle compte au niveau medium, au poids de sa position (légère 1, normale 5, forte 25). C'est la **même règle** écrite une fois : seul change l'endroit du score où va son écart. Le niveau se choisit pour les règles moyennes de « Qualité d'organisation », la coupure repas et l'encadrement des mineurs (`niveauReglable`) ; **les règles légales, d'affectation, ad hoc et de verrou restent obligatoires, les préférences souples restent des préférences** : un niveau demandé pour elles est refusé. Une règle obligatoire compte un point dur par écart (son poids stocké est gardé, sans s'appliquer) ; en rendre une obligatoire qu'une édition ne peut pas tenir donne un plan infaisable, que l'analyse de faisabilité dit avant le calcul.

### Ce qui se dose, ce qui ne se dose pas

Les règles qui varient réellement d'un organisateur à l'autre sont les **medium de « Qualité d'organisation »** (`dosable()`) : elles arbitrent du confort contre du confort. Une règle dure est respectée ou le planning est invalide : son poids ne change que la vitesse de convergence, et **repondérer une règle légale ne la rend ni plus ni moins obligatoire** ; elles n'ont que leur interrupteur. Un poids ne change jamais le niveau d'une règle : c'est pourquoi les jours d'affilée existent sous deux formes ([Repos et jours d'affilée](repos-et-jours-d-affilee.md)).

### Garder la trace d'un dosage

Chaque changement d'activation, de poids ou de niveau entre dans le journal des actions (filtre « Règles » : quelle règle, quand, par qui, jamais la valeur), et chaque résolution mémorise le dosage sous lequel elle a été **lancée** : deux plans calculés sous des dosages différents ne se comparent pas à poids égaux, et la comparaison de Versions du plan le signale (une juxtaposition, pas une mesure d'effet).

### Les règles d'équité

`equilibrerCharge` met `loadBalance().unfairness()`, un `BigDecimal` typiquement inférieur à 1, à l'échelle ×10 avant de tronquer en `int` (sans quoi tout déséquilibre modéré tronquait à 0 et le solveur n'avait aucun gradient). Pour « plus ou moins d'importance », passez par `planning.constraint-weights.equilibrerCharge` ; ne touchez à `UNFAIRNESS_SCALE` que pour « plus ou moins de granularité ». `equilibrerCreneauxPenibles` applique la même technique sur les seuls postes épuisants ou premium.

## Le plancher : une règle qui pénalise tout faute de donnée

Une règle dont la donnée mesurée n'existe pas au référentiel (aucun souhait déclaré, aucun référent) peut faire de la majeure partie du score medium une constante, et un organisateur ne peut pas le deviner. Chaque analyse lit donc chaque règle non dure comme un **ratio** `écarts ÷ éléments évalués`, le dénominateur étant le grain de la règle (sièges pourvus pour `souhaitsIncompatibles`, groupes stand × créneau pour `standComplexeAvecReferent`, paires consécutives pour `eviterChangementEmplacementEloigne`, sièges publiés pour `stabiliteDuPlanPublie`). La table est [`ConstraintFloorRules`](repo:src/main/java/dev/sylvain/planning/solver/ConstraintFloorRules.java), exhaustive par test : une règle medium ou soft ajoutée sans ligne fait échouer `ConstraintFloorRulesTest`.

Onze règles n'ont pas de lecture par élément et ne sont jamais un plancher : les correspondances agrégées (`equilibrerCharge`, `equilibrerCreneauxPenibles`), une récompense (`affiniteAdHoc`) et huit règles à **fonction de poids**, où le nombre de correspondances est un écart et non un booléen par élément (un ratio de 1,0 y veut dire « tout le monde est en écart d'une quantité réductible »). Ne sont pas non plus des planchers les cas où la donnée absente rend la règle *inerte* (zéro stand premium, zéro mineur) : elle ne matche rien, « satisfaite » est exact.

**À partir de 95 %** (`FLOOR_THRESHOLD`, pas 100 % : une poignée de sièges échappe toujours), la règle est signalée : une marque dans la colonne Écarts de Règles du planning, et dans son panneau le ratio et la donnée nommée, avec un lien vers l'écran de saisie quand le référentiel n'en contient aucune. Un plancher que rien de tel n'explique est signalé quand même, sans lien, mais demande un échantillon : sous dix éléments évalués (`FLOOR_MIN_SAMPLE`), il n'est pas dit. Un plancher que le référentiel explique est signalé quelle que soit la taille. Le **score hors plancher** (le score brut moins ce que coûtent les règles signalées) est la part qu'une résolution peut faire bouger : il s'affiche à côté du score brut dans l'onglet Calculer et dans la comparaison de Versions du plan (`kpi` ; absent, jamais zéro, avant la mesure). **Rien n'est désactivé** : c'est à l'organisateur de saisir la donnée, baisser le poids ou éteindre la règle ([ADR 0031](repo:docs/decisions/0031-signaler-le-plancher-sans-le-decider.md)).

Ce que ces règles mesurent se lit dans le Diagnostic, onglet Charge (`GET /api/planning/equite`), qui dit colonne par colonne si une règle du solveur la pèse et si elle est active : les heures de soirée, de week-end ou de jour férié n'y sont mesurées par aucune règle. Les heures de week-end et de jour férié sont attribuées en entier à la date du créneau (comme la semaine ISO par `Creneau.semaineIso()`) ; seules les heures de soirée sont au prorata, la soirée étant une heure de la journée et non une journée.
