-- La 5.0 retire ce que la 4.x gardait « jusqu'à la 5.0 » dans le schéma. Rien
-- de ce qui suit n'était lu ni exporté par l'application ; tout est
-- irréversible, et seule une sauvegarde prise avant la montée le rend.
--
-- 1. Les archives `…_avant_4_0` des migrations V142 à V169, et la table
--    `gel_referentiel`, que la phase de l'édition a remplacée (V155, ADR 0115).
-- 2. La table `machine_calcul` du lanceur de machine à la demande, ni lue ni
--    écrite depuis la 4.0 (ADR 0103, qui annonçait cette migration).
-- 3. Les copies avant vidage rangées par une 3.x (ADR 0084) : leur planning
--    tenait dans la colonne `plan`, à côté d'un scénario d'un format que la 5.0
--    ne lit plus. Depuis la 4.0 (V147, ADR 0112) le planning est la dernière
--    section du fichier et la colonne reste vide. Ces copies ne sont donc plus
--    restaurables : elles sont supprimées, puis la colonne. Leur nombre est
--    écrit au journal de migration. Une copie prise par une restauration qui
--    visait l'une d'elles perd seulement cette référence (ON DELETE SET NULL).

DROP TABLE IF EXISTS declaration_coequipier_avant_4_0;
DROP TABLE IF EXISTS solve_budget_avant_4_0;
DROP TABLE IF EXISTS kpi_historique_avant_4_0;
DROP TABLE IF EXISTS kpi_realise_avant_4_0;
DROP TABLE IF EXISTS ponderation_contrainte_historique_avant_4_0;
DROP TABLE IF EXISTS exclusion_publication_avant_4_0;
DROP TABLE IF EXISTS contrainte_ad_hoc_avant_4_0;
DROP TABLE IF EXISTS journee_type_avant_4_0;
DROP TABLE IF EXISTS gel_referentiel;
DROP TABLE IF EXISTS machine_calcul;

DO $$
DECLARE
    copies INTEGER;
BEGIN
    DELETE FROM sauvegarde_avant_vidage WHERE plan IS NOT NULL;
    GET DIAGNOSTICS copies = ROW_COUNT;
    IF copies > 0 THEN
        RAISE WARNING 'V171 : % copie(s) avant vidage au format 3.x supprimée(s), la 5.0 ne sachant plus les lire', copies;
    END IF;
END $$;

ALTER TABLE sauvegarde_avant_vidage DROP COLUMN plan;
