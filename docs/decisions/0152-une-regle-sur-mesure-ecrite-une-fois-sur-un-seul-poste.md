# 0152 — Une règle sur mesure s'écrit une fois, sur un poste ou sur ceux d'une personne

- **Statut** : proposé (preuve de mécanique, rien n'est livré dans le build par défaut)
- **Date** : décembre 2026
- **Portée** : lots de règles fournis hors du catalogue, moteur direct, constraint streams, page Règles du planning
- **Prolonge** : [0087](0087-un-second-moteur-de-recherche-arbitre-par-timefold.md) (chaque règle du catalogue s'écrit deux fois), [0106](0106-obligatoire-est-un-niveau-reglable-par-edition.md) (niveau réglable par édition)

## Contexte

Une instance peut avoir besoin d'une règle que ni les règles du catalogue
(activer, doser, régler un seuil, choisir le niveau), ni les exceptions ad hoc,
ni une typologie servant de qualification ne savent exprimer. On ne sait pas
laquelle. Il faut que la mécanique d'accueil soit prête et éprouvée avant
qu'elle n'arrive, sans forker le cœur.

Écrire une règle coûte aujourd'hui deux écritures : le constraint stream, qui la
définit, et le terme du moteur direct (0087), que le test différentiel tient égal
au premier. C'est le prix du moteur direct par défaut ; il est raisonnable pour
une règle livrée avec le produit, pas pour une règle apportée par un tiers.

## Décision

1. **Une interface de lot** (`RuleBatch`), découverte par `java.util.ServiceLoader`
   : elle fonctionne dans l'application et dans le worker, qui n'a pas de
   conteneur CDI, et ne demande ni bean ni configuration. Le build par défaut
   n'en charge aucun.
2. **Deux formes de règle.** La plus simple, **sur un seul poste** (`SingleSeatRule`).
   La règle ne regarde qu'un poste et la personne qui le tient, et rend une
   pénalité entière positive ou nulle : une fonction pure de deux vues en
   lecture seule. Ces vues ne portent ni nom, ni prénom, ni date de naissance
   (identifiants, typologies, compétences, « mineur ce jour-là »). La seconde,
   **sur les postes d'une personne** (`PersonWeekRule`) : tous les postes qu'une
   même personne tient, en vues `SeatView` triées (date, début, fin, identifiant),
   et son seul identifiant ; une pénalité entière positive ou nulle. Elle n'est
   appelée que pour une personne tenant au moins un poste, et comptée seulement
   si l'un d'eux n'est pas passé (« compté, non reproché »). Les deux formes
   sont des variantes d'une interface commune `BatchRule` qui porte les
   métadonnées : on n'en ajoute pas une troisième sans que les deux moteurs la
   lisent (un test le vérifie).
3. **Écrite une seule fois, évaluée par les deux moteurs.** Côté Timefold, chaque
   règle de lot devient un constraint stream généré (les postes pourvus et non
   passés, la pénalité de la fonction). Côté moteur direct, la règle sur un poste est un terme de la
   table statique, calculé une fois par couple (poste, animateur) ; la règle sur
   les postes d'une personne est lue avec le coût de cette personne, recalculé en
   entier chaque fois qu'un coup la touche ; les règles de lot prennent les indices qui suivent les constantes de l'énumération fermée
   `Rule`. Les deux appellent la même fonction, et le test différentiel tient les
   scores égaux, règle par règle.
4. **Les métadonnées sont complètes ou le démarrage échoue** : nom en camelCase,
   niveau par défaut, catégorie, description et libellé court en français et en
   anglais, activée par défaut, niveau réglable ou non. Deux règles de même nom,
   entre deux lots ou entre un lot et le catalogue, arrêtent le démarrage avec un
   message qui nomme la règle et les lots.
5. **La règle entre dans le catalogue**, donc dans `GET /api/constraints` et sur la
   page Règles du planning : activation, niveau et importance par édition, comme
   une règle livrée.

## Pourquoi pas les autres options

- **(a) Écrite deux fois par l'auteur du lot.** Le moteur direct n'est pas une
  interface publique : ses structures aplaties changent avec ses optimisations, et
  une divergence est un échec du solveur, sans repli. Demander à un tiers de tenir
  deux écritures d'accord avec un test interne, c'est lui faire porter le coût du
  moteur.
- **(b) Timefold seul.** Cela oblige à rendre le moteur direct optionnel dès qu'un
  lot est présent, donc à perdre sa vitesse précisément chez l'instance qui a une
  règle de plus, ou à laisser le moteur direct ignorer la règle, ce qui est
  l'inverse de ce qu'il garantit : il fait rescorer son plan par Timefold et échoue
  sur un score différent.

## Conséquences et limites

- Deux formes seulement. Une règle sur une équipe à un moment (un poste, les
  autres du même créneau) demande un autre état incrémental dans le moteur direct
  et n'est pas décidée ici.
- Le moteur direct recalcule en entier le terme d'une personne que touche un
  coup : le coût d'une lecture croît avec les postes qu'elle tient, pas avec ce que
  le coup a changé. Raccourci assumé pour un essai, payé seulement quand une règle
  de cette forme est active ; à mesurer sur une grande édition avant tout usage.
- La fonction est évaluée pour chaque couple (poste, animateur) à la construction
  du problème, sur des vues construites à chaque appel : un coût à mesurer, qui
  n'existe que lorsqu'un lot est présent.
- Le texte anglais est exigé et conservé, mais l'API et la page ne servent encore
  que le français, comme pour les règles livrées.
- Pas d'option par règle, pas de versionnage du contrat, pas de chargement à
  chaud : un lot est une dépendance de la classpath, une instance à la fois.
- Le lot d'exemple (`exemples/lot-de-regles/`, règle « journée isolée », éteinte
  par défaut) est un projet Maven autonome, hors du module de l'application : son
  jar n'entre ni dans le build par défaut ni dans l'image publiée. Le
  `ServiceLoader` voit un jar qui est dans la classpath de l'application ; le
  lanceur rapide de Quarkus fixe la sienne au build, donc déposer un jar à côté ne
  suffit pas pour l'application (le worker, qui lit `/app/lib/main/*`, le verrait),
  et deux moteurs ne doivent pas charger des lots différents.
