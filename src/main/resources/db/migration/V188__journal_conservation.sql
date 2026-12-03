-- Le journal de conservation : ce que l'application a purgé ou pseudonymisé
-- d'elle-même, une ligne par opération, pour le registre des traitements.
--
-- Une table de l'instance, sans `edition_id` ni clé étrangère : la ligne qui
-- dit « l'édition E3 a été purgée » doit survivre à E3. Elle ne porte jamais
-- un nom, jamais une adresse : la nature de l'opération, sa date, le nombre
-- d'objets touchés (au total et table par table), l'identifiant de l'édition
-- ou du compte concerné, et le compte qui a agi quand c'est une personne.
--
-- `nature` n'a volontairement pas de CHECK : les demandes d'accès et
-- d'effacement d'une personne s'y inscriront avec leurs propres natures, sans
-- migration. Le code (ConservationNature) est la liste.
--
-- En ajout seul, hors de l'export SQL (comme journal_connexion : une trace
-- d'exploitation de cette instance qu'un import ne doit pas effacer), et hors
-- de la purge : elle ne contient aucune donnée personnelle.
CREATE TABLE journal_conservation (
    id            BIGSERIAL   PRIMARY KEY,
    survenu_le    TIMESTAMPTZ NOT NULL DEFAULT now(),
    nature        VARCHAR(40) NOT NULL,
    -- L'édition ou le compte visé : un identifiant, jamais un nom.
    objet_id      VARCHAR(64) COLLATE "C",
    nombre_objets INTEGER     NOT NULL,
    -- Le détail par table, {"animateur": 150, ...}.
    detail        JSONB,
    -- Qui a demandé, quand c'est une personne : l'id d'un compte. NULL = l'application.
    compte_id     VARCHAR(64) COLLATE "C"
);

CREATE INDEX idx_journal_conservation_recent ON journal_conservation (survenu_le DESC, id DESC);
