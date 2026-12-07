# Calculer le planning

> **En bref**
>
> - Vous lancez le calcul automatique, vous le suivez en direct et vous décidez quand l'arrêter.
> - Sur quel écran : *Planning* (entrée du menu), onglet *Calculer*.
> - À avoir fait avant : appliquer les déclarations de disponibilité en attente, que le calcul ne voit pas tant qu'elles ne sont pas appliquées.

Vous lancez le calcul automatique, vous le suivez en direct, vous décidez quand l'arrêter, et vous savez quel bouton choisir selon la situation.

![Le planning calculé](/images/fr/planning.webp "Le planning d'une journée, calculé")

Le calcul affecte les animateurs aux sièges à pourvoir sous trois niveaux d'exigence, dans l'ordre : le cadre légal et les incompatibilités, qui ne sont jamais franchis ; la couverture des sièges ; l'équité, les souhaits et le confort. Il se lance depuis l'onglet *Calculer* de la page *Planning* (entrée du menu), et [comment fonctionne le calcul du planning](/comment-marche-le-calcul/) dit ce qu'il garantit, pour un organisateur.

## Avant de lancer : ce que le calcul recevra

Dès qu'un plan existe, calculé ou importé, l'onglet s'ouvre aussi sur l'avancement de la relecture (journées relues ou figées, voir [Relire et figer une journée](relire-et-figer-une-journee.md#changer-létat-dune-journée)). L'écran dit ce que le calcul prendra en compte : les verrouillages, les ajustements manuels, les consignes et leurs dates, les règles désactivées, les modifications faites depuis le dernier calcul, et les déclarations de disponibilité encore en attente, que le calcul **ne verra pas** tant qu'elles ne sont pas appliquées. Les deux boutons de lancement ouvrent l'onglet, avant ce récapitulatif ; un compteur à zéro n'est pas affiché, et quand tout est à zéro une phrase le dit. Chaque compteur mène à l'écran qui le liste ; seules les actions qui changent ce que le calcul reçoit sont comptées (un envoi ou un export ne périme rien).

Si des exceptions posées à la main se contredisent, ou si un plafond de jours d'affilée ne peut pas tenir, « Calculer » demande confirmation avant de dépenser du temps sur un problème qui finira par enfreindre une règle obligatoire. Le manque de monde ne demande rien : le calcul l'atténue encore.

## Choisir comment lancer

Deux boutons, chacun avec sa phrase sur la page, qui annonce d'où partira le prochain calcul.

| Bouton | Ce qu'il fait |
| --- | --- |
| « Calculer le planning » | Le calcul complet. Repart du plan enregistré s'il existe et cherche à l'améliorer ; seuls les verrouillages et le passé ne bougent pas. Avec un plan enregistré, il demande confirmation en rappelant d'où il part |
| « Corriger après un changement » | Répare les seuls sièges en écart : il garde ce qui tient et ne recalcule que les sièges rouverts, en quelques dizaines de secondes au lieu de plusieurs minutes. Il montre d'abord ce qui a changé : le compte par famille (« 3 animateurs, 1 stand, 2 créneaux ») et les dernières lignes de l'historique. Dès qu'une journée ou un stand est rouvert, une case propose de **ne pas déplacer les personnes qui ont confirmé leur planning** : leurs sièges restent figés, sauf ceux qu'elles ne peuvent plus tenir, et le résultat nomme celles qui ont bougé malgré tout. |

**Recommencer de zéro** est une case de la confirmation de « Calculer le planning », décochée par défaut, proposée seulement quand un plan existe. Cochée, le calcul abandonne l'acquis ; une seconde confirmation le dit et liste les relectures de journées qui survivront. Après un changement tardif, « Corriger après un changement » bouge le minimum de gens déjà prévenus : une fois le planning envoyé, chaque personne déplacée coûte au calcul, et le récapitulatif dit combien la publication préviendrait.

## Suivre le calcul

- **La courbe de score en direct.** Les trois niveaux de la note (règles obligatoires, sièges à pourvoir, qualité) se tracent pendant le calcul, chacun à sa propre échelle : vous voyez quand le calcul plafonne et pouvez l'arrêter à propos.
- **Plan faisable depuis…** Dès que le calcul tient un planning faisable (tous les sièges pourvus, toutes les règles obligatoires tenues), la page le dit et compte depuis combien de temps ; la suite n'améliore plus que la qualité. « Arrêter et garder ce plan » enregistre ce planning sans attendre la fin du budget.
- **La file d'attente.** Vous pouvez planifier un calcul derrière celui qui tourne : il démarre de lui-même. La file est **en mémoire** : un redémarrage du serveur perd les calculs planifiés comme celui qui était en cours, signalés comme interrompus ; relancez-les. Un calcul planifié depuis votre navigateur qui quitte la file sans avoir démarré est signalé, avec le bouton pour le planifier de nouveau.
- **Qui l'a lancé, qui l'a arrêté.** Le calcul en cours, le résultat du dernier calcul et la notification de fin nomment le compte qui l'a lancé et celui qui l'a arrêté, avec l'heure de l'arrêt. Un calcul d'une édition hors de vos droits n'est jamais nommé : l'écran dit seulement qu'un calcul occupe le moteur pour une autre édition, et vos saisies restent ouvertes. Pendant un calcul de votre édition, la saisie est suspendue.
- **Un serveur qui ne répond plus.** Au bout de quarante-cinq secondes de silence, l'écran le dit et fige la barre ; l'issue du calcul s'affiche au retour du serveur.
- **L'e-mail de fin**, activé par édition (*Paramètres*, onglet *Calcul*), vous prévient dès qu'un calcul se termine, avec l'édition, le score et la faisabilité.

![Le suivi d'un calcul en cours](/images/fr/docs/solveur.webp "L'onglet Calculer pendant un calcul")

## Régler la durée du calcul

La durée maximale d'un calcul et l'arrêt faute de progrès sont **ceux de l'instance**, les mêmes pour toutes les éditions : l'exploitant les règle sur le serveur, et *Paramètres*, onglet *Calcul*, les affiche sans les modifier. L'arrêt faute de progrès ne joue qu'une fois le planning faisable, jamais tant que des places restent à pourvoir. Après un calcul, le résultat se lit en phrases ; voir le planning, relire la première journée pas encore relue et publier sont à un clic.

## Garder des versions du plan

![L'onglet Versions du plan](/images/fr/docs/versions.webp "Versions du plan : les calculs terminés et les versions enregistrées")

*Planning*, onglet *Versions du plan*, réunit dans un seul tableau les calculs terminés et les versions de l'édition, du plus récent au plus ancien, avec le résultat de chacune en phrases (rien de nominatif).

- Une **version** met un planning de côté et le remet en place plus tard. Elle a une origine, écrite sur sa ligne : *manuelle* (« Enregistrer cet état »), *avant calcul* (prise automatiquement avant chaque calcul) ou *publiée* (le plan que les animateurs ont reçu). En remettre une périmée demande une confirmation qui nomme la cause.
- Deux versions cochées, ou une version et le plan en place, s'ouvrent dans *Comparer deux versions* : score, couverture, équité et écarts aux règles, toutes éditions confondues sur demande. L'adresse garde la paire, pour la partager.
- Chaque calcul garde le dosage des règles sous lequel elle a été lancée, et le comparateur prévient quand deux plans ont été calculés sous des poids différents.
