package dev.sylvain.planning.service.scenario;

import dev.sylvain.planning.domain.Animateur;
import dev.sylvain.planning.domain.ConsigneEdition;
import dev.sylvain.planning.domain.ContrainteAdHoc;
import dev.sylvain.planning.domain.Creneau;
import dev.sylvain.planning.domain.Emplacement;
import dev.sylvain.planning.domain.FenetreHoraire;
import dev.sylvain.planning.domain.FenetreRepas;
import dev.sylvain.planning.domain.Gabarit;
import dev.sylvain.planning.domain.HorairesRecurrents;
import dev.sylvain.planning.domain.ModeHoraire;
import dev.sylvain.planning.domain.NiveauCompetence;
import dev.sylvain.planning.domain.NiveauEffort;
import dev.sylvain.planning.domain.ParametresLegaux;
import dev.sylvain.planning.domain.ParametresQualite;
import dev.sylvain.planning.domain.PlageStand;
import dev.sylvain.planning.domain.PlanningEvenement;
import dev.sylvain.planning.domain.PosteAffectation;
import dev.sylvain.planning.domain.PrereglageConsigne;
import dev.sylvain.planning.domain.Stand;
import dev.sylvain.planning.domain.TypeContrainteAdHoc;
import dev.sylvain.planning.domain.TypeJoursHoraire;
import dev.sylvain.planning.domain.VacationType;
import dev.sylvain.planning.scenario.dto.AnimateurDto;
import dev.sylvain.planning.scenario.dto.ConsigneDto;
import dev.sylvain.planning.scenario.dto.ContrainteAdHocDto;
import dev.sylvain.planning.scenario.dto.ContraintesDto;
import dev.sylvain.planning.scenario.dto.CreneauAjouteDto;
import dev.sylvain.planning.scenario.dto.CreneauDto;
import dev.sylvain.planning.scenario.dto.EditionCibleDto;
import dev.sylvain.planning.scenario.dto.EmplacementDto;
import dev.sylvain.planning.scenario.dto.FenetreConsigneDto;
import dev.sylvain.planning.scenario.dto.FenetreHoraireDto;
import dev.sylvain.planning.scenario.dto.GabaritDto;
import dev.sylvain.planning.scenario.dto.HoraireStandDto;
import dev.sylvain.planning.scenario.dto.OuvertureConsigneDto;
import dev.sylvain.planning.scenario.dto.ParametresLegauxDto;
import dev.sylvain.planning.scenario.dto.ParametresQualiteDto;
import dev.sylvain.planning.scenario.dto.PlageStandDto;
import dev.sylvain.planning.scenario.dto.PosteDto;
import dev.sylvain.planning.scenario.dto.PrereglageConsigneDto;
import dev.sylvain.planning.scenario.dto.RepasConsigneDto;
import dev.sylvain.planning.scenario.dto.ScenarioDto;
import dev.sylvain.planning.scenario.dto.StandDto;
import dev.sylvain.planning.scenario.dto.TypologieDto;
import dev.sylvain.planning.service.BusinessError;
import dev.sylvain.planning.service.consigne.ConsigneService;
import dev.sylvain.planning.service.referentiel.AnimateurService;
import dev.sylvain.planning.service.referentiel.HoraireStandResolver;
import dev.sylvain.planning.service.referentiel.JourneesTypesMaterialisation;
import dev.sylvain.planning.service.referentiel.TypologieItem;
import dev.sylvain.planning.service.scenario.ScenarioYamlReader.ConsigneScenario;
import dev.sylvain.planning.service.scenario.ScenarioYamlReader.ContraintesScenario;
import dev.sylvain.planning.service.scenario.ScenarioYamlReader.ReferenceScenario;
import dev.sylvain.planning.service.scenario.ScenarioYamlReader.ScenarioSections;
import dev.sylvain.planning.service.solve.ProblemBuilder;
import dev.sylvain.planning.solver.ConstraintCatalog;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * From the file's shape to the domain: a {@link ScenarioDto}, bound by
 * {@code ScenarioBinder}, becomes the referential, the planning and the
 * optional sections the import applies.
 *
 * <p>This is the second half of issue #392's A2. The reader used to walk a
 * {@code Map<String, Object>} by hand — 590 lines of casts, each one a place
 * where the file could say something the code did not expect and get a
 * {@code ClassCastException} for an answer. Types are the binder's business
 * now, and it names the path of what it refuses; what is left here is the
 * <b>meaning</b>: which section is required, which absent value means
 * "until closing time", which id a constraint points at, and the twenty-odd
 * refusals a screen shows as written.</p>
 *
 * <p>Two things this mapping does <em>not</em> do, deliberately. It does not
 * run bean validation — {@code ScenarioValidator} does, on the same DTO, and
 * an import that refused what the validator accepts would make the Validateur
 * screen a liar. And it keeps the reader's leniencies where a stricter rule
 * would refuse files the application itself produced: an id written as a
 * number, a section that no longer exists, a window with no end.</p>
 */
final class ScenarioDomainMapper {

    private ScenarioDomainMapper() {}

    /* ------------------------------ planning ------------------------------ */

    /**
     * The whole problem a file describes, seats included — generated from
     * stands × créneaux when the file lists none, taken as written otherwise.
     *
     * <p>Nominal, deliberately: the {@code consignes:} section is read by
     * {@link #sections} for the import and never applied to the seats built
     * here. A consigne's plages are written on the stands when the file is
     * imported (ADR 0125) and never travel in the file; a scenario solved
     * straight from its file is solved on its nominal grid.</p>
     */
    static PlanningEvenement planning(ScenarioDto scenario, Supplier<ParametresLegaux> parametresLegauxParDefaut) {
        ReferenceScenario reference = reference(scenario);

        HoraireStandResolver.apply(
                reference.standsById().values(), reference.creneauxParId().values());

        List<PosteAffectation> postes = scenario.postes() == null
                ? ProblemBuilder.buildPostes(
                        new ArrayList<>(reference.standsById().values()),
                        new ArrayList<>(reference.creneauxParId().values()))
                : postes(scenario.postes(), reference);

        // Exactly the file's own ad hoc constraints, and nothing else: a
        // scenario describes the whole problem, and re-importing it must not
        // merge somebody else's. A file carrying no section carries none.
        // (It used to fall back on the database's — the *current* edition's —
        // which leaked one edition's exceptions into another.)
        List<ContrainteAdHoc> contraintesAdHoc = scenario.contraintesAdHoc() == null
                ? new ArrayList<>()
                : contraintesAdHoc(scenario.contraintesAdHoc(), reference);
        PlanningEvenement evenement =
                new PlanningEvenement(reference.dateDebut(), reference.animateurs(), postes, contraintesAdHoc);
        evenement.setParametresLegaux(
                List.of(parametresLegaux(scenario.parametresLegaux()).orElseGet(parametresLegauxParDefaut)));
        // The meal windows the file declares, not the ones the database holds:
        // a scenario's vacations are laid out around its own windows, so it has
        // to be judged on the same ones. Reading them from the edition instead
        // scored a grid against another set — on festival-realiste-canicule, an
        // evening window deliberately placed at 17:00-18:00 (inert, it falls in
        // the gap) was scored as 19:00-21:00, in the middle of the evening
        // block, which no assignment could satisfy. A file that declares
        // nothing inherits the defaults, exactly like an edition that never
        // configured them.
        evenement.setFenetresRepas(FenetreRepas.withPlacement(
                FenetreRepas.from(parametresLegaux(scenario.parametresLegaux()).orElseGet(parametresLegauxParDefaut)),
                parametresQualite(scenario.parametresQualite())
                        .orElseGet(ParametresQualite::new)
                        .placementRepas()));
        // Same reasoning as the ad hoc constraints above, for the dosage: a file
        // that pins its weights describes the problem it was verified against,
        // and solving it must apply them whether or not it was ever imported.
        evenement.setPonderationsScenario(contraintes(scenario.contraintes())
                .map(ContraintesScenario::poids)
                .orElse(null));
        evenement.setNiveauxScenario(contraintes(scenario.contraintes())
                .map(ContraintesScenario::obligatoires)
                .orElse(null));
        return evenement;
    }

    private static List<PosteAffectation> postes(List<PosteDto> postesDto, ReferenceScenario reference) {
        List<PosteAffectation> postes = new ArrayList<>();
        for (PosteDto posteDto : postesDto) {
            Stand stand = reference.standsById().get(posteDto.standId());
            Creneau creneau = reference.creneauxParId().get(posteDto.creneauId());
            // A seat naming what the file does not define: a reference broken, often by a cut file.
            if (stand == null || creneau == null) {
                throw new BusinessError.Invalid("Le siège " + posteDto.id() + " cite "
                        + (stand == null
                                ? "le stand « " + posteDto.standId() + " »"
                                : "le créneau « " + posteDto.creneauId() + " »")
                        + ", absent du scénario.");
            }

            PosteAffectation poste = new PosteAffectation(posteDto.id(), stand, creneau);
            // Mirrors what buildPostes does: a hand-authored seat can still name
            // a timeslot the stand is only partially open for, through an
            // closing or opening plage, so its effective window
            // is narrowed the same way instead of taking the whole opening span.
            List<int[]> segments = creneau.segmentsOuvertsMinutes(stand);
            if (segments.size() == 1) {
                int[] segment = segments.get(0);
                boolean creneauEntierOuvert = segment[0] == 0 && segment[1] == creneau.getDureeMinutes();
                if (!creneauEntierOuvert) {
                    poste.setHeureDebutEffective(ProblemBuilder.shift(creneau.getHeureDebut(), segment[0]));
                    poste.setHeureFinEffective(ProblemBuilder.shift(creneau.getHeureDebut(), segment[1]));
                }
            }
            postes.add(poste);
        }
        return postes;
    }

    /* ---------------------------- referential ----------------------------- */

    /** {@code creneaux}/{@code stands}/{@code animateurs} sections, cross-linked. */
    static ReferenceScenario reference(ScenarioDto scenario) {
        // The créneaux carry a historical text id (used only to tie postes and
        // créneaux together), replaced here by a synthetic numeric id; jour is
        // recomputed (see Creneau.assignerJours), the value from the file is ignored.
        Map<String, Creneau> creneauxParId = new HashMap<>();
        long compteurCreneauId = 1;
        for (CreneauDto creneauDto : required(scenario.creneaux(), "creneaux")) {
            Creneau creneau = new Creneau(
                    compteurCreneauId++,
                    0,
                    required(creneauDto.date(), "creneaux.date"),
                    required(creneauDto.heureDebut(), "creneaux.heureDebut"),
                    required(creneauDto.heureFin(), "creneaux.heureFin"));
            creneauxParId.put(creneauDto.id(), creneau);
        }
        Creneau.assignerJours(creneauxParId.values());

        Map<String, Emplacement> emplacementsParId = new HashMap<>();
        Map<String, String> codesVus = new HashMap<>();
        if (scenario.emplacements() != null) {
            for (EmplacementDto dto : scenario.emplacements()) {
                Emplacement emplacement = new Emplacement(dto.id(), dto.nom(), dto.latitude(), dto.longitude());
                emplacement.setCode(dto.code());
                refuseDuplicateCode(codesVus, "emplacements", dto.code(), dto.id());
                emplacementsParId.put(dto.id(), emplacement);
            }
        }

        codesVus.clear();
        Map<String, Stand> standsParId = new HashMap<>();
        List<StandDto> standsDto = required(scenario.stands(), "stands");
        for (int i = 0; i < standsDto.size(); i++) {
            Stand stand = stand(standsDto.get(i), i, emplacementsParId);
            refuseDuplicateCode(codesVus, "stands", stand.getCode(), stand.getId());
            standsParId.put(stand.getId(), stand);
        }
        // A file that has days unfolds each stand's model on those of them the stand carries no plage
        // on (ADR 0104), as a model sent to a dated edition is: otherwise the rules of a hand-written
        // file would be kept and never read. A file the application exported already carries them.
        Set<LocalDate> jours = HorairesRecurrents.datesConcernees(creneauxParId.values());
        for (Stand stand : standsParId.values()) {
            stand.setPlages(new ArrayList<>(HorairesRecurrents.expand(stand.getHoraires(), stand.getPlages(), jours)));
        }

        List<Animateur> animateurs = required(scenario.animateurs(), "animateurs").stream()
                .map(ScenarioDomainMapper::animateur)
                .collect(Collectors.toCollection(ArrayList::new));
        // A scenario carries its own typologie referential, so the polyvalent typologie
        // comes from the file itself — the database one may not be loaded yet (or
        // may describe a different event entirely).
        String typologiePolyvalent = typologies(scenario.typologies()).stream()
                .filter(TypologieItem::polyvalent)
                .map(TypologieItem::id)
                .findFirst()
                .orElse(null);
        animateurs.forEach(animateur -> animateur.applyPolyvalentTypologie(typologiePolyvalent));

        LocalDate dateDebut = required(required(scenario.festival(), "festival").dateDebut(), "festival.dateDebut");
        return new ReferenceScenario(dateDebut, creneauxParId, standsParId, animateurs);
    }

    /**
     * Two rows of one referential sharing a {@code code} would fail on the unique index (one per
     * edition) at the import or the restore, as an SQL error: refused here instead, by name.
     * A missing code is not a clash, the database generates one.
     */
    private static void refuseDuplicateCode(Map<String, String> seen, String section, String code, String id) {
        if (code == null || code.isBlank()) {
            return;
        }
        // As stored: the unique index is on the trimmed code, so « ST1 » and « ST1 » followed by a blank clash.
        String first = seen.putIfAbsent(code.trim(), id);
        if (first != null) {
            throw new BusinessError.Invalid("Section " + section + " : le code « " + code
                    + " » est donné à deux lignes (id " + first + " et id " + id + ") ; un code est unique.");
        }
    }

    private static Stand stand(StandDto dto, int index, Map<String, Emplacement> emplacementsParId) {
        if (dto.typologiesProposees() == null || dto.typologiesProposees().isEmpty()) {
            // Same rule as StandValidator (issue #343), said in the file's terms.
            throw new BusinessError.Invalid("stands[" + index + "] (id " + dto.id()
                    + ") : aucune typologie proposée, un stand est toujours rattaché à au moins une typologie");
        }
        Stand stand = new Stand(
                dto.id(),
                dto.nom(),
                new HashSet<>(dto.typologiesProposees()),
                required(dto.effectifMin(), "stands.effectifMin"),
                required(dto.effectifMax(), "stands.effectifMax"),
                Boolean.TRUE.equals(dto.reserveMajeurs()),
                Boolean.TRUE.equals(dto.premium()));
        stand.setCode(dto.code());
        stand.setNiveauEffort(dto.niveauEffort() == null ? NiveauEffort.NORMAL : dto.niveauEffort());
        if (dto.emplacementId() != null) {
            stand.setEmplacement(emplacementsParId.get(dto.emplacementId()));
        }
        if (dto.plages() != null) {
            stand.setPlages(dto.plages().stream()
                    .map(ScenarioDomainMapper::plage)
                    .collect(Collectors.toCollection(ArrayList::new)));
        }
        if (dto.horaires() != null) {
            stand.setHoraires(
                    dto.horaires().stream().map(ScenarioDomainMapper::regle).toList());
        }
        return stand;
    }

    private static PlageStand plage(PlageStandDto plage) {
        PlageStand converted = new PlageStand(
                null,
                plage.mode(),
                required(plage.date(), "stands.plages.date"),
                required(plage.heureDebut(), "stands.plages.heureDebut"),
                plage.heureFin(),
                plage.motif(),
                plage.mode() == ModeHoraire.OUVERTURE ? plage.effectif() : null);
        converted.setDepliee(Boolean.TRUE.equals(plage.depliee()));
        return converted;
    }

    /**
     * One rule of a stand's model. The day selector is flattened on the rule: {@code jours} absent
     * reads as {@link TypeJoursHoraire#TOUS}, and a window without {@code heureFin} runs « until
     * closing time ». Only a stand without timeslot keeps one: a file that has some is unfolded by
     * the conversion of its version.
     */
    private static HorairesRecurrents.Regle regle(HoraireStandDto dto) {
        if (dto.mode() == null) {
            throw new BusinessError.Invalid("Champ manquant: stands.horaires.mode (OUVERTURE ou FERMETURE)");
        }
        if (dto.fenetres() == null || dto.fenetres().isEmpty()) {
            throw new BusinessError.Invalid("Champ manquant: stands.horaires.fenetres (au moins une fenêtre)");
        }
        List<FenetreHoraire> fenetres = new ArrayList<>();
        for (FenetreHoraireDto fenetre : dto.fenetres()) {
            if (fenetre.heureDebut() == null) {
                throw new BusinessError.Invalid("Champ manquant: stands.horaires.fenetres.heureDebut");
            }
            fenetres.add(new FenetreHoraire(fenetre.heureDebut(), fenetre.heureFin(), fenetre.effectif()));
        }
        return new HorairesRecurrents.Regle(
                dto.mode(),
                dto.jours() == null ? TypeJoursHoraire.TOUS : dto.jours(),
                dto.joursSemaine() == null ? null : new TreeSet<DayOfWeek>(dto.joursSemaine()),
                dto.dateDebut(),
                dto.dateFin(),
                dto.dates() == null ? null : new TreeSet<LocalDate>(dto.dates()),
                fenetres,
                dto.motif());
    }

    private static Animateur animateur(AnimateurDto dto) {
        Animateur animateur = new Animateur(
                dto.id(),
                requiredName(dto.prenom(), "animateurs.prenom"),
                requiredName(dto.nom(), "animateurs.nom"),
                required(dto.dateNaissance(), "animateurs.dateNaissance"),
                Boolean.TRUE.equals(dto.manager()));
        animateur.setEmail(dto.email());
        AnimateurService.requirePhoneFits(dto.telephone(), "animateurs.telephone");
        animateur.setTelephone(dto.telephone());
        AnimateurService.requireCompetenceLevels(dto.competences(), "animateurs.competences");
        Map<String, NiveauCompetence> competences = new HashMap<>();
        if (dto.competences() != null) {
            competences.putAll(dto.competences());
        }
        animateur.setCompetences(competences);
        // Days off are an opt-out: available unless listed.
        animateur.setJoursIndisponibles(
                dto.joursIndisponibles() == null ? new HashSet<>() : new HashSet<>(dto.joursIndisponibles()));
        animateur.setSouhaits(dto.souhaits() == null ? new HashSet<>() : new HashSet<>(dto.souhaits()));
        return animateur;
    }

    /**
     * {@code contraintesAdHoc:}, resolving the file's own animateur, stand and
     * créneau ids against the sections already mapped.
     *
     * <p>The créneau reference goes through {@code creneauxParId}: a
     * scenario's créneaux carry a text id in the file and get a synthetic
     * numeric one here (then a fresh database one on import, remapped by
     * {@code ReferenceDataImportRepository}). Resolving it any later would
     * leave the constraint pointing at nothing.</p>
     */
    private static List<ContrainteAdHoc> contraintesAdHoc(List<ContrainteAdHocDto> dtos, ReferenceScenario reference) {
        return dtos.stream()
                .map(dto -> contrainteAdHoc(dto, reference))
                .collect(Collectors.toCollection(ArrayList::new));
    }

    private static ContrainteAdHoc contrainteAdHoc(ContrainteAdHocDto dto, ReferenceScenario reference) {
        String id = dto.id();
        if (id == null || id.isBlank()) {
            throw new BusinessError.Invalid("Chaque contrainte ad hoc doit porter un id non vide.");
        }
        if (dto.type() == null) {
            // The column is NOT NULL: letting it through would fail in SQL,
            // after the parameter sections were already written.
            throw new BusinessError.Invalid("La contrainte ad hoc " + id + " ne dit pas son type ("
                    + String.join(
                            ", ",
                            Arrays.stream(TypeContrainteAdHoc.values())
                                    .map(Enum::name)
                                    .toList())
                    + ").");
        }
        ContrainteAdHoc contrainte = new ContrainteAdHoc(id, dto.type());
        if (dto.animateurs() != null) {
            for (String animateurId : dto.animateurs()) {
                contrainte
                        .getAnimateursConcernes()
                        .add(reference.animateurs().stream()
                                .filter(animateur -> animateur.getId().equals(animateurId))
                                .findFirst()
                                .orElseThrow(() -> new BusinessError.Invalid("La contrainte ad hoc " + id
                                        + " vise l'animateur " + animateurId + ", absent du scénario.")));
            }
        }
        if (dto.creneauId() != null) {
            Creneau creneau = reference.creneauxParId().get(dto.creneauId());
            if (creneau == null) {
                throw new BusinessError.Invalid(
                        "La contrainte ad hoc " + id + " vise le créneau " + dto.creneauId() + ", absent du scénario.");
            }
            contrainte.setCreneau(creneau);
        }
        if (dto.standId() != null) {
            Stand stand = reference.standsById().get(dto.standId());
            if (stand == null) {
                throw new BusinessError.Invalid(
                        "La contrainte ad hoc " + id + " vise le stand " + dto.standId() + ", absent du scénario.");
            }
            contrainte.setStand(stand);
        }
        contrainte.setRaison(dto.raison());
        return contrainte;
    }

    /* ------------------------------ sections ------------------------------ */

    /** The optional sections a file pins, without building its planning. */
    static ScenarioSections sections(ScenarioDto scenario) {
        return new ScenarioSections(
                parametresLegaux(scenario.parametresLegaux()),
                parametresQualite(scenario.parametresQualite()),
                typologies(scenario.typologies()),
                edition(scenario),
                contraintes(scenario.contraintes()),
                gabarits(scenario.gabarits()),
                prereglagesConsigne(scenario.prereglagesConsigne(), coupureRepasMinutes(scenario)),
                consignes(scenario));
    }

    /* ------------------------------ consignes ------------------------------ */

    /**
     * The {@code consignes:} section (ADR 0043), checked against the rest of
     * the file the way the Consignes screen checks a request against the
     * edition: a band that starts, a motif, one line per date, a date the
     * grid has créneaux on, openings naming stands of the file, added créneaux
     * naming créneaux of the file, and a reason as soon as the meal windows
     * are restated. The ids of the added créneaux are left empty here — the
     * file has none — and travel beside the consigne as day-and-hours keys.
     * An end written {@code 00:00} lands as an open end, as on the screen.
     */
    static Optional<List<ConsigneScenario>> consignes(ScenarioDto scenario) {
        List<ConsigneDto> dtos = scenario.consignes();
        if (dtos == null) {
            return Optional.empty();
        }
        int coupureMinutes = coupureRepasMinutes(scenario);
        Set<String> standsDuFichier = required(scenario.stands(), "stands").stream()
                .map(StandDto::id)
                .collect(Collectors.toCollection(HashSet::new));
        Set<ConsigneService.VacationRef> creneauxDuFichier = new HashSet<>();
        Set<LocalDate> joursGrille = new HashSet<>();
        for (CreneauDto creneau : required(scenario.creneaux(), "creneaux")) {
            creneauxDuFichier.add(
                    new ConsigneService.VacationRef(creneau.date(), creneau.heureDebut(), creneau.heureFin()));
            joursGrille.add(creneau.date());
        }
        List<ConsigneScenario> consignes = new ArrayList<>();
        Set<LocalDate> dates = new HashSet<>();
        for (int i = 0; i < dtos.size(); i++) {
            ConsigneDto dto = dtos.get(i);
            String entree = "consignes[" + i + "]";
            LocalDate date = required(dto.date(), entree + ".date");
            if (!dates.add(date)) {
                throw new BusinessError.Invalid(
                        "La section consignes porte deux fois le " + date + " : une consigne est une ligne par date.");
            }
            if (!joursGrille.contains(date)) {
                throw new BusinessError.Invalid(
                        entree + " : aucun créneau le " + date + " sous « creneaux », rien à fermer ce jour-là.");
            }
            checkBande(dto.fermetureDebut(), dto.fermetureFin(), entree);
            String motif = requiredName(dto.motif(), entree + ".motif");
            List<ConsigneEdition.Ouverture> ouvertures = ouverturesConsigne(dto.ouvertures(), entree, standsDuFichier);
            List<ConsigneService.VacationRef> creneauxAjoutes =
                    creneauxAjoutes(dto.creneauxAjoutes(), entree, creneauxDuFichier);
            consignes.add(new ConsigneScenario(
                    new ConsigneEdition(
                            date,
                            dto.fermetureDebut(),
                            ConsigneEdition.openEnd(dto.fermetureFin()),
                            motif,
                            dto.prereglage() == null || dto.prereglage().isBlank() ? null : dto.prereglage(),
                            fenetresConsigne(dto.fenetres(), entree),
                            ouvertures,
                            List.of(),
                            null,
                            null,
                            repasConsigne(dto.repas(), coupureMinutes, entree)),
                    creneauxAjoutes));
        }
        return Optional.of(consignes);
    }

    /** The openings of one consigne, each naming a stand the file declares. */
    private static List<ConsigneEdition.Ouverture> ouverturesConsigne(
            List<OuvertureConsigneDto> dtos, String entree, Set<String> standsDuFichier) {
        List<ConsigneEdition.Ouverture> ouvertures = new ArrayList<>();
        if (dtos == null) {
            return ouvertures;
        }
        for (OuvertureConsigneDto ouverture : dtos) {
            if (ouverture.standId() == null || !standsDuFichier.contains(ouverture.standId())) {
                throw new BusinessError.Invalid(entree + " ouvre le stand « " + ouverture.standId()
                        + " », que la section stands du fichier ne déclare pas.");
            }
            ouvertures.add(new ConsigneEdition.Ouverture(
                    ouverture.standId(),
                    required(ouverture.debut(), entree + ".ouvertures.debut"),
                    ConsigneEdition.openEnd(ouverture.fin()),
                    ouverture.effectif()));
        }
        return ouvertures;
    }

    /** The timeslots one consigne added, each one the file lists, as day-and-hours keys. */
    private static List<ConsigneService.VacationRef> creneauxAjoutes(
            List<CreneauAjouteDto> dtos, String entree, Set<ConsigneService.VacationRef> creneauxDuFichier) {
        List<ConsigneService.VacationRef> creneauxAjoutes = new ArrayList<>();
        if (dtos == null) {
            return creneauxAjoutes;
        }
        for (CreneauAjouteDto ajoute : dtos) {
            ConsigneService.VacationRef cle = new ConsigneService.VacationRef(
                    required(ajoute.date(), entree + ".creneauxAjoutes.date"),
                    required(ajoute.heureDebut(), entree + ".creneauxAjoutes.heureDebut"),
                    required(ajoute.heureFin(), entree + ".creneauxAjoutes.heureFin"));
            if (!creneauxDuFichier.contains(cle)) {
                throw new BusinessError.Invalid(entree + " dit avoir ajouté le créneau du " + cle.date()
                        + " " + cle.heureDebut() + "-" + cle.heureFin()
                        + ", que la section creneaux du fichier ne liste pas.");
            }
            creneauxAjoutes.add(cle);
        }
        return creneauxAjoutes;
    }

    /**
     * The {@code prereglagesConsigne:} section. A preset written without an
     * id gets one when the import writes it; two presets of one name would be
     * refused by the screen, so they are refused here too.
     */
    static Optional<List<PrereglageConsigne>> prereglagesConsigne(
            List<PrereglageConsigneDto> dtos, int coupureMinutes) {
        if (dtos == null) {
            return Optional.empty();
        }
        List<PrereglageConsigne> prereglages = new ArrayList<>();
        Set<String> noms = new HashSet<>();
        for (int i = 0; i < dtos.size(); i++) {
            PrereglageConsigneDto dto = dtos.get(i);
            String entree = "prereglagesConsigne[" + i + "]";
            String nom = requiredName(dto.nom(), entree + ".nom").strip();
            if (!noms.add(nom.toLowerCase(Locale.ROOT))) {
                throw new BusinessError.Invalid(
                        "La section prereglagesConsigne nomme deux fois « " + nom + " » : un préréglage par nom.");
            }
            checkBande(dto.fermetureDebut(), dto.fermetureFin(), entree);
            prereglages.add(new PrereglageConsigne(
                    dto.id() == null || dto.id().isBlank() ? null : dto.id(),
                    nom,
                    dto.fermetureDebut(),
                    ConsigneEdition.openEnd(dto.fermetureFin()),
                    requiredName(dto.motif(), entree + ".motif"),
                    fenetresConsigne(dto.fenetres(), entree),
                    null,
                    null,
                    repasConsigne(dto.repas(), coupureMinutes, entree)));
        }
        return Optional.of(prereglages);
    }

    private static void checkBande(LocalTime debut, LocalTime fin, String entree) {
        required(debut, entree + ".fermetureDebut");
        if (fin != null && !fin.equals(LocalTime.MIDNIGHT) && !debut.isBefore(fin)) {
            throw new BusinessError.Invalid(entree + " : la bande interdite doit finir après son début.");
        }
    }

    private static List<ConsigneEdition.Fenetre> fenetresConsigne(List<FenetreConsigneDto> dtos, String entree) {
        List<ConsigneEdition.Fenetre> fenetres = new ArrayList<>();
        if (dtos != null) {
            for (FenetreConsigneDto dto : dtos) {
                fenetres.add(new ConsigneEdition.Fenetre(required(dto.debut(), entree + ".fenetres.debut"), dto.fin())
                        .normalised());
            }
        }
        return fenetres;
    }

    /**
     * The meal break the file's consignes are judged against: the one its
     * {@code parametresLegaux:} section states, else the default — a window
     * restated shorter than that break could never be honoured.
     */
    private static int coupureRepasMinutes(ScenarioDto scenario) {
        return parametresLegaux(scenario.parametresLegaux())
                .orElseGet(ParametresLegaux::new)
                .getCoupureRepasMinutes();
    }

    /**
     * {@code null} when the block restates nothing; a block that does must say
     * why, and then obeys the rules the screen holds a request to — both
     * bounds of a window or none, a window long enough for the break.
     */
    private static ConsigneEdition.RepasConsigne repasConsigne(
            RepasConsigneDto dto, int coupureMinutes, String entree) {
        if (dto == null) {
            return null;
        }
        ConsigneEdition.RepasConsigne repas = new ConsigneEdition.RepasConsigne(
                dto.midiDebut(),
                dto.midiFin(),
                dto.soirDebut(),
                dto.soirFin(),
                dto.coupureMinutes(),
                dto.justification());
        if (!repas.surcharge()) {
            return null;
        }
        if (dto.justification() == null || dto.justification().isBlank()) {
            throw new BusinessError.Invalid(
                    entree + " surcharge les fenêtres repas sans dire pourquoi : repas.justification est obligatoire.");
        }
        ConsigneService.checkRepas(repas, coupureMinutes, entree);
        return repas;
    }

    /**
     * The {@code gabarits:} section: each template gets a provisional
     * negative id — the file has none — that its own dates name, and the
     * repository reassigns both when it writes them.
     */
    static Optional<ScenarioYamlReader.GabaritsScenario> gabarits(List<GabaritDto> dtos) {
        if (dtos == null) {
            return Optional.empty();
        }
        List<Gabarit> gabarits = new ArrayList<>();
        List<JourneesTypesMaterialisation.Affectation> calendrier = new ArrayList<>();
        long provisoire = -1;
        for (GabaritDto dto : dtos) {
            List<VacationType> vacations = required(dto.vacations(), "gabarits.vacations").stream()
                    .map(vacation -> new VacationType(
                            required(vacation.heureDebut(), "gabarits.vacations.heureDebut"),
                            required(vacation.heureFin(), "gabarits.vacations.heureFin")))
                    .collect(Collectors.toCollection(ArrayList::new));
            Gabarit journeeType = new Gabarit(provisoire, required(dto.nom(), "gabarits.nom"), vacations);
            gabarits.add(journeeType);
            if (dto.dates() != null) {
                for (LocalDate date : dto.dates()) {
                    calendrier.add(new JourneesTypesMaterialisation.Affectation(date, provisoire));
                }
            }
            provisoire--;
        }
        return Optional.of(new ScenarioYamlReader.GabaritsScenario(gabarits, calendrier));
    }

    /** The {@code edition:} section, when the file names its target. */
    static Optional<EditionCibleDto> edition(ScenarioDto scenario) {
        EditionCibleDto edition = scenario.edition();
        if (edition == null) {
            return Optional.empty();
        }
        if ((edition.id() == null || edition.id().isBlank())
                && (edition.nom() == null || edition.nom().isBlank())) {
            throw new BusinessError.Invalid("La section edition exige un id ou un nom non vide.");
        }
        return Optional.of(edition);
    }

    static List<TypologieItem> typologies(List<TypologieDto> dtos) {
        if (dtos == null) {
            return List.of();
        }
        Map<String, String> codesVus = new HashMap<>();
        dtos.forEach(dto ->
                refuseDuplicateCode(codesVus, "typologies", dto.code() == null ? dto.id() : dto.code(), dto.id()));
        return dtos.stream()
                .map(dto -> new TypologieItem(
                        dto.id(),
                        dto.code(),
                        dto.label(),
                        Boolean.TRUE.equals(dto.polyvalent()),
                        dto.maxCreneauxParAnimateur(),
                        dto.description(),
                        null))
                .toList();
    }

    /** The legal parameters, meal break and vacation ceiling included. */
    private static Optional<ParametresLegaux> parametresLegaux(ParametresLegauxDto dto) {
        if (dto == null) {
            return Optional.empty();
        }
        ParametresLegaux parametres = new ParametresLegaux();
        setInt(dto.dureeHebdomadaireMaxMinutes(), parametres::setDureeHebdomadaireMaxMinutes);
        setInt(dto.dureeHebdomadaireMaxMineurMinutes(), parametres::setDureeHebdomadaireMaxMineurMinutes);
        setInt(dto.dureeVacationMaxMinutes(), parametres::setDureeVacationMaxMinutes);
        setInt(dto.reposQuotidienMinimalMinutes(), parametres::setReposQuotidienMinimalMinutes);
        setInt(dto.coupureRepasMinutes(), parametres::setCoupureRepasMinutes);
        set(dto.coupureRepasMidiDebut(), parametres::setCoupureRepasMidiDebut);
        set(dto.coupureRepasMidiFin(), parametres::setCoupureRepasMidiFin);
        set(dto.coupureRepasSoirDebut(), parametres::setCoupureRepasSoirDebut);
        set(dto.coupureRepasSoirFin(), parametres::setCoupureRepasSoirFin);
        setInt(dto.dureePauseMinutes(), parametres::setDureePauseMinutes);
        set(dto.heureDebutSoiree(), parametres::setHeureDebutSoiree);
        return Optional.of(parametres);
    }

    /**
     * {@code parametresQualite:} — the thresholds the file was verified with.
     * The two hours are read wholesale: a section that names neither describes
     * an edition where {@code eviterFermeturePuisOuverture} says nothing, which
     * is a legitimate tuning and not an omission. The numbers a file leaves out
     * keep the importing edition's value.
     */
    private static Optional<ParametresQualite> parametresQualite(ParametresQualiteDto dto) {
        if (dto == null) {
            return Optional.empty();
        }
        ParametresQualite defauts = new ParametresQualite();
        return Optional.of(new ParametresQualite(
                dto.maxEmplacementsDistinctsParJour() != null
                        ? dto.maxEmplacementsDistinctsParJour()
                        : defauts.maxEmplacementsDistinctsParJour(),
                dto.heureServiceTardif(),
                dto.heureServiceMatinal(),
                dto.reposSouhaiteApresServiceTardifMinutes() != null
                        ? dto.reposSouhaiteApresServiceTardifMinutes()
                        : defauts.reposSouhaiteApresServiceTardifMinutes(),
                dto.typologiesDistinctesMax() != null
                        ? dto.typologiesDistinctesMax()
                        : defauts.typologiesDistinctesMax(),
                dto.joursConsecutifsMax() != null ? dto.joursConsecutifsMax() : defauts.joursConsecutifsMax(),
                dto.vitesseMarcheKmH() != null ? dto.vitesseMarcheKmH() : defauts.vitesseMarcheKmH(),
                dto.facteurDetour() != null ? dto.facteurDetour() : defauts.facteurDetour(),
                dto.toleranceTrajetMinutes() != null ? dto.toleranceTrajetMinutes() : defauts.toleranceTrajetMinutes(),
                dto.toleranceArriveeGroupeeMinutes() != null
                        ? dto.toleranceArriveeGroupeeMinutes()
                        : defauts.toleranceArriveeGroupeeMinutes(),
                dto.placementRepas() != null ? dto.placementRepas() : defauts.placementRepas(),
                dto.amplitudeJourneeMaxMinutes() != null
                        ? dto.amplitudeJourneeMaxMinutes()
                        : defauts.amplitudeJourneeMaxMinutes(),
                null));
    }

    /**
     * {@code contraintes:} — {@code desactivees:} (constraint names) and
     * {@code poids:} (name → weight). A name 4.0 merged or retired stays refused,
     * as it has been since 5.0 (ADR 0133). Any other name the catalogue does not know is left out —
     * never written — and {@link #unknownRulesWarning} says so: it is usually the
     * rule of a batch whose jar is not loaded (ADR 0152), and refusing it would make
     * the copy taken before a wipe impossible to restore.
     */
    static Optional<ContraintesScenario> contraintes(ContraintesDto dto) {
        if (dto == null) {
            return Optional.empty();
        }
        Set<String> desactivees = new LinkedHashSet<>();
        if (dto.desactivees() != null) {
            dto.desactivees().stream()
                    .map(String::valueOf)
                    .filter(ScenarioDomainMapper::isKnownRule)
                    .forEach(desactivees::add);
        }
        Set<String> activees = new LinkedHashSet<>();
        if (dto.activees() != null) {
            dto.activees().stream()
                    .map(String::valueOf)
                    .filter(ScenarioDomainMapper::isKnownRule)
                    .forEach(activees::add);
        }
        Set<String> contradictoires = new LinkedHashSet<>(desactivees);
        contradictoires.retainAll(activees);
        if (!contradictoires.isEmpty()) {
            throw new BusinessError.Invalid("La section contraintes cite « "
                    + String.join(" », « ", contradictoires)
                    + " » à la fois dans desactivees et dans activees : "
                    + "le fichier ne dit pas quel problème il décrit.");
        }
        Map<String, Integer> poids = new LinkedHashMap<>();
        if (dto.poids() != null) {
            for (Map.Entry<String, Integer> entry : dto.poids().entrySet()) {
                if (entry.getValue() != null && isKnownRule(entry.getKey())) {
                    poids.put(entry.getKey(), entry.getValue());
                }
            }
        }
        Map<String, Boolean> obligatoires = new LinkedHashMap<>();
        if (dto.niveaux() != null) {
            dto.niveaux().forEach((nom, niveau) -> {
                if (isKnownRule(nom)) {
                    readNiveau(nom, niveau, obligatoires, poids);
                }
            });
        }
        return Optional.of(new ContraintesScenario(desactivees, activees, poids, obligatoires));
    }

    /**
     * One {@code niveaux:} entry (ADR 0106): {@code OBLIGATOIRE}, {@code PREFERENCE},
     * or a position — {@code PREFERENCE_FORTE}, {@code _NORMALE}, {@code _LEGERE} —
     * which also writes the weight the position stands for unless {@code poids:}
     * names the rule. Refused for a rule whose level is not the edition's to choose.
     */
    private static void readNiveau(
            String nom, String niveau, Map<String, Boolean> obligatoires, Map<String, Integer> poids) {
        if (!ConstraintCatalog.PAR_NOM.get(nom).niveauReglable()) {
            throw new BusinessError.Invalid(
                    "La règle « " + nom + " » n'a pas de niveau à choisir : "
                            + "les règles légales et les règles de base restent obligatoires, les préférences restent des préférences.");
        }
        String value = String.valueOf(niveau).trim();
        if ("OBLIGATOIRE".equals(value)) {
            obligatoires.put(nom, true);
        } else if ("PREFERENCE".equals(value)) {
            obligatoires.put(nom, false);
        } else {
            ConstraintCatalog.NiveauRegle position;
            try {
                position = ConstraintCatalog.NiveauRegle.valueOf(value);
            } catch (IllegalArgumentException e) {
                throw new BusinessError.Invalid(
                        "Le niveau « " + value + " » de la règle « " + nom
                                + " » est inconnu : OBLIGATOIRE, PREFERENCE, PREFERENCE_FORTE, PREFERENCE_NORMALE ou PREFERENCE_LEGERE.");
            }
            obligatoires.put(nom, position.obligatoire());
            if (!position.obligatoire()) {
                poids.putIfAbsent(nom, position.poids());
            }
        }
    }

    /**
     * The names 4.0 merged or retired, which the 4.x read as aliases: refused by
     * name since 5.0 rather than left out, since a file naming one meant a
     * setting the rule that absorbed it does not carry under that name.
     */
    static final Set<String> RETIRED_IN_FOUR = Set.of(
            "animateurVerrouilleFige",
            "indisponibiliteForcee",
            "affectationForcee",
            "maxJoursConsecutifsTravaillesDur",
            "dureeQuotidienneMaxMajeur",
            "dureeQuotidienneMaxMineur",
            "travailContinuMaxMajeur",
            "travailContinuMaxMineur",
            "dureeHebdomadaireMaxMineur",
            "reposHebdomadaireMineur");

    /** Whether {@code nom} is a rule of the catalogue; a name 4.0 retired is refused. */
    private static boolean isKnownRule(String nom) {
        if (RETIRED_IN_FOUR.contains(nom)) {
            throw new BusinessError.Invalid(
                    "La section contraintes cite « " + nom + " », qui n'est pas une contrainte du catalogue. "
                            + "Un nom fusionné ou retiré en 4.0 n'est plus lu depuis la 5.0 : la liste est celle de "
                            + "GET /api/constraints.");
        }
        return ConstraintCatalog.PAR_NOM.containsKey(nom);
    }

    /**
     * The sentence an import or a check says about the rules {@link #contraintes}
     * left out, or empty when it left none.
     */
    static Optional<String> unknownRulesWarning(ContraintesDto dto) {
        if (dto == null) {
            return Optional.empty();
        }
        Set<String> names = new TreeSet<>();
        Stream.of(dto.desactivees(), dto.activees())
                .filter(Objects::nonNull)
                .flatMap(List::stream)
                .map(String::valueOf)
                .forEach(names::add);
        Stream.of(dto.poids(), dto.niveaux()).filter(Objects::nonNull).forEach(map -> names.addAll(map.keySet()));
        names.removeAll(RETIRED_IN_FOUR);
        names.removeAll(ConstraintCatalog.PAR_NOM.keySet());
        if (names.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(UNKNOWN_RULES + " : « " + String.join(" », « ", names)
                + " ». Leur réglage n'est pas importé, et celui que l'édition gardait pour elles, s'il y en a un, "
                + "reste tel quel : si elles viennent d'un lot de règles, chargez son jar (RULE_BATCHES_DIR) puis "
                + "réglez-les de nouveau.");
    }

    /** How {@link #unknownRulesWarning} begins: what a test looks for. */
    static final String UNKNOWN_RULES = "La section contraintes règle des règles que le catalogue ne connaît pas";

    /* ------------------------------- helpers ------------------------------ */

    /** Applies a pinned value to its setter, leaving the target's own default when the file says nothing. */
    private static void setInt(Integer valeur, IntConsumer setter) {
        if (valeur != null) {
            setter.accept(valeur);
        }
    }

    private static <T> void set(T valeur, Consumer<T> setter) {
        if (valeur != null) {
            setter.accept(valeur);
        }
    }

    /** A section or a field the file must carry, named the way the reader always named it. */
    private static <T> T required(T valeur, String champ) {
        if (valeur == null) {
            boolean date = champ.endsWith("date") || champ.endsWith("dateDebut") || champ.endsWith("dateNaissance");
            throw new BusinessError.Invalid((date ? "Champ date manquant: " : "Section ou champ manquant: ") + champ);
        }
        return valeur;
    }

    /**
     * A prénom or a nom: blank is as missing as absent. The fiche form, MCP and
     * the CSV import already refuse a fiche without both; the scenario file
     * was the one way in, and a fiche named by a single word is one nobody
     * recognises on a printed planning.
     */
    private static String requiredName(String valeur, String champ) {
        if (valeur == null || valeur.isBlank()) {
            throw new BusinessError.Invalid("Champ manquant: " + champ);
        }
        return valeur;
    }

    /** A {@link LocalTime} the file must carry. */
    private static LocalTime required(LocalTime valeur, String champ) {
        if (valeur == null) {
            throw new BusinessError.Invalid("Champ manquant: " + champ);
        }
        return valeur;
    }
}
