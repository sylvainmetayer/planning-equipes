package dev.sylvain.planning.service.rgpd;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.Edition;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.EditionContext;
import dev.sylvain.planning.service.ReferenceDataChangeTracker;
import dev.sylvain.planning.service.backup.BackupService;
import dev.sylvain.planning.service.demo.RefusedOnDemoInstance;
import dev.sylvain.planning.service.edition.EditionService;
import dev.sylvain.planning.service.export.PersonDataPdf;
import dev.sylvain.planning.service.journal.ConservationJournalRepository;
import dev.sylvain.planning.service.journal.ConservationNature;
import dev.sylvain.planning.service.publication.PlanPublieService;
import dev.sylvain.planning.service.rgpd.PersonDataCatalogue.Carrier;
import dev.sylvain.planning.service.rgpd.PersonDataCatalogue.RowFate;
import dev.sylvain.planning.service.rgpd.PersonRequestRepository.Identity;
import dev.sylvain.planning.service.rgpd.PersonRequestRepository.Inventory;
import dev.sylvain.planning.service.rgpd.PersonRequestRepository.Section;
import dev.sylvain.planning.service.solve.ConstraintAnalysisStore;
import dev.sylvain.planning.service.solve.SolverJobService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.jboss.logging.Logger;

/**
 * The requests of one person about their data — access (GDPR article 15) and erasure (article 17)
 * — for the administrator (ADR 0146). A person has one fiche per edition, possibly under two
 * spellings: the search proposes, the administrator confirms the set of fiches the request covers,
 * and every operation then runs edition by edition through {@link EditionContext#executeIn}.
 *
 * <p>Neither anonymisation nor deletion is a default: the preview shows both outcomes, and the
 * administrator chooses. An export, an anonymisation and a deletion all need the identity check
 * of the requester recorded first, as two closed lists, and each writes one line per edition to
 * the journal of conservation — a nature, counts, the account, never a name.</p>
 *
 * <p>Open in every phase of the edition and whatever its activity: nothing leaves the
 * application. Refused while a solve holds an edition concerned ({@link PersonRequestGuard}), on a
 * demo instance, and to everybody but an administrator (the resource).</p>
 */
@ApplicationScoped
public class PersonRequestService {

    /** Who made the request. A minor's request may come from their legal representative. */
    public enum RequesterKind {
        PERSONNE,
        REPRESENTANT_LEGAL
    }

    /** How the identity of the requester was checked: a closed list, so that no free text can hold a name. */
    public enum IdentityCheck {
        PIECE_IDENTITE,
        COURRIEL_DEPUIS_ADRESSE_CONNUE,
        CONNU_DE_L_ORGANISATION,
        AUTRE_JUSTIFICATIF
    }

    /** One fiche of one edition, as the administrator confirmed it. */
    public record FicheRef(String editionId, String animateurId) {}

    /** What the search proposes: a fiche that looks like the person asked for. */
    public record PersonCandidate(
            String editionId,
            String editionNom,
            String animateurId,
            String prenom,
            String nom,
            @Schema(nullable = true) String email,
            LocalDate dateNaissance) {}

    /** The rows a fiche holds in one table, and what each outcome does to them. */
    public record PreviewLine(String table, int lignes, RowFate anonymisation, RowFate suppression) {}

    /** The preview of one confirmed fiche. */
    public record FichePreview(
            String editionId,
            String editionNom,
            String animateurId,
            String prenom,
            String nom,
            List<PreviewLine> lines) {}

    /** A copy taken before a wipe that holds the person: deleted by both outcomes. */
    public record CopyPreview(String editionId, long id, String origine, Instant creeLe) {}

    /** A sentence the screen says, by code, and which outcome it concerns ({@code ANONYMISATION}, {@code SUPPRESSION}, {@code TOUTES}). */
    public record PreviewNote(String code, String portee) {}

    /**
     * What each outcome would touch and what neither can.
     *
     * @param dumpsConserves how many nightly dumps the instance keeps, none being touched
     */
    public record PersonPreview(
            List<FichePreview> fiches, List<CopyPreview> copies, int dumpsConserves, List<PreviewNote> notes) {}

    /** The request as the administrator made it: the fiches, and who asked and how their identity was checked. */
    @Schema(requiredProperties = {"fiches"})
    public record PersonRequest(List<FicheRef> fiches, RequesterKind demandeur, IdentityCheck verification) {}

    /** How one edition's part of an operation ended: done now, found already done (a retry), or failed. */
    public enum OutcomeState {
        DONE,
        ALREADY_DONE,
        FAILED
    }

    /**
     * What an operation did to one edition's fiche: counts per table, never a name.
     *
     * @param refus why it failed, a sentence naming nobody; absent unless {@code etat} is {@code FAILED}
     */
    public record EditionOutcome(
            String editionId,
            Map<String, Integer> objets,
            OutcomeState etat,
            @Schema(nullable = true) String refus) {

        static EditionOutcome done(String editionId, Map<String, Integer> objets) {
            return new EditionOutcome(editionId, objets, OutcomeState.DONE, null);
        }
    }

    /** What an anonymisation or a deletion did. */
    public record PersonOutcome(List<EditionOutcome> editions, int copiesSupprimees) {}

    /** The paper of an export. */
    @SuppressWarnings("java:S6218") // never compared nor hashed: handed straight to the HTTP response
    public record Document(byte[] content, String fileName) {}

    private static final Logger LOG = Logger.getLogger(PersonRequestService.class);

    private static final int MIN_QUERY = 3;

    /** More matches than this and the query is refused: a silent cut could leave out the fiche that matters. */
    static final int MAX_CANDIDATES = 200;

    private static final int MAX_FICHES = 50;

    private final EditionService editions;

    private final EditionContext editionContext;

    private final PersonRequestRepository repository;

    private final PersonRequestGuard guard;

    private final PersonDataPdf pdf;

    private final ConservationJournalRepository journal;

    private final ReferenceDataChangeTracker changeTracker;

    private final ConstraintAnalysisStore analysisStore;

    private final PlanPublieService publishedPlan;

    private final BackupService backups;

    private final ObjectMapper mapper;

    @Inject
    public PersonRequestService(
            EditionService editions,
            EditionContext editionContext,
            PersonRequestRepository repository,
            PersonRequestGuard guard,
            PersonDataPdf pdf,
            ConservationJournalRepository journal,
            ReferenceDataChangeTracker changeTracker,
            ConstraintAnalysisStore analysisStore,
            PlanPublieService publishedPlan,
            BackupService backups,
            ObjectMapper mapper) {
        this.editions = editions;
        this.editionContext = editionContext;
        this.repository = repository;
        this.guard = guard;
        this.pdf = pdf;
        this.journal = journal;
        this.changeTracker = changeTracker;
        this.analysisStore = analysisStore;
        this.publishedPlan = publishedPlan;
        this.backups = backups;
        this.mapper = mapper;
    }

    /* -------------------------------- search -------------------------------- */

    /**
     * The fiches whose name or address contains every word of {@code query}, edition by edition, in
     * the editions the caller may see. Several fiches may be the same person: nothing here decides it.
     */
    @RefusedOnDemoInstance("aucune demande de personne n'y est traitée.")
    public List<PersonCandidate> findCandidates(String query) {
        String normalised = PersonRequestRepository.normalise(query);
        if (normalised.length() < MIN_QUERY) {
            throw new BusinessError.Invalid("Saisissez au moins " + MIN_QUERY + " caractères.");
        }
        List<String> words = List.of(normalised.split(" "));
        List<PersonCandidate> found = new ArrayList<>();
        for (Edition edition : visibleEditions()) {
            List<Animateur> fiches = editionContext.executeIn(edition.getId(), repository::listFiches);
            for (Animateur fiche : fiches) {
                String haystack = PersonRequestRepository.normalise(fiche.getPrenom() + " " + fiche.getNom() + " "
                        + (fiche.getEmail() == null ? "" : fiche.getEmail()));
                if (words.stream().allMatch(haystack::contains)) {
                    if (found.size() >= MAX_CANDIDATES) {
                        throw new BusinessError.Invalid("Trop de fiches correspondent (plus de " + MAX_CANDIDATES
                                + ") : affinez la recherche.");
                    }
                    found.add(new PersonCandidate(
                            edition.getId(),
                            edition.getNom(),
                            fiche.getId(),
                            fiche.getPrenom(),
                            fiche.getNom(),
                            fiche.getEmail(),
                            fiche.getDateNaissance()));
                }
            }
        }
        return found;
    }

    /* -------------------------------- preview -------------------------------- */

    /** What an anonymisation and a deletion would each touch, per edition, and what neither can touch. */
    @RefusedOnDemoInstance("aucune demande de personne n'y est traitée.")
    public PersonPreview preview(List<FicheRef> refs) {
        List<Resolved> resolved = resolve(refs, false);
        List<FichePreview> fiches = new ArrayList<>();
        List<CopyPreview> copies = new ArrayList<>();
        for (Resolved r : resolved) {
            Inventory inventory = editionContext.executeIn(
                    r.editionId(), () -> repository.inventory(r.fiche().getId(), identity(r, resolved)));
            List<PreviewLine> lines = new ArrayList<>();
            for (Carrier carrier : PersonDataCatalogue.CARRIERS) {
                int rows = inventory.counts().getOrDefault(carrier.table(), 0);
                if (rows > 0) {
                    lines.add(new PreviewLine(carrier.table(), rows, carrier.anonymisation(), carrier.erasure()));
                }
            }
            fiches.add(new FichePreview(
                    r.editionId(),
                    r.editionNom(),
                    r.fiche().getId(),
                    r.fiche().getPrenom(),
                    r.fiche().getNom(),
                    lines));
            inventory
                    .copies()
                    .forEach(copy ->
                            copies.add(new CopyPreview(r.editionId(), copy.id(), copy.origine(), copy.creeLe())));
        }
        return new PersonPreview(
                fiches,
                copies,
                backups.state().retention(),
                List.of(
                        new PreviewNote("BIRTH_DATE_KEPT", "ANONYMISATION"),
                        new PreviewNote("SEATS_EMPTIED_LOCKS_LIFTED", "SUPPRESSION"),
                        new PreviewNote("PRE_WIPE_COPIES_DELETED", "TOUTES"),
                        new PreviewNote("NIGHTLY_DUMPS", "TOUTES"),
                        new PreviewNote("DOWNLOADED_PAPERS", "TOUTES"),
                        new PreviewNote("FREE_TEXT_NOT_ATTRIBUTABLE", "TOUTES")));
    }

    /* -------------------------------- export -------------------------------- */

    /** One readable PDF with the data of every confirmed fiche; one journal line per edition. */
    @RefusedOnDemoInstance("aucune demande de personne n'y est traitée.")
    public Document exportData(PersonRequest request, String compteId) {
        requireVerification(request);
        List<Resolved> resolved = resolve(request.fiches(), false);
        List<PersonDataPdf.Part> parts = new ArrayList<>();
        List<EditionOutcome> outcomes = new ArrayList<>();
        for (Resolved r : resolved) {
            Identity identity = identity(r, resolved);
            List<Section> sections = editionContext.executeIn(
                    r.editionId(), () -> repository.sections(r.fiche().getId(), identity));
            parts.add(new PersonDataPdf.Part(
                    r.editionNom(),
                    r.fiche().getId(),
                    sections.stream()
                            .map(section ->
                                    new PersonDataPdf.Block(section.titre(), section.colonnes(), section.lignes()))
                            .toList()));
            Map<String, Integer> counts = new LinkedHashMap<>();
            sections.forEach(
                    section -> counts.put(section.table(), section.lignes().size()));
            outcomes.add(EditionOutcome.done(r.editionId(), counts));
        }
        Instant now = Instant.now();
        byte[] content = pdf.render(parts, now);
        outcomes.forEach(outcome -> record(ConservationNature.EXPORT_PERSONNE, request, outcome, compteId));
        return new Document(content, PersonDataPdf.fileName(now));
    }

    /* ------------------------------ the two outcomes ------------------------------ */

    /** The fiche and its hours stay, nothing identifies the person any more; the copies holding them are deleted. */
    @RefusedOnDemoInstance("aucune demande de personne n'y est traitée.")
    public PersonOutcome anonymise(PersonRequest request, String compteId) {
        return apply(request, compteId, ConservationNature.ANONYMISATION_PERSONNE, repository::anonymise);
    }

    /** The fiche and every row naming it go; the plan stays coherent; the copies holding them are deleted. */
    @RefusedOnDemoInstance("aucune demande de personne n'y est traitée.")
    public PersonOutcome erase(PersonRequest request, String compteId) {
        return apply(request, compteId, ConservationNature.SUPPRESSION_PERSONNE, repository::erase);
    }

    private PersonOutcome apply(
            PersonRequest request,
            String compteId,
            ConservationNature nature,
            java.util.function.BiFunction<String, Identity, Inventory> operation) {
        requireVerification(request);
        List<Resolved> resolved = resolve(request.fiches(), true);
        // Before anything is written: a solve landing would bring the person back.
        guard.refuseIfSolvingIn(
                resolved.stream().map(Resolved::editionId).distinct().toList());
        List<EditionOutcome> outcomes = new ArrayList<>();
        int copies = 0;
        try {
            for (Resolved r : resolved) {
                if (r.fiche() == null || (nature == ConservationNature.ANONYMISATION_PERSONNE && anonymised(r))) {
                    // A retry: this fiche is already gone, or already anonymised.
                    outcomes.add(new EditionOutcome(r.editionId(), Map.of(), OutcomeState.ALREADY_DONE, null));
                    continue;
                }
                Identity identity = identity(r, resolved);
                try {
                    // Asked again at the moment this edition is written: a solve may have started since.
                    guard.refuseIfSolvingIn(List.of(r.editionId()));
                    Inventory inventory = editionContext.executeIn(r.editionId(), () -> {
                        Inventory done = operation.apply(r.fiche().getId(), identity);
                        changeTracker.markModified();
                        return done;
                    });
                    copies += inventory.copies().size();
                    EditionOutcome outcome = EditionOutcome.done(r.editionId(), inventory.counts());
                    outcomes.add(outcome);
                    // One line per edition, as soon as that edition is done: a later failure never leaves it
                    // unrecorded.
                    record(nature, request, outcome, compteId);
                } catch (RuntimeException e) {
                    LOG.error("A request of a person failed in edition " + r.editionId(), e);
                    outcomes.add(new EditionOutcome(r.editionId(), Map.of(), OutcomeState.FAILED, refusal(e)));
                } finally {
                    // The seats of the publication in force are kept in memory, and the snapshots may be rewritten.
                    publishedPlan.forgetSeats(r.editionId());
                }
            }
        } finally {
            // The last analysis of a plan may quote the person: it is re-derived from the plan on the next read.
            analysisStore.clear();
        }
        return new PersonOutcome(outcomes, copies);
    }

    /** Whether the fiche already is what an anonymisation leaves: the label built from its id. */
    private static boolean anonymised(Resolved r) {
        return "Personne".equals(r.fiche().getPrenom())
                && r.fiche().getId().equals(r.fiche().getNom());
    }

    /** A sentence for the screen, naming nobody and quoting no SQL. */
    private static String refusal(RuntimeException e) {
        if (e instanceof SolverJobService.SolverBusyException) {
            return "Un calcul tient cette édition : réessayez quand il sera terminé.";
        }
        if (e instanceof BusinessError) {
            return e.getMessage();
        }
        return "Échec technique : le détail est dans le journal du serveur.";
    }

    /* -------------------------------- helpers -------------------------------- */

    /** {@code fiche} is {@code null} only for a retry that finds it gone. */
    private record Resolved(String editionId, String editionNom, Animateur fiche) {}

    private List<Edition> visibleEditions() {
        return editions.listEditions().stream()
                .filter(edition -> editionContext.visibleToCaller(edition.getId()))
                .toList();
    }

    /** The confirmed fiches, found again in their edition (still there, still visible), or the request is refused. */
    private List<Resolved> resolve(List<FicheRef> refs, boolean lenient) {
        if (refs == null || refs.isEmpty()) {
            throw new BusinessError.Invalid("Confirmez au moins une fiche concernée par la demande.");
        }
        if (refs.size() > MAX_FICHES) {
            throw new BusinessError.Invalid("Trop de fiches pour une seule demande : " + MAX_FICHES + " au plus.");
        }
        Map<String, Edition> visible = new LinkedHashMap<>();
        visibleEditions().forEach(edition -> visible.put(edition.getId(), edition));
        Set<FicheRef> distinct = new LinkedHashSet<>(refs);
        List<Resolved> resolved = new ArrayList<>();
        for (FicheRef ref : distinct) {
            Edition edition = ref == null || ref.editionId() == null ? null : visible.get(ref.editionId());
            if (edition == null) {
                throw new BusinessError.NotFound("Édition inconnue pour cette demande.");
            }
            Animateur fiche = ref.animateurId() == null
                    ? null
                    : editionContext
                            .executeIn(edition.getId(), () -> repository.findFiche(ref.animateurId()))
                            .orElse(null);
            if (fiche == null && lenient && ref.animateurId() != null) {
                resolved.add(new Resolved(edition.getId(), edition.getNom(), null));
                continue;
            }
            if (fiche == null) {
                throw new BusinessError.NotFound(
                        "Une fiche confirmée n'existe plus dans l'édition " + edition.getId() + ".");
            }
            resolved.add(new Resolved(edition.getId(), edition.getNom(), fiche));
        }
        return resolved;
    }

    /** What the copies before a wipe may know the person by: every confirmed fiche's names and address. */
    private static Identity identity(Resolved of, List<Resolved> all) {
        Set<String> names = new LinkedHashSet<>();
        Set<String> emails = new LinkedHashSet<>();
        for (Resolved r : all) {
            if (r.fiche() == null) {
                continue;
            }
            names.add(Identity.nameKey(r.fiche().getPrenom(), r.fiche().getNom()));
            if (r.fiche().getEmail() != null && !r.fiche().getEmail().isBlank()) {
                emails.add(r.fiche().getEmail().trim().toLowerCase(java.util.Locale.ROOT));
            }
        }
        return new Identity(of.fiche().getId(), names, emails);
    }

    private static void requireVerification(PersonRequest request) {
        if (request == null || request.demandeur() == null || request.verification() == null) {
            throw new BusinessError.Invalid(
                    "Indiquez qui fait la demande et comment son identité a été vérifiée avant de poursuivre.");
        }
    }

    /** The line of the journal of conservation: the nature, the counts, who asked and how it was checked — no name. */
    private void record(ConservationNature nature, PersonRequest request, EditionOutcome outcome, String compteId) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("edition", outcome.editionId());
        detail.put("demandeur", request.demandeur().name());
        detail.put("verification", request.verification().name());
        detail.put("objets", outcome.objets());
        try {
            journal.append(
                    nature,
                    outcome.editionId(),
                    outcome.objets().values().stream()
                            .mapToInt(Integer::intValue)
                            .sum(),
                    mapper.writeValueAsString(detail),
                    compteId);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to write a line of the journal of conservation", e);
        }
    }
}
