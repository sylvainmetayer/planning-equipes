# 0140 — La session ne se prolonge que par les gestes de la personne

- **Statut** : accepté, implémenté
- **Date** : décembre 2026
- **Portée** : session par formulaire (compte `admin` et comptes locaux)
- **Prolonge** : [0094](0094-comptes-locaux-par-mot-de-passe.md), [0097](0097-mcp-par-oauth-et-rotation-de-la-cle.md)

## Contexte

Le cookie de session est renouvelé par toute requête authentifiée qui arrive
plus de cinq minutes après son émission. Un onglet d'administration laissé
ouvert interroge le serveur toutes les quelques secondes (calcul en cours,
flux, état du menu) : il renouvelait donc son cookie sans fin, et le délai de
huit heures ne jouait que navigateur fermé. Sur un poste partagé de régie,
c'est une session qui ne se ferme jamais, et l'avertissement de fin de session
n'apparaissait presque jamais.

## Décision

**Une lecture automatique ne renouvelle pas la session ; un geste, si.**

- Le serveur retire le cookie renouvelé de la réponse de toute lecture
  (`GET`/`HEAD` sous `/api/`) qui ne porte pas l'en-tête `X-User-Gesture`
  (`SessionExpirationRoute`, déjà en place pour la lecture du temps restant).
  Le navigateur garde la valeur qu'il avait, donc son échéance. Une écriture
  est un geste par nature et renouvelle ; l'ouverture de session est un
  `POST`, jamais touchée.
- Le navigateur n'envoie cet en-tête que sur un signal de vie
  (`GET /api/auth/me`) émis juste après un geste réel (clic, touche, toucher,
  défilement, événement de confiance du navigateur — un script ne peut pas en
  fabriquer), au plus toutes les deux minutes. Aucun appel automatique ne
  passe par là, y compris ceux qu'on ajoutera : l'oubli ferme la session
  plus tôt, il ne la prolonge pas.
- Le délai (`SESSION_IDLE_TIMEOUT`, huit heures par défaut) est celui du
  cookie ; l'avertissement deux minutes avant la fin lit toujours le temps
  restant sur le serveur et reste juste, puisque l'échéance retenue est
  celle de la dernière valeur réellement renouvelée.

## Alternatives écartées

- **Marquer les lectures automatiques** (en-tête sur le polling) : le défaut
  serait de prolonger, et chaque nouvelle interrogation oubliée rouvrirait le
  trou.
- **Une horloge d'inactivité côté serveur** : un second état à tenir en
  mémoire, perdu au redémarrage, pour dire ce que l'échéance du cookie dit déjà.

## Conséquences

Un écran de régie affiché toute la journée est déconnecté : le guide renvoie
vers l'affichage mural, qui a son propre jeton. La précision est celle du
renouvellement du cookie (cinq minutes). Les sessions OIDC sont celles du
fournisseur et ne changent pas.
