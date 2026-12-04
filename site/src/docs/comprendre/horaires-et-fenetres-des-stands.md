# Horaires, consignes et fenêtres effectives

> **En bref**
>
> - Comment les horaires d'un stand deviennent des fenêtres d'ouverture, comment une consigne d'édition les referme sans rien détruire, pourquoi le passé ne se réécrit plus et ce que porte une place quand son créneau n'est ouvert que par morceaux.
> - À lire avant de toucher à `PlageStand`, `HoraireStandResolver` ou à une consigne : un stand ne porte qu'une liste de plages datées, un seul mode par jour, et toute lecture passe par `StandService.resolve`.
> - Invariant : lever une consigne retire exactement les plages qu'elle a écrites, et une résolution reprend les places des créneaux commencés du plan enregistré et les épingle, sans jamais les reprocher.

Vous savez comment les horaires d'un stand deviennent des fenêtres d'ouverture, comment une consigne d'édition les referme sans rien détruire, pourquoi le passé ne se réécrit plus, et ce que porte une place quand son créneau n'est ouvert que par morceaux.

## Trois états par jour pour un stand

Chaque jour est décidé indépendamment. Un jour ne peut pas porter à la fois des fermetures et des ouvertures : l'écriture le refuse, ce qui évite d'arbitrer un conflit au calcul.

| Ce que le stand déclare ce jour-là | Lecture |
| --- | --- |
| Ni fermeture ni ouverture | Ouvert sans restriction, le cas largement majoritaire |
| Au moins une fermeture | Ouvert par défaut, fermé sur les seules fenêtres listées. Le calcul soustrait l'union des fermetures qui chevauchent le créneau : une fermeture en plein milieu laisse deux segments ouverts |
| Au moins une ouverture | **Fermé par défaut**, ouvert sur les seules fenêtres listées. C'est le cas d'un stand qui n'ouvre que sur quelques créneaux : une ouverture au lieu d'une fermeture par créneau |

`heureFin` vide veut dire « jusqu'à la fermeture » : la fenêtre court jusqu'à la fin du créneau évalué. Une fenêtre ne peut pas chevaucher minuit, contrairement à un créneau ; une fenêtre datée du jour J+1 n'est lue que par un créneau qui traverse réellement minuit, chaque jour couvert étant lu dans son propre mode.

## L'effectif se porte sur la fenêtre

Un stand dont la charge varie dans la journée (4 personnes le matin, 5 le soir) reste **un seul stand** : chaque fenêtre d'ouverture porte son `effectif`. Vide, il hérite de `effectifMin`, si bien qu'une fenêtre qui n'en nomme aucun génère ce qu'elle générait avant que le champ existe. Le minimum est ce qu'un stand exige à son heure la plus creuse : l'appliquer au pic le sous-doterait.

Enregistrer un stand depuis la grille de saisie **dérive ses deux bornes de ses cases** : `effectifMin` est la plus petite valeur saisie, `effectifMax` la plus grande, dans les deux sens (un stand déclaré à 5 dont aucune case ne dépasse 2 ressort à 2). La fiche reste l'endroit où fixer une capacité que la grille ne montre pas. Un effectif de fenêtre ne peut pas dépasser `effectifMax` (validateur et formulaire le refusent) : sinon la génération rendrait obligatoires plus de sièges que le stand n'est déclaré capable d'en tenir.

Un créneau à cheval sur deux fenêtres d'effectifs différents produit **deux groupes de sièges**, chacun portant la [fenêtre effective](#fenêtre-effective) de son segment. Là où deux fenêtres se recouvrent, le **plus haut** effectif s'applique. Les tranches contiguës de même effectif sont refusionnées. `segmentsOuverts` est le calcul primaire ; `segmentsOuvertsMinutes` en est la projection (géométrie d'ouverture pure).

### Deux champs que le solveur ne lit pas

`effectifMax` borne la saisie (validateur du stand, ouverture d'une consigne, dérivation depuis la grille) et rien d'autre : le nombre de sièges d'un créneau est l'effectif de sa fenêtre, à défaut `effectifMin`, et aucune règle ne plafonne le nombre d'animateurs sur un stand. `manager` est une étiquette de fiche (filtre, colonne des imports CSV, comparaison entre éditions) que aucune règle ne lit : un manager est planifié comme les autres et compte dans les plafonds, légaux compris. `mineurNecessiteEncadrementMajeur` est éteinte par défaut ; allumée, elle exige un majeur planifié sur le même stand et le même créneau, manager ou non.

## Les horaires sont une liste de plages datées

Depuis la 4.0, un stand ne porte qu'une **liste de plages** (`PlageStand`) : un jour, des heures, un mode (`OUVERTURE` ou `FERMETURE`), un effectif pour une ouverture, un motif ([décision 0104](repo:docs/decisions/0104-les-horaires-d-un-stand-sont-une-liste-de-plages-datees.md)). Plus de règle récurrente stockée : « chaque lundi de 10 h à 12 h » est un **générateur** qui écrit une plage par lundi, et c'est la plage qui est relue ensuite. La résolution (`HoraireStandResolver`) pose ces plages comme fenêtres effectives, sur lesquelles la consigne s'applique ensuite ; elle donne toujours **un seul mode par jour**, de sorte que les trois états du début de cette page sont tout ce que le calcul de segments, les contraintes et les exports ont à connaître.

**L'origine d'une plage est stockée** : une plage dépliée du modèle porte `depliee` (colonne, clé du fichier YAML), une plage saisie à la main non. La résolution ne s'en sert pas, mais ce qui lit « d'où vient ce jour » oui : un jour que seul le modèle explique est le régime normal du stand (`REGLE`), pas une exception, si bien que la présélection d'une consigne retrouve les stands ouverts. Modifier le modèle retire exactement les plages marquées ; une plage tapée à la main reste, même identique. **Coût assumé** : un jour ajouté après coup à l'événement n'a pas de plage mais reçoit le modèle du stand s'il en garde un (sans lui, le stand y est ouvert toute la journée) ; un horaire quotidien sur une longue édition fait une ligne par jour et par fenêtre.

## La consigne, des plages écrites sur les stands

Un arrêté préfectoral (canicule, orage) ferme une bande horaire pour **tous** les stands sur quelques dates : ni une règle de stand ni une exception datée, la décision vient de l'extérieur et doit se lever sans rien réécrire. C'est une **consigne d'édition** ([décision 0043](repo:docs/decisions/0043-consigne-d-edition-fermer-une-bande-sans-rien-detruire.md)). Depuis la 4.0 ([décision 0125](repo:docs/decisions/0125-la-consigne-s-ecrit-en-plages-datees.md)), la poser **écrit des plages datées** marquées `consigne` sur chaque stand de sa date, et la lever retire exactement celles-là ; la résolution ne lit que des plages, par un seul point d'entrée, `StandService.resolve` (un appelant qui lirait les plages lui-même doterait en silence la bande fermée : `ConsigneCoucheStructurelleTest` le refuse). Une consigne porte, par date : une **bande interdite** (début obligatoire, fin facultative valant « jusqu'à minuit »), un **motif** obligatoire, le nom du **préréglage** d'origine (mémorisé sur l'édition et copié à la duplication, contrairement aux consignes), des **fenêtres de compensation par défaut**, des **ouvertures** (un stand, une fenêtre, un effectif facultatif) et les **créneaux ajoutés** à la grille.

Trois règles, écrites en plages sur chaque stand d'une date sous consigne :

1. **La bande ferme tous les stands**, par une fermeture au-dessus de leurs propres plages, et ne ferme que cela : un 14 h-20 h devient un 18 h-20 h.
2. **Les créneaux que la consigne a ajoutés n'appartiennent aux horaires de personne** : une fermeture sur chacun, sans quoi un stand ouvert par défaut serait doté sur une soirée que personne n'a choisie pour lui.
3. **Une ouverture est une extension choisie stand par stand** : une ouverture par fenêtre, hors de la bande ; le stand ouvre dessus en plus de ses horaires, même là où ses plages le ferment, à l'effectif saisi, sinon au plus fort effectif qu'il perd dans la bande, sinon à son minimum (le plus haut des deux là où une fenêtre en recouvre une autre).

**Comment la journée se lit.** Les plages de la consigne sont lues *au-dessus* de celles du stand : ses fermetures retirent leur étendue des heures propres du stand, jamais de ses propres ouvertures, qui s'y ajoutent. La journée ressort **réénoncée entière** par `HoraireStandResolver` (ouvertures explicites, ou fermeture de journée entière s'il ne reste rien) : un seul mode par jour, et rien en aval ne connaît la consigne. L'effectif hérité est calculé à la pose et écrit sur la plage : reposer la consigne le recalcule.

**Lever retire exactement les plages de la consigne.** Une plage de consigne modifiée à la main perd sa marque et reste à la levée, comme une plage ajoutée à la main ce jour-là. Poser ou lever change l'estampille de chaque stand de l'édition : une fiche ouverte avant est refusée à l'enregistrement (409) plutôt que de réécrire la journée sans la bande ou de la remettre après la levée. Un fichier de scénario ne porte jamais ces plages : il porte la consigne, et l'import les réécrit ; une copie d'édition ne les reprend pas.

**La grille n'est touchée que de façon additive** : une fenêtre qu'aucun créneau ne couvre (20 h-22 h après une journée qui finit à 20 h) fait ajouter le créneau manquant, marqué comme ajouté par la consigne, et une ouverture doit l'exiger. Modifier une consigne conserve un créneau ajouté, avec ses sièges, tant qu'une fenêtre l'exige exactement. **Rien d'autre n'est détruit** : les créneaux nominaux gardent id, sièges et verrous ; un stand fermé sur tout un créneau n'y engendre aucun poste, fermé sur une partie il engendre les postes du reste. À la levée, les stands retrouvent leurs horaires et seuls les créneaux ajoutés partent, avec leurs sièges (la publication suivante annonce leur retrait) ; la [stabilité du plan publié](plan-verrous-et-publication.md#le-plan-publié) fait le reste : le titulaire d'un 14 h-20 h reste sur le 18 h-20 h pendant l'alerte et retrouve son après-midi à la levée.

**Le passé reste intact** : poser, modifier et lever refusent une date passée ou en cours ; une date déjà travaillée garde pour toujours sa consigne. **Limites assumées** : la bande est obligatoire (une consigne sans bande est un gabarit) ; une bande par jour ; les disponibilités restent à la journée ; les règles de nuit et de repos lisent le créneau entier, pas la fenêtre effective, ce qui ferme les fenêtres tardives aux mineurs ; une fenêtre du soir qui prolonge l'après-midi demande deux personnes par siège tant que la coupure repas du soir interdit d'enchaîner 18 h-20 h et 20 h-22 h.

### Restater la coupure repas pour une date

La coupure repas est la règle de l'organisateur, pas celle du Code du travail ([repas et pauses](parametres-legaux-et-qualite.md#la-coupure-repas)). Une consigne peut donc fixer, pour sa seule date, d'autres fenêtres de midi et du soir et une autre durée de coupure, avec une justification obligatoire. Le solveur reçoit deux sortes de `FenetreRepas` : celles de l'édition, qui portent les dates où elles s'effacent, et celles de la consigne, datées (`FenetreRepas.appliesTo(date)`). Lever la consigne retire ses fenêtres ; les paramètres légaux de l'édition n'ont jamais été écrits ; les plafonds légaux ne sont pas surchargeables.

## Le passé est figé

Toute résolution, complète ou incrémentale, depuis l'écran ou par MCP, reprend du plan enregistré les places des créneaux déjà commencés et les épingle, quel que soit leur état ([décision 0044](repo:docs/decisions/0044-le-passe-est-fige.md)). Le titulaire est gardé même s'il a depuis déclaré la journée indisponible ; un titulaire supprimé laisse la place vide ; une place passée vide est épinglée quand même. Un créneau est *commencé* si sa date est passée, ou si c'est aujourd'hui et que le début effectif de la place est atteint (un créneau à cheval sur minuit appartient à sa date de début) ; « aujourd'hui » est celui de l'horloge du jour J (la machine en production, ou la date figée depuis Paramètres › Instance sous `quarkus:dev` ou avec `HORLOGE_SIMULEE_AUTORISEE=true`). Ces places **comptent** dans les règles qui lient les jours (repos quotidien, durées hebdomadaires, jours consécutifs, pauses, « fermer tard puis ouvrir tôt ») mais ne sont **jamais reprochées**, et le périmètre d'une replanification ne les rouvre jamais.

**Le passé ne se modifie plus à la main non plus** : les gestes qui réécrivent une place sans solveur (« Affecter » et « Appliquer » de « Remplacer », `modifier_affectation`, l'acceptation d'un échange, une réparation) refusent une place dont le créneau est commencé : « Ce créneau est déjà commencé : le passé ne se modifie plus. » (`400` en REST, refus métier en MCP ; `FrozenPast.PAST_SEAT_REFUSAL`).

### Le passé est figé à la minute

Une réparation, un « Placer » ou un « Marquer absent » sur le siège d'un créneau **en cours** ne sont pas refusés ([décision 0066](repo:docs/decisions/0066-le-passe-est-fige-a-la-minute.md)) : l'écriture **scinde le siège à « maintenant »**, la minute courante de l'horloge du jour J, en deux sièges réels :

- l'origine est écourtée à cette minute (`heureFinEffective`) et garde son titulaire : l'historique dit qui a tenu 9 h 00 – 9 h 20 ;
- la suite couvre le reste du créneau (`heureDebutEffective`), porte `suiteDe` (l'identifiant de l'origine, `poste_affectation.suite_de`) et reçoit l'écriture ; son identifiant est dérivé : `<origine>~HHmm`.

Un siège **vide** n'est pas scindé : y placer quelqu'un le **rogne** (même ligne, début avancé à « maintenant », identifiant `<siège>~HHmm` sans `suiteDe`) ; seul un siège déjà terminé reste refusé. Une place scindée reste **une** place :

| Où | Ce que la scission change |
| --- | --- |
| Génération par place, équipage d'un stand premium | Rien : la suite n'est pas une place de plus |
| Reconstruction (réamorçage, incrémental) | `SeatSplit.restore` rejoue les cellules scindées ou rognées du plan persisté ; le solveur ne rouvre que la suite |
| Instantanés, export de scénario | La suite et son `suiteDe` sont capturés et restaurés avec le plan ; l'export les omet (un scénario décrit les places à pourvoir) |
| « Nouveau depuis ce matin » | La suite est une cellule que le plan publié n'avait pas : sa place vide est nouvelle |

**Rien à planifier** : une résolution dont toutes les places sont passées est refusée plutôt que de produire un plan vide à zéro dur ; si des places passées sont restées vides, la résolution a lieu et son résultat porte `postesPassesVides`, annoncé comme un avertissement. `PASSE_FIGE=false` coupe toute la règle (épinglage, refus des gestes, refus d'une résolution sans avenir), pour une recette qui rejoue une édition ancienne ; elle est coupée par défaut sous le profil de test.

## Fenêtre effective

Un poste issu d'un segment partiel porte une fenêtre plus étroite que son créneau. Ce n'est **pas un sous-créneau** : la clé étrangère vise un créneau réel et persisté, la fenêtre vit sur le poste, et les accesseurs retombent sur le créneau quand la surcharge est absente. Les règles qui lisent la fenêtre et celles qui lisent le créneau entier sont distinguées dans [les règles du solveur](pourquoi-ces-regles.md).
