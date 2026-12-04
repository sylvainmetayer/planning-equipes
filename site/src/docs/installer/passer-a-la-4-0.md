# Passer de la 3.x à la 4.0

> **En bref**
>
> - Vous passez de la 3.x à la 4.0 et vous traitez, changement par changement, ce que la 4.0.0 casse et ce que vous avez à faire.
> - Il vous faut rester sur la dernière 3.x, lire ses notes de version et faire une sauvegarde.
> - Le piège : le schéma ne va que vers l'avant ; une base migrée en 4.0 ne redescend pas sous une image 3.x.

Vous exploitez une instance en 3.x et vous voulez passer à la 4.0. Cette page dit, changement par changement, ce que la 4.0.0 casse par rapport à la 3.5 et ce que vous avez à faire.

## Où en est-on

- La **4.0.0** est publiée, et la **5.0.0** après elle : pour monter plus haut, [passez de la 4.x à la 5.0](passer-a-la-5-0.md). La ligne `3.x` ne reçoit plus de correctifs.
- Seule la version courante est corrigée : voir [la politique de maintenance](versioning.md#combien-de-temps-une-ligne-est-corrigée).

## Avant de monter

1. Restez sur la dernière 3.x et lisez ses notes de version : une 3.x peut déjà avertir de ce que la 4.0 retire.
2. Faites une [sauvegarde](sauvegarde-et-restauration.md#2-sauvegarder-à-la-main). Le schéma ne va que vers l'avant : une base migrée en 4.0 ne redescend pas sous une image 3.x.
3. Lisez l'entrée « ⚠️ Attention » des notes de la 4.0, puis les sections ci-dessous.

## Ce qui change

Chaque paragraphe dit *avant*, *après* et *ce que vous faites*.
