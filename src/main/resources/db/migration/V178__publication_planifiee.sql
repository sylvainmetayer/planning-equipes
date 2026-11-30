-- La publication planifiée : le plan est publié tout de suite, les messages
-- partent à l'heure choisie. Une seule en attente par édition : planifier de
-- nouveau, ou republier avant l'heure, remplace l'heure et les cibles, et c'est
-- le plan publié à l'heure dite qui est envoyé (un seul message par personne).
--
-- Dates et états seulement, jamais de contenu : les phrases d'un envoi restent
-- dans `publication_destinataire`, l'issue par personne dans `envoi_planning`.
-- `cibles` liste des identifiants d'animateurs (JSON), NULL pour tout le monde ;
-- l'instant est stocké en UTC, l'écran le lit dans le fuseau de l'instance.
--
-- L'état est en base : un redémarrage ne perd rien, le balayage horaire des
-- notifications reprend ce qui est échu. Elle cascade avec l'édition et avec
-- l'instantané qu'elle a publié.
CREATE TABLE publication_planifiee (
    edition_id  VARCHAR(64) NOT NULL REFERENCES edition (id) ON DELETE CASCADE,
    id          BIGSERIAL,
    snapshot_id BIGINT NOT NULL,
    envoyer_le  TIMESTAMPTZ NOT NULL,
    cibles      TEXT,
    -- EN_ATTENTE, EN_COURS, ENVOYEE, ANNULEE, MANQUEE, EDITION_INACTIVE ou SANS_OBJET.
    etat        VARCHAR(24) NOT NULL,
    envoyes     INTEGER,
    echecs      INTEGER,
    cree_le     TIMESTAMPTZ NOT NULL DEFAULT now(),
    -- Quand l'état a changé : ce qui date une prise en charge restée sans suite.
    etat_le     TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (edition_id, id),
    FOREIGN KEY (edition_id, snapshot_id) REFERENCES version_plan (edition_id, id) ON DELETE CASCADE
);

-- La clé vers l'instantané : l'effacer d'un plan cascade ici, il faut pouvoir la retrouver sans balayer.
CREATE INDEX idx_publication_planifiee_snapshot ON publication_planifiee (edition_id, snapshot_id);

CREATE UNIQUE INDEX uq_publication_planifiee_attente ON publication_planifiee (edition_id) WHERE etat = 'EN_ATTENTE';
