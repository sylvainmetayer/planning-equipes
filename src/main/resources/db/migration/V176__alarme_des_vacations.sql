-- Délai de l'alarme (VALARM) posée sur chaque vacation du calendrier ICS, en
-- minutes avant le début : de 5 à 120, ou 0 pour aucune alarme. Un réglage de
-- l'édition, lu à chaque génération du fichier et du flux abonné.
ALTER TABLE parametres_notifications
    ADD COLUMN alarme_vacation_minutes INTEGER NOT NULL DEFAULT 30
        CHECK (alarme_vacation_minutes = 0 OR alarme_vacation_minutes BETWEEN 5 AND 120);
