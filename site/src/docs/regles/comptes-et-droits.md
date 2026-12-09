# Gérer les comptes et les droits

> **En bref**
>
> - Vous accordez un droit à un compte dans Paramètres, onglet *Comptes* : organisateur, lecteur, responsable de stand ou ressources humaines.
> - Chaque droit ouvre une partie précise de l'application, pour une édition ou pour toutes.
> - À faire avant : être administrateur, et savoir quelle édition le droit doit couvrir.

Vous donnez accès à l'application à d'autres personnes (un responsable de stand, une personne des ressources humaines), vous contrôlez ce qu'elles voient, et vous retrouvez qui a fait quoi.

## Qui se connecte et comment

| Mode | Pour qui | Comment |
| --- | --- | --- |
| Compte nominatif | Organisateurs, lecteurs, responsables de stand, ressources humaines | Invitation par e-mail (lien à usage unique) ; ensuite un mot de passe, puis un code reçu par e-mail |
| Connexion par votre fournisseur d'identité | Les équipes qui ont un annuaire d'identités | La personne se connecte chez son fournisseur, qui assure le second facteur |
| Mot de passe de l'administrateur de l'instance | Le premier administrateur, et le dépannage | Un mot de passe partagé, sans second facteur ; derrière un fournisseur d'identité, il est fermé tant que l'hébergeur ne le rouvre pas |

Les comptes se gèrent dans Paramètres, onglet *Comptes*. Les animateurs, eux, n'ont pas de compte : leur espace s'ouvre par leur lien ([L'espace des animateurs](espace-animateur.md)). Un mot de passe oublié, une invitation expirée, un second facteur perdu : [Retrouver l'accès à son compte](mot-de-passe-oublie.md).

![Paramètres, onglet Comptes : la liste des comptes et de leurs droits](/images/fr/docs/comptes.webp "Les comptes de l'administration et leurs droits")

### Choisir une application d'authentification

Tout compte nominatif, quels que soient ses droits, peut remplacer le code reçu par e-mail par une application d'authentification.

1. Ouvrez *Mon compte* (un compte qui n'a que le droit RH ou celui de responsable de stand y arrive par le lien *Mon compte* de sa page).
2. Choisissez « Activer le second facteur » et scannez le code avec l'application.
3. Saisissez le code qu'elle affiche, puis notez vos codes de secours.

Cela ne donne accès à rien d'autre. Le détail (codes de secours, reconnexion récente) est dans [Créer les comptes de l'administration](../installer/comptes-locaux.md#le-second-facteur-par-application).

## Donner accès à un organisateur

Le droit **organisateur** prépare, calcule et publie le planning des éditions que vous nommez, et rien des réglages de l'instance (comptes, sauvegardes, hébergement), qui restent aux administrateurs. Au moment d'accorder le droit, choisissez *une* édition, ou *Toutes les éditions* : par défaut, le formulaire propose celle dans laquelle vous travaillez.

## Donner accès à un lecteur

Le droit **lecteur** donne la même vue qu'un organisateur, en lecture seule : il consulte les écrans et les rapports de l'édition, sans rien modifier ni lancer de calcul. Il porte sur *une* seule édition, celle dans laquelle vous travaillez au moment d'accorder le droit : le formulaire l'écrit sous le rôle choisi (« Édition : … »).

À l'écran, un lecteur ne voit aucune commande qu'il ne pourrait pas utiliser :

- les commandes qui modifient, calculent ou téléchargent un tableur sont masquées, dans les pages, les menus et les fenêtres ; un bandeau sous la barre du haut le rappelle ;
- les réglages, les niveaux des règles et la grille des compétences s'affichent sans pouvoir être changés ;
- les liens d'accès personnels des animateurs lui restent masqués (« Non communiqué en lecture seule ») ;
- *Fichiers* lui rappelle que les fichiers bruts restent aux organisateurs ; les PDF du planning se téléchargent dans *Diffuser › Documents* ;
- s'il a aussi le droit RH, l'export du rapport de conformité lui reste ouvert.

## Donner accès à un responsable de stand

Le **responsable de stand** voit, en lecture seule, les horaires et les sièges à pourvoir de son stand : le planning **publié**, de l'édition active seulement. Il ne voit jamais de coordonnées ni d'âge.

1. Ouvrez Paramètres, onglet *Comptes*.
2. Accordez le droit de responsable de stand au compte, pour une édition et pour les stands qu'il doit voir.
3. Lisez, sous le rôle choisi, l'édition sur laquelle porte le droit : elle suit celle dans laquelle vous travaillez.
4. Réglez les noms : un réglage par défaut de l'édition et une exception par stand, chacun avec une date d'ouverture facultative. Tant que vous ne le décidez pas, les prénoms et noms ne s'affichent pas ; les sièges vides restent sans nom.

![L'écran Mon stand d'un responsable de stand](/images/fr/docs/responsable.webp "Ce que voit un responsable de stand : son stand, ses créneaux, ses places vides")

Ce qu'il trouve dans son écran « Mon stand » :

- le jour en cours : la vacation en cours, la suivante, les sièges à pourvoir ; un onglet par stand quand il en a plusieurs ;
- une affichette à imprimer : celle du jour (aujourd'hui par défaut), sur une page, lisible à deux mètres, ou celle de tout l'événement. Elle reste en français, quelle que soit la langue de l'écran : elle est faite pour être affichée sur un stand en France ;
- le numéro et l'adresse de l'organisation (Paramètres, onglet *Édition*), en liens à toucher pour dire qu'il manque quelqu'un ;
- sur la vacation en cours, le bouton « Signaler un manque » : un seul geste, sans nom ni texte à saisir, qui ne change rien au planning. Le signalement apparaît sur *Aujourd'hui*, dans « Empêchements signalés » et dans ses compteurs ; vous voyez qui tient les sièges de ce stand comme d'habitude, et vous le classez une fois lu.

### Inviter beaucoup de responsables d'un coup

Pour vingt ou trente stands, collez la liste plutôt que de répéter les gestes.

1. En bas de l'onglet *Comptes*, ouvrez « Inviter des responsables de stand en lot ».
2. Collez une personne par ligne : l'adresse, un point-virgule (ou une tabulation, si vous collez depuis un tableur), puis les stands de l'édition en cours désignés par leur nom et séparés par des virgules.
3. Lisez l'*Aperçu* : il dit, ligne par ligne, le compte à créer, le droit à accorder et l'invitation à envoyer. Rien n'est écrit ni envoyé à ce stade.
4. Cliquez sur « Confirmer et envoyer ».

À savoir :

- une ligne est refusée, avec sa raison, si l'adresse est invalide, le stand inconnu, l'adresse déjà présente plus haut ou le compte désactivé ;
- une adresse qui a déjà un compte reçoit le droit sans que le compte soit recréé ; si elle est déjà responsable de stand de l'édition, ses nouveaux stands s'ajoutent à ceux qu'elle a déjà, et une ligne dont tous les stands sont déjà accordés est signalée « rien à faire » ;
- l'invitation ne part que si le compte n'a pas encore choisi son mot de passe ;
- chaque compte, chaque droit et chaque invitation laisse sa ligne dans l'historique, comme à la main ; l'instance de démonstration refuse le lot.

### Les e-mails au responsable de stand

Il peut recevoir deux messages, que vous activez stand par stand dans Paramètres, onglet *Édition*, carte « Mails aux responsables de stand ». Rien ne part tant que ce n'est pas fait.

- **Le résumé de son stand**, la veille, au moment du rappel de la veille, et seulement s'il y a quelque chose le lendemain.
- **Une alerte** quand une publication change une place de son stand : une seule par publication, rien si la place est libérée puis reprise dans la même publication.

Les noms n'y figurent que si le réglage des noms ci-dessus les autorise à cet instant, jamais pour une place vide. Seule l'édition active envoie. Un envoi qui échoue laisse un message d'alerte sur l'accueil, sans empêcher les autres.

## Donner accès à une personne des ressources humaines

Le droit **RH** donne accès au **rapport de conformité** d'une édition, et à rien d'autre.

1. Ouvrez Paramètres, onglet *Comptes*.
2. Accordez le droit RH au compte, pour l'édition concernée.
3. La personne se connecte : elle arrive directement sur sa page *Conformité RH*.

Les administrateurs ont accès au même rapport, et chaque consultation et chaque export est inscrit au journal. Ce que le rapport contient et comment le lire : [Lire le rapport de conformité](rapport-de-conformite.md).

## Lire l'historique des actions

L'**historique** (Paramètres, onglet *Historique*, derrière « Réglages avancés ») garde ce qui a été fait dans l'édition et par qui : chaque écriture, chaque export, chaque envoi, qu'il vienne d'un écran, d'un assistant ou d'une tâche de nuit, avec les champs qu'une modification a réellement changés. Aucun nom n'y est conservé (les identités sont retrouvées à l'affichage) et les lignes trop anciennes sortent d'elles-mêmes.

![L'historique des actions, filtré par auteur](/images/fr/docs/historique-auteur.webp "L'historique filtré sur un auteur")

La présentation *Par fiche* regroupe ces modifications de données : une ligne par fiche touchée sur la période, avec le nombre de modifications, la date de la dernière et les champs concernés, jamais leurs valeurs (une fiche supprimée depuis ne porte plus de nom). Elle s'ouvre depuis le compteur de modifications de l'onglet *Calculer* ([Calculer le planning](calculer-planning.md)), depuis la ligne « À traiter » de l'accueil, et depuis la comparaison de deux versions, qui y emmène sur la période entre leurs deux captures. Quand la période commence avant ce que l'historique conserve, ou n'a pas de début, la liste le signale : elle peut être incomplète.

Un onglet *Connexions*, le même quelle que soit l'édition, liste chaque connexion à l'administration, chaque échec et chaque adresse verrouillée après trop d'échecs, avec l'heure et l'adresse, jamais ce qui a été saisi.
