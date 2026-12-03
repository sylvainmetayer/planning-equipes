# 0147 — Le choix de l'ancien moteur de calcul est retiré

- **Statut** : accepté · version 6.0 · révise le point « l'ancien moteur reste choisissable » de [0088](0088-le-moteur-direct-devient-le-moteur-par-defaut.md)
- **Date** : décembre 2026
- **Portée** : `planning.solver.engine` (`SOLVER_ENGINE`), `SolveRunner.solvePrepared`, les réglages envoyés à une machine de calcul ; ni les règles, ni l'arbitrage, ni la vérification du besoin ne changent
- **Voisine de** : [0087](0087-un-second-moteur-de-recherche-arbitre-par-timefold.md) (le moteur direct et son arbitre), [0067](0067-la-faisabilite-avant-la-stabilite-apres-publication.md) (la résolution en deux étapes, propre à la recherche de Timefold)

## Contexte

Depuis la 3.0.0 le moteur direct est le défaut et `SOLVER_ENGINE=timefold`
rendait la recherche d'origine. Ce retour devait laisser le temps de connaître
le moteur direct en exploitation. Il l'a été : il tourne depuis des versions
majeures, chaque plan qu'il rend est re-scoré par Timefold, et la suite
compare les deux scores règle par règle.

Garder le choix a un coût continu. Deux recherches complètes sont à maintenir,
à tester et à expliquer ; le réglage doit voyager jusqu'à la machine de calcul ;
et chaque règle réglée pour l'une doit encore tenir sur l'autre. Le périmètre
du produit décide de ne plus le payer : un seul moteur à maintenir comme
recherche, Timefold gardé comme arbitre.

## Décision

Une résolution complète cherche toujours son plan avec le moteur direct.

- La variable `SOLVER_ENGINE` n'est plus lue. Encore posée, elle est nommée au
  démarrage par `RetiredVariables` dans un avertissement, jamais une valeur, et
  ne fait jamais refuser le démarrage.
- Le réglage ne voyage plus vers une machine de calcul : les réglages d'une
  recherche sont la durée, le plateau et son gain.
- La résolution en deux étapes d'un plan publié (0067) n'existait que dans la
  recherche de Timefold et disparaît avec elle ; le moteur direct n'a qu'un temps.

Ce qui **reste sur Timefold** : l'arbitre (chaque plan est re-scoré, un écart
fait échouer le calcul, sans repli), les contraintes en flux qui définissent
les règles, le diagnostic par le score director, les résolutions « jusqu'à la
faisabilité » et, par elles, les filtres et fabriques de mouvements de
`solverConfig.xml`. La vérification du besoin par un calcul suit le moteur
direct, comme par défaut depuis 0088.

## Conséquences

- Un plan enregistré reste lisible, re-scorable et réamorçable : rien n'est
  migré.
- Une instance qui réglait `timefold` parce que son problème dépassait ce que
  le moteur direct sait scorer (plus de 15 millions de couples siège ×
  animateur) n'a plus de recours : le calcul échoue, sans repli.
- Le guide « Passer de la 5.x à la 6.0 » le dit en une section.
