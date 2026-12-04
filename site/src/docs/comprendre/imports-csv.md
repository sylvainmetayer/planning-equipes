# Les imports CSV

> **En bref**
>
> - Ce que fait l'unique import CSV restant, celui des animateurs : comment une ligne reconnaît une fiche, quels contrôles tournent avant l'écriture et pourquoi la 4.0 a retiré les cinq autres.
> - À lire avant de toucher à l'import ou de diagnostiquer une ligne rejetée : la reconnaissance se fait par l'adresse puis par prénom et nom, jamais par la date de naissance, d'où les doublons signalés sans être refusés.
> - Invariant : l'import ajoute et met à jour sans rien supprimer par défaut, le remplacement complet est refusé tant qu'une ligne est rejetée, et l'écriture est une seule transaction.

Vous savez ce que chaque import CSV écrit, comment une ligne reconnaît une fiche existante, quels contrôles tournent avant l'écriture et pourquoi certains choix (colonnes absentes, dates sur deux chiffres, remplacement complet refusé) protègent les données d'une édition.

Le scénario YAML décrit un événement entier et remplace le référentiel de l'édition ([Le fichier de scénario YAML](scenario-yaml.md)). Le seul import CSV qui reste fait l'inverse : il ne touche que les animateurs, ligne par ligne, et n'efface rien par défaut. C'est ce qu'on utilise quand un organisateur arrive avec son tableur de bénévoles. Tout est lu et écrit dans l'édition désignée par `X-Edition-Id`.

L'onglet Importer de l'écran Fichiers (`/fichiers`) réunit le scénario YAML, le CSV des animateurs, les exemples et le validateur, une carte chacun, la carte ouverte étant portée par `?cible=`. Le bouton « Importer » de l'écran Animateurs ouvre la carte du CSV dans un dialogue.

## Ce que la 4.0 a retiré

Six imports ont disparu : le CSV des typologies, celui des emplacements, des stands, des créneaux, des journées types, et la matrice de la grille des stands ([décision 0128](repo:docs/decisions/0128-le-yaml-est-le-classeur-complet-le-csv-ne-sert-qu-aux-animateurs.md)). Le CSV des animateurs reste, parce qu'un tableur de bénévoles est le seul fichier que les organisateurs tiennent déjà et qui porte des personnes.

Leurs dix-huit routes (import, analyse et fichier d'exemple des cinq référentiels, et la matrice des stands avec ses deux sœurs) répondaient `410 Gone` pendant toute la 4.x, avec un message qui renvoyait vers l'import YAML ; depuis la 5.0 elles n'existent plus.

## L'import CSV des animateurs

Un import partiel : il ne touche que les animateurs, une ligne à la fois, et ne supprime rien tant qu'on ne le lui demande pas. Carte Animateurs de Fichiers (`/fichiers?cible=animateurs`), bouton « Importer » de la page Animateurs, routes `POST /api/animateurs/import-csv/analyse` (aperçu en lecture pure) et `POST /api/animateurs/import-csv` (écriture).

Un collage depuis un tableur est accepté sur la carte : les cellules, séparées par des tabulations, sont réécrites en CSV à `;` avec chaque cellule entre guillemets, puis envoyées comme un fichier `collage.csv`. Les guillemets sont nécessaires, car le serveur reconnaît le séparateur en comptant `,`, `;` et la tabulation hors guillemets et ne doit pas prendre une virgule dans une case pour lui.

![Import CSV des animateurs : prévisualiser puis écrire](repo:docs/diagrammes/import-csv.svg)

<sub>Source : [`diagrammes/import-csv.puml`](repo:docs/diagrammes/import-csv.puml).</sub>

### Le fichier d'exemple

[`exemple-animateurs.csv`](repo:src/main/resources/scenarios/exemple-animateurs.csv), servi par `GET /api/animateurs/import-csv/exemple`, porte une douzaine de personnes fictives sur les neuf colonnes que l'import lit, et chaque règle du format y a une ligne : trois mineurs pendant l'événement (dont une qui devient majeure quatre jours après la fin), un manager, des compétences avec et sans niveau (`JEUX:DEBUTANT|ENF`, `DIV|REF:REFERENT|TROPH`), des souhaits, des jours d'indisponibilité multiples. Ses dates s'écrivent `AAAA-MM-JJ` : réenregistré dans un tableur, `12/09/2026` revient `12/09/26`, alors que la forme ISO ressort intacte d'Excel comme de LibreOffice.

### Un lecteur CSV, et seulement CSV

Il suit la RFC 4180 et reconnaît ce qu'un tableur produit : séparateur `,`, `;` ou tabulation (le plus fréquent hors guillemets l'emporte), guillemets doublés, CRLF ou LF, marque d'ordre d'octets, retours à la ligne dans une cellule. Un `.xlsx` ou un `.ods` est refusé avec la marche à suivre.

Le fichier doit être en UTF-8. Excel en français enregistre encore en Windows-1252 : le navigateur lit alors chaque accent comme un caractère illisible bien avant que le serveur reçoive un octet. L'import est refusé en nommant l'encodage et en citant un extrait, plutôt que de répondre « ce n'est pas du CSV » à quelqu'un qui vient d'en enregistrer un.

### La correspondance de colonnes

L'écran propose une correspondance à partir des en-têtes, en français comme en anglais, puis laisse tout modifier, y compris tout effacer (une correspondance vide envoyée explicitement est respectée). Elle désigne les colonnes par leur rang, jamais par leur nom : un fichier peut porter deux fois le même en-tête, ou aucun. Une colonne déjà prise par un autre champ est déplacée, jamais partagée.

`competences`, `souhaits` et `joursIndisponibles` acceptent plusieurs valeurs par cellule, séparées par `|`, `;`, `,` ou un retour à la ligne, jamais `/` que les dates `18/07/2030` utilisent. Une compétence s'écrit `typologie` ou `typologie:REFERENT`.

### Dates et heures

Les dates se lisent dans les dialectes qu'un tableur écrit (`2026-07-10`, `10/07/2026`, `10-07-2026`, `10.07.2026`), les heures aussi (`09:00`, `9:00`, `9h`, `9h30`, `9`, `09:00:00`). Une année sur deux chiffres est résolue vers l'avenir (les dix dernières années et les quatre-vingt-neuf prochaines) : sur une date d'édition, `27` est la saison prochaine, pas 1927. C'est l'inverse d'une date de naissance, détaillée plus bas.

### L'année sur deux chiffres est lue, et dite

L'import lit donc `J/M/AA`, `J-M-AA` et `J.M.AA` (jour avant mois) avec un pivot : l'année est la plus récente possible parmi celles qui se terminent par ces deux chiffres, jusqu'à un plafond qui dépend de ce que la date désigne.

| Date (aujourd'hui 2026-09-11) | Plafond | Lecture |
| --- | --- | --- |
| Naissance `01-01-00` | aujourd'hui | 2000-01-01 |
| Naissance `12/09/27` | aujourd'hui | 1927-09-12 |
| Naissance `12.09.26` | aujourd'hui | 2026-09-12, puis refusée comme invraisemblable, en citant cette lecture |
| Indisponibilité `5/9/26` | dernier jour de l'événement | 2026-09-05 |

Le plafond d'une indisponibilité est le dernier jour de l'événement, pas aujourd'hui : un événement se prépare l'année d'avant, et lu contre aujourd'hui `18/07/27` tomberait en 1927 puis serait refusé « hors des dates de l'événement » pour une raison que personne n'a écrite. La résolution reste stricte (`31/02/26` n'est pas une date) et le message conseille d'ouvrir le CSV par l'assistant d'import du tableur en forçant la colonne des dates au type « Texte ». Le contrôle de vraisemblance (date future, plus de 120 ans) s'applique à la date lue.

### Sur quoi une ligne reconnaît une fiche

Deux clés, dans cet ordre : l'adresse e-mail, puis « prénom + nom » comparés sans casse ni accents. Une ligne qui ne reconnaît aucune fiche en crée une, sous le prochain identifiant de l'édition. Le nom est le dernier recours et il peut être ambigu : une ligne dont le nom désigne deux fiches est rejetée en nommant les identifiants, plutôt que d'en choisir une.

### Doublons probables : signalés, jamais refusés

La reconnaissance ne lit jamais la date de naissance. Deux lignes portant deux adresses pour la même personne créent donc deux fiches, et une ligne sans adresse se rattache par son seul nom à un homonyme, dont elle réécrit la date de naissance (donc le régime mineur ou majeur) et l'adresse où partent ses codes d'accès. Un doublon pèse sur le solveur : il voit deux personnes, compte leurs plafonds légaux séparément et peut affecter la même personne deux fois au même moment.

L'aperçu compare donc chaque ligne acceptée sur la clé (prénom, nom, date de naissance), prénom et nom normalisés comme pour la reconnaissance, sur l'effectif que l'écriture laisserait.

| Cas | Signal | `doublonDe` |
| --- | --- | --- |
| Deux lignes acceptées, même clé | « Probable doublon de la ligne 12 », sur les deux | `ROW` |
| La ligne donne à sa fiche la clé d'une fiche conservée | « Probable doublon de la fiche A12 » | `FICHE` |
| Idem en remplacement complet, contre une fiche supprimée | suppression d'une personne aussitôt redécrite | `REPLACED` |
| Rattachement par le seul nom à une fiche née un autre jour | « Homonyme ? », les deux dates | `NAMESAKE` |
| Rattachement par le seul nom, l'adresse ne désignant personne | « L'adresse e-mail de la fiche A12 sera remplacée » | `NEW_ADDRESS` (absent si `NAMESAKE` désigne déjà la fiche) |

Ce sont des avertissements, la ligne reste acceptée : des jumeaux partagent nom et date de naissance, deux homonymes naissent le même jour, et l'opérateur tranche, informé. Le rapport compte les lignes signalées (`doublonsProbables`), l'écran les marque d'une pastille et la confirmation d'« Importer » redit leur nombre.

### Ce qu'une ligne doit porter

Un prénom, un nom et une date de naissance : les trois que le formulaire de la fiche et l'outil MCP `creer_animateur` refusent d'omettre, le CSV n'étant pas une porte dérobée vers une fiche que l'écran refuserait. Une ligne qui met à jour une fiche reconnue par son adresse peut laisser l'un des trois vide.

Les cellules sont bornées par la largeur des colonnes : 128 caractères pour le prénom et le nom, 255 pour l'adresse. Les typologies citées passent ligne par ligne par le contrôle de la saisie d'une fiche (`TypologieService.validateIds`) : une typologie inconnue coûte une ligne, pas le fichier.

### Jours d'indisponibilité

| Situation | Ce que fait l'import |
| --- | --- |
| Jour hors des dates de créneaux | Ligne rejetée, motif au rapport. L'espace animateur ne dessine que les jours de l'événement : un tel jour serait stocké, invisible, puis effacé par la première déclaration acceptée |
| Aucun créneau dans l'édition | Import refusé en bloc (`409`) avant toute lecture : sans dates de référence, rien n'est vérifiable |
| L'animateur a une déclaration en attente | Ligne acceptée avec un avertissement nominatif : la décision de l'administrateur remplacera les jours importés |
| L'animateur existe déjà | Ajout par défaut : les jours du fichier complètent ceux de la fiche. Une case de l'écran bascule en remplacement |

L'ajout est le défaut parce qu'un import de rattrapage ne doit pas effacer ce que les animateurs ont déclaré eux-mêmes pendant la collecte. Compétences et souhaits sont toujours ajoutés : retirer une compétence reste un geste de l'écran de référentiel.

### Ajout ou remplacement complet

Le YAML remplace tout, le CSV non, sauf demande explicite. Décoché (défaut), l'import ajoute et met à jour. Coché, les animateurs absents du fichier sont supprimés et leurs postes du planning persisté sont libérés, pas détruits. Le remplacement complet est refusé tant qu'une ligne est rejetée, sinon il supprimerait justement les personnes que ces lignes n'ont pas su décrire (le bouton est désactivé, avec le motif).

L'aperçu chiffre ce que la suppression emporte (places libérées, verrouillages retirés, contraintes ad hoc concernées) et nomme ce qui part en cascade et sans retour : déclaration de disponibilités, accusé de réception du planning publié, échanges de la foire au planning, code d'accès à l'espace animateur, compétences et souhaits.

### Deux appels, une transaction

L'analyse et l'écriture sont deux endpoints, et le second reçoit le fichier plutôt que le rapport : il relit tout et rejoue chaque vérification, si bien qu'un rechargement de page, un rejeu ou un corps fabriqué à la main ne fait passer aucune ligne devant un contrôle. L'écriture est atomique (une seule transaction), et le rapport n'annonce jamais 148 lignes écrites après un retour arrière. Le fichier est traité en mémoire et jamais écrit sur disque, car il porte des noms, des dates de naissance et parfois des mineurs. Deux plafonds le bornent : 1 000 000 de caractères et 5 000 lignes de données.

## La grille des compétences ne passe plus par un fichier

La matrice animateurs × typologies des appréciations ne s'échange plus par fichier, ni en export ni en import : elle se saisit exclusivement à l'écran `/animateurs?onglet=competences` ([ADR 0050](repo:docs/decisions/0050-identifiants-generes-par-edition.md)). Deux choses refusent l'appel entier : un niveau qui n'est pas l'un des trois noms (la désérialisation le rejette avant le service) et un corps de plus de 2 000 lignes.
