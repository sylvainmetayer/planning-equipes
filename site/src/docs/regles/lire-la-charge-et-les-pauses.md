# Lire la charge et les pauses

> **En bref**
>
> - Dans *Diagnostic*, l'onglet *Charge* donne une ligne par animateur ; l'onglet *Repas et pauses* donne la journée stand par stand.
> - Les deux lisent le planning enregistré, sans rien recalculer, et s'exportent en CSV.
> - À faire avant : avoir un plan calculé ou importé.

Vous lisez ce que chacun travaille (heures, soirées, week-ends) et où tombent les pauses et les repas, pour alléger quelqu'un, payer les heures et préparer l'intendance.

## Lire la charge de chacun : l'onglet Charge

L'onglet *Charge* dit ce que chaque animateur a reçu sur tout l'événement : une ligne par personne, chaque colonne triable. C'est là que vous choisissez qui alléger, et là que se lisent les heures pour la paie.

1. Ouvrez *Diagnostic*, onglet *Charge*.
2. Triez par heures ou par équité pour repérer les écarts.
3. Si besoin, affinez avec les cases « Colonnes toujours vides » et « Seulement sans jour de repos » (voir plus bas).
4. Exportez en CSV : « Heures pour la paie » ou « Équité ».

Les colonnes :

| Colonne | Ce qu'elle dit |
| --- | --- |
| Heures | Les heures de la personne, et leur écart à la médiane (la valeur du milieu : autant de personnes en dessous qu'au-dessus) |
| Heures par semaine | Signalées au-delà de 35 h, le plafond d'un mineur, et de 48 h, le plafond légal de tous |
| Soirée | À partir de l'heure réglée dans *Paramètres*, onglet *Calcul*, la seule soirée de l'application |
| Week-end, jours fériés, dimanche | Le travail de ces jours-là |
| Nuit | Pour la paie, après 22 h |
| Amplitude maximale | La plus longue journée, du début du premier poste à la fin du dernier, pauses comprises ; et le nombre de journées au-delà de 12 h (signalées à 12 h, ou au plafond de la règle « Amplitude d'une journée » quand elle est allumée) |
| Sièges exigeants, variété des stands, souhaits satisfaits | La qualité de ce qui lui a été donné |
| Jours travaillés, jours de repos, plus longue série | Le rythme de présence |

À savoir :

- les colonnes où tout le monde est à zéro sont masquées tant que vous ne cochez pas « Colonnes toujours vides » ; « Seulement sans jour de repos » ne garde que les personnes qui n'en ont aucun ;
- les heures, du tableau comme de l'export pour la paie, se lisent au choix sur le **plan publié** (ce que les animateurs ont reçu, proposé d'office dès qu'il existe) ou sur le **plan enregistré** ; le fichier dit lequel et de quand, les autres compteurs restant ceux du plan enregistré.

## Lire les pauses et les repas : l'onglet Repas et pauses

L'onglet *Repas et pauses* dit où tombent, un jour donné, les pauses légales et les repas. Il lit le planning enregistré sans rien recalculer.

1. Ouvrez *Diagnostic*, onglet *Repas et pauses*.
2. Choisissez le jour en tête de l'onglet (il est gardé dans l'adresse).
3. Parcourez les trois parties ci-dessous.
4. Pour une pause que personne ne peut relayer, cliquez sur « Ouvrir le siège » : le panneau du siège aide à chercher qui peut venir.

- **Les pauses**, stand par stand : qui s'arrête, à quelle heure au plus tard, et qui relaie. Une pause que personne ne peut relayer est un écart à une règle obligatoire. Dessous, la coupure repas due à qui travaille de part et d'autre d'une fenêtre de repas.
- **L'intendance** : combien de personnes sont en coupure repas, heure par heure et lieu par lieu, pour savoir quoi préparer et où le porter. Les mineurs sont comptés entre parenthèses, jamais nommés ; « Tout l'événement en CSV » exporte tous les jours.
- **Les enchaînements serrés** : les trajets entre deux sièges consécutifs qui laissent peu de temps, avec le temps de marche et ce qu'il manque.
