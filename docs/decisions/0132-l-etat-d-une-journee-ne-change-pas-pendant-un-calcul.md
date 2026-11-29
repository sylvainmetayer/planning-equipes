# 0132 — L'état d'une journée ne change pas pendant un calcul

- **Statut** : accepté, implémenté
- **Date** : novembre 2026
- **Portée** : `service/validation/ValidationJourneeService` (`setState`, `accept`), `PUT /api/etats-journee/{jour}`, `POST /api/validations`, outil MCP `modifier_etat_journee`
- **Révise** : [0121](0121-l-etat-de-la-journee-se-lit-sur-la-relecture-et-le-verrou.md) § D7, point « Calcul en cours »

## Contexte

La décision 0121 acceptait de relire ou de figer une journée pendant une
résolution, et nommait une limite : une journée figée pendant le calcul n'est
pas vue par lui, qui y déplace encore des places à son arrivée. La journée
s'affichait alors « figée » sur des sièges que personne n'avait relus.

Une relecture posée pendant le calcul souffrait du même défaut quand
l'édition n'en portait aucune au lancement : le calcul ne prend l'image du
plan avant lui que s'il existe une relecture à comparer, et celle posée en
cours de route n'était donc jamais retirée, alors que ses sièges changeaient.

## Décision

Relire, figer ou remettre à relire une journée est **refusé** tant qu'un
calcul tient l'édition, en `409` avec le calcul en cause, comme les autres
écritures que l'atterrissage défait. La garde est l'annotation
`@RefusedWhileSolving` sur le service : la route et l'outil MCP la
rencontrent toutes les deux. L'outil MCP passe de « accepté, averti » à
« refusé ».

Retirer une relecture seule (`DELETE /api/validations/{id}`) reste ouvert :
une journée « à relire » ne dit rien de faux du plan qui arrive.

## Options écartées

- **Garder l'état ouvert et nettoyer à l'atterrissage** : retirer la relecture
  posée pendant le calcul si la journée a été recalculée. Le gel posé pendant
  le calcul ne protégerait toujours pas les sièges de ce calcul-là, et l'écran
  aurait montré un gel qui ne tient pas encore.
- **Faire lire au calcul les verrous posés en cours de route** : le problème
  est construit au lancement ; l'y réinjecter demanderait d'arrêter et de
  relancer la recherche.

## Conséquences

- Pendant un calcul, l'écran Journée reçoit le refus et son message ; l'état
  se change après la fin du calcul, ou après l'avoir arrêté.
- Limite restante : un verrou de journée posé depuis l'écran des verrouillages
  reste accepté pendant un calcul, avec l'avertissement habituel. Si la
  journée portait déjà une relecture, celle-ci est gardée à l'atterrissage
  comme celle d'une journée figée, même si le calcul l'a recalculée. La fermer
  demanderait de retenir les journées figées au lancement du calcul.
