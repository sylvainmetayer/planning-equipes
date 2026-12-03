-- Suite de V191 : `mesure_edition` ne porte plus que les indicateurs de chaque
-- résolution. Les colonnes que seules les lignes du réalisé remplissaient
-- (typologie, bornes de l'événement, sièges et minutes) sont retirées, avec la
-- contrainte CHECK qui les reliait à `nature`. Aucune ligne n'y porte plus de
-- valeur : V191 a supprimé celles du réalisé, et les lignes `INDICATEURS` les
-- laissent à NULL.
--
-- La colonne `nature` est gardée, avec son index partiel : elle ne connaît plus
-- qu'une valeur, `INDICATEURS`, mais une autre sorte de mesure pourra venir
-- sans refaire la table.

ALTER TABLE mesure_edition DROP CONSTRAINT IF EXISTS mesure_edition_check;
ALTER TABLE mesure_edition DROP CONSTRAINT IF EXISTS mesure_edition_nature_check;

ALTER TABLE mesure_edition
    DROP COLUMN typologie_id,
    DROP COLUMN typologie_nom,
    DROP COLUMN premier_jour,
    DROP COLUMN dernier_jour,
    DROP COLUMN jours_comptes,
    DROP COLUMN sieges_publies,
    DROP COLUMN sieges_tenus,
    DROP COLUMN absences,
    DROP COLUMN remplacements,
    DROP COLUMN sieges_vides,
    DROP COLUMN sieges_retires,
    DROP COLUMN sieges_ajoutes,
    DROP COLUMN minutes_publiees,
    DROP COLUMN minutes_realisees,
    DROP COLUMN minutes_perdues;

ALTER TABLE mesure_edition
    ADD CONSTRAINT mesure_edition_indicateurs_check
        CHECK (nature = 'INDICATEURS' AND kpi IS NOT NULL);
