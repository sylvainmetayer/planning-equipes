package dev.sylvain.planning.service.espace;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.ModeHoraire;
import dev.sylvain.planning.domain.PlageStand;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.domain.VerrouillagePlanning;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.JdbcEditionScope;
import dev.sylvain.planning.service.ReferenceDataChangeTracker;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import dev.sylvain.planning.service.solve.PlanningPersistenceService;
import dev.sylvain.planning.service.solve.PlanningPersistenceService.SeatCut;
import dev.sylvain.planning.service.solve.PlanningPersistenceService.SeatRemoval;
import dev.sylvain.planning.service.solve.RefusedWhileSolving;
import dev.sylvain.planning.service.solve.SeatSplit;
import dev.sylvain.planning.service.validation.ValidationJourneeService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.sql.PreparedStatement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/**
 * « Fermer maintenant » on the Aujourd'hui screen: a storm or a breakdown at
 * 15:00, and the organisation closes one or several stands for the rest of the
 * day. A gesture of its own — the consigne, which closes every stand for a
 * date, is left as it is.
 *
 * <p>Two writes in one transaction. The stand gets a <b>closure plage</b> from
 * now to the end of the day, carrying the reason: the next build of the plan
 * reads it through the ordinary resolver and generates no seat after it. And
 * the persisted plan is brought to what that build would give, without
 * waiting for it: the seats ahead leave the plan, a held seat under way is cut
 * at the minute (the minutes held stay on its holder, as an absence leaves
 * them), an empty one under way leaves with the rest. Nobody is replaced and
 * nobody is moved: the people it frees stay free, and the answer lists them
 * for the organisation to place by hand.</p>
 *
 * <p><b>Why the structure freeze of a published edition does not apply.</b>
 * The freeze (ADR 0115) guards the referential's own write routes, by
 * annotation on the stand services. This gesture is the day's own, like the
 * consigne's grid write: it goes through its own SQL, never through those
 * services, so a published edition stays frozen for everything else.</p>
 *
 * <p>Nothing already held is rewritten: a seat covered by a lock — a frozen
 * day included — refuses the whole gesture before anything is written, and a
 * seat over is never touched. Refused while a solve holds the edition (its
 * landing would bring the seats back). Lifting the closure reopens the stand
 * and gives no seat back: the next calculation decides who staffs it.</p>
 *
 * <p>Shortcut: the gesture works on the calendar day of the instance's clock;
 * the remainder of an overnight shift, after midnight, belongs to the day
 * before and is not closed by it.</p>
 */
@ApplicationScoped
public class StandClosureService {

    private static final int MOTIF_MAX = 255;

    /** Same shape as the consigne's own lines: « mercredi 08/07 ». */
    private static final java.time.format.DateTimeFormatter DAY =
            java.time.format.DateTimeFormatter.ofPattern("EEEE dd/MM", java.util.Locale.FRENCH);

    private final JdbcEditionScope scope;

    private final JourJClock clock;

    private final ReferenceDataService referenceDataService;

    private final PlanningPersistenceService persistence;

    private final ValidationJourneeService validations;

    private final ReferenceDataChangeTracker changeTracker;

    @Inject
    public StandClosureService(
            JdbcEditionScope scope,
            JourJClock clock,
            ReferenceDataService referenceDataService,
            PlanningPersistenceService persistence,
            ValidationJourneeService validations,
            ReferenceDataChangeTracker changeTracker) {
        this.scope = scope;
        this.clock = clock;
        this.referenceDataService = referenceDataService;
        this.persistence = persistence;
        this.validations = validations;
        this.changeTracker = changeTracker;
    }

    /** What the screen sends: the stands to close and why. */
    @Schema(requiredProperties = {"standIds", "reason"})
    public record ClosureRequest(List<String> standIds, String reason) {}

    /** A stand closed for the rest of the day, as the screen lists it. */
    public record StandClosure(
            String standId,
            String standName,
            LocalTime since,
            @Schema(nullable = true) String reason) {

        /** « fermé depuis 15 h 00 — Orage »: what the printed documents say of the closure. */
        public String sinceSentence() {
            return "fermé depuis " + clock(since) + (reason == null || reason.isBlank() ? "" : " — " + reason);
        }
    }

    /** The hours somebody lost on a closed stand on a day, as kept by the closure — ids and times, no name. */
    public record LostSeat(LocalDate jour, String standId, LocalTime from, LocalTime to) {}

    /** What one person's own documents say of a seat they lost: the date, the stand, and the sentence. */
    public record LostSeatNote(LocalDate jour, String standName, String sentence) {}

    /** What closing did to one stand's seats. */
    public record ClosedStand(String standId, String standName, int seatsRemoved, int seatsCut) {}

    /** Somebody a closure freed: still free, to be placed by hand. */
    public record FreedPerson(
            String animateurId,
            String displayName,
            @Schema(nullable = true) String telephone,
            List<String> standNames,
            @Schema(nullable = true) Replacement replaced) {}

    /** Where a freed person holds a seat since — read from the plan, never stored. */
    public record Replacement(String standName, LocalTime from, LocalTime to) {}

    /** The answer of the gesture. */
    public record ClosureOutcome(LocalDate date, LocalTime since, List<ClosedStand> stands, List<FreedPerson> freed) {}

    /** What the screen reads: the stands closed for today and, kept by the server, who they freed. */
    public record ClosureState(List<StandClosure> closures, List<FreedPerson> freed) {}

    /* --------------------------------- reads --------------------------------- */

    /** Today's closures and the people they freed, as the screen shows them after a reload. */
    public ClosureState listState() {
        LocalDate jour = clock.today();
        List<StandClosure> closures = listClosures();
        Set<String> closedIds = closures.stream().map(StandClosure::standId).collect(Collectors.toSet());
        Map<String, Stand> stands = referenceDataService.listStands().stream()
                .collect(Collectors.toMap(Stand::getId, stand -> stand, (premier, second) -> premier));
        Map<String, Set<String>> standsByHolder = new LinkedHashMap<>();
        Map<String, LocalTime[]> lost = new LinkedHashMap<>();
        scope.read("Failed to read the people freed by closures", connection -> {
            try (PreparedStatement ps = scope.prepareScoped(
                    connection,
                    "SELECT stand_id, animateur_id, heure_debut, heure_fin FROM fermeture_stand_liberee WHERE edition_id = ? AND jour = ?")) {
                ps.setObject(2, jour);
                try (java.sql.ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String standId = rs.getString("stand_id");
                        if (closedIds.contains(standId)) {
                            standsByHolder
                                    .computeIfAbsent(rs.getString("animateur_id"), unused -> new TreeSet<>())
                                    .add(stands.get(standId).getNom());
                            LocalTime from = rs.getObject("heure_debut", LocalTime.class);
                            LocalTime to = rs.getObject("heure_fin", LocalTime.class);
                            lost.merge(
                                    rs.getString("animateur_id"),
                                    new LocalTime[] {from, to},
                                    (a, b) -> new LocalTime[] {
                                        a[0].isBefore(b[0]) ? a[0] : b[0], a[1].isAfter(b[1]) ? a[1] : b[1]
                                    });
                        }
                    }
                }
            }
            return null;
        });
        List<FreedPerson> freed = freedPeople(standsByHolder);
        return new ClosureState(closures, withReplacements(freed, closures, jour, lost));
    }

    /** The closures that run to the end of today, one per stand: what « Rouvrir » lifts. */
    public List<StandClosure> listClosures() {
        LocalDate jour = clock.today();
        List<StandClosure> closures = new ArrayList<>();
        for (Stand stand : referenceDataService.listStands()) {
            closureOf(stand, jour).ifPresent(closures::add);
        }
        closures.sort(Comparator.comparing(StandClosure::standName));
        return closures;
    }

    /** What the closures kept of {@code animateurId}: the hours of each stand they lost, whatever the day. */
    public List<LostSeat> findLostSeats(String animateurId) {
        List<LostSeat> lost = new ArrayList<>();
        scope.read("Failed to read the seats lost to closures", connection -> {
            try (PreparedStatement ps = scope.prepareScoped(
                    connection,
                    "SELECT jour, stand_id, heure_debut, heure_fin FROM fermeture_stand_liberee WHERE edition_id = ? AND animateur_id = ?")) {
                ps.setString(2, animateurId);
                try (java.sql.ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        lost.add(new LostSeat(
                                rs.getObject("jour", LocalDate.class),
                                rs.getString("stand_id"),
                                rs.getObject("heure_debut", LocalTime.class),
                                rs.getObject("heure_fin", LocalTime.class)));
                    }
                }
            }
            return null;
        });
        return lost;
    }

    /**
     * The seats a person lost to a closure that still stands, said as their documents print them:
     * « Stand 07 fermé depuis 15 h 00 — Orage : votre poste de 14 h 00 à 18 h 00 n'a plus lieu ».
     * A stand the person still holds a piece of that day is left out: its shift already carries the
     * closure. Pure: the stands and the seats held are the caller's.
     */
    public static List<LostSeatNote> lostSeatNotes(
            List<LostSeat> lost, Map<String, Stand> standsById, List<PosteAffectation> held) {
        return lost.stream()
                .filter(seat -> held.stream()
                        .noneMatch(poste -> poste.getStand() != null
                                && poste.getCreneau() != null
                                && seat.standId().equals(poste.getStand().getId())
                                && seat.jour().equals(poste.getCreneau().getDate())))
                .flatMap(seat -> java.util.Optional.ofNullable(standsById.get(seat.standId())).stream()
                        .flatMap(stand -> closureOf(stand, seat.jour()).stream()
                                .map(closure -> new LostSeatNote(
                                        seat.jour(),
                                        stand.getNom(),
                                        stand.getNom() + " " + closure.sinceSentence() + " : votre poste de "
                                                + clock(seat.from()) + " à " + clock(seat.to())
                                                + " n'a plus lieu"))))
                .sorted(Comparator.comparing(LostSeatNote::jour).thenComparing(LostSeatNote::standName))
                .toList();
    }

    private static String clock(LocalTime time) {
        return String.format("%d h %02d", time.getHour(), time.getMinute());
    }

    /* --------------------------------- writes -------------------------------- */

    /**
     * Closes {@code request.standIds()} from this minute to the end of the day.
     *
     * @throws BusinessError.Invalid when no stand or no reason is given, a stand
     *         is unknown or already closed for the day, or a seat to close is
     *         locked — the whole gesture is refused before anything is written
     */
    @RefusedWhileSolving
    public ClosureOutcome close(ClosureRequest request) {
        List<String> standIds = request == null || request.standIds() == null
                ? List.of()
                : request.standIds().stream().distinct().toList();
        String reason = checkRequest(standIds, request == null ? null : request.reason());
        LocalDateTime maintenant = clock.dateTime();
        LocalDate jour = maintenant.toLocalDate();
        LocalTime depuis = maintenant.toLocalTime().truncatedTo(ChronoUnit.MINUTES);
        Map<String, Stand> stands = referenceDataService.listStands().stream()
                .collect(Collectors.toMap(Stand::getId, stand -> stand, (premier, second) -> premier));
        checkStands(standIds, stands, jour, depuis);

        SeatPlan seats = planSeats(standIds, jour, depuis);
        refuseLockedSeats(seats.touched());

        scope.write("Failed to close the stands", connection -> {
            writeClosures(connection, standIds, jour, depuis, reason);
            persistence.closeSeats(connection, seats.cuts(), seats.removals(), StandClosureService::staleSeats);
            rememberFreed(connection, jour, depuis, seats.touched());
            validations.withdrawDays(connection, List.of(jour));
        });
        changeTracker.markModified();

        return new ClosureOutcome(jour, depuis, closedStands(standIds, stands, seats.counts()), freed(seats.touched()));
    }

    /** What closing does to the persisted seats: cut, removed, and who loses what, per stand. */
    private record SeatPlan(
            List<SeatCut> cuts,
            List<SeatRemoval> removals,
            List<PosteAffectation> touched,
            Map<String, int[]> counts) {}

    /** The reason, stripped, once the request is known to name a stand and a reason of a decent length. */
    private static String checkRequest(List<String> standIds, String rawReason) {
        String reason = rawReason == null ? "" : rawReason.strip();
        if (standIds.isEmpty()) {
            throw new BusinessError.Invalid("Choisissez au moins un stand à fermer.");
        }
        if (reason.isEmpty()) {
            throw new BusinessError.Invalid("Indiquez la raison de la fermeture.");
        }
        if (reason.length() > MOTIF_MAX) {
            throw new BusinessError.Invalid("La raison est trop longue (" + MOTIF_MAX + " caractères au plus).");
        }
        return reason;
    }

    private static void checkStands(
            List<String> standIds, Map<String, Stand> stands, LocalDate jour, LocalTime depuis) {
        for (String standId : standIds) {
            Stand stand = stands.get(standId);
            if (stand == null) {
                throw new BusinessError.Invalid("Stand inconnu : " + standId);
            }
            if (openEndedClosures(stand, jour).stream()
                    .anyMatch(plage -> !plage.getHeureDebut().isAfter(depuis))) {
                throw new BusinessError.Invalid(
                        "Le stand " + stand.getNom() + " est déjà fermé pour la suite de la journée.");
            }
        }
    }

    /** The seats of the stands on the day that the minute reaches: cut when held and under way, removed otherwise. */
    private SeatPlan planSeats(List<String> standIds, LocalDate jour, LocalTime depuis) {
        SeatPlan plan = new SeatPlan(new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new LinkedHashMap<>());
        standIds.forEach(standId -> plan.counts().put(standId, new int[2]));
        LocalDateTime debut = LocalDateTime.of(jour, depuis);
        for (PosteAffectation poste : persistence.loadPersistedPlanning().getPostes()) {
            if (isOfClosedStandToday(poste, plan.counts(), jour)) {
                planSeat(poste, plan, debut, depuis);
            }
        }
        return plan;
    }

    private static boolean isOfClosedStandToday(PosteAffectation poste, Map<String, int[]> counts, LocalDate jour) {
        return poste.getStand() != null
                && counts.containsKey(poste.getStand().getId())
                && poste.getCreneau() != null
                && jour.equals(poste.getCreneau().getDate());
    }

    private static void planSeat(PosteAffectation poste, SeatPlan plan, LocalDateTime debut, LocalTime depuis) {
        LocalDateTime[] fenetre = SeatSplit.window(poste);
        if (fenetre == null || !fenetre[1].isAfter(debut)) {
            return; // over: what was held stays held
        }
        String holder =
                poste.getAnimateur() == null ? null : poste.getAnimateur().getId();
        int[] count = plan.counts().get(poste.getStand().getId());
        if (holder != null && fenetre[0].isBefore(debut)) {
            plan.cuts().add(new SeatCut(poste.getId(), depuis, poste.getHeureFinEffective(), holder));
            count[1]++;
        } else {
            plan.removals().add(new SeatRemoval(poste.getId(), holder));
            count[0]++;
        }
        plan.touched().add(poste);
    }

    /** The closure plage of each stand, from the minute to the end of the day, and the stamp a stale form meets. */
    private void writeClosures(
            java.sql.Connection connection, List<String> standIds, LocalDate jour, LocalTime depuis, String reason)
            throws java.sql.SQLException {
        try (PreparedStatement insert = scope.prepareScoped(connection, """
                        INSERT INTO stand_indisponibilite (edition_id, stand_id, date_indisponibilite,
                        heure_debut, heure_fin, motif)
                        VALUES (?, ?, ?, ?, NULL, ?)""");
                PreparedStatement stamp = scope.prepareScoped(
                        connection, "UPDATE stand SET modifie_le = now() WHERE edition_id = ? AND id = ?")) {
            insert.setObject(3, jour);
            insert.setObject(4, depuis);
            insert.setString(5, reason);
            for (String standId : standIds) {
                insert.setString(2, standId);
                insert.addBatch();
                // A stand form opened before would write the day back as it was.
                stamp.setString(2, standId);
                stamp.addBatch();
            }
            insert.executeBatch();
            stamp.executeBatch();
        }
    }

    /**
     * Lifts today's closure of one stand: the stand is open again for the rest
     * of the day. The seats it lost are not handed back — who staffs the stand
     * again is the next calculation's, or the organisation's, to decide.
     *
     * @throws BusinessError.NotFound when the stand has no closure running to
     *         the end of today
     */
    @RefusedWhileSolving
    public void lift(String standId) {
        LocalDate jour = clock.today();
        Stand stand = referenceDataService.listStands().stream()
                .filter(candidate -> candidate.getId().equals(standId))
                .findFirst()
                .orElseThrow(() -> new BusinessError.NotFound("Stand inconnu : " + standId));
        if (openEndedClosures(stand, jour).isEmpty()) {
            throw new BusinessError.NotFound(
                    "Le stand " + stand.getNom() + " n'est pas fermé pour la suite de la journée.");
        }
        scope.write("Failed to lift the closure of a stand", connection -> {
            try (PreparedStatement delete = scope.prepareScoped(connection, """
                            DELETE FROM stand_indisponibilite
                            WHERE edition_id = ? AND stand_id = ? AND date_indisponibilite = ?
                            AND heure_fin IS NULL AND NOT consigne AND NOT depliee""");
                    PreparedStatement stamp = scope.prepareScoped(
                            connection, "UPDATE stand SET modifie_le = now() WHERE edition_id = ? AND id = ?")) {
                delete.setString(2, standId);
                delete.setObject(3, jour);
                delete.executeUpdate();
                try (PreparedStatement forget = scope.prepareScoped(
                        connection, "DELETE FROM fermeture_stand_liberee WHERE edition_id = ? AND stand_id = ?")) {
                    forget.setString(2, standId);
                    forget.executeUpdate();
                }
                stamp.setString(2, standId);
                stamp.executeUpdate();
            }
        });
        changeTracker.markModified();
    }

    /* ------------------------------- internals ------------------------------- */

    /** The closures of every stand on {@code jour}, in stand-name order. */
    public static List<StandClosure> closuresOn(List<Stand> stands, LocalDate jour) {
        return stands.stream()
                .map(stand -> closureOf(stand, jour))
                .flatMap(java.util.Optional::stream)
                .sorted(Comparator.comparing(StandClosure::standName))
                .toList();
    }

    /** The closure this gesture wrote on {@code stand} for {@code jour}, the earliest when several. */
    public static java.util.Optional<StandClosure> closureOf(Stand stand, LocalDate jour) {
        return openEndedClosures(stand, jour).stream()
                .min(Comparator.comparing(PlageStand::getHeureDebut))
                .map(plage -> new StandClosure(stand.getId(), stand.getNom(), plage.getHeureDebut(), plage.getMotif()));
    }

    /**
     * What a mail says of the days a closure changed, in date order: « mercredi 08/07 : horaires modifiés
     * — Orage (Stand 07, Stand 08 fermés dès 15h) ». Pure: the stands are the caller's.
     */
    public static List<String> closureLines(List<Stand> stands, java.util.Collection<LocalDate> dates) {
        List<String> lines = new ArrayList<>();
        for (LocalDate jour : dates.stream().distinct().sorted().toList()) {
            Map<String, List<StandClosure>> byReason = new LinkedHashMap<>();
            for (Stand stand : stands) {
                closureOf(stand, jour)
                        .ifPresent(closure -> byReason.computeIfAbsent(
                                        closure.reason() == null ? "" : closure.reason(), unused -> new ArrayList<>())
                                .add(closure));
            }
            byReason.forEach((reason, closures) -> {
                String what = closures.stream().map(StandClosure::standName).collect(Collectors.joining(", "))
                        + (closures.size() > 1 ? " fermés dès " : " fermé dès ")
                        + shortTime(closures.getFirst().since());
                lines.add(DAY.format(jour) + " : horaires modifiés — "
                        + (reason.isEmpty() ? what : reason + " (" + what + ")"));
            });
        }
        return lines;
    }

    private static String shortTime(LocalTime heure) {
        return heure.getMinute() == 0
                ? heure.getHour() + "h"
                : heure.getHour() + "h" + String.format("%02d", heure.getMinute());
    }

    /**
     * Closures typed on {@code jour} that run to the end of it — what this
     * gesture writes. The consigne's own and the unfolded ones are other
     * mechanisms' and are not read here.
     */
    private static List<PlageStand> openEndedClosures(Stand stand, LocalDate jour) {
        return stand.getPlages().stream()
                .filter(plage -> plage.getMode() == ModeHoraire.FERMETURE
                        && jour.equals(plage.getDate())
                        && plage.getHeureFin() == null
                        && plage.getHeureDebut() != null
                        && !plage.isConsigne()
                        && !plage.isDepliee())
                .toList();
    }

    private void refuseLockedSeats(List<PosteAffectation> postes) {
        List<VerrouillagePlanning> verrouillages = referenceDataService.listVerrouillages();
        List<String> bloques = postes.stream()
                .filter(poste -> verrouillages.stream().anyMatch(verrouillage -> verrouillage.couvre(poste)))
                .map(poste -> poste.getStand().getNom() + " (" + poste.heureDebutEffectif() + ")")
                .distinct()
                .toList();
        if (!bloques.isEmpty()) {
            throw new BusinessError.Invalid("Ces sièges sont verrouillés et ne peuvent pas être retirés : "
                    + String.join(", ", bloques) + ". Déverrouillez-les, ou la journée, avant de fermer le stand.");
        }
    }

    private static BusinessError staleSeats() {
        return new BusinessError.Conflict("Le planning a changé depuis la lecture des sièges du stand : "
                + "actualisez l'écran avant de fermer le stand.");
    }

    private static List<ClosedStand> closedStands(
            List<String> standIds, Map<String, Stand> stands, Map<String, int[]> counts) {
        return standIds.stream()
                .map(id -> new ClosedStand(id, stands.get(id).getNom(), counts.get(id)[0], counts.get(id)[1]))
                .toList();
    }

    /**
     * Keeps who the closure freed, ids only, for the day — and drops what earlier days left. The seat a
     * holder lost is a seat of a stand, so one row per person and stand.
     */
    private void rememberFreed(
            java.sql.Connection connection, LocalDate jour, LocalTime depuis, List<PosteAffectation> touched)
            throws java.sql.SQLException {
        try (PreparedStatement purge = scope.prepareScoped(
                        connection, "DELETE FROM fermeture_stand_liberee WHERE edition_id = ? AND jour < ?");
                PreparedStatement insert = scope.prepareScoped(connection, """
                        INSERT INTO fermeture_stand_liberee (edition_id, jour, stand_id, animateur_id, heure_debut, heure_fin)
                        VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT DO NOTHING""")) {
            purge.setObject(2, jour);
            purge.executeUpdate();
            insert.setObject(2, jour);
            // The hours each person lost on each closed stand: from the minute (or the seat's start, when
            // it was still ahead) to the seat's end.
            Map<String, LocalTime[]> lost = new LinkedHashMap<>();
            for (PosteAffectation poste : touched) {
                if (poste.getAnimateur() != null) {
                    LocalTime from = poste.heureDebutEffectif().isBefore(depuis) ? depuis : poste.heureDebutEffectif();
                    lost.merge(
                            poste.getStand().getId() + "\u0000"
                                    + poste.getAnimateur().getId(),
                            new LocalTime[] {from, poste.heureFinEffectif()},
                            (a, b) ->
                                    new LocalTime[] {a[0].isBefore(b[0]) ? a[0] : b[0], a[1].isAfter(b[1]) ? a[1] : b[1]
                                    });
                }
            }
            for (Map.Entry<String, LocalTime[]> entry : lost.entrySet()) {
                String[] key = entry.getKey().split("\u0000");
                insert.setString(3, key[0]);
                insert.setString(4, key[1]);
                insert.setObject(5, entry.getValue()[0]);
                insert.setObject(6, entry.getValue()[1]);
                insert.addBatch();
            }
            insert.executeBatch();
        }
    }

    /** The holders of the seats the closure took, once each, with the stands they lost. */
    private List<FreedPerson> freed(List<PosteAffectation> touched) {
        Map<String, Set<String>> standsByHolder = new LinkedHashMap<>();
        for (PosteAffectation poste : touched) {
            if (poste.getAnimateur() != null) {
                standsByHolder
                        .computeIfAbsent(poste.getAnimateur().getId(), unused -> new TreeSet<>())
                        .add(poste.getStand().getNom());
            }
        }
        return freedPeople(standsByHolder);
    }

    /** Whether the seat covers — overlaps — the hours the person lost to the closure; none lost, none covered. */
    private static boolean overlapsLost(PosteAffectation poste, LocalTime[] lost) {
        return lost != null
                && poste.heureDebutEffectif() != null
                && poste.heureFinEffectif() != null
                && poste.heureDebutEffectif().isBefore(lost[1])
                && poste.heureFinEffectif().isAfter(lost[0]);
    }

    /**
     * Marks who holds a seat again: one of the day, on a stand that is not closed, covering the hours the
     * person lost. Derived on every read; the ones still to place come first.
     */
    private List<FreedPerson> withReplacements(
            List<FreedPerson> freed, List<StandClosure> closures, LocalDate jour, Map<String, LocalTime[]> lost) {
        if (freed.isEmpty() || closures.isEmpty()) {
            return freed;
        }
        Set<String> closedIds = closures.stream().map(StandClosure::standId).collect(Collectors.toSet());
        Map<String, Replacement> placed = new LinkedHashMap<>();
        for (PosteAffectation poste : persistence.loadPersistedPlanning().getPostes()) {
            if (poste.getAnimateur() == null
                    || poste.getStand() == null
                    || poste.getCreneau() == null
                    || !jour.equals(poste.getCreneau().getDate())
                    || closedIds.contains(poste.getStand().getId())
                    || !overlapsLost(poste, lost.get(poste.getAnimateur().getId()))) {
                continue;
            }
            placed.merge(
                    poste.getAnimateur().getId(),
                    new Replacement(poste.getStand().getNom(), poste.heureDebutEffectif(), poste.heureFinEffectif()),
                    (first, second) -> first.from().isBefore(second.from()) ? first : second);
        }
        return freed.stream()
                .map(person -> new FreedPerson(
                        person.animateurId(),
                        person.displayName(),
                        person.telephone(),
                        person.standNames(),
                        placed.get(person.animateurId())))
                .sorted(Comparator.comparing((FreedPerson person) -> person.replaced() != null))
                .toList();
    }

    private List<FreedPerson> freedPeople(Map<String, Set<String>> standsByHolder) {
        Map<String, Animateur> animateurs = referenceDataService.listAnimateurs().stream()
                .collect(Collectors.toMap(Animateur::getId, a -> a, (premier, second) -> premier));
        return standsByHolder.entrySet().stream()
                .map(entry -> {
                    Animateur animateur = animateurs.get(entry.getKey());
                    String name = animateur == null ? entry.getKey() : animateur.nomAffiche();
                    return new FreedPerson(
                            entry.getKey(),
                            name,
                            animateur == null ? null : animateur.getTelephone(),
                            List.copyOf(new LinkedHashSet<>(entry.getValue())),
                            null);
                })
                .sorted(Comparator.comparing(FreedPerson::displayName))
                .toList();
    }
}
