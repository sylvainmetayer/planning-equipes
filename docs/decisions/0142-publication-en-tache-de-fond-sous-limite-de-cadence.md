# 0142 — Une publication part en tâche de fond quand l'instance limite la cadence des mails ; les autres envois restent synchrones

- **Statut** : accepté, implémenté
- **Date** : novembre 2026
- **Portée** : publication du planning, publication planifiée, envois de mails
- **Prolonge** : [0072](0072-une-seule-edition-active.md)

## Contexte

Beaucoup de relais de messagerie plafonnent les envois à l'heure. Une
publication de cent cinquante mails suivie des rappels peut franchir le
plafond : la fin de la liste échoue et se renvoie à la main. La publication est
synchrone de bout en bout et rend un rapport (envoyés, sans adresse, échecs) que
lisent l'écran, l'API et l'assistant ; six chemins envoient mail par mail
pendant la requête.

## Options envisagées

| Option | Ce qu'elle coûte |
| --- | --- |
| **A.** Une limite par minute ; la publication seule part en tâche de fond | Le rapport immédiat devient un « envoi lancé » quand une limite est posée ; le reste ne bouge |
| **B.** La limite sur les six chemins, tous en tâche de fond | Une file et une reprise pour chacun, quatre rapports à réécrire : un chantier sans commune mesure avec le besoin |
| **C.** Une limite qui bloque la requête | Une requête qui attend un quart d'heure ; ne sert que les rappels de nuit |

## Décision

**A.** `MAIL_MAX_PER_MINUTE`, sans limite par défaut.

- **Sans limite, rien ne change** : publication synchrone, rapport immédiat.
- **Avec une limite**, la publication capture le plan, puis écrit sa propre
  ligne de `publication_planifiee`, née « en cours » et marquée « de fond »
  (`fond`), et la fait partir sur un fil d'arrière-plan qui nomme son édition.
  Cette ligne ne passe pas par l'envoi en attente, que l'index unique réserve
  à un seul : un « Prévenir plus tard » en attente reste tel quel et part à son
  heure pour qui reste à prévenir ; l'écran ne lit jamais la ligne de fond comme
  un envoi planifié. Elle répond tout de suite, avec
  l'indicateur `envoiLance` dans le rapport existant (compteurs à zéro). Les
  mails sortent à intervalle régulier, un toutes les `60 / limite` secondes.
- **Reprise** : le registre personne par personne (`envoi_planning`) et le
  repère de chaque personne rendent la reprise exacte, c'est le même calcul que
  celui de la publication planifiée. Au démarrage, la ligne laissée « en cours »
  est rendue et reprise sans attendre les trente minutes du bail périmé, et le
  délai de grâce de douze heures ne s'applique pas à un envoi déjà commencé ; le
  bail est renouvelé à chaque mail pendant l'envoi, qu'un envoi lent ne soit pas
  pris pour mort. Un envoi qui s'arrête sur une exception est journalisé (la
  catégorie, jamais une adresse) et rendu : il reste « en attente ».
- **Une seule publication à la fois** : le verrou en mémoire passe au fil
  d'arrière-plan et ne tombe qu'avec lui. Un verrou en mémoire suffit : le
  service est une instance unique.
- **Les autres envois restent synchrones** : relance, message à l'équipe,
  envoi individuel, invitation à déclarer — la limite ne s'y applique pas dans
  cette version. Le code d'accès à l'espace, le mail de test et les mails de
  compte ne sont jamais ralentis ni mis en file : un code qui attend un quart
  d'heure est inutilisable.

## Conséquences

- Le rapport d'une publication a un champ de plus ; l'écran suit la progression
  de l'onglet Envoyer comme pour un envoi retrouvé en cours.
- La fenêtre « le mail est parti, le registre n'est pas encore écrit » existe
  depuis toujours et n'est pas fermée : un arrêt en plein milieu peut, au pire,
  faire écrire une fois de plus à la personne en cours.
- **Pendant un envoi de fond, toute autre publication est refusée**, y compris
  « Prévenir les N personnes » d'Aujourd'hui et d'Échanges : une seule à la
  fois. Cent cinquante personnes à 10 par minute, c'est un quart d'heure ; la
  documentation le dit pour que l'organisateur choisisse sa limite en
  connaissance de cause.
- Si l'édition cesse d'être active pendant l'envoi, il s'arrête avant la
  prochaine attente et sa ligne est close « édition inactive ».
- Après une reprise, la progression ne compte que les personnes restantes.
- Une limite négative refuse le démarrage.
- Étendre la limite à un autre chemin demandera sa propre reprise.
