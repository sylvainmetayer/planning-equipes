# Enchaîner les éditions

> **En bref**
>
> - Vous créez une édition, vous activez celle qui commence et vous repartez de l'année précédente.
> - Sur quel écran : *Éditions*, depuis le nom de l'édition dans la barre du haut puis « Gérer les éditions ».
> - À avoir fait avant : rien pour une édition vide ; pour repartir de l'année précédente, savoir quelle édition copier.

Vous créez une édition, vous activez celle qui commence, vous repartez de l'année précédente. Tout le référentiel (stands, animateurs, créneaux…) et les résultats sont cloisonnés par édition (« Année 2025 », « Année 2026 »), et deux onglets du navigateur peuvent travailler sur deux éditions à la fois.

## Créer une édition

1. Cliquez sur le nom de l'édition, dans la barre du haut de chaque page, puis sur « Gérer les éditions » : la page *Éditions* s'ouvre.
2. Dans « Nouvelle édition », donnez un nom (pas la forme d'un identifiant d'édition : l'application le refuse).
3. Choisissez « Copier depuis » une édition existante (avec ou sans les animateurs), ou « Édition vide ».
4. Cliquez sur « Ajouter ».

![La liste des éditions](/images/fr/docs/editions.webp "La liste des éditions")

Chaque édition naît **inactive**. Pour essayer une vraie variante (autre grille, autre équipe), dupliquez l'édition et résolvez la copie à côté, sans rien envoyer. Un plan de repli du jour (canicule, orage) se pose, lui, par une consigne dans l'édition active : [Appliquer une consigne de l'autorité](appliquer-une-consigne.md).

## Activer une édition

Une seule édition est **active**. Elle seule publie, écrit aux animateurs, et ouvre leur espace, leurs calendriers et l'affichage mural : on prépare la suivante sans risque, puis on l'active d'un geste.

1. Dans la page *Éditions*, cliquez sur le bouton « Activer » (une icône de drapeau) sur la ligne de l'édition qui commence.
2. Lisez l'aperçu de ce que la bascule ferme : les liens d'espace et de calendrier et les affichages muraux de l'ancienne édition cessent de répondre, ses demandes d'échange restent sans réponse, et les calculs en file sur ces éditions sont comptées.
3. Confirmez avec « Activer ».

L'activation est refusée tant qu'un calcul tourne sur l'une des deux éditions. Un compteur, dans la barre du haut, dit combien de situations attendent une décision ; il déplie une ligne « Action requise » par situation : il nomme l'édition et propose le geste (Activer, Désactiver, Activer la suivante) avec la confirmation de l'écran Éditions ; un lecteur n'a que le lien vers cet écran, et « Ne plus afficher » masque une ligne, pour cette édition et cette situation, dans ce navigateur. Désactiver une édition ferme tout : plus aucune édition n'est active, rien n'est publié ni envoyé, et les liens d'espace, les calendriers et l'affichage mural cessent de répondre. Pour travailler dans une autre édition sans l'activer, utilisez « Travailler dans cette édition » sur sa ligne : la barre du haut nomme celle que vous consultez, avec une pastille « inactive » tant qu'elle ne l'est pas.

## Repartir de zéro

« Vider cette édition » repart d'une édition vide sans toucher aux autres ni aux réglages de l'instance. Avant de la vider, comme avant d'y importer un scénario, l'application en garde une copie, planning et verrous compris. Aucun écran ne liste ces copies : elles se retrouvent et se remettent en place par l'API, une opération technique décrite dans [Repartir d'une édition, revenir en arrière](../comprendre/restaurer-une-edition.md#les-sauvegardes-avant-vidage).

## Supprimer une édition

Sur la ligne de l'édition, « Supprimer » demande de saisir le nom de l'édition pour confirmer. Un nom incorrect n'efface rien. Pour effacer une seule personne et non toute l'édition : [Répondre à la demande d'une personne sur ses données](demande-d-une-personne.md).

## Retrouver les indicateurs de chaque calcul

L'écran *Mesures d'édition* (menu *Administrer*) garde une ligne par calcul terminé, toutes éditions confondues, de la plus récente à la plus ancienne. Chaque ligne donne la date (*Quand*), l'*Édition*, et le *Résultat* en phrases : le verdict du calcul, si les règles obligatoires sont tenues, et combien de sièges sont pourvus sur le total. Chaque calcul terminé en ajoute une.

Une ligne survit à l'édition qu'elle décrit : supprimer l'édition ne l'efface pas, et vous pouvez retrouver là ce que ses calculs avaient donné. Pour retirer une ligne, utilisez son bouton « Supprimer cette mesure » : l'écran demande confirmation, et la mesure est alors perdue pour de bon.
