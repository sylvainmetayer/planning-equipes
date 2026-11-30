package dev.sylvain.planning.service.responsable;

import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.ConcurrentModificationGuard;
import dev.sylvain.planning.service.EditionContext;
import dev.sylvain.planning.service.compte.Compte;
import dev.sylvain.planning.service.compte.CompteService;
import dev.sylvain.planning.service.compte.Habilitation;
import dev.sylvain.planning.service.compte.RoleHabilitation;
import dev.sylvain.planning.service.espace.ApplicationLinks;
import dev.sylvain.planning.service.mail.MailDeliveryOutcome;
import dev.sylvain.planning.service.notification.JournalNotificationsRepository;
import dev.sylvain.planning.service.notification.Notification;
import dev.sylvain.planning.service.notification.NotificationDispatcher;
import dev.sylvain.planning.service.publication.EnvoiPlanningRepository;
import dev.sylvain.planning.service.publication.PlanPublieService;
import dev.sylvain.planning.service.publication.PlanningPublished;
import dev.sylvain.planning.service.publication.PublicationDiffService;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import dev.sylvain.planning.service.responsable.ResponsableView.StandResponsable;
import dev.sylvain.planning.service.responsable.ResponsableView.VacationResponsable;
import dev.sylvain.planning.service.solve.PlanSnapshotService;
import dev.sylvain.planning.service.solve.SeatSplit;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.jboss.logging.Logger;

/**
 * The two mails a responsable de stand may receive, and the setting that says
 * which stand of which right gets which: « mon stand demain » at the time of the
 * day-before reminder, and an alert when a publication moves a seat of the stand.
 *
 * <p>Both read the <b>published</b> plan through {@link ResponsableService#view},
 * the one projection the screen shows, and put nothing in the mail that view
 * would not have shown — names included, whose visibility is decided at the
 * instant of the send by {@link ReglagesResponsables}. Idempotence is claimed in
 * {@link JournalNotificationsRepository}, never checked.</p>
 *
 * <p>The outcome of a send to an account is not an {@code envoi_mail} row, which
 * is indexed by animateur: a mail that did not leave leaves an alert on the home
 * screen's recent messages, and the claimed key says the other one was sent.</p>
 */
@ApplicationScoped
public class AvisResponsableService {

    private static final Logger LOG = Logger.getLogger(AvisResponsableService.class);

    /** One stand of one right, as the setting card lists it. */
    public record Ligne(
            String habilitationId,
            String compteLibelle,
            String standId,
            String standNom,
            boolean resume,
            boolean alerte,
            @Schema(nullable = true) Instant modifieLe) {}

    private record Target(Compte compte, Set<String> standIds) {}

    private final AvisResponsableRepository avis;
    private final CompteService comptes;
    private final ResponsableService responsables;
    private final EditionContext editionContext;
    private final ReferenceDataService referenceData;
    private final JournalNotificationsRepository journal;
    private final NotificationDispatcher dispatcher;
    private final ApplicationLinks liens;
    private final PlanPublieService planPublie;
    private final PlanSnapshotService snapshots;
    private final EnvoiPlanningRepository envois;

    @Inject
    public AvisResponsableService(
            AvisResponsableRepository avis,
            CompteService comptes,
            ResponsableService responsables,
            EditionContext editionContext,
            ReferenceDataService referenceData,
            JournalNotificationsRepository journal,
            NotificationDispatcher dispatcher,
            ApplicationLinks liens,
            PlanPublieService planPublie,
            PlanSnapshotService snapshots,
            EnvoiPlanningRepository envois) {
        this.avis = avis;
        this.comptes = comptes;
        this.responsables = responsables;
        this.editionContext = editionContext;
        this.referenceData = referenceData;
        this.journal = journal;
        this.dispatcher = dispatcher;
        this.liens = liens;
        this.planPublie = planPublie;
        this.snapshots = snapshots;
        this.envois = envois;
    }

    /* ------------------------------ The setting ------------------------------ */

    /** Every stand of every responsable right in force on the edition of the request. */
    public List<Ligne> lignes() {
        String editionId = editionContext.editionIdCourant();
        Map<String, AvisResponsableRepository.Avis> reglages = avis.all();
        Map<String, String> noms = referenceData.listStands().stream()
                .collect(Collectors.toMap(Stand::getId, s -> s.getNom() == null ? s.getId() : s.getNom(), (a, b) -> a));
        Instant maintenant = Instant.now();
        List<Ligne> lignes = new ArrayList<>();
        for (Compte compte : comptes.list()) {
            if (!CompteService.isActive(compte)) {
                continue;
            }
            for (Habilitation h : responsableRights(compte, editionId, maintenant)) {
                for (String standId : h.standIds()) {
                    AvisResponsableRepository.Avis a = reglages.getOrDefault(
                            AvisResponsableRepository.key(h.id(), standId), AvisResponsableRepository.Avis.AUCUN);
                    lignes.add(new Ligne(
                            h.id(),
                            libelle(compte),
                            standId,
                            noms.getOrDefault(standId, standId),
                            a.resume(),
                            a.alerte(),
                            a.modifieLe()));
                }
            }
        }
        lignes.sort(Comparator.comparing(Ligne::compteLibelle, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(Ligne::standNom, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(Ligne::standId));
        return lignes;
    }

    /**
     * Sets the two switches of one stand of one right; refused for a stand the right does not cover here.
     * {@code modifieLe} is the stamp the caller read ({@code null} when it read none): a row written
     * since is a {@link BusinessError.Stale}, so two administrators cannot undo each other's switch.
     */
    public Ligne save(String habilitationId, String standId, boolean resume, boolean alerte, Instant modifieLe) {
        Ligne existante = lignes().stream()
                .filter(l ->
                        l.habilitationId().equals(habilitationId) && l.standId().equals(standId))
                .findFirst()
                .orElseThrow(() -> new BusinessError.NotFound("Aucun droit de responsable ne couvre ce stand ici."));
        Instant ecrit = avis.save(habilitationId, standId, resume, alerte, modifieLe);
        if (ecrit == null) {
            throw ConcurrentModificationGuard.stale("avis_responsable", existante.modifieLe());
        }
        return new Ligne(
                habilitationId, existante.compteLibelle(), standId, existante.standNom(), resume, alerte, ecrit);
    }

    /* --------------------------- « Mon stand demain » -------------------------- */

    /**
     * Sends tomorrow's summaries from the sending time of the day-before
     * reminder on. Nothing goes to a responsable with no shift tomorrow.
     *
     * @return how many mails left
     */
    public int sendSummaries(ZonedDateTime maintenant, LocalTime heure) {
        String editionId = editionContext.editionIdCourant();
        if (maintenant.toLocalTime().isBefore(heure) || !editionContext.isActive(editionId)) {
            return 0;
        }
        LocalDate demain = maintenant.toLocalDate().plusDays(1);
        int envoyes = 0;
        for (Target target : targets(editionId, AvisResponsableRepository.Avis::resume)) {
            List<Notification.AvisStand> stands =
                    standsOf(target, vacation -> vacation.debut().toLocalDate().equals(demain), false);
            if (stands.isEmpty()) {
                continue;
            }
            String key = target.compte().id() + "|" + demain;
            if (!journal.claim(JournalNotificationsRepository.Type.AVIS_RESPONSABLE_RESUME, key, null)) {
                continue;
            }
            Optional<MailDeliveryOutcome> issue = dispatcher.deliver(new Notification.ResumeStandDemain(
                    target.compte().id(),
                    target.compte().email(),
                    target.compte().nom(),
                    demain,
                    stands,
                    liens.monStandScreen().orElse(null)));
            if (issue.isPresent() && !issue.get().wasSent()) {
                alertNotSent(target.compte(), key, "Le résumé « mon stand demain » du " + demain);
            } else if (issue.isPresent()) {
                envoyes++;
            }
        }
        return envoyes;
    }

    /* ------------------------ Alert on a publication ------------------------- */

    void onPublished(@Observes PlanningPublished published) {
        try {
            alert(published.snapshotId());
        } catch (RuntimeException e) {
            // Best effort: the publication it follows stands.
            LOG.error("The mails to the responsables de stand could not be sent after a publication", e);
        }
    }

    /** One alert per responsable and publication, for the stands whose seats it moved. */
    int alert(long snapshotId) {
        String editionId = editionContext.editionIdCourant();
        if (!editionContext.isActive(editionId)) {
            return 0;
        }
        List<Target> targets = targets(editionId, AvisResponsableRepository.Avis::alerte);
        if (targets.isEmpty()) {
            return 0;
        }
        List<Long> publiees = snapshots.list().stream()
                .filter(meta -> meta.publieLe() != null)
                .sorted(Comparator.comparing(PlanSnapshotService.SnapshotMeta::publieLe)
                        .thenComparing(PlanSnapshotService.SnapshotMeta::id)
                        .reversed())
                .map(PlanSnapshotService.SnapshotMeta::id)
                .toList();
        int position = publiees.indexOf(snapshotId);
        if (position < 0 || position + 1 >= publiees.size()) {
            // Nothing to compare with: the first publication changes nothing yet.
            return 0;
        }
        // Against the last publication that was announced, not merely the previous one: a send planned for
        // later captures a version nobody was told about, and what moved since the last announcement is
        // what a responsable has to be told.
        Set<Long> annoncees = envois.announcedSnapshots();
        List<Long> anterieures = publiees.subList(position + 1, publiees.size());
        long reference =
                anterieures.stream().filter(annoncees::contains).findFirst().orElse(anterieures.get(0));
        Optional<PlanningEvenement> avant = planPublie.plan(reference);
        Optional<PlanningEvenement> apres = planPublie.plan(snapshotId);
        if (avant.isEmpty() || apres.isEmpty()) {
            return 0;
        }
        int envoyes = 0;
        for (Target target : targets) {
            Map<String, Set<List<LocalDateTime>>> changees = changedCells(avant.get(), apres.get(), target.standIds());
            if (changees.isEmpty()) {
                continue;
            }
            List<Notification.AvisStand> stands = standsOf(target, null, true, changees);
            if (stands.isEmpty()) {
                continue;
            }
            String key = target.compte().id() + "|" + snapshotId;
            if (!journal.claim(JournalNotificationsRepository.Type.AVIS_RESPONSABLE_PUBLICATION, key, null)) {
                continue;
            }
            Optional<MailDeliveryOutcome> issue = dispatcher.deliver(new Notification.PublicationStandChangee(
                    target.compte().id(),
                    target.compte().email(),
                    target.compte().nom(),
                    stands,
                    liens.monStandScreen().orElse(null)));
            if (issue.isPresent() && !issue.get().wasSent()) {
                alertNotSent(target.compte(), key, "L'alerte d'une publication");
            } else if (issue.isPresent()) {
                envoyes++;
            }
        }
        return envoyes;
    }

    /**
     * The cells (stand, window) whose seats differ between two plans, by stand of {@code standIds}.
     * A seat freed then taken again inside the same publication leaves the same cell on both sides: no change.
     */
    static Map<String, Set<List<LocalDateTime>>> changedCells(
            PlanningEvenement avant, PlanningEvenement apres, Set<String> standIds) {
        Map<List<Object>, List<String>> a = holders(avant, standIds);
        Map<List<Object>, List<String>> b = holders(apres, standIds);
        Set<List<Object>> cles = new HashSet<>(a.keySet());
        cles.addAll(b.keySet());
        Map<String, Set<List<LocalDateTime>>> changees = new LinkedHashMap<>();
        for (List<Object> key : cles) {
            if (!a.getOrDefault(key, List.of()).equals(b.getOrDefault(key, List.of()))) {
                changees.computeIfAbsent((String) key.get(0), ignore -> new HashSet<>())
                        .add(List.of((LocalDateTime) key.get(1), (LocalDateTime) key.get(2)));
            }
        }
        return changees;
    }

    private static Map<List<Object>, List<String>> holders(PlanningEvenement plan, Set<String> standIds) {
        Map<List<Object>, List<String>> parCellule = new java.util.HashMap<>();
        if (plan.getPostes() == null) {
            return parCellule;
        }
        for (PosteAffectation poste : plan.getPostes()) {
            if (poste.getStand() == null || !standIds.contains(poste.getStand().getId())) {
                continue;
            }
            LocalDateTime[] fenetre = SeatSplit.window(poste);
            if (fenetre == null) {
                continue;
            }
            parCellule
                    .computeIfAbsent(
                            List.of(poste.getStand().getId(), fenetre[0], fenetre[1]), ignore -> new ArrayList<>())
                    .add(
                            poste.getAnimateur() == null
                                    ? "-"
                                    : poste.getAnimateur().getId());
        }
        parCellule.values().forEach(java.util.Collections::sort);
        return parCellule;
    }

    /* -------------------------------- Shared --------------------------------- */

    /** Active accounts with an address, and the stands of their rights in force for which {@code choisi} is on. */
    private List<Target> targets(String editionId, Predicate<AvisResponsableRepository.Avis> choisi) {
        Map<String, AvisResponsableRepository.Avis> reglages = avis.all();
        Instant maintenant = Instant.now();
        List<Target> targets = new ArrayList<>();
        for (Compte compte : comptes.list()) {
            if (!CompteService.isActive(compte)
                    || compte.email() == null
                    || compte.email().isBlank()) {
                continue;
            }
            Set<String> standIds = new HashSet<>();
            for (Habilitation h : responsableRights(compte, editionId, maintenant)) {
                for (String standId : h.standIds()) {
                    AvisResponsableRepository.Avis a = reglages.get(AvisResponsableRepository.key(h.id(), standId));
                    if (a != null && choisi.test(a)) {
                        standIds.add(standId);
                    }
                }
            }
            if (!standIds.isEmpty()) {
                targets.add(new Target(compte, standIds));
            }
        }
        return targets;
    }

    private static List<Habilitation> responsableRights(Compte compte, String editionId, Instant maintenant) {
        return compte.habilitations().stream()
                .filter(h -> h.role() == RoleHabilitation.RESPONSABLE_STAND
                        && editionId.equals(h.editionId())
                        && h.retireeLe() == null
                        && (h.expireLe() == null || h.expireLe().isAfter(maintenant)))
                .toList();
    }

    private List<Notification.AvisStand> standsOf(
            Target target, Predicate<VacationResponsable> garder, boolean avecJour) {
        return standsOf(target, garder, avecJour, null);
    }

    /**
     * The view of the account's stands, narrowed to the chosen ones and to the vacations kept — all
     * the cells of {@code changees} when given — and worded. Names only where the view shows them.
     */
    private List<Notification.AvisStand> standsOf(
            Target target,
            Predicate<VacationResponsable> garder,
            boolean avecJour,
            Map<String, Set<List<LocalDateTime>>> changees) {
        List<Notification.AvisStand> stands = new ArrayList<>();
        for (StandResponsable stand : responsables.view(target.compte()).stands()) {
            if (!target.standIds().contains(stand.standId())) {
                continue;
            }
            Set<List<LocalDateTime>> cellules = changees == null ? null : changees.get(stand.standId());
            if (changees != null && cellules == null) {
                continue;
            }
            List<Notification.AvisVacation> vacations = new ArrayList<>();
            Set<List<LocalDateTime>> vues = new HashSet<>();
            for (VacationResponsable v : stand.vacations()) {
                List<LocalDateTime> fenetre = List.of(v.debut(), v.fin());
                vues.add(fenetre);
                if (cellules != null ? !cellules.contains(fenetre) : !garder.test(v)) {
                    continue;
                }
                vacations.add(new Notification.AvisVacation(libelle(v.debut(), v.fin(), avecJour), detail(v)));
            }
            if (cellules != null) {
                // A cell the new plan no longer has: said as withdrawn, never as empty.
                cellules.stream()
                        .filter(fenetre -> !vues.contains(fenetre))
                        .sorted(Comparator.comparing(fenetre -> fenetre.get(0)))
                        .forEach(fenetre -> vacations.add(new Notification.AvisVacation(
                                libelle(fenetre.get(0), fenetre.get(1), true), "retiré du planning")));
            }
            if (!vacations.isEmpty()) {
                stands.add(new Notification.AvisStand(stand.standNom(), stand.emplacementNom(), vacations));
            }
        }
        return stands;
    }

    private static String libelle(LocalDateTime debut, LocalDateTime fin, boolean avecJour) {
        String heures = PublicationDiffService.libelleHeure(debut.toLocalTime()) + "-"
                + PublicationDiffService.libelleHeure(fin.toLocalTime());
        return avecJour ? PublicationDiffService.libelleJour(debut.toLocalDate()) + " " + heures : heures;
    }

    /** « 2 sièges pourvus sur 3 » and, only when the view carries them, who. */
    private static String detail(VacationResponsable v) {
        String base = v.pourvus() + " siège(s) pourvu(s) sur " + (v.pourvus() + v.vides());
        if (v.personnes().isEmpty()) {
            return base;
        }
        return base + " ("
                + v.personnes().stream()
                        .map(p -> (p.prenom() + " " + p.nom()).trim())
                        .collect(Collectors.joining(", ")) + ")";
    }

    private static String libelle(Compte compte) {
        return compte.nom() == null || compte.nom().isBlank() ? compte.email() : compte.nom();
    }

    private void alertNotSent(Compte compte, String key, String quoi) {
        journal.claim(
                JournalNotificationsRepository.Type.AVIS_RESPONSABLE_INJOIGNABLE,
                key + JournalNotificationsRepository.FAILURE_SUFFIX,
                null,
                quoi + " n'est pas parti : l'envoi du courriel au responsable de stand « " + libelle(compte)
                        + " » a échoué.",
                JournalNotificationsRepository.Severite.ALERTE);
    }
}
