# 0150 — Une seconde barrière de cloisonnement, dans PostgreSQL

- **Statut** : accepté · version 7.0 (rupture) · prolonge [0001](0001-cloisonnement-par-edition.md) et [0072](0072-une-seule-edition-active.md)
- **Date** : décembre 2026
- **Portée** : les deux comptes de la base (`DB_USER`, `DB_OWNER_USER`), la migration `V194`, le pool de connexions, la sauvegarde, la copie d'une édition, l'outillage de test ; ni le modèle de données, ni les règles, ni l'API ne changent
- **Voisine de** : [0015](0015-sauvegarde-par-pg-dump-restauration-hors-application.md) (la sauvegarde, qui passe au propriétaire)

## Contexte

Le cloisonnement par édition (0001) tient à un prédicat `edition_id = ?` écrit dans
chaque requête, dont un test structurel lit le SQL de tout le backend. Cette
barrière est celle du code : elle ne couvre pas ce qu'elle ne lit pas (un
`Statement` simple, une requête dont la table est une variable), et un prédicat
oublié dans une requête future ne ferait aucun bruit. La base elle-même ne
refusait rien : l'application s'y connectait avec le compte propriétaire des
tables, super-utilisateur de l'image `postgres`, que les politiques de ligne
ne contraignent jamais.

## Décision

1. **Deux comptes.** Le compte de l'application (`DB_USER`, `planning_app` par défaut) est
   limité : membre du rôle de groupe `planning_application`, qui porte `SELECT`, `INSERT`,
   `UPDATE`, `DELETE` et l'usage des séquences, il ne possède rien et n'est ni
   super-utilisateur ni `BYPASSRLS`. Le propriétaire (`DB_OWNER_USER`, obligatoire) migre le
   schéma et lance `pg_dump`. Le rôle de groupe est créé par la migration `V194` (sans nom de
   compte dans une migration) ; le compte de connexion est créé par l'hébergeur, ou par le
   conteneur `db-roles` des piles livrées, qui le fait à chaque démarrage.
2. **Une politique par table métier.** `ENABLE ROW LEVEL SECURITY` et une politique
   `edition_courante` (`USING` et `WITH CHECK` sur `edition_id = current_setting('app.edition_id', true)`)
   sur chaque table de `TABLES_METIER`. Sans édition liée, une requête ne voit aucune ligne ;
   une écriture dans une autre édition est refusée avec une erreur. **Pas de `FORCE`** : le
   propriétaire voit tout, ce qui laisse les migrations de données et la suppression en
   cascade d'une édition tourner sans détour, et `FORCE` leur ferait rendre zéro ligne.
3. **Un seul point pour lier l'édition.** Un `AgroalPoolInterceptor` pose `app.edition_id`
   à chaque emprunt d'une connexion, d'après un accesseur d'`EditionContext` qui ne lève
   jamais (vide hors requête et hors `executeIn`). Une trentaine de classes empruntent des
   connexions : le pool est le seul endroit commun. Rien n'est remis à zéro au retour, le
   prochain emprunt réécrit la valeur, toujours : on ne saute jamais l'écriture sur la foi de ce que
   le hook croit la connexion porter, puisque tout détenteur a pu la changer entre-temps. Son repli sur l'édition active emprunte une connexion à son tour, d'où un
   drapeau de fil contre la boucle.
4. **Ce qui traversait les éditions ne le fait plus.** Les parcours multi-éditions (purges
   de nuit, vérifications interrompues au démarrage, liste et lecture des versions pour la
   comparaison) bouclent sur les éditions dans `executeIn`. La copie d'une édition lit la
   source dans des tables temporaires, sous l'édition source, puis écrit la cible, sous
   l'édition cible, dans la même transaction. Les trois lectures de jeton public (espace
   animateur, abonnement ICS, affichage mural) passent par trois fonctions
   `SECURITY DEFINER` à chemin de recherche fixé, qui ne rendent que l'édition et l'identifiant
   (et ce que l'affichage mural lit de son lien) : c'est le seul passage par-dessus la barrière,
   étroit, nommé, accordé au seul groupe, et un test le liste.
5. **Le démarrage refuse un compte qui ne cloisonne pas** : super-utilisateur, `BYPASSRLS`,
   propriétaire d'une table, hors du groupe, ou une table à `edition_id` sans politique. Le
   message dit quoi faire. Une rupture en 7.0, sans repli : l'application ne retombe jamais
   sur le propriétaire.
6. **Les tests tournent sous la barrière.** Le conteneur de test garde son super-utilisateur
   comme propriétaire (migrations, `OwnerSql` pour préparer et nettoyer) et un script de
   démarrage crée le compte limité sous lequel tourne l'application de test. Un test structurel
   lit `pg_class` et `pg_policy` : toute table de `TABLES_METIER` a sa politique, et toute table à
   `edition_id` est métier ou argumentée.

## Ce que cela ne protège pas

La barrière protège d'un oubli de prédicat, pas d'une prise de contrôle de l'application : le mot
de passe du propriétaire reste dans l'environnement du conteneur, pour les migrations et la
sauvegarde. Les tables d'instance (comptes, clés, webhooks, journaux) n'ont pas de politique : elles
ne sont pas partitionnées par édition.

## Alternatives écartées

- **Un `FORCE ROW LEVEL SECURITY`** : un propriétaire soumis aux politiques rendrait zéro ligne à
  une migration de données future et casserait la cascade de suppression d'une édition.
- **Lier l'édition dans `JdbcEditionScope`** : une trentaine de classes empruntent leur connexion
  elles-mêmes ; le point commun est le pool.
- **Un repli « toutes les éditions » dans l'application** : un passe-droit applicatif réécrirait
  ce que la barrière interdit. Une édition à la fois, sans exception.
- **Un `app.edition_id` par transaction** : le pool le fait une fois par emprunt, et le code qui
  n'ouvre pas de transaction explicite (l'autocommit) serait resté sans édition.

## Conséquences

- Variables nouvelles `DB_OWNER_USER` et `DB_OWNER_PASSWORD`, obligatoires ; `DB_USER` et
  `DB_PASSWORD` désignent désormais le compte limité. Guide « Passer à la 7.0 ».
- Un `set_config` de plus, donc un aller-retour, à chaque emprunt d'une connexion.
- Une lecture oubliée hors édition rend vide au lieu d'échouer : c'est le piège, d'où la suite
  complète sous la barrière et l'inventaire des parcours multi-éditions ci-dessus.
- Une connexion empruntée avant un `executeIn` garde l'édition d'avant : on emprunte à l'intérieur.
- **Si la pose de l'édition échoue, la connexion est détruite.** Quand un intercepteur lève, Agroal 3.2.1
  (`ConnectionPool.internalGetConnection`, le `catch` qui suit l'appel des intercepteurs) se contente de
  `handler.release()`, une simple bascule d'état : il ne rend pas la connexion par `returnConnectionHandler` (le
  compteur de connexions prêtées n'est pas décrémenté, aucun appelant en attente n'est réveillé) et ne la retire pas.
  Une connexion morte, déjà marquée à vider par l'instruction qui a échoué, restait donc dans le pool, occupant sa
  place : après une coupure de la base, le pool se remplissait de ces connexions et chaque emprunt finissait en
  délai d'acquisition dépassé. Le crochet rend lui-même la connexion, marquée à vider : elle est détruite et
  remplacée, l'appelant reçoit l'erreur, et aucune connexion à l'édition incertaine ne sort jamais du crochet.
  Il atteint pour cela le gestionnaire interne du pool (`io.agroal.pool`), faute d'autre moyen de vider depuis un
  intercepteur ; `ConnexionsMortesTest` tue les connexions côté serveur et en tient le filet.
- **Le pool compte au moins deux connexions** : le code qui tient une connexion et lit à froid la liste
  des éditions en emprunte une seconde (le crochet, lui, lit l'édition active sur la connexion qu'il prête, sans en
  emprunter : `PoolSatureCacheFroidTest`). L'application refuse de démarrer avec un pool d'une seule.
