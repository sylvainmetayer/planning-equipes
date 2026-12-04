# Passer de la 4.x à la 5.0

> **En bref**
>
> - Vous passez de la 4.x à la 5.0, qui retire les anciens noms que la 4.x gardait pour vous et resserre le contrat de l'API.
> - Il vous faut passer d'abord par la dernière 4.x, dont le journal de démarrage liste ce que la 5.0 ne lira plus, et faire une sauvegarde.
> - Le piège : une base migrée en 5.0 ne redescend pas sous une image 4.x ; une instance encore en 3.x passe d'abord en 4.x.

Vous exploitez une instance en 4.x et vous voulez passer à la 5.0. La 5.0 n'ajoute pas de rupture nouvelle : elle retire ce que la 4.x gardait pour vous laisser le temps de passer aux nouveaux noms, et resserre le contrat de l'API. Cette page dit, retrait par retrait, ce que vous avez à faire.

## Avant de monter

1. Passez d'abord par la dernière 4.x et lisez son journal de démarrage : chaque ancien nom encore lu y laisse un avertissement, et c'est la liste de ce que la 5.0 ne lira plus.
2. Faites une [sauvegarde](sauvegarde-et-restauration.md#2-sauvegarder-à-la-main). Le schéma ne va que vers l'avant : une base migrée en 5.0 ne redescend pas sous une image 4.x.
3. Une instance encore en 3.x passe d'abord en 4.x ([Passer de la 3.x à la 4.0](passer-a-la-4-0.md)) : la 5.0 ne sait plus lire ce que la 3.x écrivait.
4. Lisez l'entrée « ⚠️ Attention » des notes de la 5.0, puis les sections ci-dessous.

## Ce qui change

Chaque paragraphe dit *avant*, *après* et *ce que vous faites*.
