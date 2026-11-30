# Comprendre un planning qui coince

Un planning laisse des sièges vides ou une règle cède : vous savez pourquoi, où, qui est concerné, et quel geste corrige le problème en premier.

![Le diagnostic d'un planning](/images/fr/diagnostic.webp "Le Diagnostic : ce qui bloque, ce qui manque, ce qui est fragile")

Tout se lit dans *Diagnostic* (entrée du menu) et, pour le résumé, en tête de l'onglet *Calculer* de la page Planning.

## Lire le bilan en quelques phrases

Le score se dit sans vocabulaire technique : les règles obligatoires respectées ou non, les sièges restés vides (et le jour qui en compte le plus), les deux ou trois règles qui pèsent sur l'organisation, ce qui vient d'une donnée absente (le plancher, voir [Régler les règles du planning](regles-du-planning.md#quand-une-règle-ne-peut-pas-saméliorer--le-plancher)), les ajustements manuels en cause et, juste après un calcul, ce qui a changé par rapport au plan d'avant. Chaque règle et chaque jour cités mènent à leur ligne ; aucune personne n'est nommée.

## Trouver ce qui bloque : l'onglet Problèmes

Le premier onglet trie les blocages par gravité : les causes d'infaisabilité détectées sans calcul et les règles encore en défaut après la dernière analyse. Chaque carte dit **où** (les trois stands ou jours les plus touchés, chacun ouvrant la page Planning sur ce créneau, panneau du siège ouvert) et **qui** (les personnes les plus concernées, chacune ouvrant sa fiche). Quand une règle a buté sur des exceptions saisies à la main, elles sont nommées une par une, avec les pauses légales que personne ne peut relayer. Sous les cartes, « Où se concentrent les écarts » croise les écarts avec les journées, les stands ou les personnes.

## Appliquer le geste qui règle le problème : « Que faire ? »

Sous chaque problème, l'application liste les gestes réels qui le règlent, avec leur raison. « Qui peut tenir ce siège ? » s'ouvre sur place, et « Placer » remplit le siège sans quitter le Diagnostic ; les autres gestes ouvrent l'écran concerné déjà positionné (grille Compétences, fiche du stand, plafond de la règle, verrous, ajustements en cause). « Baisser l'importance » vient toujours en dernier. Une journée déjà commencée ne propose rien qui la modifierait.

## Repérer les points de défaillance : la section Fragilité

L'onglet *Risques* réunit quatre lectures, de haut en bas : la fragilité, « À former » (voir [Savoir combien de personnes recruter](dimensionner-l-equipe.md)), la tension et la simulation de désistements. La section *Fragilité* dit qui est un point de défaillance unique : pour chaque personne, les créneaux qui passeraient sous l'effectif minimum si elle se désistait, surtout ceux que personne d'autre ne pourrait reprendre, et les stands qu'elle seule sait tenir. Trois gestes par personne : « Verrouiller » garde son planning tel quel au prochain calcul ; « Qui peut remplacer » ouvre le siège qu'elle laisserait le plus difficile à tenir ; « Former » ouvre la grille des compétences sur les typologies de ses stands.

## Voir la tension heure par heure : la section Tension

La section *Tension* croise le jour avec la tranche horaire sur le planning enregistré : chaque case donne les personnes réellement libres moins les sièges restés vides, rouge sous zéro, vert au-dessus, avec une gravité (calme, surveillée, élevée, critique) fondée sur des règles nommées (sièges vides que personne ne peut tenir, siège irremplaçable, stand sans spécialiste, sièges fragiles au-delà de la marge). Une colonne par heure de début de la grille. Une case ouvre le panneau du siège de sa tranche ; la pire tranche de chaque journée donne ses raisons ; une tranche déjà commencée est grisée.

## Tester le plan face aux absences : Simuler des désistements

« Mon plan tient-il si 8 % de l'équipe manque, comme l'an dernier ? » La section *Simuler des désistements* répond avant le jour J. Vous donnez un taux d'absence, le même pour toute l'équipe : il est proposé d'après le réalisé de l'édition précédente quand il a été mesuré, et sinon l'écran vous demande de le saisir. L'application tire alors au hasard, des centaines de fois, qui ne vient pas chaque jour, cherche à chaque fois des remplaçants avec les mêmes critères que « Qui peut tenir ce siège ? » (compétence, disponibilité, règles obligatoires des mineurs, personne déjà prise ailleurs), et compte combien de fois chaque créneau passe sous l'effectif minimum.

Le résultat se lit en phrases : la chance qu'au moins un créneau tombe sous l'effectif minimum (« environ 3 chances sur 10 »), les créneaux les plus exposés, et pour chacun ce que changerait une personne de plus capable de le tenir. Une phrase dit la précision du résultat, qui dépend du nombre de tirages. Chaque créneau ouvre son siège ; les liens vers la fragilité, la tension et « À former » disent où agir.

Rien n'est recalculé ni modifié : la simulation lit le plan enregistré. Les journées déjà passées sont laissées de côté, les personnes dont un siège est verrouillé sont tenues pour présentes ce jour-là, et un créneau déjà sous l'effectif minimum n'est pas compté. La graine est affichée et modifiable : la même graine, le même taux et le même plan donnent le même résultat. Le nombre de tirages et la durée sont bornés ; quand une borne est atteinte, l'écran le dit. La simulation est optimiste : elle vérifie la disponibilité, les chevauchements et les règles des mineurs, pas les repos, les plafonds hebdomadaires ni les exceptions saisies à la main.

## Lire la charge de chacun : l'onglet Charge

L'onglet *Charge* dit ce que chaque animateur a reçu sur tout l'événement, une ligne par personne, chaque colonne triable : c'est là que vous choisissez qui alléger, et là que se lisent les heures pour la paie. Il donne les heures et leur écart à la médiane, les heures de chaque semaine (signalées au-delà de 35 h, le plafond d'un mineur, et de 48 h, le plafond légal de tous), la soirée (à partir de l'heure réglée dans *Paramètres*, onglet *Calcul*, la seule soirée de l'application), le week-end, les jours fériés, le dimanche, la nuit pour la paie après 22 h, l'amplitude maximale d'une journée et le nombre de journées au-delà de 12 h (signalées sans règle derrière), les sièges exigeants, la variété des stands, les souhaits satisfaits, les jours travaillés, les jours de repos et la plus longue série.

Les colonnes où tout le monde est à zéro sont masquées tant que vous ne cochez pas « Colonnes toujours vides » ; « Seulement sans jour de repos » ne garde que les personnes qui n'en ont aucun. Les heures, du tableau comme de l'export pour la paie, se lisent au choix sur le **plan publié** (ce que les animateurs ont reçu, proposé d'office dès qu'il existe) ou sur le **plan enregistré** ; le fichier dit lequel et de quand, les autres compteurs restant ceux du plan enregistré. Deux exports CSV : « Heures pour la paie » et « Équité ».

## Lire les pauses et les repas : l'onglet Repas et pauses

L'onglet *Repas et pauses* dit où tombent, un jour donné (choisi en tête, gardé dans l'adresse), les pauses légales et les repas, lus sur le planning enregistré sans rien recalculer.

- **Les pauses**, stand par stand : qui s'arrête, à quelle heure au plus tard, et qui relaie. Une pause que personne ne peut relayer est un écart à une règle obligatoire ; « Ouvrir le siège » mène au siège pour chercher qui peut venir. Dessous, la coupure repas due à qui travaille de part et d'autre d'une fenêtre de repas.
- **L'intendance** : combien de personnes sont en coupure repas, heure par heure et lieu par lieu, pour savoir quoi préparer et où le porter. Les mineurs sont comptés entre parenthèses, jamais nommés ; « Tout l'événement en CSV » exporte tous les jours.
- **Les enchaînements serrés** : les trajets entre deux sièges consécutifs qui laissent peu de temps, avec le temps de marche et ce qu'il manque.

## Quand un calcul dégrade le plan

Le score d'avant s'affiche à côté de celui d'après. Si le nouveau plan est moins bon sans qu'aucune règle obligatoire soit enfreinte, l'écran le dit et propose de revenir au plan précédent ([les versions](calculer-planning.md#garder-des-versions-du-plan)). Qui a fait quoi se retrouve dans [l'historique des actions](comptes-et-droits.md#lire-lhistorique-des-actions).
