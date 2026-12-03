package dev.sylvain.planning.service.rh;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.analyse.RapportConformite.MissingAuthorisation;
import dev.sylvain.planning.service.referentiel.JoursEvenement;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import dev.sylvain.planning.service.rh.AutorisationsMineur.Autorisation;
import dev.sylvain.planning.service.rh.AutorisationsMineur.Etat;
import dev.sylvain.planning.service.rh.AutorisationsMineur.Type;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * The follow-up of the authorisations of the animateurs under 16 on the first day of the edition
 * (Code du travail L4153-3 and D4153-5). It <b>decides nothing for the solver</b> and refuses no solve: it
 * only says what is still to obtain before the event, in « Prêt pour l'événement » and in the compliance
 * report.
 *
 * <p>Someone turning 16 during the event stays concerned: the reading is the first day, never a later one.
 * An edition with no timeslot has no first day, so nobody is concerned and nothing is reported.</p>
 */
@ApplicationScoped
public class AutorisationsMineurService {

    /** What a write sends: the state asked for, its date, and the stamp read before. */
    @Schema(name = "AutorisationEnvoyee")
    public record Demande(
            Etat etat,
            @Schema(nullable = true) LocalDate date,
            @Schema(nullable = true) Instant modifieLe) {}

    private final AutorisationsRepository repository;
    private final ReferenceDataService referenceData;

    @Inject
    public AutorisationsMineurService(AutorisationsRepository repository, ReferenceDataService referenceData) {
        this.repository = repository;
        this.referenceData = referenceData;
    }

    /** The follow-up of one animateur; not concerned, it is empty of any authorisation to obtain. */
    public AutorisationsMineur of(String animateurId) {
        Animateur animateur = required(animateurId);
        boolean concerne = concerned(animateur, firstDay());
        return view(concerne, repository.all().getOrDefault(animateurId, List.of()));
    }

    /**
     * Writes one authorisation of one animateur.
     *
     * @throws BusinessError.Invalid when the animateur is not concerned, or a date is missing or misplaced
     * @throws BusinessError.Stale when the row moved since it was read
     */
    public Autorisation save(String animateurId, Type type, Demande sent) {
        Animateur animateur = required(animateurId);
        if (sent == null || sent.etat() == null) {
            throw new BusinessError.Invalid("Indiquez l'état de l'autorisation.");
        }
        // Putting a line back to « à demander » deletes its row, concerned or not: it is how a stale row goes.
        if (sent.etat() != Etat.A_DEMANDER && !concerned(animateur, firstDay())) {
            throw new BusinessError.Invalid("L'animateur " + animateurId + " n'a pas moins de 16 ans le premier jour "
                    + "de l'événement : aucune autorisation n'est suivie pour lui.");
        }
        boolean dated = sent.etat() == Etat.DEMANDEE || sent.etat() == Etat.RECUE;
        if (dated && sent.date() == null) {
            throw new BusinessError.Invalid("Indiquez la date à laquelle l'autorisation a été "
                    + (sent.etat() == Etat.DEMANDEE ? "demandée" : "reçue") + ".");
        }
        if (dated && sent.date().isAfter(LocalDate.now())) {
            throw new BusinessError.Invalid(
                    "La date d'une autorisation demandée ou reçue ne peut pas être dans le futur.");
        }
        return repository.replace(animateurId, type, sent.etat(), dated ? sent.date() : null, sent.modifieLe());
    }

    /** Concerned animateurs among {@code ids} with what they still lack, one entry per missing authorisation. */
    public List<MissingAuthorisation> missing(Set<String> ids) {
        LocalDate first = firstDay();
        Map<String, List<Autorisation>> rows = repository.all();
        List<MissingAuthorisation> manquantes = new ArrayList<>();
        for (Animateur animateur : referenceData.listAnimateurs()) {
            if (ids.contains(animateur.getId()) && concerned(animateur, first)) {
                for (Autorisation a : view(true, rows.getOrDefault(animateur.getId(), List.of()))
                        .autorisations()) {
                    if (a.etat().isMissing()) {
                        manquantes.add(new MissingAuthorisation(
                                animateur.getId(), animateur.nomAffiche(), a.type(), a.etat(), a.date()));
                    }
                }
            }
        }
        manquantes.sort(Comparator.comparing(MissingAuthorisation::nom, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(MissingAuthorisation::animateurId)
                .thenComparing(MissingAuthorisation::type));
        return manquantes;
    }

    /** How many authorisations are still to obtain over the edition: the count « Prêt pour l'événement » shows. */
    public int missingCount() {
        LocalDate first = firstDay();
        Map<String, List<Autorisation>> rows = repository.all();
        return (int) referenceData.listAnimateurs().stream()
                .filter(animateur -> concerned(animateur, first))
                .mapToLong(animateur -> view(true, rows.getOrDefault(animateur.getId(), List.of()))
                        .missing())
                .sum();
    }

    /** The two tracked types in order, each with its stored row or its default. */
    private static AutorisationsMineur view(boolean concerne, List<Autorisation> stored) {
        if (!concerne) {
            return new AutorisationsMineur(
                    false,
                    Arrays.stream(Type.values()).map(Autorisation::defaultOf).toList());
        }
        return new AutorisationsMineur(
                true,
                Arrays.stream(Type.values())
                        .map(type -> stored.stream()
                                .filter(a -> a.type() == type)
                                .findFirst()
                                .orElseGet(() -> Autorisation.defaultOf(type)))
                        .toList());
    }

    /** Under 16 on the first day of the event; nobody while the edition has no timeslot. */
    private static boolean concerned(Animateur animateur, LocalDate first) {
        return first != null && animateur.isUnder16On(first);
    }

    private LocalDate firstDay() {
        return JoursEvenement.of(referenceData.listCreneaux()).first();
    }

    private Animateur required(String animateurId) {
        return referenceData
                .findAnimateur(animateurId)
                .orElseThrow(() -> new BusinessError.NotFound("Animateur inconnu : " + animateurId));
    }
}
