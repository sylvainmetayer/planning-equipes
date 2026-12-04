# Avertissements de saisie

> **En bref**
>
> - Une incohérence qui ne justifie pas un refus est écrite, et un avertissement voyage dans la réponse de succès : on ne refuse que ce qui est certainement insatisfiable.
> - À lire pour savoir quelles routes renvoient des avertissements, ce que signifie chaque `type` et où mène chaque `targets`.
> - Invariant : un avertissement ne désigne un animateur que par son identifiant, et ne signale que ce que l'écriture a changé.

Certaines incohérences ne justifient pas un refus : la ligne est écrite et un avertissement voyage dans la réponse de succès. Vous saurez quelles routes les renvoient, ce que signifie chaque `type` et pourquoi aucun ne nomme une personne. Le principe : ne refuser que ce qui est certainement insatisfiable ([ADR 0020](repo:docs/decisions/0020-avertir-dans-la-reponse-d-ecriture.md)). Les écritures qui échouent sont dans [écrire les référentiels](api-referentiels.md).

## Où ils apparaissent

La réponse enveloppe l'entité, `avertissements` étant toujours présent et vide quand tout va bien :

```json
POST /api/animateurs  →  200
{
  "animateur": { "id": "A12", "prenom": "…", … },
  "avertissements": [
    { "type": "MINEUR_PENDANT_EVENEMENT",
      "message": "L'animateur A12 est mineur du 2026-07-08 au 2026-07-08 et devient majeur le 2026-07-09 …",
      "targets": [ { "screen": "STANDS_RESERVE_MAJEURS", "ids": [] },
                   { "screen": "VERROUILLAGES_ANIMATEURS", "ids": ["A12"] },
                   { "screen": "ANIMATEURS", "ids": ["A12"] } ] }
  ]
}
```

Cinq ressources répondent ainsi : animateurs, créneaux et stands (`POST` et `PUT`), contraintes ad hoc et verrouillages (`POST`), sous la forme `{ <entité>, avertissements }`. Les autres référentiels répondent l'entité nue : une clé absente veut dire rien à signaler. L'import de scénario n'en émet pas (son rapport d'impact dit ce qu'il change), et les outils MCP répondent l'entité seule, hors `RESOLUTION_EN_COURS` ([écrire pendant un calcul](api-referentiels.md#écrire-pendant-un-calcul)). L'édition en lot émet un `PUT` par ligne et regroupe les avertissements en un seul message.

## Les types

| `type` | Ce qui le déclenche |
| --- | --- |
| `INDISPONIBILITE_HORS_EVENEMENT` | Un jour d'indisponibilité hors de `[premier créneau, dernier créneau]` : il ne protège personne. |
| `INDISPONIBILITE_JOUR_SANS_CRENEAU` | Un jour d'indisponibilité dans l'intervalle mais sans créneau (un lundi de relâche) : l'espace animateur ne l'affichera pas et la première déclaration appliquée l'effacera. L'import CSV refuse la ligne, la saisie manuelle avertit. |
| `MINEUR_PENDANT_EVENEMENT` | L'animateur est mineur au moins un jour de l'événement ; le message dit à partir de quand il est majeur. Émis seulement quand l'écriture pose ou change la date de naissance : le redire à chaque modification apprend à ignorer le message. |
| `AGE_TRES_BAS` | L'animateur aurait moins de 8 ans au premier jour de l'événement : presque toujours une coquille sur l'année. Émis seulement quand l'écriture pose ou change la date de naissance ; le message ne dit que l'identifiant. Une date future ou de plus de 120 ans est, elle, refusée (400) par l'écran, l'API, l'outil MCP et le fichier de scénario. |
| `MINEUR_SANS_REPRESENTANT` | Les contacts d'un mineur n'ont pas de représentant légal. Jamais refusé (facultatif), mais le rapport de conformité liste ces personnes. Émis par l'écriture des contacts. |
| `CRENEAU_HORS_OUVERTURE_STANDS` | Aucun stand n'est ouvert une minute du créneau : il n'ouvrira aucun poste. |
| `CRENEAU_DEBORDE_OUVERTURE_STANDS` | Le créneau commence avant que tous les stands n'ouvrent, ou finit après qu'ils ont tous fermé, d'au moins un quart d'heure. |
| `STAND_FENETRE_SANS_EFFET` | Une fenêtre du stand (règle étendue ou exception datée) ne recoupe aucun créneau de son jour. Le message cite jusqu'à cinq jours. |
| `STAND_EXCEPTION_HORS_EVENEMENT` | Une exception datée nomme un jour hors de `[premier créneau, dernier créneau]` (le lendemain d'un créneau qui franchit minuit n'en est pas). |
| `STAND_JAMAIS_OUVERT` | Après l'écriture, le stand n'est ouvert sur aucun créneau. |
| `STAND_SANS_EMPLACEMENT` | Le stand n'a pas d'emplacement alors que ses voisins en partagent un : même racine de nom (« Buvette 3 », « Buvette B »), à défaut mêmes typologies ; il faut au moins deux voisins placés et un emplacement tenu par plus de la moitié. Émis seulement quand l'écriture change l'emplacement, le nom ou les typologies, jamais sur une édition sans emplacement. Une suggestion, jamais une écriture (`GET /api/stands/suggestions-emplacement` donne la même lecture pour toute l'édition). |
| `ARRIVEE_GROUPEE_JOURS_DIVERGENTS` | Les membres d'une arrivée groupée n'ont pas les mêmes jours d'indisponibilité : ces jours-là, le groupe ne peut pas arriver ensemble ([exceptions ad hoc](exceptions-ad-hoc.md)). |
| `VERROUILLAGE_SUR_VIOLATION_DURE` | Le verrou fige des situations qui cassent déjà une règle dure dans la dernière analyse. Écrit quand même : un verrou fige sans exempter ([ADR 0003](repo:docs/decisions/0003-verrouillage-par-pin-natif.md)). Rien n'est dit sur une édition qu'aucune résolution n'a analysée. |

## Où mène un avertissement

`type` est le code stable. `targets` dit où regarder, en écrans typés et en identifiants de lignes, jamais en phrase à analyser : l'IHM en fait un lien « Aller à… » qui ouvre l'écran filtré sur la ligne, et n'écrit rien à la place de l'utilisateur. Chaque type a au moins une cible (`ANIMATEURS`, `STAND`, `CRENEAUX`, `STANDS_RESERVE_MAJEURS`, `VERROUILLAGES`, `VERROUILLAGES_ANIMATEURS`) ; `MINEUR_PENDANT_EVENEMENT` mène aux stands réservés aux majeurs, aux verrouillages qui nomment la personne et à sa fiche. Les cibles ne portent que des identifiants, et les outils MCP ne reçoivent que le code ([codes d'avertissement](mcp-outils.md)).

## Seul ce que l'écriture change est signalé

Sur une modification, chaque règle se lit contre la fiche d'avant : un jour d'indisponibilité déjà enregistré et une date de naissance non touchée ne produisent rien. L'édition en lot envoie un `PUT` par ligne portant la fiche entière fusionnée ; sans cette comparaison, ajouter une compétence à trente bénévoles citerait chaque mineur de la sélection. À la création, tout est examiné. Les trois avertissements de stand sur l'horaire (`STAND_FENETRE_SANS_EFFET`, `STAND_EXCEPTION_HORS_EVENEMENT`, `STAND_JAMAIS_OUVERT`) ne sont émis que si l'écriture touche à l'horaire ; la grille de saisie `PUT /api/ouvertures-stands/grille` n'en émet aucun, ses fenêtres suivant les créneaux par construction.

## Les bornes de l'événement se dérivent

Une `Edition` ne porte ni dates ni drapeau « en cours » : l'événement court du premier au dernier créneau. Une édition sans créneau n'a aucune borne et n'émet aucun avertissement : en inventer une produirait un faux positif sur l'écran par lequel une nouvelle édition commence.

## Ce que les messages ne disent pas

Un avertissement nomme un animateur par son identifiant seul, jamais par nom, prénom ni date de naissance : le navigateur recopie chaque message dans un journal `localStorage` qui survit à la déconnexion (voir [la protection des données](../installer/rgpd.md)). Sur un seul type, l'IHM va plus loin : la phrase `MINEUR_PENDANT_EVENEMENT` est affichée mais pas journalisée, car en nommant le jour des 18 ans elle permettrait de recalculer la date de naissance.
