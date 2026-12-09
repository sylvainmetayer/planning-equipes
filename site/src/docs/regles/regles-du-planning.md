# Régler les règles du planning

> **En bref**
>
> - Vous ajustez les seuils et le niveau de chaque règle, et vous repérez une règle bloquée par une donnée absente.
> - Sur quel écran : *Règles du planning* (entrée *Règles* du menu), onglet *Liste des règles* ; les seuils s'écrivent dans *Paramètres*.
> - À avoir fait avant : avoir lancé un calcul, pour lire les écarts de la dernière analyse.

Vous ajustez ce qui décide du plan : les seuils, le niveau de chaque règle d'organisation, et vous savez quand une règle est bloquée par une donnée absente.

![La page Règles du planning](/images/fr/regles.webp "Règles du planning")

Tout se règle dans *Règles du planning* (entrée *Règles* du menu), onglet *Liste des règles*, en trois blocs. Rien ne s'écrit avant « Enregistrer », et « Relancer le calcul » est à un clic. Ces règles viennent du droit du travail : [ce que le Code du travail impose à un planning](/code-du-travail/) dit ce que le logiciel applique de lui-même et ce qu'il laisse à votre jugement.

## Obligations légales

Une ligne par règle imposée par la loi, en lecture seule : son nom en clair et l'article qui la fonde, les seuils qu'elle lit, les écarts de la dernière analyse, et un lien « Régler dans Paramètres » vers *Paramètres › Légal*, seul endroit où les seuils s'écrivent. Un clic sur le nom ouvre son texte complet et l'historique de ses réglages.

## Politique de l'organisation

Les règles que votre organisation se donne : l'équilibre de la charge, la continuité sur un stand, la coupure repas, l'encadrement des mineurs par un majeur. Chacune a un **niveau**, que vous choisissez pour l'édition :

- **Obligatoire** : un plan qui l'enfreint n'est pas livrable, comme pour une règle légale. Elle est comptée, pas pesée : l'écran n'offre alors aucun poids ;
- **Forte**, **Normale** ou **Légère** : une préférence que le calcul fait peser en conséquence. Le poids exact (de 1 à 500) est dans le panneau de la règle ; « Normale » est le niveau livré.

Rendre obligatoire une règle que l'édition ne peut pas tenir donne un plan impossible : le diagnostic des échecs durs la nomme. Désactiver une règle protégée (la coupure repas, l'encadrement des mineurs) demande une confirmation, qui rappelle que vous restez l'employeur et le responsable du planning diffusé ; l'écran montre en permanence ce qui est désactivé, et rien n'est désactivé à votre place. Les deux règles de lieu sont rangées sous un titre commun, *Dispersion sur la journée* (changements de lieu éloignés, lieux visités dans la journée), chacune gardant sa ligne, son niveau et son interrupteur : c'est un regroupement à l'écran, aucune règle n'est fusionnée.

## Avancé

Le reste, replié par défaut (« Réglages avancés ») : l'affectation, les ajustements, les verrouillages, les préférences d'agrément. Une règle y est dosée en trois positions (faible, normale, forte) et peut être éteinte. Un lien vers une règle de ce bloc l'ouvre tout seul.

## Les seuils, dans Paramètres

![Paramètres, onglet Légal](/images/fr/docs/parametres-legal.webp "Paramètres › Légal : les plafonds et les fenêtres de repas")

Les réglages que lisent les règles sont dans trois onglets de *Paramètres*, derrière « Réglages avancés » : *Légal*, *Organisation* et *Calcul*. *Légal* et *Organisation* listent, sur un seul formulaire, tous les seuils que les règles lisent (plafonds hebdomadaires, pause, coupure repas, jours d'affilée, trajets, services tardifs) ; chaque ligne de *Règles du planning* y renvoie, et rien ne s'écrit avant « Enregistrer ». *Calcul* affiche la durée du calcul et l'arrêt faute de progrès, réglés pour toute l'instance ([Calculer le planning](calculer-planning.md#régler-la-durée-du-calcul)), et porte l'e-mail de fin de calcul, le début de la soirée (la seule soirée de l'application) et la typologie polyvalente.

## Quand une règle ne peut pas s'améliorer : le plancher

Une règle qui pénalise la quasi-totalité de ce qu'elle évalue mesure en réalité une donnée absente du référentiel : aucun souhait déclaré, aucun référent. Ses points sont un **plancher** qu'aucun calcul ne fera bouger. La page le signale, nomme la donnée et mène à sa saisie.

## Retrouver qui a changé un poids

Chaque changement de poids ou d'activation est gardé avec ses valeurs avant et après, sa date et son origine (écran, assistant, scénario, duplication), sans rien de nominatif, aussi longtemps que l'édition. Le panneau d'une règle le pose à côté des calculs qui ont suivi.

## Pauses, jours d'affilée et trajets

Quatre règles ont leurs seuils dans *Paramètres › Organisation*.

- **La pause : un trou ou un relais.** Une pause légale due se prend de deux manières : un **trou** d'au moins la durée réglée dans la grille, ou un **relais**, un collègue du même stand tenant une place pendant toute la pause. Sans l'un ni l'autre, le plan est refusé, comme pour un dépassement d'heures ; rien à déclarer, ouvrez la place et le calcul s'en sert. La pause étant du repos, elle est **déduite partout** (plafonds quotidien et hebdomadaires, heures et équité, Besoin, indicateurs) : un seul nombre d'heures sur tous les écrans.
- **Les jours d'affilée.** La règle limite les jours travaillés consécutifs : **huit par défaut, le nombre se règle**. Le calcul pénalise les jours en trop sans bloquer, aucun texte n'imposant un décompte glissant ; une organisation qui veut un plafond bloquant l'allume pour son édition depuis la même page. Un seuil vaut mieux qu'un dosage : sur une grille qui réclame presque tout le monde tous les jours, un jour de plus ou de moins décide si un planning sans écart existe, là où aucun poids ne le peut.
- **L'amplitude d'une journée.** La règle plafonne l'écart entre le premier début et la dernière fin d'une personne un même jour, pauses comprises : **12 h par défaut, le plafond se règle**. Elle est **éteinte par défaut** ; une fois allumée pour l'édition, c'est une préférence forte (chaque minute au-delà est comptée) que vous pouvez rendre obligatoire. La loi ne borne l'amplitude qu'indirectement, par le repos quotidien de 11 h que le calcul tient déjà : le niveau et le plafond qui vous conviennent dépendent de la convention collective de votre organisation, qu'il vous revient de vérifier.
- **Le temps de trajet entre deux sièges.** Deux sièges d'une même personne sur deux lieux éloignés doivent laisser le temps d'aller de l'un à l'autre à pied : le temps de marche se calcule d'après la distance, un facteur de détour et une vitesse de marche, **réglables**, avec une tolérance. Chaque minute qui manque au battement est pénalisée. Le Rail et la timeline marquent d'un chevron rouge un enchaînement trop serré (« 20 min à pied, 10 min de battement ») ou un trajet pris sur la pause, et la page Problèmes les liste.

Le nom, l'article de loi et la raison de chaque règle sont dans le catalogue de l'application (écran Règles du planning) ; ce qu'elle coûte et ce qui a été écarté sont dans [Les règles du solveur](../comprendre/pourquoi-ces-regles.md).
