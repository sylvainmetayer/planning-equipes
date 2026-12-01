package dev.sylvain.planning.api;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;

import dev.sylvain.planning.service.compte.CompteService;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.response.ValidatableResponse;
import jakarta.inject.Inject;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The responsables de stand invited in one go: previewed first, then applied through the unit gestures. */
@QuarkusTest
@TestSecurity(user = "admin", roles = "admin")
class BulkResponsablesTest {

    @Inject
    MockMailbox mailbox;

    @Inject
    CompteService comptes;

    @Test
    void thePreviewWritesNothingAndTheApplyDoesWhatItSaid() {
        String stand = stand();
        String neuf = unique("neuf");
        String connu = unique("connu");
        comptes.create(connu, null);
        String liste = neuf + " ; " + stand.toUpperCase() + "\n"
                + connu + "\t" + stand + "\n"
                + "pas-une-adresse ; " + stand + "\n"
                + unique("sansstand") + " ; Stand qui n'existe pas\n"
                + neuf + " ; " + stand + "\n";

        ValidatableResponse apercu = bulk("/apercu", liste).statusCode(200);
        apercu.body("applique", equalTo(false))
                .body("lignes", hasSize(5))
                .body("lignes[0].compteACreer", equalTo(true))
                .body("lignes[0].droitAAccorder", equalTo(true))
                .body("lignes[0].invitationAEnvoyer", equalTo(true))
                .body("lignes[0].refus", nullValue())
                .body("lignes[1].compteACreer", equalTo(false))
                .body("lignes[1].droitAAccorder", equalTo(true))
                .body("lignes[2].refus", equalTo("Adresse e-mail invalide."))
                .body("lignes[3].refus", containsString("Stand inconnu"))
                .body("lignes[4].refus", containsString("déjà présente"));
        assertThat(mailbox.getMailsSentTo(neuf)).isEmpty();
        given().header("X-Edition-Id", "E1")
                .get("/api/comptes")
                .then()
                .body("email", not(org.hamcrest.Matchers.hasItem(neuf)));

        bulk("", liste)
                .statusCode(200)
                .body("applique", equalTo(true))
                .body("lignes[0].refus", nullValue())
                .body("lignes[1].refus", nullValue())
                .body("lignes[3].refus", containsString("Stand inconnu"));
        assertThat(mailbox.getMailsSentTo(neuf)).hasSize(1);
        assertThat(comptes.list())
                .filteredOn(c -> c.email().equals(neuf))
                .singleElement()
                .satisfies(c -> assertThat(c.habilitations()).singleElement().satisfies(h -> {
                    assertThat(h.role().name()).isEqualTo("RESPONSABLE_STAND");
                    assertThat(h.standIds()).hasSize(1);
                }));

        // Played again: nothing left to do, and no refusal.
        bulk("/apercu", neuf + " ; " + stand + "\n" + connu + " ; " + stand)
                .body("lignes[0].refus", nullValue())
                .body("lignes[0].droitAAccorder", equalTo(false))
                .body("lignes[0].standsAjoutes", hasSize(0))
                .body("lignes[1].refus", nullValue())
                .body("lignes[1].droitAAccorder", equalTo(false));
    }

    @Test
    void thePersonAlreadyResponsableGetsTheNewStandsAddedToTheirs() {
        String premier = stand();
        String second = stand();
        String email = unique("ajout");
        bulk("", email + " ; " + premier).statusCode(200);
        assertThat(mailbox.getMailsSentTo(email)).hasSize(1);

        bulk("/apercu", email + " ; " + premier + ", " + second)
                .body("lignes[0].refus", nullValue())
                .body("lignes[0].droitExistant", equalTo(true))
                .body("lignes[0].droitAAccorder", equalTo(true))
                .body("lignes[0].standsAjoutes", org.hamcrest.Matchers.contains(second));
        bulk("", email + " ; " + premier + ", " + second).statusCode(200).body("lignes[0].refus", nullValue());

        assertThat(comptes.list())
                .filteredOn(c -> c.email().equals(email))
                .singleElement()
                .satisfies(c -> assertThat(c.habilitations().stream().filter(h -> h.retireeLe() == null))
                        .singleElement()
                        .satisfies(h -> assertThat(h.standIds()).hasSize(2)));
        // Everything they ask is already granted.
        bulk("/apercu", email + " ; " + second)
                .body("lignes[0].refus", nullValue())
                .body("lignes[0].droitAAccorder", equalTo(false));
    }

    @Test
    void anAccountWithAPasswordGetsTheRightWithoutANewInvitation() {
        String stand = stand();
        String email = unique("mdp");
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body("{\"email\":\"" + email + "\"}")
                .post("/api/comptes")
                .then()
                .statusCode(200);
        bulk("/apercu", email + " ; " + stand)
                .body("lignes[0].compteACreer", equalTo(false))
                .body("lignes[0].invitationAEnvoyer", equalTo(true));
    }

    @Test
    void anEmptyListIsRefused() {
        bulk("/apercu", "  \n ").statusCode(400);
    }

    private static ValidatableResponse bulk(String suffixe, String texte) {
        return given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body(java.util.Map.of("texte", texte))
                .post("/api/comptes/responsables" + suffixe)
                .then();
    }

    private static String stand() {
        String nom = "Lot " + UUID.randomUUID();
        given().header("X-Edition-Id", "E1")
                .contentType("application/json")
                .body("""
                        {"nom":"%s","typologiesProposees":["STRATEGIE"],"effectifMin":1,"effectifMax":2,
                         "reserveMajeurs":false,
                         "plages":[{"mode":"OUVERTURE","date":"2027-06-10","heureDebut":"14:00:00"}]}
                        """.formatted(nom))
                .post("/api/stands")
                .then()
                .statusCode(200);
        return nom;
    }

    private static String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID() + "@example.org";
    }
}
