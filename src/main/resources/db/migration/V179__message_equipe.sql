-- Les messages de l'organisation à l'équipe : un envoi, son périmètre et ce
-- qu'il est devenu — jamais ce qu'il disait au-delà de sa durée d'affichage.
--
-- Une ligne par envoi. `cle` est la clé d'idempotence tirée par l'écran : la
-- première requête qui l'insère envoie, la seconde (un double clic) trouve la
-- ligne et est refusée. Le périmètre (TOUS, JOUR, STAND, SILENCIEUX, CATEGORIE)
-- et sa valeur (une date, un identifiant de stand ou de catégorie) disent à qui,
-- pas ce qui a été dit ; les issues par personne sont dans `envoi_mail`, qui ne
-- garde ni texte ni adresse.
--
-- `mot_sujet` et `mot_texte` portent le « mot de l'organisation » affiché en
-- tête de l'espace de ses destinataires (`message_equipe_destinataire`, écrite à l'envoi
-- pour un message qui a un mot : le périmètre a pu changer depuis) jusqu'à `mot_jusqu_au` (inclus, dans le fuseau de
-- l'instance). Sans date, rien n'est gardé. Une fois la date passée, le balayage
-- horaire vide les deux colonnes : le texte libre peut contenir des données
-- personnelles et ne survit pas à son affichage. La ligne reste, comme journal.
--
-- Ni la duplication d'une édition ni un fichier scénario ne la copient : un message
-- envoyé appartient à l'édition qui l'a envoyé. Elle part avec l'édition qu'on supprime
-- (cascade) et figure dans la sauvegarde d'une base entière.
CREATE TABLE message_equipe (
    edition_id    VARCHAR(64) NOT NULL REFERENCES edition (id) ON DELETE CASCADE,
    id            BIGSERIAL,
    cle           VARCHAR(64) NOT NULL,
    envoye_le     TIMESTAMPTZ NOT NULL DEFAULT now(),
    perimetre     VARCHAR(16) NOT NULL,
    valeur        VARCHAR(64),
    destinataires INTEGER NOT NULL,
    envoyes       INTEGER,
    sans_email    INTEGER,
    echecs        INTEGER,
    mot_sujet     VARCHAR(200),
    mot_texte     TEXT,
    mot_jusqu_au  DATE,
    PRIMARY KEY (edition_id, id)
);

CREATE UNIQUE INDEX uq_message_equipe_cle ON message_equipe (edition_id, cle);

-- Ceux à qui un message avec un mot était adressé, « sans e-mail » compris : le mot
-- ne s'affiche qu'à eux. Les identifiants seuls, comme envoi_mail ; la ligne part avec
-- le message, ou avec la fiche, et le balayage des mots l'efface avec le texte.
CREATE TABLE message_equipe_destinataire (
    edition_id   VARCHAR(64) NOT NULL REFERENCES edition (id) ON DELETE CASCADE,
    message_id   BIGINT NOT NULL,
    animateur_id VARCHAR(64) NOT NULL,
    PRIMARY KEY (edition_id, message_id, animateur_id),
    FOREIGN KEY (edition_id, message_id) REFERENCES message_equipe (edition_id, id) ON DELETE CASCADE,
    FOREIGN KEY (edition_id, animateur_id) REFERENCES animateur (edition_id, id) ON DELETE CASCADE
);

CREATE INDEX idx_message_equipe_destinataire_animateur ON message_equipe_destinataire (edition_id, animateur_id);
