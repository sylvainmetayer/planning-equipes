# Consulter le planning

> **En bref**
>
> - Vous lisez le planning calculé par jour, par stand, par personne ou sur la carte.
> - Sur quel écran : *Planning* (entrée du menu), avec ses vues *Jour*, *Stand*, *Personne* et *Carte*.
> - À avoir fait avant : avoir calculé ou importé un planning.

Vous lisez le planning calculé par jour, par stand, par personne ou sur la carte, et vous trouvez l'information dont vous avez besoin : qui est où, ce qui manque, ce que chacun a reçu. Tout passe par une seule page, *Planning* (entrée du menu), et tout est porté par l'adresse : une vue, un filtre se partagent par le lien (`?vue=jour|stand|personne|carte`).

## Se repérer dans la page

- Le jour se choisit sur un mini-mois dépliable dont chaque case dit ses sièges vides, sa relecture, son verrou et sa consigne. « Aujourd'hui » est la date du serveur : pendant l'événement, le Planning s'ouvre sur ce jour, sinon sur le premier, et la date reste écrite dans l'adresse. Les liens vers les problèmes du Diagnostic et vers Diffuser emportent le jour affiché ; dans Problèmes, une pastille « Jour : … » le dit et s'enlève d'un clic.
- Quatre vues : **Jour**, **Stand**, **Personne**, **Carte**, avec les mêmes filtres (stand, animateur, lieu, typologie) d'une vue à l'autre ; saisissez deux lettres pour chercher.
- Un compteur de relecture (sièges vides et pauses sans relais) mène aux problèmes du Diagnostic. La consigne du jour tient en une ligne.
- En tête, l'état de la publication : « n personne(s) à prévenir » quand le plan enregistré a changé depuis la dernière publication (le chiffre de *Diffuser*), « Jamais publié » avant la première ; rien quand le plan en place est celui qui est publié. « Publier » mène à *Diffuser*, où l'envoi se confirme ; rien ne part depuis le Planning.
- « Imprimer » met la journée entière sur papier. Le menu « Plus » mène au lien de l'affichage mural (« Afficher sur la TV »), pose une consigne sur la journée, ouvre les repas et pauses du jour affiché et actualise. « Légende » déplie ce que disent les couleurs et les touches du clavier.

![Le rail d'une journée](/images/fr/rail.webp "Le rail : une ligne par animateur")

## Jour

La vue **Jour** se lit en deux modes : le **rail**, ouvert par défaut, et le **tableau** (`vue=jour&mode=tableau` dans l'adresse), ouvert par défaut sur un téléphone, où les filtres se replient derrière « Filtrer ». La barre de relecture et l'état de la journée restent là dans les deux modes ([Relire et figer une journée](relire-et-figer-une-journee.md)).

- **Tableau** : un stand par ligne avec son lieu, un créneau par colonne, un nom par étiquette ; sièges vides en rouge, stand fermé en gris. Chaque nom et chaque siège vide ouvre le panneau du siège pour corriger à la main ; au clavier, le tableau est un seul arrêt de tabulation, les flèches le parcourent et Entrée ouvre.
- **Rail** : la même journée vue par personne, une ligne par animateur, ses vacations placées dans le temps, les pauses légales posées dessus (en rouge sans relais) et des lignes vides pour qui reste mobilisable. Chaque vacation ouvre le panneau du siège, d'où « Vers un autre siège… » la confie à une autre personne ou l'échange avec la sienne.
- **À pourvoir** : dans les deux modes, une ligne épinglée sous les heures liste les sièges vides du jour, chacun à son horaire avec son stand, et reste visible quand les lignes défilent. Un clic ouvre le panneau du siège, qui cherche qui peut le tenir. Elle suit les filtres Stand et Animateur, et disparaît quand tout est pourvu.
- **Pourvus / besoin** : en pied du rail, heure par heure, les sièges tenus sur les sièges ouverts au plus fort de l'heure, ceux que compte le besoin en animateurs ; une case où il manque du monde est en rouge, marquée d'un triangle. La ligne suit le filtre Stand et ignore le filtre Animateur.

## Stand

![Le planning vu par stand](/images/fr/docs/vue-stand.webp "La vue Stand : qui tient chaque stand, jour par jour")

Une ligne par stand, une colonne par journée (la semaine du jour choisi, ce jour seul, ou tout l'événement en couleur seule). Chaque case montre les personnes qui tiennent les sièges, ou leurs compteurs (2/2), colorée selon sa couverture (pourvue, partielle, vide) ; un stand fermé ce jour-là se distingue d'un stand vide. À droite, les sièges à pourvoir et pourvus, la part des heures-sièges tenue et les heures ; en pied, les totaux de chaque journée.

Second rendu, la **répartition des heures** : un rectangle par stand, d'autant plus grand que le stand demande d'heures-sièges, coloré selon la part tenue (rayé sous 80 %), que l'on regroupe par lieu ou par typologie et que l'on restreint à une semaine ou à un jour. Un clic agrandit un groupe, un second ouvre la journée du stand.

## Personne

![Le planning par personne](/images/fr/personne.webp "La semaine de chaque animateur, heures et soirées comprises")

Une ligne par animateur, une colonne par journée (comme dans la vue Stand). Chaque case montre les stands tenus sous leurs heures, colorée selon que la personne travaille, se repose ou était indisponible ; une soirée et une affectation posée sur une journée indisponible y sont marquées. Une case ouvre le panneau du siège ; le nom mène à la fiche et à son radar. Une **frise** dessine une barre par personne, ce qui tient un événement d'un mois sur un écran. Ce que chacun a reçu sur tout l'événement (heures, équité, paie) se lit dans *Diagnostic*, onglet *Charge* ([Lire la charge et les pauses](lire-la-charge-et-les-pauses.md)).

## Carte

La journée sur la carte des lieux, avec un curseur temporel. Chaque lieu est coloré selon que ses stands y sont ouverts et pourvus, ouverts avec des sièges vides, ou ouverts sans personne, et porte le nombre de personnes présentes à cette heure-là. Une grille lieu × tranche horaire (ou lieu × jour, au pic de chaque journée) dit combien de monde se trouve où, pour dimensionner l'encadrement et la logistique d'un lieu.

Le planning par typologie, les pauses et repas et la synthèse par personne ne sont plus sur cette page : ils sont dans les onglets *Besoin en animateurs*, *Repas et pauses* et *Charge* du Diagnostic. Ce qui a bougé depuis la dernière publication se lit dans *Diffuser*, onglet *Envoyer*, et ce que le dernier calcul a réécrit dans le résultat de l'onglet *Calculer*.
