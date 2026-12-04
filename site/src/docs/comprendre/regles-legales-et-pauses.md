# Règles légales, pauses et repas

> **En bref**
>
> - Pourquoi la pause, la coupure repas et leurs déductions sont écrites comme elles le sont, ce qu'elles coûtent, ce que le solveur ne fait volontairement pas et quel cadre juridique s'applique.
> - À lire avant de modifier une règle de pause ou de repas ou de lire un score dur lié à un stand mono-place : une pause due se prend par un trou ou par un relais du même stand, sinon c'est un écart dur sans poids à baisser.
> - Invariant : la pause est déduite du travail effectif partout (`EffectiveWork` est l'unique endroit du calcul), mais l'amplitude reste la grandeur des primes de paie ; la coupure repas est une règle d'organisation, pas du Code du travail.

Vous savez pourquoi la pause, la coupure repas et leurs déductions sont écrites comme elles le sont, ce qu'elles coûtent, ce que le solveur ne fait volontairement pas, et quel cadre juridique s'applique. Les repos hebdomadaires, les jours d'affilée et le repos après une fermeture tardive sont dans [Repos et jours d'affilée](repos-et-jours-d-affilee.md) ; le cadre côté organisateur dans [le Code du travail et les plannings](/code-du-travail/) et [les animateurs mineurs](/animateurs-mineurs/).

## La durée des pauses

Une seule durée de pause vaut pour l'édition : `dureePauseMinutes`, réglée dans Paramètres, onglet Légal ([ADR 0048](repo:docs/decisions/0048-une-seule-regle-de-pause.md)). Elle est lue par `travailContinuMax`, `PauseSurPoste`, le filtre d'éligibilité, tous les compteurs d'heures et l'analyse des pauses, donc par les Problèmes du Diagnostic et par la carte « Pause de 18:20 à 18:40 » du PDF animateur. C'est un **plancher**, à l'inverse des deux durées hebdomadaires qui sont des plafonds : 20 minutes (art. [L3121-16]), refusées en dessous par le service, libres au-dessus ; le défaut est 30 minutes. Donner plus que le Code est un choix d'organisation ; la seule direction qu'une application ne doit pas laisser prendre est l'autre. Un assistant la règle avec le même plancher (`modifier_parametres`, section `legal`).

**L'application ne réclame la pause d'un majeur qu'au-delà de six heures de travail continu**, alors que l'art. [L3121-16] la rend due « dès que le temps de travail quotidien atteint six heures » : écart assumé, que `travailContinuMax` lit comme un dépassement. Un créneau de six heures exactes (14 h-20 h) deviendrait sinon un écart dur impossible à couvrir, la pause tombant à sa fin, où personne n'a plus rien à relayer. **Le plancher du mineur ne se stocke pas, il s'applique à la lecture** : les 30 minutes de l'art. [L3162-3] sont d'ordre public, mais une édition qui accorde 25 minutes donne 25 à ses majeurs et 30 à ses mineurs (`dureePauseMinutes(true)` rend `max(valeur, 30)` au lieu de refuser le réglage).

### Ce que la pause déduit, ce que l'amplitude compte

La pause est du repos, pas du travail effectif (art. L3121-1) : elle est **déduite**, payée ou non, sans rien à déclarer ; dans un plan sans écart dur, toute pause déduite a bien été prise (`travailContinuMax`). La déduction vaut partout :

| Où | Ce qui est mesuré |
|---|---|
| `dureeQuotidienneMax`, `dureeHebdomadaireMax`, `dureeHebdomadaireMaxDeuxSemaines` | travail effectif : amplitude moins les pauses dues, sommé sur la semaine ISO |
| Diagnostic Charge, CSV « Heures pour la paie » (`PlanningHoursService`), `consulter_charge`, équité (`EquiteService`), KPI (`PlanningKpiService`) | idem (sauf les instantanés anciens) |
| volumétrie (`ProblemScaleService`) | idem pour les sièges tenus ; un siège vide compte son amplitude |

`EffectiveWork` est l'unique endroit où ce calcul vit. Une pause est due **par journée et par animateur** (une séquence ne traverse pas minuit) : tout lecteur hebdomadaire groupe par jour avant de sommer (`LegalConstraints.joursAvecParametres`). Un vrai trou entre deux vacations ne fait rien déduire : aucune séquence n'y dépasse six heures, le trou est la pause. **L'amplitude journalière se voit, elle ne se borne pas** : du premier début à la dernière fin, trous et pauses compris, elle s'affiche (maximum, journées au-delà de 12 h) dans Charge, le CSV, `consulter_charge` et la timeline de la fiche ; le seuil est une constante (`PlanningHoursService.SEUIL_AMPLITUDE_MINUTES`) que aucune règle ne lit, borner l'amplitude attendant l'avis d'un juriste.

L'amplitude reste la grandeur de trois cas : les trois compteurs de prime de la paie (dimanche, jour férié, « Nuit (paie) » après 22 h), car une prime se paie sur la présence et une pause ne se range pas d'un côté de minuit sans inventer quand elle a été prise, d'où des colonnes qui ne s'additionnent pas au total (la soirée n'est pas une prime : une seule heure réglable, [ADR 0055](repo:docs/decisions/0055-une-seule-soiree-la-nuit-de-la-paie-a-part.md)) ; un siège vide dans la volumétrie (`hoursToFill`), dont le coût en pauses est inconnu ; et les KPI d'un instantané ancien, dont les sièges ne portent pas d'horaire. La borne « charge horaire » de l'écran Besoin relève de même les deux plafonds de la pause prise dessous (`maxDailyAmplitude`) : diviser une amplitude par un plafond de travail effectif réclamerait des gens dont le plan n'a pas besoin, la seule erreur qui compte pour une borne annoncée comme une preuve.

## La pause légale : un trou ou un relais

Une pause due se prend de deux manières, et l'outil n'en connaît pas de troisième : **un trou** d'au moins `dureePauseMinutes` dans la grille (il rompt la séquence, plus rien n'est dû de part et d'autre) ou **un relais**, un collègue du **même stand** tenant une place pendant toute la pause. Sans l'un ni l'autre, c'est un **écart dur**, un point par pause non relayable, porté par `travailContinuMax`, plus le forfait d'exclusion d'éligibilité pour un mineur ([les exclusions](pourquoi-ces-regles.md)). Les pauses dues sortent de `PauseSurPoste`, que le rapport des pauses, le PDF animateur et le flux ICS lisent aussi : aucun ne diverge sur ce qui est dû ni sur quand.

**Pourquoi dur et non dosé.** Un relais qui n'existe pas n'est pas un confort perdu : sans personne pour tenir le stand, la personne ne peut pas le quitter, sa « pause » reste du travail effectif (art. L3121-1 et L3121-2 ; la rémunérer n'en change pas la qualification, Cass. soc. 22 mai 2019, n° 17-26.914), et les vingt minutes de l'art. L3121-16 ne sont pas données. C'est aussi ce qui autorise la déduction ci-dessus : les deux décisions ne tiennent qu'ensemble. La règle mord sur un **stand à une seule place tenu plus de six heures d'affilée** : aucune affectation n'atteint zéro dur ; retaillez la grille ou ouvrez une place de plus, il n'y a pas de poids à baisser.

## La coupure repas

`coupureRepasObligatoire` (dure) et `coupureRepasPlacementPrefere` (soft) portent la coupure repas. **Ce n'est pas le Code du travail** : la seule pause qu'il impose est celle de l'art. L3121-16, que `travailContinuMax` porte déjà. C'est la règle d'organisation de l'événement, pour laquelle la grille du classeur source taille ses vacations de midi, tenue en dur par choix sous la catégorie protégée « Organisation (repas) ».

### La règle, exactement

Pour un couple (animateur, date) et chaque fenêtre repas déclarée :

- elle est **due** si la personne travaille de part et d'autre : un poste commence avant l'ouverture de la fenêtre et un poste finit après sa fermeture (qui commence à 19 h a mangé avant, qui termine à 14 h mangera après) ;
- elle est **satisfaite** si un trou libre d'au moins la durée paramétrée tient entièrement dans la fenêtre (12-13, 13-14 ou tout ce qui se place entre sur 12 h-14 h à 60 minutes) : une coupure 13 h 45-14 h 45 ne compte que pour ses quinze premières minutes, la fenêtre étant le service de restauration ;
- la **pénalité** est le nombre de minutes manquantes, jamais un tout-ou-rien : une journée à un quart d'heure près et une journée qui ne s'arrête jamais ne sont pas le même problème, et un palier ne laisserait aucune pente à descendre ;
- il y a **une coupure par fenêtre traversée** : une journée 10 h-23 h en doit deux.

La coupure vaut **une heure** par défaut (`coupureRepasMinutes`) : une fenêtre de deux heures se divise en deux créneaux entiers (12-13 ou 13-14 le midi, 19-20 ou 20-21 le soir), l'organisation réelle de l'événement. Une fenêtre plus courte que la coupure qu'elle exige est écartée d'office (`FenetreRepas.depuis`) : sanctionner une saisie n'est pas le rôle du score. **Une coupure repas est une pause au sens de l'art. L3121-16** : elle rompt la séquence continue, le compteur des six heures repart de zéro (`PauseSurPoste.sequences` rompt sur tout trou d'au moins la pause légale ; `RepasConstraintsTest` le verrouille, rien dans le code ne l'écrit).

### La rotation et ce qu'elle coûte

Offrir le choix entre 12-13 et 13-14 suppose deux créneaux distincts à midi et que quelqu'un tienne le stand pendant que les autres mangent : la plage d'ouverture du stand à midi nomme son propre effectif, sans quoi une rotation réclame deux équipages complets. Une grille en blocs jointifs (11 h-12 h puis 12 h-13 h) ne demande aucun réglage. Le **repos quotidien** de 11 h reste dû entre la fin de soirée et le matin suivant : le plancher de l'écran Besoin ne le voit pas et peut annoncer une marge confortable pendant qu'une partie de l'effectif est inutilisable.

`coupureRepasPlacementPrefere` départage ensuite 12-13 de 13-14 en pénalisant la distance au bout de la fenêtre vers lequel elle penche : **le midi le plus tard** (les stands viennent d'ouvrir), **le soir le plus tôt** (pour rouvrir ensuite). Elle lit ce que la personne *pourrait* choisir : une journée qui laisse tout le midi libre ne coûte rien. La couverture des stands étant dure, son arbitrage avec cette préférence répartit la rotation. Le sens est le paramètre `placementRepas` (*Paramètres › Organisation*) : `FIN_MIDI_DEBUT_SOIR` par défaut ; `DEBUT` ou `FIN` imposent le même sens aux deux fenêtres ; `AUCUN` éteint la préférence sans toucher à la coupure, toujours due. L'écran n'a qu'une ligne, « Coupure repas », dont le niveau se règle ; le terme de placement reste souple, de poids 1 ([ADR 0123](repo:docs/decisions/0123-une-seule-entree-de-repas-placement-en-parametre.md)).

### Deux indépendances

**Indépendante de la pause légale** : un relais dit que les vingt minutes de l'art. L3121-16 ont lieu, il ne dit rien du déjeuner ; satisfaire l'une ne dispense jamais de l'autre (un trou d'une heure coupe la séquence de six heures, seul point commun). **Indépendante de la forme de la grille** : les fenêtres repas voyagent en faits de problème (`FenetreRepas`, projeté depuis `ParametresLegaux`) sur toute grille. Sur une grille dont **un seul créneau couvre toute la fenêtre** (une vacation 10 h-20 h d'un bloc), le titulaire ne peut pas s'absenter : aucune affectation n'atteint zéro dur ; retaillez la grille ou éteignez la règle.

### Où les autres écrans la lisent

Le rapport des pauses liste la coupure due, le plus grand trou libre et ce qui manque, par le **même `CoupureRepas`** que la règle. L'écran Besoin compte la coupure dans son plancher (cinquième borne de `StaffingAnalyzer`), mais `StaffingResource` ne lui transmet les fenêtres que si la règle est active : une règle que le solveur n'a pas à honorer ne doit pas relever le nombre d'animateurs à recruter. Un **siège qui couvre toute la fenêtre** y ne laisse aucun trou pour manger à son titulaire ; un siège qui déborde des deux côtés ne relève rien : c'est la grille infaisable ci-dessus.

## La convention collective de l'Animation (ÉCLAT, IDCC 1518)

Elle **ne s'applique pas** : l'organisation a confirmé qu'elle n'en relève pas ; tout ce que le code cite est le Code du travail seul. C'est un **fait déclaré, pas une vérification juridique**. Si elle s'appliquait, l'art. 5.3 imposerait 45 minutes de coupure à toute journée (les 30 minutes retenues sont sous ce plancher) et plafonnerait l'amplitude à 12 h, et l'art. 5.2 donnerait deux jours de repos consécutifs à tout salarié, ce qui interdirait les douze jours d'affilée. Une réserve reste à lever : une page Légifrance rendait ces articles « non en vigueur » alors que les textes consolidés de 2024 les portent « en vigueur, étendu ».

## Autorisations des moins de 16 ans : suivies, jamais imposées au solveur

Employer pendant les vacances scolaires une personne de moins de 16 ans suppose l'autorisation de l'inspection du travail ([L4153-3], [D4153-5]), réputée accordée sans refus motivé dans les huit jours francs ([R4153-6]), et l'accord écrit du représentant légal ([D4153-5]). L'application ne les impose pas : **aucune règle du solveur, et aucun calcul refusé**. Elle suit, pour chaque animateur de moins de 16 ans le premier jour de l'édition (le premier créneau ; celui qui a 16 ans pendant l'événement reste suivi), l'état de ces deux autorisations : à demander (par défaut), demandée (avec sa date), reçue (avec sa date) ou sans objet (un bénévole : l'autorisation de l'inspection n'est due que pour un salarié, ce que l'application ne sait pas). Une autorisation à demander ou demandée est *manquante* ; elle alimente la ligne de la carte « Prêt pour l'événement » (tous les animateurs suivis de l'édition active) et la section Mineurs du rapport de conformité (écran, CSV et PDF), qui ne compte que ceux qui ont un siège dans le plan publié. Le document lui-même n'est jamais conservé, et la visite médicale ([R4624-18]) comme le consentement parental d'un bénévole ne sont pas suivis. La condition de repos continu des vacances scolaires ([D4153-2]) reste à vérifier hors de l'application.

## Hors périmètre assumé

**Durée hebdomadaire moyenne de 44 h sur 12 semaines ([L3121-22]).** Un événement couvre quelques semaines ISO au plus : le solveur ne connaît ni les semaines précédentes ni les suivantes. C'est une limite structurelle. Le contrôle relève du service RH, à partir du cumul hebdomadaire que le Planning par personne expose.

**Travail de nuit des majeurs ([L3122-1] et suivants).** `chevaucheNuit()` n'est consulté que par les règles des mineurs, alors que les scénarios livrés comportent un créneau nocturne quotidien. La qualification de « travailleur de nuit » dépend d'un seuil et d'une régularité, mais aussi du contrat, d'un accord collectif ou d'une autorisation de l'inspection, des faits que l'application ne détient pas. La numérotation exacte des articles reste non vérifiée : contrôle manuel d'ici là, avec un juriste.

| Autre sujet | Pourquoi hors périmètre |
|---|---|
| Heures supplémentaires, contingent annuel ([L3121-30]) | Le planning produit est l'assiette du décompte, pas le décompte |
| Nature des indisponibilités | `joursIndisponibles` est un `Set<LocalDate>` non typé : impossible de distinguer un repos légal, un congé payé et une convenance |
| Dérogation sectorielle aux jours fériés ([R3164-2]) | Non instruite ; le défaut le plus protecteur s'applique |
| Repos dominical des mineurs ([L3132-3], [L3164-3] à [L3164-5], [R3164-1]) | Les dérogations de L3132-4 et L3132-8 ne s'appliquent pas aux moins de 18 ans, et seuls des apprentis de douze secteurs énumérés peuvent travailler le dimanche. Le secteur de l'organisateur et le statut de chaque animateur sont des faits que le dépôt ne contient pas : un mineur placé un dimanche est accepté, à contrôler manuellement |

[D4153-2]: https://www.legifrance.gouv.fr/search/code?tab_selection=code&searchField=NUM_ARTICLE&query=D4153-2
[D4153-5]: https://www.legifrance.gouv.fr/search/code?tab_selection=code&searchField=NUM_ARTICLE&query=D4153-5
[L3121-16]: https://www.legifrance.gouv.fr/search/code?tab_selection=code&searchField=NUM_ARTICLE&query=L3121-16
[L3121-22]: https://www.legifrance.gouv.fr/search/code?tab_selection=code&searchField=NUM_ARTICLE&query=L3121-22
[L3121-30]: https://www.legifrance.gouv.fr/search/code?tab_selection=code&searchField=NUM_ARTICLE&query=L3121-30
[L3121-35]: https://www.legifrance.gouv.fr/search/code?tab_selection=code&searchField=NUM_ARTICLE&query=L3121-35
[L3122-1]: https://www.legifrance.gouv.fr/search/code?tab_selection=code&searchField=NUM_ARTICLE&query=L3122-1
[L3131-1]: https://www.legifrance.gouv.fr/search/code?tab_selection=code&searchField=NUM_ARTICLE&query=L3131-1
[L3132-2]: https://www.legifrance.gouv.fr/search/code?tab_selection=code&searchField=NUM_ARTICLE&query=L3132-2
[L3132-3]: https://www.legifrance.gouv.fr/search/code?tab_selection=code&searchField=NUM_ARTICLE&query=L3132-3
[L3162-3]: https://www.legifrance.gouv.fr/search/code?tab_selection=code&searchField=NUM_ARTICLE&query=L3162-3
[L3164-1]: https://www.legifrance.gouv.fr/search/code?tab_selection=code&searchField=NUM_ARTICLE&query=L3164-1
[L3164-2]: https://www.legifrance.gouv.fr/search/code?tab_selection=code&searchField=NUM_ARTICLE&query=L3164-2
[L3164-3]: https://www.legifrance.gouv.fr/search/code?tab_selection=code&searchField=NUM_ARTICLE&query=L3164-3
[L3164-5]: https://www.legifrance.gouv.fr/search/code?tab_selection=code&searchField=NUM_ARTICLE&query=L3164-5
[L4153-3]: https://www.legifrance.gouv.fr/search/code?tab_selection=code&searchField=NUM_ARTICLE&query=L4153-3
[R3164-1]: https://www.legifrance.gouv.fr/search/code?tab_selection=code&searchField=NUM_ARTICLE&query=R3164-1
[R3164-2]: https://www.legifrance.gouv.fr/search/code?tab_selection=code&searchField=NUM_ARTICLE&query=R3164-2
[R4153-6]: https://www.legifrance.gouv.fr/search/code?tab_selection=code&searchField=NUM_ARTICLE&query=R4153-6
[R4624-18]: https://www.legifrance.gouv.fr/search/code?tab_selection=code&searchField=NUM_ARTICLE&query=R4624-18
