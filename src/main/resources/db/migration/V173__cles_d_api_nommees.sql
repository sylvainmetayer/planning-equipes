-- Clés d'API nommées, à portée limitée (rôle et éditions), pour /api et /mcp.
-- Instance entière, hors édition, comme mcp_cle et webhook. Jamais la valeur :
-- son empreinte SHA-256 seulement, la clé n'est montrée qu'une fois, à la
-- création ou à la rotation ; prefixe n'en garde que les premiers caractères,
-- pour reconnaître une clé à l'écran.
--
-- Une clé est révoquée (revoquee_le), jamais supprimée : le journal peut ainsi
-- encore dire laquelle a agi. Une rotation fait de l'ancienne empreinte
-- empreinte_precedente, valable jusqu'à precedente_expire_le (recouvrement).
CREATE TABLE cle_api (
    id                      TEXT PRIMARY KEY,
    nom                     TEXT NOT NULL,
    role                    TEXT NOT NULL CHECK (role IN ('LECTEUR', 'ORGANISATEUR')),
    prefixe                 TEXT NOT NULL,
    empreinte               TEXT NOT NULL UNIQUE,
    empreinte_precedente    TEXT UNIQUE,
    precedente_expire_le    TIMESTAMPTZ,
    cree_le                 TIMESTAMPTZ NOT NULL,
    expire_le               TIMESTAMPTZ,
    revoquee_le             TIMESTAMPTZ,
    derniere_utilisation_le TIMESTAMPTZ,
    dernier_refus_le        TIMESTAMPTZ
);

-- Le périmètre : les éditions que la clé voit. Sans clé étrangère vers edition :
-- l'import d'un dump supprime puis recrée les éditions, et une cascade
-- effacerait au passage les clés de l'instance qui reçoit. Une édition disparue
-- n'ouvre plus rien, sans erreur.
CREATE TABLE cle_api_edition (
    cle_id     TEXT NOT NULL REFERENCES cle_api (id) ON DELETE CASCADE,
    edition_id TEXT NOT NULL,
    PRIMARY KEY (cle_id, edition_id)
);
