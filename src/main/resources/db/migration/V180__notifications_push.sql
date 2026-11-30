-- Les appareils d'un animateur qui ont activé les notifications push depuis son
-- espace (fonction expérimentale), et l'issue de chaque envoi.
--
-- Un abonnement est un secret : l'adresse du service de push désigne un
-- téléphone, et qui la connaît peut lui écrire. Elle est donc chiffrée au repos
-- (AES-GCM, la clé des secrets de webhook), avec les deux clés du navigateur ;
-- seule son empreinte SHA-256 reste lisible, pour reconnaître l'appareil qui se
-- réinscrit ou se retire sans jamais déchiffrer. Un même appareil prêté à une
-- autre personne change de titulaire à sa réinscription : l'empreinte est
-- unique dans l'édition.
--
-- Suit la fiche (cascade) : la fiche supprimée, ou l'édition, emporte ses
-- abonnements, qui ne figurent dans aucun export, dump ni duplication. Pas de
-- `modifie_le` : un abonnement ne se modifie pas, il se remplace.
CREATE TABLE abonnement_push (
    edition_id       VARCHAR(64) NOT NULL,
    id               BIGSERIAL,
    animateur_id     VARCHAR(64) NOT NULL,
    empreinte        CHAR(64)    NOT NULL,
    adresse_chiffree TEXT        NOT NULL,
    cles_chiffrees   TEXT        NOT NULL,
    cree_le          TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (edition_id, id),
    UNIQUE (edition_id, empreinte),
    FOREIGN KEY (edition_id, animateur_id) REFERENCES animateur (edition_id, id) ON DELETE CASCADE
);

CREATE INDEX idx_abonnement_push_animateur ON abonnement_push (edition_id, animateur_id);

-- L'issue de chaque notification, comme envoi_mail : l'id de l'animateur, le
-- fait notifié (`type`), l'état et la catégorie d'un échec, la date. Jamais
-- l'adresse de l'appareil, jamais le contenu, jamais la réponse du service de
-- push, qui cite couramment l'adresse.
CREATE TABLE envoi_push (
    edition_id      VARCHAR(64) NOT NULL REFERENCES edition (id) ON DELETE CASCADE,
    id              BIGSERIAL,
    animateur_id    VARCHAR(64) NOT NULL,
    -- PUBLICATION, RAPPEL_VEILLE, REPONSE_SIGNALEMENT ou REGROUPEMENT.
    type            VARCHAR(32) NOT NULL,
    -- ENVOYE, EXPIRE (l'abonnement est supprimé) ou ECHEC.
    statut          VARCHAR(16) NOT NULL,
    -- TEMPORAIRE, REFUSE, ADRESSE_INTERDITE ou ILLISIBLE, sur un échec seulement.
    categorie_echec VARCHAR(32),
    envoye_le       TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (edition_id, id)
);

CREATE INDEX idx_envoi_push_animateur ON envoi_push (edition_id, animateur_id, envoye_le DESC);
