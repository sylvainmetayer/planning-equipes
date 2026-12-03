package dev.sylvain.planning.service.rgpd;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.scenario.dto.AnimateurDto;
import dev.sylvain.planning.service.BoundStatement;
import dev.sylvain.planning.service.JdbcEditionScope;
import dev.sylvain.planning.service.referentiel.AnimateurRepository;
import dev.sylvain.planning.service.rgpd.PersonDataCatalogue.Bind;
import dev.sylvain.planning.service.rgpd.PersonDataCatalogue.Carrier;
import dev.sylvain.planning.service.rgpd.PersonDataCatalogue.RowFate;
import dev.sylvain.planning.service.scenario.ScenarioYamlReader;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.text.Normalizer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * All the SQL of the requests of one person (ADR 0146). Every method runs inside
 * {@code EditionContext.executeIn} for the edition of the fiche, and every statement carries the
 * edition's predicate: the search and the requests go edition by edition, never across them.
 *
 * <p>The tables come from {@link PersonDataCatalogue}, literal names written there, never from a
 * caller; the person is always a bound value.</p>
 */
@ApplicationScoped
public class PersonRequestRepository {

    /** What an export prints of one carrier. */
    public record Section(String table, String titre, List<String> colonnes, List<List<String>> lignes) {}

    /** A copy taken before a wipe that holds the person. */
    public record Copy(long id, String origine, Instant creeLe) {}

    /**
     * Who the request is about, as the copies before a wipe may have known them: the id in this
     * edition, the names and the addresses of every fiche the request covers (a copy may hold an
     * older spelling, and the same person has one fiche per edition).
     */
    public record Identity(String animateurId, Set<String> names, Set<String> emails) {

        static String nameKey(String prenom, String nom) {
            return normalise(prenom) + "|" + normalise(nom);
        }

        boolean matches(AnimateurDto dto) {
            return animateurId.equals(dto.id())
                    || names.contains(nameKey(dto.prenom(), dto.nom()))
                    || (dto.email() != null
                            && emails.contains(dto.email().trim().toLowerCase(Locale.ROOT)));
        }
    }

    /** Everything one fiche holds, read before any change: counts by table, and the copies. */
    public record Inventory(Map<String, Integer> counts, List<Copy> copies) {

        public int total() {
            return counts.values().stream().mapToInt(Integer::intValue).sum();
        }
    }

    private static final Pattern DIACRITICS = Pattern.compile("\\p{M}+");

    /** Tables whose erasure is not the plain deletion of the rows the carrier finds. */
    private static final Set<String> SPECIAL = Set.of(
            "animateur",
            "declaration_coequipier",
            "contrainte_ad_hoc",
            "publication_planifiee",
            "version_plan",
            "poste_affectation",
            "sauvegarde_avant_vidage");

    private final JdbcEditionScope scope;

    private final AnimateurRepository animateurs;

    private final ObjectMapper mapper;

    @Inject
    public PersonRequestRepository(JdbcEditionScope scope, AnimateurRepository animateurs, ObjectMapper mapper) {
        this.scope = scope;
        this.animateurs = animateurs;
        this.mapper = mapper;
    }

    /* ------------------------------ reading ------------------------------ */

    /** Every fiche of the current edition, for the search to narrow. */
    public List<Animateur> listFiches() {
        return animateurs.listAnimateurs();
    }

    public Optional<Animateur> findFiche(String id) {
        return listFiches().stream().filter(fiche -> id.equals(fiche.getId())).findFirst();
    }

    /** What the fiche holds, for the preview: how many rows per table, and the copies before a wipe. */
    public Inventory inventory(String id, Identity identity) {
        return scope.read(
                "Failed to inventory the data of a person", connection -> inventory(connection, id, identity));
    }

    private Inventory inventory(Connection connection, String id, Identity identity) throws SQLException {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (Carrier carrier : PersonDataCatalogue.CARRIERS) {
            if (carrier.table().equals("sauvegarde_avant_vidage")) {
                continue;
            }
            try (BoundStatement ps = scope.prepare(
                    connection,
                    "SELECT COUNT(*) FROM " + carrier.table() + " WHERE edition_id = ? AND " + carrier.where())) {
                bind(ps, carrier.binds(), id);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    counts.put(carrier.table(), rs.getInt(1));
                }
            }
        }
        List<Copy> copies = copiesHolding(connection, identity);
        counts.put("sauvegarde_avant_vidage", copies.size());
        return new Inventory(counts, copies);
    }

    /** The sections an export prints: one per table that holds something of the person. */
    public List<Section> sections(String id, Identity identity) {
        return scope.read("Failed to read the data of a person", connection -> {
            List<Section> sections = new ArrayList<>();
            for (Carrier carrier : PersonDataCatalogue.CARRIERS) {
                if (carrier.table().equals("sauvegarde_avant_vidage")) {
                    List<List<String>> lignes = copiesHolding(connection, identity).stream()
                            .map(copy -> List.of(
                                    String.valueOf(copy.id()),
                                    copy.origine(),
                                    copy.creeLe().toString()))
                            .toList();
                    addIfAny(sections, carrier, List.of("id", "origine", "cree_le"), lignes);
                } else if (carrier.table().equals("poste_affectation")) {
                    sections.addAll(seats(connection, carrier, id));
                } else {
                    sections.addAll(generic(connection, carrier, id));
                }
            }
            return sections;
        });
    }

    private List<Section> generic(Connection connection, Carrier carrier, String id) throws SQLException {
        try (BoundStatement ps = scope.prepare(
                connection,
                "SELECT " + carrier.select() + " FROM " + carrier.table() + " WHERE edition_id = ? AND "
                        + carrier.where() + " ORDER BY 1")) {
            bind(ps, carrier.binds(), id);
            try (ResultSet rs = ps.executeQuery()) {
                return read(carrier, rs);
            }
        }
    }

    private List<Section> seats(Connection connection, Carrier carrier, String id) throws SQLException {
        try (BoundStatement ps = scope.prepare(connection, """
                SELECT s.nom AS stand, c.date_creneau AS jour, c.heure_debut, c.heure_fin,
                       p.heure_debut_effective, p.heure_fin_effective
                FROM poste_affectation p
                JOIN stand s ON s.edition_id = p.edition_id AND s.id = p.stand_id
                JOIN creneau c ON c.edition_id = p.edition_id AND c.id = p.creneau_id
                WHERE p.edition_id = ? AND p.animateur_id = ?
                ORDER BY c.date_creneau, c.heure_debut""")) {
            ps.setString(id);
            try (ResultSet rs = ps.executeQuery()) {
                return read(carrier, rs);
            }
        }
    }

    /** The rows as printable text, the edition's column and the credentials left out. */
    private static List<Section> read(Carrier carrier, ResultSet rs) throws SQLException {
        ResultSetMetaData meta = rs.getMetaData();
        List<Integer> kept = new ArrayList<>();
        List<String> colonnes = new ArrayList<>();
        for (int i = 1; i <= meta.getColumnCount(); i++) {
            String name = meta.getColumnLabel(i);
            if (!name.equals("edition_id") && !carrier.hidden().contains(name)) {
                kept.add(i);
                colonnes.add(name);
            }
        }
        List<List<String>> lignes = new ArrayList<>();
        while (rs.next()) {
            List<String> ligne = new ArrayList<>();
            for (int i : kept) {
                Object value = rs.getObject(i);
                ligne.add(value == null ? "" : value instanceof Boolean b ? (b ? "oui" : "non") : value.toString());
            }
            lignes.add(ligne);
        }
        List<Section> sections = new ArrayList<>();
        addIfAny(sections, carrier, colonnes, lignes);
        return sections;
    }

    private static void addIfAny(
            List<Section> sections, Carrier carrier, List<String> colonnes, List<List<String>> lignes) {
        if (!lignes.isEmpty()) {
            sections.add(new Section(carrier.table(), carrier.libelle(), colonnes, lignes));
        }
    }

    /* ---------------------------- the two outcomes ---------------------------- */

    /**
     * Anonymisation: the fiche, its hours and what the equity statistics read stay; everything
     * that names the person goes (ADR 0146). One transaction. The birth date is kept as it is:
     * it decides the minor regime of the plan.
     *
     * @return what it touched, the rows per table counted before
     */
    public Inventory anonymise(String id, Identity identity) {
        return scope.writeAndReturn("Failed to anonymise a person", connection -> {
            Inventory inventory = inventory(connection, id, identity);
            deleteCopies(connection, inventory.copies());
            for (Carrier carrier : PersonDataCatalogue.CARRIERS) {
                if (carrier.anonymisation() == RowFate.REMOVED
                        && !carrier.table().equals("sauvegarde_avant_vidage")) {
                    delete(connection, carrier, id);
                }
            }
            update(connection, """
                    UPDATE animateur SET prenom = 'Personne', nom = id, email = NULL, telephone = NULL,
                           access_token = gen_random_uuid()::text, abonnement_token = gen_random_uuid()::text,
                           modifie_le = now()
                    WHERE edition_id = ? AND id = ?""", id);
            update(connection, """
                    UPDATE publication_destinataire SET nom_affiche = 'Personne ' || animateur_id, email = NULL,
                           demandes = '[]'::jsonb
                    WHERE edition_id = ? AND animateur_id = ?""", id);
            update(connection, """
                    UPDATE declaration_disponibilite SET commentaire = NULL, commentaire_admin = NULL
                    WHERE edition_id = ? AND animateur_id = ?""", id);
            try (BoundStatement ps = scope.prepare(connection, """
                    UPDATE demande_echange SET motif = NULL, commentaire_admin = NULL
                    WHERE edition_id = ? AND (demandeur_id = ? OR cible_id = ?)""")) {
                ps.setString(id);
                ps.setString(id);
                ps.executeUpdate();
            }
            try (BoundStatement ps = scope.prepare(connection, """
                    UPDATE contrainte_ad_hoc SET raison = NULL
                    WHERE edition_id = ? AND id IN
                        (SELECT contrainte_id FROM contrainte_animateur WHERE edition_id = ? AND animateur_id = ?)""")) {
                ps.setString(scope.editionId());
                ps.setString(id);
                ps.executeUpdate();
            }
            return inventory;
        });
    }

    /**
     * Erasure: the fiche goes, with every row that names it, and the plan stays coherent — the
     * seats it held are unfilled, its locks lifted, an exception that no longer has two people
     * dropped, the person taken out of the snapshots and of the lists of other people (ADR 0146).
     * One transaction.
     */
    public Inventory erase(String id, Identity identity) {
        return scope.writeAndReturn("Failed to erase a person", connection -> {
            Inventory inventory = inventory(connection, id, identity);
            deleteCopies(connection, inventory.copies());
            removeFromLists(connection, id);
            eraseAdHoc(connection, id);
            emptySnapshots(connection, id);
            for (Carrier carrier : PersonDataCatalogue.CARRIERS) {
                if (carrier.erasure() == RowFate.REMOVED && !SPECIAL.contains(carrier.table())) {
                    delete(connection, carrier, id);
                }
            }
            update(connection, "DELETE FROM declaration_coequipier WHERE edition_id = ? AND animateur_id = ?", id);
            // Vacates the seats (a seat with no animateur is how the model says unfilled) and deletes the fiche.
            animateurs.deleteAnimateurInTransaction(connection, id);
            return inventory;
        });
    }

    private void delete(Connection connection, Carrier carrier, String id) throws SQLException {
        try (BoundStatement ps = scope.prepare(
                connection, "DELETE FROM " + carrier.table() + " WHERE edition_id = ? AND " + carrier.where())) {
            bind(ps, carrier.binds(), id);
            ps.executeUpdate();
        }
    }

    /** A statement whose only placeholder after the edition's is the person. */
    private void update(Connection connection, String sql, String id) throws SQLException {
        try (BoundStatement ps = scope.prepare(connection, sql)) {
            ps.setString(id);
            ps.executeUpdate();
        }
    }

    /** The person's id in the lists of other rows: the teammates one named, the people a planned send targets. */
    private void removeFromLists(Connection connection, String id) throws SQLException {
        // Placeholders of the SET come first, so the edition is bound by hand, as PlanSnapshotService#recordScore does.
        try (BoundStatement ps = BoundStatement.prepare(connection, """
                UPDATE declaration_coequipier
                SET coequipiers = array_to_string(array_remove(string_to_array(coequipiers, E'\\n'), ?::text), E'\\n')
                WHERE edition_id = ? AND animateur_id <> ? AND ?::text = ANY(string_to_array(coequipiers, E'\\n'))""")) {
            ps.setString(id);
            ps.setString(scope.editionId());
            ps.setString(id);
            ps.setString(id);
            ps.executeUpdate();
        }
        // A request that named only the erased person has nothing left to ask.
        try (BoundStatement ps = scope.prepare(
                connection, "DELETE FROM declaration_coequipier WHERE edition_id = ? AND coequipiers = ''")) {
            ps.executeUpdate();
        }
        try (BoundStatement ps = BoundStatement.prepare(connection, """
                UPDATE publication_planifiee SET cibles = (cibles::jsonb - ?::text)::text
                WHERE edition_id = ? AND cibles IS NOT NULL AND cibles::jsonb @> to_jsonb(?::text)""")) {
            ps.setString(id);
            ps.setString(scope.editionId());
            ps.setString(id);
            ps.executeUpdate();
        }
        // An empty list would read as « everybody »: a send that targeted only this person is dropped.
        try (BoundStatement ps = scope.prepare(
                connection,
                "DELETE FROM publication_planifiee WHERE edition_id = ? AND cibles IS NOT NULL AND cibles::jsonb = '[]'::jsonb")) {
            ps.executeUpdate();
        }
    }

    /**
     * The adjustments naming the person: their link goes; an adjustment left with fewer than two
     * people means nothing and goes too; the free reason of the others, written about people, is emptied.
     */
    private void eraseAdHoc(Connection connection, String id) throws SQLException {
        List<String> concerned = new ArrayList<>();
        try (BoundStatement ps = scope.prepare(
                connection,
                "SELECT contrainte_id FROM contrainte_animateur WHERE edition_id = ? AND animateur_id = ?")) {
            ps.setString(id);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    concerned.add(rs.getString(1));
                }
            }
        }
        for (String contrainteId : concerned) {
            try (BoundStatement ps = scope.prepare(
                    connection,
                    "DELETE FROM contrainte_animateur WHERE edition_id = ? AND contrainte_id = ? AND animateur_id = ?")) {
                ps.setString(contrainteId);
                ps.setString(id);
                ps.executeUpdate();
            }
            int left;
            try (BoundStatement ps = scope.prepare(
                    connection,
                    "SELECT COUNT(*) FROM contrainte_animateur WHERE edition_id = ? AND contrainte_id = ?")) {
                ps.setString(contrainteId);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    left = rs.getInt(1);
                }
            }
            if (left < 2) {
                update(connection, "DELETE FROM contrainte_ad_hoc WHERE edition_id = ? AND id = ?", contrainteId);
            } else {
                update(
                        connection,
                        "UPDATE contrainte_ad_hoc SET raison = NULL WHERE edition_id = ? AND id = ?",
                        contrainteId);
            }
        }
    }

    /** The person's seats of every snapshot and publication become unfilled seats: no name, no id. */
    private void emptySnapshots(Connection connection, String id) throws SQLException {
        try (BoundStatement ps = BoundStatement.prepare(connection, """
                UPDATE version_plan SET contenu = (
                    SELECT COALESCE(jsonb_agg(CASE WHEN seats.seat->>'animateurId' = ?::text
                                                   THEN jsonb_set(seats.seat, '{animateurId}', 'null'::jsonb)
                                                   ELSE seats.seat END),
                                    '[]'::jsonb)
                    FROM (SELECT jsonb_array_elements(version_plan.contenu) AS seat) AS seats)
                WHERE edition_id = ? AND contenu @> ?::jsonb""")) {
            ps.setString(id);
            ps.setString(scope.editionId());
            ps.setString(seatJson(id));
            ps.executeUpdate();
        }
    }

    /* --------------------------- copies before a wipe --------------------------- */

    /**
     * The copies of the current edition that still identify the person: a scenario file, read as
     * the import reads it, holding an animateur of that id, that name or that address. A copy that
     * cannot be read is judged on its text, so that it is never kept by accident.
     */
    List<Copy> copiesHolding(Connection connection, Identity identity) throws SQLException {
        List<Copy> copies = new ArrayList<>();
        try (BoundStatement ps = scope.prepare(
                        connection,
                        "SELECT id, origine, cree_le, contenu FROM sauvegarde_avant_vidage WHERE edition_id = ?");
                ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                if (holds(rs.getString("contenu"), identity)) {
                    Timestamp creeLe = rs.getTimestamp("cree_le");
                    copies.add(new Copy(rs.getLong("id"), rs.getString("origine"), creeLe.toInstant()));
                }
            }
        }
        return copies;
    }

    static boolean holds(String contenu, Identity identity) {
        try {
            return ScenarioYamlReader.parseScenarioTextWithWarnings(contenu).scenario().animateurs().stream()
                    .anyMatch(identity::matches);
        } catch (RuntimeException _) {
            String text = normalise(contenu);
            return identity.emails().stream().anyMatch(text::contains)
                    || identity.names().stream().anyMatch(key -> {
                        String[] parts = key.split("\\|", -1);
                        return !parts[0].isBlank()
                                && !parts[1].isBlank()
                                && text.contains(parts[0])
                                && text.contains(parts[1]);
                    });
        }
    }

    private void deleteCopies(Connection connection, List<Copy> copies) throws SQLException {
        for (Copy copy : copies) {
            try (BoundStatement ps =
                    scope.prepare(connection, "DELETE FROM sauvegarde_avant_vidage WHERE edition_id = ? AND id = ?")) {
                ps.setLong(copy.id());
                ps.executeUpdate();
            }
        }
    }

    /* -------------------------------- helpers -------------------------------- */

    private void bind(BoundStatement ps, List<Bind> binds, String id) throws SQLException {
        for (Bind bind : binds) {
            switch (bind) {
                case EDITION -> ps.setString(scope.editionId());
                case ID -> ps.setString(id);
                case SEAT_JSON -> ps.setString(seatJson(id));
            }
        }
    }

    private String seatJson(String id) {
        try {
            return mapper.writeValueAsString(List.of(Map.of("animateurId", id)));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to build the seat filter of a person", e);
        }
    }

    /** Lower case, no accent, blanks collapsed: how two spellings of a name meet. */
    public static String normalise(String text) {
        if (text == null) {
            return "";
        }
        return DIACRITICS
                .matcher(Normalizer.normalize(text, Normalizer.Form.NFD))
                .replaceAll("")
                .toLowerCase(Locale.ROOT)
                .replaceAll("\\s+", " ")
                .trim();
    }
}
