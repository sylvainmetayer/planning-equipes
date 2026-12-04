# Comprendre un planning qui coince

> **En bref**
>
> - Vous ouvrez *Diagnostic* (entrée du menu) : l'onglet *Problèmes* dit ce qui bloque, et « Que faire ? » propose le geste qui le règle.
> - L'onglet *Risques* dit où le plan est fragile : qui est irremplaçable, quelles heures sont tendues, ce que donneraient des absences.
> - À faire avant : avoir lancé un calcul ou importé un plan. Pour la charge de chacun et les pauses, voir [Lire la charge et les pauses](lire-la-charge-et-les-pauses.md).

Un planning laisse des sièges vides ou une règle cède : vous savez pourquoi, où, qui est concerné, et quel geste corrige le problème en premier.

![Le diagnostic d'un planning](/images/fr/diagnostic.webp "Le Diagnostic : ce qui bloque, ce qui manque, ce qui est fragile")

Le résumé se lit aussi en tête de l'onglet *Calculer* de la page Planning.

## Lire le bilan en quelques phrases

Le bilan chiffré du plan (son **score**) se dit sans vocabulaire technique :

- les règles obligatoires respectées ou non ;
- les sièges restés vides, et le jour qui en compte le plus ;
- les deux ou trois règles qui pèsent sur l'organisation ;
- ce qui vient d'une donnée absente : la règle ne peut alors pas s'améliorer, c'est un **plancher** ([Régler les règles du planning](regles-du-planning.md#quand-une-règle-ne-peut-pas-saméliorer--le-plancher)) ;
- les ajustements manuels en cause ;
- juste après un calcul, ce qui a changé par rapport au plan d'avant.

Chaque règle et chaque jour cités mènent à leur ligne ; aucune personne n'est nommée.

## Trouver ce qui bloque : l'onglet Problèmes

![L'onglet Problèmes du Diagnostic](/images/fr/docs/problemes.webp "L'onglet Problèmes : chaque constat, et quoi faire")

Le premier onglet trie les blocages par gravité : les causes d'infaisabilité détectées sans calcul, et les règles encore en défaut après la dernière analyse. Chaque carte dit :

- **où** : les trois stands ou jours les plus touchés, chacun ouvrant la page Planning sur ce créneau, panneau du siège ouvert ;
- **qui** : les personnes les plus concernées, chacune ouvrant sa fiche.

Quand une règle a buté sur des exceptions saisies à la main, elles sont nommées une par une, avec les pauses légales que personne ne peut relayer. Sous les cartes, « Où se concentrent les écarts » croise les écarts avec les journées, les stands ou les personnes.

## Appliquer le geste qui règle le problème : « Que faire ? »

Sous chaque problème, l'application liste les gestes réels qui le règlent, avec leur raison.

1. Lisez la raison de chaque geste proposé.
2. « Qui peut tenir ce siège ? » s'ouvre sur place, et « Placer » remplit le siège sans quitter le Diagnostic.
3. Les autres gestes ouvrent l'écran concerné déjà positionné : grille Compétences, fiche du stand, plafond de la règle, verrous, ajustements en cause.

« Baisser l'importance » vient toujours en dernier. Une journée déjà commencée ne propose rien qui la modifierait.

## Repérer les points de défaillance : la section Fragilité

L'onglet *Risques* réunit quatre lectures, de haut en bas : la fragilité, « À former » (voir [Savoir combien de personnes recruter](dimensionner-l-equipe.md)), la tension et la simulation de désistements.

La section *Fragilité* dit qui est un point de défaillance unique : pour chaque personne, les créneaux qui passeraient sous l'effectif minimum si elle se désistait, surtout ceux que personne d'autre ne pourrait reprendre, et les stands qu'elle seule sait tenir. Trois gestes par personne :

- « Verrouiller » garde son planning tel quel au prochain calcul ;
- « Qui peut remplacer » ouvre le siège qu'elle laisserait le plus difficile à tenir ;
- « Former » ouvre la grille des compétences sur les typologies de ses stands.

## Voir la tension heure par heure : la section Tension

La section *Tension* croise le jour avec la tranche horaire, sur le planning enregistré. Une colonne par tranche horaire de la grille.

- Chaque case donne les personnes réellement libres moins les sièges restés vides : rouge sous zéro, vert au-dessus.
- Chaque case porte une gravité (calme, surveillée, élevée, critique), fondée sur des règles nommées : sièges vides que personne ne peut tenir, siège irremplaçable, stand sans spécialiste, sièges fragiles au-delà de la marge.
- Une case ouvre le panneau du siège de sa tranche.
- La pire tranche de chaque journée donne ses raisons ; une tranche déjà commencée est grisée.

## Tester le plan face aux absences : Simuler des désistements

![La simulation de désistements et son résultat](/images/fr/docs/desistements.webp "Simuler des désistements : les créneaux qui passeraient sous l'effectif minimum")

« Mon plan tient-il si 8 % de l'équipe manque, comme l'an dernier ? » La section *Simuler des désistements* répond avant le jour J.

1. Saisissez un taux d'absence, le même pour toute l'équipe : l'écran vous le demande.
2. Cliquez sur « Simuler » ; les champs « Graine » et « Tirages » ont une valeur par défaut, laissez-les. L'application essaie, des centaines de fois, des absences au hasard, cherche à chaque fois des remplaçants avec les mêmes critères que « Qui peut tenir ce siège ? », et compte combien de fois chaque créneau passe sous l'effectif minimum.
3. Lisez le résultat : la chance qu'au moins un créneau tombe sous l'effectif minimum (« environ 3 chances sur 10 »), les créneaux les plus exposés, et pour chacun ce que changerait une personne de plus capable de le tenir.
4. Cliquez sur un créneau pour ouvrir son siège ; les liens vers la fragilité, la tension et « À former » disent où agir.

Rien n'est recalculé ni modifié : la simulation lit le plan enregistré. Le détail (tirages, graine, limites, ce que la simulation ne vérifie pas) est dans [Faisabilité, fragilité et pauses côté API](../comprendre/api-faisabilite-et-pauses.md#simulation-de-désistements).

## Quand un calcul dégrade le plan

Le score d'avant s'affiche à côté de celui d'après. Si le nouveau plan est moins bon sans qu'aucune règle obligatoire soit enfreinte, l'écran le dit et propose de revenir au plan précédent ([les versions](calculer-planning.md#garder-des-versions-du-plan)). Qui a fait quoi se retrouve dans [l'historique des actions](comptes-et-droits.md#lire-lhistorique-des-actions).
