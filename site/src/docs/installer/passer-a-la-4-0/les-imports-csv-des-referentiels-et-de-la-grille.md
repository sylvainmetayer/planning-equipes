---
ordre: 246
---

### Les imports CSV des référentiels et de la grille des stands sont retirés

- **Après (4.0)** : **le YAML est le classeur complet d'une édition, et le CSV ne sert plus qu'aux animateurs** ([décision 0128](repo:docs/decisions/0128-le-yaml-est-le-classeur-complet-le-csv-ne-sert-qu-aux-animateurs.md)). L'onglet Importer n'a plus que quatre cartes (Scénario, Animateurs, Exemples, Vérifier un fichier) ; un signet sur une carte retirée (`/fichiers?cible=stands`) tombe sur la carte Scénario. Les dix-huit routes retirées répondent **`410 Gone`**, quel que soit le corps, avec un message qui renvoie vers `POST /api/reference-data/import-scenario-fichier` : `…/typologies`, `…/emplacements`, `…/stands`, `…/creneaux` et `…/journees-types`, chacune en `/import-csv`, `/import-csv/analyse` et `/import-csv/exemple`, et `/api/stands/import-grille` avec ses sœurs `/analyse` et `/exemple`. Elles disparaissent en 5.0. **Les exports CSV ne changent pas** (l'archive de *Fichiers › Exporter* garde ses six fichiers), ni la grille de saisie des compétences. Aucun outil MCP ne portait ces imports. Les actions d'import retirées n'ont plus de libellé dans l'historique : les lignes déjà écrites s'affichent sous leur code.
- **Ce que vous faites** :
  - **Un script qui appelait l'une de ces routes** passe au YAML. Pour les cinq référentiels, écrivez les sections `typologies`, `emplacements`, `stands`, `creneaux` et `gabarits` ([format du scénario](../comprendre/scenario-yaml.md), [schéma](repo:docs/schema/scenario-schema.json) ; la carte « Vérifier un fichier » contrôle sans rien écrire). Un import YAML **remplace** l'édition au lieu de la compléter : partez d'un export (*Fichiers › Exporter*, « Exporter les données actuelles en scénario »), modifiez-le, réimportez-le ; une copie de l'édition est gardée avant l'écriture. Les CSV exportés par la 3.x se relisent dans un tableur pour en copier les lignes dans le YAML, jamais dans l'application.
  - **Refaire une grille de stands en YAML.** Chaque case non vide de la matrice (stands en lignes, créneaux en colonnes, un effectif par case) s'écrit en une plage d'ouverture dans la liste `plages` du stand : la `date` et les heures de la colonne, et l'`effectif` de la case.

    ```yaml
    stands:
      - id: LUDOTHEQUE
        nom: Ludothèque
        typologiesProposees: [JEUX_DE_SOCIETE]
        effectifMin: 1
        effectifMax: 3
        plages:
          - { date: 2027-07-03, mode: OUVERTURE, heureDebut: '10:00', heureFin: '12:30', effectif: 2 }
          - { date: 2027-07-03, mode: OUVERTURE, heureDebut: '14:00', heureFin: '18:00', effectif: 3 }
    ```

    Une colonne qui s'étend sur plusieurs créneaux s'écrit une plage par créneau, ou une seule plage de la largeur de la colonne. Un tableur produit ces lignes par une colonne de formules collée sous `plages:`. Pour un stand ouvert tous les jours aux mêmes heures, écrivez plutôt son **modèle** sous `horaires` (`mode: OUVERTURE`, `jours: TOUS`, `fenetres`) : l'application le déplie en plages sur les jours des créneaux.
  - **Sans écrire de YAML**, la grille se refait à l'écran : *Préparer › Calendrier*, onglet des horaires, vue « Saisie » (stand × créneau, un effectif par case), ou la fiche de chaque stand. Les cinq référentiels de même : créez les lignes à l'écran.
