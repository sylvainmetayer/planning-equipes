# Tester le solveur : scénarios, banc, moteur direct et mutation

> **En bref**
>
> - Où vivent les scénarios de test et lesquels tournent par défaut, comment mesurer une résolution ou une variante de règles avant de la committer, comment les deux moteurs sont tenus d'accord et comment la mutation éprouve les tests de contraintes.
> - À lire avant de toucher au solveur, à un scénario ou à une règle : tout scénario vit à plat dans `src/main/resources/scenarios/`, et un test `scenario-lent` doit être nommé dans une liste `-Dtest` de `scenario-tests.yml`.
> - Invariant : `HandSearchCoverageStructuralTest` et `HandSearchDifferentialTest` échouent par son nom sur une règle que les deux moteurs ne scorent pas pareil, et un mutant survivant se tue par un cas de test, jamais en baissant le seuil de mutation.

Vous saurez où vivent les scénarios de test et lesquels tournent dans la suite par défaut, comment mesurer une résolution ou une variante de règles avant de la committer, comment les deux moteurs sont tenus d'accord et comment la mutation éprouve les tests de contraintes.

## Où vivent les scénarios

Tous les scénarios (fixtures écrites à la main, gamme, cas extrêmes) sont à plat dans le seul dossier `src/main/resources/scenarios/`. Aucun sous-dossier, aucun second dossier `scenarios/` ailleurs sur le classpath : `ScenarioYamlReader.scenarioPath` refuse un nom qui porte un composant de chemin, et `getResource("scenarios")` ne rend que la première occurrence du classpath, jamais leur union. Un fichier rangé autrement est un fichier que personne ne peut charger depuis la carte « Exemples » de Fichiers › Importer. Un fichier ajouté au dossier y apparaît sans rien coder ; son libellé lisible et sa phrase (et leur traduction) s'ajoutent dans `pages/imports/exemples.ts`.

Côté tests, `ScenariosLivres` est la seule lecture de ce dossier :

- `all()` : tout, pour les contrôles qui valent pour chaque fichier (validateur, binder) ;
- `references()` : les fixtures écrites à la main seulement, pour les tests différentiels qui figent une forme canonique par fichier (une référence engendrée pour un fichier engendré ne serait lue par personne) ;
- `noms(prefixe)` : la gamme ou les extrêmes, pour leurs contrôles de catalogue.

## Ce qui est lent est étiqueté

Les tests de cette classe de poids sont étiquetés `@Tag("scenario-lent")`, exclus de `./mvnw test` et `verify` par la propriété `test.excludedGroups` du `pom.xml` et du workflow principal. `./mvnw test -Pscenario-tests` lève l'exclusion (les `scenario-extreme` restent exclus), éventuellement restreint par `-Dtest=…`. `festival-realiste-canicule.yaml` et `festival-hivernal.yaml` sont des fixtures réelles anonymisées, écrites avant les plages, leurs stands portent encore des horaires récurrents : le lecteur les convertit en plages (maillon 4 → 5, [ADR 0104](repo:docs/decisions/0104-les-horaires-d-un-stand-sont-une-liste-de-plages-datees.md)), si bien qu'un harnais en Java pur n'a plus rien à développer avant de construire les postes. `ShippedSchedulesDigestTest` garde, pour chacun des scénarios livrés, le condensé des fenêtres que la 3.x en tirait jour par jour.

La CI les joue seulement quand quelque chose qui peut casser la convergence change : `.github/workflows/scenario-tests.yml` se déclenche sur `solver/`, `domain/`, `solverConfig.xml`, `application.properties`, les fichiers de scénario, la borne du besoin (`StaffingAnalyzer`) et `pom.xml`. Gardez cette liste de chemins à jour quand ces fichiers bougent : un réglage du solveur livré sans que ces tests aient tourné est le trou que ce workflow ferme.

Ce workflow nomme ses classes à la main, dans ses listes `-Dtest` : un test étiqueté `scenario-lent` qu'on oublie d'y ajouter ne tourne nulle part. Nommez-le dans la liste du job qui en a la charge, `Classe#méthode` quand la classe mêle cas par défaut et cas lent. `ScenarioTestsWorkflowStructuralTest` refuse une classe ou une méthode lente qu'aucune liste ne lance, sauf si son absence est argumentée dans le test (les bancs, qui se sautent sans leur propriété système), ainsi qu'une entrée de liste qui ne nomme plus rien et une absence argumentée devenue inutile.

## La gamme de scénarios

Les trente fichiers `gamme-…` sont rangés par taille : un jour, deux stands et trois animateurs au barreau 1 ; un mois, 150 stands et 320 animateurs au barreau 25. Chaque barreau exerce une partie de ce qu'un fichier sait dire : rotation du midi, stands premium, mineurs et jour férié, exceptions ad hoc, horaires récurrents sous toutes leurs portées, relève de repas à effectif plein, gabarits, contraintes désactivées, effectifs portés par la fenêtre, édition cible. Les barreaux 26 à 30 ne doivent jamais se résoudre, chacun pour une raison nommée, et le test dit si l'analyse de faisabilité la voit.

Le nom d'un fichier est son index : `gamme-18-14j-35stands-132animateurs-effectifs-par-fenetre`. `ScenarioLadderCatalogTest` échoue si un nom ne dit plus les jours, stands et animateurs du fichier, si un fichier n'est joué par aucun test ou si la numérotation a un trou.

Le problème est construit comme en production, sans base : `ScenarioLadder` résout les horaires, découpe les amplitudes, numérote les vacations découpées comme le ferait la base et applique `contraintes.desactivees`. Après le score dur, `assertCoreRules` relit le plan lui-même (jours d'indisponibilité, chevauchements, mineurs, six jours par semaine, exceptions ad hoc) pour qu'une contrainte qui cesserait de pénaliser ne passe pas au vert avec lui.

| Classe | Barreaux | Où |
| --- | --- | --- |
| `ScenarioLadderSmallTest` | 1 à 7 | suite par défaut |
| `ScenarioLadderMediumTest` | 8 à 15 | suite par défaut |
| `ScenarioLadderInfeasibleTest` | 26 à 30 | suite par défaut |
| `ScenarioLadderImportTest` | 2, 7, 8, 10 | suite par défaut (`@QuarkusTest`), rejoue ces barreaux par l'import réel et vérifie que les deux chemins produisent les mêmes sièges |
| `ScenarioLadderLargeTest` | 16 à 25 | `scenario-lent`, `-Pscenario-tests` |
| `StaffingBoundEquivalenceTest` | 1 à 25 | `scenario-lent` : la borne exacte du besoin contre le besoin réel de l'équipe fictive, rang par rang. Le besoin vient de la recherche, ou, aux rangs 10, 11, 18 et 20, d'une preuve exacte (`scripts/besoin-exact/modele.py`, CP-SAT, hors image : [ADR 0098](repo:docs/decisions/0098-la-borne-exacte-s-affiche-d-abord-le-calcul-reste-le-defaut.md)) ; `-Dequivalence.rungs=1,2` pour en choisir. La CI le joue dans un job à part de `scenario-tests.yml` |

Les barreaux sont dimensionnés avec de la marge, au plus trois quarts de l'effectif sollicité le jour le plus chargé : tous atteignent zéro écart dur dès l'heuristique de construction, de sorte que ce qu'ils relisent ne dépend pas de la vitesse de la machine. Ils gardent la couverture fonctionnelle ; la convergence d'un problème tendu reste l'affaire des scénarios `festival-*`. Quand une évolution fait bouger un barreau, c'est une décision : corrigez le fichier ou l'assertion, en disant pourquoi, jamais les deux en silence.

## Les scénarios extrêmes

Les quinze fichiers `extreme-…` poussent chaque dimension au-delà de ce qu'une édition réelle demande, pour savoir où l'application cède avant qu'une édition ne le découvre. Même harnais que la gamme, mêmes invariants relus sur le plan, et `ScenarioExtremeCatalogTest` (suite par défaut) vérifie que chaque fichier est valide, joué par un test et nommé d'après sa taille.

| Fichier | Limite explorée |
| --- | --- |
| `extreme-01` | 1 000 animateurs pour 240 sièges |
| `extreme-02` | un mois, 150 stands, 1 000 animateurs |
| `extreme-03` | 120 jours, six jours fériés, saisonniers |
| `extreme-04` | 120 jours sans relâche, 15 % de marge |
| `extreme-05` | 500 stands le même jour |
| `extreme-06` | exploitation 24 h/24 pendant une semaine |
| `extreme-07` | vacations d'une heure |
| `extreme-08` | un stand de 200 places |
| `extreme-09` | tout à la fois : 120 jours, 400 stands, 1 000 animateurs |
| `extreme-10` à `15` | sans animateur, un siège pour 1 000, uniquement des mineurs, 2 000 exceptions ad hoc, stands jamais ouverts, sans créneau |

Ce qui cède en premier est l'heuristique de construction : elle évalue chaque siège contre chaque candidat, son coût suit sièges × animateurs, et elle ne se parallélise pas sans l'édition Enterprise. Au-delà de 15 millions de couples, elle est échantillonnée (voir [le réglage du solveur](regler-le-solveur.md)). Lecture, construction du problème, analyse et recherche locale jusqu'au zéro dur tiennent l'échelle.

Les cas dégénérés (`ScenarioExtremeDegenerateTest`) tournent dans la suite par défaut. Les axes et le cumul (`ScenarioExtremeAxisTest`, `ScenarioExtremeCumulTest`) portent le tag `scenario-extreme`, exclu de la suite par défaut et du profil `scenario-tests` : une classe à la fois, avec un tas à la mesure, rien d'autre ne tournant en parallèle.

```bash
./mvnw test -Pscenario-extreme -DargLine=-Xmx3g -Dtest=ScenarioExtremeAxisTest
```

Leurs plafonds de temps valent une dizaine de fois le temps mesuré : ils disent qu'une régression a eu lieu, pas combien de temps prend la machine. Un tas plus grand n'y gagne rien, et c'est lui que la pression mémoire d'une machine partagée tue en premier.

## Le banc du solveur

Des classes de `service/solve`, étiquetées `scenario-lent`, servent à mesurer une résolution plutôt qu'à la valider. Elles ne font rien sans leurs propriétés système, donc `-Pscenario-tests` les ignore.

`SolverBenchTest` résout un scénario sous la recherche de production et écrit la courbe de son meilleur score : un fichier de `scenarios/` par son nom, ou n'importe quel YAML par son chemin absolu, de sorte qu'une édition exportée se mesure sans être versionnée. Le résultat s'ajoute en une ligne Markdown à `target/bench/results.md` et la courbe complète en CSV.

```bash
./mvnw test -Pscenario-tests -Dtest=SolverBenchTest \
    -Dbench.scenario=festival-hivernal.yaml -Dbench.label=avant
```

| Option | Effet |
| --- | --- |
| `bench.seconds`, `bench.plateau` | budget et arrêt sur plateau (900 et 300 par défaut) |
| `bench.stopWhenFeasible=true` | la phase de faisabilité seule |
| `bench.calculations=N` | arrêt après N calculs de score : deux configurations qui cherchent de la même façon finissent sur le même plan, quelle que soit leur vitesse, ce qui prouve qu'une réécriture de contrainte n'a changé que le coût |
| `bench.drWindow`, `bench.drRatio` | une terminaison par rendements décroissants à la place du plateau |
| `bench.seed` | la graine |
| `bench.jfr=<fichier>` | enregistre le solve seul au Java Flight Recorder (réglage `profile`), à lire avec `jfr print --events jdk.ExecutionSample` |
| `bench.engine=hand` | mesure le moteur direct, sous le même budget, le même plateau et la même graine ; `calculations`, `stopWhenFeasible` et `drWindow`, qui réécrivent la terminaison de Timefold, sont alors sans effet |

`RuleBenchTest` mesure ce que coûterait un changement de règles avant de l'écrire. Chaque scénario est résolu deux fois, au même budget et à la même graine, tel quel puis avec la variante. Le banc écrit le score par niveau avant et après, le temps jusqu'à la faisabilité, les sièges changés de main et un verdict contre le seuil de décision (au plus 5 % de medium perdu). La variante se dit par `bench.off=regleA,regleB` (règles désactivées : une suppression, ou ce qu'une fusion remplacerait) et/ou `bench.level=regle:HARD|MEDIUM|SOFT[:poids]` (une règle changée de niveau). Les scénarios sont les `gamme-*` (hors `infaisable`) et les `festival-*`, restreints par `bench.only=gamme-01,gamme-02` ; `bench.scenario=<chemin absolu>` ajoute un fichier local lu en place, jamais copié dans le dépôt. Par solve : `bench.seconds` (60), `bench.plateau` (30), `bench.seed` (0), `bench.engine=timefold` pour la recherche de Timefold au lieu du moteur direct, `bench.label`.

Le plan de la variante est re-scoré sous les règles actuelles : un plan résolu sans une règle se note mieux par ses propres règles qu'il ne le mérite, le verdict se lit sur ce medium re-scoré, et un hard pire qu'avant refuse toujours. Les sièges changés se comptent sur la clé naturelle (stand, jour, horaires) par la comparaison de `ChangementsJourneeService`, jamais sur l'id du poste. Un scénario en erreur garde sa ligne puis fait échouer le test. Les sorties sont `target/bench/regles-<label>.md` et `.csv`.

```bash
# essai court : deux marches, quelques secondes chacune
./mvnw test -Pscenario-tests -Dtest=RuleBenchTest \
    -Dbench.off=preserverBufferPolyvalents -Dbench.only=gamme-05,gamme-08 \
    -Dbench.seconds=8 -Dbench.plateau=4 -Dbench.label=essai
```

Trois autres classes complètent le banc :

- `HandSearchFuzzTest` chasse les plans que le moteur direct et les contraintes ne scorent pas pareil. Pendant `-Dfuzz.seconds=N` (60 par défaut), sur `-Dfuzz.scenario=…` (nom versionné ou chemin absolu), il tire des variations du problème, compare une série de plans règle par règle, puis promène le score incrémental sur des milliers de mouvements en contrôlant son total. Chaque divergence s'écrit dans `-Dfuzz.out=<dossier>` avec de quoi la rejouer (`-Dfuzz.seed=S -Dfuzz.round=N`), sans rien d'autre que des identifiants, et le test échoue à la fin s'il en a trouvé.
- `HandSearchThroughputTest` chronomètre le moteur direct sur un travail fixé (`-Dthroughput.scenario=…`) : une descente semée du score incrémental, et une recherche arrêtée après un nombre donné de regards sur son drapeau d'arrêt, en mouvements par seconde après quelques passes de chauffe.
- `TerminationReplayTest` rejoue des règles d'arrêt sur une courbe enregistrée (`-Dreplay.curve=<csv>`) : le plateau à plusieurs durées, les rendements décroissants de Timefold à plusieurs fenêtres et ratios, un gain minimal de medium sur une fenêtre.

Pour mesurer comme sur l'hôte de production, bornez la JVM du banc par `-DargLine` (le tas à 75 % de la limite du conteneur et le ramasse-miettes de l'image) :

```bash
./mvnw test -Pscenario-tests -Dtest=SolverBenchTest \
    "-DargLine=-Xmx1536m -XX:+UseParallelGC -XX:ActiveProcessorCount=2" \
    -Dbench.scenario=festival-hivernal.yaml -Dbench.engine=hand \
    -Dbench.seconds=300 -Dbench.seed=0 -Dbench.label=petite-machine
```

Les graines étant fixées, deux runs d'une même configuration tracent la même courbe, aux secondes près. Les mesures qui justifient un réglage de `solverConfig.xml` viennent de ce banc.

## Le banc des jours d'affilée

`ConsecutiveRunsBenchTest` mesure la règle des jours d'affilée à ses deux niveaux : `preference`, ce qui est livré, et `obligatoire`, son poids porté à un point dur ([ADR 0111](repo:docs/decisions/0111-le-niveau-d-une-regle-est-le-niveau-de-son-poids.md)).

```bash
./mvnw test -Pscenario-tests -Dtest=ConsecutiveRunsBenchTest \
    -Dbench.scenario=festival-realiste-canicule.yaml -Dbench.engine=timefold \
    -Dbench.seconds=120 -Dbench.seeds=3 -Dbench.cap=6
```

La classe se lance aussi comme un `main` sur le classpath de test, pour faire tourner plusieurs scénarios dans des JVM parallèles. Chaque résolution dure tout son budget, sans arrêt sur plateau, graines 0 à 2. Le plafond est fixé à six jours (`bench.cap`).

## Le banc des règles de lieu

`PlaceRulesBenchTest` mesure ce que coûterait la fusion des règles de lieu en deux : « trajet impossible » (`trajetInsuffisantEntrePostes` : vitesse, détour, tolérance) et « dispersion sur la journée », qui absorberait `eviterChangementEmplacementEloigne` (deux postes consécutifs à plus de 300 m) et `limiterEmplacementsParJour` (plus de N emplacements distincts dans la journée). Il ne touche pas la production : les variantes sont des interrupteurs de règles et le plafond d'emplacements des paramètres de qualité.

```bash
./mvnw test -Pscenario-tests -Dtest=PlaceRulesBenchTest \
    -Dbench.scenario=gamme-20-21j-50stands-172animateurs-festival-type.yaml -Dbench.engine=hand \
    -Dbench.seconds=60 -Dbench.seeds=3
```

Les variantes sont `actuel` (les trois règles, ce qui est livré), `dispersion-plafond` (la règle des 300 m retirée, le plafond journalier seul), `dispersion-plafond-serre` (de même, avec un plafond de 2), `dispersion-distance` (le plafond journalier retiré, la règle des 300 m seule), `sans-dispersion` (les deux retirées, le trajet impossible seul) et `sans-trajet` (le trajet impossible retiré, les deux règles de dispersion gardées). Chaque plan final est relu sous les règles et le plafond de `actuel` : c'est la colonne « Medium sous les règles de `actuel` », la seule comparable d'une variante à l'autre. L'écart est mesuré sur elle, médiane des trois graines : un signe moins est une perte de medium.

Ce qu'on en retient :

- **La faisabilité** ne bouge dans aucune variante : trois graines sur trois, aux deux moteurs, et le temps jusqu'à la faisabilité reste dans le bruit (au plus quelques secondes d'écart sous Timefold).
- **Le plafond journalier se laisse fondre dans la distance.** `dispersion-distance` (la règle des 300 m seule) reste entre -0,5 % et +1,3 % de medium sur les cinq scénarios, aux deux moteurs : c'est du bruit entre graines.
- **La distance ne se laisse pas remplacer par le plafond.** `dispersion-plafond` perd 12,1 % (direct) et 9,3 % (Timefold) de medium sur `gamme-20`, 8,6 % (direct) sur `scenario-complet` ; le resserrer à 2 dégrade `gamme-20` (-13,6 % et -11,3 %). `sans-dispersion` donne les mêmes pertes : la règle des 300 m porte la mesure, le plafond n'y ajoute presque rien.
- **Le trajet impossible ne se retire pas** : `sans-trajet` perd 25,6 % (direct) et 17,3 % (Timefold) sur `gamme-24`, le scénario aux emplacements éloignés.

La règle des 5 % décidée pour ces mesures : une perte de medium au-delà de 5 %, ou un score par défaut qui bouge, et l'on ne fusionne pas. Une fusion qui ne garde que le plafond (`dispersion-plafond`, `dispersion-plafond-serre`) la dépasse sur `gamme-20` et `scenario-complet` : elle est refusée. La forme `dispersion-distance` la respecte ; mais elle retire une pénalité qui existe aujourd'hui (au-delà de trois emplacements dans la journée) : le score d'un plan par défaut peut donc bouger, et c'est à relire avant d'écrire la fusion.

## Le banc des règles de repas

`MealRulesBenchTest` mesure ce que coûterait la fusion des deux règles de repas, `coupureRepasObligatoire` (la coupure due, dure) et `coupureRepasPlacementPrefere` (l'endroit de la fenêtre où elle est prise, souple), en une règle unique dont le placement préféré serait un paramètre, avant que personne ne l'écrive. Il ne change aucun comportement et ne demande aucune couture dans le code de production : les variantes sont des interrupteurs, des poids qui portent une règle à un autre niveau ([ADR 0111](repo:docs/decisions/0111-le-niveau-d-une-regle-est-le-niveau-de-son-poids.md)) et une réécriture des faits `FenetreRepas` du problème, dont l'indicateur `auPlusTard` est le placement que la règle fusionnée lirait comme paramètre. Ce que le banc a montré a été suivi : la fusion se fait dans le catalogue et à l'écran, pas dans le score, et le placement est un paramètre de l'édition ([ADR 0123](repo:docs/decisions/0123-une-seule-entree-de-repas-placement-en-parametre.md)).

```bash
./mvnw test -Pscenario-tests -Dtest=MealRulesBenchTest \
    -Dbench.scenario=festival-hivernal.yaml -Dbench.engine=hand \
    -Dbench.seconds=60 -Dbench.seeds=3
```

Les variantes sont `actuel` (ce qui est livré : coupure dure, placement souple), `fusion-dur` (une règle au niveau obligatoire : l'écart de placement compte un point dur par minute, comme la coupure manquante), `fusion-preference` (une règle au niveau préférence : coupure et placement pèsent chacun un point medium de poids 5 par minute), `sans-placement` (paramètre « aucune préférence » : la coupure seule), `placement-debut` et `placement-fin` (paramètre fixé au début, ou à la fin, de chaque fenêtre ; le livré est la fin à midi et le début le soir, placement souple).

Ce qu'on en retient :

- **Un seul niveau pour les deux termes est exclu.** `fusion-dur` ne trouve aucun plan faisable sur `festival-hivernal`, `festival-realiste-canicule`, `scenario-complet` et `scenario-continu-avec-coupure`, aux deux moteurs : 24 résolutions sur 24 ne sont jamais faisables, et la médiane des points durs de violation de chaque ligne va de 71 à 246. Là où elle reste faisable, elle coûte du medium : 24 % sur `gamme-20` au moteur direct, 9 % sous Timefold.
- **Le niveau préférence relâche la coupure.** Sous `fusion-preference`, les plans finals tiennent toutes les règles dures livrées dans 3 graines sur 3 sur la canicule, `scenario-complet` et `gamme-14`, mais pas sur `festival-hivernal` (0/3 au moteur direct, 1/3 sous Timefold), `scenario-continu-avec-coupure` (1/3 et 0/3) ni `gamme-20` sous Timefold (0/3) : une coupure devenue préférence est sacrifiée quand la grille est serrée.
- **Le placement comme paramètre ne coûte rien de mesurable.** Dans les variantes `sans-placement`, `placement-debut` et `placement-fin`, la faisabilité reste de 3/3 partout et le medium sous les règles livrées reste à moins de 3 % de `actuel` au moteur direct, hors `gamme-14` (13 % pour `sans-placement`, sur de petits nombres) et `gamme-20` (6 % pour `sans-placement`) ; sous Timefold il bouge jusqu'à 9 % selon le scénario, dans les deux sens, sans que la variante l'explique.

## Le banc des règles de confort

`ComfortRulesBenchTest` mesure ce que coûterait la fusion de règles de confort voisines, avant que personne ne l'écrive (la cible est d'en retirer quatre environ). Trois paires sont regardées : les deux équilibrages (`equilibrerCharge`, medium, et `equilibrerCreneauxPenibles`, soft), les deux règles des stands premium et épuisants (`eviterRoulementStandsPremium` et `eviterEnchainementStandsEpuisants`), et les deux écarts d'un siège (`appreciationIncompatible` et `experienceRequisePourStandsPremium`, cette dernière mesurée seule). `souhaitsIncompatibles`, `standComplexeAvecReferent`, `mineurNecessiteEncadrementMajeur` et la répartition des mineurs ne sont pas candidats. Il ne touche pas la production : les variantes sont des interrupteurs de règles et un poids qui porte une règle à un autre niveau ([ADR 0111](repo:docs/decisions/0111-le-niveau-d-une-regle-est-le-niveau-de-son-poids.md)).

```bash
./mvnw test -Pscenario-tests -Dtest=ComfortRulesBenchTest \
    -Dbench.scenario=festival-hivernal.yaml -Dbench.engine=hand \
    -Dbench.seconds=60 -Dbench.seeds=3
```

Les variantes sont `actuel` (ce qui est livré), `sans-penibles` et `sans-charge` (un équilibrage fait le travail des deux), `penibles-medium` (l'équilibrage des postes pénibles porté au niveau medium, poids 1, comme le ferait une règle d'équilibrage unique), `sans-roulement`, `sans-enchainement` et `sans-experience-premium` (la règle qu'une fusion absorberait, éteinte). Chaque plan final est relu sous les règles livrées, et les cinq règles ci-dessus y sont lues une à une : la dernière colonne est ce que chacune coûte dans le plan, à son niveau (soft pour `equilibrerCreneauxPenibles`, medium pour les autres). Une règle à zéro n'a rien à fusionner sur ce scénario : `scenario-complet` et `gamme-24` n'ont ni stand premium ni stand épuisant qui se touche.

**Une fusion ne passe que si elle garde exactement les pénalités actuelles.** Cela se juge avant tout banc, sur le papier : le même ensemble de tuples, le même poids, donc le même score par défaut.

- `equilibrerCharge` et `equilibrerCreneauxPenibles` : même forme (`loadBalance` par animateur) mais pas la même population (tous les sièges tenus, contre les seuls sièges pénibles), pas le même niveau (medium, poids 5 ; soft, poids 1) et pas le même réglage par édition. Une règle n'a qu'un niveau : la pénalité soft disparaît ou change de niveau. Le score par défaut bouge.
- `eviterRoulementStandsPremium` et `eviterEnchainementStandsEpuisants` : l'une compte, par stand premium, les visages au-delà de l'équipe ; l'autre, les paires de sièges enchaînés d'une même personne sur des stands épuisants.
- `appreciationIncompatible` et `experienceRequisePourStandsPremium` : un point medium par siège, poids 5 des deux côtés, sur le même flux de sièges. Ce qui se perd n'est pas dans le score : le poids et l'interrupteur propres à chaque règle, que l'organisateur règle séparément (l'appréciation de l'administrateur est celle que l'on pèse plus fort).

Ce que le banc ajoute à l'analyse est le prix d'une fusion qui retirerait une pénalité (une variante `sans-…`) ou la changerait de niveau (`penibles-medium`). Plan relu sous les règles de `actuel` ; l'écart est celui du medium sous ces règles, médiane de trois graines ; un signe moins est une perte de medium. Le bruit entre graines est de l'ordre de 5 % : `gamme-24` donne `actuel` à -37 750 et toutes les autres variantes à -32 500 environ, sans qu'aucune ne s'explique.

Ce qu'on en retient (mesures du 26 novembre 2026, médianes de trois graines, 60 s par résolution, tableaux non conservés) :

- **`eviterRoulementStandsPremium` ne se retire pas.** `sans-roulement` perd 12,4 % (direct) et 7,3 % (Timefold) sur la canicule, 8,8 % (direct) sur `festival-hivernal`, 8,8 % (direct) et 17,6 % (Timefold) sur `gamme-20`.
- **`eviterEnchainementStandsEpuisants` pèse peu, mais pas rien.** Elle ne coûte rien dans le plan des deux festivals ni de `scenario-complet` : le solveur évite déjà l'enchaînement. Sur `gamme-20` elle coûte 30 (direct) et 425 (Timefold) dans le plan de `actuel`, et la retirer perd 5,9 % de medium sous Timefold.
- **Les équilibrages ne se remplacent pas l'un par l'autre.** `sans-charge` perd 8,5 % et 9,1 % (direct) sur la canicule et `scenario-complet`, et `festival-hivernal` ne trouve plus de plan faisable sous Timefold ; `penibles-medium` perd 13,2 % sous Timefold sur `gamme-20`. À l'inverse, `sans-penibles` reste à moins de 3,5 % partout, mais sa pénalité soft existe (2 570 sur `festival-hivernal`, direct) : le score par défaut bougerait.
- **`sans-experience-premium` perd 8,6 % (direct) et 10,8 % (Timefold) sur `gamme-20`**, 4,3 % sur `festival-hivernal` (direct) : la règle n'est pas inerte, mais une fusion à deux motifs ne la retirerait pas.

La règle des 5 % décidée pour ces mesures : une perte de medium au-delà de 5 %, ou un score par défaut qui bouge, et l'on ne fusionne pas. Recommandation pour la fusion des règles de confort :

| Paire | Fusion à score inchangé ? | Pire perte de medium mesurée | Recommandation |
|---|---|---|---|
| `equilibrerCharge` + `equilibrerCreneauxPenibles` | non (deux niveaux, deux populations) | -13,2 % (`penibles-medium`, Timefold, `gamme-20`) | regrouper à l'écran seulement : un même groupe « équilibre de la charge », deux règles |
| `eviterRoulementStandsPremium` + `eviterEnchainementStandsEpuisants` | non (aucun tuple commun) | -17,6 % (`sans-roulement`, Timefold, `gamme-20`) | garder |
| `appreciationIncompatible` + `experienceRequisePourStandsPremium` | oui, par construction (deux motifs, un point medium chacun) | -10,8 % (`sans-experience-premium`, Timefold, `gamme-20`), qui ne s'applique pas à une fusion à score égal | garder : le score tiendrait, mais deux réglages de l'organisateur disparaîtraient |

Aucune paire ne se fond donc en respectant les deux critères : la fusion des règles de confort ne retire aucune règle. Le test différentiel et un test « avant/après » sur les scénarios suffiraient, si l'on choisissait la troisième paire malgré la perte de réglage.

## Le moteur direct : deux tests qui tiennent les règles en double

`solver/handsearch` écrit chaque règle du catalogue une seconde fois, pour chercher sans traverser les contraintes en flux ([ADR 0087](repo:docs/decisions/0087-un-second-moteur-de-recherche-arbitre-par-timefold.md), moteur par défaut depuis l'[ADR 0088](repo:docs/decisions/0088-le-moteur-direct-devient-le-moteur-par-defaut.md)). Deux tests de la suite par défaut, sans conteneur, empêchent les deux exemplaires de diverger.

`HandSearchCoverageStructuralTest` exige que toute contrainte de `ConstraintCatalog` ait sa constante dans `Rule` et que toute constante soit comptée dans le score du moteur. Il échoue le premier, par son nom, quand une contrainte n'est ajoutée que d'un côté.

`HandSearchDifferentialTest` compare le score du moteur à celui des contraintes, contrainte par contrainte, sur onze cas et une douzaine de plans par cas. Les cas sont de petits scénarios de la gamme, tels quels ou avec les branches fabriquées par `HandSearchFixtures.fabricateBranches` : verrous, sièges épinglés, passé, plan publié, sièges scindés (dont après minuit), plafonds, exceptions ad hoc, anniversaires, dates de naissance inconnues. Chaque plan est comparé deux fois : son score relu de zéro, et le score que la recherche a tenu mouvement par mouvement, qui doit être celui des contraintes aussi. Un contrôle final nomme toute contrainte jamais comparée sur un score non nul. Un cas de taille réelle (`festival-hivernal`, `gamme-25`) est étiqueté `scenario-lent`, et une modification de règle, dans l'un ou l'autre moteur, appelle sa relance.

Ajouter une contrainte demande donc trois écritures : le flux dans `solver/constraints`, le catalogue, et son terme dans `IncrementalScore` (ou dans `FlatProblem.staticTerms` si elle ne lit qu'un siège et son titulaire). Quand le différentiel échoue, son message donne la contrainte et les deux valeurs, « moteur / contraintes », sur le plan fautif. [Ajouter une règle](ajouter-une-regle.md) déroule le geste complet.

Quatre classes tiennent ce qui entoure la recherche :

- `HandSearchSolverTest` : le moteur derrière l'interface du solveur, l'arrêt, et le refus d'un plan que l'arbitre ne score pas pareil.
- `SolveEnginesPerimetersTest` : périmètre incrémental, réamorçage, verrous, passé figé et plan publié, construits par les pièces mêmes de `ProblemBuilder` puis résolus par `SolveRunner.solvePrepared`. Un siège épinglé ne bouge pas, la recherche part du plan en place, le plan rendu est celui que les contraintes scorent. Sans conteneur ; son cas `scenario-lent` joue un jour rouvert et un réamorçage sur `festival-hivernal`.
- `SolverJobHandEngineTest` : l'application démarrée. La couture résout avec le moteur direct, et un job passé par la file laisse sa courbe, son plan enregistré et son analyse des contraintes, et s'arrête quand on l'arrête, en résolution complète, réamorcée et incrémentale. Elle démarre l'application, donc figure dans `container-tests.txt`.
- `PlateauTest` : l'arrêt sur plateau du moteur direct, sur des suites de scores datées à la main. Les instants attendus sont déduits des sources des terminaisons de Timefold, que le test ne fait pas tourner.

## Les tests de mutation

La couverture dit qu'une ligne a tourné, pas qu'un test échouerait si elle était fausse. PIT le mesure sur les contraintes du solveur : il altère leur bytecode (une comparaison inversée, un `>` devenu `>=`, une pénalité annulée), rejoue les `*ConstraintsTest` sur chaque mutant et compte ceux qu'aucun test ne remarque.

```bash
./mvnw -Pmutation test-compile pitest:mutationCoverage   # environ 4 min
# rapport : target/pit-reports/index.html, mutant par mutant
```

Le profil `mutation` vise `dev.sylvain.planning.solver.constraints.*` et exclut les étiquettes `scenario-lent` et `scenario-extreme`. `mutationThreshold` vaut 80 : sous ce seuil, le build échoue. Un mutant survivant se tue par un cas de test, le plus souvent la valeur limite qu'aucun test ne posait (exactement le repos minimal, exactement l'âge de la majorité). Le seuil ne descend jamais ; il monte quand la mesure monte. Le workflow `mutation.yml` joue le contrôle chaque nuit sur `main`, jamais sur une pull request : lancez la commande avant de pousser une contrainte. Un échec nocturne ouvre une issue.
