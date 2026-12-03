-- 6.0 retire le message libre à l'équipe : les envois déjà faits et le mot qui
-- restait affiché dans l'espace sont supprimés pour de bon. Seule une
-- sauvegarde antérieure permet de les retrouver.
--
-- `message_equipe_destinataire` référence `message_equipe` : elle part d'abord.
-- Le journal d'actions et `envoi_mail` gardent leurs lignes : elles ne portent
-- que le nom de l'action et l'issue d'un envoi, jamais le texte.
DROP TABLE message_equipe_destinataire;
DROP TABLE message_equipe;
