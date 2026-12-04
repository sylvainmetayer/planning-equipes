package dev.sylvain.planning.service.referentiel;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.ContrainteAdHoc;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.TypeContrainteAdHoc;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.IdGenerator;
import dev.sylvain.planning.service.ReferenceDataChangeTracker;
import dev.sylvain.planning.service.journal.JournalActionService;
import dev.sylvain.planning.service.referentiel.ContrainteAdHocContradictions.Contradiction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/** The hand-entered constraints (affinités, incompatibilités, …) the solver reads as problem facts. */
@ApplicationScoped
public class ContrainteAdHocService {

    /**
     * The single refusal of an edit or a delete aimed at a grouped arrival a
     * validated covoiturage stands behind — REST, MCP and every other caller
     * of this service read the same sentence.
     */
    public static final String CARPOOL_BACKED =
            "Cette arrivée groupée vient d'une demande de covoiturage : annulez-la depuis "
                    + "Disponibilités > Covoiturage, qui prévient le groupe.";

    private final ContrainteAdHocRepository repository;

    private final CreneauService creneauService;

    private final StandRepository stands;

    private final AnimateurRepository animateurs;

    private final ReferenceDataChangeTracker changeTracker;

    private final IdGenerator ids;

    /** The account of the request, the author of an ajustement it creates — as the history names it. */
    private final JournalActionService journal;

    @Inject
    public ContrainteAdHocService(
            ContrainteAdHocRepository repository,
            CreneauService creneauService,
            StandRepository stands,
            AnimateurRepository animateurs,
            ReferenceDataChangeTracker changeTracker,
            IdGenerator ids,
            JournalActionService journal) {
        this.repository = repository;
        this.creneauService = creneauService;
        this.stands = stands;
        this.animateurs = animateurs;
        this.changeTracker = changeTracker;
        this.ids = ids;
        this.journal = journal;
    }

    public List<ContrainteAdHoc> list() {
        return repository.listContraintes();
    }

    /**
     * Create, or overwrite by id — the only write this resource has, so the
     * concurrent-edit check of the other referentials lives here: a payload
     * carrying the {@code modifieLe} it loaded is refused when the row moved
     * since, a payload without one (a creation, an import) is not checked.
     *
     * <p>Without an id, the ajustement is new and the application draws its
     * id (ADR 0050); with one, it must name an existing ajustement — an id is
     * no longer something a caller chooses.</p>
     */
    public ContrainteAdHoc create(ContrainteAdHoc contrainte) {
        requireKnownOrNew(contrainte);
        // Drawn before the contradiction check, which compares the candidate
        // with every other ajustement by id: an ajustement without one would
        // be checked against nothing. A refusal burns the number, never reused.
        if (contrainte.getId() == null) {
            contrainte.setId(ids.next(IdGenerator.Kind.CONTRAINTE));
        }
        checkShape(contrainte);
        requireKnownStand(contrainte);
        requireKnownAnimateurs(contrainte);
        refuseContradiction(contrainte);
        nameVacation(contrainte);
        stampAuthor(contrainte);
        if (contrainte.getCreeLe() == null) {
            contrainte.setCreeLe(Instant.now());
        }
        // POST is the only write path for an ajustement: re-posting an id is
        // how it is edited, so a taken id is not a duplicate — the stale
        // precondition below is what protects the other session's version.
        repository.saveContrainte(contrainte, false);
        changeTracker.markModified();
        return contrainte;
    }

    /**
     * The author an ajustement is created under, when the server code that
     * builds it did not name one ({@code jour-j}, {@code collecte}, {@code mcp}):
     * the account of the request, as the history writes it — {@code admin},
     * never a person. What a client sent is never read: the field is
     * read-only on the wire. Only a creation keeps it: an edit leaves the
     * stored author as it is, and reads it back ({@code upsertContrainte}).
     */
    private void stampAuthor(ContrainteAdHoc contrainte) {
        if (contrainte.getCreeParUtilisateurId() == null) {
            contrainte.setCreeParUtilisateurId(journal.nomAdmin());
        }
    }

    /** A blank id is a creation; any other must designate an ajustement of this edition. */
    private void requireKnownOrNew(ContrainteAdHoc contrainte) {
        if (contrainte.getId() != null && contrainte.getId().isBlank()) {
            contrainte.setId(null);
        }
        if (contrainte.getId() != null && !repository.contrainteExists(contrainte.getId())) {
            throw new BusinessError.Invalid("Ajustement inconnu : " + contrainte.getId()
                    + ". Un nouvel ajustement s'envoie sans identifiant : l'application en attribue un.");
        }
        if (contrainte.getId() != null) {
            refuseIfCarpoolBacked(contrainte.getId());
        }
    }

    /**
     * A grouped arrival a validated covoiturage stands behind is the
     * Covoiturage tab's: cancelling it there tells the group and records the
     * decision on their demands, while an edit or a delete from anywhere else
     * would leave them believing in a car that no longer exists. A grouped
     * arrival written by hand stays editable like any other ajustement.
     */
    private void refuseIfCarpoolBacked(String id) {
        if (repository.isCarpoolBacked(id)) {
            throw new BusinessError.Conflict(CARPOOL_BACKED);
        }
    }

    /** A stand the ajustement names must exist: the foreign key would answer with a 500. */
    private void requireKnownStand(ContrainteAdHoc contrainte) {
        if (contrainte.getStand() != null
                && !stands.standExists(contrainte.getStand().getId())) {
            throw new BusinessError.Invalid(
                    "Stand inconnu : " + contrainte.getStand().getId());
        }
    }

    /** An id the edition does not hold would only fail at the foreign key: refused here, by its id. */
    private void requireKnownAnimateurs(ContrainteAdHoc contrainte) {
        for (Animateur animateur : contrainte.getAnimateursConcernes()) {
            if (animateur == null || animateur.getId() == null || !animateurs.animateurExists(animateur.getId())) {
                throw new BusinessError.Invalid(
                        "Animateur inconnu : " + (animateur == null ? null : animateur.getId()));
            }
        }
    }

    /**
     * Fills in the day and the hours of the créneau a constraint is scoped to
     * (issue #577), so the scope survives a grid regeneration: the id is
     * re-resolved on read by joining on that natural key, and a rule written
     * for one slot never silently becomes a rule for the whole edition.
     */
    private void nameVacation(ContrainteAdHoc contrainte) {
        Creneau scope = contrainte.getCreneau();
        if (scope == null || scope.getId() == null) {
            return;
        }
        Creneau creneau = creneauService.find(scope.getId());
        if (creneau == null) {
            throw new BusinessError.Invalid("Créneau inconnu : " + scope.getId());
        }
        scope.setDate(creneau.getDate());
        scope.setHeureDebut(creneau.getHeureDebut());
        scope.setHeureFin(creneau.getHeureFin());
    }

    /**
     * Deletes one ajustement, unless it is a grouped arrival a validated
     * covoiturage stands behind — see {@link #refuseIfCarpoolBacked}.
     */
    public void delete(String id) {
        refuseIfCarpoolBacked(id);
        repository.deleteContrainte(id);
        changeTracker.markModified();
    }

    /**
     * Refuses a whole set at once, for the one entry point that writes several
     * exceptions in a single go: a scenario import. Same rules as the
     * single-entry check below — a file may not install a combination the form
     * refuses.
     *
     * <p>Every contradiction is named, not just the first: an import is fixed
     * by editing the file, and answering one contradiction per round-trip
     * would be a poor way to spend an afternoon.</p>
     */
    public void checkNoContradiction(List<ContrainteAdHoc> contraintes) {
        contraintes.forEach(ContrainteAdHocService::checkShape);
        List<Contradiction> contradictions = ContrainteAdHocContradictions.detectAll(contraintes);
        if (contradictions.isEmpty()) {
            return;
        }
        String detail = contradictions.stream().map(Contradiction::message).collect(Collectors.joining(" "));
        throw new BusinessError.Invalid("Les contraintes ad hoc de ce scénario se contredisent : " + detail);
    }

    /**
     * The one type whose shape is refused outright: a grouped arrival is a
     * car, two to four distinct people, and it names neither a timeslot nor a
     * stand — the rule reads whole days, so a scope would be silently
     * ignored.
     */
    static void checkShape(ContrainteAdHoc contrainte) {
        if (contrainte.getType() == null) {
            throw new BusinessError.Invalid("Le type de l'ajustement " + contrainte.getId() + " est obligatoire.");
        }
        if (contrainte.getStand() != null
                && (contrainte.getStand().getId() == null
                        || contrainte.getStand().getId().isBlank())) {
            throw new BusinessError.Invalid(
                    "Le stand de l'ajustement " + contrainte.getId() + " doit porter un identifiant.");
        }
        if (contrainte.getType() != TypeContrainteAdHoc.ARRIVEE_GROUPEE) {
            return;
        }
        long membres = contrainte.getAnimateursConcernes() == null
                ? 0
                : contrainte.getAnimateursConcernes().stream()
                        .filter(Objects::nonNull)
                        .map(Animateur::getId)
                        .filter(Objects::nonNull)
                        .distinct()
                        .count();
        if (membres < 2 || membres > 4) {
            throw new BusinessError.Invalid("Une arrivée groupée réunit de 2 à 4 animateurs distincts : "
                    + contrainte.getId() + " en compte " + membres + ".");
        }
        if (contrainte.getCreneau() != null || contrainte.getStand() != null) {
            throw new BusinessError.Invalid("Une arrivée groupée porte sur des journées entières : "
                    + contrainte.getId() + " ne doit viser ni créneau ni stand.");
        }
    }

    /**
     * An exception that cannot hold alongside one already recorded is refused
     * here rather than discovered as a negative hard score two minutes into
     * the next solve (issue #84) — the failure mode this replaces is silent
     * and expensive: the user reads "the solver can't do it" where the truth
     * is "your own exceptions contradict each other".
     *
     * <p>See {@link ContrainteAdHocContradictions} for what counts as a
     * contradiction — and for what is deliberately left to the solver.</p>
     */
    private void refuseContradiction(ContrainteAdHoc contrainte) {
        List<Contradiction> contradictions = ContrainteAdHocContradictions.detect(contrainte, list());
        if (!contradictions.isEmpty()) {
            throw new BusinessError.Invalid(contradictions.getFirst().message());
        }
    }
}
