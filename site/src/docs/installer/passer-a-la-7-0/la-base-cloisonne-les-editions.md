---
ordre: 10
---

### La base cloisonne les éditions, par deux comptes

- **Avant (6.x)** : l'application se connectait à PostgreSQL avec le compte propriétaire des tables (`festival`, `DB_USER`, super-utilisateur de l'image `postgres`). Seul le code de l'application empêchait une requête de lire ou d'écrire dans une autre édition que la sienne.
- **Après (7.0)** : l'application se connecte avec un compte **limité**, `planning_app` par défaut (`DB_USER`, `DB_PASSWORD`). Sur chaque table par édition, une politique de ligne ne lui montre que l'édition de la requête en cours ; sans édition désignée, une requête ne voit rien. Le propriétaire (`DB_OWNER_USER`, `DB_OWNER_PASSWORD`, deux variables **nouvelles et obligatoires**) ne sert plus qu'aux migrations et à la sauvegarde nocturne. L'application **refuse de démarrer** si son compte est un super-utilisateur, ignore les politiques (`BYPASSRLS`), possède une table, ou n'est pas membre du rôle `planning_application`.
- **Ce que vous faites** :
  1. Avec la pile `docker-compose.prod.yml` de la 7.0 : ajoutez `DB_OWNER_PASSWORD` à `.env.prod`, avec **l'ancienne valeur de `DB_PASSWORD`** (c'est le mot de passe que PostgreSQL connaît déjà pour `festival` : le compose le passe aussi en `POSTGRES_PASSWORD`, qui n'a **aucun effet** sur un volume existant, donc une autre valeur ferait échouer l'authentification de `db-roles` et de l'application au premier démarrage), puis donnez à `DB_PASSWORD` une valeur **nouvelle**. Le conteneur `db-roles` crée le compte `planning_app` à chaque démarrage et lui donne ce mot de passe ; rien d'autre à faire.
  2. Sans ce compose, créez les deux rôles **avant** de démarrer la 7.0, avec `psql` en tant que propriétaire :

     ```sql
     CREATE ROLE planning_application NOLOGIN;
     CREATE ROLE planning_app LOGIN PASSWORD '…' IN ROLE planning_application;
     ```

     La migration donne ensuite les droits au rôle `planning_application`, et à lui seul. Renseignez `DB_USER` / `DB_PASSWORD` avec le nouveau compte et `DB_OWNER_USER` / `DB_OWNER_PASSWORD` avec l'ancien.
  3. Démarrez. Si le démarrage est refusé, le message dit ce qui manque.
  4. Pour revenir en arrière : démarrez l'image 6.x que vous utilisiez avant (le retour a été joué avec la 6.4.1) avec `ALLOW_SCHEMA_AHEAD=true`, `DB_USER=festival` (le propriétaire) et, dans `DB_PASSWORD`, la valeur que vous aviez mise dans `DB_OWNER_PASSWORD` (le `DB_PASSWORD` de la 7.0 est celui de `planning_app`, que la 6.x n'utilise pas). `DB_URL` ne change pas. La 6.x ne lit pas `DB_OWNER_USER` ni `DB_OWNER_PASSWORD`, et les politiques ne gênent pas un super-utilisateur. Le compte `planning_app` et les politiques restent en place dans la base : un nouveau passage en 7.0 n'a rien à recréer.

  Une sauvegarde `pg_dump` prise en 7.0 nomme ces deux rôles : pour la restaurer dans une base neuve, créez-les d'abord (le conteneur `db-roles` s'en charge). Voir [la seconde barrière](securite.md#la-base-refuse-aussi-de-mélanger-les-éditions).
