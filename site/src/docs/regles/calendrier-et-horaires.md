# Construire le calendrier et les horaires

> **En bref**
>
> - Vous posez les créneaux de l'édition et vous réglez quand chaque stand est ouvert.
> - Sur quel écran : *Calendrier* (entrée *Préparer* du menu) ; les horaires d'un stand sur sa fiche.
> - À avoir fait avant : créer les stands, dont le générateur peut lire les horaires.

Vous posez les créneaux de l'édition (les vacations que le calcul remplira) et vous réglez quand chaque stand est ouvert. Le calendrier se tient sur la page *Calendrier* (entrée *Préparer* du menu), les horaires d'un stand sur sa fiche. Une **vacation** est une tranche de travail réelle : il n'y a pas d'autre sorte de créneau.

## Poser les créneaux : le générateur et les créneaux à la main

![L'écran Calendrier](/images/fr/docs/calendrier.webp "Le Calendrier : les journées types et les dates où elles s'appliquent")

La grille se produit par un **générateur** unique, le menu *Générer des créneaux*, à partir de l'une de trois sources :

| Source | Ce qu'elle écrit |
| --- | --- |
| *Depuis les gabarits* | les vacations de chaque gabarit sur les dates qui lui sont affectées |
| *Depuis les horaires des stands* | une coupure à chaque heure où un stand ouvre ou ferme, un créneau sur chaque tranche ouverte ; ajouté à la grille ou à sa place |
| *Depuis un motif récurrent* | des fenêtres répétées sur des jours choisis, ajoutées à la grille |

Le geste est le même quelle que soit la source : un **aperçu** chiffré qui n'écrit rien et dit ce que vaudrait la grille obtenue, puis l'**application**. Un **gabarit** est la journée type d'avant la 4.0 : les vacations d'une sorte de journée, posées sur des dates de l'édition.

1. Ouvrez *Calendrier* et définissez vos gabarits (« semaine », « samedi »…).
2. Posez-les sur les dates de l'édition.
3. Lisez l'aperçu : le gabarit s'applique par différence, sans rien détruire.
4. Appliquez.

Retirer une date du calendrier d'un gabarit ne supprime pas ses créneaux : ils restent, la date n'est plus gouvernée. Les gabarits peuvent aussi se reconnaître dans une grille déjà écrite (menu *Générer des créneaux*). Un créneau isolé s'ajoute ou se modifie à la main, dans la liste. La page décrit la grille en place et affiche son contrôle de cohérence en bandeau, relu à chaque visite et après chaque écriture ; chaque créneau compte les stands ouverts et les sièges qu'il porte.

## Régler les horaires d'ouverture des stands

Les horaires d'un stand se règlent sur sa fiche (*Stands*, puis son nom), et nulle part ailleurs : il n'y a plus de grille stand × créneau.

- Son **modèle récurrent**, en haut, dit son régime normal (« chaque samedi et dimanche de 10 h à 18 h, effectif 2 ») ; enregistré, il est posé en plages sur les jours de l'événement.
- Ses **plages datées**, en dessous, sont ce que le calcul lit : une ligne par ouverture ou fermeture, marquée *modèle* ou *saisie* (ajoutée à la main). Vous en ajoutez une, vous retirez une plage ou tout un jour, et une plage posée par le modèle puis retirée à la main ne revient pas tant que le modèle ne change pas. Un jour sans plage, le stand est ouvert toute la journée.
- La fiche dit combien de jours ouverts et de sièges le stand porte, avant tout calcul. Un stand jamais ouvert ou une fenêtre hors de tout créneau se compte sur l'accueil et dans le contrôle du calendrier.
- Si quelqu'un a modifié le stand entre-temps, l'enregistrement du modèle propose d'actualiser ou d'écraser en connaissance de cause.

Un arrêté ou une canicule qui ferme des stands se pose par une consigne, pas en retouchant la grille : [Appliquer une consigne de l'autorité](appliquer-une-consigne.md).
