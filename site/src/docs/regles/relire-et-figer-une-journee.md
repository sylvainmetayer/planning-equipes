# Relire et figer une journée

> **En bref**
>
> - Sur la page *Planning*, chaque journée a un état que vous changez d'un bouton ; la veille de la publication, vous pouvez en changer plusieurs d'un coup.
> - Une journée figée ne sera plus touchée par un nouveau calcul.
> - À faire avant : un plan calculé ou importé, et pas de calcul en cours.

Vous relisez le planning journée par journée et vous dites où en est chacune : à relire, relue ou figée.

## Les trois états d'une journée

| État | Ce que cela veut dire | Ce qu'un nouveau calcul en fait |
| --- | --- | --- |
| À relire | Personne ne l'a relue | Il la recalcule librement |
| Relue | Quelqu'un l'a relue, rien n'est figé | Il peut la recalculer, et elle redevient alors à relire |
| Figée | Elle porte un verrouillage de journée entière | Il n'y touche plus |

Seul votre geste rend une journée « Figée » : la relire ne la verrouille jamais ([les verrous](ajustements-et-verrous.md)).

## Changer l'état d'une journée

1. Sur la page Planning, repérez le compteur de ce qu'il reste à regarder (sièges vides et pauses sans relais) : il mène aux problèmes du Diagnostic.
2. Cliquez sur le bouton d'état de la journée (« À relire », « Relue le… » ou « Figée »). Un contrôle à trois valeurs s'ouvre, avec les prérequis de ce jour : écarts aux règles obligatoires, sièges vides, pauses sans relais, sièges irremplaçables.
3. Choisissez « Relue », éventuellement quand même, avec un commentaire, puis « Enregistrer l'état ».
4. Pour figer, choisissez « Figée » et confirmez : elle pose un verrou de journée, visible dans *Règles du planning*, onglet *Verrouillages*. Le calcul ne touchera plus à cette journée, et le commentaire de relecture est gardé.

À savoir :

- un lecteur voit l'état sans bouton pour le changer ;
- pendant un calcul, l'état ne se change pas : le calcul réécrit ses sièges en se terminant, attendez sa fin ou arrêtez-le ;
- l'avancement se lit dans l'onglet *Calculer* (« 3 journées sur 12 ») et par une coche sur chaque journée relue du mini-mois ;
- retirer le verrouillage de journée la rend relue si elle l'avait été, à relire sinon ;
- une journée figée compte comme relue dans l'avancement, même verrouillée depuis l'écran des verrous sans avoir été relue ;
- la phase de l'édition ne change pas l'état des journées.

## Relire ou figer plusieurs journées d'un coup

La veille de la publication, plutôt que journée après journée :

1. Dans le sélecteur de journée de la page Planning, choisissez « Relire ou figer plusieurs journées », puis la première et la dernière journée de la plage.
2. Une fenêtre liste chaque journée, son état et ce qu'il reste à vérifier. Choisissez l'état (à relire, relue ou figée) et un commentaire facultatif.
3. Les journées qui ont un prérequis manifestement manqué (un siège vide, un écart obligatoire) sont **passées** par défaut, cases cochées ; décochez pour les inclure. Une journée sans créneau est ignorée, sans faire échouer le reste.
4. Cliquez sur « Appliquer aux journées ». « Figée » demande d'abord confirmation et nomme le nombre de journées, car elle pose un verrou par journée.

Comment l'opération se comporte :

- chaque journée est traitée comme si vous l'aviez changée seule, avec les mêmes règles et les mêmes refus ;
- l'opération n'est pas « tout ou rien » : un refus laisse les journées précédentes changées ;
- le compte rendu distingue les journées posées, déjà dans cet état, refusées (avec la raison) et passées ;
- l'historique garde une seule ligne pour l'opération, avec la plage et l'état, jamais le commentaire ;
- la plage reste dans les dates de l'événement, et l'opération est refusée pendant un calcul.

> **Quand un nouveau calcul retire une relecture.** Une relecture ne survit à un calcul que si sa journée n'a pas été recalculée. Une journée déjà entièrement travaillée, ou figée, garde la sienne. Un calcul parti du plan en place retire la relecture des journées où il a déplacé un siège ou retiré une place relue ; « Recommencer de zéro » retire celle de toute journée recalculée, même retombée sur le même équipage.
