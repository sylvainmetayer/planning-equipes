# Relire et retoucher le planning

Vous relisez le planning journée par journée, vous corrigez un siège à la main sans casser une règle, et vous dites où en est chaque journée. Le calcul est une proposition : vous relisez, retouchez et décidez, toujours depuis la page *Planning*.

## Corriger un siège avec le panneau Siège

Un clic sur n'importe quelle case de la page Planning (un nom ou un siège libre du tableau, une vacation du rail, un stand de la carte) ouvre à côté le **panneau de ce siège** : le stand, le créneau, la personne, les verrous, et ses gestes.

### Remplacer

« Remplacer » (« Pourvoir » sur un siège vide) cherche qui peut prendre ce siège.

1. Le panneau propose les meilleurs remplaçants (sur un siège vide, les meilleures personnes à placer), avec leur effet sur le score.
2. « Affecter » écrit le changement aussitôt, en un clic. S'il coûte en qualité, le panneau le dit, et « Défaire » est juste à côté. Sur un siège vide, la case « La garder au prochain calcul » (cochée par défaut) protège aussi la personne placée du prochain calcul. Aucun e-mail ne part de ce geste.
3. « Aperçu » montre d'abord **l'avant et l'après** : le score, ce que le changement règle sur ce siège et ce qu'il y abîme ; « Appliquer » écrit alors exactement ce changement.

Sur un siège tenu, « Vers un autre siège… » choisit plutôt un siège libre où déplacer la personne, ou celui d'une personne avec qui l'échanger : l'aperçu s'affiche, puis « Appliquer ». Un changement qui casserait une règle obligatoire est annoncé « Refusé », en la nommant, et ne s'applique pas.

« Voir tout le banc » montre tout le monde : qui n'est de service nulle part, et quelle règle empêcherait chacun de tenir la place. Sur un siège vide, « Placer » y affecte directement une personne.

### Expliquer, libérer, verrouiller

Sur un siège tenu, « Expliquer » dit en phrases pourquoi cette personne est là : les règles en défaut sur ce siège, lues avec les réglages de l'édition. Le panneau offre aussi *Libérer* (en gardant la personne à l'écart de ce créneau au prochain calcul, case cochée par défaut), *Marquer absent*, verrouiller ou déverrouiller, et l'accès à la fiche de la personne. Affecter, appliquer et libérer ne touchent le siège que s'il est encore tenu par la personne affichée.

### Défaire le dernier geste

Après chaque geste du panneau (affecter, déplacer, placer, libérer, marquer absent, verrouiller ou déverrouiller), « Défaire » apparaît à côté du résultat, tant que le panneau reste sur ce siège. Il rejoue le geste inverse par les mêmes contrôles : l'ancienne personne retrouve sa place, le verrou posé est retiré ou le verrou retiré reposé. « Marquer absent » se défait entièrement : le jour d'absence quitte la fiche et la personne retrouve ses places. Si le siège a changé entre-temps (un collègue, un calcul), « Défaire » est refusé et le panneau dit pourquoi. Aucun e-mail ne part.

### Laisser une note sur un siège

« Julie prend le relais à 15 h, elle a la clé de la réserve » : le panneau Siège porte une note libre de 280 caractères. Elle vaut pour tous les sièges du stand sur ce créneau et ces horaires, pas pour une personne : un nouveau calcul réécrit les sièges, la note reste sur le siège de même stand, jour et horaires. Si ce siège n'existe plus, la note est signalée « Siège disparu » sur la page Journée et sur Aujourd'hui, où on peut la supprimer ; elle n'est jamais rattachée ailleurs. Toute l'organisation la lit, y compris en lecture seule ; elle ne part dans aucun message, espace, PDF, calendrier ni sur l'affichage mural, et peut s'écrire pendant un calcul. Elle peut nommer quelqu'un : l'historique ne garde que le fait qu'elle a changé, jamais son texte, et elle disparaît avec l'édition.

### Ce que l'application vérifie pour vous

Un changement appliqué (depuis le panneau, l'écran Aujourd'hui ou un assistant) est **simulé à nouveau avant d'écrire**. Il est refusé s'il casse une règle obligatoire (nommée), sur un créneau déjà commencé, sur un siège verrouillé et pendant un calcul ; s'il coûte en qualité, l'application le dit. *Libérer* passe toujours : marquer une absence le jour J ne doit jamais être bloqué par le plan qu'on répare. Ensuite, le panneau propose de prévenir les personnes concernées (le changement n'est pas publié) et, si une place est restée vide, de corriger le reste par un recalcul partiel.

## Changer l'état d'une journée

Chaque journée est **à relire**, **relue** ou **figée**.

1. Sur la page Planning, repérez le compteur de ce qu'il reste à regarder (sièges vides et pauses sans relais) : il mène aux problèmes du Diagnostic.
2. Cliquez sur le bouton d'état de la journée (« À relire », « Relue le… » ou « Figée »). Un contrôle à trois valeurs s'ouvre, avec les prérequis de ce jour : écarts aux règles obligatoires, sièges vides, pauses sans relais, sièges irremplaçables.
3. Choisissez « Relue », éventuellement quand même, avec un commentaire, puis « Enregistrer l'état ». « Figée » demande une confirmation : elle pose un verrou de journée, visible dans *Règles du planning*, onglet *Verrouillages* ; le calcul ne touchera plus à cette journée, et le commentaire de relecture est gardé.

Un lecteur voit l'état sans bouton pour le changer ; pendant un calcul, l'état ne se change pas (il réécrit ses sièges en se terminant : attendez sa fin ou arrêtez-le). L'avancement se lit dans l'onglet *Calculer* (« 3 journées sur 12 ») et par une coche sur chaque journée relue du mini-mois.

### Les trois états d'une journée

| État | Ce que cela veut dire | Ce qu'un nouveau calcul en fait |
| --- | --- | --- |
| À relire | Personne ne l'a relue | Il la recalcule librement |
| Relue | Quelqu'un l'a relue, rien n'est figé | Il peut la recalculer, et elle redevient alors à relire |
| Figée | Elle porte un verrouillage de journée entière | Il n'y touche plus |

Seul votre geste rend une journée « Figée » : la relire ne la verrouille jamais ([les verrous](ajustements-et-verrous.md)). Retirer le verrouillage de journée la rend relue si elle l'avait été, à relire sinon. Une journée figée compte comme relue dans l'avancement, même verrouillée depuis l'écran des verrous sans avoir été relue. La phase de l'édition ne change pas l'état des journées.

### Relire ou figer plusieurs journées d'un coup

La veille de la publication, plutôt que journée après journée : dans le sélecteur de journée de la page Journée, « Relire ou figer plusieurs journées » prend la première puis la dernière journée d'une plage. Une fenêtre liste chaque journée, son état et ce qu'il reste à vérifier, et laisse choisir l'état : à relire, relue ou figée, avec un commentaire facultatif. Les journées qui ont un prérequis manifestement manqué (un siège vide, un écart obligatoire) sont **passées** par défaut, cases cochées ; décochez pour les inclure. Une journée sans créneau est ignorée, sans faire échouer le reste.

Chaque journée est traitée comme si vous l'aviez changée seule, avec les mêmes règles et les mêmes refus ; l'opération n'est pas « tout ou rien » et un refus laisse les journées précédentes changées. « Figée » demande d'abord confirmation et nomme le nombre de journées, car elle pose un verrou par journée. Le compte rendu distingue les journées posées, déjà dans cet état, refusées (avec la raison) et passées. L'historique garde une seule ligne pour l'opération, avec la plage et l'état, jamais le commentaire. La plage reste dans les dates de l'événement, et l'opération est refusée pendant un calcul.

### Quand un nouveau calcul retire une relecture

Une relecture ne survit à un calcul que si sa journée n'a pas été recalculée. Une journée déjà entièrement travaillée, ou figée, garde la sienne. Un calcul parti du plan en place retire la relecture des journées où elle a déplacé un siège ou retiré une place relue ; « Recommencer de zéro » retire celle de toute journée recalculée, même retombée sur le même équipage.
