package dev.sylvain.planning.service.message;

import dev.sylvain.planning.config.ConfigMessageEquipe;
import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.StatutConfirmation;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.RateLimitVerdict;
import dev.sylvain.planning.service.edition.RequiresActiveEdition;
import dev.sylvain.planning.service.espace.ApplicationLinks;
import dev.sylvain.planning.service.journal.CurrentAction;
import dev.sylvain.planning.service.notification.Notification;
import dev.sylvain.planning.service.publication.ConfirmationPlanningService;
import dev.sylvain.planning.service.publication.MailService;
import dev.sylvain.planning.service.publication.PlanPublieService;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * Writing to the whole team, or a part of it, in the organisation's own words
 * (« les portes ouvrent à 8 h 30 »).
 *
 * <p><b>Who is written to</b> is a scope read on the <b>published</b> plan — what
 * people were told they hold — and the organisation's whole list for « tout le
 * monde ». The preview counts them exactly; the send recounts, and refuses
 * ({@code 409}) when the number is no longer the one the organiser confirmed,
 * which is what a republication between the two would do.</p>
 *
 * <p><b>The text is free and leaves as typed.</b> Nothing analyses it, and nothing
 * keeps it past its display: it is not written to the history, to a log, to a
 * notification or to {@code envoi_mail}; the history gets the scope and the
 * count. When the organiser gave a last day, it stays on top of the espace of
 * <b>the people the message was addressed to</b> until then — for the ones who
 * lost the mail; the others never see it.</p>
 *
 * <p>An explicit send of an organiser, so the policy is {@link MailService}'s: a
 * failure is not swallowed, and the report says who could not be reached — here
 * without ever stopping the others.</p>
 */
@ApplicationScoped
public class MessageEquipeService {

    /** What a message is addressed to. */
    public enum Scope {
        TOUS,
        JOUR,
        STAND,
        SILENCIEUX,
        CATEGORIE
    }

    /** The longest subject, and the longest text, in characters. */
    public static final int MAX_OBJET = 150;

    public static final int MAX_TEXTE = 5000;

    /** The longest value a scope narrows to: the width of the column. */
    private static final int MAX_VALEUR = 64;

    /** The furthest a word may stay on show. */
    private static final int MAX_JOURS_AFFICHAGE = 365;

    /** A person in a list: an id to act on and a name to read, the name kept off MCP. */
    public record Personne(String animateurId, String nomAffiche, boolean aEmail) {}

    /**
     * The preview of a scope.
     *
     * @param sansEmail how many of them have no address and will not be written to
     */
    public record Apercu(int nombre, int sansEmail, List<Personne> destinataires) {}

    /**
     * What the organiser confirmed.
     *
     * @param cle            drawn by the screen for this send: a second request under it is refused
     * @param nombreAttendu  the count the preview gave, which the send must still find
     * @param afficherJusquau the last day the words stay on top of the espace, {@code null} to show nothing there
     */
    @Schema(requiredProperties = {"cle", "perimetre", "objet", "texte", "nombreAttendu"})
    public record DemandeMessage(
            String cle,
            Scope perimetre,
            @Schema(nullable = true) String valeur,
            String objet,
            String texte,
            int nombreAttendu,
            @Schema(nullable = true) LocalDate afficherJusquau) {}

    /** How a send went; names for the screen, ids for whoever acts on them. */
    public record RapportMessage(
            long id, int destinataires, int envoyes, List<Personne> sansEmail, List<Personne> echecs) {}

    /** The words on top of the espace. */
    public record MotView(String objet, String texte, LocalDate jusquAu) {}

    private final ReferenceDataService referenceDataService;

    private final PlanPublieService planPublieService;

    private final ConfirmationPlanningService confirmationService;

    private final MessageEquipeRepository repository;

    private final MessageEquipeLimiter limiter;

    private final ConfigMessageEquipe config;

    private final MailService mailService;

    private final ApplicationLinks liens;

    private final dev.sylvain.planning.service.EditionContext editionContext;

    private final CurrentAction currentAction;

    private final Event<Notification> notifications;

    private final dev.sylvain.planning.service.publication.PublicationPlanifieeService instanceClock;

    @Inject
    public MessageEquipeService(
            ReferenceDataService referenceDataService,
            PlanPublieService planPublieService,
            ConfirmationPlanningService confirmationService,
            MessageEquipeRepository repository,
            MessageEquipeLimiter limiter,
            ConfigMessageEquipe config,
            MailService mailService,
            ApplicationLinks liens,
            dev.sylvain.planning.service.EditionContext editionContext,
            CurrentAction currentAction,
            Event<Notification> notifications,
            dev.sylvain.planning.service.publication.PublicationPlanifieeService instanceClock) {
        this.referenceDataService = referenceDataService;
        this.planPublieService = planPublieService;
        this.confirmationService = confirmationService;
        this.repository = repository;
        this.limiter = limiter;
        this.config = config;
        this.mailService = mailService;
        this.liens = liens;
        this.editionContext = editionContext;
        this.currentAction = currentAction;
        this.notifications = notifications;
        this.instanceClock = instanceClock;
    }

    /** Who a scope reaches, by name for the screen. Reads only. */
    public Apercu preview(Scope perimetre, String valeur) {
        List<Animateur> retenus = resolve(perimetre, valeur);
        List<Personne> personnes = retenus.stream()
                .map(animateur -> new Personne(animateur.getId(), animateur.nomAffiche(), aEmail(animateur)))
                .toList();
        return new Apercu(
                personnes.size(),
                (int) personnes.stream().filter(personne -> !personne.aEmail()).count(),
                personnes);
    }

    /**
     * Sends, once, to exactly the people the organiser confirmed.
     *
     * @throws BusinessError.Invalid when the subject or the text is empty or too long, the scope is
     *         incomplete or names nothing, nobody is concerned, or the message is bigger than the ceiling
     * @throws BusinessError.Conflict when the selection is no longer the confirmed count, when the same
     *         key was already sent, or when too many messages left in the window
     */
    @RequiresActiveEdition
    public RapportMessage send(DemandeMessage demande) {
        String objet = clean(demande.objet(), MAX_OBJET, "Le sujet");
        if (objet.contains("\n") || objet.contains("\r")) {
            throw new BusinessError.Invalid("Le sujet tient sur une seule ligne.");
        }
        String texte = clean(demande.texte(), MAX_TEXTE, "Le texte");
        if (demande.cle() == null || demande.cle().isBlank() || demande.cle().length() > 64) {
            throw new BusinessError.Invalid("La clé d'envoi est obligatoire (64 caractères au plus).");
        }
        Scope perimetre = demande.perimetre();
        if (perimetre == null) {
            throw new BusinessError.Invalid("Le périmètre est obligatoire.");
        }
        MessageEquipeRepository.Mot mot = word(demande.afficherJusquau(), objet, texte);

        List<Animateur> retenus = resolve(perimetre, demande.valeur());
        if (retenus.isEmpty()) {
            throw new BusinessError.Invalid("Personne n'est concerné par ce périmètre : rien n'est envoyé.");
        }
        if (retenus.size() != demande.nombreAttendu()) {
            throw new BusinessError.Conflict("La sélection a changé : elle compte maintenant " + retenus.size()
                    + " personne(s) au lieu de " + demande.nombreAttendu() + ". Relisez l'aperçu, puis confirmez.");
        }
        if (retenus.size() > config.maxDestinataires()) {
            throw new BusinessError.Invalid("Un message ne part pas à plus de " + config.maxDestinataires()
                    + " personnes à la fois (" + retenus.size() + " ici).");
        }
        String edition = editionContext.editionIdCourant();
        RateLimitVerdict verdict = limiter.send(edition);
        if (!verdict.autorise()) {
            throw new BusinessError.Conflict("Trop de messages sont déjà partis : réessayez dans "
                    + Math.max(1, (verdict.secondsBeforeNextTry() + 59) / 60) + " minute(s).");
        }
        Optional<Long> id = repository.claim(
                demande.cle(), perimetre.name(), scopeValue(perimetre, demande.valeur()), retenus.size(), mot);
        if (id.isPresent() && mot != null) {
            repository.recordRecipients(
                    id.get(), retenus.stream().map(Animateur::getId).toList());
        }
        if (id.isEmpty()) {
            // One token back, the one this try consumed: forgetting the key would hand the whole window back.
            limiter.giveBack(edition);
            throw new BusinessError.Conflict("Ce message est déjà parti : il n'est pas envoyé une seconde fois.");
        }
        // Scope and count only: the history never learns what was said.
        currentAction.champsModifies(List.of("perimetre=" + perimetre, "destinataires=" + retenus.size()));

        List<Personne> sansEmail = new ArrayList<>();
        List<Personne> echecs = new ArrayList<>();
        int envoyes = 0;
        for (Animateur animateur : retenus) {
            Personne personne = new Personne(animateur.getId(), animateur.nomAffiche(), aEmail(animateur));
            if (!personne.aEmail()) {
                sansEmail.add(personne);
                continue;
            }
            try {
                mailService.sendTeamMessage(
                        animateur.getId(),
                        animateur.getEmail(),
                        animateur.getPrenom(),
                        objet,
                        texte,
                        liens.espaceAnimateur(animateur.getAccessToken()).orElse(null));
                envoyes++;
            } catch (RuntimeException e) {
                // By id and without the exception's message, which can quote the address.
                Log.errorf("Failed to mail the team message to animateur %s", animateur.getId());
                echecs.add(personne);
            }
        }
        repository.finish(id.get(), envoyes, sansEmail.size(), echecs.size());
        if (!echecs.isEmpty()) {
            notifications.fire(new Notification.MailBatchFailed("message", echecs.size(), retenus.size()));
        }
        return new RapportMessage(id.get(), retenus.size(), envoyes, List.copyOf(sansEmail), List.copyOf(echecs));
    }

    /** The journal of the sends: when, to which scope, how many, how it went. */
    public List<MessageEquipeRepository.Envoi> history() {
        return repository.journal();
    }

    /** The words on top of {@code animateurId}'s espace today: the latest of a message they were a recipient of. */
    public Optional<MotView> word(String animateurId) {
        return repository.wordOn(today(), animateurId).map(mot -> new MotView(mot.objet(), mot.texte(), mot.jusquAu()));
    }

    /** Drops the words past their last day. Called by the hourly sweep, inside the edition. */
    public int purgeWords() {
        return repository.purgeWords(today());
    }

    private LocalDate today() {
        return LocalDate.now(instanceClock.zoneId());
    }

    private MessageEquipeRepository.Mot word(LocalDate jusquAu, String objet, String texte) {
        if (jusquAu == null) {
            return null;
        }
        LocalDate today = today();
        if (jusquAu.isBefore(today) || jusquAu.isAfter(today.plusDays(MAX_JOURS_AFFICHAGE))) {
            throw new BusinessError.Invalid("La date d'affichage doit tomber entre aujourd'hui et un an.");
        }
        return new MessageEquipeRepository.Mot(objet, texte, jusquAu);
    }

    private static String clean(String value, int max, String what) {
        String text = value == null ? "" : value.strip();
        if (text.isEmpty()) {
            throw new BusinessError.Invalid(what + " est obligatoire.");
        }
        if (text.length() > max) {
            throw new BusinessError.Invalid(what + " ne dépasse pas " + max + " caractères.");
        }
        return text;
    }

    private static boolean aEmail(Animateur animateur) {
        return animateur.getEmail() != null && !animateur.getEmail().isBlank();
    }

    /* ------------------------------ The scopes ----------------------------- */

    private List<Animateur> resolve(Scope perimetre, String valeur) {
        if (perimetre == null) {
            throw new BusinessError.Invalid("Le périmètre est obligatoire.");
        }
        String target = scopeValue(perimetre, valeur);
        Map<String, Animateur> fiches = new LinkedHashMap<>();
        for (Animateur animateur : referenceDataService.listAnimateurs()) {
            fiches.put(animateur.getId(), animateur);
        }
        Set<String> ids =
                switch (perimetre) {
                    case TOUS -> fiches.keySet();
                    case JOUR -> seatHolders(date(target), null);
                    case STAND -> {
                        referenceDataService
                                .findStand(target)
                                .orElseThrow(() -> new BusinessError.Invalid("Stand inconnu : " + target));
                        yield seatHolders(null, target);
                    }
                    case SILENCIEUX ->
                        confirmationService.byAnimateur().stream()
                                .filter(vue -> vue.affecte()
                                        && !StatutConfirmation.CONFIRME.name().equals(vue.statut()))
                                .map(ConfirmationPlanningService.ConfirmationView::animateurId)
                                .collect(Collectors.toSet());
                    case CATEGORIE -> {
                        String categorie = target;
                        if (referenceDataService.listTypologies().stream()
                                .noneMatch(typologie -> typologie.id().equals(categorie))) {
                            throw new BusinessError.Invalid("Catégorie de jeu inconnue : " + valeur);
                        }
                        yield fiches.values().stream()
                                .filter(animateur -> animateur.getCompetences().containsKey(categorie))
                                .map(Animateur::getId)
                                .collect(Collectors.toSet());
                    }
                };
        return ids.stream()
                .map(fiches::get)
                .filter(java.util.Objects::nonNull)
                .sorted(Comparator.comparing(Animateur::nomAffiche, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /** Who holds a seat in the published plan, on one day or on one stand. */
    private Set<String> seatHolders(LocalDate jour, String standId) {
        PlanningEvenement plan = planPublieService.planPublie();
        return plan.getPostes().stream()
                .filter(poste -> poste.getAnimateur() != null)
                .filter(poste -> jour == null
                        || (poste.getCreneau() != null
                                && jour.equals(poste.getCreneau().getDate())))
                .filter(poste -> standId == null
                        || (poste.getStand() != null
                                && standId.equals(poste.getStand().getId())))
                .map(PosteAffectation::getAnimateur)
                .map(Animateur::getId)
                .collect(Collectors.toSet());
    }

    private static String requireValue(String valeur) {
        if (valeur == null || valeur.isBlank()) {
            throw new BusinessError.Invalid("Ce périmètre demande une valeur : un jour, un stand ou une catégorie.");
        }
        return valeur.strip();
    }

    /**
     * The value a scope narrows to, cleaned once: {@code null} for a scope that takes none (what was
     * sent with it is dropped), the stripped value otherwise, and refused when absent or longer than
     * the column. Called before the quota is touched.
     */
    private static String scopeValue(Scope perimetre, String valeur) {
        if (perimetre == Scope.TOUS || perimetre == Scope.SILENCIEUX) {
            return null;
        }
        String propre = requireValue(valeur);
        if (propre.length() > MAX_VALEUR) {
            throw new BusinessError.Invalid("La valeur du périmètre ne dépasse pas " + MAX_VALEUR + " caractères.");
        }
        return propre;
    }

    private static LocalDate date(String valeur) {
        try {
            return LocalDate.parse(valeur);
        } catch (DateTimeParseException e) {
            throw new BusinessError.Invalid("Le jour doit s'écrire AAAA-MM-JJ : " + valeur);
        }
    }
}
