-- Règle d'organisation `amplitudeJournaliereMax` (éteinte par défaut) : l'écart
-- entre le premier début et la dernière fin d'une journée, pauses comprises,
-- ne devrait pas dépasser ce seuil. 720 min = 12 h. Une édition existante reçoit
-- ce défaut, et la règle étant éteinte tant qu'on ne l'allume pas, aucun plan ne change.
ALTER TABLE parametres_qualite
    ADD COLUMN IF NOT EXISTS amplitude_journaliere_max_minutes INTEGER NOT NULL DEFAULT 720;
