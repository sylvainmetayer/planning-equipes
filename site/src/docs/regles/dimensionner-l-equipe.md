# Savoir combien de personnes recruter

> **En bref**
>
> - Vous lisez l'effectif minimum que vos stands exigent et les compétences à former en priorité.
> - Sur quel écran : *Diagnostic*, onglet *Besoin en animateurs*.
> - À avoir fait avant : saisir les stands, les créneaux et les horaires, seuls à servir au calcul ; aucun animateur n'est nécessaire.

Vous connaissez l'effectif minimum que vos stands exigent, avant même d'avoir saisi un animateur, et vous savez quelles compétences former en priorité. Tout se lit dans *Diagnostic*, onglet *Besoin en animateurs*, calculé à partir des seuls stands, créneaux et horaires.

## Lire la fiche de recrutement

![L'onglet Besoin en animateurs du Diagnostic](/images/fr/docs/besoin.webp "Besoin en animateurs : le minimum, et d'où il vient")

L'effectif minimum est **prouvé** : aucune équipe plus petite ne tient les sièges, y compris quand les jours d'affilée sont une règle obligatoire. La fiche donne le minimum de chaque typologie de jeu (plafond de créneaux par personne compris, et ce qu'il faudrait si personne n'en cumulait deux), combien de majeurs il faut au moins (tout l'effectif un jour férié, les soirées) et combien de mineurs au plus, et les indisponibilités que l'équipe absorbe chaque jour et chaque semaine. Chaque journée porte sa **marge avant calcul** : les personnes disponibles moins les sièges, sur sa tranche la plus serrée, dépliable tranche par tranche, sans aucun calcul. Chaque chiffre mène à l'écran qui le change : la liste des stands, la ligne de sa règle dans Règles du planning, la grille des compétences pour un goulot.

## Vérifier le minimum par un vrai calcul

1. Dans l'onglet *Besoin en animateurs*, lancez la vérification.
2. Choisissez le nombre de majeurs et de mineurs de l'équipe fictive. Dans les *Réglages avancés*, « Confirmer par un calcul » est coché : décochée, seule la borne exacte répond, tout de suite, par « au moins N » ; la durée du calcul se règle au même endroit.
3. Lisez le résultat. Le planning de l'édition n'est pas touché. Pendant le calcul, l'écran dit à quelle heure il a commencé et à quelle heure il finit au plus tard ; il suit l'état du serveur même après une coupure passagère, et une notification vous prévient à la fin, où que vous soyez.

Chaque essai est consigné dans l'historique avec son équipe, sa durée et son résultat, pour comparer les tailles essayées.

## Essayer une hypothèse : « Et si… »

Sous la vérification, le panneau « Et si… » recalcule les bornes sous une ou plusieurs hypothèses cumulées : des majeurs ou des mineurs en plus ou en moins, un stand fermé un jour, un siège de moins sur un stand (toute la journée ou sur une fenêtre), deux créneaux consécutifs fusionnés. Chaque hypothèse a sa ligne, puis une ligne « Toutes ensemble », avec pour chaque borne et pour la marge (effectif moins minimum) l'écart à l'édition telle qu'elle est. Rien n'est enregistré et aucun calcul n'est lancé ; le panneau répond même pendant un calcul. « Appliquer » ouvre l'écran où faire le changement : la liste des animateurs, la fiche du stand, le calendrier. Les bornes disent l'impossible, jamais le faisable : un minimum tenu sous hypothèse ne promet pas qu'un planning existe.

## Savoir qui former

La section « À former », dans l'onglet *Risques* du Diagnostic avec la fragilité et la tension, liste les typologies que le besoin dit en manque ou que la fragilité montre tenues par un seul spécialiste. Pour chacune : les chiffres de ces deux lectures et les jours en tension, un lien vers la grille des compétences filtrée sur elle, et les candidats, classés par jours en tension où ils sont disponibles, puis par souhait, puis par niveau (les débutants et les autonomes de la typologie, jamais un référent ni un polyvalent). Une typologie sans candidat relève du recrutement. Aucun calcul n'est lancé, rien n'est écrit, et la section s'exporte en CSV.

## Lire le planning par typologie

Sous les chiffres du besoin, la section « Le planning, typologie par typologie » lit le planning enregistré par typologie de jeu : sièges, heures, compétents, compétents jamais affectés, affectés sans la compétence ; chaque chiffre mène à l'écran où l'on agit. Un stand qui propose plusieurs typologies compte un siège dans chacune.

## Mesurer la taille du problème avant de calculer

La section « Volumétrie du problème » affiche les animateurs, les sièges à pourvoir, les créneaux, les ajustements manuels et, surtout, les **heures à pourvoir face au plafond légal** de ce que l'équipe peut travailler, jours d'indisponibilité déduits : un taux de remplissage proche de 1 annonce un planning infaisable avant qu'une minute de calcul soit dépensée. ## Comparer aux éditions passées

La colonne « vs historique » compare les spécialistes de chaque typologie, rapportés aux heures à pourvoir, à la médiane des éditions passées qui la documentent : à 25 % sous cette médiane ou pire, un bandeau le signale, ainsi qu'un rappel sous « Calculer le planning » et une ligne « pour information » dans l'état de l'édition. Il faut au moins deux éditions passées, sinon la colonne dit « pas d'historique ». Rien de tout cela ne bloque un calcul ni ne change le minimum.
