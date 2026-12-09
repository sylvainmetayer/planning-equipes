# Vacations, paramètres légaux, repas et qualité

> **En bref**
>
> - Ce qu'est une vacation et ce que contrôle la grille, quels paramètres règlent la loi (`ParametresLegaux`) et lesquels règlent le confort (`ParametresQualite`), comment une pause due est calculée et déduite du travail effectif.
> - À lire avant de modifier un seuil ou de lire un scénario : tout est stocké par édition, le serveur écrase la valeur envoyée par un appelant, et un fichier de scénario épingle ses propres valeurs.
> - Piège : l'analyse de faisabilité ne voit pas le pic de demande quand tous les stands relèvent au même instant, le signal fiable est le score dur réel, pas `feasible` seul.

Vous savez ce qu'est une vacation et ce que la grille contrôle à son sujet, quels paramètres règlent la loi et lesquels règlent le confort, comment une pause due est calculée et déduite du travail effectif, et comment un fichier de scénario épingle ses propres valeurs.

## Une grille est faite de vacations

Un créneau est une **vacation** : une tranche de travail réelle sur laquelle on affecte quelqu'un, il n'y a pas d'autre sorte de créneau ([décision 0037](repo:docs/decisions/0037-une-grille-est-toujours-des-vacations.md)). L'événement projette ses horaires en vacations par ses [gabarits](modele-des-donnees.md#le-générateur-de-créneaux-et-ses-gabarits) ; une grille porte une seule variante de chaque vacation et tout stand se pose sur tout créneau ouvert ([décision 0029](repo:docs/decisions/0029-retrait-des-familles-de-relais.md)).

### Ce que le contrôle de la grille signale

`CreneauGridService` (`GET /api/creneaux/controle`) classe ses anomalies en erreurs (grille mal formée, ou garantissant une violation d'une règle dure) et avertissements (suspect, jamais un refus). Deux concernent la durée : `VACATION_TROP_LONGUE` (avertissement : la vacation dépasse `dureeVacationMaxMinutes`, 6 h par défaut, seuil de l'art. [L3121-16] ; elle contiendra une pause à relayer, vérifiez qu'un collègue du stand tient une place à ce moment ou coupez la journée) et `REPOS_QUOTIDIEN_IMPOSSIBLE` (erreur : elle dépasse `1440 − reposQuotidienMinimalMinutes`, toute affectation produirait un écart dur). Une vacation de plus de 6 h n'est donc pas refusée : elle est légale si un collègue la relaie. Le seuil vit dans `ParametresLegaux` : c'est une règle de l'événement jugée sur la grille quelle que soit la façon dont elle a été écrite.

### Le chevauchement est un pic de demande

Deux vacations consécutives peuvent se recouvrir le temps d'une relève : deux postes existent alors sur le même stand, et deux vacations du même jour qui se chevauchent ne sont jamais une anomalie. C'est aussi la principale source de pic : **si tous les stands relèvent au même instant, le nombre de sièges à pourvoir double à cet instant précis**, ce qui peut dépasser l'effectif disponible : le problème est infaisable par construction, sans la moindre pénurie d'animateurs. Le levier est d'étaler les relèves. L'analyse de faisabilité (`GET /api/feasibility`) **ne voit pas ce pic** : estimation optimiste agrégée par jour, sans les compétences, ne comptant un mineur que là où il peut siéger ; elle peut répondre « réalisable » alors que le solveur ne ramène pas le score dur à zéro. Après résolution, le signal fiable est le **score dur réel**, pas `feasible` seul.

### Couvrir un stand pendant le repas

Trois façons de traiter le temps du midi : le stand ferme (aucune vacation sur la fenêtre, ou une plage de fermeture), effectif plein pendant la pause (une vacation ordinaire sur la fenêtre), ou effectif réduit (une plage d'ouverture du stand qui nomme son propre effectif, *Stands › Horaires*). Il n'y a plus de drapeau « relais repas » sur la vacation : c'est le stand qui sait combien de personnes il lui faut à midi (`Creneau.siegesSegment`, jamais moins d'un siège). Une vacation pleine sur la fenêtre repas est à manier avec prudence sur un scénario tendu : une équipe de plus par pause, concentrée sur la même fenêtre, est exactement le pic décrit plus haut.

### Un seul compte de sièges

Le nombre de sièges d'un segment ouvert (au moins un) est `Creneau.siegesSegment`, et le segment le plus chargé d'un stand sur un créneau est `Creneau.siegesSimultanes` : la génération des postes, la faisabilité, la fragilité et `eviterRoulementStandsPremium` lisent ces deux méthodes, si bien que ce que le solveur remplit et ce que les écrans annoncent ne peuvent pas être deux nombres différents.

## Les paramètres légaux

`ParametresLegaux` est un fait de problème stocké **par édition**, réglable par `GET` et `PUT /api/parametres/legal` (section `legal`, avec `organisation`, `notifications` et `instance` ; `GET /api/parametres` rend les quatre). Il porte les plafonds de la loi et les règles que l'organisation se donne :

| Champ | Défaut | Origine |
| --- | --- | --- |
| `dureeHebdomadaireMaxMinutes` | 48 h | Code du travail art. [L3121-20], ordre public. Contrainte `dureeHebdomadaireMax`, pour les majeurs |
| `dureeHebdomadaireMaxMineurMinutes` | 35 h | Art. [L3162-1] ; art. [D4153-3] pour les 14 à moins de 16 ans. Contrainte `dureeHebdomadaireMax`, pour les mineurs |
| `reposQuotidienMinimalMinutes` | 11 h | Art. L3131-1 |
| `dureeVacationMaxMinutes` | 6 h | Seuil du contrôle de grille (art. L3121-16) |
| `dureePauseMinutes` | 30 min | Plancher légal de 20 min, voir [la pause légale](#la-pause-légale) |
| `coupureRepasMinutes`, fenêtres de midi et du soir | 60 min ; 12 h-14 h ; 19 h-21 h | Règle de l'organisation, voir [la coupure repas](#la-coupure-repas) |
| `heureDebutSoiree` | 20 h | Début de la soirée pour la lecture d'équité, une règle d'organisation. La nuit légale d'un mineur reste portée par `Creneau` |

`ParametresValidator` refuse tout ce qui franchit un plafond d'ordre public, avec l'article qui le fonde (au-delà de 48 h ou 35 h, une pause sous 20 minutes) ; une valeur plus protectrice que la loi reste libre. Sont refusés aussi un repos quotidien négatif, une durée de vacation nulle, une fenêtre repas sans ses deux bornes et une `heureDebutSoiree` absente (« pas de soirée » viderait une colonne de l'écran d'équité sans un mot). Les autres seuils légaux sont des constantes du code (`LegalConstraints`, `PlafondsLegauxMajeurs`) : durée quotidienne (10 h), travail continu (6 h), repos hebdomadaire (35 h), six jours par semaine ; ce sont des minima et maxima d'ordre public qu'un administrateur n'a aucune raison d'assouplir.

Deux conventions de décompte. **Rattachement à la semaine** : un créneau est rattaché entièrement à la semaine ISO de sa date de début (`Creneau.semaineIso`) ; un créneau du dimanche 20 h à minuit compte dans la semaine qui s'achève, convention conservatrice tant que les créneaux de nuit sont courts. **Amplitude et travail effectif** : la durée d'un créneau mesure une amplitude, alors que les articles portent sur le travail effectif ; le modèle ne représente aucune pause à l'intérieur d'un créneau, donc les pauses sont des **trous entre deux créneaux** ou des relais. Les deux contraintes hebdomadaires regroupent les postes par animateur et par **jour**, puis les jours par semaine ISO, et pénalisent le dépassement au prorata des minutes en trop ; le niveau par jour sert à déduire les pauses dues, calculées par jour.

### La pause légale

Une pause due se prend par **un trou** d'au moins `dureePauseMinutes` ou **un relais** d'un collègue du **même stand** ; sans l'un ni l'autre, c'est un **écart dur** : le raisonnement et la déduction du travail effectif sont dans [les règles légales et les pauses](regles-legales-et-pauses.md#la-pause-légale--un-trou-ou-un-relais) ([décision 0048](repo:docs/decisions/0048-une-seule-regle-de-pause.md)). La durée est **un seul paramètre**, `dureePauseMinutes` (section `parametres.legal` d'un scénario) : 30 minutes par défaut, plancher de 20 (art. L3121-16), relevée à 30 pour un mineur (art. L3162-3) par `ParametresLegaux.dureePauseMinutes(mineur)`.

**Le calcul est écrit une fois** : `PauseSurPoste.dues(postes, parametres)` rend les pauses d'un couple (animateur, jour) : une séquence de `L` minutes au-delà du plafond `cap` en doit `ceil((L − cap) / (cap + pause))`, la k-ième au plus tard quand la séquence atteint son k-ième plafond. Le solveur, le rapport des pauses, le PDF et le flux ICS lisent cette méthode. **La déduction est inconditionnelle** : une pause due est du repos (art. L3121-1), retranchée de l'amplitude pour les plafonds, le rapport des heures, l'équité, Besoin et les KPI (`EffectiveWork`). Une journée 14 h-minuit vaut 9 h 30 de travail effectif ; 13 h-minuit en vaut 10 h 30 et reste refusée.

## La coupure repas

`FenetreRepas` est un fait de problème, **un par fenêtre déclarée** (début, fin, durée de la coupure exigée), lu par `coupureRepasObligatoire` et `coupureRepasPlacementPrefere` ([la règle](regles-legales-et-pauses.md)) : une journée à cheval sur midi *et* le soir produit **un écart par fenêtre**, chacun nommant ses horaires. Les valeurs vivent dans `ParametresLegaux` (colonnes `coupure_repas_*`), projetées par `FenetreRepas.from(...)` ; ce n'est pas une obligation légale mais la règle de l'organisation, jugée sur toute grille ; une [consigne](horaires-et-fenetres-des-stands.md#restater-la-coupure-repas-pour-une-date) peut les restater pour sa date. **Un scénario est jugé sur les fenêtres qu'il déclare**, pas sur celles de la base. Une fenêtre est écartée si ses bornes manquent, si elle est vide, inversée, de durée nulle, ou **plus courte que la coupure qu'elle exige** : une règle qu'aucune affectation n'atteint sanctionnerait une saisie plutôt qu'un planning.

## Les paramètres de qualité

`ParametresQualite` est un `record` (un fait de problème est immuable : le solveur le lit des milliers de fois par seconde) pour les seuils qui règlent le **confort** et non la loi. Ils sont **stockés par édition** (`GET` et `PUT /api/parametres-qualite`) ; le bloc `planning.contraintes.*` n'est que la valeur par défaut d'une édition qui n'a jamais ouvert l'écran. Un réglage qui rend une règle inerte est une façon légitime de dire « pas ici ». `SolveRunner.prepareProblem` écrase systématiquement ce fait avec la valeur de l'édition : un appelant ne peut pas desserrer un seuil en l'envoyant dans son payload.

| Champ | Défaut | Contrainte qui le lit |
| --- | --- | --- |
| `maxEmplacementsDistinctsParJour` | 3 | `limiterEmplacementsParJour` |
| `heureServiceTardif`, `heureServiceMatinal`, `reposSouhaiteApresServiceTardifMinutes` | 22 h, 10 h, 720 | `eviterFermeturePuisOuverture` |
| `typologiesDistinctesMax` | 2 | `limiterTypologiesDistinctesParAnimateur` |
| `joursConsecutifsMax` | 8 | `maxJoursConsecutifsTravailles`, à tous ses niveaux |
| `vitesseMarcheKmH`, `facteurDetour`, `toleranceTrajetMinutes` | 4, 1,3, 5 | `trajetInsuffisantEntrePostes` |
| `toleranceArriveeGroupeeMinutes` | 30 | `arriveeGroupee` |
| `amplitudeJourneeMaxMinutes` | 720 | `amplitudeJournaliereMax` |
| `placementRepas` | `FIN_MIDI_DEBUT_SOIR` (par édition) | `coupureRepasPlacementPrefere` |

Quelques précisions de lecture :

- une heure laissée **vide** se lit comme absente, pas comme minuit : c'est ainsi qu'un déploiement neutralise `eviterFermeturePuisOuverture` ; un repos souhaité nul, ou au plus égal au plancher légal, rend la règle inerte (seul ce qu'elle demande au-delà du repos légal est pénalisé) ;
- `typologiesDistinctesMax` compte sur l'édition entière, pas sur le jour, et les polyvalents en sont exempts ;
- `joursConsecutifsMax` vaut 8 parce que c'est une condition de faisabilité plus qu'un confort : la règle exige un jour de repos dans chaque fenêtre de `max + 1` jours ; un plafond trop serré avec la forme dure laisse des places vides, et aucun poids n'achète ce que l'arithmétique interdit ([décision 0045](repo:docs/decisions/0045-le-niveau-de-la-regle-des-jours-d-affilee.md)) ;
- `ParametresValidator` refuse ce qui ne voudrait rien dire : un plafond inférieur à 1, un repos souhaité négatif, une vitesse de marche non positive, une tolérance d'arrivée groupée hors de 0 à 240 minutes.

## Les sections de scénario

Un fichier de scénario peut fixer ses propres paramètres sous `parametres:` : `legal` et `organisation` (les seuils de qualité). Le budget de calcul n'en fait plus partie : un ancien fichier qui porte `parametresSolveur` est lu et ignoré, l'import le disant. Pour `legal`, seuls les champs à surcharger sont donnés et les autres gardent le défaut **de la classe Java**, jamais la valeur en base ; un fichier sans la section prend les paramètres de l'édition qui l'importe. Dans `organisation`, les deux heures sont lues telles quelles (une section qui n'en nomme aucune décrit une édition où `eviterFermeturePuisOuverture` ne dit rien) et les nombres omis prennent leur défaut.

Les sections et clés retirées sont **refusées par leur nom** plutôt qu'ignorées (`ScenarioBinder`) : `parametresDecoupage` et `decoupageAuto` (une grille d'amplitudes lue comme des vacations donnerait des journées de 14 h sans un mot) et les clés `pauseSurPoste`, `pauseMinimaleEntreVacationsMinutes`, `dureePauseMajeurMinutes`, `dureePauseMineurMinutes` de `parametres.legal`, chacune avec sa remplaçante. Le même mécanisme refuse toute clé inconnue et un `schemaVersion` plus récent que celui que la version lit ([scenario-yaml](scenario-yaml.md)).

<!-- Liens vers Légifrance. Chaque référence pointe vers la recherche par
     numéro d'article, qui résout toujours la version en vigueur : un
     identifiant LEGIARTI désigne une version datée, et vieillit en silence. -->
[D4153-3]: https://www.legifrance.gouv.fr/search/code?tab_selection=code&searchField=NUM_ARTICLE&query=D4153-3
[IDCC 1518]: https://www.legifrance.gouv.fr/conv_coll/id/KALICONT000005635177
[L3121-16]: https://www.legifrance.gouv.fr/search/code?tab_selection=code&searchField=NUM_ARTICLE&query=L3121-16
[L3121-20]: https://www.legifrance.gouv.fr/search/code?tab_selection=code&searchField=NUM_ARTICLE&query=L3121-20
[L3162-1]: https://www.legifrance.gouv.fr/search/code?tab_selection=code&searchField=NUM_ARTICLE&query=L3162-1
