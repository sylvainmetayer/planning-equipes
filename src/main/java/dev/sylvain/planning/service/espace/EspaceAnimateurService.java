package dev.sylvain.planning.service.espace;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.ConsigneEdition;
import dev.sylvain.planning.domain.ContactOrganisation;
import dev.sylvain.planning.domain.ContrainteAdHoc;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.DeclarationDisponibilite;
import dev.sylvain.planning.domain.DemandeEchange;
import dev.sylvain.planning.domain.Emplacement;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.domain.StatutConfirmation;
import dev.sylvain.planning.domain.StatutDeclaration;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.RateLimitVerdict;
import dev.sylvain.planning.service.analyse.GroupedArrivalAnalyzer;
import dev.sylvain.planning.service.analyse.PauseAnalyzer;
import dev.sylvain.planning.service.consigne.ConsigneService;
import dev.sylvain.planning.service.edition.EtiquetteEdition;
import dev.sylvain.planning.service.edition.EtiquetteEditionService;
import dev.sylvain.planning.service.export.PlanningExportService;
import dev.sylvain.planning.service.message.MessageEquipeService;
import dev.sylvain.planning.service.publication.ConfirmationPlanningRepository;
import dev.sylvain.planning.service.publication.ConfirmationPlanningService;
import dev.sylvain.planning.service.publication.EnvoiPlanningRepository;
import dev.sylvain.planning.service.publication.PlanPublieService;
import dev.sylvain.planning.service.publication.PublicationPlanifieeRepository;
import dev.sylvain.planning.service.publication.PublicationPlanifieeService;
import dev.sylvain.planning.service.publication.PublicationTraceRepository;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import dev.sylvain.planning.service.referentiel.TypologieService;
import dev.sylvain.planning.service.rh.ContactsService;
import dev.sylvain.planning.service.solve.PlanSnapshotService;
import dev.sylvain.planning.service.solve.PlanningService;
import dev.sylvain.planning.service.solve.PlanningWhatIf;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * Read views of the espace animateur (issue #165): the animateur's own slice
 * of the persisted planning, the colleagues they can propose an échange to,
 * and their demandes with every label resolved — the espace speaks business
 * words (dates, stand names, colleague names), never referential ids alone.
 *
 * <p>Everything here is scoped to the edition resolved from the access token
 * by the caller (see {@code EspaceAnimateurResource}), and read-only: the
 * espace can never trigger a solve or touch the planning.</p>
 *
 * <p>Since issue #245 it reads the <b>published</b> plan, not the working one:
 * what an animateur sees is what somebody sent them. A swap validated this
 * morning, a repair applied from « Pourquoi lui ? », a fresh solve — none of
 * them move anybody's espace before the admin publishes. Before the first
 * publication the plan is empty on purpose, and {@code publieLe} being
 * {@code null} is how the interface says « votre planning n'a pas encore été
 * communiqué » instead of showing a planning nobody promised.</p>
 */
@ApplicationScoped
public class EspaceAnimateurService {

    private final ReferenceDataService referenceDataService;

    private final PlanPublieService planPublieService;

    private final ConsigneService consigneService;

    private final EtiquetteEditionService etiquetteService;

    private final DemandeEchangeService demandeEchangeService;

    private final PlanningService planningService;

    private final DeclarationDisponibiliteService declarationService;

    private final TypologieService typologieService;

    private final ConfirmationPlanningService confirmationService;

    private final PauseAnalyzer pauseAnalyzer;

    private final ColleagueLookupLimiter colleagueLookups;

    private final PublicationTraceRepository traceRepository;

    private final JourJClock clock;

    private final TeammateRequestService teammateRequestService;

    private final SignalementAbsenceService signalementService;

    private final EnvoiPlanningRepository envois;

    private final ContactsService contactsService;

    private final PublicationPlanifieeService publicationsPlanifiees;

    private final MessageEquipeService messagesEquipe;

    @Inject
    public EspaceAnimateurService(
            ReferenceDataService referenceDataService,
            PlanPublieService planPublieService,
            ConsigneService consigneService,
            EtiquetteEditionService etiquetteService,
            DemandeEchangeService demandeEchangeService,
            PlanningService planningService,
            DeclarationDisponibiliteService declarationService,
            TypologieService typologieService,
            ConfirmationPlanningService confirmationService,
            PauseAnalyzer pauseAnalyzer,
            ColleagueLookupLimiter colleagueLookups,
            PublicationTraceRepository traceRepository,
            JourJClock clock,
            TeammateRequestService teammateRequestService,
            SignalementAbsenceService signalementService,
            EnvoiPlanningRepository envois,
            ContactsService contactsService,
            PublicationPlanifieeService publicationsPlanifiees,
            MessageEquipeService messagesEquipe) {
        this.referenceDataService = referenceDataService;
        this.planPublieService = planPublieService;
        this.consigneService = consigneService;
        this.etiquetteService = etiquetteService;
        this.demandeEchangeService = demandeEchangeService;
        this.planningService = planningService;
        this.declarationService = declarationService;
        this.typologieService = typologieService;
        this.confirmationService = confirmationService;
        this.pauseAnalyzer = pauseAnalyzer;
        this.colleagueLookups = colleagueLookups;
        this.traceRepository = traceRepository;
        this.clock = clock;
        this.teammateRequestService = teammateRequestService;
        this.signalementService = signalementService;
        this.envois = envois;
        this.contactsService = contactsService;
        this.publicationsPlanifiees = publicationsPlanifiees;
        this.messagesEquipe = messagesEquipe;
    }

    /**
     * Too many distinct colleagues looked up in the window (see
     * {@link ColleagueLookupLimiter}). Not a {@link BusinessError}, like the two
     * other espace ceilings: that hierarchy maps to 400/404/409, and a caller
     * told to slow down needs a 429 and a {@code Retry-After}.
     */
    public static class TooManyColleagueLookups extends RuntimeException {

        private final long secondsBeforeNextTry;

        TooManyColleagueLookups(long secondsBeforeNextTry) {
            super("Vous avez consulté les plannings de beaucoup de collègues : la liste revient dans "
                    + Math.max(1, (secondsBeforeNextTry + 59) / 60)
                    + " minute(s). Vous pouvez envoyer la demande sans choisir son créneau.");
            this.secondsBeforeNextTry = secondsBeforeNextTry;
        }

        public long secondsBeforeNextTry() {
            return secondsBeforeNextTry;
        }
    }

    /**
     * One of the animateur's seats in the persisted planning.
     *
     * @param emplacementNom where the stand is set up, {@code null} when it is
     *                       attached to no emplacement — « Polyvalent 14h-18h »
     *                       alone leaves a volunteer asking somebody which hall
     *                       to look in, which occupies two people instead of
     *                       zero (issue #534)
     * @param emplacementLatitude  read at display time from the referential,
     *                       like the name: a map link is only offered when
     *                       <b>both</b> coordinates are set
     * @param emplacementLongitude see {@code emplacementLatitude}
     * @param typologieId    the typologie that colours this seat on screen and
     *                       on the PDF (issue #615), {@code null} when the
     *                       stand proposes none. A stand proposes a <b>set</b>
     *                       of typologies, so one has to be picked: the first
     *                       by id, which is stable across two readings of the
     *                       same plan — a set has no order of its own, and a
     *                       colour that changes between two page loads would
     *                       be worse than no colour
     * @param typologieLibelle its label, as the referential words it; the id
     *                       itself when the referential no longer knows it —
     *                       a seat losing its category silently would be worse
     *                       than a raw id
     */
    public record PosteAnimateurView(
            Long creneauId,
            @Schema(nullable = true) LocalDate date,
            @Schema(nullable = true) LocalTime heureDebut,
            @Schema(nullable = true) LocalTime heureFin,
            String standId,
            String standNom,
            List<String> coequipiers,
            @Schema(nullable = true) String emplacementNom,
            @Schema(nullable = true) Double emplacementLatitude,
            @Schema(nullable = true) Double emplacementLongitude,
            @Schema(nullable = true) String typologieId,
            @Schema(nullable = true) String typologieLibelle) {}

    /** A colleague an échange can target. First name + name: what a PDF already prints. */
    public record ColleagueView(String id, String nomComplet) {}

    /**
     * The espace's home payload: who I am, my planning, who I can swap with —
     * and whether the foire is open ({@code foireOuverte} false turns the
     * espace read-only: the closure itself is enforced server-side, this flag
     * only lets the interface say so instead of failing on submit).
     *
     * <p>One block, not four: only the <b>last</b> javadoc comment before a
     * declaration is attached to it, so the successive blocks this grew into
     * were silently dropping every {@code @param} but the newest.</p>
     *
     * @param publieLe when the plan on display was communicated, {@code null}
     *                 while nothing has ever been published on this edition —
     *                 the postes are then empty, and the espace says so
     * @param joursRepos event days the animateur holds no seat on — shown as
     *                 explicit « Repos » days rather than silently missing
     *                 cards; empty when they hold no seat at all
     * @param statutConfirmation NON_VU / CONFIRME / RELANCE (issue #293) — the
     *                 espace only ever moves it to CONFIRME, and a
     *                 republication that changes this planning sends it back
     *                 to NON_VU
     * @param confirmeLe when « j'ai lu et je serai là » was clicked,
     *                 {@code null} while it has not been
     * @param foireOuvreLe the day the foire opens, when it is shut only
     *                 because it has not started yet — {@code null} when it is
     *                 open, or shut for good. {@code foireOuverte} alone is one
     *                 boolean for two situations that say the opposite to the
     *                 person reading, and « c'est terminé » two weeks before it
     *                 starts is the version nobody comes back from
     * @param foireFermeLe the last day demandes are accepted, {@code null} when
     *                 the window has no end
     * @param abonnementToken credential of the permanent calendar feed
     *                 ({@code /api/abonnements/&lt;token&gt;/planning.ics}),
     *                 sent so the espace can build the subscription URL. It is
     *                 <b>not</b> the espace token: it opens that one document
     *                 and nothing else, and the espace rotates it on its own
     * @param pauses   the legal breaks their days owe — « 20 min at the latest
     *                 at 19:00, on stand X » — read from the same published
     *                 plan as {@code postes}, so the note never contradicts
     *                 the shifts it sits under (see {@link PauseAnalyzer})
     * @param changements what the last publication <b>that concerns this
     *                 person</b> told them about <b>their own schedule</b>, in
     *                 the order it was sent — the stored sentences of their own
     *                 mail, never re-derived (issue #532). Empty when they were
     *                 never written to, and empty on a first delivery: a
     *                 planning announced whole is not a list of corrections.
     *                 The échange sentences of the same mail are deliberately
     *                 left out: « votre demande est en attente de décision »
     *                 stops being true the moment the organisation decides, and
     *                 replayed here it would contradict the live status the
     *                 demandes tab shows one tab away
     * @param changementsLe when that publication left, {@code null} when there
     *                 is nothing to show. Not the same instant as
     *                 {@code publieLe}: the edition may have published twice
     *                 since without this person's schedule moving
     * @param editionNom name of the edition this planning belongs to (issue
     *                 #608), {@code null} when it cannot be resolved. An
     *                 animateur back from one year to the next holds two espace
     *                 links, both valid for ever and both saying « votre
     *                 planning »: nothing on either page said which year it was
     * @param editionDebut first day of that edition's event, derived from its
     *                 créneaux and not stored ({@code site/src/docs/comprendre/modele-des-donnees.md}),
     *                 {@code null} when the edition holds no créneau
     * @param editionFin last day, {@code null} under the same condition
     * @param dateDuJourFigee the date a developer froze on this server (see
     *                 {@link JourJClock}), {@code null} when the real clock is
     *                 in use — and always {@code null} where
     *                 {@code SimulatedClockPermission} is not granted. The day marker reads « today » from the
     *                 phone; without this, a frozen date moved the jour J
     *                 screen and left the espace on another day, with nothing
     *                 on screen saying so
     * @param heureDuJourFigee the time of day frozen with it, {@code null} while
     *                 the phone's own time is the one to read
     * @param contact  who to call or write to about this edition, as
     *                 Paramètres › Édition sets it; both halves {@code null}
     *                 when the organisation published none
     * @param signalements the absences I reported from here (« je ne pourrai
     *                 pas être là », issue #533), whatever their state — what I
     *                 said and where it stands, by day
     * @param collecteOuverte whether the availability collection — and the
     *                 covoiturage requests that live with it — is open today:
     *                 the espace offers those two pages only then, where they
     *                 used to be dead tabs all event long
     * @param collecteFermeLe the collection's last day, {@code null} when it
     *                 is closed or has no end
     * @param signalementsActifs whether the edition offers « Je ne pourrai
     *                 pas venir »: off, the espace hides the gesture, and
     *                 {@code signalements} is empty
     * @param dernierEnvoi the last time the organisation mailed me my
     *                 planning, and how it went — what « Planning communiqué
     *                 le … » can only claim when the mail actually left;
     *                 {@code null} when nothing was ever sent
     * @param representantLegalAttendu whether the espace asks for a legal
     *                 representative — a minor on the first day of the event,
     *                 as {@link ContactsService#representativeExpected} reads
     *                 it. A boolean and never the birth date: the form only
     *                 needs to know which fields to offer
     */
    public record EspaceAnimateurView(
            String animateurId,
            String prenom,
            String nom,
            @Schema(nullable = true) Instant publieLe,
            boolean foireOuverte,
            List<PosteAnimateurView> postes,
            List<LocalDate> joursRepos,
            List<ColleagueView> collegues,
            String statutConfirmation,
            @Schema(nullable = true) Instant confirmeLe,
            @Schema(nullable = true) LocalDate foireOuvreLe,
            @Schema(nullable = true) LocalDate foireFermeLe,
            String abonnementToken,
            List<PauseAnalyzer.PauseAnimateurView> pauses,
            List<String> changements,
            @Schema(nullable = true) Instant changementsLe,
            @Schema(nullable = true) LocalDate dateDuJourFigee,
            @Schema(nullable = true) LocalTime heureDuJourFigee,
            List<ConsigneEspaceView> consignes,
            List<StandClosureEspaceView> closures,
            @Schema(nullable = true) String editionNom,
            @Schema(nullable = true) LocalDate editionDebut,
            @Schema(nullable = true) LocalDate editionFin,
            List<CarpoolDayView> covoiturage,
            ContactOrganisation contact,
            List<SignalementAbsenceService.SignalementView> signalements,
            boolean signalementsActifs,
            boolean collecteOuverte,
            @Schema(nullable = true) LocalDate collecteFermeLe,
            @Schema(nullable = true) EnvoiEspaceView dernierEnvoi,
            boolean representantLegalAttendu,
            @Schema(nullable = true) MailAnnonceView mailAnnonce,
            @Schema(nullable = true) MessageEquipeService.MotView motOrganisation) {}

    /**
     * The mail that follows a plan already published, when the organisation chose
     * the hour it leaves at: the espace says the plan has changed and when the
     * message detailing it arrives. The hour is an instant, read in {@code fuseau}.
     */
    public record MailAnnonceView(Instant le, String fuseau) {}

    /**
     * The last delivery of my planning, as the Diffuser screen records it:
     * {@code ENVOYE}, {@code ECHEC}, {@code SANS_EMAIL} or {@code EXCLU} — never
     * the cause of a failure, which names the mail server's answer and is the
     * organisation's to read.
     */
    public record EnvoiEspaceView(String statut, Instant le) {}

    /**
     * One day of my grouped arrival, as the espace says it: whether the car
     * holds that day — « même horaire que votre covoiturage » or « horaires
     * différents ce jour » — and nothing of the others' seats.
     */
    public record CarpoolDayView(LocalDate date, boolean aligned) {}

    /**
     * A day of the person's planning a consigne governs (issue #4): the espace
     * says why the hours of that day are not the usual ones, in the
     * organiser's own words.
     */
    public record ConsigneEspaceView(
            LocalDate date,
            LocalTime fermetureDebut,
            @Schema(nullable = true) LocalTime fermetureFin,
            String motif) {}

    /**
     * A stand of the person's planning closed for the rest of a day from the Aujourd'hui screen: the
     * espace says since when, and why, where it says the same of a consigne.
     */
    public record StandClosureEspaceView(
            LocalDate date,
            String standId,
            String standName,
            LocalTime since,
            @Schema(nullable = true) String reason) {}

    /**
     * One demande with every label resolved, shared by the espace and the
     * admin screen.
     *
     * @param communiqueeLe when the publication that announced the decision
     *                      left, {@code null} while the decision has been taken
     *                      but not yet communicated. Decided and not
     *                      communicated is a state both screens have to be able
     *                      to name: an acceptation moves the working plan, and
     *                      the espace goes on showing the published one until
     *                      the next publication — « Acceptée » next to an
     *                      unchanged planning reads as a bug, or sends somebody
     *                      to the wrong stand
     */
    public record DemandeEchangeView(
            String id,
            Long creneauId,
            @Schema(nullable = true) LocalDate date,
            @Schema(nullable = true) LocalTime heureDebut,
            @Schema(nullable = true) LocalTime heureFin,
            String standId,
            String standNom,
            String demandeurId,
            String demandeurNom,
            String cibleId,
            String cibleNom,
            // Directed exchange only — the colleague's seat wanted in return; null otherwise.
            @Schema(nullable = true) Long creneauCibleId,
            @Schema(nullable = true) LocalDate dateCible,
            @Schema(nullable = true) LocalTime heureDebutCible,
            @Schema(nullable = true) LocalTime heureFinCible,
            @Schema(nullable = true) String standCibleId,
            @Schema(nullable = true) String standCibleNom,
            @Schema(nullable = true) String motif,
            String statut,
            @Schema(nullable = true) Boolean prevalidationOk,
            List<String> contraintesViolees,
            @Schema(nullable = true) String commentaireAdmin,
            Instant creeLe,
            @Schema(nullable = true) Instant cibleDecideLe,
            @Schema(nullable = true) Instant decideLe,
            @Schema(nullable = true) Instant communiqueeLe) {}

    /**
     * The days of my grouped arrivals on the plan I am shown, one line per day
     * <b>I</b> work: aligned or not, read by the same
     * {@link GroupedArrivalAnalyzer} as the admin screens. A day only a mate
     * works is left out — saying the car does not hold that day would tell me
     * where somebody else works. When I belong to two groups, a day holds only
     * when both do.
     */
    private List<CarpoolDayView> carpoolDaysOf(PlanningEvenement planning, String animateurId) {
        if (planning == null || planning.getPostes() == null) {
            return List.of();
        }
        return carpoolDays(
                referenceDataService.listContraintesAdHoc(),
                planning.getPostes(),
                animateurId,
                referenceDataService.getParametresQualite().toleranceArriveeGroupeeMinutes());
    }

    /** {@link #carpoolDaysOf} without the database: the groups and the seats given. */
    static List<CarpoolDayView> carpoolDays(
            List<ContrainteAdHoc> contraintes, List<PosteAffectation> postes, String animateurId, int tolerance) {
        Map<LocalDate, Boolean> parJour = new java.util.TreeMap<>();
        for (ContrainteAdHoc contrainte : GroupedArrivalAnalyzer.groups(contraintes)) {
            if (!GroupedArrivalAnalyzer.memberIds(contrainte).contains(animateurId)) {
                continue;
            }
            for (GroupedArrivalAnalyzer.GroupDayView jour :
                    GroupedArrivalAnalyzer.read(contrainte, postes, tolerance).days()) {
                if (jour.working().contains(animateurId)) {
                    parJour.merge(jour.date(), jour.aligned(), Boolean::logicalAnd);
                }
            }
        }
        return parJour.entrySet().stream()
                .map(entree -> new CarpoolDayView(entree.getKey(), entree.getValue()))
                .toList();
    }

    public EspaceAnimateurView buildView(String animateurId) {
        List<Animateur> animateurs = referenceDataService.listAnimateurs();
        Animateur animateur = animateurs.stream()
                .filter(candidat -> candidat.getId().equals(animateurId))
                .findFirst()
                .orElseThrow(() -> new BusinessError.Invalid("Animateur inconnu : " + animateurId));

        PlanningEvenement planning = planPublieService.planPublie();
        Map<String, List<String>> coequipiers = PlanningExportService.teammatesByPoste(planning, animateurId);
        List<PosteAnimateurView> postes = postesOf(planning, animateurId, coequipiers, typologieService.labelsById());

        List<ColleagueView> collegues = animateurs.stream()
                .filter(candidat -> !candidat.getId().equals(animateurId))
                .map(candidat -> new ColleagueView(candidat.getId(), candidat.nomAffiche()))
                .sorted(Comparator.comparing(ColleagueView::nomComplet, String.CASE_INSENSITIVE_ORDER))
                .toList();

        List<LocalDate> joursRepos = PlanningExportService.daysOff(planning, animateurId).stream()
                .map(PlanningExportService.JourRepos::date)
                .toList();

        PlanSnapshotService.SnapshotMeta publication = planPublieService.lastPublication();
        ConfirmationPlanningRepository.Confirmation confirmation =
                confirmationService.stored(animateurId).orElse(null);
        DemandeEchangeService.FenetreFoire foire = demandeEchangeService.fenetre();
        PublicationTraceRepository.Destinataire lastTrace = traceRepository.lastScheduleSentTo(animateurId);
        JourJClock.Horloge horloge = clock.mocked();
        EtiquetteEdition edition = etiquetteService.courante();
        DeclarationDisponibiliteRepository.FenetreCollecte collecte = declarationService.fenetre();
        boolean collecteOuverte = collecte.openOn(LocalDate.now(ZoneId.systemDefault()));
        boolean diffToShow = lastTrace != null
                && !lastTrace.premiereDiffusion()
                && !lastTrace.changements().isEmpty();
        return new EspaceAnimateurView(
                animateur.getId(),
                animateur.getPrenom(),
                animateur.getNom(),
                publication == null ? null : publication.publieLe(),
                foire.openOn(LocalDate.now(ZoneId.systemDefault())),
                postes,
                joursRepos,
                collegues,
                (confirmation == null ? StatutConfirmation.NON_VU : confirmation.statut()).name(),
                confirmation == null ? null : confirmation.confirmeLe(),
                foire.ouvertureAVenir(LocalDate.now(ZoneId.systemDefault())),
                foire.fin(),
                referenceDataService.abonnementToken(animateurId),
                pauseAnalyzer.pausesAnimateur(planning, animateurId),
                diffToShow ? lastTrace.changements() : List.of(),
                diffToShow ? lastTrace.envoyeLe() : null,
                horloge.date(),
                horloge.heure(),
                consignesOf(postes, joursRepos, consigneService.byDate()),
                closuresOf(postes, referenceDataService.listStands()),
                edition.nom(),
                edition.debut(),
                edition.fin(),
                carpoolDaysOf(planning, animateurId),
                referenceDataService.getContactOrganisation(),
                signalementService.ofAnimateur(animateurId),
                signalementService.enabled(),
                collecteOuverte,
                collecteOuverte ? collecte.fin() : null,
                lastDelivery(animateurId),
                contactsService.representativeExpected(animateur),
                mailAnnonce(animateurId),
                messagesEquipe.word(animateurId).orElse(null));
    }

    /** The hour the message of the plan leaves at for this person, {@code null} when none is pending for them. */
    private MailAnnonceView mailAnnonce(String animateurId) {
        PublicationPlanifieeService.EtatPlanifie etat = publicationsPlanifiees.etat();
        PublicationPlanifieeRepository.Planifiee planifiee = etat.planifiee();
        if (planifiee == null || !publicationsPlanifiees.concerns(planifiee, animateurId)) {
            return null;
        }
        return new MailAnnonceView(planifiee.envoyerLe(), etat.fuseau());
    }

    /** My latest delivery, {@code null} when the organisation never mailed me my planning. */
    private EnvoiEspaceView lastDelivery(String animateurId) {
        EnvoiPlanningRepository.Envoi envoi = envois.latestOf(animateurId);
        return envoi == null ? null : new EnvoiEspaceView(envoi.statut().name(), envoi.envoyeLe());
    }

    /**
     * The consignes on the dates of the person's planning, by date: the days
     * they hold a seat, and their rest days — a day the band emptied for them
     * is a rest day on screen, and the motif is what says it was decided.
     */
    static List<ConsigneEspaceView> consignesOf(
            List<PosteAnimateurView> postes,
            List<LocalDate> joursRepos,
            Map<LocalDate, ConsigneEdition> consignesByDate) {
        if (consignesByDate.isEmpty()) {
            return List.of();
        }
        return Stream.concat(postes.stream().map(PosteAnimateurView::date), joursRepos.stream())
                .filter(Objects::nonNull)
                .distinct()
                .sorted()
                .map(consignesByDate::get)
                .filter(Objects::nonNull)
                .map(consigne -> new ConsigneEspaceView(
                        consigne.date(), consigne.fermetureDebut(), consigne.fermetureFin(), consigne.motif()))
                .toList();
    }

    /** The closures of the stands this person holds a seat on, on the day they hold it. */
    static List<StandClosureEspaceView> closuresOf(List<PosteAnimateurView> postes, List<Stand> stands) {
        Map<String, Stand> byId =
                stands.stream().collect(Collectors.toMap(Stand::getId, stand -> stand, (premier, second) -> premier));
        return postes.stream()
                .filter(poste -> poste.date() != null && byId.containsKey(poste.standId()))
                .map(poste -> StandClosureService.closureOf(byId.get(poste.standId()), poste.date())
                        .map(closure -> new StandClosureEspaceView(
                                poste.date(),
                                closure.standId(),
                                closure.standName(),
                                closure.since(),
                                closure.reason())))
                .flatMap(java.util.Optional::stream)
                .distinct()
                .sorted(Comparator.comparing(StandClosureEspaceView::date)
                        .thenComparing(StandClosureEspaceView::standName))
                .toList();
    }

    private static List<PosteAnimateurView> postesOf(
            PlanningEvenement planning,
            String animateurId,
            Map<String, List<String>> coequipiers,
            Map<String, String> libellesTypologies) {
        return planning.getPostes().stream()
                .filter(poste -> poste.getAnimateur() != null
                        && animateurId.equals(poste.getAnimateur().getId())
                        && poste.getCreneau() != null
                        && poste.getStand() != null)
                .sorted(Comparator.comparing(
                                (PosteAffectation poste) -> poste.getCreneau().getDate(),
                                Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(
                                poste -> poste.heureDebutEffectif(), Comparator.nullsLast(Comparator.naturalOrder())))
                .map(poste -> {
                    Emplacement emplacement = poste.getStand().getEmplacement();
                    return new PosteAnimateurView(
                            poste.getCreneau().getId(),
                            poste.getCreneau().getDate(),
                            poste.heureDebutEffectif(),
                            poste.heureFinEffectif(),
                            poste.getStand().getId(),
                            poste.getStand().getNom(),
                            coequipiers.getOrDefault(poste.getId(), List.of()),
                            emplacement == null ? null : emplacement.getNom(),
                            // Both coordinates or neither: a lone latitude is
                            // not a position, and the espace would have to
                            // guess what to do with it.
                            emplacement == null || !emplacement.isGeocoded() ? null : emplacement.getLatitude(),
                            emplacement == null || !emplacement.isGeocoded() ? null : emplacement.getLongitude(),
                            typologiePrincipale(poste.getStand()),
                            libelleTypologie(poste.getStand(), libellesTypologies));
                })
                .toList();
    }

    /**
     * The typologie a stand is coloured by: the first of its set, by id.
     *
     * <p>A stand proposes several — « Loup-Garou » may be a game of ambiance
     * and a game of strategy — and one colour cannot say two things. The id
     * order is arbitrary but <b>stable</b>, which is the property that matters:
     * the same plan read twice, on screen and on the PDF, colours the same seat
     * the same way. The label travels next to the colour everywhere it is used,
     * so nothing is ever said by the colour alone.</p>
     */
    private static String typologiePrincipale(Stand stand) {
        return stand.getTypologiesProposees().stream().sorted().findFirst().orElse(null);
    }

    private static String libelleTypologie(Stand stand, Map<String, String> libelles) {
        String id = typologiePrincipale(stand);
        return id == null ? null : libelles.getOrDefault(id, id);
    }

    /**
     * A colleague's seats, for the « créneau souhaité en échange » picker of a
     * directed exchange: nothing but slots and stands — the same information
     * the printed global planning already shows — without teammates.
     *
     * <p>Two guards narrow an access that is broad <b>by design</b>: the roster
     * is already handed out in full by {@link #buildView}, and a colleague's
     * slots and stands are what the printed global planning circulates anyway.
     * What they take away is the ability to harvest the lot — one session would
     * otherwise reconstruct the whole event's nominative planning, minors
     * included, in as many requests as there are animateurs.</p>
     *
     * <p>An id nobody bears answers 404 — like every other unknown entity of
     * this codebase, and like an unknown token. It used to answer {@code 200 []},
     * which let anyone probe which ids exist.</p>
     *
     * <p>The other half of the narrowing — the foire must be open — is declared
     * on the route itself, {@code @FoireOpenRequired}.</p>
     *
     * <p>And the pace: past {@code planning.espace.collegues.max-collegues}
     * distinct colleagues in the window, {@link TooManyColleagueLookups}. Counted
     * before the id is even checked, so probing ids that nobody bears costs the
     * same as reading real ones.</p>
     *
     * @param animateurId who is looking, whose count it is
     */
    public List<PosteAnimateurView> colleaguePostes(String animateurId, String collegueId) {
        RateLimitVerdict verdict = colleagueLookups.lookUp(animateurId, collegueId);
        if (!verdict.autorise()) {
            throw new TooManyColleagueLookups(verdict.secondsBeforeNextTry());
        }
        boolean connu = referenceDataService.findAnimateur(collegueId).isPresent();
        if (!connu) {
            throw new BusinessError.NotFound("Animateur inconnu : " + collegueId);
        }
        return postesOf(planPublieService.planPublie(), collegueId, Map.of(), typologieService.labelsById());
    }

    /**
     * One viable way out of a créneau, in the espace's words: who takes it,
     * what it does for the demandeur, and — when a seat comes back — which one.
     *
     * <p>Carries <b>no score</b> on purpose, where the admin's repair
     * suggestions do: a {@code HardMediumSoftScore} means nothing to an
     * animateur, and publishing the plan's global health in the espace tells
     * every holder of a token how healthy (or not) the whole event's planning
     * is. What they need is the facts below.</p>
     *
     * @param nature LIBERE / CROISE / DIRIGE — see {@link PlanningWhatIf.NatureEchange}
     */
    public record SuggestionEchangeView(
            String animateurId,
            String nomComplet,
            String nature,
            @Schema(nullable = true) Long creneauCibleId,
            @Schema(nullable = true) LocalDate dateCible,
            @Schema(nullable = true) LocalTime heureDebutCible,
            @Schema(nullable = true) LocalTime heureFinCible,
            @Schema(nullable = true) String standCibleId,
            @Schema(nullable = true) String standCibleNom) {}

    /**
     * Answer of « qui peut me remplacer ? ».
     *
     * @param listeTronquee the search stopped at its plafond: the list is the
     *                      best of what was tried, and the interface must say so
     *                      rather than let « personne d'autre » be read into it
     */
    public record SuggestionsEchangeView(
            Long creneauId,
            String standId,
            int optionsEligibles,
            int optionsEvaluees,
            boolean listeTronquee,
            List<SuggestionEchangeView> suggestions) {}

    /**
     * Every viable way this animateur could get rid of one of their créneaux:
     * the search behind the espace's « qui peut me remplacer ? » button, for
     * the animateur who does not want that créneau and has nobody in mind.
     *
     * <p>Three families, deliberately — being freed, trading on the same
     * créneau, or trading against a colleague's seat on another day (see
     * {@link PlanningWhatIf.NatureEchange}). An échange is not only « someone
     * takes my place », and an assistant that only proposed that would hide
     * half of what the foire allows.</p>
     *
     * <p>Only the demandeur's own seats are searchable — the créneau/stand pair
     * must be one of theirs, which {@link PlanningService#suggererEchanges}
     * enforces by looking the seat up under their id. Nothing is created here:
     * the animateur still picks one, submits a demande, and the colleague still
     * has to agree.</p>
     */
    public SuggestionsEchangeView suggestionsEchange(
            String animateurId, Long creneauId, String standId, Integer plafond) {
        if (creneauId == null || standId == null || standId.isBlank()) {
            throw new BusinessError.Invalid("Créneau ou stand manquant");
        }
        // On the published plan, like the rest of the espace: you only trade
        // what you were told about. Applying an accepted échange, on the other
        // hand, happens against the working plan — the admin arbitrates between
        // the two at validation time.
        PlanningWhatIf.SuggestionsEchange suggestions = planningService.suggererEchanges(
                planPublieService.planPublie(), animateurId, creneauId, standId, plafond);
        Map<String, Animateur> animateurs = referenceDataService.listAnimateurs().stream()
                .collect(Collectors.toMap(Animateur::getId, Function.identity()));
        Map<String, Stand> stands =
                referenceDataService.listStands().stream().collect(Collectors.toMap(Stand::getId, Function.identity()));
        Map<Long, Creneau> creneaux = referenceDataService.listCreneaux().stream()
                .filter(creneau -> creneau.getId() != null)
                .collect(Collectors.toMap(Creneau::getId, Function.identity()));
        List<SuggestionEchangeView> vues = suggestions.suggestions().stream()
                .map(suggestion -> toView(suggestion, animateurs, stands, creneaux))
                .toList();
        return new SuggestionsEchangeView(
                creneauId,
                standId,
                suggestions.optionsEligibles(),
                suggestions.optionsEvaluees(),
                suggestions.optionsEvaluees() < suggestions.optionsEligibles(),
                vues);
    }

    private static SuggestionEchangeView toView(
            PlanningWhatIf.SuggestionEchange suggestion,
            Map<String, Animateur> animateurs,
            Map<String, Stand> stands,
            Map<Long, Creneau> creneaux) {
        Stand standCible = suggestion.standCibleId() == null ? null : stands.get(suggestion.standCibleId());
        Creneau creneauCible = suggestion.creneauCibleId() == null ? null : creneaux.get(suggestion.creneauCibleId());
        return new SuggestionEchangeView(
                suggestion.animateurId(),
                nomComplet(animateurs.get(suggestion.animateurId()), suggestion.animateurId()),
                suggestion.nature().name(),
                suggestion.creneauCibleId(),
                creneauCible == null ? null : creneauCible.getDate(),
                creneauCible == null ? null : creneauCible.getHeureDebut(),
                creneauCible == null ? null : creneauCible.getHeureFin(),
                suggestion.standCibleId(),
                suggestion.standCibleId() == null ? null : nomStand(standCible, suggestion.standCibleId()));
    }

    private static String nomStand(Stand stand, String fallbackId) {
        return stand == null ? fallbackId : stand.getNom();
    }

    /** Resolves labels for a batch of demandes, in their given order. */
    public List<DemandeEchangeView> toViews(List<DemandeEchange> demandes) {
        Map<String, Animateur> animateurs = referenceDataService.listAnimateurs().stream()
                .collect(Collectors.toMap(Animateur::getId, Function.identity()));
        Map<Long, Creneau> creneaux = referenceDataService.listCreneaux().stream()
                .filter(creneau -> creneau.getId() != null)
                .collect(Collectors.toMap(Creneau::getId, Function.identity()));
        Map<String, Stand> stands =
                referenceDataService.listStands().stream().collect(Collectors.toMap(Stand::getId, Function.identity()));
        return demandes.stream()
                .map(demande -> toView(demande, animateurs, creneaux, stands))
                .toList();
    }

    private static DemandeEchangeView toView(
            DemandeEchange demande,
            Map<String, Animateur> animateurs,
            Map<Long, Creneau> creneaux,
            Map<String, Stand> stands) {
        Creneau creneau = creneaux.get(demande.getCreneauId());
        Stand stand = stands.get(demande.getStandId());
        Creneau creneauCible = demande.getCreneauCibleId() == null ? null : creneaux.get(demande.getCreneauCibleId());
        Stand standCible = demande.getStandCibleId() == null ? null : stands.get(demande.getStandCibleId());
        return new DemandeEchangeView(
                demande.getId(),
                demande.getCreneauId(),
                creneau == null ? null : creneau.getDate(),
                creneau == null ? null : creneau.getHeureDebut(),
                creneau == null ? null : creneau.getHeureFin(),
                demande.getStandId(),
                stand == null ? demande.getStandId() : stand.getNom(),
                demande.getDemandeurId(),
                nomComplet(animateurs.get(demande.getDemandeurId()), demande.getDemandeurId()),
                demande.getCibleId(),
                nomComplet(animateurs.get(demande.getCibleId()), demande.getCibleId()),
                demande.getCreneauCibleId(),
                creneauCible == null ? null : creneauCible.getDate(),
                creneauCible == null ? null : creneauCible.getHeureDebut(),
                creneauCible == null ? null : creneauCible.getHeureFin(),
                demande.getStandCibleId(),
                standCible == null ? demande.getStandCibleId() : standCible.getNom(),
                demande.getMotif(),
                demande.getStatut().name(),
                demande.getPrevalidationOk(),
                demande.getContraintesViolees(),
                demande.getCommentaireAdmin(),
                demande.getCreeLe(),
                demande.getCibleDecideLe(),
                demande.getDecideLe(),
                demande.getCommuniqueeLe());
    }

    /** {@code null} happens: an échange can name an animateur the referential no longer holds. */
    private static String nomComplet(Animateur animateur, String fallbackId) {
        return animateur == null ? fallbackId : animateur.nomAffiche();
    }

    /* ---------------- Declaration of availability (issue #291) ---------------- */

    /** One game category, as the espace offers it: an id and the word for it. */
    public record TypologieChoixView(String id, String label) {}

    /** One of my declarations, with the game categories named rather than referenced. */
    public record DeclarationView(
            String id,
            String statut,
            List<LocalDate> joursIndisponibles,
            List<String> souhaits,
            List<String> souhaitsLabels,
            @Schema(nullable = true) String commentaire,
            @Schema(nullable = true) String commentaireAdmin,
            Instant creeLe,
            @Schema(nullable = true) Instant decideLe) {}

    /**
     * Everything the declaration tab needs in one read: whether the window is
     * open, which days the event covers, what game categories exist, what the
     * organisation currently holds for me, and where my own declarations stand.
     *
     * @param collecteOuverte the closure is enforced server-side on submit;
     *                        this flag only lets the interface say so instead
     *                        of failing on the button
     * @param joursActuels    what the referential says today — the form opens
     *                        on it, so a declaration corrects rather than
     *                        starts from a blank page
     * @param enAttente       my single pending proposal, {@code null} when I
     *                        have none: submitting again replaces it
     */
    public record DeclarationEspaceView(
            boolean collecteOuverte,
            @Schema(nullable = true) LocalDate collecteDebut,
            @Schema(nullable = true) LocalDate collecteFin,
            List<LocalDate> joursEvenement,
            List<TypologieChoixView> typologies,
            List<LocalDate> joursActuels,
            List<String> souhaitsActuels,
            @Schema(nullable = true) DeclarationView enAttente,
            List<DeclarationView> historique) {}

    public DeclarationEspaceView buildDeclarationView(String animateurId) {
        Animateur animateur = referenceDataService
                .findAnimateur(animateurId)
                .orElseThrow(() -> new BusinessError.Invalid("Animateur inconnu : " + animateurId));
        Map<String, String> labels = typologieService.labelsById();
        List<TypologieChoixView> typologies = labels.entrySet().stream()
                .map(entree -> new TypologieChoixView(entree.getKey(), entree.getValue()))
                .sorted(Comparator.comparing(TypologieChoixView::label, String.CASE_INSENSITIVE_ORDER))
                .toList();
        List<DeclarationView> mesDeclarations = declarationService.listForAnimateur(animateurId).stream()
                .map(declaration -> toView(declaration, labels))
                .toList();
        DeclarationDisponibiliteRepository.FenetreCollecte fenetre = declarationService.fenetre();
        return new DeclarationEspaceView(
                declarationService.isCollecteOuverte(),
                fenetre.debut(),
                fenetre.fin(),
                declarationService.joursEvenement(),
                typologies,
                animateur.getJoursIndisponibles().stream().sorted().toList(),
                animateur.getSouhaits().stream()
                        .sorted(String.CASE_INSENSITIVE_ORDER)
                        .toList(),
                mesDeclarations.stream()
                        .filter(vue -> StatutDeclaration.EN_ATTENTE.name().equals(vue.statut()))
                        .findFirst()
                        .orElse(null),
                mesDeclarations.stream()
                        .filter(vue -> !StatutDeclaration.EN_ATTENTE.name().equals(vue.statut()))
                        .toList());
    }

    /**
     * Everything the Covoiturage tab needs in one read — « Je viens avec… »,
     * asked for apart from the declaration of availability, on the same
     * collection window.
     *
     * @param collectionOpen whether a request can be sent now — the window of
     *                       the declarations; the closure is enforced on
     *                       submit, this flag only lets the tab say so
     * @param collectionStart first day of the window, so a window not open
     *                       yet reads « revenez à partir du… » rather than
     *                       « fermée »
     * @param colleagues     who can be named — the list the foire already
     *                       shows, never myself
     * @param teammateIds    the others in my car: the validated grouped
     *                       arrival holding me, else my pending request;
     *                       empty when none
     * @param status         {@code VALIDEE} — the organisation's to change, a
     *                       request is then refused — or {@code EN_ATTENTE};
     *                       {@code null} when there is no car
     */
    public record CarpoolEspaceView(
            boolean collectionOpen,
            @Schema(nullable = true) LocalDate collectionStart,
            @Schema(nullable = true) LocalDate collectionEnd,
            List<ColleagueView> colleagues,
            List<String> teammateIds,
            @Schema(nullable = true) String status,
            @Schema(nullable = true) Instant decidedAt) {}

    public CarpoolEspaceView buildCarpoolView(String animateurId) {
        List<ColleagueView> colleagues = referenceDataService.listAnimateurs().stream()
                .filter(candidat -> !candidat.getId().equals(animateurId))
                .map(candidat -> new ColleagueView(candidat.getId(), candidat.nomAffiche()))
                .sorted(Comparator.comparing(ColleagueView::nomComplet, String.CASE_INSENSITIVE_ORDER))
                .toList();
        DeclarationDisponibiliteRepository.FenetreCollecte fenetre = declarationService.fenetre();
        TeammateRequestService.CarpoolState state = teammateRequestService.stateOf(animateurId);
        return new CarpoolEspaceView(
                declarationService.isCollecteOuverte(),
                fenetre.debut(),
                fenetre.fin(),
                colleagues,
                state == null ? List.of() : state.teammateIds(),
                state == null ? null : state.status().name(),
                state == null ? null : state.decidedAt());
    }

    /**
     * One declaration for the admin screen: the animateur named, and the game
     * categories spelled out — the admin decides on words, not on ids.
     *
     * @param joursActuels what the fiche says today, so the screen can show
     *                     what applying would change rather than only what was
     *                     asked for
     */
    public record DeclarationAdminView(
            String id,
            String animateurId,
            String animateurNom,
            String statut,
            List<LocalDate> joursIndisponibles,
            List<String> souhaits,
            List<String> souhaitsLabels,
            @Schema(nullable = true) String commentaire,
            @Schema(nullable = true) String commentaireAdmin,
            Instant creeLe,
            @Schema(nullable = true) Instant decideLe,
            List<LocalDate> joursActuels,
            List<String> souhaitsActuelsLabels) {}

    /** Resolves labels for a batch of declarations, in their given order. */
    public List<DeclarationAdminView> toDeclarationViews(List<DeclarationDisponibilite> declarations) {
        Map<String, String> labels = typologieService.labelsById();
        Map<String, Animateur> animateurs = referenceDataService.listAnimateurs().stream()
                .collect(Collectors.toMap(Animateur::getId, Function.identity()));
        return declarations.stream()
                .map(declaration -> {
                    Animateur animateur = animateurs.get(declaration.getAnimateurId());
                    return new DeclarationAdminView(
                            declaration.getId(),
                            declaration.getAnimateurId(),
                            nomComplet(animateur, declaration.getAnimateurId()),
                            declaration.getStatut().name(),
                            declaration.getJoursIndisponibles(),
                            declaration.getSouhaits(),
                            labelsOf(declaration.getSouhaits(), labels),
                            declaration.getCommentaire(),
                            declaration.getCommentaireAdmin(),
                            declaration.getCreeLe(),
                            declaration.getDecideLe(),
                            animateur == null
                                    ? List.of()
                                    : animateur.getJoursIndisponibles().stream()
                                            .sorted()
                                            .toList(),
                            animateur == null
                                    ? List.of()
                                    : labelsOf(
                                            animateur.getSouhaits().stream()
                                                    .sorted()
                                                    .toList(),
                                            labels));
                })
                .toList();
    }

    private static DeclarationView toView(DeclarationDisponibilite declaration, Map<String, String> labels) {
        return new DeclarationView(
                declaration.getId(),
                declaration.getStatut().name(),
                declaration.getJoursIndisponibles(),
                declaration.getSouhaits(),
                labelsOf(declaration.getSouhaits(), labels),
                declaration.getCommentaire(),
                declaration.getCommentaireAdmin(),
                declaration.getCreeLe(),
                declaration.getDecideLe());
    }

    /** A category dropped since the declaration was written falls back to its id. */
    private static List<String> labelsOf(List<String> ids, Map<String, String> labels) {
        return ids.stream().map(id -> labels.getOrDefault(id, id)).toList();
    }
}
