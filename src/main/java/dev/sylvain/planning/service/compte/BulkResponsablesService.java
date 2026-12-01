package dev.sylvain.planning.service.compte;

import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.EditionContext;
import dev.sylvain.planning.service.demo.RefusedOnDemoInstance;
import dev.sylvain.planning.service.journal.JournalActionService;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * Invites the responsables de stand of the edition in one go: a pasted list of
 * « address ; stands », previewed, then applied.
 *
 * <p>It decides nothing of its own: each gesture is the one {@link CompteService}
 * and {@link CompteAccesService} already make for one account (create, grant
 * the right with its stands, mail the invitation), and each leaves the same line in
 * the journal as when an administrator does it by hand. The preview is the same
 * reading of the list, stopped before the first write.</p>
 *
 * <p>Conventions: one account per line; the address and the stands are
 * separated by {@code ;} or a tab (a spreadsheet paste), the stands by
 * {@code ,}, designated by their name in the edition the request works in, case
 * ignored. A line that cannot be applied is refused with its reason and the
 * others go on; no refusal names an address.</p>
 */
@ApplicationScoped
public class BulkResponsablesService {

    /** Bounds a paste: a mail goes out for each line. */
    static final int MAX_LIGNES = 200;

    private final CompteService comptes;
    private final CompteAccesService acces;
    private final EditionContext editionContext;
    private final ReferenceDataService referentiel;
    private final JournalActionService journal;

    @Inject
    public BulkResponsablesService(
            CompteService comptes,
            CompteAccesService acces,
            EditionContext editionContext,
            ReferenceDataService referentiel,
            JournalActionService journal) {
        this.comptes = comptes;
        this.acces = acces;
        this.editionContext = editionContext;
        this.referentiel = referentiel;
        this.journal = journal;
    }

    /**
     * @param numero  the line of the pasted text, from 1
     * @param email   the address as read, {@code null} when the line has none
     * @param stands  the stands of the line, by name
     * @param standsAjoutes the stands the person does not hold yet, which the line adds
     * @param droitExistant whether the person is already responsable de stand in the edition: the stands are then added to theirs
     * @param droitAAccorder whether the line writes a right or stands (false: nothing to do)
     * @param refus   why nothing is done for this line (or why it stopped), {@code null} when it is applied
     */
    public record LigneResponsable(
            int numero,
            @Schema(nullable = true) String email,
            List<String> stands,
            List<String> standsAjoutes,
            boolean compteACreer,
            boolean droitExistant,
            boolean droitAAccorder,
            boolean invitationAEnvoyer,
            @Schema(nullable = true) String refus) {}

    /** @param applique whether the lines were written (the answer to the confirmation) or only read */
    public record ResultatResponsables(boolean applique, List<LigneResponsable> lignes) {}

    @RefusedOnDemoInstance("les comptes et leurs droits ne s'y modifient pas.")
    public ResultatResponsables preview(String texte) {
        return new ResultatResponsables(false, plan(texte));
    }

    @RefusedOnDemoInstance("les comptes et leurs droits ne s'y modifient pas.")
    public ResultatResponsables apply(String texte) {
        String edition = editionContext.editionIdCourant();
        List<LigneResponsable> faites = new ArrayList<>();
        for (LigneResponsable ligne : plan(texte)) {
            faites.add(ligne.refus() == null ? execute(ligne, edition) : ligne);
        }
        return new ResultatResponsables(true, faites);
    }

    /** The gestures of one accepted line, in the order of the screen; what is done is what the answer says. */
    private LigneResponsable execute(LigneResponsable ligne, String edition) {
        boolean cree = false;
        boolean droit = false;
        String compteId = null;
        try {
            Compte compte = comptes.list().stream()
                    .filter(c -> c.email().equals(CompteService.normalize(ligne.email())))
                    .findFirst()
                    .orElse(null);
            if (compte == null) {
                compte = comptes.create(ligne.email(), null);
                cree = true;
                compteId = compte.id();
                journal.recordAdminAction("COMPTE_CREE", compteId);
            }
            compteId = compte.id();
            if (ligne.droitAAccorder()) {
                grantOrExtend(compte, ligne, edition);
                droit = true;
            }
            if (ligne.invitationAEnvoyer()) {
                try {
                    acces.sendLink(compteId, true);
                    journal.recordAdminAction("COMPTE_INVITE", compteId);
                } catch (BusinessError e) {
                    journal.recordAdminFailure("COMPTE_INVITE", compteId);
                    return done(
                            ligne,
                            cree,
                            droit,
                            false,
                            "Le compte et le droit sont en place, mais l'invitation n'a pas pu partir ("
                                    + e.getMessage() + ") : renvoyez-la depuis la ligne du compte.");
                }
            }
            return done(ligne, cree, droit, ligne.invitationAEnvoyer(), null);
        } catch (BusinessError e) {
            return done(ligne, cree, droit, false, e.getMessage());
        }
    }

    /**
     * The stands are added to those of a right already in force the only way the
     * unit gestures allow: the right is withdrawn and granted again with both sets
     * (the first one is put back should the second fail).
     */
    private void grantOrExtend(Compte compte, LigneResponsable ligne, String edition) {
        List<String> nouveaux = standIds(ligne.standsAjoutes());
        Habilitation actuel = inForce(compte, edition);
        if (actuel == null) {
            comptes.grant(compte.id(), RoleHabilitation.RESPONSABLE_STAND, edition, null, nouveaux);
            journal.recordAdminAction("HABILITATION_ACCORDEE", compte.id());
            return;
        }
        List<String> tous = new ArrayList<>(actuel.standIds());
        tous.addAll(nouveaux);
        comptes.withdraw(compte.id(), actuel.id());
        journal.recordAdminAction("HABILITATION_RETIREE", compte.id());
        try {
            comptes.grant(compte.id(), RoleHabilitation.RESPONSABLE_STAND, edition, null, tous);
        } catch (RuntimeException e) {
            comptes.grant(compte.id(), RoleHabilitation.RESPONSABLE_STAND, edition, null, actuel.standIds());
            throw e;
        }
        journal.recordAdminAction("HABILITATION_ACCORDEE", compte.id());
    }

    private static Habilitation inForce(Compte compte, String edition) {
        Instant maintenant = Instant.now();
        return compte.habilitations().stream()
                .filter(h -> h.role() == RoleHabilitation.RESPONSABLE_STAND
                        && edition.equals(h.editionId())
                        && h.retireeLe() == null
                        && (h.expireLe() == null || h.expireLe().isAfter(maintenant)))
                .findFirst()
                .orElse(null);
    }

    private static LigneResponsable done(
            LigneResponsable ligne, boolean cree, boolean droit, boolean invite, String refus) {
        return new LigneResponsable(
                ligne.numero(),
                ligne.email(),
                ligne.stands(),
                ligne.standsAjoutes(),
                cree,
                ligne.droitExistant(),
                droit,
                invite,
                refus);
    }

    private List<String> standIds(List<String> noms) {
        Map<String, String> parNom = standsByName();
        return noms.stream().map(n -> parNom.get(key(n))).toList();
    }

    private Map<String, String> standsByName() {
        Map<String, String> parNom = new HashMap<>();
        Set<String> ambigus = new HashSet<>();
        for (Stand s : referentiel.listStands()) {
            if (parNom.putIfAbsent(key(s.getNom()), s.getId()) != null) {
                ambigus.add(key(s.getNom()));
            }
        }
        ambigus.forEach(parNom::remove);
        return parNom;
    }

    private static String key(String nom) {
        return nom.trim().toLowerCase(Locale.ROOT);
    }

    /** Reads the paste against the accounts and stands as they are now; writes nothing. */
    private List<LigneResponsable> plan(String texte) {
        if (texte == null || texte.isBlank()) {
            throw new BusinessError.Invalid("La liste est vide.");
        }
        String[] brutes = texte.split("\\R");
        if (brutes.length > MAX_LIGNES) {
            throw new BusinessError.Invalid("Trop de lignes (" + MAX_LIGNES + " au plus) : découpez la liste.");
        }
        String edition = editionContext.editionIdCourant();
        Map<String, String> parNom = standsByName();
        Set<String> nomsConnus = new HashSet<>();
        referentiel.listStands().forEach(s -> nomsConnus.add(key(s.getNom())));
        Map<String, Compte> existants = new HashMap<>();
        comptes.list().forEach(c -> existants.put(c.email(), c));
        Set<String> vus = new HashSet<>();
        List<LigneResponsable> lignes = new ArrayList<>();
        for (int i = 0; i < brutes.length; i++) {
            if (!brutes[i].isBlank()) {
                lignes.add(read(i + 1, brutes[i], edition, parNom, nomsConnus, existants, vus));
            }
        }
        if (lignes.isEmpty()) {
            throw new BusinessError.Invalid("La liste est vide.");
        }
        return lignes;
    }

    private static LigneResponsable read(
            int numero,
            String brute,
            String edition,
            Map<String, String> parNom,
            Set<String> nomsConnus,
            Map<String, Compte> existants,
            Set<String> vus) {
        int coupure = brute.indexOf(';') >= 0 ? brute.indexOf(';') : brute.indexOf('\t');
        String adresse = coupure < 0 ? brute : brute.substring(0, coupure);
        String reste = coupure < 0 ? "" : brute.substring(coupure + 1);
        List<String> stands = new ArrayList<>();
        for (String nom : reste.split(",")) {
            if (!nom.isBlank() && !stands.contains(nom.trim())) {
                stands.add(nom.trim());
            }
        }
        String email;
        try {
            email = CompteService.normalize(adresse);
        } catch (BusinessError e) {
            return refused(numero, null, stands, e.getMessage());
        }
        if (!vus.add(email)) {
            return refused(numero, email, stands, "Adresse déjà présente plus haut dans la liste.");
        }
        if (stands.isEmpty()) {
            return refused(numero, email, stands, "Choisissez au moins un stand.");
        }
        for (String nom : stands) {
            if (!nomsConnus.contains(key(nom))) {
                return refused(numero, email, stands, "Stand inconnu dans cette édition : " + nom);
            }
            if (!parNom.containsKey(key(nom))) {
                return refused(numero, email, stands, "Plusieurs stands portent ce nom : " + nom);
            }
        }
        Compte compte = existants.get(email);
        if (compte != null) {
            if (!CompteService.isActive(compte)) {
                return refused(numero, email, stands, "Ce compte est désactivé : réactivez-le d'abord.");
            }
            Habilitation actuel = inForce(compte, edition);
            if (actuel != null) {
                List<String> ajoutes = stands.stream()
                        .filter(n -> !actuel.standIds().contains(parNom.get(key(n))))
                        .toList();
                return new LigneResponsable(
                        numero,
                        email,
                        stands,
                        ajoutes,
                        false,
                        true,
                        !ajoutes.isEmpty(),
                        !ajoutes.isEmpty() && !compte.passwordSet(),
                        null);
            }
        }
        // An account that already chose a password is not invited again: it has the right, and that is all.
        return new LigneResponsable(
                numero,
                email,
                stands,
                stands,
                compte == null,
                false,
                true,
                compte == null || !compte.passwordSet(),
                null);
    }

    private static LigneResponsable refused(int numero, String email, List<String> stands, String raison) {
        return new LigneResponsable(numero, email, stands, List.of(), false, false, false, false, raison);
    }
}
