# Passer de la 6.x à la 7.0

> **En bref**
>
> - Vous passez de la 6.x à la 7.0, qui sépare deux comptes de base de données : un compte limité pour l'application, le propriétaire pour les migrations et la sauvegarde.
> - Il vous faut une sauvegarde avant de monter, la 6.3 déjà installée, et un compte `planning_app` à créer dans PostgreSQL.
> - Le piège : sans ce compte, la 7.0 refuse de démarrer ; elle ne retombe jamais sur l'ancien.

Vous exploitez une instance en 6.x et vous voulez passer à la 7.0. La 7.0 ajoute une seconde barrière entre les éditions, dans PostgreSQL même. Cette page dit ce que vous avez à faire.

## Avant de monter

1. Faites une [sauvegarde](sauvegarde-et-restauration.md#2-sauvegarder-à-la-main). Le schéma ne va que vers l'avant : une base migrée en 7.0 ne redescend pas sous une image 6.x sans `ALLOW_SCHEMA_AHEAD=true`.
2. Une instance encore en 5.x passe d'abord en 6.x ([Passer de la 5.x à la 6.0](passer-a-la-6-0.md)), puis en 6.3 : c'est la dernière version qui accepte l'ancienne configuration.
3. Lisez l'entrée « ⚠️ Attention » des notes de la 7.0, puis la section ci-dessous.

## Ce qui change

Chaque paragraphe dit *avant*, *après* et *ce que vous faites*.
