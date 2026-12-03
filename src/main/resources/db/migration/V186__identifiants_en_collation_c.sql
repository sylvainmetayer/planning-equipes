-- Les identifiants se comparent octet par octet (COLLATE "C"), plus selon la
-- locale de l'image postgres. Toutes les clés étaient triées par les règles
-- d'une langue (en_US.utf8, fournisseur libc) : plus lent à indexer et à
-- trier, et à la merci d'une glibc d'une autre image qui change l'ordre et
-- laisse les index incohérents sans erreur jusqu'au prochain REINDEX. Pour une
-- clé technique, ce risque est sans contrepartie. V69 et V100 forçaient déjà
-- COLLATE "C" dans leurs ORDER BY pour trier comme Java ; c'est désormais la
-- colonne qui le porte.
--
-- Est un identifiant toute colonne textuelle nommée comme tel (`id`, `*_id`,
-- `code`, `cle`, `*token*`, `*_hash`) ou membre d'une clé primaire, d'une
-- contrainte d'unicité ou d'une clé étrangère. Les libellés destinés à
-- l'humain (`nom`, `prenom`, `label`…) gardent la collation de la base :
-- « Émilie » reste triée avant « Zoé ». La liste est lue du catalogue, pas
-- recopiée : IdentifiantsCollationStructuralTest applique la même règle aux
-- colonnes à venir.
--
-- Seule la collation change, le type reste : aucune table n'est réécrite,
-- mais chaque index qui porte une de ces colonnes est reconstruit. Un seul
-- ALTER TABLE par table, toutes ses colonnes ensemble, pour ne reconstruire
-- chaque index qu'une fois. Les clés étrangères restent en place : entre deux
-- collations déterministes, PostgreSQL accepte qu'un côté soit déjà en "C" et
-- l'autre pas encore, le temps de passer à la table suivante.
--
-- Les index de toutes les tables sont refaits sous verrou exclusif : moins
-- d'une seconde sur une base au gabarit du scénario extreme-09 (42 730
-- sièges), mais le temps grandit avec la base : à faire hors événement.
DO $$
DECLARE
    tbl RECORD;
BEGIN
    FOR tbl IN
        SELECT a.attrelid::regclass AS table_nom,
               string_agg(format('ALTER COLUMN %I TYPE %s COLLATE "C"',
                                 a.attname, format_type(a.atttypid, a.atttypmod)), ', ') AS clauses
        FROM pg_attribute a
        JOIN pg_class c ON c.oid = a.attrelid
        WHERE c.relnamespace = current_schema()::regnamespace
          AND c.relkind IN ('r', 'p')
          AND c.relname <> 'flyway_schema_history'
          AND a.attnum > 0
          AND NOT a.attisdropped
          AND a.attcollation <> 0
          AND a.attcollation <> 'pg_catalog."C"'::regcollation
          AND (a.attname = 'id' OR a.attname LIKE '%\_id' OR a.attname IN ('code', 'cle')
               OR a.attname LIKE '%token%' OR a.attname LIKE '%\_hash'
               OR EXISTS (SELECT 1 FROM pg_constraint k
                          WHERE k.conrelid = a.attrelid AND k.contype IN ('p', 'u', 'f')
                            AND a.attnum = ANY (k.conkey)))
        GROUP BY a.attrelid
        ORDER BY a.attrelid::regclass::TEXT
    LOOP
        EXECUTE format('ALTER TABLE %s %s', tbl.table_nom, tbl.clauses);
    END LOOP;
END
$$;
