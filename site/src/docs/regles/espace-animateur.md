# L'espace des animateurs

> **En bref**
>
> - Chaque animateur reçoit un lien personnel vers son **espace** : il y lit son planning et signale un empêchement, sans compte ni mot de passe.
> - Vous copiez ce lien depuis sa fiche (écran *Animateurs*), ou vous l'envoyez avec son planning depuis *Publication*.
> - À faire avant : activer l'édition, et publier le planning pour que l'animateur y voie ses postes.

Vous savez ce que chaque animateur voit et peut faire dans son espace personnel, sans compte à créer, et ce que vous contrôlez de votre côté.

## Donner son espace à un animateur

1. Activez l'édition : l'espace n'est ouvert que pour **l'édition active** ([Enchaîner les éditions](enchainer-les-editions.md#activer-une-édition)).
2. Copiez le lien depuis la fiche de la personne, ou envoyez-le-lui avec son planning ([Publier le planning](publier-planning.md)).
3. L'animateur ouvre le lien. Il reçoit un code par e-mail et le saisit : c'est ainsi qu'il s'identifie.

Si le code n'arrive pas, l'écran du code lui dit de regarder ses indésirables, puis de prévenir la personne qui lui a transmis le lien. Ce n'est jamais le contact de l'organisation, que tout détenteur du lien lirait.

## Ce que voit l'animateur

![L'espace d'un animateur sur son téléphone](/images/fr/docs/espace.webp "L'espace de l'animateur : sa journée, sur son téléphone")

- **Sa journée** : le poste en cours ou le prochain, avec son stand, son lieu, son heure de fin et ses coéquipiers. Un jour de repos ouvre sur le jour suivant.
- **L'aperçu** : quatre chiffres et une frise de toutes ses journées, colorée par typologie de stand.
- **Ses coéquipiers** : « suis-je avec quelqu'un ? », par nom ; les accents et la casse sont ignorés.
- **« Je ne pourrai pas venir »** : il signale un empêchement, sur une journée ou sur un poste ([plus bas](#je-ne-pourrai-pas-venir)).
- **Son agenda** : il télécharge son planning dans un fichier d'agenda (format ICS) ou s'abonne à une adresse que son agenda met à jour à chaque republication ([Publier le planning](publier-planning.md#envoyer-les-documents)).

Il y trouve aussi :

- ses demandes d'échange ([Laisser les animateurs échanger leurs créneaux](echanger-creneaux.md)) ;
- ses disponibilités à déclarer, pendant la collecte ([Collecter les disponibilités](collecter-disponibilites.md)) ;
- le téléphone et l'adresse e-mail de l'organisation, au pied de chaque page, réglés par édition dans Paramètres, onglet *Édition* ([Régler l'édition](regler-l-edition.md)) ;
- un onglet « Aide » écrit pour l'animateur : lire son planning, l'emporter, demander un échange et suivre ce qu'il devient.

Une page vide dit pourquoi : rien de publié, ou aucun poste pour lui dans ce qui l'est. Le raccourci sur l'écran d'accueil du téléphone et les notifications dépendent de votre hébergeur : [le détail](../comprendre/api-espace-animateur.md#sur-le-téléphone-de-lanimateur).

## Ce qui a changé pour lui

Au-dessus de ses journées, l'animateur relit les phrases exactes de la dernière publication qui a déplacé son emploi du temps, les mêmes que son e-mail, repliées derrière un titre qui en donne le nombre. Une première diffusion annonce un planning et non une liste de corrections, et le bandeau passe en arrière-plan une fois la présence confirmée.

## « Je ne pourrai pas venir »

L'animateur peut signaler, sur toute l'édition, qu'il ne pourra pas être là.

1. Il touche « Un empêchement ? », à côté de sa confirmation.
2. Il choisit une journée ou un poste, et un motif s'il le souhaite (liste courte).
3. Vous êtes prévenu aussitôt par e-mail. Si c'est pour le jour même, la fenêtre lui dit d'appeler aussi l'organisation.
4. Vous constatez l'absence et vous remplacez, ou vous classez le signalement : rien ne change au planning avant cela.
5. L'animateur reçoit un e-mail quand vous tranchez. Il relit ce qu'il a signalé, et l'annule tant que rien n'est décidé.

Ce geste est proposé par défaut. Vous pouvez le désactiver pour une édition : il disparaît alors des espaces, avec les signalements déjà reçus.

### Un retard

Sur un poste, l'animateur peut aussi choisir « J'arriverai en retard », avec une durée approximative (15 min, 30 min, 1 h, 2 h ou plus).

- C'est une simple déclaration de la personne : pas un pointage, aucune heure d'arrivée réelle n'est enregistrée, aucun siège ne change.
- Elle seule peut la faire, et l'annuler tant que vous ne l'avez pas classée.
- Vous la voyez dans *Aujourd'hui*, au compteur « retards annoncés » et dans la liste des empêchements signalés. Aucun remplacement n'est lancé.
- Vous êtes prévenu par un e-mail qui dit un retard, jamais une absence. Vous la classez une fois lue ; l'animateur reçoit alors la réponse « classé ».

## Contact d'urgence et représentant légal

Chaque animateur peut indiquer, dans son espace (*En cas d'urgence*), qui prévenir en cas de malaise. S'il est mineur, il indique aussi son représentant légal : nom et téléphone, tout est facultatif.

- **Qui les lit** : les administrateurs et le droit *RH* les lisent et peuvent les saisir. L'organisateur les lit une personne à la fois, par le bouton *Contact d'urgence* d'*Aujourd'hui* et de la fiche ; chaque lecture est inscrite à l'historique.
- **Mineur sans représentant** : il est signalé à la saisie et dans le rapport de conformité.
- **Où ces données ne vont jamais** : dans aucun export, aucun scénario, aucun outil d'assistant, ni dans l'espace d'un collègue ; elles ne passent pas d'une édition à la suivante.

Sur la même page, le champ *Mon numéro* permet à l'animateur de corriger son propre numéro de téléphone, celui de sa fiche. L'adresse e-mail n'y est pas modifiable, car elle reçoit le code d'accès. L'enregistrement n'écrase pas une modification faite entre-temps par l'organisation, et aucun collègue ne voit ce numéro.

## L'alarme d'agenda

Chaque poste porte une alarme d'agenda (« Stand X à 09:00 », jamais un nom). Vous la réglez par édition, dans *Paramètres › Notifications* : de 5 à 120 minutes avant le début, 30 par défaut, ou 0 pour n'en écrire aucune. Les jours de repos n'en ont pas. C'est la même alarme dans le fichier téléchargé et dans l'abonnement ; certains agendas ignorent toutefois celles d'un calendrier abonné et appliquent leurs propres rappels ([le détail](../comprendre/api-espace-animateur.md#lalarme-dagenda)).
