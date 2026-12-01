-- Qui une fermeture de stand « maintenant » a libéré, pour que la liste survive à un
-- rechargement de l'écran Aujourd'hui : une ligne par personne et par stand fermé, jamais
-- une identité (le nom et le téléphone se lisent sur la fiche, à l'affichage).
--
-- `heure_debut` et `heure_fin` sont les heures que la personne a perdues sur ce stand : « replacée » se
-- lit à la demande, quand elle tient un siège qui les recouvre.
--
-- Une ligne ne vaut que pour sa journée et jusqu'à la levée de la fermeture de son stand :
-- la levée les supprime, et la fermeture suivante purge celles des journées passées.
-- Le stand et la fiche sont des clés étrangères en cascade : supprimer l'un emporte la ligne.
-- Ni la duplication d'une édition ni un fichier scénario ne la copient ; elle part avec
-- l'édition qu'on supprime (cascade) et figure dans la sauvegarde d'une base entière.
CREATE TABLE fermeture_stand_liberee (
    edition_id  VARCHAR(64) NOT NULL REFERENCES edition (id) ON DELETE CASCADE,
    jour        DATE        NOT NULL,
    stand_id    VARCHAR(64) NOT NULL,
    animateur_id  VARCHAR(64) NOT NULL,
    heure_debut TIME NOT NULL,
    heure_fin   TIME NOT NULL,
    PRIMARY KEY (edition_id, jour, stand_id, animateur_id),
    FOREIGN KEY (edition_id, stand_id) REFERENCES stand (edition_id, id) ON DELETE CASCADE,
    FOREIGN KEY (edition_id, animateur_id) REFERENCES animateur (edition_id, id) ON DELETE CASCADE
);

-- Les clés étrangères se suivent par leur référençant : la suppression d'un stand ou d'une fiche
-- ne parcourt pas la table.
CREATE INDEX idx_fermeture_stand_liberee_stand_id ON fermeture_stand_liberee (edition_id, stand_id);
CREATE INDEX idx_fermeture_stand_liberee_animateur_id ON fermeture_stand_liberee (edition_id, animateur_id);
