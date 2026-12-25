-- Seconde barrière de cloisonnement par édition, dans PostgreSQL (7.0).
--
-- L'application ne se connecte plus avec le compte qui possède les tables mais
-- avec un compte limité, membre du groupe `planning_application` : sur chaque
-- table métier, une politique de ligne ne lui montre que l'édition posée sur
-- la connexion (`app.edition_id`, posée à chaque emprunt dans le pool). Sans
-- édition posée, elle ne voit aucune ligne. Le propriétaire (migrations, pg_dump,
-- cascade de la suppression d'une édition) ignore les politiques : pas de FORCE.
--
-- Le compte de connexion est créé par l'hébergeur, hors migration :
--   CREATE ROLE planning_app LOGIN PASSWORD '…' IN ROLE planning_application;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'planning_application') THEN
        CREATE ROLE planning_application NOLOGIN;
    END IF;
END
$$;

GRANT USAGE ON SCHEMA public TO planning_application;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO planning_application;
GRANT USAGE, SELECT, UPDATE ON ALL SEQUENCES IN SCHEMA public TO planning_application;
-- L'historique des migrations reste au propriétaire : l'application le lit (contrôle de compatibilité au
-- démarrage), jamais ne l'écrit.
REVOKE INSERT, UPDATE, DELETE ON flyway_schema_history FROM planning_application;
ALTER DEFAULT PRIVILEGES IN SCHEMA public
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO planning_application;
ALTER DEFAULT PRIVILEGES IN SCHEMA public
    GRANT USAGE, SELECT, UPDATE ON SEQUENCES TO planning_application;

DO $$
DECLARE
    t text;
BEGIN
    FOREACH t IN ARRAY ARRAY[
            'stand',
            'animateur',
            'creneau',
            'emplacement',
            'typologie',
            'contrainte_ad_hoc',
            'contrainte_animateur',
            'constraint_toggle',
            'ponderation_contrainte',
            'verrouillage_planning',
            'validation_journee',
            'note_siege',
            'parametres_legaux',
            'parametres_qualite',
            'parametres_solveur',
            'poste_affectation',
            'planning_resolution',
            'stand_typologie',
            'animateur_competence',
            'animateur_souhait',
            'animateur_jour_indispo',
            'animateur_contact',
            'animateur_autorisation',
            'stand_indisponibilite',
            'stand_ouverture',
            'stand_horaire',
            'stand_horaire_fenetre',
            'gabarit',
            'gabarit_vacation',
            'gabarit_date',
            'creneau_stand_ouvert',
            'demande_echange',
            'parametres_echange',
            'parametres_signalement',
            'espace_session',
            'espace_acces',
            'version_plan',
            'publication_destinataire',
            'envoi_planning',
            'publication_planifiee',
            'fermeture_stand_liberee',
            'envoi_mail',
            'abonnement_push',
            'envoi_push',
            'declaration_disponibilite',
            'declaration_coequipier',
            'signalement_absence',
            'signalement_manque',
            'parametres_collecte',
            'confirmation_planning',
            'parametres_notifications',
            'contact_organisation',
            'notification_planifiee',
            'journal_action',
            'verification_besoin',
            'consigne_edition',
            'consigne_edition_fenetre',
            'consigne_edition_ouverture',
            'consigne_edition_creneau',
            'prereglage_consigne',
            'prereglage_consigne_fenetre',
            'compteur_identifiant',
            'lien_affichage_mural',
            'lien_affichage_mural_emplacement',
            'parametres_meteo',
            'reglage_noms_responsable',
            'reglage_noms_stand',
            'meteo_etat',
            'sauvegarde_avant_vidage'
        ]
    LOOP
        EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
        EXECUTE format('DROP POLICY IF EXISTS edition_courante ON %I', t);
        EXECUTE format(
            'CREATE POLICY edition_courante ON %I'
            || ' USING (edition_id = current_setting(''app.edition_id'', true))'
            || ' WITH CHECK (edition_id = current_setting(''app.edition_id'', true))', t);
    END LOOP;
END
$$;

-- Les trois seuls passages par-dessus la barrière : un jeton arrive sur une URL
-- publique, sans édition à croire, et c'est lui qui la désigne. Les fonctions
-- tournent sous le propriétaire et ne rendent que l'édition et l'identifiant.
CREATE OR REPLACE FUNCTION resoudre_jeton_espace(p_token text)
RETURNS TABLE (edition_id text, id text, email text)
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public, pg_temp AS $f$
    SELECT a.edition_id::text, a.id::text, a.email::text FROM animateur a WHERE a.access_token = p_token
$f$;

CREATE OR REPLACE FUNCTION resoudre_jeton_abonnement(p_token text)
RETURNS TABLE (edition_id text, id text)
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public, pg_temp AS $f$
    SELECT a.edition_id::text, a.id::text FROM animateur a WHERE a.abonnement_token = p_token
$f$;

CREATE OR REPLACE FUNCTION resoudre_lien_mural(p_token_hash text)
RETURNS TABLE (edition_id text, edition_nom text, id bigint, libelle text,
               noms_complets boolean, restreint boolean)
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public, pg_temp AS $f$
    SELECT l.edition_id::text, e.nom::text, l.id::bigint, l.libelle::text, l.noms_complets, l.restreint
    FROM lien_affichage_mural l JOIN edition e ON e.id = l.edition_id
    WHERE l.token_hash = p_token_hash AND l.revoque_le IS NULL
$f$;

REVOKE ALL ON FUNCTION resoudre_jeton_espace(text) FROM PUBLIC;
REVOKE ALL ON FUNCTION resoudre_jeton_abonnement(text) FROM PUBLIC;
REVOKE ALL ON FUNCTION resoudre_lien_mural(text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION resoudre_jeton_espace(text) TO planning_application;
GRANT EXECUTE ON FUNCTION resoudre_jeton_abonnement(text) TO planning_application;
GRANT EXECUTE ON FUNCTION resoudre_lien_mural(text) TO planning_application;
