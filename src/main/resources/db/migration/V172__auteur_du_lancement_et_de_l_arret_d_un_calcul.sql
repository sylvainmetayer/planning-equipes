-- Qui a lancé un calcul et qui l'a arrêté : l'identifiant du compte, comme le
-- journal des actions (jamais un nom, joint à la lecture). NULL quand personne
-- n'est connu — un calcul d'avant cette version, ou lancé hors requête.
ALTER TABLE solver_job
    ADD COLUMN lance_par VARCHAR(64),
    ADD COLUMN arrete_par VARCHAR(64),
    ADD COLUMN arrete_le TIMESTAMP WITH TIME ZONE;
