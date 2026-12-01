package dev.sylvain.planning.service.publication;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.DemandeEchange;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.domain.StatutDemandeEchange;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.EditionContext;
import dev.sylvain.planning.service.analyse.PlanningDiagnosticService;
import dev.sylvain.planning.service.edition.EditionPhaseService;
import dev.sylvain.planning.service.edition.RequiresActiveEdition;
import dev.sylvain.planning.service.espace.DemandeEchangeService;
import dev.sylvain.planning.service.espace.StandClosureService;
import dev.sylvain.planning.service.export.PlanningExportService;
import dev.sylvain.planning.service.mail.MailFailureCategory;
import dev.sylvain.planning.service.notification.JournalNotificationsRepository;
import dev.sylvain.planning.service.publication.PublicationDiffService.ChangementAnimateur;
import dev.sylvain.planning.service.publication.PublicationDiffService.ChangementVacation;
import dev.sylvain.planning.service.publication.PublicationDiffService.Identite;
import dev.sylvain.planning.service.publication.PublicationDiffService.Vacation;
import dev.sylvain.planning.service.publication.PublicationPlanifieeRepository.Etat;
import dev.sylvain.planning.service.publication.PublicationPlanifieeRepository.Planifiee;
import dev.sylvain.planning.service.publication.PublicationTraceRepository.Destinataire;
import dev.sylvain.planning.service.publication.PublicationTraceRepository.StatutEnvoi;
import dev.sylvain.planning.service.referentiel.CsvFormulaGuard;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import dev.sylvain.planning.service.solve.PlanSnapshotService;
import dev.sylvain.planning.service.solve.PlanningPersistenceService;
import dev.sylvain.planning.service.solve.PlanningService;
import dev.sylvain.planning.service.solve.SolverJobService;
import dev.sylvain.planning.service.validation.ValidationPrerequisService;
import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * Publishing (issue #245): making the working plan the plan people have been
 * told about, and writing only to the people that concerns.
 *
 * <p>This replaces « envoyer à tous », which relivered 150 identical PDFs
 * whatever had moved. The action is not a warning to dismiss but a piece of
 * pending work with a count on it: « Publier — 3 personnes concernées ». The
 * count goes to zero and stays there, so there is nothing to learn to
 * ignore.</p>
 *
 * <p>Nothing here is scheduled or watched: the count is computed when someone
 * asks for it, and publishing is always a click. The guard that matters is not
 * a delay but a concurrency one — publishing while a solve runs would freeze a
 * plan about to be overwritten, so it is refused.</p>
 *
 * <p>Failures are reported, not retried and not re-queued: an animateur whose
 * mail bounced does not come back in the next count — the count measures what
 * changed, not what was delivered. The report names them, and the individual
 * resend of the Diffuser screen is the way back. What reached whom is no
 * longer only a log line: every outcome is written to the delivery ledger
 * ({@link EnvoiPlanningRepository}), which the Diffuser table and the home
 * screen read.</p>
 */
@ApplicationScoped
public class PlanPublicationService {

    /** Label of the snapshot a publication leaves behind, in the server's zone. */
    private static final DateTimeFormatter LIBELLE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final PlanningPersistenceService persistenceService;

    private final PlanningService planningService;

    private final PlanPublieService planPublieService;

    private final PlanSnapshotService snapshotService;

    private final PublicationDiffService diffService;

    private final PublicationTraceRepository traceRepository;

    private final DemandeEchangeService demandeEchangeService;

    private final dev.sylvain.planning.service.consigne.ConsigneService consigneService;

    private final ReferenceDataService referenceDataService;

    private final PlanningExportService planningExportService;

    private final MailService mailService;

    private final SolverJobService solverJobService;

    private final ValidationPrerequisService prerequisService;

    private final EditionContext editionContext;

    private final ConfirmationPlanningService confirmationService;

    private final NotifiedPlanRepository notifiedPlans;

    private final dev.sylvain.planning.service.journal.JournalActionService journal;

    private final EnvoiPlanningRepository envois;

    private final JournalNotificationsRepository alertes;

    /** What a publication tells the outside world: counts, through the webhooks. */
    private final Event<PlanningPublished> published;

    private final Event<dev.sylvain.planning.service.notification.Notification> notifications;

    /** A publication moves the edition to its published phase (ADR 0115). */
    private final EditionPhaseService phaseService;

    /** One publication at a time per edition, and how far it got. */
    private final OngoingPublication enCours;

    /** The same fact on the phones that asked for it (experimental), told apart from the mail. */
    private final dev.sylvain.planning.service.push.PushChannel push;

    /** The instance's mail cadence; with a limit, a publication sends in the background. */
    private final MailPacer pacer;

    private final PublicationPlanifieeRepository planifiees;

    /** One thread: a background send per edition at most, and only the active edition sends. */
    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "publication-sender");
        thread.setDaemon(true);
        return thread;
    });

    /** The days a consigne or a closure changed, as the mail words them. */
    private List<String> changedDayLines(java.util.Collection<LocalDate> dates) {
        List<String> lines = new ArrayList<>(consigneService.lignesJourneesModifiees(dates));
        lines.addAll(StandClosureService.closureLines(referenceDataService.listStands(), dates));
        return lines;
    }

    @Inject
    public PlanPublicationService(
            PlanningPersistenceService persistenceService,
            PlanPublieService planPublieService,
            PlanSnapshotService snapshotService,
            PublicationDiffService diffService,
            PublicationTraceRepository traceRepository,
            DemandeEchangeService demandeEchangeService,
            dev.sylvain.planning.service.consigne.ConsigneService consigneService,
            ReferenceDataService referenceDataService,
            PlanningExportService planningExportService,
            MailService mailService,
            SolverJobService solverJobService,
            ValidationPrerequisService prerequisService,
            EditionContext editionContext,
            ConfirmationPlanningService confirmationService,
            NotifiedPlanRepository notifiedPlans,
            dev.sylvain.planning.service.journal.JournalActionService journal,
            EnvoiPlanningRepository envois,
            JournalNotificationsRepository alertes,
            Event<PlanningPublished> published,
            Event<dev.sylvain.planning.service.notification.Notification> notifications,
            EditionPhaseService phaseService,
            OngoingPublication enCours,
            dev.sylvain.planning.service.push.PushChannel push,
            PlanningService planningService,
            MailPacer pacer,
            PublicationPlanifieeRepository planifiees) {
        this.pacer = pacer;
        this.planifiees = planifiees;
        this.push = push;
        this.planningService = planningService;
        this.persistenceService = persistenceService;
        this.planPublieService = planPublieService;
        this.snapshotService = snapshotService;
        this.diffService = diffService;
        this.traceRepository = traceRepository;
        this.demandeEchangeService = demandeEchangeService;
        this.consigneService = consigneService;
        this.referenceDataService = referenceDataService;
        this.planningExportService = planningExportService;
        this.mailService = mailService;
        this.solverJobService = solverJobService;
        this.prerequisService = prerequisService;
        this.editionContext = editionContext;
        this.confirmationService = confirmationService;
        this.notifiedPlans = notifiedPlans;
        this.journal = journal;
        this.envois = envois;
        this.alertes = alertes;
        this.published = published;
        this.notifications = notifications;
        this.phaseService = phaseService;
        this.enCours = enCours;
    }

    /**
     * One person the next publication would write to, with the exact sentences
     * they would read.
     *
     * @param changements what moved in their own schedule, already worded
     * @param demandes    where their échange requests stand — decisions taken
     *                    since the last publication, and requests still
     *                    pending. Never enough on their own to make somebody a
     *                    recipient unless a decision was taken: nothing decided
     *                    means nothing to announce.
     * @param ajouts      how many seats are new to them, of the sentences
     *                    above — counted here rather than parsed from the
     *                    wording, so the screen can sort on the size of a
     *                    change without reading French (issue #503)
     * @param retraits    how many they no longer hold
     * @param deplacements how many moved stand or hours
     * @param mineur      every one of their changes is the same vacation
     *                    sliding on the same stand by at most
     *                    {@link PublicationDiffService#DECALAGE_MINEUR}, and
     *                    no échange decision is waiting to be announced:
     *                    « ces trois-là ne bougent que de dix minutes »
     * @param reporte     they were deferred by a previous publication and are
     *                    still owed a message — the écart below is counted
     *                    from what they really received, not from the last
     *                    plan published
     * @param confirmation where their « j'ai lu » stands on the plan they were
     *                    last sent, {@code null} when they never answered
     * @param confirmeLe  when they answered it
     * @param jours       the days their changes belong to — what the Diffuser
     *                    screen's day filter reads, on the very rule the
     *                    Journée's « Changements » applies
     */
    public record DestinatairePublication(
            String animateurId,
            String nomAffiche,
            @Schema(nullable = true) String email,
            boolean premiereDiffusion,
            List<String> changements,
            List<String> demandes,
            int ajouts,
            int retraits,
            int deplacements,
            boolean mineur,
            boolean reporte,
            @Schema(nullable = true) String confirmation,
            @Schema(nullable = true) Instant confirmeLe,
            List<java.time.LocalDate> jours) {}

    /**
     * What the screen shows before anything is sent.
     *
     * @param jamaisPublie      no plan was ever published on this edition; the
     *                          first publication then concerns everybody
     * @param planVide          nothing is persisted to publish at all
     * @param solveEnCours      a solve is running: publishing would freeze a
     *                          plan about to be overwritten, so it is refused
     * @param dernierePublicationLe when the last publication left, {@code null}
     *                          if there has never been one
     * @param journeesNonValidees days of the edition nobody has marked « relu et
     *                          accepté ». Said, never enforced: publishing an
     *                          unreviewed day is an ordinary thing to do — what
     *                          is not ordinary is doing it without knowing
     * @param envoisEnEchec     people whose latest planning mail failed — a
     *                          publication or a resend. Not counted in
     *                          {@code nombreConcernes}: nothing changed for
     *                          them, they simply never received it, and the
     *                          way back is the resend of the Diffuser table
     * @param siegesVides       seats of the persisted plan nobody holds. A count
     *                          only, said and never enforced, like the three
     *                          that follow
     * @param ecartsObligatoires breaches of the mandatory rules in the persisted
     *                          plan, scored again when the preview is asked
     *                          (not read from the last solve's analysis, which
     *                          a referential edit since may have outdated);
     *                          0 while a solve runs or when nothing is
     *                          persisted
     * @param contactAbsent     the edition has no phone number for the animateurs
     *                          to call: the published planning would carry none
     */
    public record ApercuPublication(
            boolean jamaisPublie,
            boolean planVide,
            boolean solveEnCours,
            @Schema(nullable = true) Instant dernierePublicationLe,
            int nombreConcernes,
            int journeesNonValidees,
            List<DestinatairePublication> destinataires,
            int envoisEnEchec,
            int siegesVides,
            int ecartsObligatoires,
            boolean contactAbsent) {}

    /**
     * What the screen shows once the mails have left.
     *
     * @param sansEmail names of concerned people with no address on their fiche
     * @param echecs    names of concerned people whose mail did not leave
     * @param differes  names of the people the admin took out of this send.
     *                  They keep the reference they really received, so they
     *                  come back in the next count with the écart accumulated
     *                  since — nothing is lost by deferring somebody
     */
    public record RapportPublication(
            long snapshotId,
            Instant publieLe,
            int envoyes,
            List<String> sansEmail,
            List<String> echecs,
            List<String> differes,

            @Schema(
                    description = "The instance limits the mail cadence: the plan is published, the mails leave"
                            + " in the background and the counters above are still zero; progress is read apart.")
            boolean envoiLance) {}

    /* ------------------------------- Preview ------------------------------- */

    /** Who would be written to, and what they would read. Reads only; sends nothing. */
    public ApercuPublication apercu() {
        return apercu(true);
    }

    /**
     * The preview without the last look: {@code ecartsObligatoires} stays 0,
     * so the readers that only need who is concerned (home, CSV, archive,
     * the mails' table, the MCP tool) do not score the plan again.
     */
    public ApercuPublication lightPreview() {
        return apercu(false);
    }

    /**
     * @param lastLook whether to score the persisted plan again for the count of
     *                 mandatory breaches — the screen's preview does, the checks
     *                 {@link #publish} runs over the same preview do not pay it
     */
    private ApercuPublication apercu(boolean lastLook) {
        PlanningEvenement courant = persistenceService.loadPersistedPlanning();
        boolean jamaisPublie = planPublieService.jamaisPublie();
        PlanSnapshotService.SnapshotMeta derniere = planPublieService.lastPublication();

        Map<String, Identite> identites = identites();
        List<DestinatairePublication> destinataires = recipients(courant, identites, jamaisPublie);
        ValidationPrerequisService.ProgressionValidations relecture = prerequisService.progression();
        boolean solveEnCours = solveRunning();
        boolean planVide = courant.getPostes().stream().noneMatch(poste -> poste.getAnimateur() != null);
        return new ApercuPublication(
                jamaisPublie,
                planVide,
                solveEnCours,
                derniere == null ? null : derniere.publieLe(),
                destinataires.size(),
                relecture.journees() - relecture.journeesValidees(),
                destinataires,
                (int) envois.latestByAnimateur().values().stream()
                        .filter(envoi -> envoi.statut() == StatutEnvoi.ECHEC)
                        .filter(envoi -> identites.containsKey(envoi.animateurId()))
                        .count(),
                (int) courant.getPostes().stream()
                        .filter(poste -> poste.getAnimateur() == null)
                        .count(),
                lastLook && !solveEnCours && !courant.getPostes().isEmpty() ? mandatoryBreaches() : 0,
                noPhone(referenceDataService.getContactOrganisation().telephone()));
    }

    private static boolean noPhone(String telephone) {
        return telephone == null || telephone.isBlank();
    }

    /** Breaches of the mandatory rules in the persisted plan, scored now. Counts only. */
    private int mandatoryBreaches() {
        return mandatoryBreaches(planningService.diagnosePersistedPlan());
    }

    static int mandatoryBreaches(PlanningDiagnosticService.PlanningDiagnostic diagnostic) {
        if (diagnostic == null || diagnostic.contraintes() == null) {
            return 0;
        }
        return diagnostic.contraintes().stream()
                .filter(PlanningDiagnosticService.ConstraintDiagnostic::hard)
                .mapToInt(PlanningDiagnosticService.ConstraintDiagnostic::matchCount)
                .sum();
    }

    /**
     * Who the next publication would write to, over a working plan the caller
     * already read: the recipients of {@link #apercu()}, deferred people
     * included, and nothing else of it — what « Prévenir les N personnes »
     * of Aujourd'hui counts and targets, so the screen and Diffuser cannot
     * count two different sets of people.
     */
    public List<DestinatairePublication> recipients(PlanningEvenement courant) {
        return recipients(courant, identites(), planPublieService.jamaisPublie());
    }

    private List<DestinatairePublication> recipients(
            PlanningEvenement courant, Map<String, Identite> identites, boolean jamaisPublie) {
        Map<String, Long> marqueurs = notifiedPlans.byAnimateur();
        List<ChangementAnimateur> changements = diffService.comparer(
                vacationsNotifiees(marqueurs, identites.keySet()),
                PublicationDiffService.vacationsByAnimateur(courant),
                identites,
                jamaisPublie);
        return assembler(changements, identites, traceRepository.deferred(), confirmationService.storedByAnimateur());
    }

    /**
     * What each person was really told, seat by seat: their own schedule in
     * the snapshot their marker names, and nothing for somebody who has never
     * been told anything (issue #503).
     *
     * <p>One reference per person rather than one for everybody, because
     * somebody can be deferred — and comparing a deferred person to a plan
     * they never received is exactly how their écart disappeared without a
     * word. Each distinct snapshot is loaded once: an ordinary publication
     * leaves everybody on the same marker, so this is one read, and it grows
     * only by the number of people actually carried over.</p>
     *
     * <p>An animateur whose fiche is gone is left out, as everywhere else in
     * this service: there is nobody left to write to.</p>
     */
    private Map<String, List<Vacation>> vacationsNotifiees(Map<String, Long> marqueurs, Set<String> connus) {
        List<Long> references = marqueurs.entrySet().stream()
                .filter(marqueur -> connus.contains(marqueur.getKey()))
                .map(Map.Entry::getValue)
                .distinct()
                .toList();
        // Read in one go: each reference used to assemble a whole plan of its
        // own, re-reading the animateurs, the créneaux, the stands and every
        // horaire — once per distinct marker.
        Map<Long, Optional<Map<String, List<Vacation>>>> parSnapshot =
                planPublieService.vacationsBySnapshot(references);
        Map<String, List<Vacation>> notifiees = new LinkedHashMap<>();
        for (Map.Entry<String, Long> marqueur : marqueurs.entrySet()) {
            if (!connus.contains(marqueur.getKey())) {
                continue;
            }
            // A marker naming a snapshot that is gone leaves no entry at all:
            // an empty list would claim this person was told they had nothing,
            // where the truth is that nothing is left to compare against.
            parSnapshot
                    .getOrDefault(marqueur.getValue(), Optional.empty())
                    .ifPresent(vacations ->
                            notifiees.put(marqueur.getKey(), vacations.getOrDefault(marqueur.getKey(), List.of())));
        }
        return notifiees;
    }

    /**
     * Joins the schedule changes with the échange decisions still to announce.
     * A decision makes somebody a recipient on its own — a refusal changes
     * nothing in the plan, and staying silent about it would leave them
     * waiting for an answer that already exists.
     */
    private List<DestinatairePublication> assembler(
            List<ChangementAnimateur> changements,
            Map<String, Identite> identites,
            Set<String> differes,
            Map<String, ConfirmationPlanningRepository.Confirmation> confirmations) {
        Map<String, List<String>> decisions = decisionsByAnimateur();
        Map<String, List<String>> enCours = pendingByAnimateur();

        Map<String, DestinatairePublication> byAnimateur = new LinkedHashMap<>();
        for (ChangementAnimateur changement : changements) {
            List<String> lignesDemandes = new ArrayList<>(decisions.getOrDefault(changement.animateurId(), List.of()));
            lignesDemandes.addAll(enCours.getOrDefault(changement.animateurId(), List.of()));
            byAnimateur.put(
                    changement.animateurId(),
                    destinataire(
                            changement.animateurId(),
                            new Identite(changement.nomAffiche(), changement.email()),
                            changement.premiereDiffusion(),
                            changement.changements(),
                            lignesDemandes,
                            differes,
                            confirmations));
        }
        for (Map.Entry<String, List<String>> entree : decisions.entrySet()) {
            Identite identite = identites.get(entree.getKey());
            if (byAnimateur.containsKey(entree.getKey()) || identite == null) {
                continue;
            }
            List<String> lignesDemandes = new ArrayList<>(entree.getValue());
            lignesDemandes.addAll(enCours.getOrDefault(entree.getKey(), List.of()));
            byAnimateur.put(
                    entree.getKey(),
                    destinataire(entree.getKey(), identite, false, List.of(), lignesDemandes, differes, confirmations));
        }
        List<DestinatairePublication> destinataires = new ArrayList<>(byAnimateur.values());
        destinataires.sort(
                (gauche, droite) -> String.CASE_INSENSITIVE_ORDER.compare(gauche.nomAffiche(), droite.nomAffiche()));
        return List.copyOf(destinataires);
    }

    /**
     * One row of the review table: the sentences, plus everything the screen
     * needs to sort and filter them without reading French (issue #503).
     *
     * <p>A recipient is « mineur » only when <b>every</b> one of their changes
     * is one — one added seat among three slides is still a seat they do not
     * know they hold — and only when nothing else is waiting to be announced:
     * an échange decision is an answer somebody is waiting for, whatever moved
     * in the plan.</p>
     */
    private DestinatairePublication destinataire(
            String animateurId,
            Identite identite,
            boolean premiereDiffusion,
            List<ChangementVacation> changements,
            List<String> demandes,
            Set<String> differes,
            Map<String, ConfirmationPlanningRepository.Confirmation> confirmations) {
        int ajouts = countOf(changements, PublicationDiffService.TypeChangement.AJOUT);
        int retraits = countOf(changements, PublicationDiffService.TypeChangement.RETRAIT);
        int deplacements = countOf(changements, PublicationDiffService.TypeChangement.DEPLACEMENT);
        boolean mineur = !changements.isEmpty()
                && demandes.isEmpty()
                && !premiereDiffusion
                && changements.stream().allMatch(PublicationDiffService::isMinor);
        ConfirmationPlanningRepository.Confirmation confirmation = confirmations.get(animateurId);
        return new DestinatairePublication(
                animateurId,
                identite.nomAffiche(),
                identite.email(),
                premiereDiffusion,
                changements.stream().map(ChangementVacation::libelle).toList(),
                demandes,
                ajouts,
                retraits,
                deplacements,
                mineur,
                differes.contains(animateurId),
                confirmation == null ? null : confirmation.statut().name(),
                confirmation == null ? null : confirmation.confirmeLe(),
                PublicationDiffService.joursTouches(changements));
    }

    private static int countOf(List<ChangementVacation> changements, PublicationDiffService.TypeChangement type) {
        return (int) changements.stream()
                .filter(changement -> changement.type() == type)
                .count();
    }

    /* ------------------------------ Publication ---------------------------- */

    /**
     * Publishes: snapshots the working plan as the published one, then writes
     * to the people it concerns and to nobody else.
     *
     * <p>The snapshot is taken <b>before</b> the mails leave, so what was
     * announced and what is stored as published cannot diverge: a send that
     * fails mid-way leaves a coherent published plan and a trace naming who was
     * missed.</p>
     *
     * <p><b>Aiming at a few people defers the others, it does not drop them</b>
     * (issue #503). The capture still happens for everybody — the espace
     * follows the published plan, and leaving one person's espace behind would
     * need a second published plan, which is exactly the thing ADR 0011
     * removed. What stays behind is their <b>marker</b>: the plan they were
     * told about does not move, so the next publication compares their
     * schedule to what they really received and they come back in the count,
     * with the écart accumulated since.</p>
     *
     * @throws BusinessError.Conflict while a solve is running, when there is
     *         nothing persisted to publish, or when nobody is concerned — that
     *         last one being the point of the feature, not an error to work
     *         around
     */
    @RequiresActiveEdition
    public RapportPublication publier() {
        return publier((List<String>) null);
    }

    /**
     * A publication aimed at a few people: « Prévenir les 2 personnes » after
     * an échange accepted, or after a replacement on the day. Everybody else
     * concerned is deferred (ADR 0047): the capture is still global — the
     * espace follows the published plan — and their marker stays where it was,
     * so they come back in the next count.
     *
     * @param cibles the only recipients to write to; {@code null} or empty
     *               means everybody concerned. Ids
     *               that are not recipients are ignored, and a publication
     *               left with nobody to write to is refused like any other
     */
    @RequiresActiveEdition
    public RapportPublication publier(List<String> cibles) {
        String edition = editionContext.editionIdCourant();
        // Claimed before anything is read or sent: a second click, from another
        // tab or another account, is refused here instead of mailing everybody twice.
        OngoingPublication.Claim claim = enCours.begin(edition);
        boolean handedOver = false;
        try {
            if (pacer.enabled()) {
                RapportPublication launched = publishInBackground(cibles, edition, claim);
                handedOver = true;
                return launched;
            }
            return publier(cibles, claim);
        } finally {
            if (!handedOver) {
                enCours.end(edition, claim);
            }
        }
    }

    /**
     * With a cadence limit: the capture happens now, the mails leave on a
     * background thread, at the pace the limit allows. The send is a row of
     * {@code publication_planifiee} of its own, born under way — a send planned
     * for later is left as it is — so that what a restart resumes is the row and
     * the ledger that already exist; the claim in memory is handed to that thread
     * and ends with it.
     */
    private RapportPublication publishInBackground(
            List<String> cibles, String edition, OngoingPublication.Claim claim) {
        PlanSnapshotService.SnapshotMeta meta = captureChecked(cibles);
        Instant now = Instant.now();
        Planifiee due = planifiees.startBackground(meta.id(), now, cibles);
        spawn(edition, due, claim);
        return new RapportPublication(meta.id(), meta.publieLe(), 0, List.of(), List.of(), List.of(), true);
    }

    /** A shutdown interrupts the paced send, which gives its row back: the next boot resumes it. */
    @PreDestroy
    void stopWorker() {
        worker.shutdownNow();
    }

    /** Whether a publication leaves in the background, because the instance has a cadence limit. */
    public boolean paced() {
        return pacer.enabled();
    }

    /**
     * Carries a claimed planned send out on the background thread — « Envoyer maintenant », the sweep and
     * the resume after a restart, when the instance has a limit.
     *
     * @throws BusinessError.Conflict when a publication is under way; the send is then given back
     */
    public void carryOutInBackground(Planifiee due) {
        String edition = editionContext.editionIdCourant();
        OngoingPublication.Claim claim;
        try {
            claim = enCours.begin(edition);
        } catch (BusinessError.Conflict busy) {
            planifiees.reopen(due.id());
            throw busy;
        }
        spawn(edition, due, claim);
    }

    private void spawn(String edition, Planifiee due, OngoingPublication.Claim claim) {
        worker.execute(() -> {
            try {
                editionContext.executeIn(edition, () -> carryOut(due, claim));
            } catch (EditionDeactivated _) {
                // Nobody is written to for an edition that is not the active one: the sweep closes it alike.
                editionContext.executeIn(edition, () -> planifiees.finish(due.id(), Etat.EDITION_INACTIVE, null, null));
            } catch (RuntimeException e) {
                // Category only, never an address; the send is given back and says so on the screen.
                MailFailureCategory.logFailure(e, "The background publication of edition %s stopped", edition);
                // A shutdown interrupted the wait: the flag would fail the very write that gives the send back.
                Thread.interrupted();
                try {
                    editionContext.executeIn(edition, () -> planifiees.reopen(due.id()));
                } catch (RuntimeException again) {
                    MailFailureCategory.logFailure(again, "The background publication of edition %s was lost", edition);
                }
            } finally {
                enCours.end(edition, claim);
            }
        });
    }

    /** The edition stopped being the active one under a paced send: the send ends there. */
    private static final class EditionDeactivated extends RuntimeException {
        EditionDeactivated() {
            super("The edition is no longer the active one", null, false, false);
        }
    }

    /** Carries a claimed planned send out, here and now, and closes its row. @return how many people were written to */
    public int carryOut(Planifiee due) {
        String edition = editionContext.editionIdCourant();
        OngoingPublication.Claim claim = enCours.begin(edition);
        try {
            return carryOut(due, claim);
        } finally {
            enCours.end(edition, claim);
        }
    }

    private int carryOut(Planifiee due, OngoingPublication.Claim claim) {
        if (pacer.enabled()) {
            claim.onAdvance(() -> planifiees.touch(due.id()));
        }
        RapportPublication rapport = sendPublished(due.cibles(), claim);
        if (rapport == null) {
            planifiees.finish(due.id(), Etat.SANS_OBJET, 0, 0);
            return 0;
        }
        planifiees.finish(
                due.id(),
                Etat.ENVOYEE,
                rapport.envoyes()
                        + rapport.sansEmail().size()
                        + rapport.echecs().size(),
                rapport.echecs().size());
        return rapport.envoyes();
    }

    /** How far the publication of the current edition got, for the screen to read while it sends. */
    public OngoingPublication.ProgressionPublication progression() {
        return enCours.of(editionContext.editionIdCourant());
    }

    private RapportPublication publier(List<String> cibles, OngoingPublication.Claim claim) {
        ApercuPublication apercu = apercu(false);
        if (apercu.solveEnCours()) {
            throw new BusinessError.Conflict(
                    "Un solve est en cours : publier maintenant figerait un plan sur le point d'être réécrit.");
        }
        if (apercu.planVide()) {
            throw new BusinessError.Conflict("Aucun planning calculé à publier.");
        }
        if (apercu.destinataires().isEmpty()) {
            throw new BusinessError.Conflict("Personne n'est concerné : le planning publié est déjà à jour.");
        }
        Split parts = split(apercu.destinataires(), cibles);

        // The plan each person's diff was read against, kept before the
        // capture makes the working plan the published one: somebody the band
        // emptied on a date holds a seat there only in their reference, and
        // still has to read why. Per person, not global (issue #503): a
        // deferred recipient is compared to the snapshot they really received,
        // and reading the global one here would drop the consigne sentence on
        // exactly the dates only their own reference knows about.
        Map<String, List<Vacation>> referencesParAnimateur = vacationsNotifiees(
                notifiedPlans.byAnimateur(),
                apercu.destinataires().stream()
                        .map(DestinatairePublication::animateurId)
                        .collect(Collectors.toSet()));
        PlanningEvenement reference = planPublieService.planPublie();
        PlanSnapshotService.SnapshotMeta meta = capture();

        PlanningEvenement planning = persistenceService.loadPersistedPlanning();
        return deliver(parts, planning, reference, referencesParAnimateur, meta, claim);
    }

    /** Who a publication writes to and who it leaves for the next one. */
    private record Split(List<DestinatairePublication> retenus, List<DestinatairePublication> differes) {}

    private static Split split(List<DestinatairePublication> destinataires, List<String> cibles) {
        Set<String> visees = cibles == null || cibles.isEmpty() ? null : new LinkedHashSet<>(cibles);
        java.util.function.Predicate<DestinatairePublication> retenu =
                destinataire -> visees == null || visees.contains(destinataire.animateurId());
        List<DestinatairePublication> retenus =
                destinataires.stream().filter(retenu).toList();
        if (retenus.isEmpty()) {
            throw new BusinessError.Conflict(
                    "Aucune des personnes visées n'est concernée : cette publication ne préviendrait personne.");
        }
        return new Split(retenus, destinataires.stream().filter(retenu.negate()).toList());
    }

    /** Captures the working plan as the published one and moves the edition to its published phase. */
    private PlanSnapshotService.SnapshotMeta capture() {
        PlanSnapshotService.SnapshotMeta meta = snapshotService.capturePubliee(
                "Publication du " + LIBELLE_FORMAT.format(ZonedDateTime.now(planningExportService.zone())));
        if (meta == null) {
            throw new BusinessError.Conflict("Aucun planning calculé à publier.");
        }
        // The first publication moves the edition to PUBLIEE and freezes its
        // structure; a later one keeps it there and refreezes a structure
        // unblocked for a last-minute change (ADR 0115).
        phaseService.markPublished();
        return meta;
    }

    /**
     * Publishes now and tells later: the same checks and the same capture as
     * {@link #publier(List)} — the espace follows the plan at once — and
     * nothing is written to anybody. The mails are sent by
     * {@link #sendPublished(List, OngoingPublication.Claim)}, which reads the plan in force at that
     * time, so a republication in between is the one that is announced.
     *
     * @return the version the capture left
     */
    @RequiresActiveEdition
    public PlanSnapshotService.SnapshotMeta publishWithoutSending(List<String> cibles) {
        String edition = editionContext.editionIdCourant();
        OngoingPublication.Claim claim = enCours.begin(edition);
        try {
            return captureChecked(cibles);
        } finally {
            enCours.end(edition, claim);
        }
    }

    /** The refusals of a publication, then its capture; the claim is the caller's. */
    private PlanSnapshotService.SnapshotMeta captureChecked(List<String> cibles) {
        ApercuPublication apercu = apercu();
        if (apercu.solveEnCours()) {
            throw new BusinessError.Conflict(
                    "Un solve est en cours : publier maintenant figerait un plan sur le point d'être réécrit.");
        }
        if (apercu.planVide()) {
            throw new BusinessError.Conflict("Aucun planning calculé à publier.");
        }
        if (apercu.destinataires().isEmpty()) {
            throw new BusinessError.Conflict("Personne n'est concerné : le planning publié est déjà à jour.");
        }
        split(apercu.destinataires(), cibles);
        return capture();
    }

    private RapportPublication sendPublished(List<String> cibles, OngoingPublication.Claim claim) {
        PlanSnapshotService.SnapshotMeta meta = planPublieService.lastPublication();
        if (meta == null) {
            return null;
        }
        PlanningEvenement planning = planPublieService.planPublie();
        Map<String, Identite> identites = identites();
        List<DestinatairePublication> destinataires = recipients(planning, identites, false);
        Split parts;
        try {
            parts = split(destinataires, cibles);
        } catch (BusinessError.Conflict nobody) {
            return null;
        }
        Map<String, List<Vacation>> references = vacationsNotifiees(
                notifiedPlans.byAnimateur(),
                destinataires.stream().map(DestinatairePublication::animateurId).collect(Collectors.toSet()));
        return deliver(parts, planning, planning, references, meta, claim);
    }

    /**
     * Who {@link #sendPublished(List, OngoingPublication.Claim)} would write to if it left now, by id: the same recipients, read
     * the same way, narrowed to {@code cibles} ({@code null} for everybody). Reads only.
     */
    public Set<String> pendingRecipients(List<String> cibles) {
        Set<String> visees = cibles == null || cibles.isEmpty() ? null : new LinkedHashSet<>(cibles);
        return recipients(planPublieService.planPublie(), identites(), false).stream()
                .map(DestinatairePublication::animateurId)
                .filter(id -> visees == null || visees.contains(id))
                .collect(Collectors.toSet());
    }

    private RapportPublication deliver(
            Split parts,
            PlanningEvenement planning,
            PlanningEvenement reference,
            Map<String, List<Vacation>> referencesParAnimateur,
            PlanSnapshotService.SnapshotMeta meta,
            OngoingPublication.Claim claim) {
        List<DestinatairePublication> retenus = parts.retenus();
        List<DestinatairePublication> differes = parts.differes();
        Instant envoyeLe = Instant.now();
        claim.total(retenus.size());
        // Decisions to announce, read once: each person's is then marked as soon as
        // they are written to, so an interrupted publication leaves no decision
        // announced twice.
        List<DemandeEchange> decisions = decisionsAnnoncees(
                retenus.stream().map(DestinatairePublication::animateurId).collect(Collectors.toSet()));
        List<String> sansEmail = new ArrayList<>();
        List<String> echecs = new ArrayList<>();
        int envoyes = 0;
        for (DestinatairePublication destinataire : retenus) {
            if (destinataire.email() != null && !destinataire.email().isBlank()) {
                if (pacer.enabled() && !editionContext.isActive(editionContext.editionIdCourant())) {
                    throw new EditionDeactivated();
                }
                pacer.await();
            }
            Issue issue = send(planning, reference, referencesParAnimateur, destinataire);
            StatutEnvoi statut = issue.statut();
            // A person with no address or a failed mail still has a phone: the push is its own channel.
            push.notify(destinataire.animateurId(), dev.sylvain.planning.service.push.PushKind.PUBLICATION);
            // Written person by person: a publication cut short leaves a ledger
            // that is exact, and the next one writes to the others only.
            envois.recordAll(List.of(new EnvoiPlanningRepository.Envoi(
                    destinataire.animateurId(),
                    meta.id(),
                    EnvoiPlanningRepository.NatureEnvoi.PUBLICATION,
                    statut,
                    issue.cause(),
                    envoyeLe)));
            switch (statut) {
                case ENVOYE -> {
                    envoyes++;
                    // V160's alert says who the next publication will write to: it
                    // closes for the people this one really told, and for them only.
                    alertes.release(
                            JournalNotificationsRepository.Type.EXCLUSION_PUBLICATION_RETIREE,
                            destinataire.animateurId());
                }
                case SANS_EMAIL -> sansEmail.add(destinataire.nomAffiche());
                case ECHEC -> {
                    echecs.add(destinataire.nomAffiche());
                    // One line per person, by id: the history says who was
                    // never told, the report on screen is gone once closed.
                    journal.recordAdminFailure("PUBLICATION_ECHEC", destinataire.animateurId());
                }
                case EXCLU -> {
                    // Never an outcome of a send: deferred recipients are traced apart, unsent.
                }
            }
            traceRepository.recordRecipients(
                    meta.id(),
                    List.of(new Destinataire(
                            meta.id(),
                            destinataire.animateurId(),
                            destinataire.nomAffiche(),
                            destinataire.email(),
                            statut,
                            envoyeLe,
                            destinataire.changements(),
                            destinataire.demandes(),
                            destinataire.premiereDiffusion())));
            // The marker moves for the people this publication addressed, and for
            // them only. Somebody it had nothing to say to was told nothing, so
            // claiming they know this plan would turn their next message from
            // « voici votre planning » into « votre planning a changé » — and
            // somebody deferred keeps theirs, which is what brings them back in
            // the next count with their own écart rather than with nothing.
            notifiedPlans.mark(List.of(destinataire.animateurId()), meta.id());
            demandeEchangeService.markAsCommunicated(
                    decisions.stream()
                            .filter(demande -> destinataire.animateurId().equals(demande.getDemandeurId()))
                            .map(DemandeEchange::getId)
                            .toList(),
                    envoyeLe);
            // Back to NON_VU for the people whose own schedule moved, and for
            // nobody else (issue #293): a recipient who is only being told that an
            // échange was decided reads the same days as before, and asking them to
            // re-confirm an unchanged planning is how a confirmation button becomes
            // a reflex instead of an answer.
            if (!destinataire.changements().isEmpty()) {
                confirmationService.reset(List.of(destinataire.animateurId()));
            }
            claim.advance();
        }
        List<Destinataire> trace = new ArrayList<>();
        List<EnvoiPlanningRepository.Envoi> livraisons = new ArrayList<>();
        for (DestinatairePublication differe : differes) {
            trace.add(new Destinataire(
                    meta.id(),
                    differe.animateurId(),
                    differe.nomAffiche(),
                    differe.email(),
                    StatutEnvoi.EXCLU,
                    envoyeLe,
                    differe.changements(),
                    differe.demandes(),
                    differe.premiereDiffusion()));
            livraisons.add(new EnvoiPlanningRepository.Envoi(
                    differe.animateurId(),
                    meta.id(),
                    EnvoiPlanningRepository.NatureEnvoi.PUBLICATION,
                    StatutEnvoi.EXCLU,
                    null,
                    envoyeLe));
            journal.recordAdminAction("PUBLICATION_DIFFEREE", differe.animateurId());
        }
        traceRepository.recordRecipients(meta.id(), trace);
        envois.recordAll(livraisons);
        // Told to whoever observes it — the webhooks — once everything above is
        // written. Counts only: the observer's policy is not to fail us.
        published.fire(new PlanningPublished(
                meta.id(), retenus.size(), envoyes, sansEmail.size(), echecs.size(), differes.size(), (int)
                        retenus.stream()
                                .filter(destinataire ->
                                        !destinataire.changements().isEmpty())
                                .count()));
        if (!echecs.isEmpty()) {
            notifications.fire(new dev.sylvain.planning.service.notification.Notification.MailBatchFailed(
                    "publication", echecs.size(), retenus.size()));
        }

        return new RapportPublication(
                meta.id(),
                meta.publieLe(),
                envoyes,
                List.copyOf(sansEmail),
                List.copyOf(echecs),
                differes.stream().map(DestinatairePublication::nomAffiche).toList(),
                false);
    }

    /** The outcome of one send, and why it failed when it did. */
    private record Issue(StatutEnvoi statut, EnvoiPlanningRepository.CauseEchec cause) {}

    private Issue send(
            PlanningEvenement planning,
            PlanningEvenement reference,
            Map<String, List<Vacation>> referencesParAnimateur,
            DestinatairePublication destinataire) {
        if (destinataire.email() == null || destinataire.email().isBlank()) {
            return new Issue(StatutEnvoi.SANS_EMAIL, null);
        }
        try {
            byte[] pdf = planningExportService.exportAnimateurPdfPublie(planning, destinataire.animateurId());
            Animateur animateur = animateur(destinataire.animateurId());
            mailService.sendPlanningPublie(
                    destinataire.animateurId(),
                    destinataire.email(),
                    pdf,
                    MailService.planningAttachmentName(planningExportService.today()),
                    new MailService.PlanningPublie(
                            animateur == null ? null : animateur.getPrenom(),
                            planningExportService.lienEspaceAnimateur(planning, destinataire.animateurId()),
                            destinataire.premiereDiffusion(),
                            destinataire.changements(),
                            destinataire.demandes(),
                            changedDayLines(datesConcernees(
                                    planning,
                                    reference,
                                    referencesParAnimateur.get(destinataire.animateurId()),
                                    destinataire.animateurId())),
                            destinataire.jours(),
                            MailService.PremierCreneau.of(
                                    PublicationDiffService.firstVacation(planning, destinataire.animateurId())
                                            .orElse(null))));
            return new Issue(StatutEnvoi.ENVOYE, null);
        } catch (RuntimeException e) {
            MailFailureCategory.logFailure(
                    e, "Failed to mail the published planning of animateur %s", destinataire.animateurId());
            return new Issue(StatutEnvoi.ECHEC, EnvoiPlanningRepository.CauseEchec.of(e));
        }
    }

    /**
     * The dates {@code animateurId} holds a seat on in either plan — the one
     * being published or the one they were last told about. A consigne on a
     * date the band emptied for them shows in the second only: they read a
     * bare « vacation retirée » otherwise, with nothing saying an arrêté
     * decided it.
     *
     * @param notifiees the vacations this person was last sent, when a marker
     *                  names the snapshot they received (issue #503). Their
     *                  own reference, which a deferred recipient's differs
     *                  from; {@code null} falls back on the global published
     *                  plan, which is what the marker means when it is absent
     */
    static List<java.time.LocalDate> datesConcernees(
            PlanningEvenement planning, PlanningEvenement reference, List<Vacation> notifiees, String animateurId) {
        Stream<java.time.LocalDate> lues = notifiees == null
                ? daysOf(reference, animateurId)
                : notifiees.stream().map(Vacation::date);
        return Stream.concat(daysOf(planning, animateurId), lues)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .sorted()
                .toList();
    }

    private static Stream<java.time.LocalDate> daysOf(PlanningEvenement planning, String animateurId) {
        if (planning == null) {
            return Stream.empty();
        }
        return planning.getPostes().stream()
                .filter(poste -> poste.getAnimateur() != null
                        && animateurId.equals(poste.getAnimateur().getId())
                        && poste.getCreneau() != null
                        && poste.getCreneau().getDate() != null)
                .map(poste -> poste.getCreneau().getDate());
    }

    /* -------------------------------- Helpers ------------------------------ */

    private boolean solveRunning() {
        Optional<SolverJobService.SolverJob> actif = solverJobService.findActive();
        return actif.isPresent()
                && editionContext.editionIdCourant().equals(actif.get().getEditionId());
    }

    private Map<String, Identite> identites() {
        Map<String, Identite> identites = new LinkedHashMap<>();
        for (Animateur animateur : referenceDataService.listAnimateurs()) {
            identites.put(animateur.getId(), new Identite(animateur.nomAffiche(), animateur.getEmail()));
        }
        return identites;
    }

    private Animateur animateur(String animateurId) {
        return referenceDataService.findAnimateur(animateurId).orElse(null);
    }

    /**
     * Ids of the decisions this publication is about to announce — only those
     * it has a line for, <b>and</b> only those belonging to somebody it is
     * actually writing to. An id marked communicated without a line ever having
     * been written would be a decision nobody was told about, and nothing would
     * ever bring it back; a deferred person's decision is exactly that case
     * (issue #503), so it waits for the publication that carries their
     * message.
     */
    private List<DemandeEchange> decisionsAnnoncees(Set<String> destinataires) {
        return demandeEchangeService.decisionsNonCommuniquees().stream()
                .filter(demande -> libelleDecision(demande) != null && destinataires.contains(demande.getDemandeurId()))
                .toList();
    }

    /** Wording of the decisions taken since the last publication, per demandeur. */
    private Map<String, List<String>> decisionsByAnimateur() {
        Map<String, List<String>> lignes = new LinkedHashMap<>();
        for (DemandeEchange demande : demandeEchangeService.decisionsNonCommuniquees()) {
            String ligne = libelleDecision(demande);
            if (ligne != null) {
                lignes.computeIfAbsent(demande.getDemandeurId(), unused -> new ArrayList<>())
                        .add(ligne);
            }
        }
        return lignes;
    }

    /** Wording of the requests still waiting, per demandeur. */
    private Map<String, List<String>> pendingByAnimateur() {
        Map<String, List<String>> lignes = new LinkedHashMap<>();
        for (DemandeEchange demande : demandeEchangeService.pendingDemandes()) {
            lignes.computeIfAbsent(demande.getDemandeurId(), unused -> new ArrayList<>())
                    .add(libellePendingDemande(demande));
        }
        return lignes;
    }

    /**
     * The wording of one decision, {@code null} for a statut this publication
     * has nothing to say about.
     *
     * <p>« Everything that is not accepted is a refusal » is what announced an
     * annulation — the demandeur's own withdrawal — as a refusal by the
     * organisation (issue #540). The statuts are named one by one now, so a
     * fifth one added tomorrow says nothing rather than saying the wrong
     * thing.</p>
     */
    private String libelleDecision(DemandeEchange demande) {
        String verdict =
                switch (demande.getStatut()) {
                    case ACCEPTEE -> " a été acceptée : elle est prise en compte dans ce planning.";
                    case REFUSEE -> " a été refusée : votre planning reste inchangé sur ce point.";
                    case ANNULEE, REFUSEE_CIBLE, EN_ATTENTE_CIBLE, PROPOSEE -> null;
                };
        if (verdict == null) {
            return null;
        }
        String creneau = libelleCreneau(demande);
        StringBuilder ligne =
                new StringBuilder("Votre demande d'échange").append(creneau == null ? "" : " (" + creneau + ")");
        ligne.append(verdict);
        if (demande.getCommentaireAdmin() != null
                && !demande.getCommentaireAdmin().isBlank()) {
            ligne.append(" Commentaire de l'organisation : ").append(demande.getCommentaireAdmin());
        }
        return ligne.toString();
    }

    private String libellePendingDemande(DemandeEchange demande) {
        String creneau = libelleCreneau(demande);
        return "Votre demande d'échange" + (creneau == null ? "" : " (" + creneau + ")")
                + (demande.getStatut() == StatutDemandeEchange.EN_ATTENTE_CIBLE
                        ? " attend l'accord du collègue concerné."
                        : " est en attente de décision de l'organisation.");
    }

    /**
     * The créneau of a demande, worded like the change lines are — same
     * sentence shape for the same object, whichever section of the mail it
     * appears in.
     */
    private String libelleCreneau(DemandeEchange demande) {
        return referenceDataService.listCreneaux().stream()
                .filter(creneau -> creneau.getId() != null && creneau.getId().equals(demande.getCreneauId()))
                .findFirst()
                .map(creneau -> diffService.libelleVacation(new Vacation(
                        creneau.getDate(),
                        creneau.getHeureDebut(),
                        creneau.getHeureFin(),
                        demande.getStandId(),
                        nomStand(demande.getStandId()))))
                .orElse(null);
    }

    private String nomStand(String standId) {
        return referenceDataService.findStand(standId).map(Stand::getNom).orElse(standId);
    }

    /* --------------------------------- CSV --------------------------------- */

    /**
     * The review table as a file, for the reading that happens away from the
     * screen (issue #503): « on passe la liste en réunion, on décide qui on
     * appelle avant d'envoyer ».
     *
     * <p>Headers are the field names of the API, not French labels: this file
     * is read next to the JSON it comes from, and a column called
     * {@code deplacements} is the same thing in both. The sentences travel in
     * one cell, separated by {@code |}, because one line per person is what
     * makes the file sortable in a spreadsheet — which is the whole point of
     * exporting it.</p>
     */
    public static String generateCsv(ApercuPublication apercu) {
        StringBuilder csv =
                new StringBuilder("animateurId;nomAffiche;email;premiereDiffusion;reporte;ajouts;retraits;deplacements;"
                        + "mineur;confirmation;changements;demandes\n");
        for (DestinatairePublication destinataire : apercu.destinataires()) {
            csv.append(CsvFormulaGuard.cell(destinataire.animateurId()))
                    .append(';')
                    .append(CsvFormulaGuard.cell(destinataire.nomAffiche()))
                    .append(';')
                    .append(CsvFormulaGuard.cell(destinataire.email()))
                    .append(';')
                    .append(destinataire.premiereDiffusion())
                    .append(';')
                    .append(destinataire.reporte())
                    .append(';')
                    .append(destinataire.ajouts())
                    .append(';')
                    .append(destinataire.retraits())
                    .append(';')
                    .append(destinataire.deplacements())
                    .append(';')
                    .append(destinataire.mineur())
                    .append(';')
                    .append(CsvFormulaGuard.cell(destinataire.confirmation()))
                    .append(';')
                    .append(CsvFormulaGuard.cell(String.join(" | ", destinataire.changements())))
                    .append(';')
                    .append(CsvFormulaGuard.cell(String.join(" | ", destinataire.demandes())))
                    .append('\n');
        }
        return csv.toString();
    }
}
