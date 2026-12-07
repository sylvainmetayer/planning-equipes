# Appliquer une consigne de l'autorité

> **En bref**
>
> - Vous fermez des stands sur quelques dates pour tout l'événement, sans rien détruire dans la grille, et vous levez la consigne de la même façon.
> - Sur quel écran : *Règles du planning*, onglet *Consignes*.
> - À avoir fait avant : connaître la bande horaire et les dates à venir que l'arrêté ou l'alerte vise.

Un arrêté ferme des stands à certaines heures sur quelques jours : vous le posez en une fois sur tout l'événement, sans rien détruire dans la grille, et vous le levez de la même façon. Une **consigne** est une fermeture imposée de l'extérieur (arrêté préfectoral, canicule) appliquée à tous les stands pour quelques dates ; elle se gère dans *Règles du planning*, onglet *Consignes*. Les épreuves en plein air sont les premières concernées : [quand l'autorité ou la météo s'en mêlent](/planning-evenement-sportif/).

## Poser une consigne

1. Ouvrez *Règles du planning*, onglet *Consignes*, et choisissez la bande horaire et les dates à venir.
2. Relisez la proposition : l'application coche les stands qui perdent des heures, et vous pouvez les rouvrir sur des fenêtres de **compensation** (le soir, le matin).
3. Lisez l'**aperçu chiffré** qui précède chaque pose, prolongation ou levée.
4. Appliquez, puis relancez le calcul : une correction partielle est proposée sur place.

![Les consignes d'une édition](/images/fr/docs/consignes.webp "Les consignes posées sur une édition")

La consigne ne détruit rien de la grille : les vacations fermées perdent leurs sièges, et les seuls créneaux ajoutés sont ceux que les réouvertures exigent. Des raccourcis existent : « fermer des stands demain » sur l'onglet *Calculer* et sur l'écran Aujourd'hui, et un **préréglage nommé** (« Plan canicule ») qui rend chaque vague identique au geste près. Le courriel, l'espace et le PDF des animateurs disent « horaires modifiés » avec le motif ; une publication fait le reste ([Publier le planning](publier-planning.md)).

Pour changer plusieurs journées à la fois, cochez-les dans le tableau puis choisissez **Modifier la sélection** : la bande, le motif ou le préréglage saisis s'appliquent à toutes, un champ laissé vide garde ce que chaque journée porte. L'aperçu donne l'effet jour par jour, et tout est enregistré ou rien.

## Lever une consigne

La levée rend leurs heures aux titulaires des sièges fermés et se prévisualise comme une pose. Une journée passée garde pour toujours la consigne qui l'a gouvernée. La consigne s'inscrit dans les horaires de chaque stand, sur sa date, marquée « Consigne d'édition » ; la lever retire exactement ces horaires-là, et un horaire que vous avez modifié à la main entre-temps devient un horaire du stand et reste.

## Partir d'une alerte météo

Chaque matin, l'application lit la prévision d'Open-Meteo pour les lieux de l'événement. Quand la chaleur, les rafales ou l'orage franchissent les seuils de l'édition, elle prévient l'organisation (accueil, e-mail, webhook) en suggérant le préréglage de consigne prévu pour ce phénomène. « Préparer la consigne » ouvre le formulaire déjà rempli sur la bonne date : rien ne s'applique sans votre relecture. Une même prévision ne sonne qu'une fois, et de nouveau seulement si elle s'aggrave. L'alerte s'allume et se règle par édition, dans Paramètres, onglet *Édition* (seuils par phénomène, préréglage suggéré), si l'hébergeur ne l'a pas coupée pour l'instance ([Autoriser les webhooks et l'alerte météo](../installer/appels-sortants.md)). Les autres réglages de cet onglet : [Régler l'édition](regler-l-edition.md).
