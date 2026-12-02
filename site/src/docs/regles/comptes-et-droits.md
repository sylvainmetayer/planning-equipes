# Gérer les comptes et les droits

Vous donnez accès à l'application à d'autres personnes (un responsable de stand, une personne des ressources humaines), vous contrôlez ce qu'elles voient, et vous retrouvez qui a fait quoi.

## Qui se connecte et comment

La connexion se fait au choix par un **mot de passe** d'administrateur, par des **comptes nominatifs** invités par e-mail (lien à usage unique, code reçu par e-mail en seconde étape, ou application d'authentification si le compte la choisit dans *Mon compte*, quels que soient ses droits : un compte qui n'a que le droit RH ou celui de responsable de stand y accède par le lien *Mon compte* de sa page, et n'y gagne l'accès à rien d'autre) ou par la connexion déléguée au portail d'accès de l'hébergeur. Les comptes se gèrent dans Paramètres, onglet *Comptes* ; les espaces animateurs restent joignables par leur lien ([L'espace des animateurs](espace-animateur.md)).

![Paramètres, onglet Comptes : la liste des comptes et de leurs droits](/images/fr/docs/comptes.webp "Les comptes de l'administration et leurs droits")

## Donner accès à un organisateur

Le droit **organisateur** prépare, calcule et publie le planning des éditions que vous nommez, et rien des réglages de l'instance (comptes, sauvegardes, hébergement), qui restent aux administrateurs. Au moment d'accorder le droit, choisissez *une* édition, ou *Toutes les éditions* : par défaut, le formulaire propose celle dans laquelle vous travaillez.

## Donner accès à un lecteur

Le droit **lecteur** donne la même vue qu'un organisateur, en lecture seule : il consulte les écrans et les rapports de l'édition, sans rien modifier ni lancer de calcul. Il porte sur *une* seule édition, celle dans laquelle vous travaillez au moment d'accorder le droit : le formulaire l'écrit sous le rôle choisi (« Édition : … »), avec une phrase qui dit ce que le rôle ouvre. Les liens d'accès personnels des animateurs lui restent masqués (« Non communiqué en lecture seule »).

À l'écran, un lecteur ne voit aucune commande qu'il ne pourrait pas utiliser : celles qui modifient, calculent ou téléchargent un tableur sont masquées, dans les pages comme dans les menus et les fenêtres, et un bandeau sous la barre du haut le rappelle. Les réglages, les niveaux des règles et la grille des compétences s'affichent sans pouvoir être changés. *Fichiers* lui rappelle que les fichiers bruts restent aux organisateurs ; les PDF du planning se téléchargent dans *Diffuser › Documents*. S'il a aussi le droit RH, l'export du rapport de conformité lui reste ouvert.

## Donner accès à un responsable de stand

Le **responsable de stand** voit, en lecture seule, les horaires et les sièges à pourvoir de son stand : le planning **publié**, de l'édition active seulement. Il dispose d'un écran à lui (« Mon stand »), qui s'ouvre sur le jour en cours (la vacation en cours, la suivante, les sièges à pourvoir), avec un onglet par stand quand il en a plusieurs, et d'une affichette à imprimer : celle du jour (aujourd'hui par défaut), sur une page, lisible à deux mètres, ou celle de tout l'événement. L'affichette reste en français, quelle que soit la langue de l'écran : elle est faite pour être affichée sur un stand en France. Un numéro et une adresse de l'organisation, ceux de Paramètres, onglet *Édition*, y sont proposés en liens à toucher pour dire qu'il manque quelqu'un. Sur la vacation en cours, le bouton « Signaler un manque » prévient aussi l'organisation sans qu'il ait à appeler : un seul geste, sans nom ni texte à saisir, et sans rien changer au planning. Le signalement apparaît sur l'écran *Aujourd'hui*, dans « Empêchements signalés » et dans ses compteurs ; vous voyez qui tient les sièges de ce stand comme d'habitude, et vous le classez une fois lu.

![L'écran Mon stand d'un responsable de stand](/images/fr/docs/responsable.webp "Ce que voit un responsable de stand : son stand, ses créneaux, ses places vides")

1. Ouvrez Paramètres, onglet *Comptes*.
2. Accordez le droit de responsable de stand au compte, pour une édition et pour les stands qu'il doit voir.
3. Lisez, sous le rôle choisi, l'édition sur laquelle porte le droit : elle suit celle dans laquelle vous travaillez.
4. Réglez les noms : un réglage par défaut de l'édition et une exception par stand, chacun avec une date d'ouverture facultative. Tant que vous ne le décidez pas, les prénoms et noms ne s'affichent pas ; les sièges vides restent sans nom.

Pour vingt ou trente stands, collez la liste plutôt que de faire ces gestes un par un : en bas de l'onglet *Comptes*, « Inviter des responsables de stand en lot » attend une personne par ligne, l'adresse, un point-virgule (ou une tabulation, si vous collez depuis un tableur), puis les stands de l'édition en cours désignés par leur nom et séparés par des virgules. L'*Aperçu* dit, ligne par ligne, le compte à créer, le droit à accorder et l'invitation à envoyer, et refuse avec sa raison toute ligne dont l'adresse est invalide, le stand inconnu, l'adresse déjà présente plus haut ou le compte désactivé ; rien n'est écrit ni envoyé avant « Confirmer et envoyer ». Une adresse qui a déjà un compte reçoit le droit sans que le compte soit recréé ; si elle est déjà responsable de stand de l'édition, ses nouveaux stands s'ajoutent à ceux qu'elle a déjà (l'aperçu les nomme, et une ligne dont tous les stands sont déjà accordés est signalée « rien à faire »). L'invitation ne part que si le compte n'a pas encore choisi son mot de passe. Chaque compte, chaque droit et chaque invitation laisse sa ligne dans l'historique, comme à la main ; l'instance de démonstration refuse le lot.

Il ne voit jamais de coordonnées ni d'âge.

Par mail, il peut recevoir deux messages, que vous activez stand par stand dans Paramètres, onglet *Édition*, carte « Mails aux responsables de stand » (rien ne part tant que ce n'est pas fait) : le résumé de son stand la veille, au moment du rappel de la veille et seulement s'il y a quelque chose le lendemain, et une alerte quand une publication change une place de son stand (une seule par publication, rien si la place est libérée puis reprise dans la même publication). Les noms n'y figurent que si le réglage ci-dessus les autorise à cet instant, jamais pour une place vide ; seule l'édition active envoie. Un envoi qui échoue laisse un message d'alerte sur l'accueil, sans empêcher les autres.

## Donner accès à une personne des ressources humaines

Le droit **RH**, accordé dans Paramètres, onglet *Comptes*, donne accès au **rapport de conformité** d'une édition, et à rien d'autre ; les administrateurs y ont accès aussi, et chaque consultation et chaque export est inscrit au journal.

![La page Conformité RH vue par un compte ressources humaines](/images/fr/docs/rh.webp "Ce que voit une personne des ressources humaines")

Un compte RH s'ouvre directement sur sa page *Conformité RH*, hors de l'administration, sur l'édition active (l'édition choisie est dans l'adresse de la page) ; si le compte est aussi responsable de stand, un lien mène de l'une à l'autre ; un administrateur lit le même rapport dans *Diagnostic*, onglet *Conformité*. Il s'exporte en PDF ou en CSV et donne, pour l'inspection du travail, à partir du planning publié, par personne : les heures de travail effectif par semaine face au plafond qui s'applique (majeur ou mineur), les heures de dimanche, de jours fériés et de nuit, le repos le plus court observé, les écarts aux règles légales, et une section dédiée aux mineurs. Il ne change aucune règle du planning. Tant que rien n'est publié, la page le dit sans parler d'erreur, et les contacts d'urgence et représentants légaux restent disponibles : c'est avant la publication qu'on les complète (la liste montre les mineurs et les personnes qui ont déjà un contact). Ceux que saisissent les animateurs sont lisibles par les administrateurs et par le droit RH ([L'espace des animateurs](espace-animateur.md#contact-durgence-et-représentant-légal)).

![Diagnostic, onglet Conformité : le rapport par personne](/images/fr/docs/conformite.webp "Le rapport de conformité, onglet Conformité du Diagnostic")

## Lire l'historique des actions

L'**historique** (Paramètres, onglet *Historique*, derrière « Réglages avancés ») garde ce qui a été fait dans l'édition et par qui : chaque écriture, chaque export, chaque envoi, qu'il vienne d'un écran, d'un assistant ou d'une tâche de nuit, avec les champs qu'une modification a réellement changés. Aucun nom n'y est conservé (les identités sont retrouvées à l'affichage) et les lignes trop anciennes sortent d'elles-mêmes.

![L'historique des actions, filtré par auteur](/images/fr/docs/historique-auteur.webp "L'historique filtré sur un auteur")

Un onglet *Connexions*, le même quelle que soit l'édition, liste chaque connexion à l'administration, chaque échec et chaque adresse verrouillée après trop d'échecs, avec l'heure et l'adresse, jamais ce qui a été saisi.
