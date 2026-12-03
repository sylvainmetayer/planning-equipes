package dev.sylvain.planning.service.rgpd;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sylvain.planning.service.CatalogueReader;
import dev.sylvain.planning.service.rgpd.PersonDataCatalogue.Carrier;
import dev.sylvain.planning.service.rgpd.PersonDataCatalogue.RowFate;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.sql.SQLException;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;

/**
 * What holds one person, read from the database as {@code EditionDataInventoryTest} reads what
 * holds an edition (ADR 0146): a table with an {@code animateur_id} — or any other column that
 * carries a person — that the export and the erasure do not cover fails here by name, unless it
 * is excluded with a written reason. The behaviour of each outcome is
 * {@code PersonRequestServiceTest}'s; this one is the net for a table added next year.
 */
@QuarkusTest
class PersonDataInventoryTest {

    /** The columns of a table that name a person by id. */
    private static final String PERSON_COLUMNS =
            "(animateur|demandeur|cible|destinataire|auteur|personne|acteur)(_id)?$";

    /** The columns that are the person's own data: an address, a number, a name, a birth date. */
    private static final String IDENTIFYING_COLUMNS =
            "^(email|telephone|prenom|date_naissance|nom_affiche|adresse|" + "urgence_[a-z_]+|representant_[a-z_]+)$";

    /** A column the patterns above find that holds no person, or whose people are out of this request's scope. */
    private static final Map<String, String> EXCLUDED = Map.ofEntries(
            Map.entry(
                    "typologie.max_creneaux_par_animateur",
                    "a ceiling of timeslots per animateur: a setting, no person"),
            Map.entry("demande_echange.creneau_cible_id", "the timeslot a swap aims at, not a person"),
            Map.entry("demande_echange.stand_cible_id", "the stand a swap aims at, not a person"),
            Map.entry(
                    "journal_action.acteur", "the kind of actor (ADMIN, ANIMATEUR…), never an id: the id is acteur_id"),
            Map.entry(
                    "compte.email", "an organiser account, out of this request's scope (ADR 0145 pseudonymises them)"),
            Map.entry("contact_organisation.email", "the organisation's own contact, not a volunteer"),
            Map.entry("contact_organisation.telephone", "the organisation's own contact, not a volunteer"),
            Map.entry(
                    "journal_connexion.adresse",
                    "the network address of an administrator's sign-in, an account's trace"));

    /**
     * Columns that hold ids of people inside a text or JSON value, and are not a carrier of this
     * request: a machine's record of a computation or a delivery, which names ids and resolves to
     * nothing once the fiche is gone.
     */
    private static final Map<String, String> EMBEDDED_EXCLUDED = Map.of(
            "solver_job.perimetre",
            "the scope of a targeted re-solve in the job history: ids only, nothing identifying, and the job is kept"
                    + " for the history of computations",
            "webhook_livraison.payload",
            "a webhook payload carries counts and ids, never a person (WebhookFormatsTest)");

    @Inject
    DataSource dataSource;

    @Test
    void everyColumnNamingAPersonIsCoveredByTheExportAndTheErasureOrExcluded() throws SQLException {
        Set<String> uncovered = new TreeSet<>(CatalogueReader.columnsMatching(dataSource, PERSON_COLUMNS));
        uncovered.removeAll(EXCLUDED.keySet());
        for (Carrier carrier : PersonDataCatalogue.CARRIERS) {
            carrier.columns().forEach(column -> uncovered.remove(carrier.table() + "." + column));
        }
        assertThat(uncovered)
                .as("columns naming a person that PersonDataCatalogue does not cover: add the table there (its export,"
                        + " what each outcome does to it), or exclude the column in EXCLUDED with the reason")
                .isEmpty();
    }

    @Test
    void everyColumnHoldingAPersonsIdentityIsInACarrierOrExcluded() throws SQLException {
        Set<String> carriers = new TreeSet<>();
        PersonDataCatalogue.CARRIERS.forEach(carrier -> carriers.add(carrier.table()));
        Set<String> uncovered = new TreeSet<>(CatalogueReader.columnsMatching(dataSource, IDENTIFYING_COLUMNS));
        uncovered.removeAll(EXCLUDED.keySet());
        uncovered.removeIf(entry -> carriers.contains(entry.substring(0, entry.indexOf('.'))));
        assertThat(uncovered)
                .as(
                        "columns holding an address, a name, a number or a birth date in a table the catalogue does not carry")
                .isEmpty();
    }

    @Test
    void theCatalogueNamesRealColumnsAndTheEmbeddedOnesToo() throws SQLException {
        Set<String> real = CatalogueReader.columnsMatching(dataSource, ".*");
        Set<String> missing = new TreeSet<>();
        for (Carrier carrier : PersonDataCatalogue.CARRIERS) {
            carrier.columns().forEach(column -> missing.add(carrier.table() + "." + column));
            carrier.embedded().forEach(column -> missing.add(carrier.table() + "." + column));
        }
        missing.removeAll(real);
        EMBEDDED_EXCLUDED.keySet().stream().filter(key -> !real.contains(key)).forEach(missing::add);
        EXCLUDED.keySet().stream().filter(key -> !real.contains(key)).forEach(missing::add);
        assertThat(missing)
                .as("columns the catalogue or an exclusion names that do not exist: stale")
                .isEmpty();
    }

    @Test
    void everyCarrierSaysWhatEachOutcomeDoesAndTheFiche_IsTheOneThatGoesLast() {
        assertThat(PersonDataCatalogue.CARRIERS).allSatisfy(carrier -> {
            assertThat(carrier.anonymisation()).as(carrier.table()).isNotNull();
            assertThat(carrier.erasure()).as(carrier.table()).isNotNull();
            assertThat(carrier.libelle()).as(carrier.table()).isNotBlank();
        });
        Carrier fiche = PersonDataCatalogue.of("animateur");
        assertThat(fiche.anonymisation()).isEqualTo(RowFate.REDACTED);
        assertThat(fiche.erasure()).isEqualTo(RowFate.REMOVED);
        // Every statement of the catalogue is scoped to its edition by the repository, never by the caller.
        assertThat(PersonDataCatalogue.CARRIERS)
                .allSatisfy(carrier ->
                        assertThat(carrier.where()).as(carrier.table()).doesNotContain(";"));
    }
}
