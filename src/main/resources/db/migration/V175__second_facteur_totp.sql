-- Second facteur TOTP (RFC 6238) d'un compte local, au choix du compte.
-- Instance entière, hors édition, comme compte. Une ligne = le second facteur
-- est actif : le secret n'est écrit qu'après un premier code valide, il n'y a
-- donc pas d'état « en attente ». Le secret est chiffré (AES-GCM, clé de
-- l'instance), jamais en clair ; dernier_pas est le dernier pas de 30 s accepté,
-- ce qui rend un code à usage unique (anti-rejeu).
CREATE TABLE compte_totp (
    compte_id      VARCHAR(64) PRIMARY KEY REFERENCES compte (id),
    secret_chiffre TEXT NOT NULL,
    dernier_pas    BIGINT NOT NULL,
    cree_le        TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Codes de secours : l'empreinte seule, une ligne par code encore valable.
-- Un code utilisé est supprimé ; une nouvelle série les supprime tous.
CREATE TABLE compte_totp_secours (
    compte_id VARCHAR(64) NOT NULL REFERENCES compte (id),
    code_hash VARCHAR(64) NOT NULL,
    PRIMARY KEY (compte_id, code_hash)
);
