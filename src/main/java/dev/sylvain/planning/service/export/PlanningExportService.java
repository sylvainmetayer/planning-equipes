package dev.sylvain.planning.service.export;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.ConsigneEdition;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.EditionContext;
import dev.sylvain.planning.service.analyse.PauseAnalyzer;
import dev.sylvain.planning.service.consigne.ConsigneService;
import dev.sylvain.planning.service.espace.ApplicationLinks;
import dev.sylvain.planning.service.espace.StandClosureService;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * A single door onto the three exports of a planning: the individual PDF, the
 * global summary, the calendar — and the ZIPs that hand them out.
 *
 * <p>It assembles no document itself. Every format has its own class
 * ({@link AnimateurPlanningPdf}, {@link GlobalPlanningPdf},
 * {@link PlanningIcs}) and their shared visual identity lives in
 * {@link PdfTheme}. What is left here is what holds for all three: who is
 * concerned, how they are named, their days off, the link to their espace.</p>
 */
@ApplicationScoped
public class PlanningExportService {

    private final ApplicationLinks liens;
    private final AnimateurPlanningPdf pdfAnimateur;
    private final AnimateurFeuillePdf feuilleAnimateur;
    private final GlobalPlanningPdf pdfGlobal;
    private final PlanningIcs ics;
    /** Plain arithmetic on the plan, no CDI needed: the same reading the espace and {@code /api/pauses} give. */
    private final PauseAnalyzer pauses = new PauseAnalyzer();

    private final ExportProvenance provenance;

    /**
     * The consignes of the edition (issue #4). A unit test building this
     * service by hand passes {@code null}: a document without any consigne is
     * the ordinary case it exercises, and an unresolvable instance reads as
     * « no consigne ».
     */
    private final Instance<ConsigneService> consignes;

    /** The stands as the referential holds them — where a closure written in the day lives; {@code null} in a unit test. */
    private final Instance<ReferenceDataService> referentiel;

    /** What closures kept of the seats people lost; {@code null} in a unit test. */
    private final Instance<StandClosureService> closures;

    /** Tells whether the caller only reads the edition; {@code null} in a unit test (nobody to hide from). */
    private final EditionContext editionContext;

    /**
     * Constructor injection rather than field injection: the collaborators
     * are immutable, and a test outside CDI provides them explicitly — no
     * {@code liens == null} is written for it in production code any more.
     */
    public PlanningExportService(
            ApplicationLinks liens,
            AnimateurPlanningPdf pdfAnimateur,
            AnimateurFeuillePdf feuilleAnimateur,
            GlobalPlanningPdf pdfGlobal,
            PlanningIcs ics,
            ExportProvenance provenance,
            Instance<ConsigneService> consignes) {
        this(liens, pdfAnimateur, feuilleAnimateur, pdfGlobal, ics, provenance, consignes, null, null, null);
    }

    @Inject
    public PlanningExportService(
            ApplicationLinks liens,
            AnimateurPlanningPdf pdfAnimateur,
            AnimateurFeuillePdf feuilleAnimateur,
            GlobalPlanningPdf pdfGlobal,
            PlanningIcs ics,
            ExportProvenance provenance,
            Instance<ConsigneService> consignes,
            EditionContext editionContext,
            Instance<ReferenceDataService> referentiel,
            Instance<StandClosureService> closures) {
        this.closures = closures;
        this.editionContext = editionContext;
        this.referentiel = referentiel;
        this.liens = liens;
        this.pdfAnimateur = pdfAnimateur;
        this.feuilleAnimateur = feuilleAnimateur;
        this.pdfGlobal = pdfGlobal;
        this.ics = ics;
        this.provenance = provenance;
        this.consignes = consignes;
    }

    /** The instance's zone, the one every printed time is read in. */
    public ZoneId zone() {
        return ics.zone();
    }

    /** Today's date in the instance's zone: the date a file is named with. */
    public LocalDate today() {
        return LocalDate.now(zone());
    }

    /**
     * Refuses a plan sent in a request body that the documents cannot be drawn
     * from: no body, no animateur or seat list, a seat without its stand or its
     * timeslot. Without it a truncated body reached the renderers and came back
     * as a 500 — an alert for what is the caller's mistake.
     */
    public static void requireExportable(PlanningEvenement planning) {
        if (planning == null || planning.getAnimateurs() == null || planning.getPostes() == null) {
            throw new BusinessError.Invalid("Le planning à exporter doit porter ses animateurs et ses sièges.");
        }
        if (planning.getAnimateurs().stream().anyMatch(animateur -> animateur == null || animateur.getId() == null)) {
            throw new BusinessError.Invalid("Chaque animateur du planning à exporter doit porter son identifiant.");
        }
        boolean posteIncomplet = planning.getPostes().stream()
                .anyMatch(poste -> poste == null
                        || poste.getStand() == null
                        || poste.getStand().getNom() == null
                        || poste.getCreneau() == null
                        || poste.getCreneau().getDate() == null
                        || poste.getCreneau().getHeureDebut() == null
                        || poste.getCreneau().getHeureFin() == null);
        if (posteIncomplet) {
            throw new BusinessError.Invalid(
                    "Chaque siège du planning à exporter doit porter son stand et un créneau daté.");
        }
        if (planning.getPostes().stream()
                .anyMatch(poste ->
                        poste.getAnimateur() != null && poste.getAnimateur().getId() == null)) {
            throw new BusinessError.Invalid(
                    "Chaque animateur affecté à un siège du planning à exporter doit porter son identifiant.");
        }
    }

    /**
     * One animateur's PDF, rendering the <b>working</b> plan — the
     * administration's own export, dated by the last solve.
     */
    public byte[] exportAnimateurPdf(PlanningEvenement planning, String animateurId) {
        return exportAnimateurPdf(planning, animateurId, FormatPlanning.DEFAUT);
    }

    /** The same, in the layout the caller asked for — see {@link FormatPlanning}. */
    public byte[] exportAnimateurPdf(PlanningEvenement planning, String animateurId, FormatPlanning format) {
        // One reading for both lists: asking the analyzer twice walked every
        // seat of the plan twice per document.
        PauseAnalyzer.ExportBreaks lecture = pauses.breaksForExport(planning, animateurId);
        return exportAnimateurPdf(
                planning, animateurId, provenance.courante(), lecture.pauses(), lecture.coupures(), format);
    }

    /**
     * The same PDF, rendering the <b>published</b> plan: what the espace shows,
     * what the publication mails carry, and what an individual resend puts back
     * in circulation. Dated by its publication, never by a solve run since
     * (issue #245) — the document has not moved, so its date must not either.
     */
    public byte[] exportAnimateurPdfPublie(PlanningEvenement planning, String animateurId) {
        return exportAnimateurPdfPublie(planning, animateurId, FormatPlanning.DEFAUT);
    }

    /** The published plan, in the layout the caller asked for. */
    public byte[] exportAnimateurPdfPublie(PlanningEvenement planning, String animateurId, FormatPlanning format) {
        // Called once per recipient on a publication: the whole-plan map built
        // here and thrown away but for one entry doubled that walk.
        PauseAnalyzer.ExportBreaks lecture = pauses.breaksForExport(planning, animateurId);
        return exportAnimateurPdf(
                planning, animateurId, provenance.publiee(), lecture.pauses(), lecture.coupures(), format);
    }

    private byte[] exportAnimateurPdf(
            PlanningEvenement planning,
            String animateurId,
            ExportProvenance.Provenance provenanceDuPlan,
            List<PauseAnalyzer.PauseAnimateurView> pausesDuJour,
            List<PauseAnalyzer.CoupureAnimateurView> coupuresDuJour,
            FormatPlanning format) {
        List<PosteAffectation> animateurPostes = planning.getPostes().stream()
                .filter(poste -> poste.getAnimateur() != null
                        && animateurId.equals(poste.getAnimateur().getId()))
                .sorted(byCreneauThenStand())
                .toList();
        List<JourRepos> joursRepos = daysOff(planning, animateurId);
        String nom = resolveAnimateurName(planning, animateurId);
        Map<String, List<String>> coequipiers = teammatesByPoste(planning, animateurId);
        String lien = lienEspaceAnimateur(planning, animateurId);
        Map<LocalDate, String> notes = journeesModifiees(
                animateurPostes,
                joursRepos,
                consignesByDate(),
                standsById(),
                lostSeatNotes(animateurId, animateurPostes));
        // Two layouts of one content: the booklet an animateur reads from their
        // espace, the double-sided sheet the organisation prints by the hundred.
        DocumentAnimateur document = format == FormatPlanning.FEUILLE ? feuilleAnimateur : pdfAnimateur;
        return document.render(
                new DocumentAnimateur.Contenu(
                        nom,
                        animateurPostes,
                        coequipiers,
                        joursRepos,
                        pausesDuJour,
                        coupuresDuJour,
                        notes,
                        provenance.contact()),
                lien,
                provenanceDuPlan);
    }

    private List<StandClosureService.LostSeat> findLostSeats(String animateurId) {
        return closures == null || !closures.isResolvable()
                ? List.of()
                : closures.get().findLostSeats(animateurId);
    }

    /** The seats the person lost to a closure and holds no piece of any more, for their documents to say. */
    private List<StandClosureService.LostSeatNote> lostSeatNotes(String animateurId, List<PosteAffectation> held) {
        return StandClosureService.lostSeatNotes(findLostSeats(animateurId), standsById(), held);
    }

    /** The referential's stands by id, the closures written in the day read on them like the espace does. */
    private Map<String, Stand> standsById() {
        if (referentiel == null || !referentiel.isResolvable()) {
            return Map.of();
        }
        return referentiel.get().listStands().stream().collect(Collectors.toMap(Stand::getId, stand -> stand));
    }

    private Map<LocalDate, ConsigneEdition> consignesByDate() {
        if (consignes == null || !consignes.isResolvable()) {
            return Map.of();
        }
        return consignes.get().byDate();
    }

    /**
     * The dates of the person's document a consigne governs, each with the
     * sentence to print under the date: the days of {@code postes}, and the
     * rest days — a day the band emptied for them prints « Repos », and the
     * motif under it is what says the arrêté decided it, not the planner.
     */
    static Map<LocalDate, String> journeesModifiees(
            List<PosteAffectation> postes,
            List<JourRepos> joursRepos,
            Map<LocalDate, ConsigneEdition> consignesByDate,
            Map<String, Stand> standsById) {
        return journeesModifiees(postes, joursRepos, consignesByDate, standsById, List.of());
    }

    static Map<LocalDate, String> journeesModifiees(
            List<PosteAffectation> postes,
            List<JourRepos> joursRepos,
            Map<LocalDate, ConsigneEdition> consignesByDate,
            Map<String, Stand> standsById,
            List<StandClosureService.LostSeatNote> lostSeats) {
        Map<LocalDate, List<String>> lignes = new LinkedHashMap<>();
        for (PosteAffectation poste : postes) {
            LocalDate date =
                    poste.getCreneau() == null ? null : poste.getCreneau().getDate();
            note(lignes, date, consignesByDate);
            Stand stand = poste.getStand() == null
                    ? null
                    : standsById.get(poste.getStand().getId());
            if (date != null && stand != null) {
                StandClosureService.closureOf(stand, date)
                        .map(closure -> closure.standName() + " " + closure.sinceSentence())
                        .ifPresent(sentence -> {
                            List<String> day = lignes.computeIfAbsent(date, ignored -> new ArrayList<>());
                            if (!day.contains(sentence)) {
                                day.add(sentence);
                            }
                        });
            }
        }
        for (JourRepos repos : joursRepos) {
            note(lignes, repos.date(), consignesByDate);
        }
        for (StandClosureService.LostSeatNote lost : lostSeats) {
            List<String> day = lignes.computeIfAbsent(lost.jour(), ignored -> new ArrayList<>());
            if (!day.contains(lost.sentence())) {
                day.add(lost.sentence());
            }
        }
        Map<LocalDate, String> notes = new LinkedHashMap<>();
        lignes.forEach((date, day) -> notes.put(date, String.join(" · ", day)));
        return notes;
    }

    private static void note(
            Map<LocalDate, List<String>> lignes, LocalDate date, Map<LocalDate, ConsigneEdition> consignesByDate) {
        ConsigneEdition consigne = date == null ? null : consignesByDate.get(date);
        if (consigne != null) {
            List<String> day = lignes.computeIfAbsent(date, ignored -> new ArrayList<>());
            String sentence = "Horaires modifiés — " + consigne.motif();
            if (!day.contains(sentence)) {
                day.addFirst(sentence);
            }
        }
    }

    /** An event day the animateur is off: its day number and its date. */
    public record JourRepos(int jour, LocalDate date) {}

    /**
     * The event days {@code animateurId} holds no seat on — their rest
     * days, worth saying out loud: a day silently missing from a planning
     * reads as an oversight, an explicit « Repos » reads as a decision (the
     * staffing workbook dedicates a whole sheet to that rotation). Days come from
     * the planning's own créneaux, so the notion of "event day" follows
     * whatever group the plan was solved for. Empty when the animateur holds
     * no seat at all: someone absent from the plan is not "resting every
     * day", and their exports keep the plain empty state.
     */
    public static List<JourRepos> daysOff(PlanningEvenement planning, String animateurId) {
        Map<LocalDate, Integer> joursEvenement = new TreeMap<>();
        Set<LocalDate> joursTravailles = new HashSet<>();
        for (PosteAffectation poste : planning.getPostes()) {
            Creneau creneau = poste.getCreneau();
            if (creneau == null || creneau.getDate() == null) {
                continue;
            }
            joursEvenement.putIfAbsent(creneau.getDate(), creneau.getJour());
            if (poste.getAnimateur() != null
                    && animateurId.equals(poste.getAnimateur().getId())) {
                joursTravailles.add(creneau.getDate());
            }
        }
        if (joursTravailles.isEmpty()) {
            return List.of();
        }
        return joursEvenement.entrySet().stream()
                .filter(jour -> !joursTravailles.contains(jour.getKey()))
                .map(jour -> new JourRepos(jour.getValue(), jour.getKey()))
                .toList();
    }

    /**
     * The animateur's personal espace URL, {@code null} when no base URL is
     * configured or the animateur carries no access token. The token IS the
     * credential of the espace: it only ever leaves through this link — on the
     * animateur's own PDF, or in the mail sending them that PDF
     * ({@code EnvoiPlanningResource}). A read-only caller (ADR 0099) never gets it: the
     * plan this serves them is read server-side, past the JSON mask of the token.
     */
    public String lienEspaceAnimateur(PlanningEvenement planning, String animateurId) {
        if (planning.getAnimateurs() == null || editionContext != null && editionContext.callerReadsOnly()) {
            return null;
        }
        return planning.getAnimateurs().stream()
                .filter(animateur -> animateurId.equals(animateur.getId()))
                .map(Animateur::getAccessToken)
                // Before findFirst, not after: Stream.findFirst throws on a null
                // element, and an animateur who never opened their espace has no
                // token — the common case on a freshly imported plan.
                .filter(token -> token != null && !token.isBlank())
                .findFirst()
                .flatMap(liens::espaceAnimateur)
                .orElse(null);
    }

    /**
     * For each of this animateur's postes, the names of the others holding a
     * seat on the same stand and créneau at a common moment — who they will
     * actually be working alongside, which is what someone reads their own
     * planning to find out. Keyed by poste id, empty list when they hold the
     * stand alone.
     *
     * <p>Read on the windows ({@link PosteAffectation#overlaps}): two segments
     * of one stand split by a mid-créneau closure never meet, and neither do
     * the two parts of a seat split on the day (ADR 0066) — whoever left at
     * 09:20 did not work beside their replacement, who works beside the rest
     * of the stand's crew.</p>
     *
     * <p>Static and public: the espace animateur reuses it from its own
     * package, and the rule is unit-tested on plain objects rather than
     * through the bytes of a generated PDF.</p>
     */
    public static Map<String, List<String>> teammatesByPoste(PlanningEvenement planning, String animateurId) {
        Map<String, List<PosteAffectation>> tenusParCellule = new LinkedHashMap<>();
        for (PosteAffectation poste : planning.getPostes()) {
            if (poste.getAnimateur() == null || poste.getCreneau() == null || poste.getStand() == null) {
                continue;
            }
            tenusParCellule
                    .computeIfAbsent(celluleKey(poste), ignored -> new ArrayList<>())
                    .add(poste);
        }
        Map<String, List<String>> parPoste = new LinkedHashMap<>();
        for (PosteAffectation poste : planning.getPostes()) {
            if (poste.getAnimateur() == null
                    || !animateurId.equals(poste.getAnimateur().getId())
                    || poste.getCreneau() == null
                    || poste.getStand() == null) {
                continue;
            }
            List<String> equipe = tenusParCellule.getOrDefault(celluleKey(poste), List.of()).stream()
                    .filter(autre -> !animateurId.equals(autre.getAnimateur().getId()) && poste.overlaps(autre))
                    .map(PosteAffectation::getAnimateur)
                    .distinct() // on the person, not the name: two homonyms are two teammates
                    .map(Animateur::nomAffiche)
                    .sorted(String.CASE_INSENSITIVE_ORDER)
                    .toList();
            parPoste.put(poste.getId(), new ArrayList<>(equipe));
        }
        return parPoste;
    }

    private static String celluleKey(PosteAffectation poste) {
        return poste.getStand().getId() + "@" + poste.getCreneau().getId();
    }

    /** The whole planning in one landscape PDF, for the organiser — see {@link GlobalPlanningPdf}. */
    public byte[] exportGlobalPdf(PlanningEvenement planning) {
        return pdfGlobal.construire(planning, provenance.courante());
    }

    /** The animateur's planning as an iCalendar feed — see {@link PlanningIcs}. */
    public String exportAnimateurIcs(PlanningEvenement planning, String animateurId) {
        return ics.exportAnimateurIcs(
                planning,
                animateurId,
                pauses.pausesAnimateur(planning, animateurId),
                provenance.publiee().edition(),
                provenance.alarmeVacationMinutes(),
                standsById(),
                findLostSeats(animateurId));
    }

    /**
     * One PDF per animateur, bundled in a single ZIP. Replaces the former
     * global PDF: the planning is always handed out person by person.
     */
    public byte[] exportAllPdfZip(PlanningEvenement planning) {
        return exportAllPdfZip(planning, FormatPlanning.DEFAUT);
    }

    /**
     * The same ZIP in the asked-for layout: the double-sided sheet is what a mass
     * print run wants, one page per person rather than five.
     */
    public byte[] exportAllPdfZip(PlanningEvenement planning, FormatPlanning format) {
        // One analysis for the whole roster: per animateur, it would walk every
        // seat of the plan again, once per person in the ZIP.
        Map<String, List<PauseAnalyzer.PauseAnimateurView>> parAnimateur = pauses.pausesByAnimateur(planning);
        Map<String, List<PauseAnalyzer.CoupureAnimateurView>> coupures = pauses.coupuresByAnimateur(planning);
        return buildZip(
                planning,
                List.of(new NamedFileBuilder(
                        ".pdf",
                        id -> exportAnimateurPdf(
                                planning,
                                id,
                                provenance.courante(),
                                parAnimateur.getOrDefault(id, List.of()),
                                coupures.getOrDefault(id, List.of()),
                                format))));
    }

    public byte[] exportAllIcsZip(PlanningEvenement planning) {
        Map<String, Stand> stands = standsById();
        Map<String, List<PauseAnalyzer.PauseAnimateurView>> parAnimateur = pauses.pausesByAnimateur(planning);
        return buildZip(
                planning,
                List.of(new NamedFileBuilder(
                        ".ics",
                        id -> ics.exportAnimateurIcs(
                                        planning,
                                        id,
                                        parAnimateur.getOrDefault(id, List.of()),
                                        provenance.courante().edition(),
                                        provenance.alarmeVacationMinutes(),
                                        stands,
                                        findLostSeats(id))
                                .getBytes(StandardCharsets.UTF_8))));
    }

    /**
     * Both the PDF and the ICS of every animateur, bundled in a single ZIP so
     * the whole planning can be handed out through one download.
     */
    public byte[] exportAllBundleZip(PlanningEvenement planning) {
        return exportAllBundleZip(planning, FormatPlanning.DEFAUT);
    }

    /** The same bundle, the PDFs in the asked-for layout. */
    public byte[] exportAllBundleZip(PlanningEvenement planning, FormatPlanning format) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(output)) {
            writeAllBundle(planning, format, zip, "");
        } catch (IOException e) {
            throw new RuntimeException("Unable to build ZIP export", e);
        }
        return output.toByteArray();
    }

    /**
     * Writes the bundle of {@link #exportAllBundleZip(PlanningEvenement, FormatPlanning)}
     * into a ZIP someone else holds, each entry under {@code prefix}: the
     * end-of-event archive carries these files in a folder of its own, and
     * writes them one at a time rather than holding a second ZIP in memory.
     */
    public void writeAllBundle(PlanningEvenement planning, FormatPlanning format, ZipOutputStream zip, String prefix)
            throws IOException {
        Map<String, List<PauseAnalyzer.PauseAnimateurView>> parAnimateur = pauses.pausesByAnimateur(planning);
        Map<String, List<PauseAnalyzer.CoupureAnimateurView>> coupures = pauses.coupuresByAnimateur(planning);
        Map<String, Stand> stands = standsById();
        writeEntries(
                planning,
                List.of(
                        new NamedFileBuilder(
                                ".pdf",
                                id -> exportAnimateurPdf(
                                        planning,
                                        id,
                                        provenance.courante(),
                                        parAnimateur.getOrDefault(id, List.of()),
                                        coupures.getOrDefault(id, List.of()),
                                        format)),
                        new NamedFileBuilder(
                                ".ics",
                                id -> ics.exportAnimateurIcs(
                                                planning,
                                                id,
                                                parAnimateur.getOrDefault(id, List.of()),
                                                provenance.courante().edition(),
                                                provenance.alarmeVacationMinutes(),
                                                stands,
                                                findLostSeats(id))
                                        .getBytes(StandardCharsets.UTF_8))),
                zip,
                prefix);
    }

    /** Bundles one or more files per animateur, named after the animateur, into a ZIP. */
    private byte[] buildZip(PlanningEvenement planning, List<NamedFileBuilder> fileBuilders) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(output)) {
            writeEntries(planning, fileBuilders, zip, "");
        } catch (IOException e) {
            throw new RuntimeException("Unable to build ZIP export", e);
        }
        return output.toByteArray();
    }

    private static void writeEntries(
            PlanningEvenement planning, List<NamedFileBuilder> fileBuilders, ZipOutputStream zip, String prefix)
            throws IOException {
        Set<String> usedFilenames = new LinkedHashSet<>();
        for (Animateur animateur : planning.getAnimateurs()) {
            String baseName = resolveAnimateurName(planning, animateur.getId()).replaceAll("[\\\\/\\r\\n\\\"]", "_");
            // A ZIP entry name holds 65 535 bytes at most, and nobody reads past a few dozen characters
            baseName = baseName.substring(0, Math.min(baseName.length(), MAX_ENTRY_BASE_NAME));
            for (NamedFileBuilder fileBuilder : fileBuilders) {
                String filename = baseName + fileBuilder.extension();
                int suffix = 2;
                while (!usedFilenames.add(filename)) {
                    filename = baseName + "-" + suffix + fileBuilder.extension();
                    suffix++;
                }
                zip.putNextEntry(new ZipEntry(prefix + filename));
                zip.write(fileBuilder.builder().build(animateur.getId()));
                zip.closeEntry();
            }
        }
    }

    private static final int MAX_ENTRY_BASE_NAME = 120;

    private record NamedFileBuilder(String extension, AnimateurFileBuilder builder) {}

    @FunctionalInterface
    private interface AnimateurFileBuilder {
        byte[] build(String animateurId);
    }

    /**
     * The name an administrator's download of one animateur's PDF is saved
     * under: the person and the édition, so that a folder of them — two years,
     * a hundred and fifty people — is searched by name. Nothing more than the
     * ZIP entries already carry: the administrator holds the roster anyway.
     */
    public String animateurPdfFileName(PlanningEvenement planning, String animateurId, FormatPlanning format) {
        String edition = provenance.courante().edition().nom();
        // A name with no Latin letter at all leaves nothing to read: the id still tells the files apart.
        String nom = resolveAnimateurName(planning, animateurId);
        if (asciiSlug(nom).isEmpty()) {
            nom = animateurId;
        }
        String affiche = edition == null || edition.isBlank() ? nom : nom + " " + edition;
        return planningFileName(affiche, "pdf", format);
    }

    /**
     * File name of an individual planning, one layout apart from the other:
     * {@code planning-Prenom-Nom.pdf} and {@code planning-Prenom-Nom-feuille.pdf}.
     * Somebody downloading both must end up with two files, not one overwriting
     * the other.
     */
    public static String planningFileName(String nomAffiche, String extension, FormatPlanning format) {
        String nom = planningFileName(nomAffiche, extension);
        return format == FormatPlanning.FEUILLE ? nom.replaceFirst("\\.(?=[^.]*$)", "-feuille.") : nom;
    }

    /**
     * File name of an individual planning: {@code planning-Prenom-Nom.pdf}.
     * Written here rather than in every resource — the admin who gets the PDF by
     * mail and the animateur who downloads it from their espace must read the
     * same name.
     */
    public static String planningFileName(String nomAffiche, String extension) {
        String sansAccroc = asciiSlug(nomAffiche);
        return "planning-" + (sansAccroc.isEmpty() ? "animateur" : sansAccroc) + "." + extension;
    }

    /**
     * The Latin letters and digits of a name, words joined by hyphens, accents removed
     * ({@code Éléonore} gives {@code Eleonore}): a file name travels in a header that only
     * carries ASCII, and the frontend reads it back from there. Empty when no such character remains.
     */
    public static String asciiSlug(String text) {
        String plain = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                // The letters Unicode does not build from a base and a mark.
                .replace("ł", "l")
                .replace("Ł", "L")
                .replace("ø", "o")
                .replace("Ø", "O")
                .replace("đ", "d")
                .replace("Đ", "D")
                .replace("ß", "ss")
                .replace("æ", "ae")
                .replace("Æ", "AE")
                .replace("œ", "oe")
                .replace("Œ", "OE");
        return trimHyphens(plain.replaceAll("[^A-Za-z0-9]+", "-"));
    }

    /** The text without its leading and trailing hyphens — a loop, where a regex anchored at the end backtracks. */
    static String trimHyphens(String text) {
        int start = 0;
        int end = text.length();
        while (start < end && text.charAt(start) == '-') {
            start++;
        }
        while (end > start && text.charAt(end - 1) == '-') {
            end--;
        }
        return text.substring(start, end);
    }

    public static String resolveAnimateurName(PlanningEvenement planning, String animateurId) {
        return planning.getAnimateurs().stream()
                .filter(animateur -> animateurId.equals(animateur.getId()))
                .findFirst()
                .map(Animateur::nomAffiche)
                .orElse(animateurId);
    }

    /** Chronological, then by stand — the order an animateur reads their day in. */
    static Comparator<PosteAffectation> byCreneauThenStand() {
        return Comparator.comparing(
                        (PosteAffectation poste) -> poste.getCreneau().getDate())
                .thenComparing(poste -> poste.getCreneau().getHeureDebut())
                .thenComparing(poste -> poste.getStand().getNom());
    }
}
