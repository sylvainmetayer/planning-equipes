# Le fil d'une édition

> **En bref**
>
> - Vous découvrez les six moments d'une édition, de la préparation au jour J, et ce que l'application ne fait pas.
> - Sur quel écran : l'*Accueil*, qui dit où en est l'édition ; le menu suit le même fil.
> - À avoir fait avant : rien, ce guide se lit en premier.

Une édition suit six moments, de la préparation au jour J. L'application vous les présente dans cet ordre : vous savez toujours par où commencer et ce qui vient ensuite. Planning Équipes sert à organiser le travail d'une équipe de bénévoles ou de salariés pendant un événement : qui tient quel stand, quel jour, à quelle heure, dans le respect des règles légales (celles des mineurs en particulier), des compétences, des disponibilités et d'une charge équitable. Une **édition** est une occurrence de l'événement : une année, un festival, un salon.

Si vous découvrez l'outil, [peut-on le confier à une équipe de bénévoles ?](/organiser-son-equipe/) répond sans jargon, et [les questions fréquentes](/questions/) couvrent le reste.

## Les six moments

L'application s'ouvre sur l'**état de l'édition**, qui dit où vous en êtes. Le menu suit le même fil en neuf entrées : *Accueil*, *Préparer* (stands, calendrier, animateurs), *Fichiers*, *Planning* (avec son onglet *Calculer*), *Diagnostic*, *Règles*, *Diffuser* (avec les *Échanges*), *Aujourd'hui* et *Administrer* (avec les *Éditions*). Une pastille à droite de *Préparer*, *Planning*, *Diagnostic*, *Diffuser* et *Aujourd'hui* dit l'état de l'étape, fait, en cours ou à faire, avec un chiffre quand il aide : les journées relues, les problèmes bloquants, les personnes à prévenir.

| Moment | Ce que vous faites | Guides |
| --- | --- | --- |
| Préparer | Décrire l'événement : les stands et leurs horaires, le calendrier des créneaux, les animateurs avec leurs compétences et leurs disponibilités, à la main, par fichier ou en partant d'une édition précédente | [Préparer votre première édition](preparer-edition.md), [Construire le calendrier et les horaires](calendrier-et-horaires.md), [Saisir les animateurs et leurs compétences](animateurs-et-competences.md), [Importer et exporter des fichiers](importer-exporter.md) |
| Planifier | Lancer le calcul : l'application propose un planning qui respecte les règles, et la progression se suit en direct. Vous relisez, retouchez, verrouillez ce qui ne doit plus bouger | [Calculer le planning](calculer-planning.md), [Corriger un siège à la main](relire-et-retoucher.md), [Relire et figer une journée](relire-et-figer-une-journee.md) |
| Comprendre | Quand un planning n'est pas réalisable ou laisse des sièges vides, l'application dit pourquoi et ce qu'il vaut mieux corriger en premier | [Comprendre un planning qui coince](comprendre-un-planning.md), [Lire la charge et les pauses](lire-la-charge-et-les-pauses.md), [Consulter le planning](consulter-planning.md) |
| Diffuser | Publier le planning, envoyer à chaque animateur le sien (PDF, calendrier), suivre qui l'a reçu et confirmé | [Publier le planning](publier-planning.md) |
| Jour J | *Aujourd'hui* montre la journée en cours, les trous à combler et les imprévus ; l'écran mural l'affiche sur un téléviseur du poste de contrôle | [Suivre le jour J](suivre-le-jour-j.md) |
| Après | Archiver l'événement, repartir de cette édition pour la suivante | [Enchaîner les éditions](enchainer-les-editions.md), [Importer et exporter des fichiers](importer-exporter.md) |

## Lire l'état de l'édition

![L'état de l'édition : la liste des étapes avec leur état](/images/fr/accueil.webp "L'état de l'édition")

L'accueil prend la forme du moment. **En préparation**, c'est une liste d'étapes : référentiels, phase de l'édition, cohérence du référentiel, collecte des disponibilités, ouvertures, besoin, calcul, problèmes, relecture, publication, accusés de réception, foire. Chaque ligne dit si l'étape est faite, à vérifier, pour information ou à faire, avec le chiffre qui compte et le lien vers l'écran concerné. Quelques lignes en détail :

- le dernier calcul se lit en phrases, jamais en score brut ;
- la phase de l'édition (Préparation, Prêt à calculer, Publiée, Terminée), qui décide ce que le référentiel laisse modifier, s'y lit et s'y change, avec « Débloquer la structure » et « Refiger » en Publiée ;
- les accusés de réception disent si les relances automatiques sont actives et n'alertent qu'au-delà du délai de relance ;
- « Cohérence du référentiel » rassemble les anomalies détectées ailleurs, les identiques réunies en une ligne avec leur compte (« 16 jours : rien entre 12:00 et 13:00 ») ; chaque ligne mène à la fiche qui la corrige, et « Voir dans le fil » ouvre le détail dans le fil d'alertes ;
- deux lignes comptent sans lister : les fiches sans téléphone et, si l'édition saisit des lieux, les stands sans lieu.

**Pendant l'événement**, la première ligne est celle du jour : son numéro (J5 pour le cinquième), les stands ouverts, les sièges vides, les absents, les échanges à arbitrer. **Après**, l'archive vient en tête. **Sur une édition vide**, un bloc « Démarrer » propose d'importer un fichier, de repartir d'une édition ou de charger un exemple.

### À traiter aujourd'hui

En haut de l'accueil, « À traiter aujourd'hui » rassemble ce qui attend une décision ce jour-là : déclarations de disponibilité, échanges à arbitrer (en alerte au-delà de l'ancienneté réglée), journées non relues de la semaine qui vient, silencieux à relancer, données modifiées depuis le calcul, personnes à prévenir, et ce qui n'a pas pu partir tant que la cause demeure (rappel de la veille à une fiche sans adresse, relance à quelqu'un toujours silencieux, sauvegarde de nuit en échec, planning publié dont l'envoi a échoué). Chaque ligne ouvre l'écran avec son filtre posé.

La cloche de la barre d'outils ouvre cette zone, qui se termine par **un seul fil d'alertes et de messages** : alertes du plan (envois de nuit, alerte météo, personnes à prévenir après une exclusion retirée), blocages (les règles obligatoires que le dernier calcul n'a pas pu tenir, avec un lien vers Diagnostic › Problèmes), anomalies de cohérence du référentiel et historique des messages de l'application. Il est trié du plus grave au plus récent, et un filtre par type, gardé dans l'adresse, le restreint. Un clic sur le titre replie ou déplie la zone ; repliée, elle garde le nombre d'éléments dans son titre, et ce choix est retenu par ce navigateur, édition par édition.

## Qui s'en sert

| Qui | Ce qu'il voit et fait |
| --- | --- |
| L'**organisateur** (administrateur) | Tout le cycle ci-dessus, édition par édition : il prépare, calcule, publie et règle l'application |
| L'**animateur** | Pas de compte : il reçoit un lien personnel vers son **espace** et s'y identifie par un code reçu par e-mail. Il y lit son planning, le garde sur son calendrier, accuse réception, signale un empêchement, échange des places et déclare ses disponibilités. Voir [L'espace des animateurs](espace-animateur.md) |
| Le **responsable de stand** | Un compte en lecture seule, limité à un ou plusieurs stands d'une édition : horaires, sièges pourvus et vides du plan publié, et selon votre réglage les noms. Il peut imprimer l'affichette de son stand |
| La personne des **ressources humaines** | Un compte limité au rapport de conformité d'une édition : le contrôle, sur le plan publié, du respect des règles légales, exportable en PDF ou en CSV |

Les deux derniers comptes s'accordent dans [Gérer les comptes et les droits](comptes-et-droits.md). L'application ne publie rien, n'envoie aucun message et n'ouvre aucun espace pour une édition qui n'est pas **l'édition active** : vous préparez et recalculez une édition à l'abri, et ne la rendez visible qu'au moment choisi ([Enchaîner les éditions](enchainer-les-editions.md)).

## Les mots de l'application

| Mot | Ce qu'il veut dire |
| --- | --- |
| Édition | Une occurrence de l'événement (« Année 2026 ») avec ses stands, son équipe et son planning ; les éditions ne se mélangent jamais |
| Phase | L'étape où en est l'édition (En préparation, Prêt à calculer, Publiée, Terminée), qui décide ce qui est figé |
| Figé | Se dit d'un référentiel que la phase bloque : ses stands, créneaux, typologies ou lieux ne se modifient plus tant qu'on ne le débloque pas |
| Typologie | Une famille de jeux ou d'activités : un stand en propose, un animateur en maîtrise |
| Polyvalent | Un animateur qui détient la typologie polyvalente : il peut tenir n'importe quel stand, en renfort |
| Lieu | L'endroit, placé sur la carte, où se tient un stand |
| Créneau, vacation | Un créneau est une tranche horaire d'une journée ; une vacation est une tranche de travail réelle d'une personne sur un stand |
| Gabarit | Le modèle des créneaux d'une journée type, posé sur des dates du calendrier pour générer leurs créneaux |
| Siège | Une personne à trouver pour un stand sur un créneau : un stand qui demande trois animateurs a trois sièges |
| Calcul | La recherche automatique du planning, lancée depuis *Planning*, onglet *Calculer* |
| Recalcul partiel | Un calcul qui garde le planning en place et ne refait que ce qu'un changement a cassé : « Corriger après un changement » |
| Règle obligatoire | Une règle que le planning ne peut jamais enfreindre (règles légales, mineurs, indisponibilités) ; les autres sont des préférences, que le calcul respecte au mieux |
| Écart | Une fois où le planning ne respecte pas une règle ; le *Diagnostic* les compte règle par règle |
| Score | Le bilan d'un planning en trois niveaux (les règles obligatoires, les sièges vides, puis la qualité), que l'application traduit toujours en phrases |
| Plancher | La part d'une règle qu'aucun calcul ne peut améliorer, parce qu'une donnée manque |
| Verrou | Ce qu'un calcul a placé pour une personne, un stand ou une journée, et qu'aucun calcul suivant ne touchera plus ; ils se listent dans *Règles du planning*, onglet *Verrouillages* |
| Relue, figée | L'état d'une journée après relecture : « Relue » quand vous l'avez vérifiée, « Figée » quand vous l'avez aussi verrouillée, ce qui pose un verrou de journée |
| Ajustement manuel | Une exception posée à la main sur qui travaille avec qui : deux personnes à séparer, une paire à rapprocher, un groupe qui arrive ensemble |
| Consigne | Une fermeture imposée de l'extérieur (un arrêté, une canicule), appliquée à tous les stands pour une date |
| Version | Une copie du planning mise de côté (à la main, avant un calcul ou à la publication), qu'on peut remettre en place |

## Ce qu'elle ne fait pas

- Le planning calculé est une proposition : vous relisez, retouchez et décidez.
- Un animateur n'est jamais affecté contre une règle légale : ces règles cèdent, au pire, par des places laissées vides et signalées, jamais par un mineur placé hors cadre. Leurs raisons et leur coût : [Les règles du solveur](../comprendre/pourquoi-ces-regles.md).
