package dev.sylvain.planning.service.referentiel;

import dev.sylvain.planning.domain.ContactOrganisation;
import dev.sylvain.planning.domain.ParametresLegaux;
import dev.sylvain.planning.domain.ParametresNotifications;
import dev.sylvain.planning.domain.ParametresQualite;
import dev.sylvain.planning.domain.ParametresSolveur;
import dev.sylvain.planning.domain.PlacementRepas;
import dev.sylvain.planning.service.BoundStatement;
import dev.sylvain.planning.service.JdbcEditionScope;
import dev.sylvain.planning.service.WriteStamp;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.sql.DataSource;

/**
 * The single-row parameter tables (legal, quality, solver, notifications), the
 * constraint toggles and the per-edition constraint weights.
 *
 * <p>Each single-row parameter table holds one row per edition, so every read
 * has to cope with the row not being there yet: an edition that has never been
 * configured returns the defaults rather than nothing.</p>
 */
@ApplicationScoped
public class ParametresRepository {

    private final DataSource dataSource;

    private final JdbcEditionScope scope;

    @Inject
    public ParametresRepository(DataSource dataSource, JdbcEditionScope scope) {
        this.dataSource = dataSource;
        this.scope = scope;
    }

    public ParametresLegaux getParametresLegaux() {
        try (Connection connection = dataSource.getConnection();
                BoundStatement ps = scope.prepare(connection, """
                        SELECT duree_hebdomadaire_max_minutes, duree_hebdomadaire_max_mineur_minutes,
                        repos_quotidien_minimal_minutes,
                        coupure_repas_minutes, coupure_repas_midi_debut,
                        coupure_repas_midi_fin, coupure_repas_soir_debut, coupure_repas_soir_fin,
                        heure_debut_soiree, duree_vacation_max_minutes,
                        duree_pause_minutes, modifie_le
                        FROM parametres_legaux
                        WHERE edition_id = ?""");
                ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                ParametresLegaux parametres = new ParametresLegaux(
                        rs.getInt("duree_hebdomadaire_max_minutes"),
                        rs.getInt("duree_hebdomadaire_max_mineur_minutes"));
                parametres.setReposQuotidienMinimalMinutes(rs.getInt("repos_quotidien_minimal_minutes"));
                parametres.setCoupureRepasMinutes(rs.getInt("coupure_repas_minutes"));
                parametres.setCoupureRepasMidiDebut(rs.getObject("coupure_repas_midi_debut", LocalTime.class));
                parametres.setCoupureRepasMidiFin(rs.getObject("coupure_repas_midi_fin", LocalTime.class));
                parametres.setCoupureRepasSoirDebut(rs.getObject("coupure_repas_soir_debut", LocalTime.class));
                parametres.setCoupureRepasSoirFin(rs.getObject("coupure_repas_soir_fin", LocalTime.class));
                parametres.setHeureDebutSoiree(rs.getObject("heure_debut_soiree", LocalTime.class));
                parametres.setDureeVacationMaxMinutes(rs.getInt("duree_vacation_max_minutes"));
                parametres.setDureePauseMinutes(rs.getInt("duree_pause_minutes"));
                parametres.setModifieLe(instant(rs));
                return parametres;
            }
            return new ParametresLegaux();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load legal parameters", e);
        }
    }

    /**
     * Writes the legal parameters unless they were written since {@code parametres.getModifieLe()}
     * (issue #362: the precondition is part of the statement).
     *
     * @return the stamp written, {@code null} when the precondition refused it
     */
    public Instant saveParametresLegaux(ParametresLegaux parametres) {
        try (Connection connection = dataSource.getConnection();
                BoundStatement ps = scope.prepare(connection, """
                        INSERT INTO parametres_legaux (edition_id, duree_hebdomadaire_max_minutes,
                        duree_hebdomadaire_max_mineur_minutes,
                        repos_quotidien_minimal_minutes, coupure_repas_minutes,
                        coupure_repas_midi_debut, coupure_repas_midi_fin, coupure_repas_soir_debut,
                        coupure_repas_soir_fin, heure_debut_soiree, duree_vacation_max_minutes,
                        duree_pause_minutes)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        ON CONFLICT (edition_id)
                        DO UPDATE SET duree_hebdomadaire_max_minutes = EXCLUDED.duree_hebdomadaire_max_minutes,
                        duree_hebdomadaire_max_mineur_minutes = EXCLUDED.duree_hebdomadaire_max_mineur_minutes,
                        repos_quotidien_minimal_minutes = EXCLUDED.repos_quotidien_minimal_minutes,
                        coupure_repas_minutes = EXCLUDED.coupure_repas_minutes,
                        coupure_repas_midi_debut = EXCLUDED.coupure_repas_midi_debut,
                        coupure_repas_midi_fin = EXCLUDED.coupure_repas_midi_fin,
                        coupure_repas_soir_debut = EXCLUDED.coupure_repas_soir_debut,
                        coupure_repas_soir_fin = EXCLUDED.coupure_repas_soir_fin,
                        heure_debut_soiree = EXCLUDED.heure_debut_soiree,
                        duree_vacation_max_minutes = EXCLUDED.duree_vacation_max_minutes,
                        duree_pause_minutes = EXCLUDED.duree_pause_minutes,
                        modifie_le = now()
                        WHERE CAST(? AS boolean)
                        AND (CAST(? AS timestamptz) IS NULL
                             OR date_trunc('milliseconds', parametres_legaux.modifie_le)
                                = date_trunc('milliseconds', CAST(? AS timestamptz)))
                        RETURNING modifie_le""")) {
            ps.setInt(parametres.getDureeHebdomadaireMaxMinutes());
            ps.setInt(parametres.getDureeHebdomadaireMaxMineurMinutes());
            ps.setInt(parametres.getReposQuotidienMinimalMinutes());
            ps.setInt(parametres.getCoupureRepasMinutes());
            ps.setObject(parametres.getCoupureRepasMidiDebut());
            ps.setObject(parametres.getCoupureRepasMidiFin());
            ps.setObject(parametres.getCoupureRepasSoirDebut());
            ps.setObject(parametres.getCoupureRepasSoirFin());
            ps.setObject(parametres.getHeureDebutSoiree());
            ps.setInt(parametres.getDureeVacationMaxMinutes());
            ps.setInt(parametres.getDureePauseMinutes());
            WriteStamp.bindPrecondition(ps, true, parametres.getModifieLe());
            return WriteStamp.writtenOrRefused(ps);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to save legal parameters", e);
        }
    }

    private static Instant instant(ResultSet rs) throws SQLException {
        OffsetDateTime modifieLe = rs.getObject("modifie_le", OffsetDateTime.class);
        return modifieLe == null ? null : modifieLe.toInstant();
    }

    /* ---------------------------- Quality parameters -------------------------- */

    /**
     * What this edition chose, or {@code defauts} when it never chose anything
     * — the deployment's {@code planning.contraintes.*} block, which the caller
     * passes because this layer reads rows and knows no configuration.
     *
     * <p>The two hours are nullable on purpose: a blank hour is how
     * {@code eviterFermeturePuisOuverture} is neutralised, and midnight is not
     * the same thing as absent.</p>
     */
    public ParametresQualite getParametresQualite(ParametresQualite defauts) {
        try (Connection connection = dataSource.getConnection();
                BoundStatement ps = scope.prepare(connection, """
                        SELECT max_emplacements_distincts_par_jour, heure_service_tardif,
                        heure_service_matinal, repos_souhaite_apres_service_tardif_minutes,
                        typologies_distinctes_max, jours_consecutifs_max,
                        vitesse_marche_km_h, facteur_detour, tolerance_trajet_minutes,
                        tolerance_arrivee_groupee_minutes, placement_repas,
                        amplitude_journaliere_max_minutes, modifie_le
                        FROM parametres_qualite
                        WHERE edition_id = ?""");
                ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                return new ParametresQualite(
                        rs.getInt("max_emplacements_distincts_par_jour"),
                        rs.getObject("heure_service_tardif", LocalTime.class),
                        rs.getObject("heure_service_matinal", LocalTime.class),
                        rs.getInt("repos_souhaite_apres_service_tardif_minutes"),
                        rs.getInt("typologies_distinctes_max"),
                        rs.getInt("jours_consecutifs_max"),
                        rs.getDouble("vitesse_marche_km_h"),
                        rs.getDouble("facteur_detour"),
                        rs.getInt("tolerance_trajet_minutes"),
                        rs.getInt("tolerance_arrivee_groupee_minutes"),
                        PlacementRepas.valueOf(rs.getString("placement_repas")),
                        rs.getInt("amplitude_journaliere_max_minutes"),
                        instant(rs));
            }
            return defauts;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load quality parameters", e);
        }
    }

    /** Same precondition as {@link #saveParametresLegaux}. */
    public Instant saveParametresQualite(ParametresQualite parametres) {
        try (Connection connection = dataSource.getConnection();
                BoundStatement ps = scope.prepare(connection, """
                        INSERT INTO parametres_qualite (edition_id, max_emplacements_distincts_par_jour,
                        heure_service_tardif, heure_service_matinal,
                        repos_souhaite_apres_service_tardif_minutes, typologies_distinctes_max,
                        jours_consecutifs_max, vitesse_marche_km_h, facteur_detour,
                        tolerance_trajet_minutes, tolerance_arrivee_groupee_minutes, placement_repas,
                        amplitude_journaliere_max_minutes)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        ON CONFLICT (edition_id)
                        DO UPDATE SET
                        max_emplacements_distincts_par_jour = EXCLUDED.max_emplacements_distincts_par_jour,
                        heure_service_tardif = EXCLUDED.heure_service_tardif,
                        heure_service_matinal = EXCLUDED.heure_service_matinal,
                        repos_souhaite_apres_service_tardif_minutes =
                                EXCLUDED.repos_souhaite_apres_service_tardif_minutes,
                        typologies_distinctes_max = EXCLUDED.typologies_distinctes_max,
                        jours_consecutifs_max = EXCLUDED.jours_consecutifs_max,
                        vitesse_marche_km_h = EXCLUDED.vitesse_marche_km_h,
                        facteur_detour = EXCLUDED.facteur_detour,
                        tolerance_trajet_minutes = EXCLUDED.tolerance_trajet_minutes,
                        tolerance_arrivee_groupee_minutes = EXCLUDED.tolerance_arrivee_groupee_minutes,
                        placement_repas = EXCLUDED.placement_repas,
                        amplitude_journaliere_max_minutes = EXCLUDED.amplitude_journaliere_max_minutes,
                        modifie_le = now()
                        WHERE CAST(? AS boolean)
                        AND (CAST(? AS timestamptz) IS NULL
                             OR date_trunc('milliseconds', parametres_qualite.modifie_le)
                                = date_trunc('milliseconds', CAST(? AS timestamptz)))
                        RETURNING modifie_le""")) {
            ps.setInt(parametres.maxEmplacementsDistinctsParJour());
            ps.setObject(parametres.heureServiceTardif());
            ps.setObject(parametres.heureServiceMatinal());
            ps.setInt(parametres.reposSouhaiteApresServiceTardifMinutes());
            ps.setInt(parametres.typologiesDistinctesMax());
            ps.setInt(parametres.joursConsecutifsMax());
            ps.setBigDecimal(BigDecimal.valueOf(parametres.vitesseMarcheKmH()));
            ps.setBigDecimal(BigDecimal.valueOf(parametres.facteurDetour()));
            ps.setInt(parametres.toleranceTrajetMinutes());
            ps.setInt(parametres.toleranceArriveeGroupeeMinutes());
            ps.setString(parametres.placementRepas().name());
            ps.setInt(parametres.amplitudeJourneeMaxMinutes());
            WriteStamp.bindPrecondition(ps, true, parametres.modifieLe());
            return WriteStamp.writtenOrRefused(ps);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to save quality parameters", e);
        }
    }

    /* ---------------------------- Solver parameters --------------------------- */

    public ParametresSolveur getParametresSolveur() {
        try (Connection connection = dataSource.getConnection();
                BoundStatement ps = scope.prepare(connection, """
                        SELECT mail_fin_resolution, modifie_le
                        FROM parametres_solveur
                        WHERE edition_id = ?""");
                ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                return new ParametresSolveur(rs.getBoolean("mail_fin_resolution"), instant(rs));
            }
            return new ParametresSolveur();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load solver parameters", e);
        }
    }

    /** Same precondition as {@link #saveParametresLegaux}. */
    public Instant saveParametresSolveur(ParametresSolveur parametres) {
        try (Connection connection = dataSource.getConnection();
                BoundStatement ps = scope.prepare(connection, """
                        INSERT INTO parametres_solveur (edition_id, mail_fin_resolution)
                        VALUES (?, ?)
                        ON CONFLICT (edition_id)
                        DO UPDATE SET mail_fin_resolution = EXCLUDED.mail_fin_resolution,
                        modifie_le = now()
                        WHERE CAST(? AS boolean)
                        AND (CAST(? AS timestamptz) IS NULL
                             OR date_trunc('milliseconds', parametres_solveur.modifie_le)
                                = date_trunc('milliseconds', CAST(? AS timestamptz)))
                        RETURNING modifie_le""")) {
            ps.setBoolean(parametres.mailFinResolution());
            WriteStamp.bindPrecondition(ps, true, parametres.modifieLe());
            return WriteStamp.writtenOrRefused(ps);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to save solver parameters", e);
        }
    }

    /* ------------------------ Scheduled notifications ------------------------ */

    public ParametresNotifications getParametresNotifications() {
        try (Connection connection = dataSource.getConnection();
                BoundStatement ps = scope.prepare(connection, """
                        SELECT heure_rappel_veille, delai_relance_heures, anciennete_echange_jours,
                        alarme_vacation_minutes, modifie_le
                        FROM parametres_notifications
                        WHERE edition_id = ?""");
                ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                return new ParametresNotifications(
                        rs.getObject("heure_rappel_veille", LocalTime.class),
                        rs.getInt("delai_relance_heures"),
                        rs.getInt("anciennete_echange_jours"),
                        rs.getInt("alarme_vacation_minutes"),
                        instant(rs));
            }
            return new ParametresNotifications();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load notification parameters", e);
        }
    }

    /** Same precondition as {@link #saveParametresLegaux}. */
    public Instant saveParametresNotifications(ParametresNotifications parametres) {
        try (Connection connection = dataSource.getConnection();
                BoundStatement ps = scope.prepare(connection, """
                        INSERT INTO parametres_notifications (edition_id, heure_rappel_veille,
                        delai_relance_heures, anciennete_echange_jours, alarme_vacation_minutes)
                        VALUES (?, ?, ?, ?, ?)
                        ON CONFLICT (edition_id)
                        DO UPDATE SET heure_rappel_veille = EXCLUDED.heure_rappel_veille,
                        delai_relance_heures = EXCLUDED.delai_relance_heures,
                        anciennete_echange_jours = EXCLUDED.anciennete_echange_jours,
                        alarme_vacation_minutes = EXCLUDED.alarme_vacation_minutes,
                        modifie_le = now()
                        WHERE CAST(? AS boolean)
                        AND (CAST(? AS timestamptz) IS NULL
                             OR date_trunc('milliseconds', parametres_notifications.modifie_le)
                                = date_trunc('milliseconds', CAST(? AS timestamptz)))
                        RETURNING modifie_le""")) {
            ps.setObject(parametres.heureRappelVeille());
            ps.setInt(parametres.delaiRelanceHeures());
            ps.setInt(parametres.ancienneteEchangeJours());
            ps.setInt(parametres.alarmeVacationMinutes());
            WriteStamp.bindPrecondition(ps, true, parametres.modifieLe());
            return WriteStamp.writtenOrRefused(ps);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to save notification parameters", e);
        }
    }

    /* ------------------------- Organisation's contact ------------------------ */

    public ContactOrganisation getContactOrganisation() {
        try (Connection connection = dataSource.getConnection();
                BoundStatement ps = scope.prepare(connection, """
                        SELECT telephone, email
                        FROM contact_organisation
                        WHERE edition_id = ?""");
                ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                return new ContactOrganisation(rs.getString("telephone"), rs.getString("email"));
            }
            return ContactOrganisation.empty();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load the organisation's contact", e);
        }
    }

    public void saveContactOrganisation(ContactOrganisation contact) {
        try (Connection connection = dataSource.getConnection();
                BoundStatement ps = scope.prepare(connection, """
                        INSERT INTO contact_organisation (edition_id, telephone, email)
                        VALUES (?, ?, ?)
                        ON CONFLICT (edition_id)
                        DO UPDATE SET telephone = EXCLUDED.telephone,
                        email = EXCLUDED.email""")) {
            ps.setString(contact.telephone());
            ps.setString(contact.email());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to save the organisation's contact", e);
        }
    }

    /* ---------------------------- Constraint toggles ------------------------- */

    /**
     * The state this edition has <b>explicitly</b> chosen, per constraint name.
     * A name absent from the map is one nobody touched: it follows the
     * catalogue's default, which {@code ParametresService} is what applies —
     * this layer stores rows, it does not know the catalogue.
     */
    public Map<String, Boolean> getEtatsContraintes() {
        try (Connection connection = dataSource.getConnection();
                BoundStatement ps =
                        scope.prepare(connection, "SELECT nom, actif FROM constraint_toggle WHERE edition_id = ?");
                ResultSet rs = ps.executeQuery()) {
            Map<String, Boolean> etats = new LinkedHashMap<>();
            while (rs.next()) {
                etats.put(rs.getString("nom"), rs.getBoolean("actif"));
            }
            return etats;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load constraint toggles", e);
        }
    }

    /* ---------------------------- Constraint weights ------------------------- */

    /**
     * The weights this edition overrides, by constraint name. Absent means
     * "keep the deployment default" ({@code planning.constraint-weights.<nom>}
     * in {@code application.properties}), same convention as
     * {@code constraint_toggle}: no row, no override.
     */
    public Map<String, Integer> getConstraintWeights() {
        try (Connection connection = dataSource.getConnection();
                BoundStatement ps = scope.prepare(
                        connection,
                        "SELECT nom, poids FROM ponderation_contrainte WHERE edition_id = ? AND poids IS NOT NULL");
                ResultSet rs = ps.executeQuery()) {
            Map<String, Integer> ponderations = new LinkedHashMap<>();
            while (rs.next()) {
                ponderations.put(rs.getString("nom"), rs.getInt("poids"));
            }
            return ponderations;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load constraint weights", e);
        }
    }

    /**
     * The level this edition explicitly chose per organisation rule (ADR 0106):
     * {@code true} for obligatoire. The {@code obligatoire} column of the
     * weights' table, where a row can hold a level and no weight.
     */
    public Map<String, Boolean> getNiveauxObligatoires() {
        try (Connection connection = dataSource.getConnection();
                BoundStatement ps = scope.prepare(
                        connection,
                        "SELECT nom, obligatoire FROM ponderation_contrainte"
                                + " WHERE edition_id = ? AND obligatoire IS NOT NULL");
                ResultSet rs = ps.executeQuery()) {
            Map<String, Boolean> niveaux = new LinkedHashMap<>();
            while (rs.next()) {
                niveaux.put(rs.getString("nom"), rs.getBoolean("obligatoire"));
            }
            return niveaux;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load constraint levels", e);
        }
    }

    /**
     * Records the level this edition chose for one rule, or forgets it when
     * {@code obligatoire} is {@code null} (the catalogue's own level). The row
     * goes away when it then holds neither a level nor a weight.
     */
    public void setNiveauObligatoire(String nom, Boolean obligatoire) {
        scope.write("Failed to save constraint level", connection -> {
            if (obligatoire == null) {
                // The row goes first when it holds no weight, or the update below would leave it empty.
                try (BoundStatement ps = scope.prepare(connection, """
                        DELETE FROM ponderation_contrainte
                        WHERE edition_id = ? AND nom = ? AND poids IS NULL""")) {
                    ps.setString(nom);
                    ps.executeUpdate();
                }
                try (BoundStatement ps = scope.prepare(connection, """
                        UPDATE ponderation_contrainte SET obligatoire = NULL
                        WHERE edition_id = ? AND nom = ?""")) {
                    ps.setString(nom);
                    ps.executeUpdate();
                }
            } else {
                try (BoundStatement ps = scope.prepare(connection, """
                        INSERT INTO ponderation_contrainte (edition_id, nom, obligatoire)
                        VALUES (?, ?, ?)
                        ON CONFLICT (edition_id, nom)
                        DO UPDATE SET obligatoire = EXCLUDED.obligatoire""")) {
                    ps.setString(nom);
                    ps.setBoolean(obligatoire);
                    ps.executeUpdate();
                }
            }
        });
    }

    /**
     * Overrides one constraint's weight for this edition, or drops the
     * override when {@code poids} is {@code null} — the constraint then falls
     * back to the configured default.
     */
    public void setConstraintWeight(String nom, Integer poids) {
        scope.write("Failed to save constraint weight", connection -> {
            if (poids == null) {
                // The row may hold the level chosen for this rule: then only the weight goes.
                try (BoundStatement ps = scope.prepare(
                        connection,
                        "DELETE FROM ponderation_contrainte WHERE edition_id = ? AND nom = ? AND obligatoire IS NULL")) {
                    ps.setString(nom);
                    ps.executeUpdate();
                }
                try (BoundStatement ps = scope.prepare(
                        connection,
                        "UPDATE ponderation_contrainte SET poids = NULL WHERE edition_id = ? AND nom = ?")) {
                    ps.setString(nom);
                    ps.executeUpdate();
                }
            } else {
                try (BoundStatement ps = scope.prepare(connection, """
                        INSERT INTO ponderation_contrainte (edition_id, nom, poids)
                        VALUES (?, ?, ?)
                        ON CONFLICT (edition_id, nom)
                        DO UPDATE SET poids = EXCLUDED.poids""")) {
                    ps.setString(nom);
                    ps.setInt(poids);
                    ps.executeUpdate();
                }
            }
        });
    }

    /**
     * Records the state this edition chose for one constraint, or drops the
     * row when {@code actif} is {@code null} — the constraint then falls back
     * to the catalogue's default, same convention as
     * {@link #setConstraintWeight}. The table is a state, not an audit log
     * (see migration V39): what changed is the action journal's to say.
     */
    public void setEtatContrainte(String nom, Boolean actif) {
        scope.write("Failed to save constraint toggle", connection -> {
            if (actif == null) {
                try (BoundStatement ps =
                        scope.prepare(connection, "DELETE FROM constraint_toggle WHERE edition_id = ? AND nom = ?")) {
                    ps.setString(nom);
                    ps.executeUpdate();
                }
            } else {
                try (BoundStatement ps = scope.prepare(connection, """
                        INSERT INTO constraint_toggle (edition_id, nom, actif)
                        VALUES (?, ?, ?)
                        ON CONFLICT (edition_id, nom)
                        DO UPDATE SET actif = EXCLUDED.actif""")) {
                    ps.setString(nom);
                    ps.setBoolean(actif);
                    ps.executeUpdate();
                }
            }
        });
    }
}
