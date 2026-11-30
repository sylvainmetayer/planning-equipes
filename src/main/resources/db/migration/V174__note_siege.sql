-- Une note libre sur un siège du plan (280 caractères).
--
-- Rangée par la clé naturelle du siège (stand, jour, horaires effectifs —
-- ADR 0025), jamais par l'identifiant d'un siège : un calcul réécrit tous les
-- sièges, la note reste là et se retrouve sur le siège de même clé. Si ce siège
-- n'existe plus, la note est « orpheline » : montrée comme telle et
-- supprimable, jamais rattachée ailleurs.
--
-- Sans clé étrangère vers `stand` : l'import d'un dump supprime puis recrée les
-- stands, et une cascade effacerait les notes que l'on veut justement garder.
-- Suit l'édition : supprimée avec elle (cascade), recopiée par aucune
-- duplication (comme les sièges, c'est une donnée du plan).
CREATE TABLE note_siege (
    edition_id  VARCHAR(64)  NOT NULL REFERENCES edition (id) ON DELETE CASCADE,
    stand_id    VARCHAR(64)  NOT NULL,
    jour        DATE         NOT NULL,
    heure_debut TIME         NOT NULL,
    heure_fin   TIME         NOT NULL,
    texte       VARCHAR(280) NOT NULL CHECK (char_length(btrim(texte)) > 0),
    modifie_le  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (edition_id, stand_id, jour, heure_debut, heure_fin)
);
