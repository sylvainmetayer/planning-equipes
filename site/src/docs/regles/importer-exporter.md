# Importer et exporter des fichiers

> **En bref**
>
> - Vous remplissez une édition depuis vos tableurs, vous exportez ce que vous voulez corriger ou partager, et vous archivez l'édition terminée.
> - Sur quel écran : *Fichiers*, onglets *Importer*, *Exporter* et *Archive*.
> - À avoir fait avant : avoir sous la main votre tableur d'animateurs ou votre fichier de scénario.

Vous remplissez une édition depuis vos tableurs, vous exportez ce que vous voulez corriger ou partager, et vous archivez l'édition à la fin de l'événement. Tout se passe dans *Fichiers* (entrée du menu), à trois onglets : *Importer*, *Exporter*, *Archive* ; l'écran des animateurs a aussi son bouton « Importer », qui ouvre le même CSV. Le cycle complet tient en trois gestes : exporter, corriger, réimporter.

## Importer

L'onglet *Importer* propose quatre cartes :

1. le **scénario YAML**, le classeur complet d'une édition (typologies, lieux, stands et leurs horaires, créneaux, gabarits, animateurs, ajustements, paramètres), **le seul qui remplace l'édition** au lieu de la compléter ;
2. les **animateurs**, depuis un tableur CSV ;
3. les **exemples** livrés avec l'application, rangés « pour découvrir » et « pour tester un cas » ;
4. la **vérification d'un fichier** scénario, qui n'écrit rien.

![L'écran d'import de fichiers](/images/fr/docs/fichiers.webp "L'écran Fichiers, onglet Importer")

Les imports CSV des typologies, des lieux, des stands, des créneaux et des journées types, et celui de la grille des stands, n'existent plus depuis la 4.0 : le fichier YAML les remplace. Pour reprendre votre grille de stands, exportez l'édition en YAML, réécrivez les horaires des stands dans ce fichier, puis réimportez-le : [Passer de la 3.x à la 4.0](../installer/passer-a-la-4-0.md#les-imports-csv-des-référentiels-et-de-la-grille-des-stands-sont-retirés) donne l'écriture exacte. Avant de remplacer une édition par un scénario, l'application en garde une copie ([Enchaîner les éditions](enchainer-les-editions.md#repartir-de-zéro)).

Les règles communes : aucun identifiant n'est saisi ni lu dans un CSV, l'application attribue les siens (A1, A2… pour les animateurs, S1… pour les stands) dans chaque édition, et un animateur se désigne par son adresse e-mail, sinon par ses nom et prénom ; une colonne absente n'efface rien et une ligne déjà connue est mise à jour.

### Importer vos animateurs depuis un tableur

Le tableur de bénévoles arrive tel quel, cellules copiées depuis un tableur comprises.

1. Désignez quelle colonne est quel champ.
2. Lisez ligne par ligne ce que l'import ferait : acceptée, ou rejetée avec la raison et le numéro de ligne. Rien n'est écrit tant que vous n'avez pas validé.
3. Validez ; un lien ouvre ensuite la liste des animateurs sur les lignes importées.

Par défaut l'import ajoute et met à jour sans supprimer personne, et complète les jours d'indisponibilité déjà déclarés au lieu de les effacer. Un CSV d'exemple se télécharge depuis l'écran.

## Exporter

L'onglet *Exporter* offre deux formes : l'archive ZIP, un CSV par référentiel (typologies, lieux, stands, créneaux, gabarits, animateurs), chacun à cocher, dont seul celui des animateurs se réimporte ; et le fichier scénario, l'édition entière dans un seul fichier, qui permet de recopier une édition sur l'autre, de rejouer le calendrier d'une année sur l'autre, ou de corriger en masse puis de réimporter. Chaque liste de référentiel offre aussi « Exporter les lignes affichées », qui télécharge en CSV ce que le tableau montre, filtres compris.

## Archiver une édition terminée

L'onglet *Archive* garde la trace d'une édition terminée en un clic ; l'état de l'édition le propose une fois le dernier jour passé. Un seul ZIP réunit, au choix, le planning global, l'équité, les heures travaillées, les référentiels, le scénario qui se réimporte, la relecture de publication et les plannings individuels, avec un manifeste lisible sans l'application (de quel plan viennent les fichiers, quand il a été calculé et publié, combien de journées ont été relues). Les fichiers sont ceux que chaque écran aurait téléchargés, sans aucun jeton d'accès, et le téléchargement est inscrit à l'historique.

Les colonnes exactes du CSV des animateurs sont dans [les imports CSV](../comprendre/imports-csv.md), le schéma du scénario dans [le fichier de scénario](../comprendre/scenario-yaml.md) et la façon de revenir sur un import dans [restaurer une édition](../comprendre/restaurer-une-edition.md).
