---
ordre: 20
---

### Le budget de calcul, la file et l'instance publique

- **Après (4.0)** :
  - **Le budget est un réglage d'instance** : `SOLVER_SECONDS_LIMIT` (900 s par défaut) et `SOLVER_UNIMPROVED_SECONDS_LIMIT` (180 s ; `0` : jamais), les mêmes pour toutes les éditions, affichés sans être modifiables. `SOLVER_SECONDS_LIMIT_MAX` ne borne plus que ce qu'un lancement demande (`?seconds=`, MCP). `SOLVER_UNIMPROVED_SECONDS_LIMIT_MAX` est retirée : la poser n'a plus d'effet, et le démarrage l'écrit dans un avertissement. La migration `V145` retire les deux réglages de chaque édition et garde ceux qu'une édition avait réglés dans `solve_budget_avant_4_0`, que l'application ne lit plus et que la 5.0 supprimera. Un scénario YAML ne fixe plus sa durée : `parametresSolveur` est ignoré, et l'import le dit.
  - **La file est en mémoire** : un redémarrage **perd** les calculs en attente (et ceux qui tournaient, comme avant). Au démarrage, les tâches qu'une 3.x avait laissées en file ou en cours passent à *interrompues* dans l'historique, avec la raison sur la tâche et leur nombre au journal ; rien ne repart seul. Un calcul parti sur une machine de calcul distante reste suivi.
  - **Le quota ne vaut que sur une instance publique**, déclarée par `PUBLIC_INSTANCE=true`. Sans elle, `SOLVER_MAX_SOLVES_PER_HOUR` et `SOLVER_MAX_QUEUED_JOBS` sont ignorées (avertissement si vous les posez). Le refus de démarrer sans les cinq mentions légales exigées reste en place sur une instance publique ; ailleurs, il devient un **avertissement**.
- **Ce que vous faites** :
  - Si une édition avait réglé une durée ou un plateau, retrouvez-les dans `solve_budget_avant_4_0` et posez `SOLVER_SECONDS_LIMIT` et `SOLVER_UNIMPROVED_SECONDS_LIMIT` pour toute l'instance.
  - **Si votre instance est ouverte à des inconnus (une démonstration publique), posez `PUBLIC_INSTANCE=true`** : sans elle, elle ne refuse plus de démarrer sans mentions légales et n'applique plus son quota. Une instance qui ne la pose pas mais dont le quota est posé, ou dont les mentions exigées sont incomplètes, le dit au démarrage en nommant la variable ; `PUBLIC_INSTANCE=false` confirme qu'elle n'est pas publique et fait taire l'avertissement.
  - Avant un redémarrage, vérifiez qu'aucun calcul n'attend dans la file.
  - Les scripts qui écrivaient `dureeResolutionSecondes` ou `plateauSecondes` par `/api/parametres-solveur` voient ces champs ignorés ; ceux qui lisaient `cappedFromSecondsLimit` ou `cappedFromPlateauSeconds` sur un calcul, ou `maxPlateauSeconds` dans les bornes du budget (`instance`), ne les trouvent plus.
