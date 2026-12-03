-- La 6.0 retire « Réalisé vs planifié » : plus rien ne calcule, ne sert ni ne
-- lit le réalisé figé des éditions passées. Ses lignes (`nature = 'REALISE'`
-- de `mesure_edition`, V148) sont supprimées. C'est irréversible : seule une
-- sauvegarde prise avant la montée les rend.
--
-- Restent : la table, sa colonne `nature` et les lignes `INDICATEURS` (les
-- chiffres de chaque résolution). Les colonnes que seules les lignes du réalisé
-- remplissaient sont gardées : la contrainte CHECK de la table les relie à
-- `nature`, et les retirer n'apporterait rien qu'un risque.

DELETE FROM mesure_edition WHERE nature = 'REALISE';

DROP INDEX IF EXISTS uq_mesure_edition_realise;
DROP INDEX IF EXISTS idx_mesure_edition_realise_dernier_jour;
