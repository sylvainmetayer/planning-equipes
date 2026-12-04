# Périmètre de l'application

Ce que Planning Équipes fait, ce qu'il ne fait pas, et ce que la 6.0 en a
retiré. À lire avant de proposer une fonctionnalité : une idée hors périmètre
se renvoie vers un outil qui existe déjà, elle ne se construit pas ici.

## Pour qui, et jusqu'où

- **Pour qui** : tout événement qui place une équipe sur des stands pendant
  quelques jours (festival, salon, convention, tournoi). Un besoin fréquent chez
  ces organisateurs peut entrer même si un seul événement ne s'en sert pas.
- **Jusqu'où** : de la description de l'événement au jour J inclus. Décrire
  les stands, les créneaux et l'équipe ; calculer un planning qui respecte les
  règles ; le relire et le corriger ; l'envoyer à chacun ; le tenir pendant
  l'événement (échanges, absents, consignes, salle de contrôle). Ce qui vient
  après le dernier créneau est accessoire.

## Le critère d'entrée

Une fonctionnalité entre si elle aide à **décrire, calculer, corriger, diffuser
ou tenir le planning jusqu'au jour J**, pour un événement à stands. Sinon, on
renvoie vers un outil existant, relié au mieux par un webhook, un export ou
l'API.

Quand une entrée est acceptée, on regarde si elle peut remplacer ou simplifier
quelque chose d'existant. C'est une question à se poser, pas une condition.

## Ce que l'application fait

Quatre statuts. **Cœur** : dans le fil qui va de la préparation au jour J.
**Accessoire** : utile, mais hors de ce fil ; on ne le fait pas grandir sans
raison. **Gelé** : gardé tel quel, corrigé s'il casse, jamais étendu.
**Socle** : ce qu'il faut pour héberger l'application et l'ouvrir à plusieurs
personnes. Ce qui est parti est listé plus bas.

| Bloc | Ce qu'il couvre | Statut |
| --- | --- | --- |
| Préparer | Stands, typologies, lieux, calendrier des créneaux et horaires, animateurs, compétences, disponibilités | Cœur |
| Collecte des disponibilités | Chaque animateur déclare ses jours d'absence, l'organisateur valide | Cœur |
| Fichiers | Import et export d'un scénario, import des animateurs par CSV, exemples, vérification d'un fichier | Cœur |
| Calcul | Le calcul du planning, ses règles, les seuils légaux, les ajustements, les verrous | Cœur |
| Planning | Les vues par jour, par stand, par personne et sur la carte, la retouche à la main, la relecture des journées, les versions du plan | Cœur |
| Diagnostic | Problèmes, besoin en animateurs, risques, charge, repas et pauses, rapport de conformité | Cœur |
| Diffusion | Publication, PDF, calendrier ICS, confirmations, rappels automatiques | Cœur |
| Espace des animateurs | La page de chacun, ouverte par un lien et un code | Cœur |
| Échanges | La foire où les animateurs se proposent des échanges de créneaux | Cœur |
| Jour J | L'écran Aujourd'hui, l'affichage mural, les consignes d'une autorité, le responsable de stand, l'alerte météo | Cœur |
| Covoiturage | Les places en voiture proposées ou cherchées entre animateurs | Accessoire |
| Notifications push | Les notifications de l'espace sur téléphone, expérimentales : ni nouveau type de notification, ni réglage en plus | Gelé |
| Bilan | Indicateurs des calculs gardés d'une édition à l'autre, statistiques des échanges, archive de fin d'événement | Accessoire |
| Ouvertures | Webhooks, assistant IA (MCP), clés d'API nommées | Accessoire |
| Éditions | Plusieurs éditions, leur phase, la copie d'une édition vers la suivante | Socle |
| Comptes et droits | Comptes, rôles, connexion par fournisseur, second facteur, historique des actions et des connexions | Socle |
| Exploitation | Sauvegarde nocturne, instance publique et instance de démonstration, calcul sur une autre machine, débogage | Socle |

Le covoiturage est gardé en connaissance de cause : il touche à la logistique,
qui est hors périmètre, et ne fait donc pas précédent pour elle.

## Ce que l'application ne fait pas

| Sujet | Ce qui reste dehors | À la place |
| --- | --- | --- |
| Recrutement et inscription | Formulaire de candidature, sélection, contrats | L'équipe arrive constituée ; elle s'importe par CSV |
| Paie | Salaires, bulletins, déclarations | L'export des heures, à donner au logiciel de paie |
| Pointage de présence | Badgeuse, QR code à l'arrivée, émargement | L'organisateur déclare les absences à la main |
| Messagerie | Discussion entre animateurs ou avec l'organisateur | Les e-mails automatiques ; un webhook vers l'outil de discussion de l'équipe |
| SMS et messageries instantanées | SMS, WhatsApp, Signal, Telegram vers les animateurs | E-mail et push seulement ; un webhook vers son propre outil |
| Planning à l'année | Roulements sans début ni fin (boutique, association) | Un outil de planning récurrent |
| Application mobile native | Une application sur les magasins Apple et Google | L'espace des animateurs est une page web |
| Service multi-clients | Abonnements, facturation, plusieurs organisations dans une instance | Une instance par organisation ; la démo publique est une vitrine |
| Logistique | Matériel, stocks, repas commandés, hébergement, billetterie, budget | Seules les personnes et leurs horaires sont gérés |

## Frontières tranchées

- **Droit du travail** : les règles légales suivent le droit français et leurs
  seuils se règlent. Une règle propre à un autre droit peut entrer si un
  organisateur la demande.
- **Canaux** : l'application joint les animateurs par e-mail et par
  notification push, rien d'autre.
- **Taille** : au-delà de 15 millions de couples siège × animateur, une édition
  ne se calcule pas : le calcul échoue, sans repli, depuis que la 6.0 a retiré
  le choix de l'ancien moteur. C'est très au-dessus d'un événement à stands de
  quelques jours.

## Retirés en 6.0

Ces quatre fonctionnalités sont parties à la 6.0, sans version d'annonce ; le
guide « Passer de la 5.x à la 6.0 » dit ce qu'un exploitant doit faire. Ne pas
les reproposer. Tout le reste a été passé en revue le 3 décembre 2026 et reste.

| Fonctionnalité | Ce qui est parti | Ce qui reste |
| --- | --- | --- |
| Message à l'équipe | L'onglet d'envoi, ses routes, les deux outils de l'assistant IA et les messages déjà envoyés : un e-mail libre à l'équipe est de la messagerie, hors périmètre | Les e-mails automatiques (planning, rappels, relances) ; l'organisateur écrit à son équipe par sa propre messagerie |
| Réalisé contre prévu | La comparaison entre le planning publié et ce qui s'est tenu, les mesures conservées, et ce qui s'en nourrissait : le bilan de l'archive, la marge d'absence proposée dans le besoin, le taux prérempli de la simulation de désistements | L'écran Mesures d'édition, avec les indicateurs des calculs ; le reste de l'archive |
| Comparer deux éditions | L'écran qui mettait deux éditions côte à côte, ses routes et son outil | Comparer deux versions du plan, y compris d'une édition à l'autre |
| Choix de l'ancien moteur de calcul | La possibilité de calculer avec Timefold à la place du moteur direct, et avec elle la résolution en deux étapes d'un plan publié | Timefold comme arbitre qui revérifie chaque plan, et les résolutions jusqu'à la faisabilité |
