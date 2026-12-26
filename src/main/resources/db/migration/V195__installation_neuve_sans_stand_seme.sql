-- Une installation neuve démarre vide : l'édition créée par les migrations ne
-- garde pas le stand « Homme-jeu » que V26 y avait semé (issue #93). Avec lui,
-- l'accueil croyait l'édition commencée et cachait le bloc « Démarrer ».
--
-- V26 reste telle qu'elle a été appliquée (somme de contrôle) : cette migration
-- retire la ligne, seulement dans une édition où rien n'a été saisi. Au moindre
-- doute elle ne supprime rien :
--   - aucun animateur, aucun créneau, aucune version enregistrée, aucun autre stand,
--     édition encore en préparation ;
--   - le stand est identique à ce que V26 a semé (effectifs, effort, emplacement
--     « Centre-ville », unique typologie HOMME_JEU) ;
--   - aucune table n'y fait référence (clés étrangères, plus les trois tables qui
--     portent un stand_id sans clé).
-- Les emplacements semés (V9, V26) et les typologies restent : ils ne gênent
-- pas une première utilisation, et un stand saisi ensuite peut s'en servir.
--
-- Le propriétaire des tables, qui joue les migrations, ignore les politiques de
-- ligne ; `app.edition_id` est posé par édition au cas où le compte ne le serait pas.

DO $$
DECLARE
    ed record;
    fk record;
    stand_semee text;
    references_restantes bigint;
BEGIN
    FOR ed IN SELECT id FROM edition WHERE phase = 'PREPARATION' LOOP
        PERFORM set_config('app.edition_id', ed.id, true);

        SELECT s.id INTO stand_semee
        FROM stand s
        JOIN emplacement e ON e.edition_id = s.edition_id AND e.id = s.emplacement_id
        WHERE s.edition_id = ed.id
          AND s.code = 'HOMME-JEU' AND s.nom = 'Homme-jeu'
          AND s.effectif_min = 1 AND s.effectif_max = 1
          AND NOT s.reserve_majeurs AND NOT s.premium AND s.niveau_effort = 'EPUISANT'
          AND e.code = 'CENTRE-VILLE' AND e.nom = 'Centre-ville'
          AND e.latitude IS NULL AND e.longitude IS NULL
          AND (SELECT count(*) FROM stand_typologie st WHERE st.edition_id = s.edition_id AND st.stand_id = s.id) = 1
          AND EXISTS (SELECT 1 FROM stand_typologie st JOIN typologie t
                          ON t.edition_id = st.edition_id AND t.id = st.typologie
                      WHERE st.edition_id = s.edition_id AND st.stand_id = s.id AND t.code = 'HOMME_JEU');

        CONTINUE WHEN stand_semee IS NULL
            OR (SELECT count(*) FROM stand WHERE edition_id = ed.id) <> 1
            OR EXISTS (SELECT 1 FROM animateur WHERE edition_id = ed.id)
            OR EXISTS (SELECT 1 FROM creneau WHERE edition_id = ed.id)
            OR EXISTS (SELECT 1 FROM version_plan WHERE edition_id = ed.id)
            OR EXISTS (SELECT 1 FROM note_siege WHERE edition_id = ed.id AND stand_id = stand_semee)
            OR EXISTS (SELECT 1 FROM habilitation_stand WHERE stand_id = stand_semee)
            OR EXISTS (SELECT 1 FROM avis_responsable WHERE stand_id = stand_semee);

        -- Toute clé étrangère vers stand, hors sa typologie : une seule ligne suffit à garder le stand.
        references_restantes := 0;
        FOR fk IN
            SELECT c.conrelid::regclass AS tbl,
                   string_agg(format('t.%I = s.%I', a.attname, b.attname), ' AND ' ORDER BY k.ord) AS cond
            FROM pg_constraint c
            CROSS JOIN LATERAL unnest(c.conkey, c.confkey) WITH ORDINALITY AS k(ref, cible, ord)
            JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = k.ref
            JOIN pg_attribute b ON b.attrelid = c.confrelid AND b.attnum = k.cible
            WHERE c.contype = 'f' AND c.confrelid = 'stand'::regclass
              AND c.conrelid <> 'stand_typologie'::regclass
            GROUP BY c.oid, c.conrelid
        LOOP
            EXECUTE format('SELECT count(*) FROM %s t, stand s WHERE s.edition_id = $1 AND s.id = $2 AND %s',
                           fk.tbl, fk.cond)
                INTO references_restantes USING ed.id, stand_semee;
            EXIT WHEN references_restantes > 0;
        END LOOP;
        CONTINUE WHEN references_restantes > 0;

        DELETE FROM stand_typologie WHERE edition_id = ed.id AND stand_id = stand_semee;
        DELETE FROM stand WHERE edition_id = ed.id AND id = stand_semee;
    END LOOP;
    PERFORM set_config('app.edition_id', '', true);
END
$$;
