# Lot de règles candidates

Un lot de démonstration (décision 0152) : deux règles qui attendent un demandeur,
écrites hors du catalogue. Les deux sont **éteintes par défaut**, souples, rangées
dans « Qualité d'organisation ».

| Règle | Ce qu'elle compte |
| --- | --- |
| `garderLeMemeStandDansLaJournee` — Même stand dans la journée | un point par passage d'un stand à un autre entre deux postes du même jour (A → B → A : deux points) |
| `varierDeStandDUnJourALAutre` — Varier de stand d'un jour à l'autre | un point par stand tenu sur un jour de l'événement et sur le jour de l'événement précédent ; un jour sans créneau ne compte pas, un jour de repos coupe la suite |

Ni l'une ni l'autre ne force ni n'interdit personne sur un poste.

## Construire le jar

Depuis la racine du dépôt :

```sh
./mvnw install -DskipTests
./mvnw -f examples/rule-batch-candidates/pom.xml package
```

Le jar est `examples/rule-batch-candidates/target/planning-equipes-rule-batch-candidates-1.0.0.jar`.

## Le charger

Déposez le jar dans le dossier que nomme `RULE_BATCHES_DIR`, **côté application
et côté machine de calcul** si vous en avez une : les deux doivent charger les
mêmes jars, sinon la machine de calcul refuse le calcul. Redémarrez.

## Allumer une règle

Écran *Règles du planning* : les deux règles y apparaissent sous « Qualité
d'organisation », éteintes ; allumez celle que vous voulez pour l'édition, puis
lancez un calcul. Par l'API : `PUT /api/constraints/{nom}` avec `{"actif": true}`.
