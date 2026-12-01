# L'espace des animateurs

Vous savez ce que chaque animateur voit et peut faire dans son espace personnel, sans compte à créer, et ce que vous contrôlez de votre côté.

Un animateur n'a pas de compte : il reçoit un lien nominatif vers son **espace** et s'identifie par un code reçu par e-mail ; sans mail, l'écran du code lui dit de regarder ses indésirables, puis de prévenir la personne qui lui a transmis le lien — jamais le contact de l'organisation, que tout détenteur du lien lirait. L'espace n'est ouvert que pour **l'édition active** ([Enchaîner les éditions](enchainer-les-editions.md#activer-une-édition)). Vous copiez ce lien depuis la fiche de la personne ou vous le lui envoyez avec son planning ([Publier le planning](publier-planning.md)).

## Ce qu'il y trouve

- son planning et ses jours de repos ;
- ses demandes d'échange ([Laisser les animateurs échanger leurs créneaux](echanger-creneaux.md)) ;
- ses disponibilités déclarées, pendant la collecte ([Collecter les disponibilités](collecter-disponibilites.md)) ;
- le téléphone et l'adresse e-mail de l'organisation, au pied de chaque page, réglés par édition dans Paramètres, onglet *Édition* ;
- un onglet « Aide » écrit pour l'animateur : lire son planning, l'emporter, demander un échange et suivre ce qu'il devient, en questions repliées lisibles au doigt.

## Sur un téléphone, pendant l'événement

L'espace se lit debout, sur un téléphone. Trois onglets : la **journée** (une bande de jours à faire défiler, une carte par créneau avec son lieu, son itinéraire et ses coéquipiers), l'**aperçu** (quatre chiffres et une frise de toutes les journées, colorée par typologie de stand) et les **coéquipiers** (« suis-je avec quelqu'un ? », par nom, accents et casse ignorés ; une journée où presque tout l'effectif est là ne donne qu'un nombre). Proposer un échange reste à portée de pouce tant que la foire est ouverte et qu'il a un poste ; une seule demande part d'un geste, et une demande reçue s'annonce dès l'ouverture de l'espace, avant même son onglet. En tête : le poste en cours ou le prochain, avec son heure de fin, son stand et son lieu, qui ouvre sa journée d'un toucher, la confirmation tant qu'elle est due, ce qui a changé, et un seul bouton « Emporter » pour emporter son planning, chaque sortie dite d'une demi-phrase. Une page vide dit pourquoi : rien de publié, ou aucun poste pour lui dans ce qui l'est. La navigation tient sur une rangée ; « Disponibilités » et « Covoiturage » n'y apparaissent que pendant la collecte, qu'un bandeau annonce. « Planning communiqué le » n'est affiché que si le courriel est vraiment parti, et sinon l'espace le dit.

Pendant l'événement, l'espace s'ouvre sur l'instant : la journée du poste en cours ou du prochain — un jour de repos ouvre sur le suivant —, le poste en cours ou le prochain avec la pause qui reste à prendre, les postes écoulés estompés. Un poste de nuit reste « en cours » après minuit. Avant le premier jour et après le dernier, l'espace ouvre sur la première journée et ne raconte rien de « maintenant ». Chaque poste et chaque pause nomme le lieu de son stand quand il en a un, l'ouvre sur une carte quand il est géolocalisé, et le fichier d'agenda et le PDF le disent aussi.

## L'avoir sur l'écran d'accueil

Depuis le menu du navigateur du téléphone (« Ajouter à l'écran d'accueil » ou « Installer l'application »), l'animateur épingle son espace sous le nom et l'icône de l'instance ; il s'ouvre ensuite sans barre d'adresse. Ce n'est qu'un raccourci : l'espace ne fonctionne pas hors ligne, et le raccourci n'installe rien (seule l'activation des notifications, plus bas, enregistre un petit service worker, sans cache). Le raccourci mémorise une adresse porteuse du lien personnel, comme le lien du mail : le garder à l'abri d'un téléphone prêté, et savoir que si le lien est renouvelé, le raccourci ne marche plus (l'espace dit alors de reprendre le lien reçu). Le nom vient de `BRANDING_PRODUCT_NAME` ; une icône se règle par l'hébergeur ([variables d'environnement](../installer/variables-environnement.md)).

## Les notifications sur le téléphone (expérimental)

Si l'hébergeur les a configurées ([les variables](../installer/variables-environnement.md)), l'espace propose, au bas de la page « Mon planning », une carte **« Notifications sur ce téléphone »** marquée **expérimental**. L'animateur les **active lui-même**, appareil par appareil (cinq au plus), et les coupe d'un geste : rien n'est demandé au navigateur avant ce geste. Il reçoit alors une alerte quand une publication touche son planning, la veille d'un poste et quand vous répondez à un empêchement qu'il a signalé : les trois faits qui lui valent déjà un e-mail, à lui seul. Elle ne nomme personne et ne dit rien d'un mineur : elle l'amène dans son espace. Plusieurs faits dans la même minute ne font qu'une alerte, et rien ne part pour une édition qui n'est pas l'édition active. Les e-mails continuent de partir, avec ou sans notification.

Sans configuration de l'hébergeur, la carte n'existe pas. **Sur iPhone et iPad**, un navigateur ne reçoit des notifications que pour un espace ajouté à l'écran d'accueil et ouvert depuis son icône ([l'avoir sur l'écran d'accueil](#lavoir-sur-lécran-daccueil)) : la carte le dit, et la fonction n'y est pas garantie. Un navigateur sans notifications, ou qui les a bloquées pour ce site, l'affiche aussi. Une alerte qui n'arrive jamais jusqu'au téléphone (appareil éteint plus d'une heure, abonnement expiré) n'est pas rejouée : l'e-mail et l'espace restent la référence.

## Ce qui a changé pour vous

Au-dessus de ses journées, l'animateur relit les phrases exactes de la dernière publication qui a déplacé son emploi du temps, les mêmes que son e-mail, repliées derrière un titre qui en donne le nombre. Une première diffusion annonce un planning et non une liste de corrections, et le bandeau passe en arrière-plan une fois la présence confirmée.

## « Je ne pourrai pas venir »

Depuis son espace, sur toute l'édition (foire et collecte fermées comprises), l'animateur signale qu'il ne pourra pas être là, sur une journée ou sur un poste, avec un motif facultatif choisi dans une courte liste ; « Un empêchement ? », à côté de sa confirmation, y mène d'un toucher, et la fenêtre lui dit d'appeler aussi l'organisation quand c'est pour le jour même. Vous êtes prévenu aussitôt par e-mail ; rien ne change au planning tant que vous n'avez pas constaté l'absence et remplacé, ou classé le signalement. L'animateur relit ce qu'il a signalé et où cela en est, l'annule tant que rien n'est décidé, et reçoit un e-mail quand vous tranchez. Proposé par défaut, ce geste se désactive pour une édition : il disparaît des espaces, avec les signalements déjà reçus.

## Contact d'urgence et représentant légal

Chaque animateur peut indiquer, dans son espace (*En cas d'urgence*), qui prévenir en cas de malaise et, s'il est mineur, son représentant légal : seul un mineur se voit demander ce second contact (nom et téléphone ; tout est facultatif). Vous (administrateurs et droit *RH*) les lisez et pouvez les saisir ; l'organisateur les lit une personne à la fois, par le bouton *Contact d'urgence* d'*Aujourd'hui* et de la fiche, et chaque lecture est inscrite à l'historique ; un mineur sans représentant est signalé à la saisie et dans le rapport de conformité. Ces données d'un tiers ne figurent dans aucun export, aucun scénario, aucun outil d'assistant ni l'espace d'un collègue, et ne passent pas d'une édition à la suivante. Sur la même page, le champ *Mon numéro* permet à l'animateur de corriger son propre numéro de téléphone, celui de sa fiche : l'adresse e-mail n'y est pas modifiable, car elle reçoit le code d'accès. L'enregistrement n'écrase pas une modification faite entre-temps par l'organisation, et aucun collègue ne voit ce numéro.

## Le calendrier de l'animateur

Il peut télécharger son planning au format ICS, ou s'abonner à une adresse permanente que son agenda met à jour à chaque republication, et qu'il remplace lui-même en un clic si elle a fuité ([Publier le planning](publier-planning.md#envoyer-les-documents)).

Chaque poste porte une alarme d'agenda (« Stand X à 09:00 », au plus le lieu, jamais un nom), réglée par l'édition dans *Paramètres › Notifications* : de 5 à 120 minutes avant le début, 30 par défaut, ou 0 pour n'en écrire aucune. Les jours de repos n'en ont pas. C'est la même alarme dans le fichier téléchargé et dans l'abonnement. Le comportement dépend de l'agenda : certains appliquent l'alarme du calendrier, d'autres ignorent celles d'un calendrier abonné et appliquent leurs propres rappels. Un délai modifié n'atteint un abonné qu'à sa prochaine actualisation du flux, à son rythme ; le fichier déjà téléchargé garde l'ancien.
