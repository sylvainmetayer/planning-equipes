---
ordre: 232
---

### La page Planning n'offre plus que quatre vues

- **Après (4.0)** : quatre vues, une seule clé, `?vue=jour|stand|personne|carte`. « Jour » garde ses deux modes (`mode=rail|tableau`). « Stand » et « Personne » sont les deux grilles de l'événement ; leur rendu propre (`treemap` pour la répartition des heures, `frise` pour les personnes ; la `synthese` devient l'onglet *Charge* du Diagnostic) passe dans `?rendu=`. **Cinq lectures quittent la page** : « Comparer deux jours » est retirée ; la synthèse par personne (heures, équité, paie) est le rapport *Charge* du Diagnostic ; « Par typologie » est la section *Typologie* de l'onglet *Besoin en animateurs* du Diagnostic ; les pauses et les repas sont l'onglet *Repas et pauses* du Diagnostic ; ce qui a bougé depuis la dernière publication se lit dans *Diffuser*, onglet *Envoyer*, et ce que le dernier calcul a réécrit dans le résultat de l'onglet *Calculer*.
- **Ce que vous faites** : rien pour vos liens. Jusqu'en 5.0, `?axe=stand|personne` et le `vue` de la grille (`treemap`, `frise`) sont lus comme avant et réécrits dans la forme 4.0, `synthese` mène à *Charge* ; `?axe=typologie` mène à la section *Typologie* du *Besoin* du Diagnostic, `?vue=pauses` à *Repas et pauses*, `?vue=changements` à *Diffuser* (le jour de `date` gardé), et `/pauses`, `/intendance` et `/typologies-planning` au même endroit. `?comparer=` et ses clés (`ecarts`) sont ignorées. Un signet ou une page d'aide interne qui nommait l'une de ces vues est à reprendre vers son nouvel écran avant la 5.0, qui retirera les anciennes clés.
