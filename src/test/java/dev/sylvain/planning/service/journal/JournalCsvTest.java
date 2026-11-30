package dev.sylvain.planning.service.journal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.sylvain.planning.service.BusinessError;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class JournalCsvTest {

    @Test
    void anIpv4LosesItsLastOctet() {
        assertThat(JournalCsv.truncateAddress("203.0.113.57")).isEqualTo("203.0.113.0");
    }

    @Test
    void anIpv6KeepsItsFirst48BitsOnly() {
        assertThat(JournalCsv.truncateAddress("2001:db8:abcd:1234:5678:9abc:def0:1234"))
                .isEqualTo("2001:db8:abcd::");
        assertThat(JournalCsv.truncateAddress("::1")).isEqualTo("0:0:0::");
    }

    @Test
    void anIpv4CarriedInAnIpv6IsTruncatedAsIpv4() {
        assertThat(JournalCsv.truncateAddress("::ffff:203.0.113.57")).isEqualTo("203.0.113.0");
    }

    @Test
    void whatIsNotAnAddressIsNeverCopiedThrough() {
        assertThat(JournalCsv.truncateAddress("demarrage")).isEqualTo("demarrage");
        assertThat(JournalCsv.truncateAddress("host.example.org")).isEmpty();
        assertThat(JournalCsv.truncateAddress("alice@example.org")).isEmpty();
        assertThat(JournalCsv.truncateAddress(null)).isEmpty();
    }

    @Test
    void nothingButAStrictLiteralIsEverHandedToTheResolver() {
        assertThat(JournalCsv.truncateAddress(".:1")).isEmpty();
        assertThat(JournalCsv.truncateAddress("ab.cd:ef")).isEmpty();
        assertThat(JournalCsv.truncateAddress("cafe.example.org")).isEmpty();
        assertThat(JournalCsv.truncateAddress("2001:db8::1")).isEqualTo("2001:db8:0::");
    }

    @Test
    void anExportPastTheCeilingIsRefusedWithTheWayOut() {
        JournalCsv.checkSize(JournalCsv.MAX_LINES);
        assertThatThrownBy(() -> JournalCsv.checkSize(JournalCsv.MAX_LINES + 1))
                .isInstanceOf(BusinessError.Invalid.class)
                .hasMessageContaining("période plus courte");
    }

    @Test
    void theLoginCsvHoldsNoWholeAddress() {
        String csv = JournalCsv.connexions(List.of(new LoginJournalEntry(
                7, Instant.parse("2026-01-01T10:00:00Z"), LoginJournalEntry.Evenement.ECHEC, "198.51.100.200")));

        assertThat(csv).isEqualTo("id;survenu_le;evenement;adresse\n7;2026-01-01T10:00:00Z;ECHEC;198.51.100.0\n");
        assertThat(csv).doesNotContain("198.51.100.200");
    }

    /** The columns are the identifiers and the field names of the line: nothing else can be written. */
    @Test
    void theActionCsvCarriesIdentifiersAndFieldNamesOnly() {
        String csv = JournalCsv.actions(List.of(new EntreeJournal(
                3,
                Instant.parse("2026-01-01T10:00:00Z"),
                Acteur.ADMIN,
                "admin",
                "ANIMATEUR_MODIFIE",
                "ANIMATEUR",
                "A-1",
                List.of("nom", "email"),
                EntreeJournal.Resultat.SUCCES,
                200)));

        assertThat(csv.lines().toList())
                .containsExactly(
                        "id;survenu_le;acteur;acteur_id;action;libelle;entite;entite_id;champs;resultat;statut",
                        "3;2026-01-01T10:00:00Z;ADMIN;admin;ANIMATEUR_MODIFIE;Fiche animateur modifiée;ANIMATEUR;A-1;nom,email;SUCCES;200");
    }
}
