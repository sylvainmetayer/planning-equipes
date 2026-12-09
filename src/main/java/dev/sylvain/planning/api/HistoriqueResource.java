package dev.sylvain.planning.api;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.Emplacement;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.analyse.ViolationFormatter;
import dev.sylvain.planning.service.apikey.ApiKeyService;
import dev.sylvain.planning.service.compte.CompteService;
import dev.sylvain.planning.service.journal.ActionJournalisee;
import dev.sylvain.planning.service.journal.CatalogueActions;
import dev.sylvain.planning.service.journal.CurrentAction;
import dev.sylvain.planning.service.journal.EntreeJournal;
import dev.sylvain.planning.service.journal.FicheModifiee;
import dev.sylvain.planning.service.journal.FichesModifiees;
import dev.sylvain.planning.service.journal.JournalActionService;
import dev.sylvain.planning.service.journal.JournalActionService.HistoryNature;
import dev.sylvain.planning.service.journal.JournalCsv;
import dev.sylvain.planning.service.journal.LoginJournalEntry;
import dev.sylvain.planning.service.journal.LoginJournalService;
import dev.sylvain.planning.service.journal.ReferenceDataChanges;
import dev.sylvain.planning.service.journal.ReliableAuthorSince;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import dev.sylvain.planning.service.referentiel.TypologieItem;
import dev.sylvain.planning.service.solve.StaffingVerificationService;
import dev.sylvain.planning.service.solve.StaffingVerificationService.StaffingVerification;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * The history of what was done in the edition (issue #406).
 *
 * <p>Read-only, and it is the only shape this resource will ever have: a
 * journal one can edit is not a journal. Deleting is not offered either — what
 * bounds the table is its retention, applied by the nightly job, not a button.</p>
 *
 * <p><b>The identity is joined here, at read time</b>, exactly as
 * {@code AlerteService} does: the table stores an animateur id and nothing
 * else, so a fiche deleted since leaves a line that names nobody. That is the
 * correct outcome rather than a defect — it is what lets the history outlive
 * the people it describes without keeping their names.</p>
 */
@Path("/historique")
@Produces(MediaType.APPLICATION_JSON)
public class HistoriqueResource {

    /** How many recent lines the summary shows: enough to recognise what happened, not a page of history. */
    private static final int RECENT_LINES = 5;

    /** The value of {@code nature} keeping the actions the catalogue flags as exports. */
    static final String NATURE_EXPORTS = "exports";

    /**
     * The value of {@code nature} keeping the changes a solve would be given —
     * what « N modifications depuis la dernière résolution » counts.
     */
    static final String NATURE_DONNEES = "donnees";

    /** The value of {@code nature} keeping the changes of a rule's activation, weight or level. */
    static final String NATURE_REGLES = "regles";

    private final JournalActionService journal;

    private final ReferenceDataService referenceData;

    private final StaffingVerificationService verifications;

    private final LoginJournalService connexions;

    private final CompteService comptes;

    private final ApiKeyService apiKeys;

    private final ReliableAuthorSince reliableSince;

    private final CurrentAction currentAction;

    @Inject
    public HistoriqueResource(
            JournalActionService journal,
            ReferenceDataService referenceData,
            StaffingVerificationService verifications,
            LoginJournalService connexions,
            CompteService comptes,
            ApiKeyService apiKeys,
            ReliableAuthorSince reliableSince,
            CurrentAction currentAction) {
        this.currentAction = currentAction;
        this.comptes = comptes;
        this.apiKeys = apiKeys;
        this.reliableSince = reliableSince;
        this.journal = journal;
        this.referenceData = referenceData;
        this.verifications = verifications;
        this.connexions = connexions;
    }

    /**
     * One page of the edition's history, newest first.
     *
     * <p>Paged by a keyset cursor: the next page is asked with
     * {@code avant=<id of the last line shown>}, and a client knows there is
     * one by asking a line more than it shows. A period is not capped either —
     * every line of it is reached page after page.</p>
     *
     * @param limite how many lines, 200 when absent, 500 at most
     * @param nature {@code exports} keeps only the files that left the
     *               application, {@code donnees} only the changes a solve
     *               would be given (successes, as the solver screen counts
     *               them), {@code regles} only the changes of a rule's
     *               activation, weight or level — selected in the database, so the whole retention
     *               is searched, not the last page of every kind; absent,
     *               every action. Anything else is refused rather than read
     *               as « all »: a filter silently dropped would answer a
     *               question nobody asked.
     * @param auteur one author: an account id, {@code mcp}, {@code systeme} for
     *               the nightly jobs, or an animateur id — selected in the
     *               database like {@code nature}; one that wrote nothing in
     *               this edition gets an empty page, never a refusal that
     *               would tell which accounts exist. The lines written before
     *               the accounts existed all say {@code admin}, the
     *               configuration's account.
     * @param entite   what the lines bore upon ({@code ANIMATEUR}, {@code STAND},
     *                 {@code CRENEAU}, {@code PLANNING} for a seat…), selected in
     *                 the database; an unknown one is refused
     * @param entiteId which one: with {@code entite}, the whole history of one
     *                 fiche, however many lines the edition holds
     * @param depuis exclusive lower bound, ISO-8601 — the very instant
     *               {@code /changements} counts from
     * @param jusqua inclusive upper bound, ISO-8601
     * @param avant  the id of the last line already shown
     */
    @GET
    public List<EntreeHistoriqueView> list(
            @QueryParam("limite") Integer limite,
            @QueryParam("nature") @Schema(enumeration = {NATURE_EXPORTS, NATURE_DONNEES, NATURE_REGLES}) String nature,
            @QueryParam("auteur") String auteur,
            @QueryParam("entite") String entite,
            @QueryParam("entiteId") String entiteId,
            @QueryParam("depuis") String depuis,
            @QueryParam("jusqua") String jusqua,
            @QueryParam("avant") Long avant) {
        List<EntreeJournal> entrees = journal.page(
                nature(nature),
                auteur(auteur),
                entite(entite),
                entiteId == null || entiteId.isBlank() ? null : entiteId,
                optionalInstant(depuis, "depuis"),
                optionalInstant(jusqua, "jusqua"),
                avant,
                limite);
        Map<String, String> noms = noms();
        Map<String, String> stands = standNoms();
        Map<Long, StaffingVerification> checks = verifications.findAll(entrees.stream()
                .map(HistoriqueResource::verificationId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet()));
        return entrees.stream()
                .map(entree -> view(entree, noms::get, stands::get, checks))
                .toList();
    }

    /**
     * Never checked against a list: an author unknown to this edition answers
     * like a known one with no line — an empty page. Refusing it would tell an
     * organiser which account ids exist in editions they cannot read.
     */
    private static String auteur(String auteur) {
        return auteur == null || auteur.isBlank() ? null : auteur;
    }

    /**
     * Who wrote the lines of the edition, for the screen's selector, and since
     * when a line's author can be believed.
     */
    @GET
    @Path("/auteurs")
    public AuteursView auteurs() {
        Map<String, String> noms = noms();
        return new AuteursView(
                reliableSince.forCurrentEdition().orElse(null),
                journal.authors().stream()
                        .map(valeur -> new AuteurView(valeur, noms.get(valeur)))
                        .toList());
    }

    /**
     * @param fiableDepuis when the journal started naming the person's own
     *                     account — the application of the accounts migration;
     *                     {@code null} when it is not applied, or when no line
     *                     of the edition predates it. Older lines say
     *                     {@code admin} whoever acted, and are not rewritten.
     * @param auteurs      who wrote at least one line of the edition
     */
    public record AuteursView(@Schema(nullable = true) Instant fiableDepuis, List<AuteurView> auteurs) {}

    /**
     * @param valeur the value {@code auteur} takes to select this author
     * @param nom    the account's or animateur's name, {@code null} for the
     *               fixed identities and for a fiche deleted since
     */
    public record AuteurView(
            String valeur, @Schema(nullable = true) String nom) {}

    /** Refused when it names no entity: a filter silently dropped would answer a question nobody asked. */
    private static String entite(String entite) {
        if (entite == null || entite.isBlank()) {
            return null;
        }
        try {
            return ActionJournalisee.Entite.valueOf(entite).name();
        } catch (IllegalArgumentException e) {
            throw new BusinessError.Invalid("Objet inconnu : « " + entite + " ».");
        }
    }

    private static HistoryNature nature(String nature) {
        if (nature == null || nature.isBlank()) {
            return HistoryNature.ALL;
        }
        return switch (nature) {
            case NATURE_EXPORTS -> HistoryNature.EXPORTS;
            case NATURE_DONNEES -> HistoryNature.DATA_CHANGES;
            case NATURE_REGLES -> HistoryNature.RULES;
            default ->
                throw new BusinessError.Invalid("Nature d'action inconnue : « " + nature + " » (attendu « "
                        + NATURE_EXPORTS + " », « " + NATURE_DONNEES + " » ou « " + NATURE_REGLES + " »).");
        };
    }

    /**
     * The staffing check a line names, {@code null} for any other line — the
     * figures of a check are joined here like a name, never stored in the
     * journal, so « 140 : 12 sièges non pourvus » reads beside the line.
     */
    private static Long verificationId(EntreeJournal entree) {
        if (!ActionJournalisee.Entite.VERIFICATION_BESOIN.name().equals(entree.entite()) || entree.entiteId() == null) {
            return null;
        }
        try {
            return Long.valueOf(entree.entiteId());
        } catch (NumberFormatException _) {
            return null;
        }
    }

    /**
     * What changed in the problem since {@code depuis} — the count per
     * referential family, and the five most recent lines.
     *
     * <p>Read by the solver screen under « des données de référence ont été
     * modifiées depuis cette résolution » to say <em>what</em> moved. The
     * moment comes from the caller, which already holds the résolution's own:
     * the history answers « depuis quand ? » for anyone asking, and does not
     * need to know what a persisted plan is.</p>
     */
    @GET
    @Path("/changements")
    public ChangementsView changements(@QueryParam("depuis") String depuis) {
        ReferenceDataChanges changements = journal.changesSince(instant(depuis), RECENT_LINES);
        Map<String, String> noms = changements.dernieres().isEmpty() ? Map.of() : noms();
        Map<String, String> stands = changements.dernieres().isEmpty() ? Map.of() : standNoms();
        return new ChangementsView(
                changements.total(),
                changements.parEntite().stream()
                        .map(compte -> new CompteEntiteView(compte.entite().name(), compte.nombre()))
                        .toList(),
                changements.dernieres().stream()
                        .map(entree -> view(entree, noms::get, stands::get, Map.of()))
                        .toList());
    }

    /**
     * The data changes of {@code ]depuis ; jusqua]} grouped by fiche, in the
     * database: one row per fiche, how many times it was touched and the field
     * names — never a value. The name is joined here, like everywhere in the
     * history: a fiche deleted since reads as nobody.
     *
     * @param depuis exclusive lower bound, ISO-8601; absent or older than the
     *               retention, the answer says it may be incomplete
     * @param jusqua inclusive upper bound, ISO-8601
     */
    @GET
    @Path("/fiches")
    public FichesView fiches(@QueryParam("depuis") String depuis, @QueryParam("jusqua") String jusqua) {
        FichesModifiees reponse =
                journal.changedFiches(optionalInstant(depuis, "depuis"), optionalInstant(jusqua, "jusqua"));
        List<FicheModifiee> fiches = reponse.fiches();
        // Each family's names are read only when a row needs them, as changements() does.
        Map<String, Map<String, String>> noms = new java.util.HashMap<>();
        for (String entite : fiches.stream().map(FicheModifiee::entite).collect(Collectors.toSet())) {
            noms.put(entite, ficheNoms(entite));
        }
        return new FichesView(
                fiches.stream()
                        .map(f -> new FicheView(
                                f.entite(),
                                f.entiteId(),
                                f.entiteId() == null
                                        ? null
                                        : noms.getOrDefault(f.entite(), Map.of())
                                                .get(f.entiteId()),
                                f.nombre(),
                                f.dernierLe(),
                                f.champs()))
                        .toList(),
                reponse.incomplet(),
                reponse.conserveDepuis(),
                reponse.tronque());
    }

    private static final String ENTITE_ANIMATEUR = "ANIMATEUR";

    private static final String ENTITE_STAND = "STAND";

    /**
     * The readable names of one family, by id, joined now: a deleted fiche has none. An ad hoc exception is its
     * type and id only — its free-text reason and animateurs never travel here.
     */
    private Map<String, String> ficheNoms(String entite) {
        if (entite == null) {
            return Map.of();
        }
        return switch (entite) {
            case ENTITE_ANIMATEUR -> noms();
            case ENTITE_STAND -> standNoms();
            case "CRENEAU" ->
                referenceData.listCreneaux().stream()
                        .filter(c -> c.getId() != null)
                        .collect(Collectors.toMap(
                                c -> String.valueOf(c.getId()), ViolationFormatter::creneauLabel, (x, y) -> x));
            case "EMPLACEMENT" ->
                referenceData.listEmplacements().stream()
                        .filter(e -> e.getNom() != null)
                        .collect(Collectors.toMap(Emplacement::getId, Emplacement::getNom, (x, y) -> x));
            case "TYPOLOGIE" ->
                referenceData.listTypologies().stream()
                        .filter(t -> t.label() != null)
                        .collect(Collectors.toMap(TypologieItem::id, TypologieItem::label, (x, y) -> x));
            case "AJUSTEMENT" ->
                referenceData.listContraintesAdHoc().stream()
                        .filter(c -> c.getId() != null && c.getType() != null)
                        .collect(Collectors.toMap(
                                c -> String.valueOf(c.getId()), c -> String.valueOf(c.getType()), (x, y) -> x));
            default -> Map.of();
        };
    }

    /**
     * @param incomplet      the period reaches back past the retention, or has no start
     * @param conserveDepuis the oldest instant the history still holds
     * @param tronque        more fiches than one answer holds: the oldest were cut
     */
    public record FichesView(List<FicheView> fiches, boolean incomplet, Instant conserveDepuis, boolean tronque) {}

    /**
     * @param entite    the family, {@code null} for a line bearing on nothing nameable
     * @param entiteNom the name joined now (a timeslot: its day and hours), {@code null} for other families and for a fiche deleted since
     * @param nombre    how many changes the period holds on this fiche
     * @param champs    the union of the field names touched, never their values
     */
    public record FicheView(
            @Schema(nullable = true) String entite,
            @Schema(nullable = true) String entiteId,
            @Schema(nullable = true) String entiteNom,
            int nombre,
            Instant dernierLe,
            List<String> champs) {}

    private static Instant instant(String depuis) {
        if (depuis == null || depuis.isBlank()) {
            throw new BusinessError.Invalid("Le moment « depuis » est obligatoire (attendu une date ISO-8601).");
        }
        return optionalInstant(depuis, "depuis");
    }

    /** {@code null} when absent; refused when present and unreadable, never read as « no bound ». */
    private static Instant optionalInstant(String valeur, String nom) {
        if (valeur == null || valeur.isBlank()) {
            return null;
        }
        try {
            return Instant.parse(valeur);
        } catch (DateTimeParseException e) {
            throw new BusinessError.Invalid(
                    "Moment « " + nom + " » illisible : « " + valeur + " » (attendu une date ISO-8601).", e);
        }
    }

    /**
     * The summary the solver screen shows under its staleness hint.
     *
     * @param total     how many changes since, all families together
     * @param parEntite one entry per referential family touched
     * @param dernieres the most recent lines, newest first
     */
    public record ChangementsView(int total, List<CompteEntiteView> parEntite, List<EntreeHistoriqueView> dernieres) {}

    /** How many times one family moved; the screen writes « 3 animateurs » from it. */
    public record CompteEntiteView(String entite, int nombre) {}

    /**
     * The admin logins of the instance, newest first: every successful login,
     * every failure and every lockout of the form login, with the client
     * address (ADR 0076). Instance-wide: the same lines whatever edition the
     * request names, a login belonging to none.
     *
     * @param limite how many lines, 200 when absent, 500 at most
     * @param avant  the id of the last line already shown — the same keyset
     *               cursor as the history of actions
     */
    @InstanceOnly
    @GET
    @Path("/connexions")
    public List<AdminLoginView> connexions(@QueryParam("limite") Integer limite, @QueryParam("avant") Long avant) {
        return connexions.page(avant, limite).stream()
                .map(entree -> new AdminLoginView(
                        entree.id(), entree.survenuLe(), entree.evenement().name(), entree.adresse()))
                .toList();
    }

    /**
     * One attempt on the admin form login — never what was typed.
     *
     * @param evenement {@code CONNEXION}, {@code ECHEC}, {@code VERROUILLAGE}, {@code SECOURS_OUVERT}
     *                  or {@code CONNEXION_SECOURS}
     * @param adresse   the client address the login lock counts against
     */
    public record AdminLoginView(
            long id,
            Instant survenuLe,

            @Schema(enumeration = {"CONNEXION", "ECHEC", "VERROUILLAGE", "SECOURS_OUVERT", "CONNEXION_SECOURS"})
            String evenement,

            String adresse) {}

    /**
     * The edition's whole history over a period, as a CSV — what an auditor
     * keeps beyond the retention. Administrator only; the export is itself a
     * line of the history, carrying the period and nothing of the file.
     *
     * @param depuis exclusive lower bound, ISO-8601, absent for the whole retention
     * @param jusqua inclusive upper bound, ISO-8601
     */
    @InstanceOnly
    @GET
    @Path("/export")
    @NotForLecteur
    @Produces("text/csv")
    public Response exportActions(@QueryParam("depuis") String depuis, @QueryParam("jusqua") String jusqua) {
        Instant since = optionalInstant(depuis, "depuis");
        Instant until = optionalInstant(jusqua, "jusqua");
        List<EntreeJournal> lines = journal.period(since, until);
        recordPeriod(since, until);
        return CsvDownload.attachment(JournalCsv.actions(lines), "historique-des-actions.csv");
    }

    /**
     * The admin logins of the instance over a period, as a CSV; the client
     * address is truncated ({@link JournalCsv#truncateAddress}).
     */
    @InstanceOnly
    @GET
    @Path("/connexions/export")
    @NotForLecteur
    @Produces("text/csv")
    public Response exportConnexions(@QueryParam("depuis") String depuis, @QueryParam("jusqua") String jusqua) {
        Instant since = optionalInstant(depuis, "depuis");
        Instant until = optionalInstant(jusqua, "jusqua");
        List<LoginJournalEntry> lines = connexions.period(since, until);
        recordPeriod(since, until);
        return CsvDownload.attachment(JournalCsv.connexions(lines), "journal-des-connexions.csv");
    }

    /** The period asked for, as the only thing the export's own line says. */
    private void recordPeriod(Instant since, Instant until) {
        currentAction.champsModifies(
                List.of("depuis=" + (since == null ? "" : since), "jusqua=" + (until == null ? "" : until)));
    }

    /** The inventory of actions, so the screen can offer a filter it did not invent. */
    @GET
    @Path("/actions")
    public List<ActionView> actions() {
        return CatalogueActions.actions().values().stream()
                .map(action -> new ActionView(
                        action.code(),
                        action.libelle(),
                        action.entite() == null ? null : action.entite().name(),
                        action.export()))
                .sorted((a, b) -> a.libelle().compareToIgnoreCase(b.libelle()))
                .toList();
    }

    /** Names joined at read time: animateurs, the accounts an admin actor id designates, and the named API keys. */
    private Map<String, String> noms() {
        Map<String, String> noms = referenceData.listAnimateurs().stream()
                .collect(Collectors.toMap(Animateur::getId, Animateur::nomAffiche, (a, b) -> a));
        comptes.list().forEach(c -> noms.putIfAbsent(c.id(), c.nom() != null ? c.nom() : c.email()));
        // Revoked keys stay listed, so the line of a gesture they made keeps its name.
        apiKeys.list().forEach(k -> noms.put(ApiKeyService.PRINCIPAL_PREFIX + k.id(), k.nom()));
        return noms;
    }

    private static String entiteNom(
            EntreeJournal entree, UnaryOperator<String> nomDe, UnaryOperator<String> standNomDe) {
        if ("ANIMATEUR".equals(entree.entite())) {
            return nomDe.apply(entree.entiteId());
        }
        return targetsStand(entree) ? standNomDe.apply(entree.entiteId()) : null;
    }

    /** Stand names by id, joined at read time like the people's: a line keeps the id, a deleted stand names nothing. */
    private Map<String, String> standNoms() {
        return referenceData.listStands().stream()
                .filter(stand -> stand.getNom() != null)
                .collect(Collectors.toMap(Stand::getId, Stand::getNom, (a, b) -> a));
    }

    /** A line whose target id is a stand's: the family itself, and the report of a missing person on a shift. */
    private static boolean targetsStand(EntreeJournal entree) {
        return "STAND".equals(entree.entite()) || "MANQUE_SIGNALE".equals(entree.action());
    }

    private static EntreeHistoriqueView view(
            EntreeJournal entree,
            UnaryOperator<String> nomDe,
            UnaryOperator<String> standNomDe,
            Map<Long, StaffingVerification> checks) {
        Long verificationId = verificationId(entree);
        return new EntreeHistoriqueView(
                entree.id(),
                entree.survenuLe(),
                entree.acteur().name(),
                entree.acteurId(),
                nomDe.apply(entree.acteurId()),
                entree.action(),
                CatalogueActions.label(entree.action()),
                entree.entite(),
                entree.entiteId(),
                entiteNom(entree, nomDe, standNomDe),
                entree.champs(),
                entree.resultat().name(),
                entree.statut(),
                verificationId == null ? null : checks.get(verificationId));
    }

    /**
     * One line, ready to read.
     *
     * @param acteurNom  the actor's display name when they are an animateur
     *                   still on the roster, an account or a named API key, {@code null} otherwise — resolved
     *                   here and never stored
     * @param libelle    what the action says in French, from the catalogue
     * @param entiteNom  same as {@code acteurNom}, for what the action bore upon
     * @param champs     the field names an edit changed, or the names of what
     *                   an export took out — never their values
     * @param verification the staffing check the line names, as it stands
     *                   now — its team, its time and its outcome; {@code null}
     *                   on every other line, and on a check since deleted with
     *                   its edition
     */
    public record EntreeHistoriqueView(
            long id,
            Instant survenuLe,
            String acteur,
            @Schema(nullable = true) String acteurId,
            @Schema(nullable = true) String acteurNom,
            String action,
            String libelle,
            @Schema(nullable = true) String entite,
            @Schema(nullable = true) String entiteId,
            @Schema(nullable = true) String entiteNom,
            List<String> champs,
            String resultat,
            @Schema(nullable = true) Integer statut,
            @Schema(nullable = true) StaffingVerification verification) {}

    /**
     * One entry of the action inventory, for the screen's filter.
     *
     * @param export whether the action is a file leaving the application —
     *               the catalogue's classification, which the screen reads
     *               rather than guessing from the code
     */
    public record ActionView(
            String code,
            String libelle,
            @Schema(nullable = true) String entite,
            boolean export) {}
}
