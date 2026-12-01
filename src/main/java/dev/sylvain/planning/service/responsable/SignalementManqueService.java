package dev.sylvain.planning.service.responsable;

import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.EditionContext;
import dev.sylvain.planning.service.RateLimitVerdict;
import dev.sylvain.planning.service.compte.Compte;
import dev.sylvain.planning.service.espace.DeclarationRateLimiter;
import dev.sylvain.planning.service.espace.JourJClock;
import dev.sylvain.planning.service.journal.JournalActionService;
import dev.sylvain.planning.service.responsable.ResponsableView.StandResponsable;
import dev.sylvain.planning.service.responsable.SignalementManqueRepository.Manque;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

/**
 * « Il manque quelqu'un »: the one write of the responsable de stand. A shift
 * of one of <b>their</b> stands, as the published plan shows it, that has
 * started and not ended, and somebody is expected on: nothing else is
 * accepted, and nothing but the shift travels (no name, no free text, no
 * reason) — so there is nothing to leak. It changes neither the plan nor the
 * realised: the organisation reads it on the Aujourd'hui screen, where it sees
 * who holds the seats, and files it ({@link #file}). The shift is validated
 * against {@link ResponsableService#view}, the same projection the screen
 * shows, so a stand or a window the responsable cannot see is refused as
 * unknown.
 */
@ApplicationScoped
public class SignalementManqueService {

    /** Over the ceiling of reports per window: the resource answers {@code 429} with the delay left. */
    public static class TooManyRequests extends RuntimeException {

        private final long secondsBeforeNextTry;

        TooManyRequests(long secondsBeforeNextTry) {
            super("Trop de signalements envoyés coup sur coup : réessayez dans "
                    + Math.max(1, (secondsBeforeNextTry + 59) / 60) + " minute(s).");
            this.secondsBeforeNextTry = secondsBeforeNextTry;
        }

        public long secondsBeforeNextTry() {
            return secondsBeforeNextTry;
        }
    }

    private final SignalementManqueRepository repository;
    private final ResponsableService responsables;
    private final EditionContext editionContext;
    private final JourJClock clock;
    private final DeclarationRateLimiter rateLimiter;
    private final JournalActionService journal;

    @Inject
    public SignalementManqueService(
            SignalementManqueRepository repository,
            ResponsableService responsables,
            EditionContext editionContext,
            JourJClock clock,
            DeclarationRateLimiter rateLimiter,
            JournalActionService journal) {
        this.repository = repository;
        this.responsables = responsables;
        this.editionContext = editionContext;
        this.clock = clock;
        this.rateLimiter = rateLimiter;
        this.journal = journal;
    }

    /**
     * Reports that somebody is missing on the shift of {@code standId} starting at {@code debut}.
     *
     * @throws BusinessError.NotFound a stand or a shift out of the caller's scope
     * @throws BusinessError.Invalid  the shift is not under way, or nobody is expected on it
     * @throws BusinessError.Conflict the shift already has an open report
     * @throws TooManyRequests        over the ceiling
     */
    public void report(Compte compte, String standId, LocalDateTime debut) {
        if (debut == null) {
            throw new BusinessError.Invalid("Indiquez la vacation concernée.");
        }
        RateLimitVerdict verdict = rateLimiter.submitMissing(compte.id());
        if (!verdict.autorise()) {
            throw new TooManyRequests(verdict.secondsBeforeNextTry());
        }
        var vacation = responsables.view(compte).stands().stream()
                .filter(stand -> stand.standId().equals(standId))
                .map(StandResponsable::vacations)
                .flatMap(List::stream)
                .filter(candidate -> candidate.debut().equals(debut))
                .findFirst()
                .orElseThrow(() -> new BusinessError.NotFound("Aucune vacation à cette adresse."));
        String editionId = editionContext.activeEditionId().orElseThrow();
        editionContext.executeIn(editionId, () -> {
            LocalDateTime maintenant = clock.dateTime();
            if (vacation.debut().isAfter(maintenant) || !vacation.fin().isAfter(maintenant)) {
                throw new BusinessError.Invalid("Cette vacation n'est pas en cours : il n'y a rien à signaler.");
            }
            if (vacation.pourvus() == 0) {
                throw new BusinessError.Invalid(
                        "Personne n'est prévu sur cette vacation : les sièges vides sont déjà connus de l'organisation.");
            }
            repository.insert(standId, vacation.debut(), vacation.fin());
            journal.recordAdminAction("MANQUE_SIGNALE", standId);
        });
    }

    /** The open reports of the edition of the request, for the Aujourd'hui screen. */
    public List<Manque> open() {
        return repository.open();
    }

    /**
     * Files a report: the organisation took note, nothing else moves.
     *
     * @throws BusinessError.Conflict unknown or already settled
     */
    public void file(long id) {
        if (!repository.settle(id, Instant.now())) {
            throw new BusinessError.Conflict("Ce signalement est déjà classé.");
        }
    }
}
