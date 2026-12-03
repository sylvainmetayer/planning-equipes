package dev.sylvain.planning.service.journal;

import dev.sylvain.planning.service.journal.ActionJournalisee.Entite;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Every action the application knows how to write down, and how it reads in
 * French — the business inventory of the history, the same way
 * {@code ConstraintCatalog} is the business inventory of the solver's rules.
 *
 * <p>Three maps, and the split is the point. {@link #ACTIONS} says what an
 * action <em>is</em>; {@link #ROUTES} and {@link #OUTILS} say which entry
 * point performs it — the REST resource method, and the MCP tool. The same
 * action reached both ways writes the same line, because an organiser reading
 * the history should not have to know whether a stand was created from a
 * screen or by an assistant.</p>
 *
 * <p>{@link #SANS_TRACE} is the fourth list and the one that keeps the other
 * three honest: a {@code POST} that computes and writes nothing — a preview, a
 * simulation, a dry-run analysis — is <b>not</b> an action, and saying so here
 * with a reason is what allows {@code JournalCoverageStructurelleTest} to
 * fail on any write entry point that is in neither list. Nothing can be left
 * out by simply forgetting it.</p>
 *
 * <p>The admin form login is not an action of this catalogue:
 * {@code /j_security_check} is handled before JAX-RS, in no edition, and its
 * logins, failures and lockouts go to the instance's own journal,
 * {@link LoginJournalService} (ADR 0076).</p>
 */
public final class CatalogueActions {

    private CatalogueActions() {}

    // The action codes, each named in more than one map below: a typo is then a compile error.
    private static final String ANIMATEUR_CREE = "ANIMATEUR_CREE";
    private static final String ANIMATEUR_MODIFIE = "ANIMATEUR_MODIFIE";
    private static final String ANIMATEUR_SUPPRIME = "ANIMATEUR_SUPPRIME";
    private static final String ANIMATEUR_JETON_REGENERE = "ANIMATEUR_JETON_REGENERE";
    private static final String PERSONNE_EXPORTEE = "PERSONNE_EXPORTEE";
    private static final String PERSONNE_ANONYMISEE = "PERSONNE_ANONYMISEE";
    private static final String PERSONNE_SUPPRIMEE = "PERSONNE_SUPPRIMEE";
    private static final String ANIMATEURS_IMPORTES = "ANIMATEURS_IMPORTES";
    private static final String ANIMATEUR_COMPETENCES_GRILLE = "ANIMATEUR_COMPETENCES_GRILLE";
    private static final String ANIMATEURS_RELANCES = "ANIMATEURS_RELANCES";
    private static final String ANIMATEUR_JOUR_INDISPONIBLE = "ANIMATEUR_JOUR_INDISPONIBLE";
    private static final String ANIMATEUR_JOUR_DISPONIBLE = "ANIMATEUR_JOUR_DISPONIBLE";
    private static final String STAND_CREE = "STAND_CREE";
    private static final String STAND_MODIFIE = "STAND_MODIFIE";
    private static final String STAND_SUPPRIME = "STAND_SUPPRIME";
    private static final String STAND_HORAIRE_AJOUTE = "STAND_HORAIRE_AJOUTE";
    private static final String STAND_HORAIRES_EFFACES = "STAND_HORAIRES_EFFACES";
    private static final String STAND_PLAGE_AJOUTEE = "STAND_PLAGE_AJOUTEE";
    private static final String STAND_PLAGES_EFFACEES = "STAND_PLAGES_EFFACEES";
    private static final String OUVERTURES_SAISIES = "OUVERTURES_SAISIES";
    private static final String CRENEAU_CREE = "CRENEAU_CREE";
    private static final String CRENEAU_MODIFIE = "CRENEAU_MODIFIE";
    private static final String CRENEAU_SUPPRIME = "CRENEAU_SUPPRIME";
    private static final String CRENEAUX_SUPPRIMES = "CRENEAUX_SUPPRIMES";
    private static final String CRENEAUX_GENERES = "CRENEAUX_GENERES";
    private static final String JOURNEE_TYPE_CREEE = "JOURNEE_TYPE_CREEE";
    private static final String JOURNEE_TYPE_MODIFIEE = "JOURNEE_TYPE_MODIFIEE";
    private static final String JOURNEE_TYPE_DEFINIE = "JOURNEE_TYPE_DEFINIE";
    private static final String JOURNEE_TYPE_SUPPRIMEE = "JOURNEE_TYPE_SUPPRIMEE";
    private static final String CALENDRIER_JOURNEES_TYPES_MODIFIE = "CALENDRIER_JOURNEES_TYPES_MODIFIE";
    private static final String JOURNEES_TYPES_RECONNUES = "JOURNEES_TYPES_RECONNUES";
    private static final String EMPLACEMENT_CREE = "EMPLACEMENT_CREE";
    private static final String EMPLACEMENT_MODIFIE = "EMPLACEMENT_MODIFIE";
    private static final String EMPLACEMENT_SUPPRIME = "EMPLACEMENT_SUPPRIME";
    private static final String TYPOLOGIE_CREEE = "TYPOLOGIE_CREEE";
    private static final String TYPOLOGIE_MODIFIEE = "TYPOLOGIE_MODIFIEE";
    private static final String TYPOLOGIE_SUPPRIMEE = "TYPOLOGIE_SUPPRIMEE";
    private static final String AJUSTEMENT_CREE = "AJUSTEMENT_CREE";
    private static final String AJUSTEMENT_SUPPRIME = "AJUSTEMENT_SUPPRIME";
    private static final String VERROU_POSE = "VERROU_POSE";
    private static final String VERROU_RETIRE = "VERROU_RETIRE";
    private static final String JOURNEE_ETAT_CHANGE = "JOURNEE_ETAT_CHANGE";
    private static final String JOURNEES_ETAT_CHANGE = "JOURNEES_ETAT_CHANGE";
    private static final String NOTE_SIEGE_ENREGISTREE = "NOTE_SIEGE_ENREGISTREE";
    private static final String NOTE_SIEGE_SUPPRIMEE = "NOTE_SIEGE_SUPPRIMEE";
    private static final String CONSIGNE_POSEE = "CONSIGNE_POSEE";
    private static final String CONSIGNE_LEVEE = "CONSIGNE_LEVEE";
    private static final String PREREGLAGE_CONSIGNE_ENREGISTRE = "PREREGLAGE_CONSIGNE_ENREGISTRE";
    private static final String PREREGLAGE_CONSIGNE_SUPPRIME = "PREREGLAGE_CONSIGNE_SUPPRIME";
    private static final String EDITION_CREEE = "EDITION_CREEE";
    private static final String EDITION_RENOMMEE = "EDITION_RENOMMEE";
    private static final String EDITION_DUPLIQUEE = "EDITION_DUPLIQUEE";
    private static final String EDITION_ACTIVEE = "EDITION_ACTIVEE";
    private static final String EDITION_DESACTIVEE = "EDITION_DESACTIVEE";
    private static final String EDITION_SUPPRIMEE = "EDITION_SUPPRIMEE";
    private static final String PHASE_CHANGEE = "PHASE_CHANGEE";
    private static final String STRUCTURE_DEBLOQUEE = "STRUCTURE_DEBLOQUEE";
    private static final String STRUCTURE_REFIGEE = "STRUCTURE_REFIGEE";
    private static final String SOLVE_LANCE = "SOLVE_LANCE";
    private static final String VERIFICATION_BESOIN_LANCEE = "VERIFICATION_BESOIN_LANCEE";
    private static final String SOLVE_INCREMENTAL_LANCE = "SOLVE_INCREMENTAL_LANCE";
    private static final String SOLVE_ARRETE = "SOLVE_ARRETE";
    private static final String JOB_SUPPRIME = "JOB_SUPPRIME";
    private static final String PLANNING_REINITIALISE = "PLANNING_REINITIALISE";
    private static final String PLANNING_RESTAURE_SAUVEGARDE = "PLANNING_RESTAURE_SAUVEGARDE";
    private static final String SAUVEGARDE_VIDAGE_SUPPRIMEE = "SAUVEGARDE_VIDAGE_SUPPRIMEE";
    private static final String AFFECTATION_DEPLACEE = "AFFECTATION_DEPLACEE";
    private static final String AFFECTATION_POSEE = "AFFECTATION_POSEE";
    private static final String ABSENCE_ENREGISTREE = "ABSENCE_ENREGISTREE";
    private static final String ABSENCE_ANNULEE = "ABSENCE_ANNULEE";
    private static final String STANDS_FERMES_MAINTENANT = "STANDS_FERMES_MAINTENANT";
    private static final String FERMETURE_MAINTENANT_LEVEE = "FERMETURE_MAINTENANT_LEVEE";
    private static final String EMPECHEMENT_SIGNALE = "EMPECHEMENT_SIGNALE";
    private static final String NOTIFICATIONS_PUSH_ACTIVEES = "NOTIFICATIONS_PUSH_ACTIVEES";
    private static final String NOTIFICATIONS_PUSH_DESACTIVEES = "NOTIFICATIONS_PUSH_DESACTIVEES";
    private static final String EMPECHEMENT_RETIRE = "EMPECHEMENT_RETIRE";
    private static final String EMPECHEMENT_TRAITE = "EMPECHEMENT_TRAITE";
    private static final String EMPECHEMENT_CLASSE = "EMPECHEMENT_CLASSE";
    private static final String MANQUE_SIGNALE = "MANQUE_SIGNALE";
    private static final String MANQUE_CLASSE = "MANQUE_CLASSE";
    private static final String SIGNALEMENTS_CONFIGURES = "SIGNALEMENTS_CONFIGURES";
    private static final String INSTANTANE_CAPTURE = "INSTANTANE_CAPTURE";
    private static final String INSTANTANE_RESTAURE = "INSTANTANE_RESTAURE";
    private static final String INSTANTANE_SUPPRIME = "INSTANTANE_SUPPRIME";
    private static final String PLANNING_PUBLIE = "PLANNING_PUBLIE";
    private static final String MESSAGE_EQUIPE_ENVOYE = "MESSAGE_EQUIPE_ENVOYE";
    private static final String PUBLICATION_PLANIFIEE = "PUBLICATION_PLANIFIEE";
    private static final String PUBLICATION_PLANIFIEE_ANNULEE = "PUBLICATION_PLANIFIEE_ANNULEE";
    private static final String PUBLICATION_PLANIFIEE_ENVOYEE = "PUBLICATION_PLANIFIEE_ENVOYEE";
    private static final String PLANNING_ENVOYE = "PLANNING_ENVOYE";
    private static final String MAIL_TEST_ENVOYE = "MAIL_TEST_ENVOYE";
    private static final String KPI_SUPPRIME = "KPI_SUPPRIME";
    private static final String EXPORT_PDF = "EXPORT_PDF";
    private static final String EXPORT_PDF_ANIMATEUR = "EXPORT_PDF_ANIMATEUR";
    private static final String EXPORT_ICS = "EXPORT_ICS";
    private static final String EXPORT_ICS_ANIMATEUR = "EXPORT_ICS_ANIMATEUR";
    private static final String EXPORT_ARCHIVE = "EXPORT_ARCHIVE";
    private static final String EXPORT_HEURES = "EXPORT_HEURES";
    private static final String EXPORT_BASE = "EXPORT_BASE";
    private static final String EXPORT_PDF_GLOBAL = "EXPORT_PDF_GLOBAL";
    private static final String EXPORT_FEUILLE_REGIE = "EXPORT_FEUILLE_REGIE";
    private static final String EXPORT_REFERENTIELS = "EXPORT_REFERENTIELS";
    private static final String EXPORT_SCENARIO = "EXPORT_SCENARIO";
    private static final String EXPORT_EQUITE = "EXPORT_EQUITE";
    private static final String EXPORT_RELECTURE = "EXPORT_RELECTURE";
    private static final String EXPORT_INTENDANCE = "EXPORT_INTENDANCE";
    private static final String EXPORT_ARCHIVE_EVENEMENT = "EXPORT_ARCHIVE_EVENEMENT";
    private static final String EXPORT_FORMATION = "EXPORT_FORMATION";
    private static final String CONFORMITE_CONSULTEE = "CONFORMITE_CONSULTEE";
    private static final String EXPORT_CONFORMITE_PDF = "EXPORT_CONFORMITE_PDF";
    private static final String EXPORT_CONFORMITE_CSV = "EXPORT_CONFORMITE_CSV";
    private static final String CONTACTS_CONSULTES = "CONTACTS_CONSULTES";
    private static final String CONTACT_URGENCE_CONSULTE = "CONTACT_URGENCE_CONSULTE";
    private static final String AUTORISATION_MINEUR_MODIFIEE = "AUTORISATION_MINEUR_MODIFIEE";
    private static final String CONTACTS_MODIFIES = "CONTACTS_MODIFIES";
    private static final String CONTACTS_MODIFIES_PAR_ANIMATEUR = "CONTACTS_MODIFIES_PAR_ANIMATEUR";
    private static final String TELEPHONE_MODIFIE_PAR_ANIMATEUR = "TELEPHONE_MODIFIE_PAR_ANIMATEUR";
    private static final String EXPORT_LISTE_ANIMATEURS = "EXPORT_LISTE_ANIMATEURS";
    private static final String EXPORT_REALISE = "EXPORT_REALISE";
    private static final String EXPORT_DELTA_EDITIONS = "EXPORT_DELTA_EDITIONS";
    private static final String EXPORT_JOURNAL_ACTIONS = "EXPORT_JOURNAL_ACTIONS";
    private static final String EXPORT_JOURNAL_CONNEXIONS = "EXPORT_JOURNAL_CONNEXIONS";
    private static final String SCENARIO_IMPORTE = "SCENARIO_IMPORTE";
    private static final String BASE_IMPORTEE = "BASE_IMPORTEE";
    private static final String PARAMETRES_MODIFIES = "PARAMETRES_MODIFIES";
    private static final String PARAMETRES_LEGAUX_MODIFIES = "PARAMETRES_LEGAUX_MODIFIES";
    private static final String PARAMETRES_QUALITE_MODIFIES = "PARAMETRES_QUALITE_MODIFIES";
    private static final String PARAMETRES_SOLVEUR_MODIFIES = "PARAMETRES_SOLVEUR_MODIFIES";
    private static final String PARAMETRES_NOTIFICATIONS_MODIFIES = "PARAMETRES_NOTIFICATIONS_MODIFIES";
    private static final String PARAMETRES_METEO_MODIFIES = "PARAMETRES_METEO_MODIFIES";
    private static final String CONTACT_ORGANISATION_MODIFIE = "CONTACT_ORGANISATION_MODIFIE";
    private static final String REGLAGE_RESPONSABLES_MODIFIE = "REGLAGE_RESPONSABLES_MODIFIE";
    private static final String AVIS_RESPONSABLES_MODIFIES = "AVIS_RESPONSABLES_MODIFIES";
    private static final String CONTRAINTE_ACTIVEE = "CONTRAINTE_ACTIVEE";
    private static final String CONTRAINTE_DESACTIVEE = "CONTRAINTE_DESACTIVEE";
    private static final String CONTRAINTE_PONDEREE = "CONTRAINTE_PONDEREE";
    private static final String CONTRAINTE_NIVEAU = "CONTRAINTE_NIVEAU";
    private static final String SAUVEGARDE_BASCULEE = "SAUVEGARDE_BASCULEE";
    private static final String SAUVEGARDE_MANUELLE = "SAUVEGARDE_MANUELLE";
    private static final String DATE_JOUR_J_FORCEE = "DATE_JOUR_J_FORCEE";
    private static final String CLE_MCP_REVELEE = "CLE_MCP_REVELEE";
    private static final String CLE_MCP_ROTEE = "CLE_MCP_ROTEE";
    private static final String CLE_API_CREEE = "CLE_API_CREEE";
    private static final String CLE_API_RENOUVELEE = "CLE_API_RENOUVELEE";
    private static final String CLE_API_REVOQUEE = "CLE_API_REVOQUEE";
    private static final String AFFICHAGE_MURAL_CREE = "AFFICHAGE_MURAL_CREE";
    private static final String AFFICHAGE_MURAL_REVOQUE = "AFFICHAGE_MURAL_REVOQUE";
    private static final String WEBHOOK_CREE = "WEBHOOK_CREE";
    private static final String WEBHOOK_MODIFIE = "WEBHOOK_MODIFIE";
    private static final String WEBHOOK_SUPPRIME = "WEBHOOK_SUPPRIME";
    private static final String WEBHOOK_SECRET_REGENERE = "WEBHOOK_SECRET_REGENERE";
    private static final String WEBHOOK_TESTE = "WEBHOOK_TESTE";
    private static final String WEBHOOK_LIVRAISON_RENVOYEE = "WEBHOOK_LIVRAISON_RENVOYEE";
    private static final String COLLECTE_CONFIGUREE = "COLLECTE_CONFIGUREE";
    private static final String LIENS_COLLECTE_ENVOYES = "LIENS_COLLECTE_ENVOYES";
    private static final String DECLARATION_APPLIQUEE = "DECLARATION_APPLIQUEE";
    private static final String DECLARATION_REFUSEE = "DECLARATION_REFUSEE";
    private static final String COVOITURAGE_VALIDE = "COVOITURAGE_VALIDE";
    private static final String COVOITURAGE_ECARTE = "COVOITURAGE_ECARTE";
    private static final String COVOITURAGE_ANNULE = "COVOITURAGE_ANNULE";
    private static final String COVOITURAGE_DEMANDE = "COVOITURAGE_DEMANDE";
    private static final String DECLARATION_SOUMISE = "DECLARATION_SOUMISE";
    private static final String FOIRE_CONFIGUREE = "FOIRE_CONFIGUREE";
    private static final String ECHANGE_ACCEPTE = "ECHANGE_ACCEPTE";
    private static final String ECHANGE_REFUSE = "ECHANGE_REFUSE";
    private static final String ECHANGE_SOUMIS = "ECHANGE_SOUMIS";
    private static final String ECHANGE_ACCORDE = "ECHANGE_ACCORDE";
    private static final String ECHANGE_DECLINE = "ECHANGE_DECLINE";
    private static final String PLANNING_CONFIRME = "PLANNING_CONFIRME";
    private static final String ABONNEMENT_CREE = "ABONNEMENT_CREE";
    private static final String ABONNEMENT_ANNULE = "ABONNEMENT_ANNULE";
    private static final String CODE_ESPACE_DEMANDE = "CODE_ESPACE_DEMANDE";
    private static final String SESSION_ESPACE_OUVERTE = "SESSION_ESPACE_OUVERTE";
    private static final String DECONNEXION = "DECONNEXION";
    private static final String COMPTE_CREE = "COMPTE_CREE";
    private static final String RESPONSABLES_INVITES = "RESPONSABLES_INVITES";
    private static final String COMPTE_DESACTIVE = "COMPTE_DESACTIVE";
    private static final String COMPTE_REACTIVE = "COMPTE_REACTIVE";
    private static final String COMPTE_INVITE = "COMPTE_INVITE";
    private static final String COMPTE_REINITIALISE = "COMPTE_REINITIALISE";
    private static final String HABILITATION_ACCORDEE = "HABILITATION_ACCORDEE";
    private static final String HABILITATION_RETIREE = "HABILITATION_RETIREE";
    private static final String TOTP_ACTIVE = "TOTP_ACTIVE";
    private static final String TOTP_DESACTIVE = "TOTP_DESACTIVE";
    private static final String TOTP_REINITIALISE = "TOTP_REINITIALISE";
    private static final String TOTP_CODES_SECOURS_GENERES = "TOTP_CODES_SECOURS_GENERES";
    private static final String TELECHARGEMENT_ESPACE_PDF = "TELECHARGEMENT_ESPACE_PDF";
    private static final String TELECHARGEMENT_ESPACE_ICS = "TELECHARGEMENT_ESPACE_ICS";

    // Reasons shared by several untracked entry points.
    private static final String ANALYSE_FICHIER = "analyse préalable d'un fichier, n'écrit rien";
    private static final String FICHIER_EXEMPLE = "télécharge un fichier d'exemple";
    private static final String PREVISUALISATION = "prévisualisation, n'écrit rien";

    private static final Map<String, ActionJournalisee> ACTIONS = new LinkedHashMap<>();

    private static void action(String code, String libelle, Entite entite) {
        ACTIONS.put(code, new ActionJournalisee(code, libelle, entite, false, false));
    }

    /**
     * Same, for an action that changes <b>what a solve would be given</b>: a
     * referential, an ad hoc adjustment, a lock, a parameter, a rule. Those
     * are the ones that make an already-persisted plan out of date, and the
     * two factories are what lets the solver screen say <em>what</em> changed
     * under « des données de référence ont été modifiées » rather than only
     * that something did. An export, a send, a snapshot or a solve itself
     * stays on {@link #action}: it moves the plan or leaves with a copy of it,
     * it does not move the problem.
     */
    private static void changesData(String code, String libelle, Entite entite) {
        ACTIONS.put(code, new ActionJournalisee(code, libelle, entite, true, false));
    }

    /**
     * Same, for a file leaving the application: an export from the
     * administration, a download from an espace. Never {@code changesData}
     * — leaving with a copy moves no problem — and flagged {@code export},
     * which is what the history's « Exports » filter selects on.
     */
    private static void export(String code, String libelle, Entite entite) {
        ACTIONS.put(code, new ActionJournalisee(code, libelle, entite, false, true));
    }

    static {
        /* ------------------------ Animateurs ------------------------ */
        changesData(ANIMATEUR_CREE, "Animateur ajouté", Entite.ANIMATEUR);
        changesData(ANIMATEUR_MODIFIE, "Fiche animateur modifiée", Entite.ANIMATEUR);
        changesData(ANIMATEUR_SUPPRIME, "Animateur supprimé", Entite.ANIMATEUR);
        action(ANIMATEUR_JETON_REGENERE, "Lien d'espace régénéré", Entite.ANIMATEUR);
        // The requests of one person (ADR 0146): the line names no fiche, the journal of conservation holds the counts.
        export(PERSONNE_EXPORTEE, "Données d'une personne exportées à sa demande", Entite.ANIMATEUR);
        changesData(PERSONNE_ANONYMISEE, "Personne anonymisée à sa demande", Entite.ANIMATEUR);
        changesData(PERSONNE_SUPPRIMEE, "Personne effacée à sa demande", Entite.ANIMATEUR);
        changesData(ANIMATEURS_IMPORTES, "Animateurs importés depuis un fichier", Entite.ANIMATEUR);
        changesData(ANIMATEUR_COMPETENCES_GRILLE, "Grille des compétences enregistrée", Entite.ANIMATEUR);
        action(ANIMATEURS_RELANCES, "Animateurs relancés à la main", Entite.ANIMATEUR);
        // The off day moves what a solve is given, and its seats of that day
        // may be freed with it: both halves are one line.
        changesData(
                ANIMATEUR_JOUR_INDISPONIBLE,
                "Jour indisponible posé depuis la fiche (sièges de ce jour libérés)",
                Entite.ANIMATEUR);
        changesData(ANIMATEUR_JOUR_DISPONIBLE, "Jour indisponible levé depuis la fiche", Entite.ANIMATEUR);

        /* -------------------------- Stands -------------------------- */
        changesData(STAND_CREE, "Stand ajouté", Entite.STAND);
        changesData(STAND_MODIFIE, "Stand modifié", Entite.STAND);
        changesData(STAND_SUPPRIME, "Stand supprimé", Entite.STAND);
        changesData(STAND_HORAIRE_AJOUTE, "Horaire de stand ajouté", Entite.STAND);
        changesData(STAND_HORAIRES_EFFACES, "Horaires de stand effacés", Entite.STAND);
        changesData(STAND_PLAGE_AJOUTEE, "Plage d'ouverture ou de fermeture ajoutée", Entite.STAND);
        changesData(STAND_PLAGES_EFFACEES, "Plages d'un stand effacées", Entite.STAND);
        changesData(OUVERTURES_SAISIES, "Grille des ouvertures enregistrée", Entite.STAND);

        /* ------------------------ Timeslots ------------------------- */
        changesData(CRENEAU_CREE, "Créneau ajouté", Entite.CRENEAU);
        changesData(CRENEAU_MODIFIE, "Créneau modifié", Entite.CRENEAU);
        changesData(CRENEAU_SUPPRIME, "Créneau supprimé", Entite.CRENEAU);
        changesData(CRENEAUX_SUPPRIMES, "Créneaux supprimés en lot", Entite.CRENEAU);
        changesData(CRENEAUX_GENERES, "Créneaux générés (gabarits, horaires des stands ou récurrence)", Entite.CRENEAU);
        // Day templates (ADR 0032): a template or its calendar changes nothing
        // the solver reads until applied; applying does, recognising does not.
        action(JOURNEE_TYPE_CREEE, "Journée type ajoutée", Entite.CRENEAU);
        action(JOURNEE_TYPE_MODIFIEE, "Journée type modifiée", Entite.CRENEAU);
        action(JOURNEE_TYPE_DEFINIE, "Journée type définie", Entite.CRENEAU);
        action(JOURNEE_TYPE_SUPPRIMEE, "Journée type supprimée", Entite.CRENEAU);
        action(CALENDRIER_JOURNEES_TYPES_MODIFIE, "Calendrier des journées types modifié", Entite.CRENEAU);
        action(JOURNEES_TYPES_RECONNUES, "Journées types reconnues depuis les créneaux", Entite.CRENEAU);

        /* -------------- Locations and game categories --------------- */
        changesData(EMPLACEMENT_CREE, "Emplacement ajouté", Entite.EMPLACEMENT);
        changesData(EMPLACEMENT_MODIFIE, "Emplacement modifié", Entite.EMPLACEMENT);
        changesData(EMPLACEMENT_SUPPRIME, "Emplacement supprimé", Entite.EMPLACEMENT);
        changesData(TYPOLOGIE_CREEE, "Typologie de jeu ajoutée", Entite.TYPOLOGIE);
        changesData(TYPOLOGIE_MODIFIEE, "Typologie de jeu modifiée", Entite.TYPOLOGIE);
        changesData(TYPOLOGIE_SUPPRIMEE, "Typologie de jeu supprimée", Entite.TYPOLOGIE);

        /* --------------- Ad hoc adjustments and locks --------------- */
        changesData(AJUSTEMENT_CREE, "Ajustement manuel ajouté", Entite.AJUSTEMENT);
        changesData(AJUSTEMENT_SUPPRIME, "Ajustement manuel supprimé", Entite.AJUSTEMENT);
        changesData(VERROU_POSE, "Verrouillage posé", Entite.VERROUILLAGE);
        changesData(VERROU_RETIRE, "Verrouillage retiré", Entite.VERROUILLAGE);
        // A reading changes nothing a solve is given — it says a human went
        // over that day — so neither of these is `changesData`, even when the
        // validation lays a lock down: that lock writes its own VERROU_POSE.
        // The state of a day (ADR 0121) lays the day lock down when it
        // freezes, and lifts it when it leaves the frozen state: what a solve
        // is given may change, hence changesData.
        changesData(JOURNEE_ETAT_CHANGE, "État de la journée changé", Entite.PLANNING);
        // One line per batch (the range and the state), never one per day nor the comment.
        changesData(JOURNEES_ETAT_CHANGE, "États de plusieurs journées changés", Entite.PLANNING);
        // The text is free and may name somebody: only the field name is recorded, and no solve reads a note.
        action(NOTE_SIEGE_ENREGISTREE, "Note de siège enregistrée", Entite.PLANNING);
        action(NOTE_SIEGE_SUPPRIMEE, "Note de siège supprimée", Entite.PLANNING);
        // A consigne (issue #4) changes which seats a solve is given — a band
        // closed for every stand, openings chosen, créneaux added to the grid
        // — hence changesData. A preset changes nothing until a consigne is
        // made from it.
        changesData(CONSIGNE_POSEE, "Consigne d'édition posée ou modifiée", Entite.PLANNING);
        changesData(CONSIGNE_LEVEE, "Consigne d'édition levée", Entite.PLANNING);
        action(PREREGLAGE_CONSIGNE_ENREGISTRE, "Préréglage de consigne enregistré", Entite.PLANNING);
        action(PREREGLAGE_CONSIGNE_SUPPRIME, "Préréglage de consigne supprimé", Entite.PLANNING);

        /* ------------------------- Editions ------------------------- */
        action(EDITION_CREEE, "Édition créée", Entite.EDITION);
        action(EDITION_RENOMMEE, "Édition renommée", Entite.EDITION);
        action(EDITION_DUPLIQUEE, "Édition dupliquée", Entite.EDITION);
        action(EDITION_ACTIVEE, "Édition activée", Entite.EDITION);
        action(EDITION_DESACTIVEE, "Édition désactivée", Entite.EDITION);
        action(EDITION_SUPPRIMEE, "Édition supprimée", Entite.EDITION);
        // The phase of the edition (ADR 0115) moves no data a solve reads: it
        // only refuses the writes to come, hence action().
        action(PHASE_CHANGEE, "Phase de l'édition changée", Entite.EDITION);
        action(STRUCTURE_DEBLOQUEE, "Structure de l'édition publiée débloquée", Entite.EDITION);
        action(STRUCTURE_REFIGEE, "Structure de l'édition publiée refigée", Entite.EDITION);

        /* ------------------- The planning itself -------------------- */
        action(SOLVE_LANCE, "Calcul lancé", Entite.PLANNING);
        action(SOLVE_INCREMENTAL_LANCE, "Replanification incrémentale lancée", Entite.PLANNING);
        action(SOLVE_ARRETE, "Calcul arrêté", Entite.PLANNING);
        action(JOB_SUPPRIME, "Tâche de calcul retirée", Entite.PLANNING);
        // The machine a solve runs on instead of here (ADR 0086): the two
        // gestures of an operator. What the application does to it on its own
        // — started for a solve, stopped once idle — belongs to no edition
        // and is in the log, not here.
        // A solve of a made-up team (ADR 0071): it touches neither the plan
        // nor the problem, but an organiser sizing a team comes back to read
        // the trail of sizes tried — the launch is theirs, the end the
        // application's, and both name the check, whose figures the history
        // joins at read time.
        action(VERIFICATION_BESOIN_LANCEE, "Vérification du besoin lancée", Entite.VERIFICATION_BESOIN);
        changesData(PLANNING_REINITIALISE, "Données de référence effacées", Entite.PLANNING);
        // Its locks move what a solve is given, like any VERROU_POSE.
        changesData(PLANNING_RESTAURE_SAUVEGARDE, "Sauvegarde avant vidage restaurée", Entite.PLANNING);
        action(SAUVEGARDE_VIDAGE_SUPPRIMEE, "Sauvegarde avant vidage supprimée", Entite.PLANNING);
        action(AFFECTATION_DEPLACEE, "Affectation déplacée à la main", Entite.PLANNING);
        action(AFFECTATION_POSEE, "Siège attribué à la main", Entite.PLANNING);
        action(ABSENCE_ENREGISTREE, "Absence déclarée en mode jour J", Entite.PLANNING);
        action(ABSENCE_ANNULEE, "Absence levée en mode jour J", Entite.PLANNING);
        action(STANDS_FERMES_MAINTENANT, "Stands fermés pour la suite de la journée", Entite.PLANNING);
        action(FERMETURE_MAINTENANT_LEVEE, "Fermeture d'un stand levée en mode jour J", Entite.PLANNING);
        action(EMPECHEMENT_SIGNALE, "Empêchement signalé depuis l'espace", Entite.PLANNING);
        action(
                NOTIFICATIONS_PUSH_ACTIVEES,
                "Notifications activées sur un appareil, depuis l'espace",
                Entite.ANIMATEUR);
        action(
                NOTIFICATIONS_PUSH_DESACTIVEES,
                "Notifications désactivées sur un appareil, depuis l'espace",
                Entite.ANIMATEUR);
        action(EMPECHEMENT_RETIRE, "Empêchement retiré depuis l'espace", Entite.PLANNING);
        action(EMPECHEMENT_TRAITE, "Empêchement constaté : absence marquée", Entite.PLANNING);
        action(EMPECHEMENT_CLASSE, "Empêchement classé", Entite.PLANNING);
        // Written by SignalementManqueService in the active edition (the responsable's request names none).
        action(MANQUE_SIGNALE, "Manque signalé sur une vacation par un responsable de stand", Entite.PLANNING);
        action(MANQUE_CLASSE, "Manque signalé par un responsable de stand : classé", Entite.PLANNING);
        action(SIGNALEMENTS_CONFIGURES, "Signalements d'empêchement activés ou désactivés", Entite.EDITION);

        /* -------------- Snapshots, publication, sends --------------- */
        action(INSTANTANE_CAPTURE, "Instantané du planning capturé", Entite.INSTANTANE);
        action(INSTANTANE_RESTAURE, "Planning restauré depuis un instantané", Entite.INSTANTANE);
        action(INSTANTANE_SUPPRIME, "Instantané supprimé", Entite.INSTANTANE);
        action(PLANNING_PUBLIE, "Planning publié aux animateurs", Entite.PLANNING);
        action(MESSAGE_EQUIPE_ENVOYE, "Message de l'organisation envoyé à l'équipe", Entite.PLANNING);
        action(PUBLICATION_PLANIFIEE, "Messages de publication planifiés pour plus tard", Entite.PLANNING);
        action(PUBLICATION_PLANIFIEE_ANNULEE, "Envoi planifié des messages de publication annulé", Entite.PLANNING);
        action(PUBLICATION_PLANIFIEE_ENVOYEE, "Envoi planifié des messages de publication avancé", Entite.PLANNING);
        action(
                "PUBLICATION_PLANIFIEE_MANQUEE",
                "Envoi planifié manqué : le serveur était arrêté trop longtemps",
                Entite.PLANNING);
        action("PUBLICATION_DIFFEREE", "Message de publication différé pour une personne", Entite.ANIMATEUR);
        action("PUBLICATION_ECHEC", "Envoi du planning publié en échec pour une personne", Entite.ANIMATEUR);
        action(PLANNING_ENVOYE, "Planning envoyé à un animateur", Entite.ANIMATEUR);
        action(MAIL_TEST_ENVOYE, "Mail de test envoyé", Entite.PARAMETRES);
        action(KPI_SUPPRIME, "Ligne d'historique KPI supprimée", Entite.PLANNING);

        /* ------------------------- Exports -------------------------- */
        // Every download that leaves with somebody's data writes a line, the
        // GETs included: « qui a sorti la liste des bénévoles, et quand » is
        // the question the history must answer for as long as it keeps rows.
        // Declared through `export`, never `action`: the flag it sets is what
        // the history's « Exports » filter selects on.
        export(EXPORT_PDF, "Plannings exportés en PDF", Entite.PLANNING);
        // The RH right's reads: written by RhService in the edition the report is about, never by the
        // response filter (an RH account names its edition in the path, not in the header).
        action(CONFORMITE_CONSULTEE, "Rapport de conformité consulté", Entite.PLANNING);
        export(EXPORT_CONFORMITE_PDF, "Rapport de conformité exporté en PDF", Entite.PLANNING);
        export(EXPORT_CONFORMITE_CSV, "Rapport de conformité exporté en CSV", Entite.PLANNING);
        action(CONTACTS_CONSULTES, "Contacts d'urgence et représentants légaux consultés", Entite.PLANNING);
        // Written by RhService.emergencyContacts, like the RH reads: a plain GET is no route of this catalogue.
        action(CONTACT_URGENCE_CONSULTE, "Contact d'urgence d'un animateur consulté", Entite.ANIMATEUR);
        action(AUTORISATION_MINEUR_MODIFIEE, "Autorisation d'un mineur de moins de 16 ans modifiée", Entite.ANIMATEUR);
        action(CONTACTS_MODIFIES, "Contacts d'une fiche animateur modifiés par l'organisation", Entite.ANIMATEUR);
        action(
                CONTACTS_MODIFIES_PAR_ANIMATEUR,
                "Contacts d'une fiche animateur modifiés par l'animateur",
                Entite.ANIMATEUR);
        changesData(TELEPHONE_MODIFIE_PAR_ANIMATEUR, "Numéro de téléphone corrigé par l'animateur", Entite.ANIMATEUR);
        export(EXPORT_PDF_ANIMATEUR, "Planning d'un animateur exporté en PDF", Entite.ANIMATEUR);
        export(EXPORT_ICS, "Plannings exportés en calendrier", Entite.PLANNING);
        export(EXPORT_ICS_ANIMATEUR, "Planning d'un animateur exporté en calendrier", Entite.ANIMATEUR);
        export(EXPORT_ARCHIVE, "Archive complète des plannings exportée", Entite.PLANNING);
        export(EXPORT_HEURES, "Heures exportées en CSV", Entite.PLANNING);
        export(EXPORT_BASE, "Base de données exportée", Entite.SAUVEGARDE);
        export(EXPORT_PDF_GLOBAL, "Planning global exporté en PDF", Entite.PLANNING);
        export(EXPORT_FEUILLE_REGIE, "Feuille de régie (avec téléphones) exportée en PDF", Entite.PLANNING);
        export(EXPORT_REFERENTIELS, "Référentiels exportés en CSV", Entite.PLANNING);
        export(EXPORT_SCENARIO, "Scénario de l'édition exporté en YAML", Entite.PLANNING);
        export(EXPORT_EQUITE, "Rapport d'équité exporté en CSV", Entite.PLANNING);
        export(EXPORT_RELECTURE, "Relecture avant envoi exportée en CSV", Entite.PLANNING);
        // The whole grid, every animateur at once: it bears on the edition,
        // not on one fiche.
        export(EXPORT_INTENDANCE, "Intendance des repas exportée en CSV", Entite.PLANNING);
        // Several of the exports above in one ZIP: one line, naming the parts it
        // carried, rather than one per file nobody downloaded on its own.
        export(EXPORT_ARCHIVE_EVENEMENT, "Archive de fin d'événement exportée", Entite.PLANNING);
        export(EXPORT_FORMATION, "Plan de formation exporté en CSV", Entite.PLANNING);
        // Built in the browser from the rows the screen shows: the file never
        // reaches the server, the screen announces it before saving it.
        export(EXPORT_LISTE_ANIMATEURS, "Liste des animateurs exportée en CSV", Entite.PLANNING);
        // Counts only, no person: journalled all the same, like every file
        // that leaves the application.
        export(EXPORT_REALISE, "Réalisé vs planifié exporté en CSV", Entite.PLANNING);
        // Ids and field names, no person named: journalled like every file
        // that leaves, against the edition compared from.
        export(EXPORT_DELTA_EDITIONS, "Différences entre deux éditions exportées en CSV", Entite.EDITION);
        // The journals themselves, leaving the purge: the line carries the
        // period asked for, never a line of what was exported.
        export(EXPORT_JOURNAL_ACTIONS, "Historique des actions exporté en CSV", null);
        export(EXPORT_JOURNAL_CONNEXIONS, "Journal des connexions exporté en CSV", null);

        /* ------------------ Imports and scenarios ------------------- */
        changesData(SCENARIO_IMPORTE, "Scénario importé", Entite.PLANNING);
        changesData(BASE_IMPORTEE, "Base de données restaurée depuis un fichier", Entite.SAUVEGARDE);

        /* ------------------------- Settings ------------------------- */
        changesData(PARAMETRES_MODIFIES, "Paramètres modifiés", Entite.PARAMETRES);
        changesData(PARAMETRES_LEGAUX_MODIFIES, "Paramètres légaux modifiés", Entite.PARAMETRES);
        changesData(PARAMETRES_QUALITE_MODIFIES, "Paramètres de qualité modifiés", Entite.PARAMETRES);
        changesData(PARAMETRES_SOLVEUR_MODIFIES, "Paramètres du calcul modifiés", Entite.PARAMETRES);
        action(PARAMETRES_NOTIFICATIONS_MODIFIES, "Paramètres de notifications modifiés", Entite.PARAMETRES);
        action(PARAMETRES_METEO_MODIFIES, "Réglages de l'alerte météo modifiés", Entite.PARAMETRES);
        action(CONTACT_ORGANISATION_MODIFIE, "Contact de l'organisation modifié", Entite.PARAMETRES);
        action(
                REGLAGE_RESPONSABLES_MODIFIE,
                "Visibilité des noms pour les responsables de stand modifiée",
                Entite.PARAMETRES);
        action(AVIS_RESPONSABLES_MODIFIES, "Mails aux responsables de stand modifiés", Entite.PARAMETRES);
        changesData(CONTRAINTE_ACTIVEE, "Contrainte activée", Entite.PARAMETRES);
        changesData(CONTRAINTE_DESACTIVEE, "Contrainte désactivée", Entite.PARAMETRES);
        changesData(CONTRAINTE_PONDEREE, "Poids d'une contrainte modifié", Entite.PARAMETRES);
        changesData(CONTRAINTE_NIVEAU, "Niveau d'une contrainte modifié", Entite.PARAMETRES);
        action(SAUVEGARDE_BASCULEE, "Sauvegarde nocturne suspendue ou reprise", Entite.SAUVEGARDE);
        action(SAUVEGARDE_MANUELLE, "Sauvegarde manuelle lancée", Entite.SAUVEGARDE);
        action(DATE_JOUR_J_FORCEE, "Date et heure simulées", Entite.PARAMETRES);
        action(CLE_MCP_REVELEE, "Clé MCP révélée", Entite.PARAMETRES);
        action(CLE_MCP_ROTEE, "Clé MCP renouvelée", Entite.PARAMETRES);
        // The named API keys (ADR 0136): the line carries the key's id, never its name or its value.
        action(CLE_API_CREEE, "Clé d'API créée", Entite.PARAMETRES);
        action(CLE_API_RENOUVELEE, "Clé d'API renouvelée", Entite.PARAMETRES);
        action(CLE_API_REVOQUEE, "Clé d'API révoquée", Entite.PARAMETRES);
        // A link that opens a screen without a session is a credential handed
        // out: who made it and who closed it belong in the history. The screen's
        // own reads, once a minute, do not — see MuralResource.
        action(AFFICHAGE_MURAL_CREE, "Lien d'affichage mural créé", Entite.PARAMETRES);
        action(AFFICHAGE_MURAL_REVOQUE, "Lien d'affichage mural révoqué", Entite.PARAMETRES);
        // The webhooks of the instance (ADR 0074): an edit records the names of
        // the fields it changed — never the address, never a secret.
        action(WEBHOOK_CREE, "Webhook créé", Entite.PARAMETRES);
        action(WEBHOOK_MODIFIE, "Webhook modifié", Entite.PARAMETRES);
        action(WEBHOOK_SUPPRIME, "Webhook supprimé", Entite.PARAMETRES);
        action(WEBHOOK_SECRET_REGENERE, "Secret de signature d'un webhook régénéré", Entite.PARAMETRES);
        action(WEBHOOK_TESTE, "Webhook testé", Entite.PARAMETRES);
        action(WEBHOOK_LIVRAISON_RENVOYEE, "Livraison d'un webhook renvoyée", Entite.PARAMETRES);

        /* ---------- Availability, swaps, espace animateur ----------- */
        action(COLLECTE_CONFIGUREE, "Fenêtre de collecte des disponibilités configurée", Entite.DISPONIBILITE);
        action(
                LIENS_COLLECTE_ENVOYES,
                "Liens d'espace envoyés pendant la collecte des disponibilités",
                Entite.DISPONIBILITE);
        changesData(DECLARATION_APPLIQUEE, "Déclaration de disponibilités appliquée", Entite.DISPONIBILITE);
        action(DECLARATION_REFUSEE, "Déclaration de disponibilités refusée", Entite.DISPONIBILITE);
        changesData(COVOITURAGE_VALIDE, "Arrivée groupée validée", Entite.DISPONIBILITE);
        action(COVOITURAGE_ECARTE, "Covoiturage écarté", Entite.DISPONIBILITE);
        changesData(COVOITURAGE_ANNULE, "Arrivée groupée annulée", Entite.DISPONIBILITE);
        action(COVOITURAGE_DEMANDE, "Covoiturage demandé depuis l'espace", Entite.DISPONIBILITE);
        action(DECLARATION_SOUMISE, "Disponibilités déclarées depuis l'espace", Entite.DISPONIBILITE);
        action(FOIRE_CONFIGUREE, "Foire au planning configurée", Entite.ECHANGE);
        action(ECHANGE_ACCEPTE, "Demande d'échange acceptée", Entite.ECHANGE);
        action(ECHANGE_REFUSE, "Demande d'échange refusée", Entite.ECHANGE);
        action(ECHANGE_SOUMIS, "Demande d'échange soumise depuis l'espace", Entite.ECHANGE);
        action(ECHANGE_ACCORDE, "Échange accepté par le collègue sollicité", Entite.ECHANGE);
        action(ECHANGE_DECLINE, "Échange décliné par le collègue sollicité", Entite.ECHANGE);
        action(PLANNING_CONFIRME, "Planning confirmé depuis l'espace", Entite.ANIMATEUR);
        action(ABONNEMENT_CREE, "Abonnement au calendrier activé", Entite.ANIMATEUR);
        action(ABONNEMENT_ANNULE, "Abonnement au calendrier annulé", Entite.ANIMATEUR);
        action(CODE_ESPACE_DEMANDE, "Code d'accès à l'espace demandé", Entite.ANIMATEUR);
        action(SESSION_ESPACE_OUVERTE, "Session d'espace ouverte", Entite.ANIMATEUR);
        action(DECONNEXION, "Déconnexion", Entite.PARAMETRES);
        // Accounts and rights are instance-wide; they are filed under the
        // edition the administrator was working in, like the logout above.
        action(COMPTE_CREE, "Compte créé", Entite.PARAMETRES);
        // The lot itself; each account it creates, grants or invites also has its own line, as by hand.
        action(RESPONSABLES_INVITES, "Responsables de stand invités en lot", Entite.PARAMETRES);
        action(COMPTE_DESACTIVE, "Compte désactivé", Entite.PARAMETRES);
        action(COMPTE_REACTIVE, "Compte réactivé", Entite.PARAMETRES);
        action(COMPTE_INVITE, "Invitation à choisir un mot de passe envoyée", Entite.PARAMETRES);
        action(COMPTE_REINITIALISE, "Réinitialisation du mot de passe envoyée", Entite.PARAMETRES);
        // The second factor: the line carries the account's id, never a secret nor a code.
        action(TOTP_ACTIVE, "Second facteur activé", Entite.PARAMETRES);
        action(TOTP_DESACTIVE, "Second facteur désactivé", Entite.PARAMETRES);
        action(TOTP_CODES_SECOURS_GENERES, "Codes de secours du second facteur régénérés", Entite.PARAMETRES);
        action(TOTP_REINITIALISE, "Second facteur d'un compte réinitialisé", Entite.PARAMETRES);
        action(HABILITATION_ACCORDEE, "Habilitation accordée", Entite.PARAMETRES);
        action(HABILITATION_RETIREE, "Habilitation retirée", Entite.PARAMETRES);
        // One line per explicit download, never per page shown: « a-t-il bien
        // récupéré son planning ? » without turning the history into an
        // access log. The calendar subscription stays out — see SANS_TRACE.
        export(TELECHARGEMENT_ESPACE_PDF, "Planning téléchargé en PDF depuis l'espace", Entite.ANIMATEUR);
        export(TELECHARGEMENT_ESPACE_ICS, "Planning téléchargé en calendrier depuis l'espace", Entite.ANIMATEUR);

        /* ------------------ The application itself ------------------ */
        // The nightly sends are the only thing the application does on its own
        // that belongs to one edition, which is what a row needs. The backup
        // and the history purge are server-wide: filing them under whichever
        // edition happened to be current would be an invented fact, and both
        // already report themselves — the backup on the Paramètres screen, the
        // purge in the log. `chaqueActionEstAtteignable` keeps this honest by
        // failing on any entry no entry point can reach.
        action("NOTIFICATIONS_ENVOYEES", "Envois automatiques de nuit", Entite.PLANNING);
        // The first freeze of an edition's realised measure, by the nightly job
        // (ADR 0070): it belongs to one edition, and it happens once — the
        // nights after rewrite the same figures and record nothing.
        action("REALISE_FIGE", "Réalisé de fin d'événement figé", Entite.PLANNING);
        // The end of a staffing check, on its own thread: it belongs to the
        // edition it was started from, which the service enters to write it.
        action("VERIFICATION_BESOIN_TERMINEE", "Vérification du besoin terminée", Entite.VERIFICATION_BESOIN);
        // The morning weather query raised at least one alert (ADR 0074) — a
        // suggestion and an admin mail, never a consigne posed.
        action("ALERTE_METEO_LEVEE", "Alerte météo levée", Entite.PARAMETRES);
    }

    /**
     * REST entry points, keyed {@code SimpleClassName#methodName}. The key is
     * the method itself rather than its path: a route renamed in
     * {@code @Path} keeps its line, and a method renamed breaks the structural
     * test rather than silently stopping to journal.
     */
    private static final Map<String, String> ROUTES = new LinkedHashMap<>();

    /**
     * Routes recorded only when the caller proved who they are — see
     * {@link #recordedOnlyWhenProven(String)}.
     */
    private static final Set<String> SI_PROUVE = new LinkedHashSet<>();

    private static void route(String cle, String code) {
        ROUTES.put(cle, code);
    }

    static {
        route("AnimateurResource#createAnimateur", ANIMATEUR_CREE);
        route("AnimateurResource#updateAnimateur", ANIMATEUR_MODIFIE);
        route("AnimateurResource#deleteAnimateur", ANIMATEUR_SUPPRIME);
        route("AnimateurResource#regenerateAnimateurToken", ANIMATEUR_JETON_REGENERE);
        route("PersonRequestResource#export", PERSONNE_EXPORTEE);
        route("PersonRequestResource#anonymise", PERSONNE_ANONYMISEE);
        route("PersonRequestResource#erase", PERSONNE_SUPPRIMEE);
        route("AnimateurResource#importCsvAnimateurs", ANIMATEURS_IMPORTES);
        route("AnimateurResource#saveCompetencesGrid", ANIMATEUR_COMPETENCES_GRILLE);
        route("AnimateurResource#relancer", ANIMATEURS_RELANCES);
        route("AnimateurResource#markDayOff", ANIMATEUR_JOUR_INDISPONIBLE);
        route("AnimateurResource#cancelDayOff", ANIMATEUR_JOUR_DISPONIBLE);
        route("AnimateurResource#saveAuthorisation", AUTORISATION_MINEUR_MODIFIEE);

        route("StandResource#createStand", STAND_CREE);
        route("StandResource#updateStand", STAND_MODIFIE);
        route("StandResource#deleteStand", STAND_SUPPRIME);
        route("StandResource#addPlage", STAND_PLAGE_AJOUTEE);
        route("StandResource#removePlage", STAND_PLAGES_EFFACEES);
        route("StandResource#removePlagesOfDay", STAND_PLAGES_EFFACEES);
        route("OuvertureStandsResource#saisir", OUVERTURES_SAISIES);

        route("CreneauResource#createCreneau", CRENEAU_CREE);
        route("CreneauResource#updateCreneau", CRENEAU_MODIFIE);
        route("CreneauResource#deleteCreneau", CRENEAU_SUPPRIME);
        route("GenerateurCreneauxResource#createGabarit", JOURNEE_TYPE_CREEE);
        route("GenerateurCreneauxResource#updateGabarit", JOURNEE_TYPE_MODIFIEE);
        route("GenerateurCreneauxResource#deleteGabarit", JOURNEE_TYPE_SUPPRIMEE);
        route("GenerateurCreneauxResource#setCalendrier", CALENDRIER_JOURNEES_TYPES_MODIFIE);
        route("GenerateurCreneauxResource#withdraw", CALENDRIER_JOURNEES_TYPES_MODIFIE);
        route("GenerateurCreneauxResource#apply", CRENEAUX_GENERES);
        route("GenerateurCreneauxResource#reconnaitre", JOURNEES_TYPES_RECONNUES);

        route("EmplacementResource#createEmplacement", EMPLACEMENT_CREE);
        route("EmplacementResource#updateEmplacement", EMPLACEMENT_MODIFIE);
        route("EmplacementResource#deleteEmplacement", EMPLACEMENT_SUPPRIME);
        route("TypologieResource#createTypologie", TYPOLOGIE_CREEE);
        route("TypologieResource#updateTypologie", TYPOLOGIE_MODIFIEE);
        route("TypologieResource#deleteTypologie", TYPOLOGIE_SUPPRIMEE);

        route("ContrainteAdHocResource#createContrainteAdHoc", AJUSTEMENT_CREE);
        route("ContrainteAdHocResource#deleteContrainteAdHoc", AJUSTEMENT_SUPPRIME);
        route("VerrouillageResource#create", VERROU_POSE);
        route("VerrouillageResource#delete", VERROU_RETIRE);
        route("DayStateResource#set", JOURNEE_ETAT_CHANGE);
        route("DayStateResource#setBatch", JOURNEES_ETAT_CHANGE);
        route("NoteSiegeResource#save", NOTE_SIEGE_ENREGISTREE);
        route("NoteSiegeResource#delete", NOTE_SIEGE_SUPPRIMEE);
        route("ConsigneResource#poser", CONSIGNE_POSEE);
        route("ConsigneResource#lever", CONSIGNE_LEVEE);
        route("ConsigneResource#createPrereglage", PREREGLAGE_CONSIGNE_ENREGISTRE);
        route("ConsigneResource#updatePrereglage", PREREGLAGE_CONSIGNE_ENREGISTRE);
        route("ConsigneResource#deletePrereglage", PREREGLAGE_CONSIGNE_SUPPRIME);

        route("EditionResource#create", EDITION_CREEE);
        route("EditionResource#rename", EDITION_RENOMMEE);
        route("EditionResource#duplicate", EDITION_DUPLIQUEE);
        route("EditionResource#activate", EDITION_ACTIVEE);
        route("EditionResource#deactivate", EDITION_DESACTIVEE);
        route("EditionResource#delete", EDITION_SUPPRIMEE);
        route("EditionResource#setPhase", PHASE_CHANGEE);
        route("EditionResource#unblockStructure", STRUCTURE_DEBLOQUEE);
        route("EditionResource#refreezeStructure", STRUCTURE_REFIGEE);

        route("PlanningResource#solve", SOLVE_LANCE);
        route("PlanningResource#reset", PLANNING_REINITIALISE);
        route("PlanningResource#restoreWipeBackup", PLANNING_RESTAURE_SAUVEGARDE);
        route("PlanningResource#deleteWipeBackup", SAUVEGARDE_VIDAGE_SUPPRIMEE);
        route("SolverJobResource#solveAsync", SOLVE_LANCE);
        route("SolverJobResource#solveFromReferenceData", SOLVE_LANCE);
        route("StaffingResource#verify", VERIFICATION_BESOIN_LANCEE);
        route("SolverJobResource#solveIncremental", SOLVE_INCREMENTAL_LANCE);
        route("SolverJobResource#cancelJob", SOLVE_ARRETE);
        route("SolverJobResource#deleteJob", JOB_SUPPRIME);
        route("AffectationExplanationResource#applyDeplacement", AFFECTATION_DEPLACEE);
        route("AffectationExplanationResource#applyReparation", AFFECTATION_POSEE);
        route("AffectationExplanationResource#applyPlacement", AFFECTATION_POSEE);
        route("JourJResource#recordAbsence", ABSENCE_ENREGISTREE);
        route("JourJResource#cancelAbsence", ABSENCE_ANNULEE);
        route("JourJResource#close", STANDS_FERMES_MAINTENANT);
        route("JourJResource#lift", FERMETURE_MAINTENANT_LEVEE);
        route("JourJResource#treatAbsenceReport", EMPECHEMENT_TRAITE);
        route("JourJResource#fileAbsenceReport", EMPECHEMENT_CLASSE);
        route("JourJResource#configureAbsenceReports", SIGNALEMENTS_CONFIGURES);
        route("JourJResource#fileMissingReport", MANQUE_CLASSE);

        route("VersionPlanResource#capture", INSTANTANE_CAPTURE);
        route("VersionPlanResource#restore", INSTANTANE_RESTAURE);
        route("VersionPlanResource#delete", INSTANTANE_SUPPRIME);
        route("MessageEquipeResource#send", MESSAGE_EQUIPE_ENVOYE);
        route("PublicationResource#publier", PLANNING_PUBLIE);
        route("PublicationResource#planifier", PUBLICATION_PLANIFIEE);
        route("PublicationResource#cancelPlanned", PUBLICATION_PLANIFIEE_ANNULEE);
        route("PublicationResource#sendPlannedNow", PUBLICATION_PLANIFIEE_ENVOYEE);
        route("EnvoiPlanningResource#sendToOneAnimateur", PLANNING_ENVOYE);
        route("DebugResource#sendTestMail", MAIL_TEST_ENVOYE);
        route("MesuresEditionResource#deleteIndicator", KPI_SUPPRIME);

        route("PlanningExportResource#exportAllPdfZip", EXPORT_PDF);
        route("PlanningExportResource#exportAllPdfZipPersisted", EXPORT_PDF);
        route("PlanningExportResource#exportAnimateurPdf", EXPORT_PDF_ANIMATEUR);
        route("PlanningExportResource#exportAllIcsZip", EXPORT_ICS);
        route("PlanningExportResource#exportAnimateurIcs", EXPORT_ICS_ANIMATEUR);
        route("PlanningExportResource#exportAllBundleZip", EXPORT_ARCHIVE);
        route("PlanningExportResource#exportAllBundleZipPersisted", EXPORT_ARCHIVE);
        // Downloads are GETs, and journalled all the same: a dump, an archive
        // of the referentials or a nominative CSV carries people's data, and
        // leaving with it is an act. JournalCoverageStructurelleTest holds
        // every GET that answers a file to this list or to SANS_TRACE.
        route("DatabaseResource#export", EXPORT_BASE);
        route("PlanningHoursResource#exportCsv", EXPORT_HEURES);
        route("PlanningExportResource#exportGlobalPdf", EXPORT_PDF_GLOBAL);
        route("JourJResource#controlSheet", EXPORT_FEUILLE_REGIE);
        route("ReferenceDataResource#exportCsv", EXPORT_REFERENTIELS);
        route("PlanningResource#exportScenario", EXPORT_SCENARIO);
        // The scenario saved before a wipe (ADR 0084): the same file, from another moment.
        route("PlanningResource#downloadWipeBackup", EXPORT_SCENARIO);
        route("EquiteResource#exportCsv", EXPORT_EQUITE);
        route("PublicationResource#exportCsv", EXPORT_RELECTURE);
        route("PauseResource#exportIntendance", EXPORT_INTENDANCE);
        route("ArchiveEvenementResource#export", EXPORT_ARCHIVE_EVENEMENT);
        route("FormationResource#exportCsv", EXPORT_FORMATION);
        route("AnimateurResource#recordListExport", EXPORT_LISTE_ANIMATEURS);
        route("MesuresEditionResource#exportCsv", EXPORT_REALISE);
        route("EditionResource#exportDeltaCsv", EXPORT_DELTA_EDITIONS);
        route("HistoriqueResource#exportActions", EXPORT_JOURNAL_ACTIONS);
        route("HistoriqueResource#exportConnexions", EXPORT_JOURNAL_CONNEXIONS);
        route("DatabaseResource#importDump", BASE_IMPORTEE);
        route("ReferenceDataResource#importScenario", SCENARIO_IMPORTE);
        route("ReferenceDataResource#importScenarioFile", SCENARIO_IMPORTE);

        route("ParametresResource#updateLegal", PARAMETRES_LEGAUX_MODIFIES);
        route("ParametresResource#updateOrganisation", PARAMETRES_QUALITE_MODIFIES);
        route("ParametresResource#updateCalcul", PARAMETRES_SOLVEUR_MODIFIES);
        route("ParametresResource#updateNotifications", PARAMETRES_NOTIFICATIONS_MODIFIES);
        route("WeatherResource#update", PARAMETRES_METEO_MODIFIES);
        route("ParametresResource#updateContactOrganisation", CONTACT_ORGANISATION_MODIFIE);
        route("ReglageResponsablesResource#put", REGLAGE_RESPONSABLES_MODIFIE);
        route("ReglageResponsablesResource#putAvis", AVIS_RESPONSABLES_MODIFIES);
        route("ConstraintResource#setActif", CONTRAINTE_ACTIVEE);
        route("ConstraintResource#setPoids", CONTRAINTE_PONDEREE);
        route("ConstraintResource#setNiveau", CONTRAINTE_NIVEAU);
        route("BackupResource#setActive", SAUVEGARDE_BASCULEE);
        route("BackupResource#startManual", SAUVEGARDE_MANUELLE);
        route("HorlogeResource#setDateJourJ", DATE_JOUR_J_FORCEE);
        route("McpResource#reveal", CLE_MCP_REVELEE);
        route("McpResource#rotate", CLE_MCP_ROTEE);
        route("ApiKeyResource#create", CLE_API_CREEE);
        route("ApiKeyResource#rotate", CLE_API_RENOUVELEE);
        route("ApiKeyResource#revoke", CLE_API_REVOQUEE);
        route("AffichageMuralResource#create", AFFICHAGE_MURAL_CREE);
        route("AffichageMuralResource#revoke", AFFICHAGE_MURAL_REVOQUE);
        route("WebhookResource#create", WEBHOOK_CREE);
        route("WebhookResource#update", WEBHOOK_MODIFIE);
        route("WebhookResource#delete", WEBHOOK_SUPPRIME);
        route("WebhookResource#regenerateSecret", WEBHOOK_SECRET_REGENERE);
        route("WebhookResource#test", WEBHOOK_TESTE);
        route("WebhookResource#resend", WEBHOOK_LIVRAISON_RENVOYEE);
        route("AuthResource#logout", DECONNEXION);
        route("CompteResource#create", COMPTE_CREE);
        route("CompteResource#deactivate", COMPTE_DESACTIVE);
        route("CompteResource#reactivate", COMPTE_REACTIVE);
        route("CompteResource#resetTotp", TOTP_REINITIALISE);
        route("CompteTotpResource#confirm", TOTP_ACTIVE);
        route("CompteTotpResource#disable", TOTP_DESACTIVE);
        route("CompteTotpResource#regenerateBackupCodes", TOTP_CODES_SECOURS_GENERES);
        route("CompteResource#invite", COMPTE_INVITE);
        route("CompteResource#inviteResponsables", RESPONSABLES_INVITES);
        route("CompteResource#reset", COMPTE_REINITIALISE);
        route("CompteResource#grant", HABILITATION_ACCORDEE);
        route("CompteResource#withdraw", HABILITATION_RETIREE);

        route("DeclarationDisponibiliteResource#configure", COLLECTE_CONFIGUREE);
        route("DeclarationDisponibiliteResource#sendLinks", LIENS_COLLECTE_ENVOYES);
        route("DeclarationDisponibiliteResource#apply", DECLARATION_APPLIQUEE);
        route("DeclarationDisponibiliteResource#refuse", DECLARATION_REFUSEE);
        route("DeclarationDisponibiliteResource#validateCarpool", COVOITURAGE_VALIDE);
        route("DeclarationDisponibiliteResource#setCarpoolAside", COVOITURAGE_ECARTE);
        route("DeclarationDisponibiliteResource#cancelCarpool", COVOITURAGE_ANNULE);
        route("DemandeEchangeResource#configure", FOIRE_CONFIGUREE);
        route("DemandeEchangeResource#accept", ECHANGE_ACCEPTE);
        route("DemandeEchangeResource#refuse", ECHANGE_REFUSE);

        route("EspaceAnimateurResource#confirmerPlanning", PLANNING_CONFIRME);
        route("EspaceAnimateurResource#submit", ECHANGE_SOUMIS);
        route("EspaceAnimateurResource#grantReceivedDemande", ECHANGE_ACCORDE);
        route("EspaceAnimateurResource#declineReceivedDemande", ECHANGE_DECLINE);
        route("EspaceAnimateurResource#declarer", DECLARATION_SOUMISE);
        route("EspaceAnimateurResource#saveContacts", CONTACTS_MODIFIES_PAR_ANIMATEUR);
        route("EspaceAnimateurResource#saveTelephone", TELEPHONE_MODIFIE_PAR_ANIMATEUR);
        route("EspaceAnimateurResource#reportAbsence", EMPECHEMENT_SIGNALE);
        route("EspacePushResource#subscribe", NOTIFICATIONS_PUSH_ACTIVEES);
        route("EspacePushResource#unsubscribe", NOTIFICATIONS_PUSH_DESACTIVEES);
        route("EspaceAnimateurResource#withdrawAbsenceReport", EMPECHEMENT_RETIRE);
        route("EspaceAnimateurResource#requestCarpool", COVOITURAGE_DEMANDE);
        route("EspaceAnimateurResource#regenerateAbonnementToken", ABONNEMENT_CREE);
        route("EspaceAnimateurResource#cancel", ABONNEMENT_ANNULE);
        route("EspaceAnimateurResource#requestCode", CODE_ESPACE_DEMANDE);
        route("EspaceAnimateurResource#openSession", SESSION_ESPACE_OUVERTE);
        routeWhenProven("EspaceAnimateurResource#planningPdf", TELECHARGEMENT_ESPACE_PDF);
        routeWhenProven("EspaceAnimateurResource#planningIcs", TELECHARGEMENT_ESPACE_ICS);
    }

    /**
     * A {@code GET} on an open route, journalled only once the caller proved
     * who they are. A write refused there is worth a line — somebody tried to
     * change something — but a download is a read anyone can repeat for
     * free: an unknown token (404) or a missing session (401) would let any
     * visitor fill the table with lines naming nobody, unthrottled. Its
     * successes, and the refusals met by a proven animateur, still write.
     */
    private static void routeWhenProven(String cle, String code) {
        route(cle, code);
        SI_PROUVE.add(cle);
    }

    /**
     * MCP tools, keyed by their tool name — which is what an assistant calls
     * and what the operator would recognise.
     */
    private static final Map<String, String> OUTILS = new LinkedHashMap<>();

    private static void outil(String nom, String code) {
        OUTILS.put(nom, code);
    }

    static {
        outil("creer_animateur", ANIMATEUR_CREE);
        outil("modifier_animateur", ANIMATEUR_MODIFIE);
        outil("supprimer_animateur", ANIMATEUR_SUPPRIME);

        outil("creer_stand", STAND_CREE);
        outil("modifier_stand", STAND_MODIFIE);
        outil("supprimer_stand", STAND_SUPPRIME);
        // A dated plage (forme plage) and clearing the model (forme modele) state their own action (CurrentAction).
        outil("creer_horaire_stand", STAND_HORAIRE_AJOUTE);
        outil("supprimer_horaire_stand", STAND_PLAGES_EFFACEES);

        outil("creer_creneau", CRENEAU_CREE);
        outil("modifier_creneau", CRENEAU_MODIFIE);
        outil("supprimer_creneaux", CRENEAUX_SUPPRIMES);
        outil("modifier_gabarit", JOURNEE_TYPE_DEFINIE);
        outil("supprimer_gabarit", JOURNEE_TYPE_SUPPRIMEE);
        outil("appliquer_generateur_creneaux", CRENEAUX_GENERES);

        outil("creer_emplacement", EMPLACEMENT_CREE);
        outil("modifier_emplacement", EMPLACEMENT_MODIFIE);
        outil("supprimer_emplacement", EMPLACEMENT_SUPPRIME);
        outil("creer_typologie", TYPOLOGIE_CREEE);
        outil("modifier_typologie", TYPOLOGIE_MODIFIEE);
        outil("supprimer_typologie", TYPOLOGIE_SUPPRIMEE);

        outil("creer_contrainte_ad_hoc", AJUSTEMENT_CREE);
        outil("supprimer_contrainte_ad_hoc", AJUSTEMENT_SUPPRIME);
        outil("verrouiller", VERROU_POSE);
        outil("deverrouiller", VERROU_RETIRE);
        outil("modifier_etat_journee", JOURNEE_ETAT_CHANGE);
        outil("appliquer_consigne", CONSIGNE_POSEE);
        outil("supprimer_consigne", CONSIGNE_LEVEE);
        outil("modifier_prereglage_consigne", PREREGLAGE_CONSIGNE_ENREGISTRE);
        outil("supprimer_prereglage_consigne", PREREGLAGE_CONSIGNE_SUPPRIME);

        // A copy states its own action (CurrentAction); the empty edition is the default.
        outil("creer_edition", EDITION_CREEE);
        // An activation states its own action (CurrentAction); the renaming is the default.
        outil("modifier_edition", EDITION_RENOMMEE);
        outil("supprimer_edition", EDITION_SUPPRIMEE);
        outil("modifier_phase_edition", PHASE_CHANGEE);

        outil("lancer_calcul", SOLVE_LANCE);
        outil("lancer_correction", SOLVE_INCREMENTAL_LANCE);
        outil("arreter_calcul", SOLVE_ARRETE);
        outil("supprimer_calcul", JOB_SUPPRIME);
        // A move states its own action (CurrentAction); the seat handed over is the default.
        outil("modifier_affectation", AFFECTATION_POSEE);
        outil("supprimer_donnees_edition", PLANNING_REINITIALISE);

        outil("creer_version", INSTANTANE_CAPTURE);
        outil("restaurer_version", INSTANTANE_RESTAURE);
        outil("supprimer_version", INSTANTANE_SUPPRIME);
        outil("publier_planning", PLANNING_PUBLIE);
        outil("envoyer_planning_animateur", PLANNING_ENVOYE);
        outil("envoyer_relance_animateurs", ANIMATEURS_RELANCES);
        outil("envoyer_message_equipe", MESSAGE_EQUIPE_ENVOYE);
        outil("supprimer_mesure_edition", KPI_SUPPRIME);

        outil("importer_scenario", SCENARIO_IMPORTE);

        // The tool states its section's action (CurrentAction), as each REST
        // section route has its own; this one only names a call refused on an
        // unknown section.
        outil("modifier_parametres", PARAMETRES_MODIFIES);
        // The tool states the setting it changed (CurrentAction): one setting per call.
        outil("modifier_contrainte", CONTRAINTE_PONDEREE);

        outil("modifier_sauvegardes", SAUVEGARDE_BASCULEE);

        outil("modifier_collecte_disponibilites", COLLECTE_CONFIGUREE);
        // A refusal states its own action (CurrentAction); the application is the default.
        outil("modifier_declaration_disponibilite", DECLARATION_APPLIQUEE);
        outil("modifier_foire_echanges", FOIRE_CONFIGUREE);
        // A refusal states its own action (CurrentAction); the acceptance is the default.
        outil("modifier_demande_echange", ECHANGE_ACCEPTE);
    }

    /**
     * Write-shaped entry points and downloads that are <b>not</b> actions,
     * each with the reason. Almost all of them are {@code POST}s only because
     * they take a body: they compute an answer and write nothing. The
     * downloads here carry nobody's data — a template file — or are fetched
     * by a machine rather than asked for by a person.
     */
    private static final Map<String, String> SANS_TRACE = new LinkedHashMap<>();

    private static void untracked(String cle, String motif) {
        SANS_TRACE.put(cle, motif);
    }

    static {
        untracked(
                "AuthResource#passwordStep",
                "public password step of a sign-in: it opens nothing, and every attempt — failed or not — is in the admin login journal");
        untracked(
                "AuthResource#forgotPassword",
                "public, answers the same for any address: nothing is learnt by journalling it, and the link it mails is a credential");
        untracked(
                "AuthResource#choosePassword",
                "public, the single-use link is the credential and carries no identity: the sign-in that follows is in the admin login journal");
        untracked(
                "CompteTotpResource#begin",
                "draws a secret and a QR code to show, keeps nothing: the activation that follows is the action");
        untracked("AnimateurResource#analyseCsvAnimateurs", ANALYSE_FICHIER);
        untracked("PersonRequestResource#preview", "aperçu des deux issues d'une demande de personne, n'écrit rien");
        untracked(
                "PersonRequestResource#candidates",
                "cherche des fiches par nom ou adresse, n écrit rien ; en POST pour que le nom ne soit jamais dans une adresse (journaux du proxy, historique du navigateur)");
        untracked("CompteResource#previewResponsables", "aperçu d'une liste de responsables, n'écrit rien");
        untracked(
                "ResponsableResource#affichette",
                "The responsable's own sheet: what their screen already shows them, to the same person, "
                        + "for the stands of their rights — the setting decides the names, not this route.");
        untracked(
                "ResponsableResource#reportMissing",
                "journalled by SignalementManqueService in the active edition (MANQUE_SIGNALE): the responsable's request names no edition, which the response filter files under");
        untracked(
                "RhResource#saveContacts",
                "journalled by RhService in the edition of the contacts (CONTACTS_MODIFIES), like every read of this resource");
        untracked(
                "RhResource#exportPdf",
                "journalled by RhService in the edition of the report (EXPORT_CONFORMITE_PDF): the response filter files under the header's edition, which this route does not use");
        untracked(
                "RhResource#exportCsv",
                "journalled by RhService in the edition of the report (EXPORT_CONFORMITE_CSV): the response filter files under the header's edition, which this route does not use");
        untracked("AnimateurResource#exempleCsvAnimateurs", "télécharge un fichier d'exemple, sans personne dedans");
        // A calendar client re-reads the feed every few hours on its own: one
        // line per sync would be noise, not a trace, and nobody chose to
        // download anything. What the owner did — subscribing, cancelling —
        // is journalled on the espace routes that do it.
        untracked(
                "AbonnementIcsResource#planningIcs",
                "relu par l'agenda de l'animateur toutes les quelques heures, sans geste de sa part");
        untracked(
                "BrandingResource#icon",
                "the instance's own mark at two sizes, public and read by the browser to draw a shortcut: nobody's data");
        untracked("GenerateurCreneauxResource#preview", PREVISUALISATION);
        untracked("GenerateurCreneauxResource#previewReconnaissance", PREVISUALISATION);
        untracked("ConsigneResource#preselection", "lit les stands contre une bande, n'écrit rien");
        untracked("ConsigneResource#apercu", PREVISUALISATION);
        untracked("ConsigneResource#apercuLevee", PREVISUALISATION);
        untracked("ConstraintResource#diagnose", "relit l'analyse enregistrée, n'écrit rien");
        untracked("ReferenceDataResource#fileScenarioTarget", "lit un fichier pour en annoncer la cible");
        untracked("ReferenceDataResource#validateScenarioFile", "valide un fichier, n'écrit rien");
        untracked("StaffingResource#simulate", "recalcule les bornes du besoin sous hypothèses, n'écrit rien");
        untracked("JourJResource#suggestions", "suggestions de remplacement, n'écrit rien");
        untracked("AffichageMuralResource#qrCode", "dessine le QR code d'une adresse, n'écrit rien");
        untracked(
                "WeatherResource#test",
                "interroge le service météo et résume la prévision, sans lever d'alerte ni rien écrire");
        untracked("DebugResource#throwTestException", "lève une exception pour vérifier la remontée d'erreurs");
    }

    /**
     * Whether {@code cle} is recorded only when the request proved its
     * caller's identity (a live espace session): a refusal met without that
     * proof writes nothing.
     */
    public static boolean recordedOnlyWhenProven(String cle) {
        return cle != null && SI_PROUVE.contains(cle);
    }

    /** The codes of every export, for the history's server-side « Exports » filter. */
    public static Set<String> exportCodes() {
        return ACTIONS.values().stream()
                .filter(ActionJournalisee::export)
                .map(ActionJournalisee::code)
                .collect(Collectors.toUnmodifiableSet());
    }

    /**
     * The codes that moved a rule's activation, weight or level, for the
     * history's « Règles » filter — what the former weight history listed,
     * minus the values, which the journal never keeps.
     */
    public static Set<String> ruleCodes() {
        return Set.of(CONTRAINTE_ACTIVEE, CONTRAINTE_DESACTIVEE, CONTRAINTE_PONDEREE, CONTRAINTE_NIVEAU);
    }

    /** What {@code cle} does, {@code empty} when it is not a journalled action. */
    public static Optional<ActionJournalisee> forRoute(String cle) {
        return Optional.ofNullable(ROUTES.get(cle)).map(ACTIONS::get);
    }

    /** Same, for an MCP tool called by its name. */
    public static Optional<ActionJournalisee> forTool(String nom) {
        return Optional.ofNullable(OUTILS.get(nom)).map(ACTIONS::get);
    }

    /**
     * The action a request named itself, for a route whose method serves
     * several — see {@link CurrentAction#action(String)}. An unknown code
     * answers empty, so the route's own action stands rather than nothing
     * being recorded.
     */
    public static Optional<ActionJournalisee> forCode(String code) {
        return code == null ? Optional.empty() : Optional.ofNullable(ACTIONS.get(code));
    }

    /** An action fired by the application itself, off any request. */
    public static ActionJournalisee systeme(String code) {
        ActionJournalisee action = ACTIONS.get(code);
        if (action == null) {
            throw new IllegalArgumentException("Unknown journalled action: " + code);
        }
        return action;
    }

    /** Why an entry point that looks like a write is not journalled, {@code empty} when it is. */
    public static Optional<String> untrackedReason(String cle) {
        return Optional.ofNullable(SANS_TRACE.get(cle));
    }

    /**
     * The actions 5.0 can no longer write, the routes and tools that wrote
     * them being gone with the 4.x aliases. Their lines stay in the journal of
     * an instance that used them: each keeps its label, so the history still
     * reads, and what it says of the problem, so a timeslot generation
     * journalled by a 4.x still makes the saved plan out of date. They are out
     * of {@link #actions()}: the filter offers nothing that can no longer happen.
     */
    private static final Map<String, ActionJournalisee> RETIRED = Stream.of(
                    new ActionJournalisee(
                            "CRENEAUX_RECURRENTS_CREES", "Créneaux récurrents générés", Entite.CRENEAU, true, false),
                    new ActionJournalisee(
                            "CRENEAUX_DERIVES",
                            "Créneaux dérivés des horaires des stands",
                            Entite.CRENEAU,
                            true,
                            false),
                    new ActionJournalisee(
                            "JOURNEES_TYPES_APPLIQUEES",
                            "Calendrier des journées types appliqué aux créneaux",
                            Entite.CRENEAU,
                            true,
                            false),
                    new ActionJournalisee(
                            "JOURNEE_VALIDEE", "Journée relue et acceptée", Entite.PLANNING, false, false),
                    new ActionJournalisee(
                            "JOURNEE_VALIDATION_RETIREE",
                            "Validation de journée retirée",
                            Entite.PLANNING,
                            false,
                            false),
                    new ActionJournalisee("GEL_POSE", "Gel du référentiel posé", Entite.EDITION, false, false),
                    new ActionJournalisee("GEL_LEVE", "Gel du référentiel levé", Entite.EDITION, false, false))
            .collect(Collectors.toUnmodifiableMap(ActionJournalisee::code, action -> action));

    /** The action a journal line was written under, current or retired; empty for a code nobody knows. */
    public static Optional<ActionJournalisee> recorded(String code) {
        ActionJournalisee action = ACTIONS.get(code);
        return Optional.ofNullable(action != null ? action : RETIRED.get(code));
    }

    /** What a journal line says on screen: its action's label, else the code itself. */
    public static String label(String code) {
        return recorded(code).map(ActionJournalisee::libelle).orElse(code);
    }

    /** Every action of the inventory, for the screen's filter and for the tests. */
    public static Map<String, ActionJournalisee> actions() {
        return Map.copyOf(ACTIONS);
    }

    /**
     * The codes of every action that changes what a solve would be given — see
     * {@link #donnees}. Read by the journal to answer « qu'est-ce qui a bougé
     * depuis cette résolution ? », so an action declared with the wrong
     * factory does not show there.
     */
    public static Set<String> codesChangingData() {
        return Stream.concat(
                        ACTIONS.values().stream()
                                .filter(ActionJournalisee::changesData)
                                .map(ActionJournalisee::code),
                        RETIRED.values().stream()
                                .filter(ActionJournalisee::changesData)
                                .map(ActionJournalisee::code))
                .collect(Collectors.toUnmodifiableSet());
    }

    static Map<String, String> routes() {
        return Map.copyOf(ROUTES);
    }

    static Map<String, String> outils() {
        return Map.copyOf(OUTILS);
    }

    static Set<String> routesWhenProven() {
        return Set.copyOf(SI_PROUVE);
    }

    static Map<String, String> untracked() {
        return Map.copyOf(SANS_TRACE);
    }
}
