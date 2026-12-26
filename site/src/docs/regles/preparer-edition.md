# Préparer votre première édition

> **En bref**
>
> - Vous décrivez une édition vide : ses typologies, ses lieux et ses stands.
> - Sur quel écran : *Stands* (entrée *Préparer* du menu), onglets *Typologies* et *Lieux*.
> - À avoir fait avant : choisir l'édition de travail par son nom, dans la barre du haut.

Vous partez d'une édition vide et vous la décrivez : ses stands, leurs typologies, leurs lieux. Les animateurs et le calendrier ont chacun leur guide. L'entrée *Préparer* du menu suit l'ordre où une édition se construit (Stands, Calendrier, Animateurs), et *Fichiers* vient juste après.

Le type d'événement change les priorités : voir [un planning de festival](/planning-festival/), [un planning de salon ou de foire](/planning-salon-foire/) ou [un planning d'événement sportif](/planning-evenement-sportif/).

## Avant de commencer

- Choisissez l'édition de travail par son nom, dans la barre du haut de chaque page. Deux onglets du navigateur peuvent travailler sur deux éditions à la fois sans jamais les mélanger : chaque onglet garde l'édition qu'il a ouverte, et changer d'édition dans l'un ne déplace pas l'autre, qui porte alors la pastille « cet onglet ». Si un collègue supprime l'édition ouverte, l'onglet se recharge sur une autre et dit laquelle a disparu. Un lien reçu par courriel (fin de calcul, échanges, alerte météo) nomme son édition : ouvert dans un onglet qui travaille sur une autre, il demande « Ce lien concerne l'édition… : l'ouvrir ? », et refuser ramène à l'accueil de l'édition de l'onglet. Pour en créer une : [Enchaîner les éditions](enchainer-les-editions.md).
- Sur une édition vide, l'accueil propose un bloc « Démarrer » : importer un fichier, repartir d'une édition précédente ou charger un exemple. Avec un tableur de bénévoles ou une édition à reprendre, [Importer et exporter des fichiers](importer-exporter.md) évite la saisie à la main.
- Pour être conduit d'une étape à l'autre plutôt que lire tout l'état, cliquez sur « Être guidé pas à pas » en haut de l'accueil. L'accueil montre alors une seule étape : ce qu'elle attend, où vous en êtes (« Étape 4 sur 12 »), l'écran qui la fait avancer, « Précédent » et « Suivant ». Les étapes facultatives (la phase, la foire au planning) se passent d'un clic. Ce sont les mêmes étapes que la liste de l'accueil : ce qui est fait se lit dans vos données, donc vous pouvez quitter, revenir par « Reprendre le pas à pas », ou ne jamais l'utiliser. Seul le choix de passer une étape est gardé par votre navigateur.

## Créer vos typologies

Une **typologie** est un genre de jeu ou d'activité : le vocabulaire commun entre les compétences des animateurs et ce que propose un stand.

1. Ouvrez *Stands*, onglet *Typologies*.
2. Créez chaque typologie. Vous pouvez y fixer le plafond de créneaux qu'un animateur peut y tenir, et cocher la typologie « polyvalente », celle des polyvalents, directement dans le tableau.
3. Lisez les chiffres de chaque ligne : combien de personnes la maîtrisent, combien l'ont souhaitée, combien de stands la proposent ; chacun mène à la liste qu'il compte.

Un badge signale une typologie **orpheline** (proposée par un stand, maîtrisée par personne hors polyvalents), **fragile** (une seule personne) ou **inutilisée** (aucun stand). L'état de l'édition compte les orphelines avant tout calcul.

## Placer vos stands sur la carte (les lieux)

Les **lieux** sont les endroits géolocalisés rattachés aux stands, pour éviter les déplacements lointains d'un créneau à l'autre. Dans *Stands*, onglet *Lieux*, une carte les montre avec leurs stands ; déplacez un marqueur à la souris pour enregistrer sa position. Un lieu se crée aussi depuis le formulaire d'un stand.

## Ajouter un stand

1. Ouvrez *Stands* et cliquez sur « Ajouter ». L'assistant guide la création : identité, typologies, lieu, puis les créneaux de l'édition, à décocher, avec l'effectif de chacun.
2. Renseignez au moins une typologie, les effectifs minimum et maximum, et si le stand est réservé aux majeurs. Les indicateurs *premium* et *effort* se règlent dans la fiche.
3. Réglez ses horaires dans sa fiche : modèle récurrent et plages datées ([Construire le calendrier et les horaires](calendrier-et-horaires.md#régler-les-horaires-douverture-des-stands)). Chaque fenêtre d'ouverture peut nommer son propre effectif, pour un stand qui n'a pas le même besoin le matin, l'après-midi et en nocturne.

La fiche d'un stand réunit aussi ses sièges après calcul et l'historique de ses modifications. Ses horaires se copient sur un autre stand depuis sa fiche, ou sur toute une sélection par la modification en masse. Pendant un calcul, ou quand les stands sont figés (phase *Prêt à calculer*, ou *Publiée* sans déblocage), la fiche se lit sans rien pouvoir écrire, un bandeau disant pourquoi.

## Ce que l'application vous signale à la saisie

Une date de naissance dans le futur ou de plus de 120 ans est refusée, à la saisie comme à l'import : une coquille sur l'année ferait passer quelqu'un de mineur à majeur, ou l'inverse. Un numéro de téléphone de plus de 15 chiffres (deux numéros dans la même case) reste affiché mais n'est plus un lien d'appel.

À la création comme à la modification, la saisie est enregistrée, puis un message signale ce qui mérite un second regard : une indisponibilité hors des dates de l'événement ou sur un jour sans créneau, une date de naissance qui rend l'animateur mineur pendant l'événement (le message dit à partir de quand il devient majeur) ou qui lui donne moins de 8 ans, un créneau qu'aucun stand ouvert ne couvre. Si deux personnes ouvrent la même fiche, la seconde à enregistrer est prévenue que la fiche a bougé et choisit d'actualiser ou d'écraser en connaissance de cause : rien n'est écrasé en silence.

## Changer de phase quand la préparation est terminée

Une édition avance par phases : Préparation, Prêt à calculer, Publiée, Terminée. En Préparation, tout se modifie. Dès « Prêt à calculer », le référentiel est figé : stands, créneaux, typologies, lieux et compétences des animateurs ne se modifient plus par aucun chemin (formulaire, modification en masse, import, assistant), et les champs figés s'affichent en lecture seule avec un cadenas.

Pour changer de phase, ouvrez l'accueil (ligne « Phase de l'édition ») ou Administrer › Éditions : les quatre phases y sont côte à côte, et chaque changement demande une confirmation qui dit ce que la nouvelle phase fige ou ouvre. Tout retour en arrière est permis : repasser en Préparation rouvre le référentiel, et l'application rappelle si le planning est déjà publié.

La première publication fait passer l'édition en Publiée : la structure (stands, créneaux, typologies, lieux) y reste figée, mais les fiches des animateurs se modifient de nouveau. Pour un changement de dernière minute, comme ajouter un stand la veille, « Débloquer la structure » la rouvre sans quitter la phase (un bandeau le rappelle) ; la publication suivante la refige d'elle-même, ou « Refiger » à la main. Dans toutes les phases, les disponibilités, les ajustements, les verrous et les consignes restent libres.

## Et ensuite

Construisez [le calendrier et les horaires](calendrier-et-horaires.md), puis décrivez [les animateurs et leurs compétences](animateurs-et-competences.md). Quand tout est en place, [calculez le planning](calculer-planning.md).
