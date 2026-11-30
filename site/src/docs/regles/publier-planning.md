# Publier le planning

Vous envoyez à chaque animateur son planning, vous voyez qui l'a reçu et confirmé, et vous relancez ceux qui ne répondent pas.

![L'écran Diffuser](/images/fr/diffuser.webp "L'écran Diffuser : qui a reçu quelle version")

Prérequis : l'édition doit être **l'édition active** ([Enchaîner les éditions](enchainer-les-editions.md#activer-une-édition)), et le serveur de messagerie doit être configuré par l'hébergeur. Tout se passe dans *Diffuser le planning* (entrée *Diffuser* du menu), onglets *Envoyer* et *Documents*.

## Publier et prévenir

La publication envoie leur planning et le lien de leur espace aux seules personnes dont l'emploi du temps a changé, en leur disant ce qui change. Une vacation qui disparaît de la grille après coup se dit « retirée » au lieu de s'effacer en silence de leur espace.

**Relire avant d'envoyer.** Avant de publier, une ligne par personne à prévenir dit ce qui change pour elle et sa dernière confirmation ; vous pouvez trier par ampleur, replier les changements mineurs et exporter le détail en CSV. Le panneau dit aussi combien de journées non relues partiraient. Toutes les personnes de la liste reçoivent leur planning, on ne peut plus en retirer une : pour appeler quelqu'un d'abord, faites-le avant de publier.

**Prévenir seulement quelques personnes.** Après un échange accepté ou un remplacement le jour J, « Prévenir les N personnes » publie pour elles seules ; les autres restent à prévenir à la publication suivante.

## Suivre qui a reçu quelle version

Sur l'écran Diffuser, une table permanente couvre toute l'édition : pour chacun, la version reçue, l'état de l'envoi (envoyé, échec avec sa cause, sans e-mail, différé), le rappel de la veille, la relance et l'accusé de réception. Chaque ligne offre « Renvoyer son planning » et « Relancer » ; des filtres existent par état et par jour. Un envoi en échec se voit et empêche l'accueil de dire « à jour ».

Une seule publication à la fois par édition : si quelqu'un d'autre publie au même moment, votre demande est refusée avec l'heure de départ (« Publication en cours depuis 14 h 02 »). Pendant l'envoi, la barre indique « 63 / 150 envoyés » ; vous pouvez quitter l'écran, l'envoi continue, et la barre réapparaît à votre retour. Chaque personne est inscrite au registre dès que son mail est parti : une publication interrompue ne laisse que les personnes déjà servies, et la suivante n'écrit qu'aux autres. « Relancer les N silencieux » demande confirmation avec le nombre de personnes, puis affiche son bilan près du bouton.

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

La veille au soir, chacun reçoit la liste de ses postes du lendemain ; les silencieux sont relancés une fois, sauf si vous l'avez déjà fait à la main ; les demandes d'échange qui dorment remontent à l'organisation. Rien ne part d'une édition qui ne l'a pas explicitement demandé, et personne ne reçoit deux fois le même message.

## Envoyer les documents

| Document | Contenu |
| --- | --- |
| PDF global | Toutes les affectations dans un seul document : sommaire cliquable, grille « qui tient quel stand chaque jour », puis le détail journée par journée, stand par stand et animateur par animateur, places vides signalées |
| PDF individuel | Le planning d'un animateur, ou de tous en une archive : ses journées sur une frise, le détail de chaque jour, ses coéquipiers et ses lieux ; les journées sans affectation y figurent comme jours de repos |
| Feuille recto-verso | Le même planning sur une feuille A4 paysage : calendrier au recto, coéquipiers et lieux au verso. L'animateur choisit son format depuis son espace, vous depuis l'écran de diffusion |
| QR code | Les deux PDF individuels portent un QR code vers l'espace personnel |
| Fichier ICS | Le planning individuel, importable dans Google Calendar, Apple Calendar ou Outlook |
| Abonnement au calendrier | Une adresse d'abonnement permanente, donnée une fois à son agenda, qui se met à jour à chaque republication. Elle est personnelle, et l'animateur la remplace en un clic si elle a fuité |

L'affichage mural du jour se crée et se révoque dans Paramètres : [Suivre le jour J](suivre-le-jour-j.md#afficher-la-journée-sur-un-téléviseur).
