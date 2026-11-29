# Règles de couverture et de confort

Vous savez ce que lisent et ce que coûtent les règles qui ne viennent pas du Code du travail : polyvalents, quotas par typologie, temps de trajet, covoiturage, seuils de qualité, stabilité d'un plan déjà publié, et la manière dont toutes traitent un passé déjà vécu.

## Typologie polyvalente et réserve de polyvalents

Au plus une typologie porte le drapeau `polyvalent` (index unique partiel). Un animateur qui la possède dans ses compétences est **polyvalent** :

- `hasCompetenceFor(stand)` renvoie vrai pour n'importe quel stand : il n'est jamais pénalisé par `appreciationIncompatible` ;
- il est exclu de `limiterTypologiesDistinctesParAnimateur`, car le disperser est sa raison d'être ;
- `preserverBufferPolyvalents` pénalise chaque créneau où il ne reste aucun polyvalent libre.

Cette dernière règle est **volontairement en tension** avec `equilibrerCharge` : un polyvalent laissé en réserve déséquilibre mécaniquement la charge. L'arbitrage est porté par les niveaux : soft contre medium, l'équilibrage l'emporte sauf à égalité. Tant qu'aucune typologie n'est polyvalente, la règle ne coûte rien. Le polyvalent est un renfort, pas un spécialiste ([ADR 0017](repo:docs/decisions/0017-fragilite-le-ninja-est-un-renfort-pas-un-specialiste.md)).

## Un quota par typologie

Une typologie peut porter un plafond, `maxCreneauxParAnimateur`, saisi sur sa fiche ; vide, « pas de plafond ». La règle dure `plafondCreneauxParTypologie` le fait respecter ([ADR 0042](repo:docs/decisions/0042-quota-par-typologie-sur-la-typologie.md)). Deux choix à connaître :

- **L'unité est le créneau**, pas l'heure : quatre créneaux d'une heure et quatre de six heures pèsent pareil.
- **Un poste compte pour chaque typologie que son stand propose**, pas pour celles que son animateur maîtrise. On tient le jeu auquel on est assis, que la fiche le mentionne ou non. C'est le choix inverse de `limiterTypologiesDistinctesParAnimateur`, qui lit l'intersection : celle-là parle de ce qu'une personne doit apprendre, celle-ci de ce qu'un jeu consomme.

La portée est l'**édition entière**, jamais la journée ni la semaine. La règle étant dure, un plafond trop bas rend l'édition infaisable plutôt que dépassé : le diagnostic nomme alors qui, quelle typologie, combien de créneaux pour quel plafond. La page Typologies porte la lecture correspondante (animateurs réellement affectés, postes, heures, écart avec ceux que le référentiel apprécie).

## Le temps de trajet entre deux postes

`eviterChangementEmplacementEloigne` ne regarde que deux postes qui se touchent et juge 300 m à vol d'oiseau sans notion de temps ; `limiterEmplacementsParJour` compte les zones d'une journée sans ordre ni distance. `trajetInsuffisantEntrePostes` comble ce trou. Le temps de marche entre deux emplacements géolocalisés vaut **distance à vol d'oiseau × facteur de détour ÷ vitesse de marche**, arrondi à la minute supérieure : 1 000 m à 4 km/h avec un facteur 1,3 font 20 min. Pour deux postes consécutifs d'un même animateur le même jour, sur deux emplacements différents, séparés par un battement **strictement positif**, chaque minute qui manque au battement au-delà de la tolérance coûte un point medium : 10 min de battement pour 20 min de trajet et 5 min de tolérance coûtent 5, une pente à descendre.

- **Pas de double compte** : une paire à battement nul reste l'affaire de `eviterChangementEmplacementEloigne`, une paire est jugée par l'une ou l'autre ; seules deux vacations consécutives forment une paire.
- **Pas de service d'itinéraire** (ni OSRM ni Google) : aucune dépendance réseau, aucune donnée envoyée à un tiers, un calcul déterministe. Le facteur de détour est le levier d'un site où l'on contourne.
- **Medium et dosable, pas dure** : un trajet serré est un inconfort, la vitesse une estimation, aucune base légale.
- Un stand sans emplacement, ou un emplacement sans coordonnées, rend la règle inerte : un trajet inconnu n'est ni court ni long.

La vérification des enchaînements (`GET /api/planning/enchainements`, `consulter_repas_pauses`, section `enchainements`) lit le plan persisté avec le même calcul mais un filet plus large : toutes les paires consécutives, battement nul et passé compris ; elle signale aussi un battement qui est la pause légale quand le trajet en mange une part (« trajet pris sur la pause »).

## L'arrivée groupée (covoiturage)

Des bénévoles viennent à plusieurs dans une même voiture et repartent ensemble. `affiniteAdHoc` ne sait pas le dire : trop stricte pour une voiture (qui n'a pas besoin du même stand) et trop faible (rien n'y aligne les heures). `arriveeGroupee` lit, pour chaque ajustement `ARRIVEE_GROUPEE` (2 à 4 membres), chaque paire du groupe et chaque jour :

- si un membre travaille et pas l'autre : **forfait de 120 minutes**, car « les mêmes jours » pèse autant que « les mêmes heures » ;
- si tous deux travaillent : les minutes d'écart entre leurs **premiers débuts** au-delà de la tolérance (30 min par défaut, réglable sur la ligne de la règle), plus celles entre leurs **dernières fins**. Ce sont les fenêtres effectives, lues sur le même pliage (animateur, jour) que `eviterFermeturePuisOuverture` : une pause ou une coupure repas au milieu de la journée ne change rien.

Un membre qui arrive 45 min après l'autre coûte 15 : par paire et par jour, en minutes, une pente et non un mur. La règle est **soft et non medium** : un confort qui doit céder devant `equilibrerCharge`, les souhaits et toutes les règles légales ; un jour entièrement passé n'est plus facturé.

Des indisponibilités déclarées différentes rendent certains jours inévitablement désalignés : l'onglet Covoiturage des Disponibilités les compte avant la validation, l'écriture de l'ajustement avertit (par id) et la liste de cohérence le rappelle. La page Problèmes liste les jours désalignés par groupe, et l'espace dit à chacun, jour par jour, si son covoiturage tient, sans détailler les postes des autres.

## Les seuils de qualité

Les règles de « Qualité d'organisation » lisent leurs seuils dans `ParametresQualite`, **persistés par édition**, réglés dans Paramètres, onglet Organisation (la ligne de la règle qui les lit y renvoie). Le bloc `planning.contraintes.*` donne les valeurs d'une édition qui ne les a jamais réglés, et un scénario les emporte dans `parametres.organisation:`. La liste des seuils et leurs défauts est dans [vacations, paramètres légaux, repas et qualité](parametres-legaux-et-qualite.md#les-paramètres-de-qualité). Aucun n'a de plancher d'ordre public : ce sont des conforts que l'organisateur arbitre ; laisser les deux heures de service vides est une réponse légitime ([ADR 0031](repo:docs/decisions/0031-signaler-le-plancher-sans-le-decider.md)). Le raisonnement sur 22 h et 10 h est dans [Repos et jours d'affilée](repos-et-jours-d-affilee.md).

## Stabilité du plan publié

`stabiliteDuPlanPublie` (medium, « Qualité d'organisation », dosable) répond à un constat : un calcul relancé après publication déplaçait des dizaines de personnes déjà prévenues pour un gain d'équité marginal ([ADR 0025](repo:docs/decisions/0025-stabilite-du-plan-publie.md)). **Ce qu'elle compte** : un point medium par siège dont le titulaire n'est pas celui que le plan publié avait sur ce stand et ce créneau, un point par personne à qui la publication dirait « votre emploi du temps a changé ». Les faits sont les sièges du dernier instantané publié (`AffectationPubliee`), chargés par `SolveRunner.prepareProblem` avant chaque résolution et diagnostic, jamais envoyés par un client. Un siège publié laissé vide coûte autant qu'un remplacement : c'est ce qui empêche le solveur d'attirer gratuitement un titulaire sur une ligne neuve en laissant un trou derrière lui.

**Ce qu'elle ne compte pas, délibérément** : rien tant que rien n'a été publié (la règle est muette) ; un stand ou un créneau créé après la publication (personne n'y a été prévenu de rien) ; un siège ajouté sur une ligne publiée compte son nouvel occupant, une personne à prévenir. **Ce qu'elle ne peut pas faire** : elle est medium, une règle dure ou une indisponibilité l'emporte toujours (`PlanningHardConstraintsTest.publishedSeatsNeverOutweighAHardRule`), et elle ne fige rien (pour figer, il y a les verrouillages et la replanification incrémentale). **Son poids par défaut est l'importance forte (25)** (`planning.constraint-weights.stabiliteDuPlanPublie`) : `equilibrerCharge` produit des milliers de points, donc à poids égal la stabilité pèserait peu ; elle se dose par édition et s'éteint par l'interrupteur.

### Faire tenir la faisabilité malgré la stabilité

Quand un changement ajoute des sièges (un stand nouveau ouvert toute la journée), pourvoir un siège neuf aux heures pleines demande une chaîne de déplacements que chaque point de stabilité rend infranchissable pas à pas. Trois mécanismes y répondent :

- la phase de faisabilité porte un sélecteur *ruin and recreate* restreint aux sièges de l'heure d'un trou (`HoleNeighbourPosteFilter`, `solverConfig.xml`), qui évalue la chaîne comme un seul mouvement ;
- dès qu'un plan est publié et que la règle est active, la résolution se fait **en deux étapes dans le même job** : la faisabilité d'abord, stabilité pesée à zéro en mémoire, au plus deux tiers du budget ; puis le polissage, stabilité rétablie, qui rend leurs sièges publiés à autant de personnes que possible. Le récapitulatif de l'onglet Calculer le dit, avec le nombre de places rendues ([ADR 0067](repo:docs/decisions/0067-la-faisabilite-avant-la-stabilite-apres-publication.md)) ;
- un autre trou résiste au *ruin and recreate* parce que sa chaîne passe par un autre jour de la semaine : `WeekRelocationMoveIteratorFactory` joue la chaîne entière comme un seul mouvement, avec des collègues éligibles au sens de `EligibleAnimateurMoveFilter` ; quand l'édition tient les jours d'affilée en dur, le jour rendu peut être de l'autre semaine.

**Une grille qui change retire sa prise à la règle** : une dérivation ou un calendrier de gabarits qui remplace la grille (le plan enregistré part avec) rebat toutes les lignes stand × créneau ; un stand ajouté ne déplace pas les autres. **Le compte à côté du score** : chaque résolution rend `impactPublication.personnes`, le nombre de personnes que la publication préviendrait, calculé comme la publication le calcule (une personne qui change deux sièges compte deux points et une personne) : l'écran montre ce compte.

## Compté, non reproché : le passé

Pendant l'événement, une résolution reçoit les places des créneaux déjà commencés **reprises du plan enregistré et épinglées** : le passé est figé ([ADR 0044](repo:docs/decisions/0044-le-passe-est-fige.md), mécanique dans [plan, verrous et publication](plan-verrous-et-publication.md)). Ces places portent un drapeau `passe` que chaque règle lit selon une seule logique :

- une place passée **compte** : elle reste dans chaque flux, groupe et jointure (ce que quelqu'un a travaillé hier conditionne le repos dû cette nuit, les heures restantes de la semaine, les jours d'affilée) ;
- une place passée n'est **jamais reprochée** : une correspondance dont toutes les places sont passées (un trou d'hier, un mineur la nuit hier, une coupure repas manquée hier) est de l'histoire que le solveur ne peut pas réparer, et la facturer empêcherait un avenir faisable d'atteindre zéro dur. Une correspondance n'est facturée que si au moins une des places qu'elle implique n'est pas passée.

**Un plancher medium pendant l'événement, assumé.** `equilibrerCharge` et `equilibrerCreneauxPenibles` mesurent l'édition entière, places passées comprises, et ne sont facturées que tant qu'une place est à venir ; mais la résolution ne bouge plus que l'avenir : un écart creusé avant aujourd'hui ne se rattrape pas, et le score medium garde un plancher qu'aucune relance ne ramène à zéro. Il n'est ni signalé comme les [planchers par règle](doser-et-desactiver-les-regles.md) ni soustrait : le score d'un solve pendant l'événement se compare au précédent, pas au zéro. Ne mesurer l'équilibre que sur l'avenir inverserait la règle : l'animateur déjà chargé hier redeviendrait « à charger » demain.
