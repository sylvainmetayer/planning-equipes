# Passer de la 5.x à la 6.0

Vous exploitez une instance en 5.x et vous voulez passer à la 6.0. La 6.0 retire quatre fonctionnalités, pour que l'application reste centrée sur le planning d'un événement, de sa préparation au jour J. Cette page dit, retrait par retrait, ce que vous avez à faire.

## Avant de monter

1. Faites une [sauvegarde](sauvegarde-et-restauration.md#2-sauvegarder-à-la-main). La mise à jour efface des données pour de bon (les sections ci-dessous disent lesquelles), et le schéma ne va que vers l'avant : une base migrée en 6.0 ne redescend pas sous une image 5.x.
2. Une instance encore en 4.x passe d'abord en 5.x ([Passer de la 4.x à la 5.0](passer-a-la-5-0.md)).
3. Lisez l'entrée « ⚠️ Attention » des notes de la 6.0, puis les sections ci-dessous.

## Ce qui change

Chaque paragraphe dit *avant*, *après* et *ce que vous faites*.
