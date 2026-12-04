# Lancer, suivre et arrêter un calcul par l'API

> **En bref**
>
> - Lancer un calcul (complet, en file ou incrémental), prévoir ce qu'il va recevoir, le suivre en direct, lire ce qu'il laisse derrière lui (plan précédent, versions, comparaison A/B) et éviter ses pièges : budget, redémarrage, point de départ.
> - À lire avant d'écrire un client de calcul : les quatre lancements passent par `SolvePipeline`, un seul job tourne à la fois pour toute l'instance, et le budget est celui de l'instance, résolu à la soumission.
> - Piège : un `409` de lancement ne porte un job que pour le calcul déjà en cours (distinguez par la forme du corps), et un arrêt du serveur ne remplace le plan enregistré que si le plan partiel le bat strictement.

Vous saurez lancer un calcul (complet, en file ou incrémental), prévoir ce qu'il va recevoir, suivre sa progression en direct, lire ce qu'il laisse derrière lui (plan précédent, versions, comparaison A/B) et éviter ses pièges : budget, redémarrage du serveur, point de départ. La mécanique interne du solveur est dans [le calcul du planning](comment-le-planning-est-calcule.md).

## Quatre lancements, un seul parcours

Le calcul synchrone, l'asynchrone depuis un problème envoyé ou depuis le référentiel, et l'incrémental passent tous par [`SolvePipeline`](repo:src/main/java/dev/sylvain/planning/service/solve/SolvePipeline.java) : capturer le plan sur le point d'être écrasé, construire le problème, résoudre, persister, diagnostiquer, alimenter l'écran Règles du planning, écrire la ligne de KPI, annoncer la fin si l'édition l'a demandé. Un chemin qui s'arrêterait avant laisserait cet écran sur l'analyse du calcul précédent sans erreur.

**Le passé est figé** ([ADR 0044](repo:docs/decisions/0044-le-passe-est-fige.md)) : les places des créneaux déjà commencés sont reprises du plan enregistré et épinglées, et comptent dans les règles sans jamais être reprochées ([le détail](horaires-et-fenetres-des-stands.md#le-passé-est-figé)), y compris pour un problème envoyé dans le corps. Un calcul dont toutes les places sont passées est refusé : le job finit `FAILED` avec « Rien à planifier : tous les créneaux sont déjà commencés… » dans `error`, sans alerte de panne. `PASSE_FIGE=false` coupe la règle.

### Un seul calcul à la fois

Un seul job de résolution tourne pour toute l'application. Les autres sessions voient le job actif par `GET /api/jobs/active` et reçoivent `409` à un second lancement, le corps portant le job en cours. C'est le seul `409` de lancement dont le corps est un job : le quota horaire et la file plafonnée d'une instance publique (`SOLVER_MAX_SOLVES_PER_HOUR`, `SOLVER_MAX_QUEUED_JOBS`, [le réglage du calcul](../installer/calcul-du-planning.md)) et le référentiel figé répondent `409` avec un simple `{ message }` : distinguez-les par la forme du corps (un `id` et un `status`), pas par le statut.

## Le budget

Le budget est celui de l'**instance** (ADR 0110), le même pour toutes les éditions : `planning.solver.seconds-limit` et `planning.solver.unimproved-seconds-limit`, que `GET /api/parametres/calcul` expose sous `instance` avec le plafond d'un lancement (`maxSecondsLimit`, `SOLVER_SECONDS_LIMIT_MAX`). Aucune écriture ne le change : `PUT /api/parametres/calcul` ne règle que le mail de fin de résolution. Trois pièges :

- **un plafond refuse, il ne tronque pas** : une durée au-dessus est refusée en `400` qui cite le plafond (`?seconds=` comme `secondes` MCP) ;
- **le plateau reste conditionné à la faisabilité** : l'arrêt est « faisable ET N secondes sans amélioration ». Un `?seconds=` explicite, différent de la durée de l'instance, veut dire « exactement cette durée » : pas de plateau ;
- **un job garde le budget de son lancement**, résolu à la soumission. La replanification incrémentale a sa durée propre (60 s sans `?seconds=`) et pas de plateau, sous le même plafond.

## Prévoir ce que le calcul va recevoir

`GET /api/planning/volumetrie` (MCP `consulter_besoin`, section `volumetrie`) décrit le problème que le prochain calcul construirait : `animateurCount`, `posteCount` (un poste par siège), `contrainteAdHocCount`, `hoursToFill` (durées effectives, fermetures déduites) et `hoursAvailable`, le plafond légal de ce que les animateurs peuvent travailler les jours de l'événement (par animateur et par semaine ISO, au plus six jours non indisponibles, chacun au plafond quotidien de son âge, le tout borné par le plafond hebdomadaire). Leur rapport est un plafond et non une prévision : compétences, repos et pauses en retranchent encore, et un taux proche de 1 annonce déjà un planning infaisable. Les postes ne dépendent que des stands et des créneaux : comptés avant toute saisie d'animateur (`hoursAvailable` vaut zéro), tout à zéro sans stand ni créneau. `GET /api/staffing` fait de même (`referentielsManquants`) ; `GET /api/feasibility` et `GET /api/fragilite` disent au contraire que rien n'est réalisable sans animateur, et `GET /api/feasibility` dit aussi une édition sans créneau ou dont aucun stand n'ouvre : rien à pourvoir n'est pas un feu vert.

### Le besoin en animateurs

`GET /api/staffing` (MCP `consulter_besoin`, section `borne`) rend des **minimums prouvés** : aucune équipe plus petite ne tient les sièges. Trois chiffres se lisent autrement qu'il n'y paraît :

- `mineursMax` est un plafond, calculé pour `effectifReference` (le minimum, ou les animateurs saisis s'ils sont plus nombreux) : il ne dit jamais combien de mineurs recruter, et ignore les jours d'affilée et les 4 h 30 de travail continu des mineurs ;
- `absentsMax` (par jour) et `budgetIndisponibilites` (par semaine) se lisent contre le même effectif, au-delà du jour de repos que chacun doit déjà prendre (`indisponibilitesAuDela` compte les jours déclarés au-delà) ;
- `joursConsecutifsMax` n'est lu que si `maxJoursConsecutifsTravailles` est obligatoire, `null` sinon : une préférence peut être enfreinte, elle ne doit pas faire recruter.

`POST /api/staffing/verification` lance par défaut un calcul des sièges avec une **équipe fictive** (`majeurs`, `mineurs` de seize ans, tous disponibles et compétents partout) et répond `202`. Avec `calcul: false`, il répond **par la borne exacte** : il compare l'effectif demandé au minimum exact et aux majeurs que la journée la plus exigeante demande, et rend `202` avec une vérification déjà `TERMINEE` (`methode: BORNE`, `minimum`), sans calcul ni quota. Cette réponse dit « au moins N », jamais « un plan existe ». Sans rien dire, la requête reçoit le défaut de l'instance, `planning.staffing.verification-default` (`calcul`, ou `borne` quand la borne égalera le calcul sur toute la gamme : [ADR 0098](repo:docs/decisions/0098-la-borne-exacte-s-affiche-d-abord-le-calcul-reste-le-defaut.md)). `GET /api/staffing/verification` rend la dernière vérification, ou `204`. Sans `dureeSecondes`, la durée est celle d'une résolution de l'édition (minimum 10 s) ; le calcul tourne sur le moteur de l'instance et s'arrête dès qu'un plan est réalisable ([ADR 0071](repo:docs/decisions/0071-le-besoin-en-animateurs-un-minimum-exact-verifie-par-une-equipe-fictive.md)). À savoir :

- ni le plan, ni les animateurs, ni la file ne sont écrits ; la vérification est conservée (`verification_besoin`) ;
- une vérification à la fois, toutes éditions confondues, et aucune pendant un calcul : une seconde demande reçoit `409`, et un calcul qui démarre (`SolveStarting`) l'interrompt, lue alors en `ECHEC` avec la raison. Elle voyage dans le flux d'état (champ `verification`) ;
- **un échec ne prouve rien** : `realisable: false` dit seulement qu'aucun plan complet n'a été trouvé dans le temps imparti. `posteDoitEtrePourvu` est toujours tenue ;
- les exceptions ad hoc et le plan publié sont laissés de côté, car ils nomment des personnes que l'équipe fictive ne contient pas. Le plan en place sert de point de départ : chaque animateur réel passe à un membre fictif, majeur à majeur, mineur à mineur, les plus chargés d'abord.

`GET /api/solve/entrees` compte en une lecture ce que l'onglet Calculer annonce sous « Ce calcul tiendra compte de » : `pendingDeclarations` (déclarations de disponibilité **en attente**, que le calcul ne verra pas, car il lit les fiches), `changesSinceSolve` (actions journalisées depuis le plan persisté, 0 sans plan) et `disabledRules` (règles livrées actives que l'édition a éteintes).

## La file d'attente

![Cycle de vie d'un job de résolution](repo:docs/diagrammes/job-etats.svg)

<sub>Source : [`diagrammes/job-etats.puml`](repo:docs/diagrammes/job-etats.puml).</sub>

`enFile=true` met la tâche en file au lieu de la refuser, en FIFO. Statuts : `QUEUED`, `PENDING`, `RUNNING`, `COMPLETED`, `FAILED`, `CANCELLED`, `INTERROMPU`. Le problème est construit au **démarrage effectif**, pas au clic, et une tâche en file ne tient pas le solveur : la saisie reste ouverte sur l'édition visée. Un doublon (même édition, même type, déjà planifié) est refusé en `409`, mais planifier un calcul de l'édition en cours de calcul reste permis (« refais-le avec ce que je viens de corriger »).

Ce qui est persisté (`solver_job`) est l'**intention** (type, budget, édition, périmètre), jamais l'état du solveur. Un redémarrage perd le calcul en cours, dont le job passe en `INTERROMPU`, état terminal pour ne pas garder le verrou global ; le résultat n'étant pas stocké, un job restauré expose `result: null`. `planning.jobs.reprise-au-demarrage=false` coupe la reprise.

**Un arrêt du serveur n'écrase pas le plan.** Quand le conteneur s'arrête sous un calcul, Timefold rend sa meilleure solution comme si le budget était épuisé : ce n'est pas un calcul abouti. Le job finit `INTERROMPU`, jamais `COMPLETED`, et le plan partiel ne remplace le plan enregistré que s'il le **bat strictement** (dur, puis medium, puis soft) ou s'il n'y en avait pas. `result.interruption: { partialPlanKept, partialScore, persistedScore }` le dit à un script ; plan écarté, ni ligne de KPI ni courriel de fin. Un calcul qui ne respecte pas les quelques secondes laissées au solveur est retrouvé `RUNNING` au démarrage suivant et passe par le cas précédent.

## Le point de départ

`POST /api/solve/async/reference-data?reamorcage=AUTO|PLAN_COURANT|AUCUN` choisit d'où part un calcul complet. `AUTO`, le défaut, repart du plan enregistré s'il existe, de zéro sinon ; `PLAN_COURANT` l'exige (le job échoue sans plan) ; `AUCUN` est le départ à froid. Une valeur inconnue répond `400`. Le choix est persisté avec le job.

Repartir du plan ne l'épingle pas : chaque siège reçoit l'animateur que le plan lui donnait et reste mobile, seuls les verrouillages explicites sont figés, ce qui sépare ce réamorçage de la replanification incrémentale. Le solveur score la solution de départ en premier et garde la meilleure vue : à données égales, le résultat ne descend jamais sous le plan de départ. Un siège dont le titulaire a disparu ou s'est déclaré indisponible repart vide. Le défaut n'est pas le départ à froid, même pour un script ou un assistant, car il peut finir sous le plan déjà en base ; il se demande. Un plan de départ infaisable n'achète aucun raccourci : la terminaison sur faisabilité ne se déclenche pas.

Le résultat restitue ce qui a été fait :

- `reamorcage: { mode, postes, postesLiberes, postesPasses, postesPassesVides }`, `mode` valant `PLAN_COURANT` ou `AUCUN`, jamais `AUTO` ; absent quand le problème est venu dans le corps. `postesPasses` compte les places déjà commencées, épinglées quel que soit le mode, `postesPassesVides` celles qui ne tiennent personne (un avertissement) ;
- `previousPlan`, voir plus bas ;
- `impactPublication: { personnes, publieLe }` : combien de personnes verraient leur emploi du temps changer par rapport au dernier plan publié, `null` tant que rien n'est publié : le compte à lire avant de publier (la règle `stabiliteDuPlanPublie` le tient bas, [les règles](pourquoi-ces-regles.md)).

## Suivre un calcul en direct

`GET /api/jobs/stream` pousse en server-sent events l'agrégat `{ active, file }`. Le premier événement arrive à la connexion, sans attendre une transition, et chaque événement est un instantané entier. Un `heartbeat` toutes les 20 s (`JOBS_STREAM_HEARTBEAT`) porte aussi la ligne `:keep-alive`, sans laquelle un proxy ferme une connexion silencieuse ; `EventSource` n'exposant pas le commentaire seul, le navigateur reprend la main après un silence d'environ deux heartbeats.

### La courbe de score

Le même flux porte l'événement `score` : les points (temps écoulé, hard, medium, soft) que Timefold annonce par `bestSolutionChanged`. `GET /api/jobs/score` rend la même courbe d'un bloc ; rien n'est persisté. Timefold n'annonçant une meilleure solution que si le score s'améliore strictement, un calcul qui plafonne cesse de produire des points : la **durée voyage donc à part** (`dureeMs`, à l'horloge), bord droit où le navigateur prolonge la dernière valeur à plat, le plateau. Un calcul en cours émet un événement à chaque tick, même sans point (`points: []`) ; une courbe terminée se tait. L'échantillonnage est borné côté serveur : un point par seconde au plus (le plus récent de la fenêtre) et 400 points au plus (au-delà, la série est divisée par deux et l'intervalle double ; rythme `JOBS_STREAM_SCORE`, 1 s). Les annonces d'une solution non initialisée sont ignorées : leur score décrit une affectation partielle et dessinerait une falaise.

Timefold n'annonce une meilleure solution que lorsque le score s'améliore strictement : un calcul qui plafonne cesse de produire des points, justement l'état que l'écran doit montrer. La **durée voyage donc à part** (`dureeMs`, à l'horloge) : c'est le bord droit, le navigateur y prolonge la dernière valeur à plat et ce segment est le plateau. Un calcul en cours émet par conséquent un événement à chaque tick, même sans nouveau point (`points: []`) ; une courbe terminée se tait.

Les événements `score` sont des **deltas** : `depuis` est l'indice du premier point envoyé (`0` remplace tout : connexion neuve, nouveau calcul ou série divisée ; sinon on ajoute à cet indice), et `generation` change dès que la série cesse d'être une extension d'elle-même. Trois précisions :

- `EventSource` ne pose pas d'en-tête, donc le flux n'a pas d'édition : chaque événement porte l'`editionId` du calcul et le navigateur n'affiche que la courbe de son édition. `GET /api/jobs/score` filtre côté serveur et répond `204` pour une autre édition ;
- un événement `score` **sans `jobId`** veut dire « il n'y a plus de courbe », envoyé une fois par connexion (redémarrage) ;
- la courbe se ferme à la fin du job (succès, échec, annulation) : dernier score ajouté, `dureeMs` figé, `termine` à `true`. Un job annulé avant que son solveur ait démarré ne touche pas la courbe.

### L'instant de faisabilité

Le premier plan faisable (zéro dur) arrive souvent bien avant la fin : le planning est alors utilisable, le reste est de la qualité. Le job le porte dans `feasibleAtSeconds` (`JobView`, `consulter_calcul`), `null` tant que le plan ne l'est pas, et pousse un événement d'état à cet instant. « Arrêter et garder ce plan » n'est que l'arrêt ordinaire, le solveur gardant toujours le meilleur plan. Un calcul qui part déjà d'un plan à zéro dur ne dirait rien (Timefold n'annonce que les changements) : le plan de départ complet est donc noté une fois avant le démarrage (`SolveListener`).

## La replanification incrémentale

`POST /api/solve/incremental/async` repart du plan persisté, épingle ce qu'un changement tardif n'a pas invalidé et ne recalcule que le reste. Le corps est facultatif et **élargit** le périmètre : `animateurIds`, `jours` et `standIds` forment une union ; sans corps, c'est ce que les changements ont invalidé plus les postes vides. Le job échoue sans plan à reprendre. Les places déjà commencées sont épinglées, jamais rouvertes (`jours` nommant une journée passée ne rouvre rien), comptées dans `statistiques.postesPasses` et `postesPassesVides`, et une replanification dont toutes les places sont passées est refusée comme le calcul complet. Mécanisme : [verrous, gel et replanification](plan-verrous-et-publication.md).

## Versions et comparaison A/B

Un seul plan est persisté par édition ; les **versions** sont la seule persistance capable d'en garder plusieurs ([ADR 0108](repo:docs/decisions/0108-un-seul-type-version-a-trois-origines.md)). Trois origines, dites par `origine` : `MANUELLE`, `AVANT_CALCUL` (prise d'office : le filet anti-écrasement avant chaque calcul) et `PUBLIEE` (ce que les animateurs ont reçu). Routes : `/api/planning/versions` ; la racine 3.x des instantanés et le champ `automatique` ont quitté l'API en 5.0. Les automatiques sont purgés au-delà des N derniers (`planning.snapshots.automatiques-conservees`, 5), ceux créés à la main jamais.

Le résultat d'un calcul nomme cet instantané et son score : `previousPlan : { snapshotId, score, degraded }`. `degraded` compare les deux scores dans l'ordre de Timefold (dur, medium, soft) et vaut `false` dès qu'un des deux manque ou est illisible : mieux vaut ne rien affirmer qu'une fausse alerte. `previousPlan` est `null` au premier calcul d'une édition.

### Fraîcheur et restauration

Un instantané dit s'il est encore à jour (`perime`, `referenceModifieLe`) : le référentiel porte la date de sa dernière mutation (`edition.reference_modifie_le`, écrite par [`ReferenceDataChangeTracker`](repo:src/main/java/dev/sylvain/planning/service/ReferenceDataChangeTracker.java)) et un instantané capturé avant elle est périmé. Cette date est persistée : en mémoire, un redémarrage la lirait « jamais modifié », donc « à jour », et un faux « à jour » coûte le plus devant *Restaurer* ([ADR 0038](repo:docs/decisions/0038-fraicheur-du-referentiel-persistee.md)).

`POST /api/planning/versions/{id}/restore` répond `409` **sans rien écrire** dans trois cas :

- une **référence a disparu** : le corps liste lesquelles (vérifié en premier, un instantané étant le plus souvent périmé parce que des ids ont disparu) ;
- l'instantané est **périmé** : `perime: true` et la date. Le geste se rejoue avec `?forcer=true` (le plan reste restaurable, il ne décrit plus le référentiel d'aujourd'hui) ; `forcer` ne lève que ce refus ;
- un calcul tient le solveur **de cette édition** : il écraserait le plan remis en place. Le corps est celui des écritures du référentiel, avec le job nommé ; la garde est dans le service, partagé avec `restaurer_version` ; un calcul d'une autre édition ne refuse rien.

### Publication et suppression

Un instantané peut porter l'état « publié » (`publieLe`) : le plan que les animateurs ont reçu, qui sort de la purge. Une restauration remet le plan avec le dosage sous lequel il avait été calculé. Un refus `409` à la suppression :

- **la dernière publication** : l'espace la lit, et la supprimer reprendrait sans un mot ce qui a été annoncé. Les publications remplacées se suppriment comme n'importe quel instantané ;

Le repère de comparaison d'une personne différée (`animateur.plan_notifie_id`) peut désigner l'une de ces publications : la supprimer la fait relire « jamais prévenue », et sa prochaine publication lui annoncera son planning entier plutôt que ses écarts.

### Comparer deux plans

`GET /api/planning/versions/compare` ne déclenche **aucun calcul** : il lit des KPI mesurés à la capture. `GET /api/planning/versions/comparables` traverse les éditions, d'où `editionsDifferentes` (une variante est une autre édition : pas une anomalie, mais l'interface doit le dire). Dans `diffViolations`, `null` signifie **non mesuré**, jamais zéro, et `kpiRecalcule` marque le mode dégradé d'un instantané sans KPI stockés (couverture et volumétrie exactes, écarts non mesurés).

**Deux plans calculés sous des dosages différents ne se comparent pas à poids égaux** : `dosagesDifferents` le dit quand les deux `kpi.dosage` sont connus et diffèrent. Un instantané porte aussi les consignes en vigueur à sa capture (`consignes`, par date) : `null` veut dire **inconnu**, un tableau vide « il n'y en avait pas ». `consignesDifferentes` reste à `false` dès qu'un côté ne sait pas, et signale quand une différence vient d'une bande qu'un arrêté a fermée plutôt que d'un réglage du solveur ([les consignes](api-planning-et-publication.md#consignes)).
