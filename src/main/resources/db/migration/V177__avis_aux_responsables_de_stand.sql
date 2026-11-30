-- Ce qu'un responsable de stand reçoit par mail, stand par stand : le résumé de
-- « mon stand demain » (au moment du rappel de la veille) et l'alerte d'une
-- publication qui change un siège de son stand.
--
-- Rangé sous le droit (habilitation) et le stand que ce droit couvre, comme
-- habilitation_stand dont il suit le sort : aucune clé vers `stand`, qu'un
-- import de dump supprime puis recrée, et aucune colonne d'édition, puisque le
-- droit porte la sienne. Absent veut dire « rien n'est envoyé » : c'est
-- l'organisation qui active, jamais un défaut.
CREATE TABLE avis_responsable (
    habilitation_id VARCHAR(64) NOT NULL REFERENCES habilitation (id),
    stand_id        VARCHAR(64) NOT NULL,
    resume_actif    BOOLEAN     NOT NULL DEFAULT FALSE,
    alerte_active   BOOLEAN     NOT NULL DEFAULT FALSE,
    modifie_le      TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (habilitation_id, stand_id)
);
