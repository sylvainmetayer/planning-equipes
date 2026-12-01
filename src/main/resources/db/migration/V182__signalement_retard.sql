-- « J'arriverai en retard » : le même signalement que l'empêchement, sur un
-- poste, avec la durée approximative annoncée (liste fermée, en minutes).
-- Une information déclarative de la personne elle-même : rien n'est écrit au
-- plan, aucune heure d'arrivée réelle n'est enregistrée.
ALTER TABLE signalement_absence ADD COLUMN delay_minutes SMALLINT;
ALTER TABLE signalement_absence ADD CONSTRAINT signalement_absence_retard_connu CHECK (
    delay_minutes IS NULL OR (portee = 'POSTE' AND delay_minutes IN (15, 30, 60, 120))
);
