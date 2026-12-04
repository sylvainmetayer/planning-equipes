# Horaires et ouvertures des stands par l'API

> **En bref**
>
> - Les horaires d'un stand se lisent et s'écrivent à trois niveaux : la fiche (ses plages), le rapport des ouvertures et la grille de saisie.
> - À lire pour écrire un client de ces routes : depuis la 5.0 la fiche ne rend que `plages`, et un corps qui porte `ouvertures` ou `indisponibilites` est refusé.
> - Piège : la grille remplace en totalité les plages d'un stand envoyé, et un jour sans case devient une fermeture explicite.

Les horaires d'un stand se lisent et s'écrivent à trois niveaux : la fiche (ses plages), le rapport des ouvertures (ce que le solveur recevrait) et la grille de saisie. Le calcul de la fenêtre effective est dans [horaires et fenêtres des stands](horaires-et-fenetres-des-stands.md) ; la grille de créneaux et les écritures concurrentes dans [écrire les référentiels](api-referentiels.md).

## Les plages

La fiche du stand rend ses plages datées sous `plages`, sans expansion : `id`, `mode` (`OUVERTURE` ou `FERMETURE`), jour, heures, `motif`, `effectif` (une ouverture) et `depliee` (dépliée du modèle, ou saisie à la main ; dite par le serveur). Un `heureFin` nul vaut « jusqu'à la fermeture ». Une écriture répond `400` si une plage est incohérente ou si un même jour porte une ouverture et une fermeture.

`ouvertures` et `indisponibilites` (les mêmes plages, séparées par mode), que la fiche rendait et acceptait encore pendant toute la 4.x, sont **retirées en 5.0** : la fiche ne rend que `plages`, et un corps qui porte l'une de ces listes est refusé (`400`, le message nomme la clé) plutôt qu'enregistré sans horaires. Un client n'envoie que `plages`, chaque plage avec son `mode`.

Trois routes écrivent une plage sans renvoyer toute la fiche, et répondent la fiche et ses avertissements comme `PUT /api/stands/{id}` : `POST /api/stands/{id}/plages` (pose une plage saisie à la main), `DELETE /api/stands/{id}/plages/{plageId}` (`404` si elle n'est pas sur ce stand) et `DELETE /api/stands/{id}/plages?date=AAAA-MM-JJ` (retire toutes les plages d'un jour : le stand y redevient ouvert toute la journée ; `400` sans date). Comme celles de la fiche, elles répondent `409` pendant un calcul et quand la phase fige les stands (`REFERENTIEL_FIGE`). Une plage retirée à la main ne revient pas : le modèle ne déplie que les jours nouveaux.

Les règles récurrentes de la 3.x n'existent plus ([décision 0104](repo:docs/decisions/0104-les-horaires-d-un-stand-sont-une-liste-de-plages-datees.md)) : la clé `horaires` de la fiche porte le **modèle** du stand, que la résolution ne lit jamais. Des règles qu'on y écrit sont **gardées comme modèle**, puis dépliées en plages sur chaque jour que l'édition gagne ; si elle a déjà des créneaux, elles sont **aussi converties aussitôt en plages** (un jour qui porte déjà une plage la garde, les plages que l'ancien modèle avait dépliées sont retirées d'abord). Une écriture sans `horaires` laisse le modèle tel quel ; `horaires: []` l'efface ; le renvoyer sans le changer ne déplie rien. Jamais de refus ni de règle perdue en silence. Ce pont disparaît avec l'éditeur de plages ; le compactage des horaires est retiré.

## Visualisation des ouvertures

`GET /api/ouvertures-stands` rend une grille stand par jour construite à partir des postes que le solveur recevrait : le rapport valide la donnée réelle, sans seconde interprétation de la saisie. `source` dit ce qui a décidé : `DEFAUT` (aucune plage, ouvert toute la journée), `REGLE` (seules des plages **dépliées du modèle** parlent de ce jour) ou `EXCEPTION` (une plage saisie à la main). L'origine (`depliee`) est dite par le serveur : une plage renvoyée telle que stockée garde sa marque, une plage modifiée ou écrite par un client est une saisie à la main. Aucune anomalie ne bloque un calcul ; trois sont des défauts : `STAND_JAMAIS_OUVERT`, `FENETRE_SANS_EFFET` (aucun créneau du jour recoupé) et `SEGMENT_TROP_COURT`, signature du contournement `23:59`.

Un jour porte son libellé férié (`jours[].ferie`) et ses colonnes (`jours[].creneaux`) : un créneau entier, ou ses tranches quand une fenêtre commence ou finit à l'intérieur (4 personnes de 14 h à 19 h puis 2 jusqu'à 20 h coupent le créneau 14-20 en 14-19 et 19-20, pour tous les stands). Rien n'est stocké. Chaque cellule porte une entrée par colonne (`creneaux[]` : `creneauId`, `tranche`, `effectif`, `partiel`, `segments`), `effectif` valant `null` si le stand y est fermé ; `partiel` ne subsiste que pour une borne qu'aucune colonne ne suit (`effectif` est alors le plus haut et `segments` dit ce que la case porte).

## Saisie en grille

`PUT /api/ouvertures-stands/grille` écrit l'horaire sous la forme du classeur de l'organisateur : un entier par colonne, vide pour fermé. Le corps ne porte que les stands modifiés, chacun avec toutes ses cases (un créneau et, pour une tranche, ses bornes) :

```json
{ "stands": [ { "standId": "BOURSE",
                "cellules": [ { "creneauId": 1, "effectif": 2 },
                              { "creneauId": 2, "heureDebut": "14:00", "heureFin": "19:00", "effectif": 4 },
                              { "creneauId": 2, "heureDebut": "19:00", "heureFin": "20:00", "effectif": 2 } ] } ] }
```

Un stand envoyé voit ses plages remplacées en totalité par ses cases : les créneaux consécutifs à même effectif deviennent une fenêtre datée (celle qui atteint la fin du jour reste ouverte), et un jour sans case est une fermeture explicite. `effectifMin` est la plus petite valeur saisie, `effectifMax` la plus grande. Les minutes qu'aucune case ne couvre gardent ce que le stand y avait ; deux cases qui se recouvrent, ou hors de leur créneau, un créneau ou un stand inconnu, un effectif nul (laissez vide pour fermer) : `400`.

La grille ne détruit jamais ce qu'elle ne sait pas afficher : une case partielle (`partiel`) renvoyée avec la même valeur garde ses segments ; retapée autrement, la valeur couvre tout le créneau. Aplatir les cases partielles est une demande explicite, `stands[].aplatir: true`. La réponse le dit stand par stand (`exceptions` compte les plages écrites ; `regles` vaut toujours 0 et `compacte` toujours faux, restes de la 3.x). Tous les stands sont validés d'abord puis écrits en une transaction, `409` pendant une résolution. Une grille porte une seule variante de chaque vacation ([ADR 0029](repo:docs/decisions/0029-retrait-des-familles-de-relais.md)).
