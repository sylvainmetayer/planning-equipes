---
ordre: 40
---

### Le choix de l'ancien moteur de calcul est retiré

- **Avant (5.x)** : `SOLVER_ENGINE=timefold` faisait chercher les plans par la recherche de Timefold, comme avant la 3.0.0, au lieu du moteur direct, par défaut depuis la 3.0.0. Le réglage suivait le problème jusqu'à une machine de calcul déportée.
- **Après (6.0)** : une résolution complète cherche toujours son plan avec le moteur direct, et Timefold re-score chaque plan avant qu'il soit cru : un écart entre les deux scores fait échouer le calcul, sans repli. La variable n'est plus lue et plus rien n'en voyage vers une machine de calcul. La vérification du besoin par un calcul suit le moteur direct ; les résolutions « jusqu'à la faisabilité » restent sur Timefold. Un plan enregistré reste lisible, re-scorable et réamorçable.
- **Ce que vous faites** : si vous posiez `SOLVER_ENGINE`, retirez-la : encore posée, elle n'a plus aucun effet, le démarrage la nomme dans un avertissement et continue, il ne refuse jamais de démarrer pour cela. Une instance qui la réglait sur `timefold` pour une édition de plus de 15 millions de couples siège × animateur n'a plus de recours : le calcul échoue, sans repli ([le moteur de recherche](calcul-du-planning.md#le-moteur-de-recherche)).
