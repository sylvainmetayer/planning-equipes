package dev.sylvain.planning.service.scenario;

import dev.sylvain.planning.domain.ConsigneEdition;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.PrereglageConsigne;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.scenario.ScenarioBinder;
import dev.sylvain.planning.scenario.dto.EditionCibleDto;
import dev.sylvain.planning.scenario.dto.ScenarioDto;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.EditionContext;
import dev.sylvain.planning.service.consigne.ConsignePlages;
import dev.sylvain.planning.service.consigne.ConsigneRepository;
import dev.sylvain.planning.service.consigne.ConsigneService;
import dev.sylvain.planning.service.edition.EditionService;
import dev.sylvain.planning.service.journal.JournalActionService;
import dev.sylvain.planning.service.referentiel.GelReferentielService;
import dev.sylvain.planning.service.referentiel.GenerateurCreneaux;
import dev.sylvain.planning.service.referentiel.ReferenceDataService;
import dev.sylvain.planning.service.solve.WipeBackupService;
import dev.sylvain.planning.solver.ConstraintCatalog;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Importing a scenario into the referential: the order the sections are applied
 * in, and the edition they land in.
 *
 * <p>This used to live in {@code ReferenceDataResource}, which made the order
 * below a property of an HTTP endpoint. {@code ScenarioMcpTools} needed the
 * same order and could only get it by injecting the resource and reading
 * {@code Response.getStatus()} — the repository's only {@code mcp → api}
 * import, and a business rule reachable only through a transport type.</p>
 *
 * <p><b>The order is the rule.</b> Parameters first, because the découpage the
 * scenario may trigger has to run against the ones it pinned rather than
 * against whatever the database already held. Then the planning. Then
 * typologies, <em>after</em> the planning and never before: importing a
 * planning auto-derives an id-as-its-own-label entry for every typologie a
 * stand or an animateur references, and overwrites the label when it does — an
 * explicit {@code {id, label}} pair applied first would simply be erased. Then
 * the constraints. Then the consignes (ADR 0043), last of all: their openings
 * name stands and their added créneaux name créneaux, both of which must have
 * landed — with their final ids — before a consigne can point at them.</p>
 */
@ApplicationScoped
public class ScenarioImportService {

    private final ReferenceDataService referenceDataService;

    private final EditionService editionService;

    private final EditionContext editionContext;

    private final ConsigneRepository consigneRepository;

    private final ScenarioTargetIds identifiants;

    private final GelReferentielService gel;

    /** The account of the request: the author of the ajustements an import creates. */
    private final JournalActionService journal;

    private final WipeBackupService wipeBackup;

    private final GenerateurCreneaux generateur;

    @Inject
    public ScenarioImportService(
            ReferenceDataService referenceDataService,
            EditionService editionService,
            EditionContext editionContext,
            ConsigneRepository consigneRepository,
            ScenarioTargetIds identifiants,
            GelReferentielService gel,
            JournalActionService journal,
            WipeBackupService wipeBackup,
            GenerateurCreneaux generateur) {
        this.generateur = generateur;
        this.journal = journal;
        this.wipeBackup = wipeBackup;
        this.referenceDataService = referenceDataService;
        this.editionService = editionService;
        this.editionContext = editionContext;
        this.consigneRepository = consigneRepository;
        this.identifiants = identifiants;
        this.gel = gel;
    }

    /**
     * Imports one of the scenarios bundled under
     * {@code src/main/resources/scenarios}, by name.
     */
    public ScenarioImportOutcome importBundled(String name) {
        ScenarioDto scenario = ScenarioYamlReader.readBundledScenario(name);
        ScenarioImportOutcome outcome = importScenario(scenario, new Landing(false, null, null));
        List<String> avertissements = new ArrayList<>(outcome.avertissements());
        ScenarioDomainMapper.unknownRulesWarning(scenario.contraintes()).ifPresent(avertissements::add);
        return new ScenarioImportOutcome(
                outcome.editionId(), outcome.editionNom(), outcome.editionCreee(), avertissements);
    }

    /**
     * Imports a scenario the caller supplies as YAML text — a file uploaded
     * from somebody's machine, or the body of an MCP call. Throws
     * {@link BusinessError.Invalid} on a malformed or structurally invalid
     * document rather than importing part of it.
     */
    public ScenarioImportOutcome importYaml(String yamlContent) {
        ScenarioBinder.Bound bound = ScenarioYamlReader.parseScenarioTextWithWarnings(yamlContent);
        ScenarioImportOutcome outcome = importScenario(bound.scenario(), new Landing(false, null, null));
        List<String> avertissements = new ArrayList<>(bound.warnings());
        ScenarioDomainMapper.unknownRulesWarning(bound.scenario().contraintes()).ifPresent(avertissements::add);
        if (bound.scenario().plan() != null) {
            // Only a restore puts a plan back (ADR 0112): an import by hand would write seats and locks past the
            // checks every other plan write goes through. The section is said ignored, never dropped in silence.
            avertissements.add(PLAN_IGNORE);
        }
        return new ScenarioImportOutcome(
                outcome.editionId(), outcome.editionNom(), outcome.editionCreee(), avertissements);
    }

    /**
     * The import of a backup being restored (ADR 0112), by the same path as
     * any other: the restore has backed the edition up itself, so this import
     * does not. What an ordinary import drops, because no seat ties it to the
     * rest — a stand without a timeslot, a timeslot without a stand — comes
     * back here too, through the usual creation: a backup brings back the
     * whole edition it was taken of. The file's plan section is then put back
     * on it — here only: an ordinary import ignores that section.
     *
     * @param avant            the backup of the state this replaces, named in the answer
     * @param scenarioImported told once the referential is written, right before the plan is put back
     */
    public WipeBackupService.Restoration importForRestore(ScenarioDto scenario, Long avant, Runnable scenarioImported) {
        Landing landing = new Landing(true, avant, scenarioImported);
        importScenario(scenario, landing);
        if (landing.plan != null) {
            ScenarioDomainMapper.unknownRulesWarning(scenario.contraintes())
                    .ifPresent(landing.plan.avertissements()::add);
        }
        return landing.plan;
    }

    /** What an import is told of where it lands, and what it reports back besides its outcome. */
    private static final class Landing {
        /** A restore: it has backed the edition up itself, and brings back what no seat ties to the rest. */
        final boolean restore;

        final Long avant;
        final Runnable scenarioImported;
        final List<String> nonRecrees = new ArrayList<>();
        WipeBackupService.Restoration plan;

        Landing(boolean restore, Long avant, Runnable scenarioImported) {
            this.restore = restore;
            this.avant = avant;
            this.scenarioImported = scenarioImported;
        }
    }

    /** Said by an ordinary import of a file carrying a plan section. */
    static final String PLAN_IGNORE = "La section « plan: » du fichier (sièges et verrous) n'est pas appliquée par un"
            + " import : seule la restauration d'une sauvegarde avant vidage remet un planning. Le scénario est"
            + " importé sans planning.";

    /**
     * The import itself, identical whether the scenario came bundled or was
     * uploaded — the two callers differ only in where the bytes were read from.
     * It used to be written out twice, and the two copies had drifted: the
     * bundled path re-read the file once per optional section.
     *
     * <p>Refused while any family of the target edition is frozen, and before
     * the parameters — the first section written — so a refused import leaves
     * nothing behind (ADR 0052). Checked inside the target edition rather than
     * by an interceptor, since the file may name another edition than the
     * call's.</p>
     *
     * @param landing    whether this is the import of a restore, and where to
     *                   report what the plan section did
     */
    private ScenarioImportOutcome importScenario(ScenarioDto scenario, Landing landing) {
        // Built once before anything is written, so that a file the mapper
        // refuses is refused before its edition: section is acted upon.
        ScenarioYamlReader.fromDto(scenario, referenceDataService::getParametresLegaux, !landing.restore);
        return importIntoTarget(ScenarioYamlReader.edition(scenario), () -> {
            gel.refuseIfFrozen();
            // Before the first write, the parameters: the backup must hold the
            // edition as it was, and a failed one stops the import. It is
            // refused, like the import, while a solve holds this edition
            // (ADR 0084).
            if (!landing.restore) {
                wipeBackup.backUpBeforeImport();
            }
            // The ids of the file are its own; the ones of the edition are
            // decided here, inside it (ADR 0050).
            ScenarioDto remappe = ScenarioIdRemap.remap(scenario, identifiants.of());
            ScenarioYamlReader.ScenarioImporte importe =
                    ScenarioYamlReader.fromDto(remappe, referenceDataService::getParametresLegaux, !landing.restore);
            ScenarioYamlReader.ScenarioSections sections = importe.sections();
            // A file names no author: the ajustements it creates are the
            // importer's, like any other creation.
            String auteur = journal.nomAdmin();
            if (importe.planning().getContraintesAdHoc() != null) {
                importe.planning()
                        .getContraintesAdHoc()
                        .forEach(contrainte -> contrainte.setCreeParUtilisateurId(auteur));
            }
            sections.parametresLegaux().ifPresent(referenceDataService::updateParametresLegaux);
            sections.parametresQualite().ifPresent(referenceDataService::updateParametresQualite);
            referenceDataService.importFromPlanning(importe.planning());
            applyTypologies(sections);
            if (landing.restore) {
                // After the typologies: an unseated stand may offer one no
                // seated stand or animateur names, which only that section brings.
                landing.nonRecrees.addAll(recreateUnseated(remappe));
            }
            applyGabarits(sections);
            applyContraintes(sections);
            applyConsignes(sections);
            // Last, and for a restore only: the seats and locks name the referential, the grid and the
            // parameters just written.
            if (landing.restore && scenario.plan() != null) {
                landing.scenarioImported.run();
                landing.plan = wipeBackup.applyPlan(scenario, landing.avant, landing.nonRecrees);
            }
        });
    }

    /**
     * The stands and timeslots of the file the planning import dropped,
     * created again through the usual creation — it draws a stand a new id,
     * the database a timeslot's. A creation the referential refuses is
     * reported, not forced.
     */
    private List<String> recreateUnseated(ScenarioDto remappe) {
        ScenarioYamlReader.ReferenceScenario reference = ScenarioDomainMapper.reference(remappe);
        List<String> nonRecrees = new ArrayList<>();
        Set<String> grille = new HashSet<>();
        referenceDataService.listCreneaux().forEach(creneau -> grille.add(vacation(creneau)));
        for (Creneau creneau : reference.creneauxParId().values()) {
            if (grille.add(vacation(creneau))) {
                try {
                    referenceDataService.writeCreneau(creneau);
                } catch (BusinessError refus) {
                    nonRecrees.add("Créneau " + vacation(creneau) + " : " + refus.getMessage());
                }
            }
        }
        Set<String> stands = new HashSet<>();
        referenceDataService.listStands().forEach(stand -> stands.add(stand.getId()));
        for (Stand stand : reference.standsById().values()) {
            if (!stands.contains(stand.getId())) {
                try {
                    referenceDataService.writeStand(stand);
                } catch (BusinessError refus) {
                    nonRecrees.add("Stand " + stand.getId() + " : " + refus.getMessage());
                }
            }
        }
        return nonRecrees;
    }

    private static String vacation(Creneau creneau) {
        return creneau.getDate() + " " + creneau.getHeureDebut() + "-" + creneau.getHeureFin();
    }

    /**
     * An organiser imports into the edition it works in: a file whose
     * {@code edition:} section designates another one, or one to create, is
     * refused (400) rather than written outside the rights. An administrator
     * is not narrowed. Also asked of the import's preview, which would
     * otherwise name editions the caller cannot see.
     */
    public void refuseForeignTarget(Optional<EditionCibleDto> cibleDto) {
        if (cibleDto.isEmpty() || !editionContext.callerIsOrganiser()) {
            return;
        }
        // Never through findForImport: its ambiguity message would name editions
        // the caller cannot see. Only the current edition's own id or name passes.
        var courante = editionService.editionCourante();
        String id = cibleDto.get().id() == null ? "" : cibleDto.get().id().trim();
        String nom = cibleDto.get().nom() == null ? "" : cibleDto.get().nom().trim();
        String nomCourant = courante.getNom() == null ? "" : courante.getNom().trim();
        boolean current = id.isEmpty() ? nom.equalsIgnoreCase(nomCourant) : id.equals(courante.getId());
        if (!current) {
            throw new BusinessError.Invalid("L'import d'un organisateur se fait dans son édition courante : "
                    + "la section edition: du fichier en désigne une autre, ou une à créer.");
        }
    }

    /**
     * Runs {@code importAction} against the edition the scenario's optional
     * {@code edition:} section designates — created empty when missing, reused
     * otherwise — or plainly against the caller's current edition when the file
     * names none. The outcome always reports where the data landed (and whether
     * the edition was just created), because the operator's browser may be
     * sitting on a different edition than the one that was written.
     */
    private ScenarioImportOutcome importIntoTarget(Optional<EditionCibleDto> cibleDto, Runnable importAction) {
        refuseForeignTarget(cibleDto);
        try {
            if (cibleDto.isEmpty()) {
                importAction.run();
                return new ScenarioImportOutcome(null, null, null, List.of());
            }
            EditionService.ImportTarget target = editionService.resolveForImport(
                    cibleDto.get().id(), cibleDto.get().nom());
            editionContext.executeIn(target.edition().getId(), () -> {
                importAction.run();
                return null;
            });
            return new ScenarioImportOutcome(
                    target.edition().getId(), target.edition().getNom(), target.creee(), List.of());
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Import de scénario échoué", e);
        }
    }

    /**
     * The file's own templates ({@code gabarits:}), when it names them, replace the ones the
     * planning import recognised from its créneaux; absent, the recognised ones
     * stand — the screen and the file then describe the same edition.
     */
    private void applyGabarits(ScenarioYamlReader.ScenarioSections sections) {
        sections.gabarits().ifPresent(section -> generateur.importer(section.gabarits(), section.calendrier()));
    }

    /**
     * Applies the scenario's optional {@code typologies:} section, if any,
     * <b>after</b> the planning itself has been imported: see this class's
     * javadoc for why the order is not negotiable.
     */
    private void applyTypologies(ScenarioYamlReader.ScenarioSections sections) {
        sections.typologies().forEach(referenceDataService::importTypologie);
    }

    /**
     * Applies the scenario's {@code contraintes:} section to the target
     * edition: which rules are switched off, and what weight the others carry.
     *
     * <p>The section is applied <b>wholesale</b> over the whole catalogue, not
     * merged: a scenario that pins its tuning describes the problem it was
     * verified against, so a rule it names in neither list goes back to the
     * catalogue's own state, at its configured weight. Merging would leave the
     * importing edition's own leftovers in place, and the "same" scenario would
     * keep solving a different problem depending on where it landed — the very
     * hole this section closes.</p>
     *
     * <p>"Back to the catalogue's own state" rather than "back to active":
     * since a rule can ship switched off (issue #595), re-enabling everything a
     * file does not mention would turn on, on every import, precisely the rule
     * the deployment decided not to enforce.</p>
     */
    private void applyContraintes(ScenarioYamlReader.ScenarioSections sections) {
        sections.contraintes().ifPresent(contraintes -> {
            for (ConstraintCatalog.ConstraintDefinition definition : ConstraintCatalog.definitions()) {
                boolean actif;
                if (contraintes.desactivees().contains(definition.name())) {
                    actif = false;
                } else if (contraintes.activees().contains(definition.name())) {
                    actif = true;
                } else {
                    actif = definition.activeByDefault();
                }
                referenceDataService.setContrainteActive(definition.name(), actif);
                referenceDataService.setConstraintWeight(
                        definition.name(), contraintes.poids().get(definition.name()));
                if (definition.niveauReglable()) {
                    referenceDataService.setNiveauObligatoire(
                            definition.name(), contraintes.obligatoires().get(definition.name()));
                }
            }
        });
    }

    /**
     * Applies the two consigne sections (ADR 0043), each replacing the
     * edition's own when present and leaving it alone when absent — the rule
     * of every other referential the file carries.
     *
     * <p>Written through the repository, never through
     * {@code ConsigneService.poser}: that gesture refuses a date already
     * worked, and adds to the grid the créneaux its openings need. A file may
     * legitimately carry a consigne on a past date — the statistics of a day
     * are what was actually done — and the créneaux it added are in the
     * {@code creneaux:} section already, so they have just been written with
     * the rest of the grid. What is left to do is to tie them back: the file
     * names them by day and hours, the grid now knows them by id.</p>
     *
     * <p>One exception to « already written »: the planning import keeps the
     * créneaux a stand opens on, and a créneau a consigne added belongs to
     * nobody's usual hours (ADR 0043) — a stand is open on it only through
     * the consigne. Such a créneau reaches the grid without a seat and is
     * dropped on the way, so it is created here, the way the consigne created
     * it the first time.</p>
     */
    private void applyConsignes(ScenarioYamlReader.ScenarioSections sections) {
        sections.prereglagesConsigne().ifPresent(this::replacePrereglages);
        sections.consignes().ifPresentOrElse(this::replaceConsignes, this::relayConsignes);
    }

    private void replacePrereglages(List<PrereglageConsigne> prereglages) {
        for (PrereglageConsigne existant : consigneRepository.listPrereglages()) {
            consigneRepository.deletePrereglage(existant.id());
        }
        for (PrereglageConsigne prereglage : prereglages) {
            consigneRepository.savePrereglage(prereglage.id() != null ? prereglage : withGeneratedId(prereglage));
        }
    }

    /**
     * Replaces the edition's consignes by the file's, creating the timeslots
     * they added that the grid does not hold yet — each one once, however
     * many consignes name it.
     */
    private void replaceConsignes(List<ScenarioYamlReader.ConsigneScenario> consignes) {
        for (var existante : consigneRepository.list()) {
            consigneRepository.delete(existante.date());
        }
        Map<ConsigneService.VacationRef, Long> idsParCle = new HashMap<>();
        for (Creneau creneau : referenceDataService.listCreneaux()) {
            idsParCle.put(
                    new ConsigneService.VacationRef(creneau.getDate(), creneau.getHeureDebut(), creneau.getHeureFin()),
                    creneau.getId());
        }
        List<Stand> stands = referenceDataService.listStands();
        for (ScenarioYamlReader.ConsigneScenario entree : consignes) {
            List<Long> ids = new ArrayList<>();
            for (ConsigneService.VacationRef cle : entree.creneauxAjoutes()) {
                ids.add(idsParCle.computeIfAbsent(cle, this::createCreneau));
            }
            ConsigneEdition posee = entree.consigne().withCreneauxAjoutes(ids);
            // A file carries the consigne, never its plages: they are laid again on the stands it imported.
            // Read after the créneaux above are created: the closures over them need their hours.
            consigneRepository.save(posee, ConsignePlages.of(stands, posee, referenceDataService.listCreneaux()));
        }
    }

    /**
     * A file without a consignes section keeps the edition's, but its stands came in without the plages
     * those consignes had written: they are laid again on the stands as imported.
     */
    private void relayConsignes() {
        List<Stand> stands = referenceDataService.listStands();
        List<Creneau> grille = referenceDataService.listCreneaux();
        for (ConsigneEdition consigne : consigneRepository.list()) {
            consigneRepository.replacePlages(consigne.date(), ConsignePlages.of(stands, consigne, grille));
        }
    }

    private Long createCreneau(ConsigneService.VacationRef cle) {
        return referenceDataService
                .writeCreneau(new Creneau(null, 0, cle.date(), cle.heureDebut(), cle.heureFin()))
                .creneau()
                .getId();
    }

    /** A preset written by hand carries no id; the screen would have drawn one, so does the import. */
    private static PrereglageConsigne withGeneratedId(PrereglageConsigne prereglage) {
        return new PrereglageConsigne(
                UUID.randomUUID().toString(),
                prereglage.nom(),
                prereglage.fermetureDebut(),
                prereglage.fermetureFin(),
                prereglage.motif(),
                prereglage.fenetres(),
                prereglage.creeLe(),
                prereglage.modifieLe(),
                prereglage.repas());
    }

    /**
     * Where a scenario landed.
     *
     * @param editionId    the edition the scenario named, or {@code null} when it named none and the data
     *                     landed in the caller's current edition
     * @param editionNom   the name of that edition, {@code null} for the same reason
     * @param editionCreee the edition did not exist and this import created it; {@code null} when the
     *                     scenario named no edition
     * @param avertissements what the conversion of an older file format could not carry over, one
     *                     sentence each; empty when nothing was dropped
     */
    public record ScenarioImportOutcome(
            String editionId, String editionNom, Boolean editionCreee, List<String> avertissements) {}

    /**
     * What an import of {@code scenario} would do to the stands and animateurs
     * of the edition it designates, nothing written: the figures of the
     * confirmation, read the way the import reads them — the file's ids turned
     * into the edition's by the same remap, no id drawn from a counter, and the
     * stands kept those a seat names. An edition the file would create holds
     * nothing yet, so everything in it is new.
     */
    public ImportPreview preview(ScenarioDto scenario) {
        Optional<EditionCibleDto> cible = ScenarioYamlReader.edition(scenario);
        if (cible.isEmpty()) {
            return previewHere(scenario);
        }
        return editionService
                .findForImport(cible.get().id(), cible.get().nom())
                .map(edition -> editionContext.executeIn(edition.getId(), () -> previewHere(scenario)))
                .orElseGet(() -> previewAgainst(scenario, ScenarioTargetIds.emptyPreview(), List.of(), Set.of()));
    }

    private ImportPreview previewHere(ScenarioDto scenario) {
        Set<String> animateurs = new HashSet<>();
        referenceDataService.listAnimateurs().forEach(animateur -> animateurs.add(animateur.getId()));
        return previewAgainst(scenario, identifiants.preview(), referenceDataService.listStands(), animateurs);
    }

    private ImportPreview previewAgainst(
            ScenarioDto scenario, ScenarioIdRemap.Edition edition, List<Stand> stands, Set<String> animateurs) {
        var planning = ScenarioYamlReader.fromDto(
                        ScenarioIdRemap.remap(scenario, edition), referenceDataService::getParametresLegaux)
                .planning();
        Set<String> standsFichier = new HashSet<>();
        if (planning.getPostes() != null) {
            planning.getPostes().stream()
                    .filter(poste -> poste.getStand() != null)
                    .forEach(poste -> standsFichier.add(poste.getStand().getId()));
        }
        Set<String> animateursFichier = new HashSet<>();
        if (planning.getAnimateurs() != null) {
            planning.getAnimateurs().forEach(animateur -> animateursFichier.add(animateur.getId()));
        }
        Set<String> standsExistants = new HashSet<>();
        List<String> standsSupprimes = new ArrayList<>();
        for (Stand stand : stands) {
            standsExistants.add(stand.getId());
            if (!standsFichier.contains(stand.getId())) {
                standsSupprimes.add(
                        stand.getNom() == null || stand.getNom().isBlank() ? stand.getId() : stand.getNom());
            }
        }
        List<String> animateursSupprimes = animateurs.stream()
                .filter(id -> !animateursFichier.contains(id))
                .sorted()
                .toList();
        return new ImportPreview(
                standsFichier.size(),
                (int) standsFichier.stream()
                        .filter(id -> !standsExistants.contains(id))
                        .count(),
                standsSupprimes.stream().sorted().toList(),
                animateursFichier.size(),
                (int) animateursFichier.stream()
                        .filter(id -> !animateurs.contains(id))
                        .count(),
                animateursSupprimes);
    }

    /**
     * What the file brings to its target edition, read before the import: how
     * many stands and animateurs it carries, how many are new, and the ones
     * the import deletes — stands by name, animateurs by id only, since the
     * answer reaches the browser.
     */
    public record ImportPreview(
            int stands,
            int standsNouveaux,
            List<String> standsSupprimes,
            int animateurs,
            int animateursNouveaux,
            List<String> animateursSupprimes) {}
}
