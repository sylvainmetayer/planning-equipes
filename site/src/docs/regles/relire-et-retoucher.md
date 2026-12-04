# Corriger un siège à la main

> **En bref**
>
> - Vous cliquez sur un siège de la page *Planning* : un panneau s'ouvre à côté, avec ses gestes (remplacer, déplacer, libérer, verrouiller).
> - Chaque changement est simulé avant d'être écrit, et refusé s'il casse une règle obligatoire.
> - À faire avant : un plan calculé ou importé. Pour dire où en est chaque journée, voir [Relire et figer une journée](relire-et-figer-une-journee.md).

Vous corrigez un siège à la main sans casser une règle, depuis la page *Planning*. Le calcul est une proposition : vous relisez, retouchez et décidez.

## Corriger un siège avec le panneau Siège

![Le panneau Siège ouvert sur un poste du planning](/images/fr/docs/siege.webp "Le panneau Siège : remplacer, expliquer, libérer, verrouiller")

1. Cliquez sur une case de la page *Planning* : un nom ou un siège libre du tableau, une vacation du rail, un stand de la carte. Le **panneau de ce siège** s'ouvre à côté : le stand, le créneau, la personne, les verrous, et ses gestes.
2. Choisissez « Remplacer » (« Pourvoir » sur un siège vide). Le panneau propose les meilleurs remplaçants (sur un siège vide, les meilleures personnes à placer), avec leur effet sur le score, c'est-à-dire sur la qualité du plan.
3. Cliquez sur « Aperçu » pour voir **l'avant et l'après** : ce que le changement règle sur ce siège et ce qu'il y abîme. « Appliquer » écrit alors exactement ce changement. Pour aller plus vite, « Affecter » écrit le changement aussitôt, en un clic.
4. Si le résultat ne convient pas, cliquez sur « Défaire », juste à côté.

Aucun e-mail ne part de ces gestes. Si le changement coûte en qualité, le panneau le dit.

### Déplacer ou échanger

- Sur un siège tenu, « Vers un autre siège… » choisit un siège libre où déplacer la personne, ou celui d'une personne avec qui l'échanger. L'aperçu s'affiche, puis « Appliquer ».
- « Voir tout le banc » montre tout le monde : qui n'est de service nulle part, et quelle règle empêcherait chacun de tenir la place. Sur un siège vide, « Placer » y affecte directement une personne.
- Sur un siège vide, la case « La garder au prochain calcul » (cochée par défaut) protège aussi la personne placée du prochain calcul.

### Expliquer, libérer, verrouiller

Sur un siège tenu, le panneau offre :

- **Expliquer** : dit en phrases pourquoi cette personne est là, avec les règles en défaut sur ce siège, lues avec les réglages de l'édition ;
- **Libérer** : vide le siège, en gardant la personne à l'écart de ce créneau au prochain calcul (case cochée par défaut) ;
- **Marquer absent** ;
- **verrouiller ou déverrouiller** le siège ;
- l'accès à la fiche de la personne.

Affecter, appliquer et libérer ne touchent le siège que s'il est encore tenu par la personne affichée.

### Défaire le dernier geste

Après chaque geste du panneau (affecter, déplacer, placer, libérer, marquer absent, verrouiller ou déverrouiller), « Défaire » apparaît à côté du résultat, tant que le panneau reste sur ce siège.

- Il rejoue le geste inverse par les mêmes contrôles : l'ancienne personne retrouve sa place, le verrou posé est retiré ou le verrou retiré reposé.
- « Marquer absent » se défait entièrement : le jour d'absence quitte la fiche et la personne retrouve ses places.
- Si le siège a changé entre-temps (un collègue, un calcul), « Défaire » est refusé et le panneau dit pourquoi.

### Laisser une note sur un siège

« Julie prend le relais à 15 h, elle a la clé de la réserve » : le panneau Siège porte une note libre de 280 caractères.

- Elle vaut pour tous les sièges du stand sur ce créneau et ces horaires, pas pour une personne : un nouveau calcul réécrit les sièges, la note reste sur le siège de même stand, jour et horaires.
- Si ce siège n'existe plus, la note est signalée « Siège disparu » sur la page Journée et sur *Aujourd'hui*, où on peut la supprimer ; elle n'est jamais rattachée ailleurs.
- Toute l'organisation la lit, y compris en lecture seule. Elle ne part dans aucun message, espace, PDF, calendrier ni sur l'affichage mural, et peut s'écrire pendant un calcul.
- Elle peut nommer quelqu'un : l'historique ne garde que le fait qu'elle a changé, jamais son texte, et elle disparaît avec l'édition.

## Ce que l'application vérifie pour vous

Un changement appliqué (depuis le panneau, l'écran *Aujourd'hui* ou un assistant) est **simulé à nouveau avant d'écrire**.

| Situation | Ce qui se passe |
| --- | --- |
| Le changement casse une règle obligatoire | Refusé, la règle est nommée |
| Le créneau est déjà commencé | Refusé |
| Le siège est verrouillé | Refusé |
| Un calcul est en cours | Refusé |
| Le changement coûte en qualité | Appliqué, et l'application le dit |
| « Libérer » (marquer une absence le jour J) | Passe toujours : le plan qu'on répare ne doit jamais le bloquer |

Ensuite, le panneau propose de prévenir les personnes concernées (le changement n'est pas publié) et, si une place est restée vide, de corriger le reste par un recalcul partiel.
