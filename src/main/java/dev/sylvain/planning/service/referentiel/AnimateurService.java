package dev.sylvain.planning.service.referentiel;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.NiveauCompetence;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.IdGenerator;
import dev.sylvain.planning.service.ReferenceDataChangeTracker;
import dev.sylvain.planning.service.TokenOwner;
import dev.sylvain.planning.service.solve.RefusedWhileSolving;
import dev.sylvain.planning.service.solve.SolverJobService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

/** CRUD of the animateur referential, plus the espace access token they are reached by. */
@ApplicationScoped
public class AnimateurService {

    private final AnimateurRepository repository;

    private final TypologieService typologies;

    private final ReferenceDataChangeTracker changeTracker;

    private final IdGenerator ids;

    private final GelReferentielService gel;

    @Inject
    public AnimateurService(
            AnimateurRepository repository,
            TypologieService typologies,
            ReferenceDataChangeTracker changeTracker,
            IdGenerator ids,
            GelReferentielService gel) {
        this.repository = repository;
        this.typologies = typologies;
        this.changeTracker = changeTracker;
        this.ids = ids;
        this.gel = gel;
    }

    public List<Animateur> list() {
        return repository.listAnimateurs();
    }

    /**
     * Creates the fiche under an id the application draws (ADR 0050): an id
     * the caller sent is overwritten. Never one derived from the name — the
     * id is the one thing about an animateur that leaves over MCP.
     */
    public Animateur create(Animateur animateur) {
        validate(animateur, () -> null);
        animateur.setId(ids.next(IdGenerator.Kind.ANIMATEUR));
        repository.saveAnimateur(animateur, true);
        changeTracker.markModified();
        return animateur;
    }

    /**
     * Saves the animateur as edited.
     *
     * <p>Refused while a solve holds this edition's solver, for the same reason
     * as {@link #delete}: the landing persist rewrites {@code prenom},
     * {@code nom}, {@code date_naissance} and {@code manager} from the animateur
     * captured when the problem was built, and rewrites their competences and
     * off-days wholesale — so an edit made meanwhile would quietly revert
     * minutes later. See {@link SolverJobService#refuseIfSolving}.</p>
     *
     * <p>The bulk edit of the referential screen is this same method, once per
     * row ({@code ReferenceDataStore.saveMany} issues one
     * {@code PUT /api/animateurs/{id}} per animateur), so there is no
     * server-side batch to check once.</p>
     *
     * <p>Under a {@link ReferentialFamily#COMPETENCES} freeze, refused only
     * when the competences move — compared with the fiche as stored, so the
     * person's own data (availability, wishes, e-mail) stays open, and so
     * does a declaration applied through this same method (ADR 0052).</p>
     */
    @RefusedWhileSolving
    public Animateur update(String id, Animateur animateur) {
        return update(id, animateur, () -> find(id).orElse(null));
    }

    /**
     * {@link #update(String, Animateur)} for a caller that has already read
     * the fiche as stored — the facade, for its warnings; the competence grid,
     * for its rows — so a freeze compares against it instead of reading the
     * roster once more per row of a bulk edit.
     */
    @RefusedWhileSolving
    public Animateur update(String id, Animateur animateur, Animateur avant) {
        return update(id, animateur, () -> avant);
    }

    /** Both overloads, once each has refused a write while a solve runs. */
    private Animateur update(String id, Animateur animateur, Supplier<Animateur> avant) {
        if (!repository.animateurExists(id)) {
            throw new BusinessError.NotFound("Animateur inconnu : " + id);
        }
        animateur.setId(id);
        // Before the freeze compares: a competence may be named by the code of
        // its game category, and the stored fiche holds ids.
        validate(animateur, avant);
        gel.refuseIfFrozen(
                ReferentialFamily.COMPETENCES, () -> GelReferentielService.changesCompetences(avant.get(), animateur));
        repository.saveAnimateur(animateur, false);
        changeTracker.markModified();
        return animateur;
    }

    /**
     * Removes the animateur, and vacates the seats they held (see
     * {@link AnimateurRepository#deleteAnimateur}).
     *
     * <p>Refused while a solve holds the solver: that solve built its problem
     * from the referential as it stood at its start, and persisting its result
     * would re-insert the animateur — personal data coming back on its own,
     * minutes later. See {@link SolverJobService#refuseIfSolving}.</p>
     */
    @RefusedWhileSolving
    public void delete(String id) {
        repository.deleteAnimateur(id);
        changeTracker.markModified();
    }

    /** See {@link AnimateurRepository#addJourIndisponible}; the caller's transaction, the caller's refusal. */
    public void addJourIndisponible(Connection connection, String animateurId, LocalDate jour) throws SQLException {
        repository.addJourIndisponible(connection, animateurId, jour);
        changeTracker.markModified();
    }

    /** The day leaves the days off of the fiche. */
    @RefusedWhileSolving
    public void removeJourIndisponible(String animateurId, LocalDate jour) {
        repository.removeJourIndisponible(animateurId, jour);
        changeTracker.markModified();
    }

    /** The fiche as stored — also the before-image a freeze compares an edit against. */
    public Optional<Animateur> find(String id) {
        return repository.listAnimateurs().stream()
                .filter(candidat -> Objects.equals(candidat.getId(), id))
                .findFirst();
    }

    /**
     * The identity first, then the typologie ids. Competences and wishes are
     * both typologie ids, checked against the same referential.
     */
    private void validate(Animateur animateur, Supplier<Animateur> avant) {
        requireIdentity(animateur);
        requirePhoneFits(animateur.getTelephone(), null);
        requireCompetenceLevels(animateur.getCompetences(), null);
        // Refused only when the date is created or changes: a fiche stored before the check existed stays
        // editable for every other field. The stored fiche is read only when the date is implausible.
        LocalDate birth = animateur.getDateNaissance();
        if (birth != null && !isPlausibleBirthDate(birth, LocalDate.now())) {
            Animateur stored = avant.get();
            if (stored == null || !birth.equals(stored.getDateNaissance())) {
                requirePlausibleBirthDate(birth, null);
            }
        }
        // A typologie may be named by its code (ADR 0050): stored by its id.
        // One read of the referential for both lists, none when both are empty.
        boolean sansCompetences =
                animateur.getCompetences() == null || animateur.getCompetences().isEmpty();
        boolean sansSouhaits =
                animateur.getSouhaits() == null || animateur.getSouhaits().isEmpty();
        if (!sansCompetences || !sansSouhaits) {
            Map<String, String> parCle = typologies.idsByKey();
            animateur.setCompetences(TypologieService.resolveKeys(animateur.getCompetences(), parCle));
            animateur.setSouhaits(TypologieService.resolveIds(animateur.getSouhaits(), parCle));
        }
        if (animateur.getCompetences() != null) {
            typologies.validateIds(animateur.getCompetences().keySet());
        }
        if (animateur.getSouhaits() != null) {
            typologies.validateIds(animateur.getSouhaits());
        }
    }

    /**
     * Refuses a fiche without a prénom, a nom or a date de naissance, naming
     * every missing field in one sentence — the convention of the CSV import,
     * so the caller fixes the fiche once rather than field by field.
     *
     * <p>Not just a column constraint moved up: a blank name yields a fiche
     * nobody can recognise on a planning, and without a date de naissance
     * {@link Animateur#isMineurOn} and {@link Animateur#isMajeurOn} are
     * <b>both</b> false — the animateur silently escapes the minor regime and
     * the adult one alike. Shared by REST and MCP because both write through
     * here; the CSV import carries its own equivalent per row.</p>
     */
    static void requireIdentity(Animateur animateur) {
        List<String> missing = new ArrayList<>();
        if (animateur.getPrenom() == null || animateur.getPrenom().isBlank()) {
            missing.add("le prénom");
        }
        if (animateur.getNom() == null || animateur.getNom().isBlank()) {
            missing.add("le nom");
        }
        boolean birthDateMissing = animateur.getDateNaissance() == null;
        if (birthDateMissing) {
            missing.add("la date de naissance");
        }
        if (missing.isEmpty()) {
            return;
        }
        String fields = missing.size() == 1
                ? missing.getFirst()
                : String.join(", ", missing.subList(0, missing.size() - 1)) + " et " + missing.getLast();
        String verb = missing.size() == 1 ? " est obligatoire" : " sont obligatoires";
        String why =
                birthDateMissing ? " ; sans date de naissance, tout le régime mineur / majeur est indéterminé" : "";
        throw new BusinessError.Invalid("Fiche incomplète : " + fields + verb + why + ".");
    }

    /**
     * Refuses a phone number longer than its column, spaces around it aside
     * (they are trimmed when written), in a 400 rather than the database's
     * 500. The number itself is never quoted back: the sentence may travel
     * over MCP, which no phone number leaves by.
     *
     * @param champ the field named in a file being read, {@code null} for a
     *              fiche
     */
    public static void requirePhoneFits(String telephone, String champ) {
        if (telephone != null && telephone.trim().length() > Animateur.TELEPHONE_MAX) {
            throw new BusinessError.Invalid("Numéro de téléphone trop long : " + Animateur.TELEPHONE_MAX
                    + " caractères au plus" + (champ == null ? "" : " (" + champ + ")") + ".");
        }
    }

    /**
     * A competence without a level (an empty value in a file, a {@code null}
     * in a body) names nothing the solver can read, and used to fail as a 500
     * on its way to the database.
     *
     * @param champ the field named in a file being read, {@code null} for a
     *              fiche
     */
    public static void requireCompetenceLevels(Map<String, NiveauCompetence> competences, String champ) {
        if (competences == null) {
            return;
        }
        for (Map.Entry<String, NiveauCompetence> competence : competences.entrySet()) {
            if (competence.getValue() == null) {
                throw new BusinessError.Invalid("Niveau manquant pour la typologie " + competence.getKey()
                        + " : DEBUTANT, AUTONOME ou REFERENT" + (champ == null ? "" : " (" + champ + ")") + ".");
            }
        }
    }

    /** The oldest an animateur can be: a year typo that makes someone older is refused. */
    static final int MAX_AGE_YEARS = 120;

    /** The sentence every refusal of an implausible birth date starts with, the CSV import's included. */
    static final String IMPLAUSIBLE_BIRTH_DATE = "Date de naissance invraisemblable";

    /** Whether {@code birth} is neither in the future nor more than {@link #MAX_AGE_YEARS} years back. */
    static boolean isPlausibleBirthDate(LocalDate birth, LocalDate today) {
        return !birth.isAfter(today) && !birth.isBefore(today.minusYears(MAX_AGE_YEARS));
    }

    /**
     * Refuses a birth date in the future or more than {@link #MAX_AGE_YEARS}
     * years back: a year typo flips someone between minor and adult. Shared by
     * REST, MCP and the scenario file — the CSV import applies the same
     * {@link #isPlausibleBirthDate} per row. The date is never quoted back.
     *
     * @param champ the field named in a file being read, {@code null} for a fiche
     */
    public static void requirePlausibleBirthDate(LocalDate birth, String champ) {
        if (birth != null && !isPlausibleBirthDate(birth, LocalDate.now())) {
            throw new BusinessError.Invalid(IMPLAUSIBLE_BIRTH_DATE + (champ == null ? "" : " (" + champ + ")")
                    + " : elle est dans le futur ou remonte à plus de " + MAX_AGE_YEARS + " ans.");
        }
    }

    /** See {@link AnimateurRepository#resolveAnimateurToken}. */
    public TokenOwner resolveToken(String token) {
        return repository.resolveAnimateurToken(token);
    }

    /**
     * Rotates an animateur's espace access token. Not a reference-data change:
     * the token changes nothing the solver reads.
     */
    public String regenerateToken(String id) {
        String token = repository.regenerateAnimateurToken(id);
        if (token == null) {
            throw new BusinessError.NotFound("Animateur inconnu : " + id);
        }
        return token;
    }

    /** See {@link AnimateurRepository#resolveAbonnementToken}. */
    public TokenOwner resolveAbonnementToken(String token) {
        return repository.resolveAbonnementToken(token);
    }

    /** See {@link AnimateurRepository#abonnementToken}. */
    public String abonnementToken(String id) {
        return repository.abonnementToken(id);
    }

    /**
     * Rotates an animateur's ICS subscription token. Independent of
     * {@link #regenerateToken}: the two credentials open different things, and
     * revoking a leaked calendar URL must not invalidate the espace link
     * printed on a PDF.
     */
    public String regenerateAbonnementToken(String id) {
        String token = repository.regenerateAbonnementToken(id);
        if (token == null) {
            throw new BusinessError.NotFound("Animateur inconnu : " + id);
        }
        return token;
    }
}
