package dev.sylvain.planning.service.rgpd;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The inventory of everything that holds <b>one person</b> (ADR 0146): which tables, which
 * column carries the person, what an export shows of it, and what each of the two outcomes of an
 * erasure request does to it. It is the counterpart, per person, of what {@code
 * EditionDataInventoryTest} keeps per edition, and read the same way: the database is the
 * source, and {@code PersonDataInventoryTest} fails by name on a table or a column carrying a
 * person that is neither here nor excluded with a written reason.
 *
 * <p>A person is the fiche of one edition: the same human has one per edition, and the
 * administrator confirms which ones a request covers.</p>
 */
public final class PersonDataCatalogue {

    private PersonDataCatalogue() {}

    /** What an outcome does to the rows of one carrier. */
    public enum RowFate {
        /** The rows stay as they are: they hold an id only, and the fiche they point to is pseudonymised. */
        KEPT,
        /** The rows stay, the identifying columns are emptied or replaced by a label built from the id. */
        REDACTED,
        /** The rows are deleted. */
        REMOVED,
        /** The rows stay and the person is taken out of them: a seat becomes unfilled, a snapshot seat too. */
        EMPTIED
    }

    /** What a placeholder of a carrier's {@code where} is bound to, in order. */
    enum Bind {
        EDITION,
        ID,
        /** {@code [{"animateurId":"A12"}]}, the containment test of a snapshot's seats. */
        SEAT_JSON
    }

    /**
     * One table, or one text column of a table, that holds the person.
     *
     * @param table      the table
     * @param libelle    its title in the export, French like the paper it prints on
     * @param select     what an export reads of it
     * @param where      the condition finding the person's rows, after {@code edition_id = ?}
     * @param binds      what each placeholder of {@code where} takes, in order
     * @param columns    the columns holding the person's id
     * @param embedded   text or JSON columns holding the id inside a value
     * @param hidden     columns an export never prints: credentials
     */
    record Carrier(
            String table,
            String libelle,
            String select,
            String where,
            List<Bind> binds,
            List<String> columns,
            List<String> embedded,
            RowFate anonymisation,
            RowFate erasure,
            Set<String> hidden) {}

    private static Carrier byColumns(
            String table, String libelle, RowFate anonymisation, RowFate erasure, String... columns) {
        List<String> where = new ArrayList<>();
        List<Bind> binds = new ArrayList<>();
        for (String column : columns) {
            where.add(column + " = ?");
            binds.add(Bind.ID);
        }
        return new Carrier(
                table,
                libelle,
                "*",
                "(" + String.join(" OR ", where) + ")",
                binds,
                List.of(columns),
                List.of(),
                anonymisation,
                erasure,
                Set.of());
    }

    private static Carrier custom(
            String table,
            String libelle,
            String select,
            String where,
            List<Bind> binds,
            List<String> columns,
            List<String> embedded,
            RowFate anonymisation,
            RowFate erasure) {
        return new Carrier(table, libelle, select, where, binds, columns, embedded, anonymisation, erasure, Set.of());
    }

    /** The one table the person <i>is</i>: found by its own id, its credentials never printed. */
    private static final Carrier FICHE = new Carrier(
            "animateur",
            "Fiche",
            "*",
            "id = ?",
            List.of(Bind.ID),
            List.of("id"),
            List.of(),
            RowFate.REDACTED,
            RowFate.REMOVED,
            Set.of("access_token", "abonnement_token", "plan_notifie_id"));

    /**
     * Every carrier, in the order an export prints them. The fiche comes first; the deletion
     * of the fiche itself ({@code animateur}) is the last statement of an erasure.
     */
    static final List<Carrier> CARRIERS = List.of(
            FICHE,
            byColumns(
                    "animateur_contact",
                    "Contacts d'urgence et représentant",
                    RowFate.REMOVED,
                    RowFate.REMOVED,
                    "animateur_id"),
            // A state and a date per authorisation, no document: nothing identifying to empty.
            byColumns(
                    "animateur_autorisation",
                    "Autorisations d'un mineur de moins de 16 ans",
                    RowFate.KEPT,
                    RowFate.REMOVED,
                    "animateur_id"),
            byColumns("animateur_competence", "Compétences", RowFate.KEPT, RowFate.REMOVED, "animateur_id"),
            byColumns("animateur_souhait", "Souhaits de typologies", RowFate.KEPT, RowFate.REMOVED, "animateur_id"),
            byColumns(
                    "animateur_jour_indispo", "Jours d'indisponibilité", RowFate.KEPT, RowFate.REMOVED, "animateur_id"),
            custom(
                    "poste_affectation",
                    "Affectations",
                    "s.nom AS stand, c.date_creneau AS jour, c.heure_debut, c.heure_fin,"
                            + " p.heure_debut_effective, p.heure_fin_effective",
                    "animateur_id = ?",
                    List.of(Bind.ID),
                    List.of("animateur_id"),
                    List.of(),
                    RowFate.KEPT,
                    RowFate.EMPTIED),
            byColumns("verrouillage_planning", "Verrouillages", RowFate.KEPT, RowFate.REMOVED, "animateur_id"),
            custom(
                    "contrainte_ad_hoc",
                    "Ajustements manuels qui le nomment",
                    "type, raison, cree_le",
                    "id IN (SELECT contrainte_id FROM contrainte_animateur WHERE edition_id = ? AND animateur_id = ?)",
                    List.of(Bind.EDITION, Bind.ID),
                    List.of(),
                    List.of("raison"),
                    RowFate.REDACTED,
                    RowFate.REDACTED),
            byColumns(
                    "contrainte_animateur", "Lien avec ces ajustements", RowFate.KEPT, RowFate.REMOVED, "animateur_id"),
            byColumns(
                    "demande_echange",
                    "Demandes d'échange",
                    RowFate.REDACTED,
                    RowFate.REMOVED,
                    "demandeur_id",
                    "cible_id"),
            byColumns(
                    "declaration_disponibilite",
                    "Déclarations de disponibilité",
                    RowFate.REDACTED,
                    RowFate.REMOVED,
                    "animateur_id"),
            new Carrier(
                    "declaration_coequipier",
                    "Demandes d'arriver avec des coéquipiers",
                    "*",
                    "(animateur_id = ? OR ? = ANY(string_to_array(coequipiers, E'\\n')))",
                    List.of(Bind.ID, Bind.ID),
                    List.of("animateur_id"),
                    List.of("coequipiers"),
                    RowFate.KEPT,
                    RowFate.REMOVED,
                    Set.of()),
            byColumns(
                    "signalement_absence", "Signalements d'empêchement", RowFate.KEPT, RowFate.REMOVED, "animateur_id"),
            byColumns(
                    "fermeture_stand_liberee",
                    "Personnes libérées par la fermeture d'un stand",
                    RowFate.KEPT,
                    RowFate.REMOVED,
                    "animateur_id"),
            byColumns(
                    "confirmation_planning",
                    "Confirmations du planning",
                    RowFate.KEPT,
                    RowFate.REMOVED,
                    "animateur_id"),
            byColumns("envoi_mail", "Courriels envoyés", RowFate.KEPT, RowFate.REMOVED, "animateur_id"),
            byColumns("envoi_planning", "Envois du planning", RowFate.KEPT, RowFate.REMOVED, "animateur_id"),
            byColumns("envoi_push", "Notifications poussées envoyées", RowFate.KEPT, RowFate.REMOVED, "animateur_id"),
            byColumns(
                    "message_equipe_destinataire",
                    "Messages à l'équipe reçus",
                    RowFate.KEPT,
                    RowFate.REMOVED,
                    "animateur_id"),
            new Carrier(
                    "abonnement_push",
                    "Appareils abonnés aux notifications",
                    "id, cree_le",
                    "animateur_id = ?",
                    List.of(Bind.ID),
                    List.of("animateur_id"),
                    List.of(),
                    RowFate.REMOVED,
                    RowFate.REMOVED,
                    Set.of()),
            new Carrier(
                    "espace_acces",
                    "Codes d'accès à l'espace",
                    "expire_le, tentatives_restantes",
                    "animateur_id = ?",
                    List.of(Bind.ID),
                    List.of("animateur_id"),
                    List.of(),
                    RowFate.REMOVED,
                    RowFate.REMOVED,
                    Set.of()),
            new Carrier(
                    "espace_session",
                    "Sessions de l'espace",
                    "expire_le",
                    "animateur_id = ?",
                    List.of(Bind.ID),
                    List.of("animateur_id"),
                    List.of(),
                    RowFate.REMOVED,
                    RowFate.REMOVED,
                    Set.of()),
            byColumns(
                    "notification_planifiee",
                    "Alertes qui le concernent",
                    RowFate.REMOVED,
                    RowFate.REMOVED,
                    "animateur_id"),
            new Carrier(
                    "publication_destinataire",
                    "Destinataires des publications",
                    "snapshot_id, nom_affiche, email, statut, envoye_le, changements, demandes",
                    "animateur_id = ?",
                    List.of(Bind.ID),
                    List.of("animateur_id"),
                    List.of("changements", "demandes"),
                    RowFate.REDACTED,
                    RowFate.REMOVED,
                    Set.of()),
            custom(
                    "publication_planifiee",
                    "Publications planifiées qui le visent",
                    "envoyer_le, etat",
                    "cibles IS NOT NULL AND cibles::jsonb @> to_jsonb(?::text)",
                    List.of(Bind.ID),
                    List.of(),
                    List.of("cibles"),
                    RowFate.KEPT,
                    RowFate.REDACTED),
            custom(
                    "version_plan",
                    "Versions du planning où il figure",
                    "libelle, origine, cree_le, publie_le",
                    "contenu @> ?::jsonb",
                    List.of(Bind.SEAT_JSON),
                    List.of(),
                    List.of("contenu"),
                    RowFate.KEPT,
                    RowFate.EMPTIED),
            custom(
                    "journal_action",
                    "Journal des actions",
                    "survenu_le, acteur, action, entite, resultat",
                    "((entite = 'ANIMATEUR' AND entite_id = ?) OR (acteur = 'ANIMATEUR' AND acteur_id = ?))",
                    List.of(Bind.ID, Bind.ID),
                    List.of("acteur_id"),
                    List.of("entite_id"),
                    RowFate.KEPT,
                    RowFate.REMOVED),
            custom(
                    "sauvegarde_avant_vidage",
                    "Copies avant vidage qui le contiennent",
                    "id, origine, cree_le",
                    // Never read through this condition: a copy is a scenario file, found by reading it
                    // (PersonRequestRepository#copiesHolding), so this one matches nothing by itself.
                    "FALSE",
                    List.of(),
                    List.of(),
                    List.of("contenu"),
                    RowFate.REMOVED,
                    RowFate.REMOVED));

    /** The carrier of a table. */
    static Carrier of(String table) {
        return CARRIERS.stream()
                .filter(carrier -> carrier.table().equals(table))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Not a carrier: " + table));
    }
}
