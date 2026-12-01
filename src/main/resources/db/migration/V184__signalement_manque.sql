-- « Il manque quelqu'un » : ce qu'un responsable de stand signale à la régie
-- depuis sa vue, sur une vacation de SON stand. Une information, jamais une
-- écriture du plan ni du réalisé : l'organisation la voit sur l'écran
-- Aujourd'hui et la classe (traite_le).
--
-- La vacation est désignée par le stand et sa fenêtre, jamais par une
-- personne : ni nom, ni texte libre, ni motif. Qui tient le siège, l'écran
-- Aujourd'hui le sait déjà. La ligne suit le stand (cascade) et disparaît avec
-- l'édition.
CREATE TABLE signalement_manque (
    edition_id VARCHAR(64) NOT NULL REFERENCES edition (id) ON DELETE CASCADE,
    id         BIGSERIAL,
    stand_id   VARCHAR(64) NOT NULL,
    debut      TIMESTAMP   NOT NULL,
    fin        TIMESTAMP   NOT NULL,
    signale_le TIMESTAMPTZ NOT NULL DEFAULT now(),
    traite_le  TIMESTAMPTZ,
    PRIMARY KEY (edition_id, id),
    FOREIGN KEY (edition_id, stand_id) REFERENCES stand (edition_id, id) ON DELETE CASCADE
);

-- Un seul signalement ouvert par vacation : deux clics laissent une ligne.
CREATE UNIQUE INDEX idx_signalement_manque_ouvert
    ON signalement_manque (edition_id, stand_id, debut)
    WHERE traite_le IS NULL;

CREATE INDEX idx_signalement_manque_stand ON signalement_manque (edition_id, stand_id);
