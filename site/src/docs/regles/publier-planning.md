# Publier le planning

Vous envoyez à chaque animateur son planning, vous voyez qui l'a reçu et confirmé, et vous relancez ceux qui ne répondent pas.

![L'écran Diffuser](/images/fr/diffuser.webp "L'écran Diffuser : qui a reçu quelle version")

Prérequis : l'édition doit être **l'édition active** ([Enchaîner les éditions](enchainer-les-editions.md#activer-une-édition)), et le serveur de messagerie doit être configuré par l'hébergeur. Tout se passe dans *Diffuser le planning* (entrée *Diffuser* du menu), onglets *Envoyer* et *Documents*.

## Publier et prévenir

La publication envoie leur planning et le lien de leur espace aux seules personnes dont l'emploi du temps a changé, en leur disant ce qui change. Une vacation qui disparaît de la grille après coup se dit « retirée » au lieu de s'effacer en silence de leur espace.

**Relire avant d'envoyer.** Avant de publier, une ligne par personne à prévenir dit ce qui change pour elle et sa dernière confirmation ; vous pouvez trier par ampleur, replier les petits changements et exporter le détail en CSV. Le panneau dit aussi combien de journées non relues partiraient, et, sur le planning enregistré, combien de sièges restent vides et combien d'écarts aux règles obligatoires subsistent (avec un lien vers Diagnostic › Problèmes), et si le contact de l'organisation n'a pas de numéro (avec un lien vers les paramètres de l'édition). Ce sont des informations : rien n'empêche de publier. Toutes les personnes de la liste reçoivent leur planning, on ne peut plus en retirer une : pour appeler quelqu'un d'abord, faites-le avant de publier.

**Prévenir seulement quelques personnes.** Après un échange accepté ou un remplacement le jour J, « Prévenir les N personnes » publie pour elles seules ; les autres restent à prévenir à la publication suivante.

**Quand votre messagerie plafonne.** Si l'instance limite la cadence des mails (`MAIL_MAX_PER_MINUTE`), la publication répond tout de suite « envoi lancé » : le plan est publié, les mails partent au rythme réglé et l'onglet *Envoyer* montre la progression. Vous pouvez quitter l'écran ; un redémarrage reprend l'envoi sans écrire deux fois à la même personne. Tant que l'envoi dure, toute autre publication est refusée, « Prévenir les N personnes » comprise (cent cinquante personnes à 10 par minute : un quart d'heure). La relance, le message à l'équipe et l'envoi individuel restent immédiats et ne sont pas freinés.

## Prévenir plus tard

Pour ne pas réveiller cent cinquante personnes à 23 h, cochez « Prévenir plus tard » dans le panneau de publication et choisissez la date et l'heure. Le plan est publié tout de suite : l'espace de chacun le montre, avec la mention que le courriel qui le détaille suit à l'heure dite. Les messages, eux, partent à l'heure choisie.

| À savoir | Comportement |
| --- | --- |
| L'heure | Dans le futur et dans les 7 prochains jours, lue dans le fuseau de l'instance, rappelé à côté du champ. Une heure qui n'existe pas la nuit du changement d'heure passe à la première qui existe |
| Le départ | Le premier passage horaire qui suit l'heure choisie : un envoi pour 9 h part dans les minutes qui suivent 9 h |
| Republier avant l'heure | Un seul envoi reste en attente, avec la dernière heure choisie : c'est le plan en vigueur à ce moment-là qui est annoncé, et chacun ne reçoit qu'un message |
| Qui est prévenu | La liste est refaite à l'heure dite : une personne déjà prévenue entre-temps, retirée du plan ou sans adresse n'est pas jointe |
| Prévenir quelques personnes | « Prévenir les N personnes » se planifie aussi, sur ces seules personnes |
| Édition inactive à l'heure dite | Rien ne part, l'envoi est marqué « annulé : l'édition n'était plus active » |
| Serveur arrêté | L'envoi part au premier passage qui suit, sauf s'il a plus de 12 heures de retard : il est alors marqué « manqué » et vous le voyez dans le panneau, avec une ligne dans l'historique |

Le panneau montre ce qui attend, et propose « Envoyer maintenant » pour avancer l'envoi, ou « Annuler l'envoi planifié » : le plan reste publié, personne n'est écrit. Au-dessus de la table des envois, une ligne dit « Messages planifiés pour le … » : c'est un état à part, distinct d'un envoi différé ou en échec.

## Suivre qui a reçu quelle version

Sur l'écran Diffuser, une table permanente couvre toute l'édition : pour chacun, la version reçue, l'état de l'envoi (envoyé, échec avec sa cause, sans e-mail, différé), le rappel de la veille, la relance et l'accusé de réception. Chaque ligne offre « Renvoyer son planning » et « Relancer » ; des filtres existent par état et par jour. Un envoi en échec se voit et empêche l'accueil de dire « à jour ».

Une seule publication à la fois par édition : si quelqu'un d'autre publie au même moment, votre demande est refusée avec l'heure de départ (« Publication en cours depuis 14 h 02 »). Pendant l'envoi, la barre indique « 63 / 150 envoyés » ; vous pouvez quitter l'écran, l'envoi continue, et la barre réapparaît à votre retour. Chaque personne est inscrite au registre dès que son mail est parti : une publication interrompue ne laisse que les personnes déjà servies, et la suivante n'écrit qu'aux autres. « Relancer les N silencieux » demande confirmation avec le nombre de personnes, puis affiche son bilan près du bouton. Sur chaque ligne silencieuse ou dont le courriel est en échec, le numéro de la fiche s'affiche pour appeler d'un geste : l'administrateur et l'organisateur le voient, le compte en lecture seule non, et la liste exportée ne le porte pas.

### Quand un envoi échoue

Un courriel que le serveur de messagerie a refusé ne se confond pas avec un silence : la colonne d'accusé dit « échec d'envoi », avec la date et la raison (serveur injoignable, identifiants refusés, adresse refusée, refus temporaire). La synthèse le compte à part, un filtre de la page Animateurs les rassemble et la fiche le signale jusqu'à ce que vous la modifiiez. Une adresse refusée n'est plus relancée, ni la nuit ni à la main, tant que la fiche n'a pas été corrigée ; un rappel ou une relance de nuit qui échoue laisse une alerte sur l'accueil et ne compte pas comme une relance. C'est un état d'envoi, pas un suivi de lecture ; un serveur qui n'envoie rien pour de vrai le dit « simulé ».

## Les accusés de réception

Sur le planning publié, l'animateur dispose d'un bouton « J'ai lu mon planning et je serai là », puis la date de sa réponse sur chaque onglet, « toujours valable » tant qu'une republication ne change rien pour lui. Côté organisation, une colonne affiche confirmé, relancé ou silencieux, avec la synthèse en tête de page. Republier ne redemande une confirmation qu'aux personnes dont l'emploi du temps a réellement changé.

### Relancer ceux qui n'ont pas confirmé

1. Ouvrez *Animateurs* et appliquez un des deux filtres (portés par l'adresse) : « jamais confirmés » ou « silencieux depuis N jours », que l'on peut restreindre aux jamais relancés.
2. Lancez l'action groupée « Relancer maintenant » : le même rappel que la nuit, sans l'attendre.
3. Lisez le compte rendu : il nomme ceux qui n'ont pas été écrits et pourquoi.

Il n'y a qu'une relance par personne et par publication, que la nuit ou vous l'ayez envoyée.

### Les rappels automatiques de la nuit

La veille au soir, chacun reçoit la liste de ses sièges du lendemain ; les silencieux sont relancés une fois, sauf si vous l'avez déjà fait à la main ; les demandes d'échange qui dorment remontent à l'organisation. Rien ne part d'une édition qui ne l'a pas explicitement demandé, et personne ne reçoit deux fois le même message.

## Écrire à l'équipe

L'onglet *Message* de Diffuser envoie vos propres mots, ceux qui ne sont pas un planning : « les portes ouvrent à 8 h 30 », « apportez une pièce d'identité », « le stand 12 change de lieu ». Il est réservé à l'organisation : un responsable de stand n'écrit à personne.

1. Choisissez à qui : tout le monde, un jour, un stand, les silencieux ou une catégorie de jeu. Les jours et les stands se lisent dans le plan publié, les catégories dans les compétences des fiches.
2. « Voir les destinataires » donne le nombre exact et la liste, avec ceux qui n'ont pas d'adresse e-mail et ne recevront rien. À zéro, rien ne part.
3. Écrivez un sujet et un texte. Le texte est libre et part tel quel : rien n'est relu ni analysé, n'y mettez aucune information sur un mineur ni donnée personnelle.
4. Choisissez jusqu'à quand les mots restent en tête de l'espace des destinataires du message (les autres ne les voient pas), pour ceux qui ont perdu le mail : sept jours par défaut, une autre date si vous voulez, ou aucune pour ne pas l'afficher dans l'espace.
5. « Envoyer à N personnes » demande de confirmer le nombre. Si la sélection a changé entre l'aperçu et l'envoi (une republication, une fiche modifiée), l'envoi est refusé et la liste est relue.

Le compte rendu dit combien de messages sont partis, qui n'a pas d'adresse et qui n'a pas pu être joint ; un échec n'arrête jamais les autres. Un double clic n'envoie qu'une fois. Seule l'édition active écrit, et l'application plafonne le nombre de personnes d'un message et celui des messages par heure.

Le journal sous le formulaire garde l'état de chaque envoi (quand, à qui, combien) mais jamais le texte, qui n'est conservé que le temps de son affichage dans l'espace, puis effacé. L'historique de l'application note le périmètre et le nombre, pas les mots.

## Envoyer les documents

| Document | Contenu |
| --- | --- |
| PDF global | Toutes les affectations dans un seul document : sommaire cliquable, grille « qui tient quel stand chaque jour », puis le détail journée par journée, stand par stand et animateur par animateur, sièges vides signalés |
| PDF individuel | Le planning d'un animateur, ou de tous en une archive : ses journées sur une frise, le détail de chaque jour, ses coéquipiers et ses lieux ; les journées sans affectation y figurent comme jours de repos |
| Feuille recto-verso | Le même planning sur une feuille A4 paysage : calendrier au recto, coéquipiers et lieux au verso. L'animateur choisit son format depuis son espace, vous depuis l'écran de diffusion |
| QR code | Les deux PDF individuels portent un QR code vers l'espace personnel |
| Fichier ICS | Le planning individuel, importable dans Google Calendar, Apple Calendar ou Outlook |
| Abonnement au calendrier | Une adresse d'abonnement permanente, donnée une fois à son agenda, qui se met à jour à chaque republication. Elle est personnelle, et l'animateur la remplace en un clic si elle a fuité |

L'affichage mural du jour se crée et se révoque dans Paramètres : [Suivre le jour J](suivre-le-jour-j.md#afficher-la-journée-sur-un-téléviseur).
