package dev.sylvain.planning.service.journee;

import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.ConcurrentModificationGuard;
import dev.sylvain.planning.service.journee.NoteSiegeRepository.Key;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * The free note of a seat, read and written in the Siège panel, read on the
 * Journée and Aujourd'hui pages — and by nothing that leaves for an animateur
 * (a mail, the espace, a PDF, the calendar feed, the wall display, « Mon
 * stand »): {@code NoteSiegeExclusionStructuralTest} holds that perimeter.
 *
 * <p>The note belongs to the seat <b>group</b> (same stand, day and hours), not to one
 * seat of an effectif above one, and not to the person: it follows the seat when a
 * solve rewrites the plan, and says so ({@code orpheline}) when no seat carries its key
 * any more. Open while a solve runs: it lives outside {@code poste_affectation}, which
 * is all the landing rewrites.</p>
 *
 * <p>Free text can name somebody: the journal records the field name, never the value,
 * and no notification carries it.</p>
 */
@ApplicationScoped
public class NoteSiegeService {

    /** The longest note: a line to pass on, not a document. */
    public static final int MAX_LENGTH = 280;

    /**
     * A note and the seat it is laid on.
     *
     * @param orpheline no seat carries its key any more (the plan was rewritten): shown as such, deletable
     */
    public record NoteSiegeView(
            String standId,
            LocalDate jour,
            LocalTime heureDebut,
            LocalTime heureFin,
            String texte,
            Instant modifieLe,
            boolean orpheline) {}

    private final NoteSiegeRepository repository;

    @Inject
    public NoteSiegeService(NoteSiegeRepository repository) {
        this.repository = repository;
    }

    /** The notes of the edition, or of one day when {@code jour} is given. */
    public List<NoteSiegeView> list(LocalDate jour) {
        return repository.list(jour).stream().map(NoteSiegeService::view).toList();
    }

    /**
     * Lays or changes the note of a seat group. {@code expected} is the stamp the caller read,
     * {@code null} for a note it believes new: a note written since is a stale write.
     *
     * @throws BusinessError.Invalid when the text is empty, over {@link #MAX_LENGTH}, or no seat has this key
     * @throws BusinessError.Stale   when somebody wrote the note since
     */
    public NoteSiegeView save(Key key, String texte, Instant expected) {
        String clean = texte == null ? "" : texte.strip();
        if (clean.isEmpty()) {
            throw new BusinessError.Invalid("La note est vide : écrivez-la ou supprimez-la.");
        }
        if (clean.codePointCount(0, clean.length()) > MAX_LENGTH) {
            throw new BusinessError.Invalid("La note est trop longue : " + MAX_LENGTH + " caractères au plus ("
                    + clean.codePointCount(0, clean.length()) + " saisis).");
        }
        if (!repository.seatExists(key)) {
            throw new BusinessError.Invalid("Aucun siège ne porte ce stand, ce jour et ces horaires.");
        }
        Instant written = repository.save(key, clean, expected);
        if (written == null) {
            throw stale(key);
        }
        return new NoteSiegeView(key.standId(), key.jour(), key.heureDebut(), key.heureFin(), clean, written, false);
    }

    /**
     * Deletes the note, orphan or not; deleting what is not there is not an error.
     *
     * @throws BusinessError.Stale when {@code expected} is given and the note was written since
     */
    public void delete(Key key, Instant expected) {
        if (!repository.delete(key, expected)
                && expected != null
                && repository.find(key).isPresent()) {
            throw stale(key);
        }
    }

    private BusinessError.Stale stale(Key key) {
        Instant current =
                repository.find(key).map(NoteSiegeRepository.Stored::modifieLe).orElse(null);
        return ConcurrentModificationGuard.stale("note_siege", current);
    }

    private static NoteSiegeView view(NoteSiegeRepository.Stored stored) {
        Key key = stored.key();
        return new NoteSiegeView(
                key.standId(),
                key.jour(),
                key.heureDebut(),
                key.heureFin(),
                stored.texte(),
                stored.modifieLe(),
                !stored.siegeExiste());
    }
}
