# 0149 — Le réalisé contre le prévu est retiré

- **Statut** : accepté · version 6.0 · retire ce que décidaient [0070](0070-un-troisieme-job-planifie-fige-le-realise.md) puis [0092](0092-le-realise-se-calcule-a-la-demande.md)
- **Date** : décembre 2026
- **Portée** : analyse (`RealisedVsPlannedService` et sa suite), l'écran *Mesures d'édition*, les routes `/api/mesures-edition/realise*`, l'outil MCP `comparer_realise_planifie`, le bilan de l'archive de fin d'événement, les lignes `REALISE` de `mesure_edition` ; les indicateurs des calculs, la table et l'écran qui les portent ne changent pas
- **Voisine de** : [0113](0113-une-table-et-un-ecran-pour-les-mesures-d-edition.md) (la table `mesure_edition` et son écran), [0145](0145-purge-automatique-de-la-conservation.md) (ce qui survit à l'édition)

## Contexte

« Réalisé vs planifié » comparait le plan publié à ce qui avait été tenu, jour
par jour, et gardait cette mesure d'une édition à l'autre : une édition
suivante la relisait sur la page Versions, sur le Besoin et pour proposer un
taux de désistements. 0070 l'avait fait écrire par un job de nuit, 0092 à la
demande ; les deux décisions en faisaient un service de plus à maintenir
(l'analyse de chaque case, son cache, son détail nominatif, son export, son
outil, son bilan PDF) et une règle de plus sur les publications : l'une d'elles
ne pouvait plus être supprimée dès qu'elle servait de référence à une journée
écoulée.

Tout cela se passe **après la journée de l'événement**. Le périmètre fixé pour
le produit (`docs/perimetre.md`) s'arrête à ce que l'organisation fait avant et
pendant l'événement : le réalisé n'est pas ce que le produit sert à décider, et
sa comparaison tient à une définition du « tenu » (le plan tel que l'écran
Aujourd'hui l'a laissé, pas un pointage de présence) que le produit n'a pas
vocation à porter.

## Décision

Le réalisé contre le prévu est retiré, entièrement.

- Rien ne le calcule, ne le sert ni ne le garde : le service et son analyse, ses
  routes, son export CSV, l'outil MCP `comparer_realise_planifie`, la vue de
  l'écran *Mesures d'édition*, le bilan PDF de l'archive de fin d'événement et
  les trois repères qui le lisaient (la marge d'absence du Besoin, le bloc de
  la page Versions, le taux proposé aux désistements).
- Les lignes `REALISE` de `mesure_edition` sont supprimées par une migration
  (`V191`). Les colonnes qu'elles seules remplissaient restent : une contrainte
  de la table les relie à la colonne `nature`, et les retirer ne rendrait rien.
- Une publication n'est plus protégée de la suppression parce qu'elle sert de
  référence à une journée écoulée : seule la dernière publication, que
  l'espace lit, et celle dont quelqu'un attend encore les changements restent
  refusées.
- Restent : les indicateurs des calculs (`INDICATEURS`), l'écran qui les liste
  et les outils qui les servent ; les déclarations d'absence de l'écran
  Aujourd'hui, et la comparaison de la journée (`ChangementsJourneeService`),
  que la page Journée lit.

## Conséquences

- Les mesures du réalisé des éditions passées disparaissent à la montée, sans
  retour possible : seule une sauvegarde prise avant la rend. Le guide « Passer
  de la 5.x à la 6.0 » le dit, avec les routes et l'outil qui n'existent plus.
- Une instance qui voulait garder ces chiffres les lit d'abord dans la base,
  avant la montée : ce n'est plus un service du produit.
- Les ADR 0070 et 0092 restent écrits tels quels : la chaîne de leurs révisions
  est la valeur, et 0092 renvoie ici.
