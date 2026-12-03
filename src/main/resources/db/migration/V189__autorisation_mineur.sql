-- Le suivi des autorisations d'un animateur de moins de 16 ans : l'autorisation
-- de l'inspection du travail et l'accord écrit du représentant légal, chacune
-- avec son état et la date de cet état. Le document lui-même n'est jamais
-- conservé ici, seulement l'état.
--
-- Une ligne n'existe que pour un état saisi : « à demander » est l'état par
-- défaut, il n'a pas de ligne. À part de `animateur` pour la même raison que
-- `animateur_contact` (V135) : la fiche est lue par le scénario, les exports et
-- le MCP, et ce suivi ne sort dans aucun d'eux. La fiche supprimée l'emporte
-- (cascade), l'édition supprimée aussi.

CREATE TABLE animateur_autorisation (
    edition_id VARCHAR(64) COLLATE "C" NOT NULL,
    animateur_id VARCHAR(64) COLLATE "C" NOT NULL,
    type VARCHAR(30) COLLATE "C" NOT NULL,
    etat VARCHAR(20) NOT NULL,
    date_etat DATE,
    modifie_le TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (edition_id, animateur_id, type),
    FOREIGN KEY (edition_id, animateur_id) REFERENCES animateur (edition_id, id) ON DELETE CASCADE,
    CHECK (type IN ('INSPECTION_TRAVAIL', 'REPRESENTANT_LEGAL')),
    CHECK (etat IN ('DEMANDEE', 'RECUE', 'SANS_OBJET')),
    CHECK ((etat IN ('DEMANDEE', 'RECUE')) = (date_etat IS NOT NULL))
);
