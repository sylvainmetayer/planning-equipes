// TypeScript mirror of the JSON exposed by the Quarkus API.
// Domain names stay in the French business vocabulary of the backend.

export type NiveauCompetence = 'DEBUTANT' | 'AUTONOME' | 'REFERENT';
export type NiveauEffort = 'NORMAL' | 'EPUISANT';
export type TypeContrainteAdHoc = 'INCOMPATIBILITE' | 'AFFINITE' | 'ARRIVEE_GROUPEE';
export type NiveauContrainte = 'HARD' | 'MEDIUM' | 'SOFT';

/** `/api/typologies` items: the enum id plus a display label. */
export interface TypologieItem {
  id: string;
  /**
   * The readable key an import file cites for this row (« STRATEGIE »),
   * unique within the edition and chosen by the user; the id itself is drawn
   * by the server. Absent or `null` when none was given.
   */
  code?: string | null;
  label: string;
  /**
   * The single "polyvalent" typologie of the referential: animateurs who hold it are
   * polyvalent — the solver may dispatch them on any stand, and keeps some of
   * them free as a buffer against last-minute absences. Promoting one typologie
   * demotes the previous holder server-side.
   */
  polyvalent?: boolean;
  /**
   * How many créneaux one animateur may hold on this typologie over the WHOLE
   * edition (issue #594). Absent or `null` means no cap. A poste counts for
   * every typologie its stand proposes.
   */
  maxCreneauxParAnimateur?: number | null;
  /**
   * A free note the organiser writes for themselves — « cette typologie
   * nécessite d'apprendre 45 jeux ». Read on the Typologies screen and in the
   * planning-by-typologie view, nowhere else: not on a PDF, not in an
   * animateur's espace. Absent or `null` until somebody writes one.
   */
  description?: string | null;
  /**
   * When the row was last written server-side (issue #362). Sent back as is on
   * an edit: the server refuses the write (409, `MODIFICATION_CONCURRENTE`) if
   * the row moved since, and the CRUD service then offers to reload or to
   * overwrite. Absent or `null` = no precondition, the write is not checked.
   */
  modifieLe?: string | null;
}

export interface Animateur {
  polyvalent?: boolean;
  id: string;
  prenom: string;
  nom: string;
  /**
   * When the row was last written server-side (issue #362). Sent back as is on
   * an edit: the server refuses the write (409, `MODIFICATION_CONCURRENTE`) if
   * the row moved since, and the CRUD service then offers to reload or to
   * overwrite. Absent or `null` = no precondition, the write is not checked.
   */
  modifieLe?: string | null;

  /**
   * ISO date; required when written — the legal regime is derived from it. `null` in a response to a
   * read-only session, which reads `mineur` instead.
   */
  dateNaissance: string | null;
  /**
   * Minor on the event's first day, derived by the server for every caller; `null` while the edition has
   * no timeslot. Never sent back.
   */
  mineur?: boolean | null;
  /** Manages other animateurs; every animateur (manager or not) is paid. */
  manager: boolean;
  /** Administrator's appreciation, after formation — shown as "Appréciation" in the UI. */
  competences: Record<string, NiveauCompetence>;
  /** Stand typologies the animateur wishes to be assigned to — unordered, no priority. */
  souhaits: string[];
  joursIndisponibles: string[];
  /** Contact address for the échange notifications (issue #165); null when not collected. */
  email?: string | null;
  /**
   * Phone number, to call a replacement on the day. Shown on the fiche and on
   * Aujourd'hui only: never on the wall display, in a PDF or a CSV export; it is in the scenario file.
   */
  telephone?: string | null;
  /** Access token of the espace animateur — the link printed on their PDF planning. Read-only: rotated via `/api/animateurs/{id}/token`. */
  accessToken?: string | null;
}

export interface Stand {
  id: string;
  /**
   * The readable key an import file cites for this row (« STRATEGIE »),
   * unique within the edition and chosen by the user; the id itself is drawn
   * by the server. Absent or `null` when none was given.
   */
  code?: string | null;
  nom: string;
  /**
   * When the row was last written server-side (issue #362). Sent back as is on
   * an edit: the server refuses the write (409, `MODIFICATION_CONCURRENTE`) if
   * the row moved since, and the CRUD service then offers to reload or to
   * overwrite. Absent or `null` = no precondition, the write is not checked.
   */
  modifieLe?: string | null;
  typologiesProposees: string[];
  effectifMin: number;
  effectifMax: number;
  reserveMajeurs: boolean;
  /** Editor/publisher-tier stand: the solver avoids rotating staff and favors experienced animateurs. */
  premium: boolean;
  /** Physical-effort tier: EPUISANT drives rest-after-effort and pénibilité-fairness balancing. */
  niveauEffort: NiveauEffort;
  /** Physical location (kiosque, mairie, ...), nullable. */
  emplacement: Emplacement | null;
  /**
   * The stand's schedule as the server stores it: every dated window, opening or closure (`mode`),
   * with its origin (`depliee`). The only form on the wire since 5.0: the per-mode lists of 3.x are
   * gone, `openingsOf` / `closuresOf` (`core/horaire-stand.ts`) split it for the code that edits a mode.
   */
  plages?: PlageStand[];
  /**
   * Recurring opening/closing rules — how a stable pattern is entered, instead
   * of one dated window per event day. A dated entry above always wins over
   * these for the day it names; see `core/horaire-stand.ts` for the resolution.
   */
  horaires: HoraireStand[];
}

/**
 * One dated window of a stand's schedule, an opening or a closure (ADR 0104). A `null` `heureFin`
 * means "until closing time".
 */
export interface PlageStand {
  id: number | null;
  mode: ModeHoraire;
  date: string;
  heureDebut: string;
  heureFin: string | null;
  motif: string | null;
  effectif?: number | null;
  /** Unfolded by the server from the stand's model; read-only, the server decides the origin of every plage it stores. */
  depliee?: boolean;
  /** Written by the consigne of its date, which removes it when lifted; read-only, like `depliee`. */
  consigne?: boolean;
}

/**
 * A single dated closure window of a stand — possibly only part of a créneau
 * (issue #60). A `null` `heureFin` means "until closing time": the window runs
 * to the end of whatever créneau it is evaluated against.
 */
export interface IndisponibiliteStand {
  id: number | null;
  /** The plage's mode, always `FERMETURE` here: the closures of a stand's `plages`. */
  mode?: ModeHoraire;
  date: string;
  heureDebut: string;
  heureFin: string | null;
  /** Free-text reason, nullable — purely informative, never read by the solver. */
  motif: string | null;
  /** Always null on a closure. */
  effectif?: number | null;
  /** Unfolded by the server from the stand's model; read-only, the server decides the origin of every plage it stores. */
  depliee?: boolean;
  /** Written by the consigne of its date, which removes it when lifted; read-only, like `depliee`. */
  consigne?: boolean;
}

/** A single dated opening window of a stand — the inverse of `IndisponibiliteStand`. */
export interface OuvertureStand {
  id: number | null;
  /** The plage's mode, always `OUVERTURE` here. */
  mode?: ModeHoraire;
  date: string;
  heureDebut: string;
  heureFin: string | null;
  /** Free-text reason, nullable — purely informative, never read by the solver. */
  motif: string | null;
  /** Seats to fill on this dated window; absent or null = the stand's `effectifMin`. Never below 1. */
  effectif?: number | null;
  /** Unfolded by the server from the stand's model; read-only, the server decides the origin of every plage it stores. */
  depliee?: boolean;
  /** Written by the consigne of its date, which removes it when lifted; read-only, like `depliee`. */
  consigne?: boolean;
}

/** `OUVERTURE` = open only on the listed windows; `FERMETURE` = closed only on them. */
export type ModeHoraire = 'OUVERTURE' | 'FERMETURE';

/**
 * Which days a `HoraireStand` applies to. Also its *specificity* order, least
 * specific first: when two rules cover the same day, the most specific one wins.
 */
export type TypeJoursHoraire = 'TOUS' | 'JOURS_SEMAINE' | 'PLAGE' | 'DATES';

export type JourSemaine =
  'MONDAY' | 'TUESDAY' | 'WEDNESDAY' | 'THURSDAY' | 'FRIDAY' | 'SATURDAY' | 'SUNDAY';

/**
 * A recurring opening/closing rule of a stand: windows plus the days they apply
 * to. One rule replaces as many dated windows as there are event days it
 * covers — "open 10:00-12:00 then 14:00 to closing, every day" is one rule with
 * two windows instead of twenty-four dated entries.
 *
 * The day selector is flat: `jours` names which of the sibling fields applies.
 */
export interface HoraireStand {
  id: number | null;
  mode: ModeHoraire;
  jours: TypeJoursHoraire;
  /** Only for `JOURS_SEMAINE`. */
  joursSemaine: JourSemaine[];
  /** Only for `PLAGE`, bounds included. */
  dateDebut: string | null;
  dateFin: string | null;
  /** Only for `DATES`. */
  dates: string[];
  fenetres: FenetreHoraire[];
  /** Free-text reason, nullable — purely informative, never read by the solver. */
  motif: string | null;
}

/**
 * One window of a `HoraireStand`, without a date — the date comes from the
 * rule's day selector. A `null` `heureFin` means "until closing time", which is
 * what lets one rule cover a day closing at 20:00 and a day closing at midnight.
 */
export interface FenetreHoraire {
  heureDebut: string;
  heureFin: string | null;
  /** Seats to fill on this window; absent or null = the stand's `effectifMin`. Never below 1. */
  effectif?: number | null;
}

/* ------------------ Ouvertures des stands (`/api/ouvertures-stands`) ------------------ */

/** How much of a day's amplitude a stand covers. */
export type EtatOuverture = 'OUVERT_TOTAL' | 'OUVERT_PARTIEL' | 'FERME';

/** Which layer decided a day: nothing, a recurring rule, or a dated exception. */
export type SourceHoraire = 'DEFAUT' | 'REGLE' | 'EXCEPTION';

export type TypeAnomalieOuverture =
  'STAND_JAMAIS_OUVERT' | 'FENETRE_SANS_EFFET' | 'SEGMENT_TROP_COURT';

/**
 * One column of the entry grid: a tranche of a créneau — the whole créneau
 * when no stand cuts it, else one stretch between two boundaries a stand's
 * windows draw inside it. `id` is the créneau's, `heureDebut`/`heureFin` the
 * column's own bounds, `tranche` its rank inside the créneau.
 */
export interface ColonneCreneau {
  id: number;
  tranche: number;
  heureDebut: string;
  heureFin: string;
}

/** One event day, the amplitude its column's cells are measured against, and its créneaux. */
export interface JourAmplitude {
  date: string;
  jour: number;
  heureDebut: string;
  heureFin: string;
  minutes: number;
  nombreCreneaux: number;
  creneaux: ColonneCreneau[];
  /** The name of the public holiday that day (« Fête nationale »), `null` on an ordinary day. */
  ferie: string | null;
}

/** `GET /api/jours-feries`: one French public holiday, named. */
export interface PublicHoliday {
  date: string;
  label: string;
}

/** One open stretch of a cell, in wall-clock hours, with the headcount it asks for. */
export interface SegmentCellule {
  heureDebut: string;
  heureFin: string;
  effectif: number;
}

/**
 * What one stand does on one créneau, as the entry grid shows it: the
 * configured headcount, `null` when closed. `partiel` flags windows that do
 * not follow the créneau's edges, or a headcount that changes during it — a
 * shape one integer cannot hold; `effectif` is then the highest one and
 * `segments` says what the cell really holds. A save keeps those segments as
 * long as the cell is not retyped.
 */
export interface CelluleCreneauOuverture {
  creneauId: number;
  /** The column's rank inside its créneau, matching `ColonneCreneau.tranche`. */
  tranche: number;
  effectif: number | null;
  partiel: boolean;
  /** The open stretches of the cell, empty when closed; one spanning the créneau when not partial. */
  segments: SegmentCellule[];
}

export interface FenetreEffective {
  heureDebut: string;
  heureFin: string;
}

export interface CelluleJourOuverture {
  date: string;
  etat: EtatOuverture;
  source: SourceHoraire;
  fenetres: FenetreEffective[];
  minutesOuvertes: number;
  minutesAmplitude: number;
  postes: number;
  creneaux: CelluleCreneauOuverture[];
}

export interface LigneStandOuverture {
  standId: string;
  nom: string;
  effectifMin: number;
  jours: CelluleJourOuverture[];
  minutesOuvertes: number;
  postes: number;
  /** The stand's stamp as this grid read it, echoed back by the save as its precondition (issue #362). */
  modifieLe: string | null;
}

export interface AnomalieOuverture {
  type: TypeAnomalieOuverture;
  standId: string;
  standNom: string;
  date: string | null;
  /** The window a `FENETRE_SANS_EFFET` names, so the day timeline draws it where it falls; absent on the other types. */
  heureDebut?: string | null;
  /** `null` on an open-ended window (« jusqu'à la fermeture »). */
  heureFin?: string | null;
  message: string;
}

/**
 * What `GET /api/ouvertures-stands` returns: the opening schedule actually in
 * force, built server-side from the very postes a solve would receive — so the
 * screen validates the real thing rather than a second interpretation of it.
 */
export interface RapportOuvertures {
  jours: JourAmplitude[];
  stands: LigneStandOuverture[];
  standsJamaisOuverts: number;
  postesTotal: number;
  anomalies: AnomalieOuverture[];
}

/** One stand of the grid as submitted to `PUT /api/ouvertures-stands/grille`: all its cells. */
export interface SaisieStandGrille {
  standId: string;
  /** The stand's `modifieLe` as the grid read it, sent back as the write's precondition (issue #362). */
  modifieLe: string | null;
  /** One per column: the créneau, the column's bounds inside it (both absent for the créneau in one piece), the headcount. */
  cellules: {
    creneauId: number;
    heureDebut: string | null;
    heureFin: string | null;
    effectif: number | null;
  }[];
  /** `true` to extend every partial cell to its whole column; `false` keeps the segments of a cell saved unchanged. */
  aplatir: boolean;
}

/** What the save did to one stand: the rules and exceptions it now holds, and the bounds derived from the cells. */
export interface LigneSaisieGrille {
  standId: string;
  regles: number;
  exceptions: number;
  effectifMin: number;
  effectifMax: number;
  compacte: boolean;
  raison: string | null;
}

export interface RapportSaisieGrille {
  stands: LigneSaisieGrille[];
}

/* ------------------ Fragilité du planning (`/api/fragilite`) ------------------ */

/** How badly a fragility row hurts, worst first. */
export type SeveriteFragilite = 'CRITIQUE' | 'ELEVEE' | 'MODEREE';

/** One stand × créneau an animateur's withdrawal would leave under its effectif. */
export interface PosteFragile {
  standId: string;
  standNom: string;
  creneauId: number;
  date: string;
  jour: number;
  heureDebut: string;
  heureFin: string;
  /** The effectif configured for this window (the window's own, or the stand's minimum) — not this group's floor, which `siegesRequis` carries. */
  effectifMin: number;
  siegesRequis: number;
  siegesPourvus: number;
  siegesLiberes: number;
  remplacants: number;
  irremplacable: boolean;
}

export interface AnimateurFragilite {
  animateurId: string;
  nom: string;
  polyvalent: boolean;
  affectations: number;
  postesEffondres: number;
  postesIrremplacables: number;
  competencesRares: number;
  severite: SeveriteFragilite;
  postes: PosteFragile[];
  postesNonDetailles: number;
}

/**
 * One stand × créneau at most one *specialist* can hold. Polyvalents are counted
 * apart, as `renforts`: they are competent everywhere, so folding them in would
 * erase the scarcity this list exists to show.
 */
export interface CompetenceRare {
  standId: string;
  standNom: string;
  creneauId: number;
  date: string;
  jour: number;
  heureDebut: string;
  heureFin: string;
  typologies: string[];
  specialistes: number;
  animateurId: string | null;
  nom: string | null;
  renforts: number;
  pourvu: boolean;
  severite: SeveriteFragilite;
}

/** What `GET /api/fragilite` returns — computed without any solve. */
export interface RapportFragilite {
  animateurs: AnimateurFragilite[];
  competencesRares: CompetenceRare[];
  totalCompetencesRares: number;
  /** Counted in stand × créneau × fenêtre groups, like `groupesAnalyses`. */
  groupesSansSpecialiste: number;
  groupesAnalyses: number;
  groupesDejaSousEffectif: number;
  animateursIrremplacables: number;
  polyvalentConfigure: boolean;
  /** The edition holds no animateur at all: nothing is feasible, and `message` says so. */
  aucunAnimateur: boolean;
  message: string;
}

/** One stand × timeslot × window that fell short in at least one draw. */
export interface ExposedSlot {
  standId: string;
  standName: string;
  creneauId: number;
  date: string;
  jour: number;
  start: string;
  end: string;
  seats: number;
  /** Draws in which it fell short, over the draws made. */
  probability: number;
  /** The same with one more person able and free to stand in there. */
  probabilityWithReinforcement: number;
}

/** What `GET /api/fragilite/desistements` returns — random withdrawals on the persisted plan, no solve. */
export interface WithdrawalSimulation {
  rate: number;
  seed: number;
  drawsRequested: number;
  drawsDone: number;
  /** Which bound made the run shorter than asked. */
  bound: 'NONE' | 'SIZE' | 'TIME';
  simulatedSlots: number;
  alreadyShortSlots: number;
  pastDaysExcluded: number;
  exposedSlots: number;
  probabilityAnyShort: number;
  meanShortSlots: number;
  /** Half-width of the 95 % interval of a probability, worst case. */
  margin: number;
  solveRunning: boolean;
  mostExposed: ExposedSlot[];
}

/* --------------------- Who to train (`/api/formation`) --------------------- */

/** One candidate to train on a typologie: one step from mastering it. */
export interface CandidatFormation {
  animateurId: string;
  nom?: string | null;
  niveau: NiveauCompetence;
  souhait: boolean;
  /** Tension days of the typologie the candidate has not declared off. */
  joursTensionDisponibles: number;
}

/**
 * One typologie in shortage: the Besoin tab's shortfall and the Fragilité
 * tab's scarce groups, never a third definition, and its ranked candidates.
 */
export interface TypologieAFormer {
  typologie: string;
  label?: string | null;
  polyvalent: boolean;
  /** The staffing need's shortfall for it; 0 when the Besoin tab signals none. */
  manque: number;
  specialistes: number;
  /** Stand × créneau groups held by one specialist or none. */
  competencesRares: number;
  groupesSansSpecialiste: number;
  postesIrremplacables: number;
  joursTension: string[];
  /** Ranked; empty means « recrutement ». */
  candidats: CandidatFormation[];
}

/** What `GET /api/formation` returns — computed without any solve. */
export interface PlanFormation {
  typologies: TypologieAFormer[];
  /** False: only the staffing need speaks, the fragility half needs a plan. */
  planPersiste: boolean;
  aucuneCompetence: boolean;
  aucunAnimateur: boolean;
}

/* -------------------- Marge disponible (`/api/marge`) -------------------- */

/**
 * Which capacity the margin is read against: `AVANT` compares the raw capacity
 * — who has not declared the date unavailable — to every seat a solve would
 * have to fill, `APRES` compares the people really free on the persisted plan
 * to the seats it left empty.
 */
export type ModeMarge = 'AVANT' | 'APRES';

/** One column of the margin heatmap: a timeslot of the grid, named by its hours. */
export interface TrancheMarge {
  debut: string;
  fin: string;
}

/** One day × timeslot cell: available animateurs against the seats still to staff. */
export interface CelluleMarge {
  date: string;
  jour: number;
  debut: string;
  fin: string;
  /** The timeslot the cell is read from — what the bench link carries. */
  creneauId: number;
  sieges: number;
  /** Always 0 in `AVANT`, where no assignment is read. */
  siegesPourvus: number;
  /** Every seat before a solve, the unfilled ones after. */
  besoin: number;
  disponibles: number;
  /** `disponibles - besoin`: negative is a hole nobody on the roster can fill. */
  marge: number;
}

/** One event day, with the synthesis line the screen shows under the grid. */
export interface JourMarge {
  date: string;
  jour: number;
  cellules: CelluleMarge[];
  pireCellule: CelluleMarge | null;
}

/** What `GET /api/marge` returns — computed without any solve. */
export interface RapportMarge {
  mode: ModeMarge;
  tranches: TrancheMarge[];
  jours: JourMarge[];
  animateursTotal: number;
  cellulesDeficitaires: number;
  /** The tightest cell of the whole event; `null` when the grid holds none. */
  pireCellule: CelluleMarge | null;
  referentielsManquants: ReferentielManquant[];
  message: string;
}

/* ------------------ Tension (`/api/marge/tension`) ------------------ */

/** Four levels, worst first — named rules, never a weighted score. */
export type GraviteTension = 'CRITIQUE' | 'ELEVEE' | 'SURVEILLEE' | 'CALME';

/** Why a cell sits at its level; the screen words each one. */
export type MotifTension =
  | 'SIEGES_VIDES_NON_COUVRABLES'
  | 'SIEGE_IRREMPLACABLE'
  | 'STAND_SANS_SPECIALISTE'
  | 'MARGE_NULLE_AVEC_SIEGES_VIDES'
  | 'FRAGILES_AU_DELA_DE_LA_MARGE'
  | 'SIEGES_FRAGILES'
  | 'SPECIALISTE_UNIQUE_SANS_RENFORT';

/** One cell of the tension map: the « après » margin and the fragility of that timeslot. */
export interface CelluleTension {
  date?: string | null;
  jour: number;
  debut: string;
  fin: string;
  creneauId: number;
  marge: number;
  siegesVides: number;
  /** Filled seats whose withdrawal leaves at most one substitute. */
  siegesFragiles: number;
  /** Every irreplaceable seat of the timeslot, never capped. */
  siegesIrremplacables: number;
  competencesRaresSansSpecialiste: number;
  animateursIrremplacables: string[];
  standsSpecialisteUnique: string[];
  standsSansSpecialiste: string[];
  /** Started already (ADR 0044): greyed out, no grade. */
  passee: boolean;
  gravite?: GraviteTension | null;
  motifs: MotifTension[];
}

export interface JourTension {
  date?: string | null;
  jour: number;
  cellules: CelluleTension[];
  /** The worst cell still ahead; `null` when the whole day is past. */
  pireCellule?: CelluleTension | null;
}

/** What `GET /api/marge/tension` returns — computed without any solve. */
export interface RapportTension {
  tranches: TrancheMarge[];
  jours: JourTension[];
  pireCellule?: CelluleTension | null;
  animateursTotal: number;
  cellulesCritiques: number;
  /** False: no polyvalent typologie, so « no reinforcement » is the rule, not a finding. */
  polyvalentConfigure: boolean;
  referentielsManquants: ReferentielManquant[];
  message: string;
}

/** Editable GPS-located place a stand can be tied to (`/api/emplacements`). */
export interface Emplacement {
  id: string;
  /**
   * The readable key an import file cites for this row (« STRATEGIE »),
   * unique within the edition and chosen by the user; the id itself is drawn
   * by the server. Absent or `null` when none was given.
   */
  code?: string | null;
  nom: string;
  /**
   * When the row was last written server-side (issue #362). Sent back as is on
   * an edit: the server refuses the write (409, `MODIFICATION_CONCURRENTE`) if
   * the row moved since, and the CRUD service then offers to reload or to
   * overwrite. Absent or `null` = no precondition, the write is not checked.
   */
  modifieLe?: string | null;
  latitude: number | null;
  longitude: number | null;
}

/**
 * What the server noticed about a write it accepted — never a refusal (those
 * come back as an `ApiError` carrying a 4xx). Raised at the creation and at the
 * edit of an animateur or a créneau, and carried in the success body next to
 * the entity; nothing is recomputed here, the rules live in the backend so an
 * import or an MCP call reads the same ones.
 */
export type TypeAvertissement =
  | 'INDISPONIBILITE_HORS_EVENEMENT'
  | 'INDISPONIBILITE_JOUR_SANS_CRENEAU'
  | 'MINEUR_PENDANT_EVENEMENT'
  | 'AGE_TRES_BAS'
  | 'MINEUR_SANS_REPRESENTANT'
  | 'CRENEAU_HORS_OUVERTURE_STANDS'
  | 'STAND_EXCEPTION_HORS_EVENEMENT'
  | 'STAND_FENETRE_SANS_EFFET'
  | 'STAND_JAMAIS_OUVERT'
  | 'CRENEAU_DEBORDE_OUVERTURE_STANDS'
  | 'ARRIVEE_GROUPEE_JOURS_DIVERGENTS'
  | 'VERROUILLAGE_SUR_VIOLATION_DURE'
  | 'STAND_SANS_EMPLACEMENT';

/** A stand left without an emplacement, and the one its neighbours agree on (`GET /api/stands/suggestions-emplacement`). */
export interface SuggestionEmplacement {
  standId: string;
  emplacementId: string;
  emplacementNom: string;
  /** The reason, as the sentence shown next to the suggestion. */
  raison: string;
}

/** The stands with no emplacement (empty on an edition that has none) and the suggestions among them. */
export interface EmplacementsManquants {
  standIds: string[];
  suggestions: SuggestionEmplacement[];
}

/** The screens a warning leads to (`WarningTarget.TargetScreen`). */
export type TargetScreen =
  | 'ANIMATEURS'
  | 'STAND'
  | 'CRENEAUX'
  | 'STANDS_RESERVE_MAJEURS'
  | 'VERROUILLAGES'
  | 'VERROUILLAGES_ANIMATEURS';

/** Where to look into a warning: a screen and the rows of it, by id — empty for the whole screen. */
export interface WarningTarget {
  screen: TargetScreen;
  ids: string[];
}

export interface Avertissement {
  type: TypeAvertissement;
  /** Already names the dates and entities involved: shown as typed. */
  message: string;
  /** Typed places to look into it, never parsed from the message. */
  targets: WarningTarget[];
}

/**
 * Warning types whose sentence must not be written to the notification log.
 *
 * Every notification is appended to a 200-entry journal kept in `localStorage`,
 * which stays until the next logout and is readable from the recent messages of the home page by
 * anyone reopening that browser profile. A sentence saying that a named person
 * is a minor — and, when they turn 18 during the event, saying exactly when —
 * has no business surviving the screen it was shown on (`site/src/docs/installer/rgpd.md` §7).
 * The snack bar still shows it: it is the persistence that is refused, not the
 * warning.
 */
const AVERTISSEMENTS_HORS_JOURNAL: ReadonlySet<TypeAvertissement> = new Set<TypeAvertissement>([
  'MINEUR_PENDANT_EVENEMENT',
  'AGE_TRES_BAS',
  'MINEUR_SANS_REPRESENTANT',
]);

/** See {@link AVERTISSEMENTS_HORS_JOURNAL}. */
export function estJournalisable(avertissement: Avertissement): boolean {
  return !AVERTISSEMENTS_HORS_JOURNAL.has(avertissement.type);
}

/** Body of `POST`/`PUT /api/animateurs`: the fiche as written, and its warnings. */
export interface WrittenAnimateur {
  animateur: Animateur;
  avertissements: Avertissement[];
}

/** Body of `POST`/`PUT /api/creneaux` — same shape, same reason. */
export interface WrittenCreneau {
  creneau: Creneau;
  avertissements: Avertissement[];
}

/** Body of `POST /api/verrouillages` — the lock as written, and what it froze that already breaks a rule. */
export interface WrittenVerrouillage {
  verrouillage: VerrouillagePlanning;
  avertissements: Avertissement[];
}

/** Body of `POST`/`PUT /api/stands` — the schedule's warnings ride along. */
export interface WrittenStand {
  stand: Stand;
  avertissements: Avertissement[];
}

export interface Creneau {
  dureeMinutes?: number;
  id: number;
  jour: number;
  /**
   * When the row was last written server-side (issue #362). Sent back as is on
   * an edit: the server refuses the write (409, `MODIFICATION_CONCURRENTE`) if
   * the row moved since, and the CRUD service then offers to reload or to
   * overwrite. Absent or `null` = no precondition, the write is not checked.
   */
  modifieLe?: string | null;
  date: string;
  heureDebut: string;
  heureFin: string;
}

/** Where an edition stands in its cycle, the order of the cycle (ADR 0115). */
export type EditionPhase = 'PREPARATION' | 'CALCUL' | 'PUBLIEE' | 'TERMINEE';

/**
 * A whole edition of the event — "Année 2025", "Année 2026" — and the scope
 * every piece of reference data belongs to (`/api/editions`). `active` is not
 * "the current one": that is this browser's own choice, sent as
 * `X-Edition-Id`. `active` marks the one edition allowed to reach outside —
 * publish, send mail, open the espace, the ICS feed and the wall display — at
 * most one, sometimes none. See docs/decisions/0072-une-seule-edition-active.md.
 */
export interface Edition {
  id: string;
  nom: string;
  active: boolean;
  creeLe: string | null;
  /** Where the edition stands in its cycle (ADR 0115). */
  phase?: EditionPhase;
  /** When the edition entered its phase. */
  phaseDepuis?: string;
  /** In `PUBLIEE` only: the structure was reopened for a last-minute change. */
  structureDebloquee?: boolean;
}

/** What activating an edition would close in the one active today (`GET /api/editions/{id}/activation`). */
export interface ActivationPreview {
  /** The edition active today, `null` when none is. */
  sortante: Edition | null;
  jobsEnFile: number;
  /** A solve runs in either edition: the switch would be refused. */
  resolutionEnCours: boolean;
  demandesOuvertes: number;
  liensAnimateurs: number;
  liensMuraux: number;
}

/** One thing the editions' state asks of the organiser (`GET /api/editions/situations`). */
export interface EditionSituation {
  type: 'ACTIVE_TERMINEE' | 'INACTIVE_IMMINENTE' | 'AUCUNE_ACTIVE' | 'INACTIVE_EN_COURS';
  edition: Edition;
  premierJour: string | null;
  dernierJour: string | null;
}

/**
 * When the persisted plan (`/api/planning/persisted`) was last solved.
 * `solved` is `false` when nothing has ever been solved.
 * `derniereModificationDonnees` is when reference data was last edited
 * (`null` if never, or since server start).
 */
export interface PlanningResolution {
  solved: boolean;
  resoluLe: string | null;
  derniereModificationDonnees: string | null;
}

/** A consigne as the Solveur's summary names it: its date and its motif. */
export interface ConsigneInput {
  date: string;
  motif: string;
}

/**
 * « Ce calcul tiendra compte de » (issues #704, #719): the inputs of the next
 * solve, counted in one read (`GET /api/solve/entrees`).
 * `pendingDeclarations` are the declarations of availability awaiting a
 * decision — what the solve will not see; `changesSinceSolve` counts the
 * changes journalled since the persisted plan, 0 without one.
 */
export interface SolveInputs {
  locks: number;
  adjustments: number;
  consignes: ConsigneInput[];
  pendingDeclarations: number;
  disabledRules: number;
  changesSinceSolve: number;
  solvedAt?: string | null;
}

/** One seat to fill: a stand on a timeslot, with its animator once solved. */
export interface PosteAffectation {
  dureeEffectiveMinutes?: number;
  verrouille?: boolean;
  id: string;
  stand: Stand | null;
  creneau: Creneau | null;
  animateur: Animateur | null;
  /**
   * Narrower window this poste actually covers within `creneau`, when the
   * stand is only partially closed on that créneau (issue #60). Null/absent
   * in the overwhelming common case — fall back to `creneau.heureDebut`/`heureFin`.
   */
  heureDebutEffective?: string | null;
  heureFinEffective?: string | null;
  /**
   * The seat this one continues, when a seat of the timeslot under way was
   * split at « now » (ADR 0066): the origin kept who held its first part, this
   * one covers the rest. Null on every other seat.
   */
  suiteDe?: string | null;
}

export interface ContrainteAdHoc {
  id: string;
  type: TypeContrainteAdHoc;
  /**
   * When the row was last written server-side (issue #362). Sent back as is on
   * an edit: the server refuses the write (409, `MODIFICATION_CONCURRENTE`) if
   * the row moved since, and the CRUD service then offers to reload or to
   * overwrite. Absent or `null` = no precondition, the write is not checked.
   */
  modifieLe?: string | null;
  animateursConcernes: { id: string }[];
  /** Only `id` is populated by the backend; look up `Creneau` details from the reference store if needed. */
  creneau: { id: number } | null;
  stand: { id: string } | null;
  raison: string | null;
  /**
   * Read-only: the account that created it (`admin`, `mcp`) or the server
   * gesture that did (`jour-j`, `collecte`), set by the server and kept by
   * every edit. Ignored when sent.
   */
  creeParUtilisateurId?: string | null;
  creeLe?: string;
  /**
   * Read-only: a validated covoiturage demand stands behind this grouped
   * arrival. The server refuses to edit or delete it here (409): it is
   * cancelled from Disponibilités > Covoiturage, which tells the group.
   */
  issueDeCovoiturage?: boolean;
}

/**
 * One emplacement of one meal window, on one day (`GET /api/pauses/intendance`,
 * issue #598): how many people are on a break there, half-hour by half-hour.
 *
 * `personnes` and `mineurs` hold one count per slot of `FenetreIntendance.tranches`,
 * in the same order. `total` is the distinct people over the whole window —
 * never the sum of `personnes`, which counts somebody once per half-hour their
 * break spans.
 */
export interface LigneEmplacementIntendance {
  emplacementId: string;
  emplacementNom: string;
  personnes: number[];
  mineurs: number[];
  total: number;
  totalMineurs: number;
}

/** One meal window of one day, as a table: half-hours across, emplacements down. */
export interface FenetreIntendance {
  libelle: string;
  debut: string;
  fin: string;
  tranches: string[];
  emplacements: LigneEmplacementIntendance[];
  total: number;
  totalMineurs: number;
}

/** One day of the event, one table per window it declares. */
export interface JourneeIntendance {
  date: string;
  fenetres: FenetreIntendance[];
}

/**
 * « Combien de sandwichs, et où les porter » — the meal breaks of the
 * persisted plan, counted rather than named. `message` says why the report is
 * empty when it is: a screen saying « 0 » and a screen saying « rien n'est
 * résolu » are not the same screen.
 */
export interface RapportIntendance {
  pasMinutes: number;
  journees: JourneeIntendance[];
  message: string;
}

/** What a {@link VerrouillagePlanning} freezes (issue #87; ANIMATEUR_CRENEAU: issue #165). */
export type TypeVerrouillage = 'ANIMATEUR_CRENEAU' | 'STAND_JOUR' | 'JOUR';

/**
 * A validated part of the planning the solver must not touch again
 * (`/api/verrouillages`). Exactly one target field is set, matching `type`,
 * and the lock belongs to its edition like the rest of the referential.
 */
export interface VerrouillagePlanning {
  id: string;
  type: TypeVerrouillage;
  animateurId: string | null;
  standId: string | null;
  /**
   * The créneau the lock resolves to today, re-read on every request by
   * matching the natural key below against the grid (issue #577) — `null`
   * while the grid holds no such vacation.
   */
  creneauId: number | null;
  /** ISO date of the vacation an `ANIMATEUR_CRENEAU` lock names. */
  creneauDate?: string | null;
  creneauHeureDebut?: string | null;
  creneauHeureFin?: string | null;
  /** ISO date, for a `JOUR` lock. */
  jour: string | null;
  raison: string | null;
  creeLe?: string;
  /**
   * True when the lock names a vacation the grid no longer holds: it waits for
   * it rather than having been deleted with the créneau, which is what used to
   * happen — silently — on every grid regeneration (issue #577).
   */
  vacationMissing?: boolean;
}

/**
 * Real scale of the problem the next solve will build, from `/api/planning/volumetrie`
 * (mirrors what Timefold's own "Problem scale" log line reports): `posteCount` is one
 * entry per required seat, not per stand, and `contrainteAdHocCount` are the extra
 * ad hoc rules layered on top. `hoursToFill` sums the effective duration of every
 * seat (stand closures deducted); `hoursAvailable` is the legal ceiling of what the
 * animateurs may work over the event's days, unavailable days deducted.
 */
export interface Scale {
  animateurCount: number;
  posteCount: number;
  contrainteAdHocCount: number;
  hoursToFill: number;
  hoursAvailable: number;
}

/**
 * The explicit state of one constraint for this edition, as the server attaches
 * it to the problem. Absent from the list means « whatever the catalogue says »,
 * which is active for all but the rules shipped switched off (issue #595).
 */
export interface ConstraintToggle {
  nom?: string;
  actif?: boolean;
}

/**
 * `/api/parametres/organisation`: the quality ceilings of the edition. Stored per
 * edition since issue #591; what the server's own configuration carries is the
 * default an edition starts from.
 */
export interface ParametresQualite {
  /** When this section was last written: sent back by the write as its precondition (issue #362); `null` or absent checks nothing. */
  modifieLe?: string | null;
  maxEmplacementsDistinctsParJour?: number;
  /** Hour from which a day's work counts as a late closing (`HH:mm:ss`); empty when the rule is neutralised. */
  heureServiceTardif?: string | null;
  /** Hour up to which a day's work counts as an early opening (`HH:mm:ss`); empty when the rule is neutralised. */
  heureServiceMatinal?: string | null;
  reposSouhaiteApresServiceTardifMinutes?: number;
  /** Distinct typologies one animateur may cover over the WHOLE edition before being penalised. */
  typologiesDistinctesMax?: number;
  /** Days in a row one animateur may work before the excess is counted; read by both forms of the rule. */
  joursConsecutifsMax?: number;
  /** Walking pace, km/h, that turns a distance between two emplacements into minutes. */
  vitesseMarcheKmH?: number;
  /** What the straight-line distance is multiplied by before it is walked. */
  facteurDetour?: number;
  /** Minutes a gap between two seats may lack before `trajetInsuffisantEntrePostes` counts anything. */
  toleranceTrajetMinutes?: number;
  /** Minutes the arrivals, or the departures, of a grouped arrival may differ before `arriveeGroupee` counts. */
  toleranceArriveeGroupeeMinutes?: number;
  /** Which end of a meal window the break is preferred at: the term `coupureRepasPlacementPrefere` reads it (ADR 0123). */
  placementRepas?: PlacementRepas;
}

/** The four values of the meal-break placement; the default keeps each window's own direction. */
export type PlacementRepas = 'FIN_MIDI_DEBUT_SOIR' | 'DEBUT' | 'FIN' | 'AUCUN';

export interface HardMediumSoftScore {
  /**
   * The level Timefold 2.7 put above hard: negative only when declarative
   * shadow variables loop, which this model has none of — so 0 here. Optional
   * for the same reason as `feasible` below.
   */
  structuralScore?: number;
  hardScore: number;
  mediumScore: number;
  softScore: number;
  /**
   * Sent by the server and missing from here until now: the frontend was blind
   * to this field (OpenAPI contract, `docs/schema/openapi.json`). Declared
   * optional rather than required because the schema carries no `required` for
   * it — asserting a guarantee the contract does not express would be an
   * invention.
   */
  feasible?: boolean;
  zero?: boolean;
}

/**
 * One meal window of the event day, as the solver reads it: a break of
 * `dureeMinutes` must fit entirely inside `debut`–`fin` for whoever works
 * either side of it. Not the twenty-minute legal break — see
 * `CoupureRepasView`.
 */
export interface FenetreRepas {
  /** `midi` / `soir`. */
  libelle: string;
  /** `HH:mm:ss`. */
  debut: string;
  fin: string;
  dureeMinutes: number;
  /**
   * Which end of the window the break is preferred at: `true` at midday, where
   * the stands have just opened, `false` in the evening, eaten early so they
   * reopen (issue #596).
   */
  auPlusTard?: boolean;
  /** `true` when the edition's placement is « aucun »: no end is preferred and the soft term is silent. */
  sansPlacement?: boolean;
  /**
   * The one day this window governs (`AAAA-MM-JJ`), `null` for every day. A
   * consigne restating its meal windows sends them dated (issue #4).
   */
  date: string | null;
  /** For an undated window, the dates a dated one replaces it on. */
  datesExclues: string[];
}

/** How many créneaux one animateur may hold on one typologie, over the whole edition (issue #594). */
export interface QuotaTypologie {
  typologie?: string;
  maxCreneaux?: number;
}

export interface PlanningEvenement {
  constraintsDesactivees?: ConstraintToggle[];
  parametresLegaux?: ParametresLegaux[];
  parametresQualite?: ParametresQualite[];
  /** Only the typologies that carry a cap; empty when the edition caps nothing. */
  quotasTypologies?: QuotaTypologie[];
  /** The edition's meal windows, as `coupureRepasObligatoire` reads them; empty when none applies. */
  fenetresRepas?: FenetreRepas[];
  verrouillages?: VerrouillagePlanning[];
  dateDebutFestival?: string | null;
  animateurs: Animateur[];
  postes: PosteAffectation[];
  contraintesAdHoc?: ContrainteAdHoc[];
  score: HardMediumSoftScore | null;
}

/** A seat of {@link CompactPlanning}: its stand, timeslot and animateur by id. */
export interface CompactSeat {
  id: string;
  standId: string | null;
  creneauId: number | null;
  animateurId: string | null;
  verrouille: boolean;
  dureeEffectiveMinutes: number;
  heureDebutEffective: string | null;
  heureFinEffective: string | null;
  suiteDe: string | null;
}

/**
 * `/api/planning/persisted`: the persisted plan with every stand,
 * timeslot and animateur written once, the seats naming them by id. Rebuilt
 * into a {@link PlanningEvenement} by `PlanningStateService`.
 */
export interface CompactPlanning {
  constraintsDesactivees?: ConstraintToggle[];
  parametresLegaux?: ParametresLegaux[];
  parametresQualite?: ParametresQualite[];
  quotasTypologies?: QuotaTypologie[];
  fenetresRepas?: FenetreRepas[];
  verrouillages?: VerrouillagePlanning[];
  dateDebutFestival?: string | null;
  animateurs: Animateur[];
  stands: Stand[];
  creneaux: Creneau[];
  postes: CompactSeat[];
  contraintesAdHoc?: ContrainteAdHoc[];
  score: HardMediumSoftScore | null;
}

export interface ConstraintDiagnostic {
  name: string;
  score: string;
  matchCount: number;
  /** One human-readable line per match, only populated for HARD constraints. */
  violations: string[];
}

/**
 * Why a planning cannot be filled, in business terms:
 * - `CRENEAU_SOUS_EFFECTIF`: an open créneau demands more seats than there are
 *   available animateurs for it. Competence (appreciation) is no longer part
 *   of this capacity check: it is a medium constraint now, not a coverage
 *   requirement — any available animateur can literally be assigned to any
 *   stand, just penalised on a mismatch.
 * - `CONTRAINTES_AD_HOC_CONTRADICTOIRES`: two hand-entered exceptions that
 *   cannot both hold, whatever the solver does. Refused at entry time, so this
 *   only ever reports what was recorded before that check existed or imported
 *   in one go — `contrainteIds` names the exceptions to arbitrate.
 * - `PLAFOND_JOURS_CONSECUTIFS`: the cap on days worked in a row against the
 *   grid, or the plan in place, on its worst window of (cap + 1) days. `date`
 *   is the window's first day, `demande` and `capacite` are person-days, not
 *   seats. `CRITIQUE` only on a proof under the hard rule; an `ELEVE` one is a
 *   warning and leaves `feasible` true.
 */
export type TypeCauseInfaisabilite =
  'CRENEAU_SOUS_EFFECTIF' | 'CONTRAINTES_AD_HOC_CONTRADICTOIRES' | 'PLAFOND_JOURS_CONSECUTIFS';

/** `CRITIQUE` = no coverage possible at all; `ELEVE` = partial coverage only. */
export type SeveriteInfaisabilite = 'CRITIQUE' | 'ELEVE';

/**
 * One ranked reason the plan is not feasible, carrying the concrete entities
 * involved so the UI can badge the matching rows.
 *
 * `creneauId` is declared as a string because it is only ever compared or
 * displayed here; the backend serialises a `Long`, so always normalise both
 * sides with `String(...)` before matching it against `Creneau.id` (a number).
 */
export interface CauseInfaisabilite {
  type: TypeCauseInfaisabilite;
  severite: SeveriteInfaisabilite;
  /** Ready-to-display French sentence, built server-side. */
  message: string;
  creneauId: string | null;
  date: string | null;
  heureDebut: string | null;
  heureFin: string | null;
  /** Stands concerned, empty on a cause that names none. */
  standIds: string[];
  /** Ad hoc constraints concerned, empty on a cause that names none. */
  contrainteIds: string[];
  demande: number;
  capacite: number;
  manque: number;
  /** What to do about it, most likely gesture first — see {@link ActionType}. */
  actions?: ActionType[];
}

/**
 * One action of the playbook of blocking problems, positioned on what the
 * problem names: a navigation to the screen that makes the gesture, never a
 * write. Written server-side in French, like the causes it answers.
 */
export interface ActionType {
  /** Stable code, the one an MCP client reads. */
  code: string;
  /** The words of the button. */
  libelle: string;
  /** Why this gesture — for a rule's first, its remediation word for word unless it speaks of the weight. */
  explication: string;
  route: string;
  /** Query parameters positioning the target screen; empty when the problem names nothing precise. */
  parametres: Record<string, string>;
}

/**
 * Plain-language capacity check: is there even a theoretical chance to fill
 * every seat, regardless of solver time? `message` is ready to show as-is to
 * a non-technical user, and `causes` details it, sorted most severe first and
 * capped server-side — `totalCauses` counts them all, so the UI can say
 * "+N autres".
 *
 * Available without solving, from `GET /api/feasibility`, and also embedded in
 * the post-solve diagnostics.
 */
export interface FeasibilityReport {
  feasible: boolean;
  /** Worst single-créneau shortfall, `0` when no créneau is short-staffed. */
  manqueAnimateurs: number;
  causes: CauseInfaisabilite[];
  totalCauses: number;
  /** Blocking causes, counted before the cap on `causes`. */
  causesCritiques: number;
  /** The others, counted before that same cap. */
  causesElevees: number;
  message: string;
}

/**
 * Payload of a solve job: score, unfilled seats and feasibility.
 * Deliberately excludes the solved planning itself (animateurs/stands/
 * créneaux/postes) — that payload can reach several dozens of MB and is
 * consulted through the dedicated screens instead, which load it from
 * `/api/planning/persisted`.
 *
 * `hardScore` is the hard score actually reached by this solve, distinct from
 * `faisabilite`: the latter is a cheap, optimistic pre-solve capacity estimate
 * that can say "réalisable" for a plan the solver still could not bring to
 * zero hard (see the backend `FeasibilityAnalyzer` javadoc). Whether the plan
 * actually in hand is fully legal/staffed is `hardScore === 0`, not
 * `faisabilite?.feasible`.
 */
export interface PlanningDiagnostic {
  score: string;
  postesNonPourvus: number;
  contraintes: ConstraintDiagnostic[];
  faisabilite: FeasibilityReport | null;
  hardScore: number;
  contraintesAdHocEnCause: ContributionAdHoc[];
  /**
   * The score with the floors taken out — the raw score minus, level by
   * level, what the rules read as a floor cost (see
   * {@link PlancherContrainte}). Same format as `score`, equal to it when
   * nothing is a floor: the part a solve can actually move. Null when the
   * plan carries no score.
   */
  scoreHorsPlancher: string | null;
  /** Constant part of the medium score, signed like it (−5000 for a floor of five thousand points). */
  plancherMedium: number;
  plancherSoft: number;
  /** Where the breaches concentrate (issue #496) — see {@link ConstraintsView.pivotEcarts}. */
  pivotEcarts: CellulePivot[];
  /** The score read out in a few French sentences — see {@link ScoreSentence}. */
  lecture: ScoreSentence[];
}

/** What a sentence of the reading of the score talks about, in its fixed order. */
export type ReadingSubject =
  | 'VERDICT'
  | 'COUVERTURE'
  | 'ORGANISATION'
  | 'PLANCHER'
  | 'CONFORT'
  | 'AJUSTEMENTS'
  | 'COMPARAISON';

/** How a sentence of the reading is coloured. */
export type ReadingTone = 'OK' | 'INFO' | 'ATTENTION' | 'BLOQUANT';

/**
 * One sentence of the reading of the score, written server-side in French
 * from templates (never translated: like the feasibility causes, it is a
 * server message). Rules are named by their short label, days by their date,
 * never a person.
 */
export interface ScoreSentence {
  sujet: ReadingSubject;
  niveau: ReadingTone;
  texte: string;
  /** Links on words of `texte`, in the order those words appear. */
  liens: ReadingLink[];
}

/** A link inside a sentence of the reading: `texte` appears verbatim in the sentence. */
export interface ReadingLink {
  texte: string;
  route: string;
  parametres: Record<string, string>;
  fragment: string | null;
}

/**
 * One hand-entered exception the last analysis found still violated, most
 * violated first. What turns "affectationForcee: 12" into a list of exceptions
 * to arbitrate: a hard-negative solve names the rule, this names which of the
 * user's own exceptions the solver could not honour.
 */
export interface ContributionAdHoc {
  contrainteId: string;
  type: TypeContrainteAdHoc;
  raison: string | null;
  /** Number of matches this exception accounts for. */
  violations: number;
  /** Names of the solver rules it broke, usually one. */
  contraintes: string[];
}

/**
 * One constraint's impact on a single poste, from `/api/postes/{id}/explication`
 * or `/api/jour-j/postes/{id}/suggestions` — either a violation it is party to,
 * or an entry meaning it has no match involving that poste. "Respectée" only
 * means no violation was found for this poste, not that the constraint is
 * even applicable to it — never present it as a positive endorsement.
 */
export interface ContrainteImpact {
  name: string;
  niveau: NiveauContrainte | null;
  categorie: string | null;
  description: string | null;
  matchCount: number;
  /** One human-readable line per match, empty when not violated. */
  details: string[];
}

/** `/api/postes/{posteId}/explication`: per-assignment explainability ("Pourquoi lui ?"). */
export interface AffectationExplanation {
  posteId: string;
  /** The poste's current occupant, `null` when unassigned. */
  animateurId: string | null;
  score: HardMediumSoftScore;
  contraintesViolees: ContrainteImpact[];
  contraintesRespectees: ContrainteImpact[];
}

/**
 * One viable replacement proposed by the repair assistant: only ever a
 * candidate that leaves the plan's hard score no worse *and* breaks no hard
 * rule on the seat it takes, so `violationsIntroduites` never holds a `HARD`
 * one.
 */
export interface SuggestionReparation {
  animateurId: string;
  scoreApres: HardMediumSoftScore;
  /** `scoreApres - scoreAvant`: the greater, the better the repair. */
  delta: HardMediumSoftScore;
  violationsResolues: ContrainteImpact[];
  violationsIntroduites: ContrainteImpact[];
}

/**
 * `/api/jour-j/postes/{posteId}/suggestions`: viable replacements for one
 * poste, best impact first, nothing persisted.
 *
 * The search is bounded — `candidatsEvalues` of the `candidatsEligibles` were
 * actually simulated. When the two differ the list is the best of what was
 * seen, not an exhaustive answer, and the UI has to say so.
 */
export interface SuggestionsReparation {
  posteId: string;
  animateurActuelId: string | null;
  scoreAvant: HardMediumSoftScore;
  contraintesVioleesAvant: ContrainteImpact[];
  candidatsEligibles: number;
  /** Rank of the first eligible candidate this answer simulated. */
  depuis: number;
  /** How many this answer simulated, from `depuis`. */
  candidatsEvalues: number;
  plafond: number;
  suggestions: SuggestionReparation[];
}

/**
 * `/api/animateurs/{id}/placements-possibles`: the empty seats one person
 * passes the hard rules on, best gain first. `evaluatedSeats` of the
 * `eligibleSeats` were simulated; when `truncated` the list is the best of
 * what was seen. `reason` says why it is empty.
 */
export interface PlacementSearch {
  animateurId: string;
  scoreBefore: HardMediumSoftScore | null;
  emptySeats: number;
  eligibleSeats: number;
  evaluatedSeats: number;
  cap: number;
  truncated: boolean;
  reason: PlacementEmptyReason | null;
  placements: PlacementOption[];
}

export type PlacementEmptyReason =
  'NO_PLAN' | 'UNAVAILABLE_ALL_PERIOD' | 'NO_EMPTY_SEAT' | 'NO_SEAT_FITS';

/** One empty seat the person fits; `dayMinutes` is what they already work that day. */
export interface PlacementOption {
  posteId: string;
  standId: string | null;
  date: string;
  heureDebut: string | null;
  heureFin: string | null;
  dayMinutes: number;
  scoreApres: HardMediumSoftScore;
  delta: HardMediumSoftScore;
  violationsResolues: ContrainteImpact[];
  violationsIntroduites: ContrainteImpact[];
}

/** One hard-constraint match, as a sentence and as the objects it names; any id may be null. */
export interface ViolationReference {
  texte: string;
  animateurId: string | null;
  standId: string | null;
  creneauId: number | null;
}

export interface ConstraintView {
  name: string;
  niveau: NiveauContrainte;
  categorie: string;
  description: string;
  /** The rule in a few words of the organiser's language — never the technical name. */
  libelleCourt?: string;
  /** Display group the rules screen lists the rule under with its siblings; absent when it stands alone. */
  groupe?: string | null;
  /** What to do when this rule is in default, most likely gesture first; see {@link ActionType}. */
  actions?: ActionType[] | null;
  /**
   * What an organiser can do about this rule being in default — hire, open a
   * stand later, vet somebody, lower a weight. The pivot of issue #496 says
   * where the breaches concentrate; this says what to do about them, which a
   * count on its own never did. Absent on an older payload.
   */
  remediation?: string;
  actif: boolean;
  /**
   * The rule founds the plan in law (« Légal (…) »), in the minors' safety
   * policy (« Sécurité (mineurs) ») or in the meal rule the event is built on
   * (« Organisation (repas) »). Switching one off lets the solver return a plan
   * scoring zero hard that still breaks the Code du travail — or holds a
   * ten-hour day with no meal break — so the UI confirms first; see
   * `LegalDisableDialog`.
   */
  protegee: boolean;
  /**
   * Among the protected rules, the ones an article of the Code du travail
   * actually founds. The others are the organiser's own — no less binding on
   * them, but switching one off does not make the plan unlawful, and the
   * confirmation must not claim it does.
   */
  legale: boolean;
  /**
   * Whether the catalogue ships this rule **on**. A rule shipped off (issue
   * #595) is not a rule somebody switched off: the « règle légale ou de
   * sécurité désactivée » banner skips it, the Contraintes screen still says
   * it is off, and turning it back on is a click like any other.
   */
  activeByDefault?: boolean;
  /**
   * The rule is one of those meant to be **dosed** rather than switched off:
   * the MEDIUM rules of « Qualité d'organisation », the only ones whose
   * relative importance genuinely varies from one organiser to the next.
   */
  dosable: boolean;
  /**
   * The edition chooses this rule's level (ADR 0106, 0111): an organisation
   * rule — never a legal, assignment, ad hoc or lock rule, nor a soft
   * preference. `niveau` stays the catalogue's own.
   */
  niveauReglable?: boolean;
  /**
   * The rule this one is a scoring term of, `null` when it stands on its own:
   * a term has no row on the rules screen, it is read through that rule
   * (ADR 0123).
   */
  termeDe?: string | null;
  /** The level the rule has on this edition; null when it is not the edition's to choose. */
  niveauChoisi?: NiveauRegle | null;
  /** What one match of the rule is worth on the next solve at the level it scores on (1 to 500 — ADR 0057). */
  poids: number;
  score: string | null;
  matchCount: number | null;
  /** One human-readable line per match, only populated for HARD constraints. */
  violations: string[];
  /**
   * How many items the rule evaluated on the last analysis, at its own grain
   * (seats, stand × créneau groups, consecutive pairs…) — the denominator of
   * `plancher.ratio`. Null for a hard rule, for a rule whose match count is
   * not per item, and when never analysed.
   */
  postesEvalues: number | null;
  /**
   * Set when the rule matched at least 95 % of what it evaluated: its points
   * are a floor no solve will move, usually because a referential data is
   * missing altogether. Reported, never acted on — the rule stays active.
   */
  plancher: PlancherContrainte | null;
  /** The same lines with the ids they name, so a screen can open the fiche in question. */
  references: ViolationReference[];
  /**
   * The settings this rule reads, each with the value the edition stored and
   * the form that changes it, in reading order. Empty for most rules: one
   * measuring the plan against the referential, or against an article of the
   * Code du travail, has no field to fill. Absent on an older payload.
   */
  parametres?: ParametreContrainte[];
  /**
   * The three stands and timeslots gathering most of this rule's breaches on
   * the last analysis, most first — where the Problèmes card says the rule
   * bites. Ids only; empty when never analysed or when the breaches name no
   * place. Absent on an older payload.
   */
  hotspots?: Hotspot[];
}

/** One place a rule bites: a stand on a timeslot of a day, or whatever part of it the breaches name. */
export interface Hotspot {
  standId?: string | null;
  /** ISO date. */
  date?: string | null;
  /** The timeslot the Journée opens the Siège panel on. */
  creneauId?: number | null;
  /** Breaches of the rule naming this place. */
  ecarts: number;
}

/**
 * One setting a rule reads: what the settings form calls it, what it is set
 * to, and where to change it. Never the weight — that has its own field on
 * this screen and arbitrates between rules rather than saying what one
 * measures.
 */
export interface ParametreContrainte {
  /** The field's own label on the form, word for word. */
  libelle: string;
  /** The stored value, already formatted by the server (« 48 h », « oui », « 8 jours »). */
  valeur: string;
  /** Angular route of the form. */
  lien: string;
  /** Which tab of it, as the `onglet` query parameter spells it: the tab of the rule. */
  onglet: string;
  /**
   * The setting's key — its field in `ParametresLegaux` or `ParametresQualite`
   * — which « Règles du planning » edits on the rule's row. Absent on an older payload.
   */
  cle?: string;
}

/**
 * A rule read as a floor: what share of its items it matched, and which
 * referential data — when one — explains it, with the screen to enter it.
 */
export interface PlancherContrainte {
  /** matches ÷ evaluated items, 0.95 and above. */
  ratio: number;
  /** Code of the missing data (`SOUHAITS`, `REFERENTS`…), null when none explains the floor. */
  motif: string | null;
  /** The sentence to show, in the server's language like the rule descriptions. */
  libelle: string;
  /** Angular route of the entry screen, null when there is no data to enter. */
  lien: string | null;
}

export interface ConstraintsView {
  analysedAt: string | null;
  scoreGlobal: string | null;
  postesNonPourvus: number | null;
  faisabilite: FeasibilityReport | null;
  /** Hard score of the last analysed solve; see {@link PlanningDiagnostic.hardScore}. */
  hardScore: number | null;
  contraintes: ConstraintView[];
  /** Empty when the plan honours every exception, and when nothing was ever analysed. */
  contraintesAdHocEnCause: ContributionAdHoc[];
  /** See {@link PlanningDiagnostic.scoreHorsPlancher}; null when never analysed. */
  scoreHorsPlancher: string | null;
  plancherMedium: number | null;
  plancherSoft: number | null;
  /**
   * Where the breaches concentrate (issue #496): one cell per constraint and
   * per key of an axis. Only the cells carrying at least one breach are sent —
   * the table of zeroes is drawn here. Empty until something is analysed.
   */
  pivotEcarts: CellulePivot[];
  /** The reading of the score of that analysis; empty until something is analysed. */
  lecture: ScoreSentence[];
  /** The seats changed after this analysis: its reading no longer describes the plan in place. */
  planChangedSince: boolean;
}

/** The axes a pivot of the breaches can be read against. */
export type AxePivot = 'JOUR' | 'STAND' | 'ANIMATEUR';

/**
 * One cell of the pivot: how many matches of `contrainte` name `cle` on `axe`.
 * `cle` is an ISO date on `JOUR`, a stand id or an animateur id otherwise —
 * ids, never names, so the screen resolves the labels from its referential.
 */
export interface CellulePivot {
  contrainte: string;
  axe: AxePivot;
  cle: string;
  ecarts: number;
}

/**
 * `/api/parametres/legal`: admin-configurable legal parameters, consumed by
 * the `dureeHebdomadaireMax` hard constraint (adults' ceiling and minors').
 *
 * Both are ordre public ceilings, refused above their legal maximum by the
 * server (`ReferenceDataService.updateParametresLegaux`); a lower, more
 * protective value stays free.
 *
 * - `dureeHebdomadaireMaxMinutes`: 48 h (2880 min) by default — Code du travail
 *   art. L3121-20 alone. The Convention collective de l'Animation (ÉCLAT, IDCC
 *   1518) used to be cited here at art. 5.2, which is about rest days; the
 *   organisation has since confirmed it does not fall under that convention.
 * - `dureeHebdomadaireMaxMineurMinutes`: 35 h (2100 min) by default — Code du
 *   travail art. L3162-1 (art. D4153-3 under 16).
 */
export interface ParametresLegaux {
  /** When this section was last written: sent back by the write as its precondition (issue #362); `null` or absent checks nothing. */
  modifieLe?: string | null;
  dureeHebdomadaireMaxMinutes: number;
  dureeHebdomadaireMaxMineurMinutes: number;
  /** Minimum gap (minutes) between two same-day vacations of one animateur. Default 30. */
  /** Minimum daily rest (minutes) between two calendar days, all animateurs. Default 660 (11h, art. L3131-1). */
  reposQuotidienMinimalMinutes: number;
  /**
   * How long the legal break lasts — one duration for the whole edition
   * (ADR 0048). The twenty minutes of art. L3121-16 are a floor of ordre
   * public, refused below by the server; a minor's thirty (art. L3162-3) are
   * applied when the break is read rather than stored, so an edition granting
   * twenty-five gives twenty-five to its adults and thirty to its minors.
   * Above the floor the organiser is free: a thirty-minute relay is easier to
   * organise than a twenty-minute one (issue #592).
   */
  dureePauseMinutes: number;
  /**
   * The meal break: how long it lasts, and the midday and evening windows it
   * must fall in — the rule `coupureRepasObligatoire` judges (issue #438).
   * Not a legal obligation, but the rule the organisation sets itself, so it
   * travels with the parameters the organiser looks for here. Times as HH:MM.
   */
  coupureRepasMinutes: number;
  coupureRepasMidiDebut: string;
  coupureRepasMidiFin: string;
  coupureRepasSoirDebut: string;
  coupureRepasSoirFin: string;
  /**
   * When the evening starts for the Équité screen (HH:MM): the minutes of a
   * poste past this hour are its evening hours. The organisation's rule, not
   * the law's — a minor's legal night is not settable.
   */
  heureDebutSoiree: string;
  /**
   * How long one vacation may run before the grid check warns (minutes).
   * Default 6 h, the art. L3121-16 threshold at which a break becomes
   * mandatory — a vacation under it never needs an internal one.
   */
  dureeVacationMaxMinutes: number;
}

export type SeveriteGrille = 'ERREUR' | 'AVERTISSEMENT';

export type TypeAnomalieGrille =
  | 'CRENEAU_INCOMPLET'
  | 'DUREE_NULLE'
  | 'DOUBLON'
  | 'REPOS_QUOTIDIEN_IMPOSSIBLE'
  | 'TROU_DANS_LA_JOURNEE'
  | 'VACATION_TROP_LONGUE'
  | 'DATE_ISOLEE'
  | 'VACATION_JOUR_FERIE';

export interface AnomalieGrille {
  severite: SeveriteGrille;
  type: TypeAnomalieGrille;
  date: string | null;
  message: string;
}

/** `GET /api/creneaux/controle`: the grid's verdict. */
export interface RapportGrille {
  nombreCreneaux: number;
  anomalies: AnomalieGrille[];
  ouvertures: AnomalieOuverture[];
  /** `null` when there is nothing to judge — no stand, or no créneau. */
  faisabilite: FeasibilityReport | null;
}

/** `GET /api/creneaux/diagnostic`: what the grid holds — how many, over which dates, how many relays. */
export interface DiagnosticGrille {
  nombreCreneaux: number;
  premiereDate: string | null;
  derniereDate: string | null;
  explication: string;
  /** The dates of the grid falling on a public holiday, named. */
  joursFeries: PublicHoliday[];
}

/** A recurrence rule as `POST /api/generateur-creneaux/apercu` reads it (source `RECURRENCE`). */
export interface RegleRecurrence {
  jours: TypeJoursHoraire;
  dateDebut: string | null;
  dateFin: string | null;
  joursSemaine: JourSemaine[];
  dates: string[];
  exclusions: string[];
  fenetres: FenetreHoraire[];
}

/** A derivation of the grid from the stands' hours, as `POST /api/generateur-creneaux/apercu` reads it (source `STANDS`). */
export interface DerivationRequest {
  dateDebut: string;
  dateFin: string;
  /** `00:00` reads as midnight: the last créneau then crosses it. */
  heureFermeture: string;
  dureeMinimaleMinutes: number;
  remplacer: boolean;
}

/** One cut of one day, and the first stands whose windows start or end there. */
export interface CoupureDerivation {
  date: string;
  heure: string;
  standIds: string[];
  nombreStands: number;
}

/** Where a generation reads its timeslots from (ADR 0126). */
export type SourceGeneration = 'GABARITS' | 'STANDS' | 'RECURRENCE';

/** One generation to preview or apply: the source, and the part of the request that source reads. */
export interface DemandeGeneration {
  source: SourceGeneration;
  /** For `RECURRENCE`. */
  recurrence?: RegleRecurrence;
  /** For `STANDS`; `remplacer` there puts the derived grid in place of the whole grid. */
  derivation?: DerivationRequest;
}

/**
 * What a generation produced (or would), and the verdict on the resulting
 * grid. `application` is filled for the gabarits, `coupures` and
 * `joursSansFenetre` for the stands.
 */
export interface Generation {
  source: SourceGeneration;
  nombreGeneres: number;
  creneaux: Creneau[];
  application?: RapportApplication | null;
  coupures: CoupureDerivation[];
  joursSansFenetre: string[];
  controle: RapportGrille;
}

/* ------------------------------ Templates of the timeslot generator (ADR 0126, born as the templates of ADR 0032) ------------------------------ */

/** One vacation of a template: its hours. */
export interface VacationType {
  heureDebut: string;
  heureFin: string;
}

/** A named template (« gabarit ») — « Jour normal », « Nocturne » — the vacations of one kind of day. */
export interface Gabarit {
  id?: number | null;
  nom: string;
  vacations: VacationType[];
  /** The store's write stamp, sent back as the precondition of an edit (issue #362). */
  modifieLe?: string | null;
}

/** One date governed by one template. */
export interface AffectationGabarit {
  date: string;
  gabaritId: number;
}

/** Templates, calendar, and the dates whose créneaux no longer match their template. */
export interface EtatGenerateur {
  gabarits: Gabarit[];
  calendrier: AffectationGabarit[];
  datesEnEcart: string[];
  /**
   * Dates under a consigne (issue #4): the templates ignore them — neither
   * drift nor deletion — and the calendar shows them as such rather than as
   * « en écart ». A date in both lists reads « sous consigne » only.
   */
  datesSousConsigne: string[];
}

/** What applying the calendar does or would do, and the verdict on the resulting grid. */
export interface RapportApplication {
  conserves: number;
  crees: number;
  supprimes: number;
  creneauxSupprimes: Creneau[];
  supprimesAvecPostes: Creneau[];
  postesSupprimes: number;
  datesEnEcart: string[];
  aucunChangement: boolean;
  controle: RapportGrille;
}

/** The templates a grid implies, and the calendar mapping its dates onto them. */
export interface ReconnaissanceGabarits {
  gabarits: Gabarit[];
  calendrier: AffectationGabarit[];
}

/** The edition's solve settings, as a `PUT /api/parametres/calcul` sends them. */
export interface ParametresSolveur {
  /** When this section was last written: sent back by the write as its precondition (issue #362); `null` or absent checks nothing. */
  modifieLe?: string | null;
  /** Mails the outcome of a finished solve to the admin address (off by default). */
  mailFinResolution: boolean;
}

/** What the operator decided for every edition: the solve budget, and the ceiling a launch may ask for. */
export interface SolverBudgetBounds {
  defaultSecondsLimit: number;
  /** Stop once a feasible planning has not improved for this long; 0 = never. */
  defaultPlateauSeconds: number;
  maxSecondsLimit: number;
}

/** `GET /api/parametres/calcul`: the edition's mail switch, with the instance's solve budget. */
export interface SolverSettingsView {
  /** When this section was last written: sent back by the write as its precondition (issue #362); `null` or absent checks nothing. */
  modifieLe?: string | null;
  mailFinResolution: boolean;
  instance: SolverBudgetBounds;
}

/**
 * `GET /api/branding` — the identity this deployment wears. Read once before
 * the application bootstraps: the product name goes in the browser tab and in
 * every page title, the logo in the toolbars, the accent colour into the
 * `--app-accent` custom property.
 *
 * <p>An empty `logoUrl` means "show no logo", never "show a default one": one
 * instance per customer, and no customer inherits another's mark.</p>
 */
export interface Branding {
  /** Never empty: the server falls back to a neutral name rather than to nothing. */
  productName: string;
  /** Customer this instance is deployed for; empty when the deployment did not say. */
  organisation: string;
  logoUrl: string;
  /** Any CSS colour; empty leaves the compiled Material accent in place. */
  accentColor: string;
  /** Full-size mascot; empty disables the easter egg that shows it. */
  mascotUrl: string;
  /** Same mascot cut out small; empty falls back to a Material icon. */
  mascotIconUrl: string;
  /** Address the help page names for support; empty hides that paragraph and its link. */
  supportEmail: string;
}

/**
 * `GET /api/mentions-legales` — deployment-specific facts of the legal notice.
 * Every field is an empty string when the deployment did not configure it; the
 * page then says what is missing rather than inventing it.
 */
export interface MentionsLegales {
  editeur: string;
  directeurPublication: string;
  hebergeur: string;
  contact: string;
  /** Data controller when it differs from the publisher; empty falls back to it. */
  responsableTraitement: string;
  baseLegale: string;
  conservation: string;
  /**
   * Whether this deployment actually runs Cloudflare Web Analytics / sends
   * error reports to a Sentry-protocol endpoint. The privacy notice describes
   * only the tools that are on: naming a processing that does not happen —
   * a transfer outside the EU, for the first one — costs the credit of every
   * other sentence on that page.
   */
  mesureAudience: boolean;
  suiviErreurs: boolean;
  /**
   * The deployment declared itself a demo or test bench (`LEGAL_DEMO_INSTANCE`).
   * Not rendered: the deployment check script reads it to know whether empty
   * mandatory mentions are a defect.
   */
  demoInstance: boolean;
  /** The accessibility statement of this deployment — empty strings for what it did not state. */
  accessibilite: DeclarationAccessibilite;
}

/** The three states of the RGAA statement; empty when the deployment states none. */
export type EtatAccessibilite = 'totale' | 'partielle' | 'non' | '';

export interface DeclarationAccessibilite {
  etat: EtatAccessibilite;
  dateAudit: string;
  contenusNonAccessibles: string;
  /** Where to report a barrier: the general contact when not stated apart. */
  signalement: string;
}

/** Ordre public ceiling for adults, in hours (Code du travail art. L3121-20). */
export const DUREE_HEBDOMADAIRE_MAX_HEURES = 48;

/** Ordre public ceiling for minors, in hours (Code du travail art. L3162-1). */
export const DUREE_HEBDOMADAIRE_MAX_MINEUR_HEURES = 35;

/**
 * A day whose opening span passes this is flagged — display only, no rule reads it.
 * Same value as `PlanningHoursService.SEUIL_AMPLITUDE_MINUTES` on the server (12 h).
 */
export const AMPLITUDE_ELEVEE_HEURES = 12;

export type JobType = 'SOLVE' | 'SOLVE_INCREMENTAL';
/**
 * `QUEUED` waits for the solver without holding it; `PENDING` already holds it.
 * `INTERROMPU` is a job the server was running when it stopped: terminal, since
 * nothing will ever finish it. After a full restart its run is lost; when the
 * container stopped under it (graceful stop, live reload) its partial plan was
 * kept only if better than the persisted one, and `error` says which (see
 * SolverJobService on the backend).
 */
export type JobStatus =
  'PENDING' | 'QUEUED' | 'RUNNING' | 'COMPLETED' | 'FAILED' | 'CANCELLED' | 'INTERROMPU';

/** `/api/jobs/...` view: the server owns the solver state, elapsed included. */
export interface JobView {
  message?: string;
  id: string;
  type: JobType;
  status: JobStatus;
  /** Edition the job was submitted for — the one its result is written to. */
  editionId: string | null;
  /** Display name of that edition, resolved server-side at submit time. */
  editionNom: string | null;
  secondsLimit: number | null;
  /** The feasible-plateau bailout the job runs under, 0 for none. */
  plateauSeconds?: number | null;
  /** Where a full solve was asked to start from (issue #174); null for an incremental job. */
  reamorcage?: Reamorcage | null;
  submittedAt: string;
  startedAt: string | null;
  finishedAt: string | null;
  elapsedSeconds: number;
  /**
   * Seconds into the run at which the best plan first became feasible — usable,
   * every hard rule held — or null until it does. From there the solver only
   * improves quality, and stopping keeps that plan.
   */
  feasibleAtSeconds?: number | null;
  /** Whether the search runs on the instance's compute machine rather than here (ADR 0086). */
  remote?: boolean;
  /** Where a remote solve under way stands; null for a solve run here, and once the job is over. */
  remoteStage?: RemoteStage | null;
  /**
   * Whether the reader may see the job's edition. False: the solver is busy for
   * an edition outside their rights — no name, no author, and their own
   * entries stay open.
   */
  editionVisible?: boolean;
  /** Who launched it (an account's name); null when unknown or out of the reader's rights. */
  lancePar?: string | null;
  /** Who stopped it; null while nobody did. */
  arretePar?: string | null;
  arreteLe?: string | null;
  error: string | null;
  result: unknown;
}

/** `PREPARING` until the worker has taken the problem — the time budget does not run yet. */
export type RemoteStage = 'PREPARING' | 'SOLVING';

/** `GET /api/machine-calcul`: whether a full solve may run on the permanent worker instead of here (ADR 0086). */
export interface MachineCalcul {
  /** False: the instance has no worker, and nothing of it is shown. */
  configured: boolean;
  remoteByDefault: boolean;
}

/**
 * One sample of the running solve's score curve (issue #304): how long the
 * solver had been running, and the best score it had reached by then. Three
 * levels kept apart, never merged — a hard score at -36 and a soft one at
 * -400 000 share no scale, and it is the hard one that decides feasibility.
 */
export interface ScorePoint {
  tempsMs: number;
  hard: number;
  medium: number;
  soft: number;
}

/**
 * The curve of the solve currently running (or of the last one, until the next
 * starts). Read whole from `GET /api/jobs/score`, and pushed point by point as
 * `score` events of `/api/jobs/stream`.
 */
export interface ScoreTrace {
  jobId: string;
  /** Edition that run writes to: the curve is only shown on that edition. */
  editionId: string | null;
  /** Moves whenever the series stops being an append-only extension of itself. */
  generation: number;
  /** Current sampling interval, which widens as a long run is decimated. */
  intervalleMs: number;
  /**
   * How long the run has been going — the curve's right edge, and the only
   * thing that can show a plateau: Timefold announces a new best score *only
   * when it strictly improves*, so a solve that stops progressing stops
   * producing points entirely. Read from the points alone, such a run would
   * draw as if it were still climbing. Frozen once the run is over.
   */
  dureeMs: number;
  /** True once the run is over, whichever way it ended. */
  termine: boolean;
  points: ScorePoint[];
}

/**
 * One event day of `GET /api/staffing`: what its generated seats demand.
 * `heures` are person-hours, `sieges` the number of postes that day.
 */
export interface JourStaffing {
  date: string;
  jour: number;
  standsOuverts: number;
  sieges: number;
  heures: number;
  /** Seats open at the same instant, at the busiest moment of the day. */
  picSimultane: number;
  /**
   * Same peak over intervals extended by the legal break between two
   * vacations — the exact minimum number of distinct animateurs the day needs.
   */
  picAvecPause: number;
  /** What the meal windows force; 0 when `coupureRepasObligatoire` is switched off. */
  picRepas: number;
  /**
   * The distinct animateurs the day provably needs: the peak above, or the
   * day's hours over the daily legal ceiling when a long, flat day demands
   * more people than its peak shows.
   */
  minimumJour: number;
  /** Known animateurs not declaring that day off. Equals the pool while nothing is declared. */
  disponibles: number;
  /** How many of `effectifReference` may be away that day with the day still held. */
  absentsMax: number;
  /**
   * How many of the day's people must be adults: all of them on a public
   * holiday, otherwise the peak of the seats no minor may hold (stand reserved
   * to adults, night of a 16-17 year old).
   */
  majeursRequis: number;
}

/**
 * One ISO week of `GET /api/staffing`: the window the workload and rotation
 * bounds are proved inside. An event-wide aggregate proves nothing — the hours
 * of a week can only be covered by the people working that week.
 */
export interface SemaineStaffing {
  /** ISO label, e.g. `2026-W28`. */
  semaine: string;
  /** Monday of that week, so the label needs no parsing. */
  debut: string;
  /** Event days the week holds. */
  jours: number;
  /** How many of them one animateur may work — six at most (art. L3132-1). */
  joursTravaillables: number;
  heures: number;
  /** Weekly ceiling, capped by `joursTravaillables` × the daily ceiling. */
  capaciteHeuresParAnimateur: number;
  chargeTotal: number;
  /** Sum of the days' `minimumJour`: the (animateur, jour travaillé) pairs required. */
  joursPersonne: number;
  rotationTotal: number;
  /**
   * Person-days of unavailability `effectifReference` people can absorb that
   * week beyond the rest day a full week owes everybody anyway.
   */
  budgetIndisponibilites: number;
  /** Days the known animateurs declared off that week beyond that free rest day. */
  indisponibilitesAuDela: number;
}

/** Which bound `GET /api/staffing` ended up retaining for `minimumTotal`. */
export type BorneStaffing =
  | 'PIC_SIMULTANE'
  | 'PIC_AVEC_PAUSE'
  | 'CHARGE_HORAIRE'
  | 'ROTATION_JOURS'
  | 'COUPURE_REPAS'
  | 'ENCHAINEMENT_JOURS'
  | 'REPOS_QUOTIDIEN'
  | 'TRAVAIL_CONTINU'
  | 'PLAFOND_TYPOLOGIE';

/**
 * A referential the edition has not filled in yet, as `GET /api/staffing`
 * names it. The seats need the first two only: without an animateur the
 * bounds are still proven, and only the comparison against a pool is missing.
 */
export type ReferentielManquant = 'STANDS' | 'CRENEAUX' | 'ANIMATEURS';

/**
 * One game category of `GET /api/staffing`: the same bounds, computed on
 * the seats that provably require it, against the animateurs who declare it.
 */
export interface TypologieStaffing {
  typologie: string;
  label: string;
  /** True for the referential's polyvalent typologie, if any. */
  polyvalent: boolean;
  sieges: number;
  heures: number;
  nombreSemaines: number;
  picSimultane: number;
  picAvecPause: number;
  /** What the meal windows force; 0 when `coupureRepasObligatoire` is switched off. */
  picRepas: number;
  chargeTotal: number;
  rotationTotal: number;
  /** The exact cover of this typologie's days, as `StaffingSummary.enchainementTotal`. */
  enchainementTotal: number;
  /** The typologie's `maxCreneauxParAnimateur`, `null` when it carries none. */
  plafondCreneaux?: number | null;
  /** What that cap forces on its own: ⌈sièges ÷ plafond⌉ distinct people. */
  minimumPlafond: number;
  minimumTotal: number;
  borneRetenue: BorneStaffing;
  /**
   * Animateurs declaring this typologie among their competences. Polyvalents
   * are not counted here unless they declared it: a polyvalent is a reinforcement,
   * never a specialist.
   */
  specialistes: number;
  /** What the pool is short of; `0` while no animateur is known at all. */
  manque: number;
}

/**
 * The bottleneck view of `GET /api/staffing`: which game category the plan is
 * short of competent animateurs on. See `StaffingAnalyzer` for the two
 * attribution rules — seats are claimed by a typologie only when their stand
 * proposes it alone, and a polyvalent counts in the typologies they declared
 * plus once in the shared reserve, never in every row.
 */
export interface CompetenceStaffing {
  parTypologie: TypologieStaffing[];
  /** Animateurs holding the polyvalent typologie: dispatchable anywhere, one seat at a time. */
  polyvalents: number;
  /** Seats of stands proposing **several** typologies: claimed by no row. */
  siegesNonAttribues: number;
  /**
   * Seats of stands proposing **no** typologie — the opposite case, and the
   * tightest demand there is: only a polyvalent can hold one. Folded into the
   * polyvalent row when the referential has one, holdable by nobody when it has not.
   */
  siegesReservesAuxPolyvalents: number;
  manqueTotal: number;
  /**
   * The part of `manqueTotal` carried by the polyvalent row itself. No reinforcement
   * absorbs it: that row's pool *is* the reserve.
   */
  manquePolyvalents: number;
  /** `0` means the animateur referential is still empty and nothing was compared. */
  animateursTotal: number;
  /**
   * Whether the referential marks a polyvalent typologie at all. Without one nobody
   * is polyvalent, and `polyvalents: 0` must read as "no such notion here"
   * rather than as a shortage of backup.
   */
  typologiePolyvalenteDefinie: boolean;
  /** Sum of every row's minimum: the team the seats would need if nobody held two typologies. */
  planchersCumules: number;
}

/** Where a check of the staffing floor stands. */
export type VerificationState = 'EN_COURS' | 'TERMINEE' | 'ECHEC';

/** How a check answered: from the exact bound at once, or by a solve of a made-up team. */
export type VerificationMethod = 'BORNE' | 'CALCUL';

/**
 * `POST|GET /api/staffing/verification`: a solve of the edition's seats by a
 * made-up team — `majeurs` adults and `mineurs` minors aged sixteen, available
 * every day, competent everywhere — that says whether `effectif` people
 * suffice. Nothing of the edition's plan is written; the check itself is
 * kept, and the history names it.
 */
export interface StaffingVerification {
  /** The check's id, which the history's lines carry. */
  id: number;
  etat: VerificationState;
  /** `majeurs + mineurs`. */
  effectif: number;
  majeurs: number;
  mineurs: number;
  sieges: number;
  lanceeLe: string;
  termineeLe?: string | null;
  dureeSecondes?: number | null;
  plafondSecondes: number;
  /** `null` until the solve ends. */
  realisable?: boolean | null;
  siegesNonPourvus?: number | null;
  scoreDur?: number | null;
  /** Hard rules the best plan still breaks, by catalogue name, the most broken first. */
  reglesEnDefaut: string[];
  erreur?: string | null;
  methode: VerificationMethod;
  /** The exact minimum the team was compared to; `null` for a check made before the bound answered. */
  minimum?: number | null;
}

/** What one « Et si… » hypothesis of the Besoin screen changes. */
export type HypothesisKind =
  'MAJEURS' | 'MINEURS' | 'STAND_FERME' | 'SIEGE_RETIRE' | 'CRENEAUX_FUSIONNES';

/**
 * One hypothesis of `POST /api/staffing/simulation`; which fields it reads
 * depends on its `type`: `nombre` for a team change (negative for fewer),
 * `standId` and `date` (and the optional `debut`–`fin` window) for a stand,
 * the two consecutive timeslots for a merge.
 */
export interface Hypothesis {
  type: HypothesisKind;
  nombre?: number | null;
  standId?: string | null;
  date?: string | null;
  debut?: string | null;
  fin?: string | null;
  creneauId?: number | null;
  creneauSuivantId?: number | null;
}

/** The bounds the « Et si… » panel compares, and the margins read against them. */
export interface SimulatedBounds {
  picSimultane: number;
  picAvecPause: number;
  picRepas: number;
  chargeTotal: number;
  rotationTotal: number;
  enchainementTotal: number;
  minimumTotal: number;
  majeursMin: number;
  /** The animateurs known. */
  effectif: number;
  /** `effectif − minimumTotal`. */
  marge: number;
  /** The known animateurs adult on the first day. */
  majeurs: number;
  /** `majeurs − majeursMin`. */
  margeMajeurs: number;
}

/** One hypothesis applied alone: its bounds and their gap to the edition's. */
export interface HypothesisEffect {
  hypothese: Hypothesis;
  bornes: SimulatedBounds;
  ecart: SimulatedBounds;
}

/**
 * `POST /api/staffing/simulation`: the bounds of the edition as it stands
 * (`avant`), under every hypothesis together (`apres`), their gap, and each
 * hypothesis alone. Nothing is written or solved.
 */
export interface StaffingSimulation {
  avant: SimulatedBounds;
  apres: SimulatedBounds;
  ecart: SimulatedBounds;
  parHypothese: HypothesisEffect[];
}

/**
 * `POST /api/staffing/verification`: the made-up team and the time it is
 * given. A `null` figure is left to the server — the floor less the minors,
 * no minor, the time a solve of the edition gets.
 */
export interface DemandeVerification {
  majeurs: number | null;
  mineurs: number | null;
  /** From 10 s to the operator's ceiling on a solve; `null` for the time a solve of the edition gets. */
  dureeSecondes: number | null;
  /** `true` solves a made-up team (the advanced option); `false` answers from the exact bound. */
  calcul: boolean;
}

/**
 * `GET /api/staffing`: the minimum number of animateurs the current stands and
 * créneaux require, computed server-side on the very seats a solve would have
 * to fill.
 */
export interface StaffingSummary {
  parJour: JourStaffing[];
  parSemaine: SemaineStaffing[];
  /** The week that set `chargeTotal` and `rotationTotal`; `null` on an empty edition. */
  semaineCritique: SemaineStaffing | null;
  picSimultane: number;
  picAvecPause: number;
  /** What the meal windows force; 0 when `coupureRepasObligatoire` is switched off. */
  picRepas: number;
  jourCritique: JourStaffing | null;
  totalDemandeHeures: number;
  nombreSemaines: number;
  /** What one animateur may work during `semaineCritique`, not an event-wide total. */
  capaciteHeuresParAnimateur: number;
  chargeTotal: number;
  /** Person-days of the busiest week over the six days one animateur may work in it. */
  rotationTotal: number;
  minimumTotal: number;
  borneRetenue: BorneStaffing;
  /**
   * `minimumTotal` corrected by the days the animateurs declared off — a
   * projection, not a bound: it assumes the people yet to be recruited will be
   * unavailable as often as the ones already known. Equals `minimumTotal`
   * while nothing is declared.
   */
  minimumAvecIndisponibilites: number;
  /** Whether anybody declared a day off at all — what tells "all free" from "unknown". */
  indisponibilitesDeclarees: boolean;
  /**
   * The exact cover of the day sequence: six days per ISO week and, when the
   * edition holds it hard, the cap on days in a row — together.
   */
  enchainementTotal: number;
  /** The cap on days in a row the floor was proved under; `null` when the hard rule is off. */
  joursConsecutifsMax?: number | null;
  /** The team every « how many may » figure is read against: the floor, or the roster when larger. */
  effectifReference: number;
  /** The most adults one day needs. */
  majeursMin: number;
  /** A ceiling on minors for `effectifReference` people — never a target. */
  mineursMax: number;
  dureeHebdomadaireMaxMinutes: number;
  /** Art. L3121-18: 10 h. Not configurable — the bounds read it, they do not set it. */
  dureeQuotidienneMaxMinutes: number;
  /** Art. L3132-1: six days. Same, and what the rotation bound divides by. */
  joursTravaillesMaxParSemaine: number;
  parCompetence: CompetenceStaffing;
  /** What is not entered yet, so the screen names it instead of showing a zero. */
  referentielsManquants: ReferentielManquant[];
}

/**
 * One reason an animateur is not on a seat, as `/api/banc-de-touche` returns
 * it: the name of a constraint the solver really enforces, plus the wording the
 * constraint catalogue holds for it. Nothing here is worded by the frontend —
 * that is the whole point of issue #303.
 */
export interface MotifExclusion {
  contrainte: string;
  niveau: 'HARD' | 'MEDIUM' | 'SOFT' | null;
  categorie: string | null;
  description: string | null;
}

/**
 * One line of the banc de touche, with two verdicts that are deliberately not
 * the same one:
 *
 * - `disponible` — not a single hard rule stands between this animateur and the
 *   seat, measured against that seat being empty. This is what the screen shows.
 * - `degradeLePlan` — the plan's hard score would actually get worse than it is
 *   today. Taking over from someone who already breaks a rule can break another
 *   and leave the plan no worse overall, so the two verdicts come apart.
 *
 * `disponible` implies `!degradeLePlan`, never the reverse.
 */
export interface AnimateurBanc {
  animateurId: string;
  disponible: boolean;
  degradeLePlan: boolean;
  /** Score delta the assignment would cause; null when no hypothesis was evaluated. */
  delta: HardMediumSoftScore | null;
  motifs: MotifExclusion[];
}

/**
 * Why the bench has, or has not, anything to say about a timeslot.
 *
 * The two empty answers are not the same advice, so they are not the same
 * value: `NO_PLAN` calls for a solve, `NO_SEAT` for another timeslot. The
 * screen's selector is fed by the referential, which legitimately holds more
 * timeslots than the saved plan does — a stand closed then, or a créneau added
 * after the last solve.
 */
export type StatutBanc = 'NO_PLAN' | 'NO_SEAT' | 'EVALUATED';

/**
 * One timeslot the saved plan holds a seat on — everything the bench's selector
 * needs to label it, and nothing else.
 */
export interface CreneauSiege {
  id: number;
  jour: number;
  date: string;
  heureDebut: string;
  heureFin: string;
}

/** Answer of `GET /api/banc-de-touche[/{creneauId}]`. */
export interface BancDeTouche {
  /** The timeslot actually answered on; null only when the plan staffs none. */
  creneauId: number | null;
  statut: StatutBanc;
  /** The seat every reason is relative to; null unless `statut` is `EVALUATED`. */
  posteCibleId: string | null;
  standCibleId: string | null;
  /** Its current occupant, null when the seat is free. */
  animateurCibleId: string | null;
  /**
   * The seat's timeslot has started under the frozen past (ADR 0044), on the
   * server's clock: nobody can be seated by hand, so « Placer » is offered to
   * nobody. Always false while the freeze is off.
   */
  seatStarted: boolean;
  total: number;
  disponibles: number;
  /**
   * Every timeslot the saved plan holds a seat on, and the whole of what the
   * selector offers. The referential holds more than the plan does, and
   * offering those was how a user landed on one with nothing to show. Empty
   * means nothing is staffed at all — which is exactly `statut === 'NO_PLAN'`.
   */
  creneauxAvecSieges: CreneauSiege[];
  animateurs: AnimateurBanc[];
}

/** One row of `/api/planning/hours`'s report: hours planned per ISO week (`AAAA-Wss`) plus the total. */
export interface HeuresAnimateur {
  animateurId: string;
  nom: string;
  heuresParSemaine: Record<string, number>;
  total: number;
  /** Hours held on a Sunday — Saturday excluded, only Sunday carries a premium (issue #597). */
  heuresDimanche: number;
  /** Hours held on a French public holiday, whatever the day of the week. */
  heuresJourFerie: number;
  /** The overlap of the two above: a Sunday that is also a holiday counts in both columns. */
  heuresDimancheFerie: number;
  /** Hours past 22:00, prorated — not the whole vacation: the payroll's « Nuit (paie) », never the evening. */
  heuresNuit: number;
  /** Hours past the edition's one settable start of the evening — the Équité report's figure for the same person. */
  heuresSoiree: number;
  /** The longest opening span of a day (first start to last end, gaps included), in hours. */
  amplitudeMaxHeures: number;
  /** Days whose opening span passes {@link AMPLITUDE_ELEVEE_HEURES}. */
  joursAmplitudeElevee: number;
}

export interface HeuresRapport {
  /** The evening the lines were read under, HH:MM:SS. */
  heureDebutSoiree: string;
  semaines: string[];
  animateurs: HeuresAnimateur[];
}

/** Which plan the hours are read from: the persisted one, or the publication in force. */
export type HoursSource = 'persiste' | 'publie';

/**
 * `GET /api/planning/hours`: the hours of a plan the server holds, never of one
 * the browser sends — and which plan that was, with its date.
 */
export interface HoursReading {
  source: HoursSource;
  /** The publication's date for `publie`, the last solve or restore for `persiste`; null when never solved. */
  planDate: string | null;
  /** Whether the edition has a publication in force — the `publie` source exists only then. */
  publicationAvailable: boolean;
  report: HeuresRapport;
}

/**
 * One row of `/api/planning/typologies`: the persisted plan read by typologie
 * of jeu (issue #590). Coarse grain on purpose — the whole edition, never a
 * grid slot by slot.
 */
/** One animateur of a typologie's lists: the name to read, the id to link on. */
export interface AnimateurTypologie {
  animateurId: string;
  nom: string;
}

export interface LigneTypologie {
  typologie: string;
  label: string;
  polyvalent: boolean;
  /** The quota of issue #594; `null` when the typologie caps nothing. */
  maxCreneauxParAnimateur: number | null;
  /** The organiser's own note on the typologie; `null` when none was written. */
  description: string | null;
  /** Distinct animateurs the plan sat at this game. */
  animateursAffectes: AnimateurTypologie[];
  /** Those the referential vets on it. */
  animateursCompetents: AnimateurTypologie[];
  /** Vetted, never used — a reserve nobody drew on. */
  competentsJamaisAffectes: AnimateurTypologie[];
  /** Used without being vetted, which a stand proposing several typologies makes ordinary. */
  affectesSansCompetence: AnimateurTypologie[];
  heures: number;
  postes: number;
  /** The same hours, ISO day by ISO day; a day the typologie was not held has no entry. */
  heuresParJour: Record<string, number>;
}

export interface RapportTypologies {
  typologies: LigneTypologie[];
  /** Every day the plan holds a seat on, sorted — the heatmap's columns. */
  jours: string[];
}

/**
 * One row of `/api/planning/equite`: what one assigned animateur was given,
 * read from the persisted plan. Hours are decimal hours, rates are ratios in
 * `[0, 1]` (seats on a wished / appreciated game category over all seats).
 */
export interface LigneEquite {
  animateurId: string;
  nom: string;
  heuresTotal: number;
  heuresParSemaine: Record<string, number>;
  heuresSoiree: number;
  heuresWeekEnd: number;
  heuresJourFerie: number;
  postes: number;
  postesPenibles: number;
  standsDistincts: number;
  typologiesDistinctes: number;
  emplacementsDistinctsParJourMax: number;
  tauxSouhaits: number;
  tauxAppreciation: number;
  joursTravailles: number;
  joursRepos: number;
  plusLongueSerie: number;
}

/** Median, min, max and standard deviation of one column over the rows. */
export interface SyntheseColonne {
  mediane: number;
  min: number;
  max: number;
  ecartType: number;
}

/** A column a solver rule measures: the row's field, the rule, and whether it is switched on. */
export interface ColonneSolveur {
  colonne: string;
  contrainte: string;
  active: boolean;
}

export interface RapportEquite {
  /** The evening the rows were read under, HH:MM:SS. */
  heureDebutSoiree: string;
  semaines: string[];
  lignes: LigneEquite[];
  /** Keyed by the row's field name, the ISO weeks by their own name; empty when there is no row. */
  syntheses: Record<string, SyntheseColonne>;
  colonnesSolveur: ColonneSolveur[];
}

export interface ResetSummary {
  animateurs: number;
  stands: number;
  creneaux: number;
  postes: number;
}

export interface PersistenceStatus {
  assignments: number;
}

/** Pre-import answer of `/api/reference-data/cible-scenario(-fichier)`: where the file would write. */
export interface CibleImport {
  /** null = no `edition:` section — the import writes to the caller's current edition. */
  editionId: string | null;
  editionNomFichier: string | null;
  existe: boolean;
  editionNomExistant: string | null;
  /** What the file brings to that edition: its stands and animateurs, the new ones and the ones it deletes. */
  apercu: ApercuImport;
}

/** The figures of an import confirmation; removed stands by name, removed animateurs by id. */
export interface ApercuImport {
  stands: number;
  standsNouveaux: number;
  standsSupprimes: string[];
  animateurs: number;
  animateursNouveaux: number;
  animateursSupprimes: string[];
}

/** Body returned by `/api/reference-data/import-scenario(-fichier)`: where the data landed. */
export interface ImportScenarioResult {
  /** Edition the scenario's `edition:` section routed the import into — null when the file named none. */
  editionId: string | null;
  editionNom: string | null;
  /** True when that edition was created by this very import; null without an `edition:` section. */
  editionCreee: boolean | null;
  /** What the conversion of an older file format dropped, one sentence each; empty when nothing was. */
  avertissements: string[];
}

/**
 * `/api/config`, fetched once before bootstrap: the observability keys — blank
 * when the matching feature is disabled server-side —, how the server was
 * launched, and the switches that decide what the admin interface offers.
 * The two admin-only fields are absent without a session: the login page
 * reads the answer again once one is open.
 */
export interface AppConfig {
  sentryDsn: string;
  sentryEnvironment: string;
  cloudflareWebAnalyticsToken: string;
  /** Server running under `quarkus:dev`: the Dev UI exists at `/q/dev-ui`. */
  devMode?: boolean;
  /** Backend version, as the startup line prints it (site/src/docs/installer/versioning.md). */
  version: string;
  /** The mailer is mocked (`MAIL_MOCK=true`): a mail recorded as sent never left the server. */
  mailMock?: boolean;
  /** An OIDC provider signs people in: the login page offers its button. */
  authOidc: boolean;
  /** The form login of the `admin` account is open: the login page offers its password form. */
  authSecours: boolean;
  /** A public demonstration (`DEMO_INSTANCE`): every page carries the demo banner. */
  demoInstance: boolean;
}

/**
 * One saved plan (issue #138). The captures taken on their own before a solve
 * (`origine` `AVANT_CALCUL`) are purged beyond the last few; the ones asked for
 * by hand never are.
 */
export interface PlanSnapshot {
  id: number;
  libelle: string;
  /** Where the version comes from: asked by a person, taken before a solve, or published (ADR 0108). */
  origine: 'MANUELLE' | 'AVANT_CALCUL' | 'PUBLIEE';
  score: string | null;
  nombreAffectations: number;
  creeLe: string | null;
  /** Edition the snapshot was captured in — `/comparables` spans them all (issue #70). */
  editionId: string;
  editionNom: string | null;
  /** KPI at capture time, null on snapshots taken before they were stored. */
  kpi: PlanningKpi | null;
  /**
   * Last referential change of *that snapshot's* edition (issue #170), null
   * when none is known. Per snapshot, not per current edition: the comparator
   * lists snapshots across editions.
   */
  referenceModifieLe: string | null;
  /**
   * True when the referential moved after the capture: the plan no longer
   * describes today's data. Computed server-side so the badge, the restore
   * guard and the MCP tool cannot disagree.
   */
  perime: boolean;
  /**
   * When this snapshot was communicated to the animateurs (issue #245), null
   * on a working snapshot — which every snapshot is until someone publishes.
   * Several snapshots of an edition carry it: an edition publishes as often as
   * it needs to. Only the **last** of them is the plan on display, and the only
   * one the server refuses to delete (issue #34).
   */
  publieLe: string | null;
}

/**
 * One side of the A/B comparison (issue #70). `snapshotId` null means the side
 * is the currently persisted plan rather than a capture, and `libelle` is then
 * null too: naming that side is the UI's job, in the user's language.
 */
export interface CoteComparaison {
  snapshotId: number | null;
  libelle: string | null;
  editionId: string;
  editionNom: string | null;
  creeLe: string | null;
  kpi: PlanningKpi;
  /** The KPI were not stored and had to be recomputed: violations are unmeasured. */
  kpiRecalcule: boolean;
  /**
   * The consignes in force when this side was captured (issue #4); `null` on a
   * snapshot older than that capture, where they are simply unknown.
   */
  consignes: ConsigneSnapshot[] | null;
}

/** Violations of one constraint on each side; null = not measured, which is not zero. */
export interface DiffContrainte {
  contrainte: string;
  base: number | null;
  variante: number | null;
}

/** `GET /api/planning/versions/compare` — a read of measured metrics, never a solve. */
export interface ComparaisonSnapshots {
  base: CoteComparaison;
  variante: CoteComparaison;
  editionsDifferentes: boolean;
  volumetriesDifferentes: boolean;
  /** The two sides were not captured under the same consignes: part of the gap is the band, not the solve. */
  consignesDifferentes: boolean;
  /** The two plans were solved under different weightings: their scores do not compare at equal weights. */
  dosagesDifferents: boolean;
  diffViolations: DiffContrainte[];
}

/**
 * What an incremental re-solve (issue #86) re-opens on purpose, on top of what
 * a late change already invalidated. Empty everywhere = purely automatic
 * perimeter.
 */
export interface PerimetreReplanification {
  animateurIds: string[];
  /** ISO days (`2026-07-08`). */
  jours: string[];
  standIds: string[];
}

/** How much of an incremental problem was frozen versus re-opened. */
export interface StatistiquesIncremental {
  postesTotal: number;
  postesFiges: number;
  postesLiberes: number;
  postesLiberesManuellement: number;
  postesNouveaux: number;
  /**
   * Seats of timeslots already started, kept as worked and pinned whatever
   * their state (« le passé est figé »). Absent on a result persisted before
   * the rule existed.
   */
  postesPasses?: number;
  /** Among them, the seats holding nobody: a warning, never a charge. Absent like `postesPasses`. */
  postesPassesVides?: number;
}

/** One stand × créneau whose crew changed, both crews spelled out by name. */
export interface ChangementAffectation {
  standId: string;
  standNom: string;
  creneauId: number;
  date: string | null;
  heureDebut: string | null;
  heureFin: string | null;
  avant: string[];
  apres: string[];
}

/**
 * The plan a solve replaced, and whether replacing it made things worse
 * (issue #274). `score` is null when it could not be established — the
 * comparison is then not shown at all rather than shown half-empty.
 */
export interface PreviousPlan {
  snapshotId: number;
  score: string | null;
  degraded: boolean;
}

/**
 * Where a full solve is asked to start from (issue #174). `AUTO` re-seeds from
 * the persisted plan when there is one and starts cold otherwise; it is the
 * default everywhere, because starting cold is what silently loses the plan
 * already reached. `AUCUN` is the cold start, by name — the one gesture that
 * can lose it, and the screen asks for confirmation.
 */
export type Reamorcage = 'AUTO' | 'PLAN_COURANT' | 'AUCUN';

/** Where a finished full solve actually started from: `AUTO` resolved into one of the two. */
export interface ReamorcageEffectue {
  mode: 'PLAN_COURANT' | 'AUCUN';
  /** Seats carrying an animateur from the persisted plan, left movable; 0 on a cold start. */
  postes: number;
  /** Seats the persisted plan staffed but that had to start empty (animateur gone, or since unavailable). */
  postesLiberes: number;
  /**
   * Seats of timeslots already started, kept as worked and pinned whatever
   * the mode (« le passé est figé »). Absent on a result persisted before the
   * rule existed.
   */
  postesPasses?: number;
  /** Among them, the seats holding nobody: a warning, never a charge. Absent like `postesPasses`. */
  postesPassesVides?: number;
}

/**
 * How many people would have to be told if the plan just solved were published
 * now — the same count the publication screen shows, computed at the end of
 * every solve. `null` when nothing was ever published.
 */
export interface ImpactPublication {
  personnes: number;
  /** When the plan compared against was published. */
  publieLe: string;
}

/**
 * What this solve did to the « relu et accepté » of the days (ADR 0069): how
 * many readings it withdrew, and how many it kept, by reason. A reading
 * survives only when its day was not recomputed.
 */
export interface ImpactValidations {
  /** Readings withdrawn. */
  journees: number;
  /** Kept: every seat of the day had started. Absent on results from before ADR 0069. */
  gardeesPassees?: number;
  /** Kept: the day carries a `JOUR` lock. */
  gardeesVerrouillees?: number;
  /** Kept: started from the plan in place, the solve gave the day back as it was read. */
  gardeesInchangees?: number;
}

/**
 * A solve run in two stages (ADR 0067): a plan is published, so feasibility was
 * sought first with the stability rule suspended, then the plan was polished
 * with it restored.
 */
export interface FeasibilityFirstReport {
  feasibilityReached: boolean;
  feasibilitySeconds: number;
  polishingSeconds: number;
  /** Published seats the first stage's plan had moved. */
  publishedSeatsChangedAfterFeasibility: number;
  /** The same count on the final plan. */
  publishedSeatsChanged: number;
  /** A cancel or a shutdown ended the job after the first stage: no polishing ran. */
  stoppedAfterFeasibility: boolean;
}

/** Payload of a finished full SOLVE job: a diagnostic plus the plan it replaced. */
export interface ResultatSolve {
  diagnostic: PlanningDiagnostic;
  previousPlan: PreviousPlan | null;
  /** Absent on payloads from before issue #174. */
  reamorcage?: ReamorcageEffectue | null;
  /** Absent on payloads from before the stability rule. */
  impactPublication?: ImpactPublication | null;
  /** Readings this solve invalidated; absent when the edition carries none. */
  impactValidations?: ImpactValidations | null;
  /** Set on an `INTERROMPU` job the server stopped under; absent on a finished solve. */
  interruption?: Interruption | null;
  /** Set when the solve ran in two stages; absent otherwise. */
  feasibilityFirst?: FeasibilityFirstReport | null;
}

/** Payload of a finished incremental SOLVE job: a diagnostic plus what moved. */
export interface ResultatSolveIncremental {
  diagnostic: PlanningDiagnostic;
  statistiques: StatistiquesIncremental;
  changements: ChangementAffectation[];
  previousPlan: PreviousPlan | null;
  impactPublication?: ImpactPublication | null;
  /** Readings this solve invalidated; absent when the edition carries none. */
  impactValidations?: ImpactValidations | null;
  /** Set on an `INTERROMPU` job the server stopped under; absent on a finished solve. */
  interruption?: Interruption | null;
  /** Set when the solve ran in two stages; absent otherwise. */
  feasibilityFirst?: FeasibilityFirstReport | null;
}

/**
 * What became of the best plan of a solve the server stopped under: kept only
 * when it scored strictly higher than the persisted plan.
 */
export interface Interruption {
  partialPlanKept: boolean;
  partialScore: string;
  /** Score of the plan that was in place; `null` when there was none. */
  persistedScore: string | null;
}

/** `POST /api/planning/versions/{id}/restore` on success. */
export interface RestaurationSnapshot {
  restaure: boolean;
  affectations: number;
  referencesManquantes: string[];
}

/* ----------------------- Foire au planning (issue #165) ----------------------- */

/** `/api/auth/me`: whether the browser holds a valid admin session. */
export interface StatutSession {
  authentifie: boolean;
  nom: string | null;
  /** Sorted; `admin` opens everything, `organisateur` the editions its rights name. */
  roles: string[];
  /** The id of the account of the application the session is bound to; `null` for the break-glass account. */
  compteId: string | null;
  /** The edition this browser works in is only read by this session (a lecteur there, ADR 0099). */
  lectureSeule: boolean;
}

/** The roles an administrator grants in this application. */
export type RoleHabilitation = 'ADMIN' | 'ORGANISATEUR' | 'RESPONSABLE_STAND' | 'RH' | 'LECTEUR';

/** What one account may do, and where; withdrawn by `retireeLe`, never deleted. */
export interface Habilitation {
  id: string;
  role: RoleHabilitation;
  /** `null`: every edition. */
  editionId: string | null;
  expireLe: string | null;
  creePar: string | null;
  creeLe: string | null;
  retireeLe: string | null;
  /** The id of the account that withdrew it, never an address. */
  retireePar: string | null;
  /** The stands a `RESPONSABLE_STAND` right covers; empty for the other roles. */
  standIds: string[];
}

/** `GET /api/comptes`: one person able to sign in, whatever the edition. Never deleted. */
export interface Compte {
  id: string;
  email: string;
  nom: string | null;
  creeLe: string;
  derniereConnexionLe: string | null;
  /** Set while the account is deactivated: every role is then stripped. */
  desactiveLe: string | null;
  /** The id of the account that deactivated it, never an address. */
  desactivePar: string | null;
  habilitations: Habilitation[];
  /** Whether a local password is set — only that: the hash never leaves the server. */
  passwordSet: boolean;
  /** Whether the account asks for an authenticator code at sign-in — only that: the secret never leaves. */
  totpActif: boolean;
}

/** Body of `POST /api/comptes`: `invite` also mails the link to choose a password. */
export interface NouveauCompte {
  email: string;
  nom: string | null;
  invite?: boolean | null;
}

/** One line of a pasted list of responsables de stand, read (preview) or done (answer of the apply). */
export interface LigneResponsable {
  numero: number;
  email: string | null;
  stands: string[];
  /** The stands the person does not hold yet, which the line adds. */
  standsAjoutes: string[];
  compteACreer: boolean;
  /** Already responsable de stand in the edition: the stands are added to theirs. */
  droitExistant: boolean;
  /** False for a line with nothing to do (every stand already granted). */
  droitAAccorder: boolean;
  invitationAEnvoyer: boolean;
  refus: string | null;
}

/** Answer of `POST /api/comptes/responsables[/apercu]`; `applique` is false for a preview. */
export interface ResultatResponsables {
  applique: boolean;
  lignes: LigneResponsable[];
}

/**
 * Answer of `POST /api/auth/connexion`, the password step of a local sign-in:
 * the one-time challenge the form post exchanges, with the code that went by
 * mail when the second step is on (`maskedEmail` then names where).
 */
export interface SignInChallenge {
  codeRequired: boolean;
  challenge: string;
  maskedEmail: string | null;
  /** What the second step asks for: nothing, the mailed code, or the account's authenticator app. */
  secondStep: 'NONE' | 'EMAIL' | 'TOTP';
}

/** `GET /api/mon-compte/totp`: `eligible` is false for a provider's session and the break-glass account. */
export interface TotpStatus {
  eligible: boolean;
  actif: boolean;
  codesSecoursRestants: number;
  /** False when the instance has no key to encrypt a secret with. */
  disponible: boolean;
}

/** An enrolment in progress: nothing is stored until `activation` brings a valid code. */
export interface TotpEnrollment {
  /** The sealed secret, sent back with the first code. */
  enrolement: string;
  /** The secret as typed into an app that cannot scan. */
  cle: string;
  uri: string;
  /** The QR code as a PNG data URL. */
  qr: string | null;
}

/** Shown once. */
export interface TotpBackupCodes {
  codes: string[];
}

/** Body of `POST /api/comptes/{id}/habilitations`. */
export interface NouvelleHabilitation {
  role: RoleHabilitation;
  editionId: string | null;
  /** ISO instant, in the future; `null`: no expiry — the only value an `ADMIN` right accepts. */
  expireLe: string | null;
  /** The stands of the edition a `RESPONSABLE_STAND` right covers; refused for the other roles. */
  standIds?: string[];
}

/** Whether the responsable de stand reads names, and from when (`null`: at once). */
export interface ReglageNoms {
  nomsVisibles: boolean;
  ouvertureLe: string | null;
}

/** `GET/PUT /api/reglage-responsables`: the edition's default and the exceptions by stand id. */
export interface ReglagesResponsables {
  parDefaut: ReglageNoms;
  /** In a request, `null` lifts that stand's exception and a stand left out is untouched. */
  parStand: Record<string, ReglageNoms | null>;
}

/** `GET /api/reglage-responsables/avis`: one stand of one responsable right and what it is mailed. */
export interface AvisResponsable {
  habilitationId: string;
  compteLibelle: string;
  standId: string;
  standNom: string;
  /** « Mon stand demain », at the time of the day-before reminder. */
  resume: boolean;
  /** An alert when a publication moves a seat of the stand. */
  alerte: boolean;
  /** The stamp of the stored row, sent back with a save; `null` while nothing is stored. */
  modifieLe: string | null;
}

/** `PUT /api/reglage-responsables/avis`: the two switches of one stand of one right. */
export interface AvisResponsableDemande {
  habilitationId: string;
  standId: string;
  resume: boolean;
  alerte: boolean;
  modifieLe?: string | null;
}

/** A name and nothing else: no address, no phone, no age. */
export interface PersonneVacation {
  prenom: string;
  nom: string;
}

/** One shift of a stand as the responsable reads it. */
export interface VacationResponsable {
  debut: string;
  fin: string;
  pourvus: number;
  vides: number;
  /** A « il manque quelqu'un » report is already open on this shift. */
  manqueSignale: boolean;
  personnes: PersonneVacation[];
}

export interface StandResponsable {
  standId: string;
  standNom: string;
  emplacementNom?: string | null;
  /** Whether the shifts name who holds them, now. */
  nominatif: boolean;
  /** When names are set to show but not yet: the instant they will. */
  nomsAttendus?: string | null;
  vacations: VacationResponsable[];
}

/** `GET /api/responsable/stands`: the caller's stands on the active edition; empty when nothing is open now. */
export interface ResponsableView {
  editionNom?: string | null;
  /** `null` while the edition has published nothing. */
  publieLe?: string | null;
  /** The instance's clock when the view was read; `null` when nothing is open. */
  maintenant?: string | null;
  stands: StandResponsable[];
}

/** `GET /api/responsable/contact`: how to reach the organisation, as the edition's settings give it. */
export interface ContactResponsable {
  telephone: string | null;
  email: string | null;
}

/** Where a logout ends: the provider's own logout route, `null` when there is none. */
export interface Deconnexion {
  urlDeconnexion: string | null;
}

/**
 * How long the form session has left, read without extending it; `0` once
 * over, `null` when the server cannot tell (an OIDC session, one opened
 * before a restart).
 */
export interface SessionExpiration {
  secondesRestantes: number | null;
}

/** Whether this deployment has an MCP API key at all, and the header it travels in. Never the key. */
export interface StatutMcp {
  configuree: boolean;
  header: string;
  /** `NONE`, `CONFIG` (the environment variable) or `GENERATED` (from the MCP page). */
  origine: 'NONE' | 'CONFIG' | 'GENERATED';
  /** When the generated key was made. */
  genereeLe?: string | null;
  /** When the key being retired stops working, while its overlap lasts. */
  ancienneExpireLe?: string | null;
  /** Whether a sign-in provider lets an MCP client connect by OAuth. */
  oauth: boolean;
}

/** The MCP API key, returned only in exchange for the admin password. Never stored. */
export interface CleMcp {
  cle: string;
  /** Pangolin access-proxy token id, only when PLANNING_MCP_PANGOLIN_ACCESS_TOKEN_ID is set server-side. */
  pangolinAccessTokenId: string | null;
  /** Pangolin access-proxy token, only when PLANNING_MCP_PANGOLIN_ACCESS_TOKEN is set server-side. */
  pangolinAccessToken: string | null;
}

/** A key generated from the MCP page: shown once, only its fingerprint is kept. */
export interface GeneratedMcpKey extends CleMcp {
  /** When the previous key stops working, `null` when no key was in force. */
  ancienneExpireLe: string | null;
}

/** The two roles a named API key can stand for: the same rights as an account's, never an administrator's. */
export type ApiKeyRole = 'LECTEUR' | 'ORGANISATEUR';

/** Where a key stands: its value is not part of it, only the dates around it. */
export type ApiKeyStatus = 'ACTIVE' | 'EXPIREE' | 'REVOQUEE';

/** One named API key as the screen reads it: the value is never served again, only its first characters. */
export interface ApiKey {
  id: string;
  nom: string;
  role: ApiKeyRole;
  editions: string[];
  prefixe: string;
  creeLe: string;
  expireLe: string | null;
  derniereUtilisationLe: string | null;
  dernierRefusLe: string | null;
  revoqueeLe: string | null;
  /** When the value a renewal replaced stops working, `null` when none is still in force. */
  ancienneExpireLe: string | null;
  statut: ApiKeyStatus;
}

/** A key just made or renewed, with its value in clear: the one time it is shown. */
export interface NewApiKey {
  cle: ApiKey;
  valeur: string;
}

/** What the creation form sends. */
export interface ApiKeyRequest {
  nom: string;
  role: ApiKeyRole;
  editions: string[];
  expireLe: string | null;
}

/**
 * One prompt the MCP server announces, as `/api/mcp/prompts` serves it.
 *
 * Read from the server rather than written into the page: the page used to
 * carry its own copies of these texts, and one of them named a tool the
 * application has never exposed.
 */
export interface PromptMcp {
  /** Technical name, the one an MCP client shows in its prompt list. */
  nom: string;
  /** What the prompt is for, one sentence. */
  description: string;
  /** The prompt itself, ready to paste. Served in French, like the domain. */
  texte: string;
}

/** One of the animateur's seats, as shown in their espace. */
export interface PosteAnimateurView {
  creneauId: number;
  /** ISO date. */
  date: string | null;
  heureDebut: string | null;
  heureFin: string | null;
  standId: string;
  standNom: string;
  coequipiers: string[];
  /**
   * Where the stand is set up (issue #534), `null` when it is attached to no
   * emplacement. Read from the referential at display time, never a frozen
   * copy: a renamed hall reads renamed.
   */
  emplacementNom: string | null;
  /** `null` unless the emplacement is geocoded — both coordinates, or no map link. */
  emplacementLatitude: number | null;
  emplacementLongitude: number | null;
  /**
   * The typologie this seat is coloured after (issue #615), `null` when the
   * stand proposes none. A stand proposes a set of them and one colour cannot
   * say two things, so the server picks the lowest id — the same rule
   * `core/typologie-colors.ts` applies everywhere else, which is what keeps a
   * typologie the same colour on the espace, on the admin views and on the PDF.
   */
  typologieId: string | null;
  /** Its label, as the referential words it; the raw id when it no longer knows it. */
  typologieLibelle: string | null;
}

/** A colleague an échange can target. */
export interface CollegueView {
  id: string;
  nomComplet: string;
}

/** A colleague on the same stand at a break's deadline, who can take the relay. */
export interface RelaisView {
  animateurId: string;
  nomComplet: string;
}

/** One legal break a working stretch owes (`GET /api/pauses`), placed in the stand's rotation. */
export interface PauseDueView {
  /** When the break starts, `HH:mm:ss` — as late as its window allows, after the colleague's break on the stand. */
  debut: string;
  fin: string;
  /** Latest possible start, `HH:mm:ss`: the stretch reaches the legal mark then. */
  heureLimite: string;
  /** 20 for an adult, 30 for a minor. */
  dureeMinutes: number;
  standId: string;
  standNom: string;
  /** The timeslot of the seat held during the break: what opens the bench on it. Absent on an older payload. */
  creneauId?: number | null;
  relais: RelaisView[];
  /** False when nobody else is on the stand for the whole break. */
  relaisDisponible: boolean;
  /** True when the windows left no room: two people of the stand are out at once. */
  simultanee: boolean;
}

/** An uninterrupted working stretch of one animateur's day, with the breaks it owes. */
export interface SequenceView {
  debut: string;
  fin: string;
  minutes: number;
  pausesDues: PauseDueView[];
}

/** A break the grid already schedules: the gap between two stretches. */
export interface PausePlanifieeView {
  debut: string;
  fin: string;
  minutes: number;
}

/**
 * The meal break one day owes on one window, and what the plan leaves for it.
 * Listed only for the days that straddle the window — starting when it opens,
 * or stopping when it closes, owes nothing.
 */
export interface CoupureRepasView {
  /** `midi` / `soir`. */
  libelle: string;
  /** `HH:mm:ss`, the window's own bounds. */
  fenetreDebut: string;
  fenetreFin: string;
  dureeRequiseMinutes: number;
  /** `HH:mm:ss`, earliest the break can be taken; `null` when the day leaves no room. */
  debut: string | null;
  fin: string | null;
  /** Longest free stretch entirely inside the window. */
  plusGrandTrouMinutes: number;
  /** False when that stretch is too short: the day `coupureRepasObligatoire` penalises. */
  satisfaite: boolean;
}

/** One animateur on one day, as `GET /api/pauses` reads it. */
export interface JourneeAnimateurPauses {
  animateurId: string;
  nomComplet: string;
  /** The minors' figures applied: 4 h 30 and 30 minutes. */
  mineur: boolean;
  /** ISO date. */
  date: string;
  jour: number;
  sequences: SequenceView[];
  pausesPlanifiees: PausePlanifieeView[];
  coupuresRepas: CoupureRepasView[];
}

/**
 * One walk between two consecutive seats of one animateur on one day, as
 * `GET /api/planning/enchainements` reads it: ids only, the screens join the
 * names.
 */
export interface WalkView {
  animateurId?: string;
  date?: string;
  fromPosteId?: string;
  toPosteId?: string;
  fromCreneauId?: number;
  toCreneauId?: number;
  fromStandId?: string;
  toStandId?: string;
  fromEmplacementId?: string;
  toEmplacementId?: string;
  /** End of the seat left, `HH:mm:ss`. */
  end?: string;
  /** Start of the seat reached, `HH:mm:ss`. */
  start?: string;
  distanceMetres: number;
  walkMinutes: number;
  gapMinutes: number;
  /** What the gap lacks beyond the tolerance; positive means the walk does not fit. */
  missingMinutes: number;
  /** The gap is the legal break, and the walk eats into it. */
  walkOnBreak: boolean;
}

/**
 * `GET /api/planning/enchainements`: the tight walks of the persisted plan,
 * with the walking settings they were read under.
 */
export interface WalkSequenceReport {
  walkingSpeedKmH: number;
  detourFactor: number;
  toleranceMinutes: number;
  /** False when no stand sits on a geolocated emplacement: nothing could be computed. */
  geolocated: boolean;
  walks: WalkView[];
}

/**
 * `GET /api/pauses`: where the legal breaks of the persisted plan fall, and
 * which days owe a meal break.
 */
export interface RapportPauses {
  journeesAnalysees: number;
  pausesDues: number;
  relaisManquants: number;
  coupuresRepasDues: number;
  /** Those the plan leaves no room for — the days `coupureRepasObligatoire` penalises. */
  coupuresRepasManquantes: number;
  /** Only the days that owe a break, list a scheduled one, or owe a meal break; by date then name. */
  journees: JourneeAnimateurPauses[];
  message: string;
}

/** One break of the animateur's own planning, read from the published plan. */
export interface PauseAnimateurView {
  /** ISO date. */
  date: string;
  /** `HH:mm:ss`: « pause de 18:20 à 18:40 ». */
  debut: string;
  fin: string;
  /** `HH:mm:ss`, latest possible start. */
  heureLimite: string;
  dureeMinutes: number;
  standId: string;
  standNom: string;
  relaisDisponible: boolean;
  /** Where the stand held during the break is set up (issue #534), `null` when it has no emplacement. */
  emplacementNom: string | null;
  emplacementLatitude: number | null;
  emplacementLongitude: number | null;
}

/** `/api/espace-animateur/{jeton}`: the espace's home payload. */
export interface EspaceAnimateurView {
  /** ISO dates of the event days without any seat for this animateur — their « Repos » days. */
  joursRepos: string[];
  /** The legal breaks their days owe, read from the same published plan as `postes`. */
  pauses: PauseAnimateurView[];
  animateurId: string;
  prenom: string;
  nom: string;
  /**
   * When the plan on display was communicated (issue #245). `null` means
   * nothing has been published yet: `postes` is then empty on purpose, and the
   * espace says so rather than showing a planning nobody announced.
   */
  publieLe: string | null;
  /** False turns the espace read-only: the foire is closed by the admin (enforced server-side too). */
  foireOuverte: boolean;
  /**
   * The day the foire opens, when it is shut only because it has not started
   * yet — `null` when it is open, or shut for good. `foireOuverte` alone is one
   * boolean for two situations that say the opposite to the person reading.
   */
  foireOuvreLe: string | null;
  /** Last day demandes are accepted, `null` when the window has no end. */
  foireFermeLe: string | null;
  postes: PosteAnimateurView[];
  collegues: CollegueView[];
  /** Where this animateur stands with the published plan (issue #293). */
  statutConfirmation: StatutConfirmation;
  /** When « j'ai lu et je serai là » was clicked, `null` while it has not been. */
  confirmeLe: string | null;
  /**
   * Credential of the permanent calendar feed
   * (`/api/abonnements/<token>/planning.ics`, issue #324) — a second token,
   * distinct from the espace one in the URL: it opens that one document and
   * nothing else, and the espace rotates it on its own.
   */
  abonnementToken: string;
  /**
   * What the last publication that concerned this animateur told them (issue
   * #532) — the very sentences their mail carried, stored at send time and
   * replayed here, in the order they were sent. Empty when they were never
   * written to, and empty on a first delivery: a planning announced whole is
   * not a list of corrections.
   */
  changements: string[];
  /**
   * When that publication left, `null` when there is nothing to show. Not
   * `publieLe`: the edition may have published again since without this
   * person's own schedule moving.
   */
  changementsLe: string | null;
  /**
   * The date a developer froze on this server (`/api/horloge`),
   * `null` on the real clock — always `null` where the simulated clock is not allowed. The day
   * marker then reads it in place of the phone's date, and the toolbar says so.
   */
  dateDuJourFigee: string | null;
  /** `HH:mm:ss` frozen with it, `null` while the phone's own time is the one to read. */
  heureDuJourFigee: string | null;
  /**
   * The consignes (issue #4) on the dates this person holds a seat: the band
   * every stand was shut on and why, said on the day card and above it.
   */
  consignes: ConsigneEspaceView[];
  closures: StandClosureEspaceView[];
  /**
   * Name of the edition this planning belongs to (issue #608), `null` when the
   * server cannot resolve it. Somebody who came back from one year to the next
   * holds two espace links, both valid for ever and both saying « votre
   * planning »: nothing on either page said which year it was.
   */
  editionNom: string | null;
  /**
   * First day of that edition's event, derived from its créneaux rather than
   * stored (`site/src/docs/comprendre/modele-des-donnees.md`) — `null` when the edition holds no créneau.
   */
  editionDebut: string | null;
  /** Last day, `null` under the same condition. */
  editionFin: string | null;
  /**
   * The days of my grouped arrival (covoiturage), aligned or not — never the
   * others' seats. Empty when I belong to no group.
   */
  covoiturage?: CarpoolDayView[];
  /**
   * Who to call or write to about this edition, as Paramètres › Édition sets
   * it; both halves `null` when the organisation published none. Shown in
   * the espace's footer and after its « rapprochez-vous de l'organisation »
   * (`espace-contact.ts`); optional for an older payload.
   */
  contact?: ContactOrganisation;
  /**
   * The absences I reported from here (« je ne pourrai pas être là », issue
   * #533), whatever their state — what I said and where it stands, by day.
   */
  signalements: SignalementView[];
  /**
   * The edition offers « Je ne pourrai pas venir » (Paramètres › Édition).
   * Off, the espace hides the gesture, and `signalements` is empty.
   */
  signalementsActifs: boolean;
  /**
   * The availability collection — and the covoiturage requests that live with
   * it — is open today: the espace offers those two pages only then.
   */
  collecteOuverte: boolean;
  /** The collection's last day, `null` when it is closed or has no end. */
  collecteFermeLe: string | null;
  /**
   * The last time the organisation mailed me my planning, and how it went —
   * « communiqué le » is only claimed when the mail left. `null` when nothing
   * was ever sent.
   */
  dernierEnvoi: EnvoiEspaceView | null;
  /**
   * Whether « En cas d'urgence » asks for a legal representative: a minor on
   * the first day of the event. A boolean, never the birth date.
   */
  representantLegalAttendu: boolean;
  /**
   * When the organisation chose the hour the message of the plan leaves at: the
   * plan is already here, and the mail that details it follows. `null` when no
   * message is waiting for me.
   */
  mailAnnonce: MailAnnonceView | null;
  /** The words the organisation left on top of every espace; `null` when none is on show. */
  motOrganisation: OrganisationWord | null;
}

/** What a message of the organisation to the team is addressed to. */
export type TeamMessageScope = 'TOUS' | 'JOUR' | 'STAND' | 'SILENCIEUX' | 'CATEGORIE';

/** A person a message reaches: an id to act on and a name to read. */
export interface TeamMessagePerson {
  animateurId: string;
  nomAffiche: string;
  aEmail: boolean;
}

/** Who a scope reaches — the count to confirm, and the people behind it. */
export interface TeamMessagePreview {
  nombre: number;
  sansEmail: number;
  destinataires: TeamMessagePerson[];
}

/**
 * The send: the count confirmed (`nombreAttendu`) must still be the selection's,
 * and `cle`, drawn for this send, makes a second click a refusal.
 */
export interface TeamMessageRequest {
  cle: string;
  perimetre: TeamMessageScope;
  valeur?: string | null;
  objet: string;
  texte: string;
  nombreAttendu: number;
  /** The last day the words stay on top of everybody's espace; absent, they are not shown there. */
  afficherJusquau?: string | null;
}

/** How a send went. */
export interface TeamMessageReport {
  id: number;
  destinataires: number;
  envoyes: number;
  sansEmail: TeamMessagePerson[];
  echecs: TeamMessagePerson[];
}

/** One line of the journal of the sends: when, to which scope, how it went — never what was said. */
export interface TeamMessageLogEntry {
  id: number;
  envoyeLe: string;
  perimetre: TeamMessageScope;
  valeur: string | null;
  destinataires: number;
  envoyes: number | null;
  sansEmail: number | null;
  echecs: number | null;
  motJusquAu: string | null;
}

/** The words of the organisation, kept on top of the espace until their last day. */
export interface OrganisationWord {
  objet: string;
  texte: string;
  jusquAu: string;
}

/** The hour the message of the published plan leaves at, an instant read in the instance's zone. */
export interface MailAnnonceView {
  le: string;
  fuseau: string;
}

/** My latest planning delivery, as the Diffuser screen recorded it. */
export interface EnvoiEspaceView {
  statut: StatutEnvoi;
  le: string;
}

/** What an absence reported from the espace is about: the whole day, or one seat. */
export type PorteeSignalement = 'JOUR' | 'POSTE';

/** Why, when the animateur says — a closed list, never free text. */
export type MotifSignalement = 'PERSONNEL' | 'TRANSPORT' | 'AUTRE';

/** Where a report stands: open, observed with the absence marked, filed, or withdrawn. */
export type StatutSignalement = 'SIGNALE' | 'TRAITE' | 'CLASSE' | 'ANNULE';

/** One absence I reported, as my espace shows it back. */
export interface SignalementView {
  id: number;
  portee: PorteeSignalement;
  /** ISO date. */
  date: string;
  /** With `standId`, the seat — for a `POSTE` report only. */
  creneauId: number | null;
  standId: string | null;
  standNom: string | null;
  /** `HH:mm:ss`. */
  heureDebut: string | null;
  heureFin: string | null;
  motif: MotifSignalement | null;
  /** Minutes of an announced late arrival on the seat; `null` for an absence. */
  delayMinutes: number | null;
  statut: StatutSignalement;
  signaleLe: string;
  traiteLe: string | null;
}

/** Payload of `POST /api/espace-animateur/{jeton}/signalements`. */
export interface NouveauSignalement {
  portee: PorteeSignalement;
  date: string;
  creneauId: number | null;
  standId: string | null;
  motif: MotifSignalement | null;
  /** 15, 30, 60 or 120 for « J'arriverai en retard » on a seat; `null` for an absence. */
  delayMinutes: number | null;
}

/**
 * Acknowledgement of the published planning (issue #293). `NON_VU` is the
 * state everybody starts in and the one a republication sends back the people
 * whose own schedule moved; `RELANCE` means the automatic reminder went out
 * and is still unanswered.
 */
export type StatutConfirmation = 'NON_VU' | 'CONFIRME' | 'RELANCE';

/** One animateur's acknowledgement, as the Animateurs table shows it. */
export interface ConfirmationView {
  animateurId: string;
  nomAffiche: string;
  statut: StatutConfirmation;
  /** Holds at least one seat in the published plan: the only people the question is asked of. */
  affecte: boolean;
  confirmeLe: string | null;
  relanceLe: string | null;
  /** The last mail sent to them, whatever it was; absent when none is on record. */
  dernierEnvoi?: LastMailDelivery | null;
}

/** Why a mail could not leave, read off the relay's answer (`MailFailureCategory`). */
export type CategorieEchecEnvoi =
  'RELAIS_INJOIGNABLE' | 'AUTHENTIFICATION' | 'ADRESSE_REFUSEE' | 'TEMPORAIRE' | 'AUTRE';

/**
 * The outcome of the last mail sent to one animateur — no address, no content.
 * `ENVOYE` means handed to the relay: not read, not even received, and nothing
 * at all under a mocked mailer (`AppConfig.mailMock`).
 */
export interface LastMailDelivery {
  statut: 'ENVOYE' | 'ECHEC';
  /** Why it failed; absent when it left. */
  categorie?: CategorieEchecEnvoi | null;
  le: string;
  /** The template's name: `relance-confirmation`, `rappel-veille`, `planning-publie`… */
  type: string;
  /** The fiche was edited after it — what lifts a failure. */
  ficheModifieeDepuis: boolean;
  /** It failed and the fiche was not edited since: « échec d'envoi », not a silence. */
  enEchec: boolean;
}

/** What the espace reads back after the click: its own new state, and nothing about anybody else. */
export interface AccuseReception {
  statut: StatutConfirmation;
  confirmeLe: string | null;
}

/**
 * The edition's answers in three numbers (`/api/animateurs/confirmations/synthese`),
 * counted among the people holding a seat in the published plan, next to the
 * date of the publication they answer. All zero and meaningless while
 * `jamaisPublie`.
 */
export interface SyntheseConfirmations {
  confirmes: number;
  relances: number;
  silencieux: number;
  /** Not confirmed and their last mail failed: counted in neither `relances` nor `silencieux`. */
  echecsEnvoi: number;
  dernierePublicationLe: string | null;
  jamaisPublie: boolean;
}

/** Body of « Relancer maintenant » (`POST /api/animateurs/relances`): the ids to write to. */
export interface RelanceDemande {
  animateurIds: string[];
}

/**
 * Who a manual reminder reached, by id, and who it left alone and why: the
 * one-reminder rule (`dejaRelancesPourCettePublication`) holds across the
 * night and the hand.
 */
export interface RapportRelance {
  envoyes: string[];
  dejaConfirmes: string[];
  sansEmail: string[];
  dejaRelancesPourCettePublication: string[];
  echecs: string[];
  sansPoste: string[];
  /** Not attempted: the relay refused their address at the last send, and the fiche was not edited since. */
  adresseRefusee: string[];
}

/** « Je ne pourrai pas venir », offered to the espaces of the edition or not — on by default. */
export interface ConfigurationSignalements {
  actifs: boolean;
}

/**
 * The foire window as the admin sets it, on the model of the collection window
 * of issue #291: an optional start and end bounding an explicit switch.
 */
export interface ConfigurationFoire {
  /** The switch, and the master: a dated window that is switched off accepts nothing. */
  foireOuverte: boolean;
  debut: string | null;
  fin: string | null;
  /** Read-only: the switch AND today's date against the bounds. */
  ouverteAujourdhui: boolean;
}

/**
 * An alert raised by one of the nightly jobs (issues #298, #299, #300).
 *
 * Server-side on purpose, unlike the rest of the recent messages of the home page: these
 * happen at four in the morning with nobody watching, so a log kept in this
 * browser's `localStorage` would never see them.
 */
/**
 * One line of the action history, from `GET /api/historique` (issue #406).
 *
 * The table stores identifiers and field *names*, never values and never an
 * identity: `acteurNom` and `entiteNom` are resolved server-side when the list
 * is read, so a fiche deleted since leaves a line that names nobody.
 */
/**
 * What changed in the problem since a given moment: `GET
 * /api/historique/changements`. Only the actions that change what a solve
 * would be given are counted — a send or an export leaves the plan as valid as
 * it was.
 */
export interface ChangementsDonnees {
  /** How many changes since, all families together. */
  total: number;
  /** One entry per referential family touched, families untouched absent. */
  parEntite: CompteEntite[];
  /** The most recent lines, newest first, at most five. */
  dernieres: EntreeHistorique[];
}

/** How many times one referential family moved. */
export interface CompteEntite {
  entite: string;
  nombre: number;
}

export interface EntreeHistorique {
  id: number;
  survenuLe: string;
  /** Who did it, as coarsely as the application really knows. */
  acteur: 'ADMIN' | 'ANIMATEUR' | 'ANONYME' | 'ASSISTANT' | 'SYSTEME';
  acteurId: string | null;
  /** Resolved at read time; `null` outside an animateur still on the roster. */
  acteurNom: string | null;
  /** Stable code of the action, never translated. */
  action: string;
  /** What it says in French, from the server's catalogue. */
  libelle: string;
  entite: string | null;
  entiteId: string | null;
  entiteNom: string | null;
  /** Names of the fields an edit changed, or of what an export took out — never their values. */
  champs: string[];
  resultat: 'SUCCES' | 'REFUS';
  /** HTTP status when the action came from a request, `null` for a scheduled one. */
  statut: number | null;
  /** The staffing check the line names, joined at read time; absent on every other line. */
  verification?: StaffingVerification | null;
}

/** `GET /api/historique/auteurs`: who wrote lines in the edition, and since when the author is reliable. */
export interface AuteursHistorique {
  /** When the journal started naming the person's own account; `null` if unknown or no line of the edition is older. */
  fiableDepuis: string | null;
  auteurs: AuteurHistorique[];
}

/** One author: `valeur` is what `?auteur=` takes, `nom` is joined at read time (`null` for fixed identities). */
export interface AuteurHistorique {
  valeur: string;
  nom: string | null;
}

/** One entry of the action inventory, from `GET /api/historique/actions`. */
export interface ActionHistorique {
  code: string;
  libelle: string;
  entite: string | null;
  /** A file leaving the application — the server's catalogue decides, never the code's spelling. */
  export: boolean;
}

/**
 * One attempt on the admin form login (ADR 0076): when, what came of it and
 * from which address — never what was typed. Instance-wide, whatever edition
 * is selected.
 */
export interface AdminLoginView {
  id: number;
  survenuLe: string;
  evenement: 'CONNEXION' | 'ECHEC' | 'VERROUILLAGE' | 'SECOURS_OUVERT' | 'CONNEXION_SECOURS';
  adresse: string;
}

export interface AlerteView {
  /** Which job raised it: `RAPPEL_VEILLE_INJOIGNABLE`, `RELANCE_INJOIGNABLE`, `ALERTE_ECHANGE`. */
  type: string;
  cle: string;
  declencheLe: string;
  libelle: string;
  severite: 'INFO' | 'WARNING' | 'ALERTE';
  /** `null` for an alert about nobody in particular — a stale swap request, say. */
  animateurId: string | null;
  /** Resolved server-side at read time; `null` when the fiche is gone. */
  nomAffiche: string | null;
  /**
   * Where the alert is acted upon, an address of the application — the
   * consignes of a weather alert's date, the form open on the suggested
   * preset; `null` for the others.
   */
  lien: string | null;
}

/**
 * What an échange would actually do for the animateur who asked. Three answers,
 * listed apart because they are not interchangeable for the person reading.
 */
export type NatureEchange =
  /** The colleague is free then: the créneau leaves your hands entirely. */
  | 'LIBERE'
  /** They work that same créneau: you swap seats and only change stand. */
  | 'CROISE'
  /** A seat on another créneau comes back — « je te laisse mon lundi, je prends ton mardi ». */
  | 'DIRIGE';

/**
 * One viable way out of a créneau, found by
 * `/api/espace-animateur/{jeton}/suggestions-echange`: the trade really holds
 * against the current planning, hard constraints included.
 */
export interface SuggestionEchangeView {
  animateurId: string;
  nomComplet: string;
  nature: NatureEchange;
  /** Set for `DIRIGE` only: the colleague's seat you would take in return. */
  creneauCibleId: number | null;
  /** ISO date of that seat. */
  dateCible: string | null;
  heureDebutCible: string | null;
  heureFinCible: string | null;
  standCibleId: string | null;
  standCibleNom: string | null;
}

/** Answer of « qui peut me remplacer ? » on one of my own seats. */
export interface SuggestionsEchangeView {
  creneauId: number;
  standId: string;
  /** Options, not colleagues: one colleague can hold several. */
  optionsEligibles: number;
  optionsEvaluees: number;
  /** The search stopped at its ceiling: the list is the best of what was tried, not everything. */
  listeTronquee: boolean;
  suggestions: SuggestionEchangeView[];
}

export type StatutDemandeEchange =
  'EN_ATTENTE_CIBLE' | 'PROPOSEE' | 'ACCEPTEE' | 'REFUSEE' | 'REFUSEE_CIBLE' | 'ANNULEE';

/** One demande d'échange with every label resolved, shared by the espace and the admin screen. */
export interface DemandeEchangeView {
  id: string;
  creneauId: number;
  date: string | null;
  heureDebut: string | null;
  heureFin: string | null;
  standId: string;
  standNom: string;
  demandeurId: string;
  demandeurNom: string;
  cibleId: string;
  cibleNom: string;
  /** Directed exchange only: the colleague's seat wanted in return — null on a plain (same-créneau) demande. */
  creneauCibleId: number | null;
  dateCible: string | null;
  heureDebutCible: string | null;
  heureFinCible: string | null;
  standCibleId: string | null;
  standCibleNom: string | null;
  motif: string | null;
  statut: StatutDemandeEchange;
  /** Hard-constraint prevalidation at submission; null while not evaluated. */
  prevalidationOk: boolean | null;
  /** Business descriptions of the hard constraints the échange would break. */
  contraintesViolees: string[];
  commentaireAdmin: string | null;
  creeLe: string;
  /** When the targeted colleague agreed or declined; null while they have not answered. */
  cibleDecideLe: string | null;
  decideLe: string | null;
  /**
   * When the publication announcing the decision left; null while the decision
   * has been taken but not yet communicated — the espace then still shows the
   * planning from before it (issue #531).
   */
  communiqueeLe: string | null;
}

/** A rate as the two counts it is made of; the denominator may be zero. */
export interface EchangeRate {
  numerateur: number;
  denominateur: number;
}

/** One delay of the foire, in seconds; the three figures are null when nothing was measured. */
export interface EchangeDelay {
  mesurees: number;
  /** Requests whose statut says the delay exists but that lack one of its timestamps. */
  sansHorodatage: number;
  medianeSecondes: number | null;
  centile90Secondes: number | null;
  moyenneSecondes: number | null;
}

export interface EchangeDayCount {
  jour: string;
  nombre: number;
}

export interface EchangeStandCount {
  standId: string;
  /** Null for a stand deleted since. */
  standNom: string | null;
  nombre: number;
}

export interface EchangeConstraintCount {
  contrainte: string;
  nombre: number;
}

/**
 * The statistics of the foire au planning over a period of creation days
 * (`GET /api/echanges/statistiques`): aggregates only, no name.
 */
export interface EchangeStatistics {
  /** First creation day counted; null = unbounded. */
  du: string | null;
  au: string | null;
  /** True when the period is the configured foire window. */
  fenetreFoire: boolean;
  fuseau: string;
  creees: number;
  dirigees: number;
  enAttenteCible: number;
  enAttenteOrganisation: number;
  acceptees: number;
  refusees: number;
  refuseesCible: number;
  annulees: number;
  accordCollegues: EchangeRate;
  acceptationOrganisation: EchangeRate;
  aboutissement: EchangeRate;
  prevalidees: EchangeRate;
  acceptationNonPrevalidees: EchangeRate;
  delaiReponseCollegue: EchangeDelay;
  delaiArbitrage: EchangeDelay;
  delaiCommunication: EchangeDelay;
  delaiAnnulation: EchangeDelay;
  parJourCreation: EchangeDayCount[];
  parJourEvenement: EchangeDayCount[];
  creneauRetire: number;
  parStand: EchangeStandCount[];
  contraintesViolees: EchangeConstraintCount[];
}

/** Payload of a new demande, one entry of the submission batch. */
export interface NouvelleDemandeEchange {
  creneauId: number;
  standId: string;
  cibleId: string;
  motif: string | null;
  /** Set together, they make the exchange directed: the colleague's seat wanted in return. */
  creneauCibleId?: number | null;
  standCibleId?: string | null;
}

/**
 * `/api/{stands|animateurs|creneaux}/usages`: what deleting a selection would
 * take with it, totalled over the whole selection — the figures the delete
 * confirmation shows. It informs and never blocks: no threshold, no refusal.
 */
export interface ReferenceUsage {
  /** Filled seats of the persisted plan referencing the selection. */
  affectations: number;
  /** Ad hoc constraints (« ajustements manuels ») naming it. */
  contraintesAdHoc: number;
  /** Locks freezing it. */
  verrouillages: number;
  /** Dates under consigne (issue #4) opening the stand, or that added the timeslot; always 0 for an animateur. */
  consignes: number;
}

/** One day of my covoiturage, as the espace says it — only the days I work. */
export interface CarpoolDayView {
  date: string;
  /** True: « même horaire que votre covoiturage » ; false: « horaires différents ce jour ». */
  aligned: boolean;
}

/* ---------- Self-service declaration of availability (issue #291) ---------- */

/** Lifecycle of a declaration: only one is ever `EN_ATTENTE` per animateur. */
export type StatutDeclaration = 'EN_ATTENTE' | 'APPLIQUEE' | 'REFUSEE';

/** One game category, as the espace offers it to pick from. */
export interface TypologieChoixView {
  id: string;
  label: string;
}

/** One declaration seen from the espace: what I said, and what became of it. */
export interface DeclarationView {
  id: string;
  statut: StatutDeclaration;
  /** ISO dates. */
  joursIndisponibles: string[];
  souhaits: string[];
  /** The same wishes, spelled out — a category dropped since falls back to its id. */
  souhaitsLabels: string[];
  commentaire: string | null;
  commentaireAdmin: string | null;
  creeLe: string;
  decideLe: string | null;
}

/** `/api/espace-animateur/{jeton}/disponibilites`: everything the declaration tab needs. */
export interface DeclarationEspaceView {
  /** False hides the form: the closure is enforced server-side too. */
  collecteOuverte: boolean;
  collecteDebut: string | null;
  collecteFin: string | null;
  /** ISO dates of the event days — the only ones a declaration may name. */
  joursEvenement: string[];
  typologies: TypologieChoixView[];
  /** What the organisation currently holds for me: the form opens on it. */
  joursActuels: string[];
  souhaitsActuels: string[];
  /** My single pending proposal, `null` when I have none — resending replaces it. */
  enAttente: DeclarationView | null;
  historique: DeclarationView[];
}

/** Payload of a declaration sent from the espace. */
export interface NouvelleDeclaration {
  joursIndisponibles: string[];
  souhaits: string[];
  commentaire: string | null;
}

/* ---------- Carpool: the grouped arrival ---------- */

/** Validated, or not yet (`EN_ATTENTE`): a refused or cancelled demand is deleted. */
export type StatutDemandeCoequipier = 'EN_ATTENTE' | 'VALIDEE';

/**
 * `GET /api/espace-animateur/{jeton}/covoiturage`: the Covoiturage tab —
 * « Je viens avec… », asked for apart from the declaration, on its window.
 */
export interface CarpoolEspaceView {
  /** A request can be sent now: the collection window of the declarations. */
  collectionOpen: boolean;
  collectionStart?: string | null;
  collectionEnd?: string | null;
  /** Who can be named: the edition's other animateurs. */
  colleagues: CollegueView[];
  /** The others in my car: validated group, else pending request. */
  teammateIds: string[];
  /** `null` when there is no car. */
  status?: StatutDemandeCoequipier | null;
  decidedAt?: string | null;
}

/** Payload of `POST /api/espace-animateur/{jeton}/covoiturage`; empty withdraws the pending request. */
export interface NewCarpoolRequest {
  teammateIds: string[];
}

/** A member of a declared car, named for the admin screen. */
export interface MemberView {
  animateurId: string;
  fullName: string;
}

/** `GET /api/disponibilites/coequipiers`: one covoiturage declared in the collection. */
export interface TeammateRequestView {
  id: string;
  animateurId: string;
  nature: string;
  status: StatutDemandeCoequipier;
  /** The declarant first, then the teammates they named. */
  members: MemberView[];
  /** Every other member declared the very same car. */
  confirmedByAll: boolean;
  /** Days the members' declared unavailabilities disagree on — the car cannot hold there. */
  divergentDayCount: number;
  divergentDays: string[];
  /** The `ARRIVEE_GROUPEE` exception the validation created or joined. */
  contrainteId: string | null;
  createdAt: string;
  decidedAt: string | null;
}

/** Answer of a validation: the demand, and what the created exception raised. */
export interface ValidatedCarpool {
  request: TeammateRequestView;
  avertissements: Avertissement[];
}

/** One member's day in a grouped arrival: first start and last end. */
export interface MemberHoursView {
  animateurId: string;
  start: string;
  end: string;
}

/** One day of one group, aligned or not. */
export interface GroupDayView {
  date: string;
  aligned: boolean;
  working: string[];
  /** Members holding no seat while another does. */
  absent: string[];
  arrivalSpreadMinutes: number;
  departureSpreadMinutes: number;
  hours: MemberHoursView[];
}

/** One `ARRIVEE_GROUPEE` group and its days. */
export interface GroupView {
  contrainteId: string;
  animateurIds: string[];
  misalignedDays: number;
  days: GroupDayView[];
}

/** `GET /api/planning/arrivees-groupees`: the grouped arrivals of the persisted plan, day by day. */
export interface GroupedArrivalReport {
  toleranceMinutes: number;
  groups: GroupView[];
}

/** One declaration on the admin screen, with the animateur named and the wishes spelled out. */
export interface DeclarationAdminView {
  id: string;
  animateurId: string;
  animateurNom: string;
  statut: StatutDeclaration;
  joursIndisponibles: string[];
  souhaits: string[];
  souhaitsLabels: string[];
  commentaire: string | null;
  commentaireAdmin: string | null;
  creeLe: string;
  decideLe: string | null;
  /** What the fiche says today, so the screen can show what applying would change. */
  joursActuels: string[];
  souhaitsActuelsLabels: string[];
}

/** Who the invitation mails reached, when the admin asked for them. */
export interface InvitationReport {
  envoyes: number;
  sansEmail: string[];
  echecs: string[];
}

/** Who « Envoyer les liens » writes to: nobody already invited this edition, or everybody who has not declared. */
export type DestinatairesInvitation = 'NOT_YET_INVITED' | 'NOT_YET_DECLARED';

/** `/api/disponibilites/configuration`: the collection window, closed by default. */
export interface ConfigurationCollecte {
  collecteOuverte: boolean;
  debut: string | null;
  fin: string | null;
  /** Stored: the nightly reminder, three days before `fin`, to the invited who declared nothing. */
  relanceAutomatique: boolean;
  /** Request only: mail every animateur their espace link now. Never echoed back. */
  prevenirAnimateurs?: boolean;
  /** Response only: `null` when no invitation was asked for. */
  invitation?: InvitationReport | null;
  /** Response only: switch on and today in the window by the server's clock — what « Envoyer les liens » needs. */
  ouverteAujourdhui?: boolean;
}

/** `/api/reference-data/impact-import`: what a scenario import would touch, for the confirmation dialog. */
export interface ImpactImport {
  animateurs: number;
  stands: number;
  postes: number;
  planningResolu: boolean;
  demandesEchange: number;
  demandesEnAttente: number;
  verrous: number;
}

/**
 * One person the next publication would write to (`/api/planning/publication`),
 * with the exact sentences they would read — the admin reviews them before
 * anything leaves.
 */
export interface DestinatairePublication {
  animateurId: string;
  nomAffiche: string;
  email: string | null;
  /** Nothing was ever published to them: their whole planning is the news. */
  premiereDiffusion: boolean;
  /** One line per moved vacation, in reading order. */
  changements: string[];
  /** Where their échange requests stand, if any. */
  demandes: string[];
  /** How many seats are new to them, of the sentences above. */
  ajouts: number;
  /** How many they no longer hold. */
  retraits: number;
  /** How many moved stand or hours. */
  deplacements: number;
  /**
   * Every one of their changes is the same vacation sliding on the same stand
   * by at most a quarter of an hour, and nothing else is waiting to be
   * announced: « ces trois-là ne bougent que de dix minutes ».
   */
  mineur: boolean;
  /** A previous publication deferred their message and they are still owed one. */
  reporte: boolean;
  /** Where their « j'ai lu » stands on the plan they were last sent. */
  confirmation: string | null;
  confirmeLe: string | null;
  /** The days their changes belong to (`AAAA-MM-JJ`) — the rule the Journée's « Changements » applies. */
  jours: string[];
}

/** `/api/planning/publication`: who is concerned, and what publishing would say. */
export interface ApercuPublication {
  /** No plan was ever published on this edition: the first one concerns everybody. */
  jamaisPublie: boolean;
  /** Nothing is persisted to publish at all. */
  planVide: boolean;
  /** A solve is running: publishing would freeze a plan about to be overwritten. */
  solveEnCours: boolean;
  dernierePublicationLe: string | null;
  nombreConcernes: number;
  /**
   * Days of the edition nobody marked « relu et accepté ». Said, never
   * enforced: publishing an unreviewed day is ordinary, doing it without
   * knowing is not.
   */
  journeesNonValidees: number;
  destinataires: DestinatairePublication[];
  /** People whose latest planning mail failed: nothing changed for them, they never received it. */
  envoisEnEchec: number;
  /** Seats of the persisted plan nobody holds. Counts only: said before sending, never blocking. */
  siegesVides: number;
  /** Mandatory-rule breaches of the persisted plan, scored when the preview is asked. */
  ecartsObligatoires: number;
  /** The edition has no phone number for the animateurs to call. */
  contactAbsent: boolean;
}

/** Why a planning mail went out: a publication, or the resend of one person's planning. */
export type NatureEnvoi = 'PUBLICATION' | 'RENVOI';

/** How a planning mail went: sent, failed, no address, or deferred by the admin. */
export type StatutEnvoi = 'ENVOYE' | 'ECHEC' | 'SANS_EMAIL' | 'EXCLU';

/** Why a send failed — a short code, never the mail server's message. */
export type CauseEchec = 'ADRESSE_REFUSEE' | 'BOITE_PLEINE' | 'SERVEUR_INJOIGNABLE' | 'AUTRE';

/** One published version: « v3 · 01/09 ». */
export interface VersionPubliee {
  snapshotId: number;
  numero: number;
  publieLe: string | null;
}

/** The latest planning mail of one person. */
export interface DernierEnvoi {
  nature: NatureEnvoi;
  statut: StatutEnvoi;
  cause: CauseEchec | null;
  envoyeLe: string;
  /** The version it carried, when there was one. */
  numero: number | null;
}

/** One person of the Diffuser table (`/api/planning/publication/etat`). */
export interface LigneEnvoi {
  animateurId: string;
  nomAffiche: string;
  /** An address is on their fiche; the address itself stays there. */
  email: boolean;
  /** The published plan gives them a seat: an acknowledgement is expected. */
  affecte: boolean;
  /** The version they were last told about, null when never told. */
  version: VersionPubliee | null;
  envoi: DernierEnvoi | null;
  rappelVeilleLe: string | null;
  rappelVeilleEchec: boolean;
  relanceLe: string | null;
  relanceEchec: boolean;
  /** `NON_VU`, `CONFIRME` or `RELANCE`. */
  confirmation: string;
  confirmeLe: string | null;
  /** The next publication would write to them. */
  aPrevenir: boolean;
  /** A publication deferred them and nothing has reached them since. */
  differe: boolean;
  /** The days their pending changes belong to. */
  joursAPrevenir: string[];
  /**
   * The fiche's number, only on a silent or failed line and never for a read-only
   * account — the one to call; `null` otherwise or when the fiche has none.
   */
  telephone: string | null;
}

/** « Qui a reçu quelle version » — the whole Diffuser table. */
export interface EtatEnvois {
  derniereVersion: VersionPubliee | null;
  /** The night's sends are armed on this edition — off by default. */
  relancesAutomatiques: boolean;
  nombreConcernes: number;
  personnes: LigneEnvoi[];
}

/** How far the publication of the edition got: the count of people handled so far. */
export interface ProgressionPublication {
  enCours: boolean;
  depuis: string | null;
  envoyes: number;
  total: number;
}

/** Outcome of a publication: display names, ready to show. */
export interface RapportPublication {
  snapshotId: number;
  publieLe: string;
  envoyes: number;
  sansEmail: string[];
  echecs: string[];
  /** Who the admin took out of this send: they come back in the next count. */
  differes: string[];
  /** The instance limits the mail cadence: the mails leave in the background, the counts above are still zero. */
  envoiLance: boolean;
}

/** Where a planned send stands (« Prévenir plus tard »). */
export type PlannedPublicationState =
  'EN_ATTENTE' | 'EN_COURS' | 'ENVOYEE' | 'ANNULEE' | 'MANQUEE' | 'EDITION_INACTIVE' | 'SANS_OBJET';

/** The messages of a publication that was captured at once and leave later. */
export interface PlannedPublication {
  id: number;
  snapshotId: number;
  /** The instant they leave at, UTC: read it in {@link PlannedPublicationView.fuseau}. */
  envoyerLe: string;
  /** The only people to write to, `null` for everybody concerned. */
  cibles: string[] | null;
  etat: PlannedPublicationState;
  envoyes: number | null;
  echecs: number | null;
  etatLe: string;
}

/** The latest planned send of the edition and the zone of the instance its hour is read in. */
export interface PlannedPublicationView {
  planifiee: PlannedPublication | null;
  fuseau: string;
}

/** Plans the messages: a wall-clock time of the instance's zone, within seven days. */
export interface ScheduleRequest {
  quand: string;
  cibles?: string[] | null;
}

/** Outcome of mailing the individual plannings (`/api/planning/envoi/*`): display names, ready to show. */
export interface CompteRenduEnvoi {
  envoyes: number;
  sansEmail: string[];
  echecs: string[];
}

/** One hard constraint a simulated échange would newly violate, in business words. */
export interface ViolationDure {
  name: string;
  description: string;
  matchesSupplementaires: number;
}

/**
 * A seat moved by hand on a day view (issue #308), as the server scored — and,
 * on `POST /api/postes/{id}/deplacement`, applied — it. After the move the
 * source seat holds `animateurCibleId` (nobody when null) and `posteCibleId`,
 * when set, holds `animateurSourceId`: a drop on an empty seat moves, a drop on
 * a held seat or on a person who already works that créneau swaps, a drop on a
 * free person hands the seat over.
 */
export interface DeplacementSimulation {
  posteSourceId: string;
  posteCibleId: string | null;
  /** Null on a placement (`/placement`): the seat held nobody. */
  animateurSourceId: string | null;
  animateurCibleId: string | null;
  scoreAvant: HardMediumSoftScore;
  scoreApres: HardMediumSoftScore;
  delta: HardMediumSoftScore;
  /** True when the plan's hard score would get worse: the server refuses the write. */
  casseContrainteDure: boolean;
  nouvellesViolationsDures: ViolationDure[];
}

/** `/api/echanges/{id}/impact`: fresh simulation of a demande against the persisted planning. */
export interface EchangeSimulation {
  posteDemandeurId: string;
  posteCibleId: string | null;
  echangeCroise: boolean;
  standCibleId: string | null;
  scoreAvant: HardMediumSoftScore;
  scoreApres: HardMediumSoftScore;
  delta: HardMediumSoftScore;
  casseContrainteDure: boolean;
  nouvellesViolationsDures: ViolationDure[];
}

/**
 * Aggregate KPI of a plan (issue #89). The nullable fields are the ones that
 * depend on a stored score analysis: absent rather than invented when none
 * exists, because a zero score and an unknown score are not the same fact.
 * Deliberately non-nominative — fairness is a dispersion of hours, never a
 * ranking of named animateurs.
 */
export interface PlanningKpi {
  score: string | null;
  scoreHard: number | null;
  scoreMedium: number | null;
  scoreSoft: number | null;
  postesTotal: number;
  postesPourvus: number;
  animateursAffectes: number;
  standsDistincts: number;
  creneauxDistincts: number;
  heuresTotal: number | null;
  heuresMoyenne: number | null;
  heuresEcartType: number | null;
  heuresMin: number | null;
  heuresMax: number | null;
  heuresIncompletes: boolean;
  modificationsManuelles: number | null;
  tauxModificationsManuelles: number | null;
  dureeSolveSecondes: number | null;
  violationsParContrainte: Record<string, number>;
  /**
   * The medium score minus its floor — what a solve can actually move, the
   * figure to compare between two runs. Null when the floor was not measured
   * (a snapshot captured before it existed), like `violationsParContrainte`.
   */
  scoreMediumHorsPlancher: number | null;
  /** Constant part of the medium score, signed like it; null when not measured. */
  plancherMedium: number | null;
  /** Days under a consigne (issue #4) when the plan was measured; null on a row older than the measure. */
  journeesSousConsigne: number | null;
  /** Seat-hours the consignes' bands took away; null on a row older than the measure. */
  heuresFermeesParConsigne: number | null;
  /** The reading of the score of the analysis measured; null on a snapshot older than the reading. */
  lecture?: ScoreSentence[] | null;
  /** The weighting the plan was solved under, taken at launch; null when unknown (an older row). */
  dosage?: Dosage | null;
  /** Seats and staffed seats per day, keyed by ISO date; null on a row older than the figure. */
  couvertureParJour?: Record<string, DayCoverage> | null;
  /** Per game category, the hours to fill and the specialists when the solve ended; null on an older row. */
  parTypologie?: TypologieKpi[] | null;
}

/** One game category as a finished solve saw it: counts only, the label copied to survive a rename. */
export interface TypologieKpi {
  typologie: string;
  label: string;
  heures: number;
  specialistes: number;
}

/** One game category of the current edition against the past ones (specialists per hour to fill). */
export interface TypologieHistory {
  typologie: string;
  label: string;
  ratio: number;
  /** The median of the past editions; `null` with fewer than two of them. */
  ratioReference: number | null;
  /** `ratio / ratioReference − 1`; `null` without a reference. */
  ecart: number | null;
  /** A quarter below the reference or worse, with somebody entered. */
  alerte: boolean;
  /** The editions the median is read on. */
  editionsReference: string[];
}

/** The median absence rate of the past editions, beside the exact minimum it never changes. */
export interface AbsenceHistory {
  /** `null` with fewer than two measured editions. */
  tauxMedian: number | null;
  editions: string[];
  minimumTotal: number;
  /** The minimum divided by `1 − tauxMedian`, rounded up; `null` without a rate. */
  effectifSuggere: number | null;
}

/** `GET /api/staffing/historique`: the need against the past editions, for information. */
export interface StaffingHistory {
  parTypologie: TypologieHistory[];
  typologiesEnRetrait: number;
  absence: AbsenceHistory;
}

/** One day of a plan: how many seats it asks for, how many are staffed — never who. */
export interface DayCoverage {
  postes: number;
  pourvus: number;
}

/**
 * The weighting a solve ran under, reduced to what departs from a default:
 * `weights` from the deployment's, `disabled`/`enabled` from the catalogue's,
 * and `instanceWeights`, the deployment's own weights away from 1 — what says
 * « the instance changed » rather than « the edition retuned ».
 */
export interface Dosage {
  weights: Record<string, number>;
  instanceWeights: Record<string, number>;
  disabled: string[];
  enabled: string[];
  /** Rules the edition moved to the other level than the catalogue's (ADR 0106). */
  levels?: Record<string, 'OBLIGATOIRE' | 'PREFERENCE'>;
}

/** The level of an organisation rule on an edition: mandatory, or a preference at one of three positions. */
export type NiveauRegle =
  'OBLIGATOIRE' | 'PREFERENCE_FORTE' | 'PREFERENCE_NORMALE' | 'PREFERENCE_LEGERE';

/** One row of `GET /api/mesures-edition/indicateurs` (issue #89) — survives its edition's deletion. */
export interface KpiHistoriqueEntry {
  id: number;
  editionId: string;
  editionNom: string | null;
  kpi: PlanningKpi;
  creeLe: string | null;
}

/**
 * One check of « Prêt pour l'événement » (`GET /api/instance/sante`): a state
 * and the guide that explains it, never a configuration value.
 */
export interface ReadinessLine {
  code: string;
  /** How many were found wanting, for the checks that count; `null` for the others. */
  compte: number | null;
  libelle: string;
  /** What the check found when a number is not enough (an edition and its purge day); never a person. */
  detail: string | null;
  etat: 'OK' | 'ATTENTION' | 'NOT_APPLICABLE';
  guide: string;
}

/**
 * One line of the journal of conservation (`GET /api/instance/journal-conservation`): what the
 * application purged or pseudonymised — a nature, a moment, counts, never a name or an address.
 */
export interface ConservationLineView {
  id: number;
  survenuLe: string;
  /** `EDITION_PURGEE`, `COMPTE_PSEUDONYMISE`, or `EXPORT_PERSONNE`, `ANONYMISATION_PERSONNE`, `SUPPRESSION_PERSONNE`. */
  nature: string;
  objetId: string | null;
  nombreObjets: number;
  /** The counts table by table, a JSON object. */
  detail: string | null;
  compteId: string | null;
}

/** What an outcome of a person's request does to the rows of one table. */
export type RowFate = 'KEPT' | 'REDACTED' | 'REMOVED' | 'EMPTIED';

/** Who made a request about a person's data: the person, or their legal representative. */
export type RequesterKind = 'PERSONNE' | 'REPRESENTANT_LEGAL';

/** How the requester's identity was checked: a closed list, so that no free text can hold a name. */
export type IdentityCheck =
  | 'PIECE_IDENTITE'
  | 'COURRIEL_DEPUIS_ADRESSE_CONNUE'
  | 'CONNU_DE_L_ORGANISATION'
  | 'AUTRE_JUSTIFICATIF';

/** One fiche of one edition, as the administrator confirmed it for a request. */
export interface FicheRef {
  editionId: string;
  animateurId: string;
}

/** A fiche the search proposes (`GET /api/demandes-personne/candidats`): nothing here decides it is the person. */
export interface PersonCandidate {
  editionId: string;
  editionNom: string;
  animateurId: string;
  prenom: string;
  nom: string;
  email: string | null;
  dateNaissance: string;
}

/** The rows a fiche holds in one table, and what each outcome does to them. */
export interface PreviewLine {
  table: string;
  lignes: number;
  anonymisation: RowFate;
  suppression: RowFate;
}

export interface FichePreview {
  editionId: string;
  editionNom: string;
  animateurId: string;
  prenom: string;
  nom: string;
  lines: PreviewLine[];
}

/** A copy taken before a wipe that holds the person: deleted by both outcomes. */
export interface CopyPreview {
  editionId: string;
  id: number;
  origine: string;
  creeLe: string;
}

/** A sentence of the preview, by code; `portee` is `ANONYMISATION`, `SUPPRESSION` or `TOUTES`. */
export interface PreviewNote {
  code: string;
  portee: string;
}

/** What each outcome would touch, and what neither can (`POST /api/demandes-personne/apercu`). */
export interface PersonPreview {
  fiches: FichePreview[];
  copies: CopyPreview[];
  dumpsConserves: number;
  notes: PreviewNote[];
}

/** A request about a person: the confirmed fiches, who asked and how their identity was checked. */
export interface PersonRequest {
  fiches: FicheRef[];
  demandeur?: RequesterKind;
  verification?: IdentityCheck;
}

/** What an operation did to one edition's fiche: counts per table, never a name. */
export interface EditionOutcome {
  editionId: string;
  objets: Record<string, number>;
  /** Done now, found already done by a retry, or failed — the others of the request are not undone. */
  etat: 'DONE' | 'ALREADY_DONE' | 'FAILED';
  /** Why it failed, a sentence naming nobody; `null` unless failed. */
  refus: string | null;
}

export interface PersonOutcome {
  editions: EditionOutcome[];
  copiesSupprimees: number;
}

/** One dump present in the automatic-backup directory (`GET /api/backups`). */
export interface FichierSauvegarde {
  name: string;
  sizeBytes: number;
  createdAt: string;
}

/** Outcome of the last automatic backup, successful or not. */
export interface ExecutionSauvegarde {
  attemptedAt: string | null;
  succeeded: boolean;
  file: string | null;
  message: string | null;
}

/**
 * The automatic backup as the Paramètres screen sees it. Everything but
 * `active` is read-only here: the destination directory and the retention are
 * environment variables of the deployment, because a disk path and how many
 * copies a volume holds are decided with that volume, not from a browser.
 */
export interface EtatSauvegarde {
  configured: boolean;
  directory: string | null;
  active: boolean;
  retention: number;
  cron: string;
  zone: string;
  nextRun: string | null;
  lastRun: ExecutionSauvegarde;
  files: FichierSauvegarde[];
  directoryError: string | null;
  /** A backup is configured but MAIL_ADMIN is empty: a failed night alerts nobody. */
  alertRecipientMissing: boolean;
  /** The dumps, the manual one included, are written encrypted (`BACKUP_ENCRYPTION_KEY` is set). */
  encrypted: boolean;
  /** « Sauvegarder maintenant » is being written. */
  manualRunning: boolean;
  /** Last manual attempt since the server started; `attemptedAt` is null when none. */
  manualRun: ExecutionSauvegarde;
  /** The manual dump on disk, which the nightly rotation never touches. */
  manualFile: FichierSauvegarde | null;
}

/**
 * One line of `GET /api/debug/versions`: an application version that opened
 * this database, when it first did, and the latest migration applied then. A
 * new line each time the version changes, so a rollback shows as a line of its
 * own — what the schema guard cites when it refuses to boot.
 */
export interface ApplicationVersion {
  version: string;
  firstStartedAt: string;
  /** `null` only on a line written before Flyway's history held anything. */
  latestMigration: string | null;
}

/* ---------------------------- Webhooks sortants ---------------------------- */

/** How a delivery is shaped: signed JSON, or one of the four chat presets. */
export type WebhookFormat = 'GENERIC' | 'SLACK' | 'DISCORD' | 'MATRIX' | 'TELEGRAM';

/** Where one delivery stands. */
export type WebhookDeliveryStatus = 'PENDING' | 'DELIVERED' | 'FAILED' | 'ABANDONED';

/** One line of the journal of a webhook. `error` is a fixed sentence, never the receiver's body. */
export interface WebhookDeliveryView {
  id: string;
  /** The published code: `planning.publie`, `test`… */
  event: string;
  createdAt: string | null;
  attempts: number;
  maxAttempts: number;
  status: WebhookDeliveryStatus;
  httpStatus: number | null;
  durationMs: number | null;
  error: string | null;
  nextAttemptAt: string | null;
  lastAttemptAt: string | null;
}

/**
 * A webhook of the instance. `destination` is masked when the address is the
 * secret (Slack, Discord, Matrix) and never carries the Telegram token.
 */
export interface WebhookView {
  id: string;
  name: string;
  format: WebhookFormat;
  destination: string;
  chatId: string | null;
  events: string[];
  active: boolean;
  createdAt: string | null;
  modifiedAt: string | null;
  lastDelivery: WebhookDeliveryView | null;
}

/**
 * What the form sends. `url` carries the address of every format but Telegram,
 * whose bot token travels in `token`; blank on an edit means « unchanged ».
 */
export interface WebhookRequest {
  name: string;
  format: WebhookFormat;
  url: string | null;
  token: string | null;
  chatId: string | null;
  events: string[];
  active: boolean;
  /**
   * The `modifiedAt` the form loaded, sent back on an edit: the server refuses
   * the write (409, `MODIFICATION_CONCURRENTE`) if the webhook was written
   * since. `null` or absent checks nothing.
   */
  modifiedAt?: string | null;
}

/** A webhook just written, and its HMAC secret when this very call generated one. */
export interface WebhookSaved {
  webhook: WebhookView;
  secret: string | null;
}

export interface WebhookSecret {
  secret: string;
}

/** The outcome of « Envoyer un test ». */
export interface WebhookTestResult {
  status: WebhookDeliveryStatus;
  httpStatus: number | null;
  durationMs: number;
  error: string | null;
}

/* ------------------------------- Weather alert ----------------------------- */

/**
 * What the weather alert watches on this edition, and which consigne preset
 * it suggests per phenomenon — a suggestion, never applied.
 */
export interface ParametresMeteo {
  actif: boolean;
  /** Days ahead, 1 to 14. */
  horizonJours: number;
  /** °C, daily maximum. */
  seuilTemperature: number;
  /** km/h, daily maximum gust. */
  seuilRafales: number;
  orage: boolean;
  prereglageChaleur: string | null;
  prereglageVent: string | null;
  prereglageOrage: string | null;
  /** The precondition of the next save. */
  modifieLe: string | null;
}

/** How the last morning query ended. */
export type WeatherOutcome = 'READ' | 'OUT_OF_FORECAST' | 'NO_PLACE' | 'UNREACHABLE';

export interface WeatherState {
  outcome: WeatherOutcome | null;
  lastAttemptAt: string | null;
  lastReadAt: string | null;
  unreachableSince: string | null;
  error: string | null;
}

export interface WeatherSettingsView {
  settings: ParametresMeteo;
  state: WeatherState;
  /** `METEO_ENABLED`: false cuts the feature for the instance. */
  serviceEnabled: boolean;
  /** Whether this edition may emit outward at all — whether it is the active one. */
  editionMayEmit: boolean;
}

/** One date of « Tester maintenant ». `exceeded` holds `chaleur`, `rafales`, `orage`. */
export interface WeatherDaySummary {
  date: string;
  maxTemperature: number | null;
  maxGust: number | null;
  storm: boolean;
  places: number;
  exceeded: string[];
}

export interface WeatherTestReport {
  outOfForecast: boolean;
  noPlace: boolean;
  error: string | null;
  days: WeatherDaySummary[];
}

/* --------------------------- Mode « jour J » ------------------------------ */

/**
 * `/api/horloge`: the development-, demonstration- and staging-only override of the server's
 * notion of today, and whether this server would accept one.
 */
export interface DateJourJView {
  /** `AAAA-MM-JJ`, or `null` when the real clock is in use. */
  dateDuJour: string | null;
  /** `HH:mm`, `null` while the wall clock gives the time — always `null` without a date. */
  heureDuJour: string | null;
  /**
   * Server under `quarkus:dev` or launched with `HORLOGE_SIMULEE_AUTORISEE=true`. Hides the field when false — the guard
   * itself is server-side, on the write endpoint.
   */
  modifiable: boolean;
}

/** One timeslot of the day still ahead of the reference time. */
export interface CreneauJourJ {
  id: number;
  date: string;
  heureDebut: string;
  heureFin: string;
  /** Started but not over: the one nobody is standing at right now. */
  enCours: boolean;
}

/** Somebody holding at least one seat over the remaining timeslots. */
export interface AnimateurAffecte {
  animateurId: string;
  nomAffiche: string;
  postesRestants: number;
  absent: boolean;
  /** The seat under way, or the next one; `null` when none is left today. */
  prochainPoste: PersonSeat | null;
}

/** Where somebody is now or goes next; the teammates are first names only. */
export interface PersonSeat {
  standNom: string;
  lieu: string | null;
  heureDebut: string;
  heureFin: string;
  enCours: boolean;
  coequipiers: string[];
}

/** An unstaffed seat on a remaining timeslot. */
export interface PosteAPourvoir {
  posteId: string;
  standId: string;
  standNom: string;
  creneauId: number;
  heureDebut: string;
  heureFin: string;
  /** A lock covers it: the repair assistant refuses to write here until it is lifted. */
  verrouille: boolean;
  /**
   * The published plan had somebody on it — opened since, by an absence:
   * « nouveau depuis ce matin », where the others are holes everybody knew.
   */
  nouveau: boolean;
  /** The rest of a seat split at « now »: repairing it covers what is left of the timeslot. */
  resteDuCreneau: boolean;
}

/** One timeslot of an absence, with the trace the ad hoc exception carries. */
export interface EntreeAbsence {
  contrainteId: string;
  creneauId: number;
  heureDebut: string | null;
  heureFin: string | null;
  raison: string | null;
  creeParUtilisateurId: string | null;
  /** The author's name (else address) when it is an account of the application. */
  creeParNom: string | null;
  creeLe: string | null;
  /** False when the exception names several animateurs: it is not this screen's to undo. */
  annulable: boolean;
}

/** Somebody missing today, and over which timeslots. */
export interface AbsenceJourJ {
  animateurId: string;
  nomAffiche: string;
  entrees: EntreeAbsence[];
}

/** An animateur of the edition, named. */
export interface AnimateurNomme {
  animateurId: string;
  nomAffiche: string;
  /** The fiche's phone number, `null` when it has none — the replacement has to be called. */
  telephone: string | null;
}

/** `/api/jour-j`: the whole event-day screen in one answer. */
export interface EtatJourJ {
  /** The journée being looked at — it starts at its first timeslot, not at midnight. */
  date: string;
  /**
   * The moment "remaining" is counted from, as the *server* reads its clock. A
   * full instant, not an hour: a journée running past midnight puts it on the
   * calendar date *after* `date`.
   */
  maintenant: string;
  creneauxDuJour: number;
  creneauxRestants: CreneauJourJ[];
  animateursDeService: AnimateurAffecte[];
  postesAPourvoir: PosteAPourvoir[];
  absences: AbsenceJourJ[];
  /**
   * The whole roster. The replacements the assistant proposes are by definition
   * *not* on duty, and they still have to be named on the button that hands
   * them a seat.
   */
  animateurs: AnimateurNomme[];
  /** The consigne governing this day (issue #4), `null` on an ordinary day. */
  consigne: ConsigneJourJ | null;
  /** Absences reported from the espaces and not settled yet, from this day on (issue #533). */
  signalements: SignalementJourJ[];
  /** « Il manque quelqu'un » reported by a responsable de stand on a shift and not filed yet. */
  manques: ManqueJourJ[];
  /** « J5 »: the day's rank from the event's first day. */
  jourNumero: number;
  /** Stands holding a seat over the remaining timeslots. */
  standsOuverts: number;
  /** The wall display's alerts — one calculation for both screens —, on the day under way only. */
  alertes: MuralAlert[];
  /**
   * The people whose schedule differs from the published plan: « Prévenir les
   * N personnes » publishes to them and nobody else.
   */
  aPrevenir: string[];
  /** Swap requests waiting for a decision. */
  echangesAArbitrer: number;
}

/** An absence reported from an espace and not settled yet, named for the organisation. */
export interface SignalementJourJ {
  id: number;
  animateurId: string;
  nomAffiche: string;
  portee: PorteeSignalement;
  date: string;
  creneauId: number | null;
  standId: string | null;
  standNom: string | null;
  heureDebut: string | null;
  heureFin: string | null;
  motif: MotifSignalement | null;
  delayMinutes: number | null;
  signaleLe: string;
}

/** A shift a responsable de stand says somebody is missing on: a stand and a window, never a person. */
export interface ManqueJourJ {
  id: number;
  standId: string;
  standNom: string;
  debut: string;
  fin: string;
  signaleLe: string;
}

/** What one « marquer absent » wrote, so the screen goes straight to the holes it opened. */
export interface AbsenceMarquee {
  animateurId: string;
  nomAffiche: string;
  entrees: EntreeAbsence[];
  postesLiberes: PosteAPourvoir[];
}

/** A stand closed from the screen for the rest of today (« Fermer maintenant »). */
export interface StandClosure {
  standId: string;
  standName: string;
  /** The minute it closed at, `HH:mm`. */
  since: string;
  /** What the organisation typed; `null` for a closure written by hand elsewhere. */
  reason: string | null;
}

/** What closing one stand did to its seats. */
export interface ClosedStand {
  standId: string;
  standName: string;
  /** Seats that left the plan: the ones ahead, and an empty one under way. */
  seatsRemoved: number;
  /** Held seats under way, cut at the minute: what was held stays held. */
  seatsCut: number;
}

/** Somebody a closure freed: still free, to be placed by hand. */
export interface FreedPerson {
  animateurId: string;
  displayName: string;
  telephone: string | null;
  standNames: string[];
  /** Where they hold a seat again since, read from the plan; `null` while still to place. */
  replaced: Replacement | null;
}

/** The seat a freed person holds elsewhere, from the closure on. */
export interface Replacement {
  standName: string;
  from: string;
  to: string;
}

/** The answer of « Fermer maintenant ». */
export interface ClosureOutcome {
  date: string;
  since: string;
  stands: ClosedStand[];
  freed: FreedPerson[];
}

/** The closures of today and, kept by the server, who they freed. */
export interface ClosureState {
  closures: StandClosure[];
  freed: FreedPerson[];
}

/** What « Fermer maintenant » sends. */
export interface ClosureRequest {
  standIds: string[];
  reason: string;
}

/* ----------------------- Tabular import of animateurs ---------------------- */

/**
 * Which column of an uploaded CSV feeds which field of an `Animateur`, by
 * **column index**. `null` means "not in the file": an unmapped field never
 * touches an animateur who already exists, which is what makes a partial
 * catch-up file safe.
 */
export interface AnimateurCsvMapping {
  prenom: number | null;
  nom: number | null;
  dateNaissance: number | null;
  email: number | null;
  manager: number | null;
  competences: number | null;
  souhaits: number | null;
  joursIndisponibles: number | null;
  telephone: number | null;
}

/** What one row of the file does. */
export type ImportCsvAction = 'CREATED' | 'UPDATED' | 'REJECTED';

/** One data row of the file, as the report shows it. */
export interface ImportCsvLigne {
  /** Physical line of the file, counted from 1 — what the operator acts on. */
  line: number;
  label: string;
  animateurId: string | null;
  action: ImportCsvAction;
  reasons: string[];
  warnings: string[];
  /** The off days the fiche would carry *after* the import, merged or replaced. */
  joursIndisponibles: string[];
  /** Who this row probably duplicates — empty when nothing is flagged, and on a rejected row. */
  doublonDe: ImportCsvDoublon[];
}

/**
 * Why a row was flagged: another row of the file (`ROW`), a fiche the import
 * keeps (`FICHE`), one a full replacement deletes (`REPLACED`), a fiche
 * reached by its name alone and born another day (`NAMESAKE`), or one reached
 * by its name alone whose address the row replaces (`NEW_ADDRESS`).
 */
export type ImportCsvDoublonKind = 'ROW' | 'FICHE' | 'REPLACED' | 'NAMESAKE' | 'NEW_ADDRESS';

/** One probable duplicate of a row: exactly one of `line` and `animateurId` is set. */
export interface ImportCsvDoublon {
  kind: ImportCsvDoublonKind;
  line: number | null;
  animateurId: string | null;
}

/** The same shape answers the preview and the write; `applied` tells them apart. */
export interface ImportCsvRapport {
  applied: boolean;
  columns: string[];
  mapping: AnimateurCsvMapping;
  separator: string;
  total: number;
  accepted: number;
  rejected: number;
  created: number;
  updated: number;
  deleted: number;
  /**
   * Accepted rows flagged as a probable duplicate or namesake (a fiche whose
   * address the name alone replaces included) — warned, never refused.
   */
  doublonsProbables: number;
  rows: ImportCsvLigne[];
  warnings: string[];
}

/** How many rows each referential would write, keyed by its export target. */
export type VolumesExportCsv = Partial<Record<ExportCsvTarget, number>>;

/** The six referentials the CSV export offers, each optional. */
export type ExportCsvTarget =
  'TYPOLOGIES' | 'EMPLACEMENTS' | 'STANDS' | 'CRENEAUX' | 'JOURNEES_TYPES' | 'ANIMATEURS';

/**
 * One part of the end-of-event archive, named as its query flag: the manifest
 * `LISEZMOI.txt` is always there and is not one of them.
 */
export type ArchivePart =
  | 'bilan'
  | 'pdfGlobal'
  | 'equite'
  | 'heures'
  | 'referentiels'
  | 'scenario'
  | 'publication'
  | 'individuels';

/** What would come out empty right now: the screen greys those parts out. */
export interface ArchiveAvailability {
  planResolu: boolean;
  publie: boolean;
  /** The event is over and a plan was published: the summary has something to measure against. */
  bilanDisponible: boolean;
  /** A solve holds the edition: the archive carries the last persisted plan. */
  resolutionEnCours: boolean;
}

/* ------------- Competence grid (`/api/animateurs/competences`) ------------- */

/**
 * One row of a grid save: the animateur's whole map of appreciations — a
 * typologie left out is an appreciation removed, as the fiche form does — and
 * the stamp the grid read, sent back as this row's own precondition (issue #362).
 */
export interface SaisieAnimateurCompetences {
  animateurId: string;
  modifieLe: string | null;
  competences: Record<string, NiveauCompetence>;
}

/** How one saved row ended: written, refused because the fiche moved since the read, or refused otherwise. */
export type ResultatLigneCompetences = 'WRITTEN' | 'STALE' | 'REJECTED';

export interface LigneSaisieCompetences {
  animateurId: string;
  resultat: ResultatLigneCompetences;
  message: string | null;
  /** The stamp written, or on a `STALE` row the fiche's current one. */
  modifieLe: string | null;
}

/** One line per row sent, in the order sent — the rows are independent. */
export interface RapportSaisieCompetences {
  animateurs: LigneSaisieCompetences[];
}

/** Body of both calls — the file travels again, so the write re-validates it. */
export interface ImportCsvDemande {
  fileName: string;
  content: string;
  mapping: AnimateurCsvMapping | null;
  replaceAnimateurs: boolean;
  replaceJoursIndisponibles: boolean;
}

/**
 * The organisation's contact (`/api/parametres-contact`), shown in the espace
 * animateur: a phone number and an address, both optional — `null` when not
 * published.
 */
export interface ContactOrganisation {
  telephone: string | null;
  email: string | null;
}

/**
 * Per-edition delays of the scheduled notifications (`/api/parametres/notifications`).
 * Whether anything leaves is not decided here: only the active edition sends.
 */
export interface ParametresNotifications {
  /** When this section was last written: sent back by the write as its precondition (issue #362); `null` or absent checks nothing. */
  modifieLe?: string | null;
  /** `HH:mm` local time, from which the day-before reminder may go out. */
  heureRappelVeille: string;
  delaiRelanceHeures: number;
  ancienneteEchangeJours: number;
  /** Minutes before each shift that the calendar alarm goes off, 5 to 120; 0 writes none. */
  alarmeVacationMinutes: number;
}

/** What `/api/reference-data/valider-scenario-fichier` says of an uploaded scenario. */
export interface ScenarioValidationResult {
  valide: boolean;
  erreurs: string[];
  /** What an import would accept but say: an older format converted, a file that looks cut short. */
  avertissements: string[];
}

/* --------------------------- Edition status (home) --------------------------- */

/**
 * The states a line of the home checklist can be in
 * (`/api/editions/courant/etat`), from the step still ahead to the step
 * behind. `INFO` carries figures worth reading that hold nothing back — the
 * screen draws it apart from `ATTENTION`, which is what waits on a decision.
 */
export type StatutEtat = 'A_FAIRE' | 'ATTENTION' | 'INFO' | 'FAIT';

export interface EtatReferentiels {
  stands: number;
  animateurs: number;
  creneaux: number;
  /**
   * Typologies a stand proposes and nobody masters, polyvalents aside — enough
   * to turn the step « à vérifier ».
   */
  typologiesOrphelines: number;
  statut: StatutEtat;
}

/**
 * The four families of the referential an organiser can freeze once their
 * preparation is over (ADR 0052) — the constant names are on the wire.
 */
export type FreezeFamily = 'STANDS' | 'CRENEAUX' | 'TYPOLOGIES_EMPLACEMENTS' | 'COMPETENCES';

/** One family and whether it is frozen, from `GET /api/editions/courant/gel`. */
export interface EtatGel {
  famille: FreezeFamily;
  /** How the server names the family, in French. */
  libelle: string;
  fige: boolean;
  /** When it was frozen, `null` while it is open. */
  figeLe: string | null;
}

/**
 * The freeze block of the home checklist: `FAIT` once the stands and the
 * timeslots are frozen, `INFO` otherwise — freezing is offered, never required.
 */
export interface EtatGelReferentiel {
  familles: EtatGel[];
  statut: StatutEtat;
}

/** The coherence checklist of the referential, counted by severity and line by line. */
export interface EtatCoherence {
  bloquants: number;
  aVerifier: number;
  informations: number;
  statut: StatutEtat;
  /** The checklist line by line, worded for this caller — the home screen reads it here. */
  report: CoherenceReport;
}

export interface EtatCollecte {
  ouverte: boolean;
  declarationsEnAttente: number;
  declarationsTraitees: number;
  statut: StatutEtat;
}

export interface EtatOuvertures {
  anomalies: number;
  /** Windows that overlap no créneau of their date: a stand said open at an hour the grid does not have. */
  fenetresSansEffet: number;
  standsJamaisOuverts: number;
  statut: StatutEtat;
}

export interface EtatBesoin {
  animateurs: number;
  minimum: number;
  manque: number;
  /** Game categories less well staffed than in the past editions: for information, never blocking. */
  typologiesEnRetrait: number;
  statut: StatutEtat;
}

export interface EtatResolution {
  resolue: boolean;
  resoluLe: string | null;
  /** `null` without an analysis of the persisted plan in memory (a restart). */
  score: string | null;
  scoreHorsPlancher: string | null;
  faisable: boolean | null;
  /** Computed server-side: reference data changed after the solve. */
  dataStale: boolean;
  /** The seats were edited after the analysis behind `lecture`. */
  planChangedSince: boolean;
  solveEnCours: boolean;
  statut: StatutEtat;
  /** The last analysis read out in sentences — what the home screen shows instead of the raw score. */
  lecture: ScoreSentence[];
}

export interface EtatProblemes {
  bloquants: number;
  avertissements: number;
  /**
   * False when no rule analysis is in memory — the store is per-process, so
   * after a restart nothing has measured the rules until a solve or a visit to
   * Contraintes. The capacity causes are counted either way.
   */
  reglesAnalysees: boolean;
  statut: StatutEtat;
}

export interface EtatPublication {
  jamaisPublie: boolean;
  dernierePublicationLe: string | null;
  personnesAPrevenir: number;
  statut: StatutEtat;
  /** People whose latest planning mail failed: the line is never « à jour » while one is left. */
  envoisEnEchec: number;
}

export interface EtatConfirmations {
  confirmes: number;
  relances: number;
  silencieux: number;
  /** Not reached rather than silent: « à vérifier » at once. */
  echecsEnvoi: number;
  /** « À vérifier » only once `delaiRelanceHeures` have passed since the publication. */
  statut: StatutEtat;
  /** The nightly sends are armed on this edition (Paramètres › E-mails): off by default. */
  relancesAutomatiques: boolean;
  delaiRelanceHeures: number;
}

export interface EtatFoire {
  ouverte: boolean;
  demandesEnAttente: number;
  statut: StatutEtat;
}

/** How far the « relu et accepté » of the edition has got. */
export interface EtatRelecture {
  /** Days the timeslots span; zero before the grid exists. */
  journees: number;
  journeesValidees: number;
  statut: StatutEtat;
}

/**
 * Where the current edition stands in its cycle — the checklist of the home
 * screen, one block per step, computed server-side in one call. Counts and
 * dates only: no name ever travels here.
 */
export interface EtatEdition {
  editionId: string;
  editionNom: string;
  referentiels: EtatReferentiels;
  gel: EtatGelReferentiel;
  coherence: EtatCoherence;
  collecte: EtatCollecte;
  ouvertures: EtatOuvertures;
  besoin: EtatBesoin;
  resolution: EtatResolution;
  problemes: EtatProblemes;
  relecture: EtatRelecture;
  publication: EtatPublication;
  confirmations: EtatConfirmations;
  foire: EtatFoire;
  aTraiter: EtatATraiter;
  evenement: EtatEvenement;
}

/**
 * The event's bounds, derived from the timeslots: `null` both without any.
 * `termine` once the last day is behind today — the screen then offers the archive.
 */
export interface EtatEvenement {
  premierJour: string | null;
  dernierJour: string | null;
  termine: boolean;
  /** The server's today, the simulated one when the clock is frozen. */
  aujourdhui: string;
  /** Which form the home screen takes. */
  phase: PhaseEvenement;
  /** The day under way, only while the event runs. */
  jour: EtatJour | null;
}

/** Before the first day (or without any day), from the first to the last, after it. */
export type PhaseEvenement = 'PREPARATION' | 'EVENEMENT' | 'APRES';

/**
 * The day under way, counted by the wall display (stands, empty seats) and
 * the mode jour J (absences): « J5 · 60 stands ouverts · 23 places vides ».
 */
export interface EtatJour {
  date: string;
  /** Rank from the first day of the event, the first being 1. */
  numero: number;
  standsOuverts: number;
  placesVides: number;
  absents: number;
  echangesAArbitrer: number;
}

/**
 * « À traiter aujourd'hui »: what waits on a decision of the organiser, judged
 * on the server's today (the recette clock when frozen). Counts and dates only;
 * every subject is hidden at zero.
 */
export interface EtatATraiter {
  aujourdhui: string;
  declarationsEnAttente: number;
  plusAncienneDeclaration: string | null;
  /** Swap requests the colleague agreed to, waiting on the organisation. */
  echangesAArbitrer: number;
  /** Among them, those waiting longer than `seuilAncienneteJours`. */
  echangesEnAlerte: number;
  seuilAncienneteJours: number;
  plusAncienEchange: string | null;
  horizonJours: number;
  /** Days within the horizon, today included, not yet accepted — once there is a plan. */
  journeesNonRelues: string[];
  /** Seated, never answered, never reminded, told more than `silenceJours` days ago. */
  silencieuxARelancer: number;
  silenceJours: number;
  donneesModifiees: boolean;
  personnesAPrevenir: number;
  /** Day-before reminders the night could not send (no address), for a day still ahead. */
  rappelsNonEnvoyes: number;
  /** Reminders of the silent the night could not send, since the last publication. */
  relancesNonEnvoyees: number;
  /** People whose latest planning mail failed: Diffuser's « échec » filter lists them. */
  envoisEnEchec: number;
  /** The last nightly backup failed. */
  sauvegardeEnEchec: boolean;
  sauvegardeEchecLe: string | null;
}

/** The families the coherence checklist is grouped by, in reading order. */
export type CoherenceFamily = 'STANDS' | 'CRENEAUX' | 'ANIMATEURS' | 'AJUSTEMENTS' | 'CAPACITE';

/** How much a line of the checklist holds the edition back. */
export type CoherenceSeverity = 'BLOQUANT' | 'A_VERIFIER' | 'INFORMATION';

/** What a line of the checklist is about: the fiche or screen that corrects it follows from it. */
export type CoherenceSubject =
  | 'STAND'
  | 'CRENEAU'
  | 'ANIMATEUR'
  | 'CONTRAINTE_AD_HOC'
  | 'VERROUILLAGE'
  | 'TYPOLOGIE'
  | 'EDITION';

/**
 * One anomaly of the checklist: the source's code and sentence, and the id of
 * what `objet` designates (`null` for the edition as a whole).
 */
export interface CoherenceIssue {
  famille: CoherenceFamily;
  gravite: CoherenceSeverity;
  code: string;
  message: string;
  objet: CoherenceSubject;
  objetId: string | null;
  date: string | null;
}

/** The counts of one family, the header of its group. */
export interface FamilyCount {
  famille: CoherenceFamily;
  bloquants: number;
  aVerifier: number;
  informations: number;
}

/** What `GET /api/editions/courant/coherence` returns. */
export interface CoherenceReport {
  bloquants: number;
  aVerifier: number;
  informations: number;
  familles: FamilyCount[];
  anomalies: CoherenceIssue[];
}

/** Why a reading outlives a solve (ADR 0069). */
export type KeepReason = 'PASSE' | 'VERROU' | 'INCHANGEE';

/** A reading « Recommencer de zéro » would keep, and why. */
export interface KeptReading {
  /** `AAAA-MM-JJ`. */
  jour: string;
  motif: KeepReason;
}

/** One day of the grid and where it stands (ADR 0121); a frozen day may carry no reading. */
export interface DayStateView {
  /** `AAAA-MM-JJ`. */
  jour: string;
  etat: DayState;
  validationId?: string | null;
  valideLe?: string | null;
  /** The admin account the reading was written under. */
  validePar?: string | null;
  commentaire?: string | null;
}

/** The codes of the four prerequisites, as the server names them. */
export type CodePrerequis =
  'ECARTS_DURS' | 'SIEGES_VIDES' | 'PAUSES_NON_RELAYEES' | 'POSTES_IRREMPLACABLES';

/** One prerequisite of a day, as a figure — the wording is the screen's. */
export interface PrerequisValidation {
  code: CodePrerequis;
  /** False when no analysis is available: « non vérifié », never « satisfait ». */
  connu: boolean;
  satisfait: boolean;
  nombre: number;
}

/** What to check before accepting one day. */
export interface PrerequisJournee {
  jour: string;
  validee: boolean;
  /** The reading that stands, so the panel withdraws exactly the one it shows. */
  validationId: string | null;
  valideeLe: string | null;
  validePar: string | null;
  /** The name (else address) of that account, resolved by the server; `null` when it is no account. */
  valideParNom: string | null;
  commentaire: string | null;
  prerequis: PrerequisValidation[];
  tousSatisfaits: boolean;
  /** Where the day stands (ADR 0121): a frozen day may carry no reading. */
  etat: DayState;
}

/** The free note of a seat group (stand, day, hours); `orpheline` when no seat carries its key any more. */
export interface NoteSiegeView {
  standId: string;
  jour: string;
  heureDebut: string;
  heureFin: string;
  texte: string;
  modifieLe: string;
  orpheline: boolean;
}

/** What a screen sends to lay or change a note. */
export interface NoteSiegeWrite {
  texte: string;
  modifieLe: string | null;
}

/** What a screen sends to move the days of a range to one state, from the day the path names. */
export interface DayStateBatch {
  etat: DayState;
  /** The last day of the range, `AAAA-MM-JJ`. */
  jusqua: string;
  commentaire: string | null;
  /** The days of the range to leave alone. */
  passer: string[];
}

/** A day of a range before anything is written: its state and what to check on it. */
export interface DayPreview {
  jour: string;
  etat: DayState;
  /** No timeslot that day: it cannot be read or frozen, and is passed. */
  sansCreneau: boolean;
  tousSatisfaits: boolean;
  prerequis: PrerequisValidation[];
}

/** What became of a day of a range. */
export type DayBatchIssue = 'POSEE' | 'DEJA' | 'REFUSEE' | 'PASSEE';

export interface DayResult {
  jour: string;
  issue: DayBatchIssue;
  /** The refusal's sentence, or `sans_creneau` / `choisie` for a passed day; null otherwise. */
  raison: string | null;
}

/** The outcome of a range, counted and day by day. */
export interface BatchReport {
  etat: DayState;
  posees: number;
  dejaDansCetEtat: number;
  refusees: number;
  passees: number;
  jours: DayResult[];
}

/** The state of a day: to be read, read, frozen (ADR 0121). */
export type DayState = 'A_RELIRE' | 'RELUE' | 'FIGEE';

/** How far the reading has got — « 3 journées sur 12 relues ou figées ». */
export interface ProgressionValidations {
  journees: number;
  journeesValidees: number;
  /** The days read or frozen, `AAAA-MM-JJ`, ascending. */
  joursValides: string[];
}

/* ----------------------- Changes of a day (issue #6) ----------------------- */

/** The plan a day is compared to: the last published one, or the plan before the last solve. */
export type ReferenceChangements = 'PUBLICATION' | 'RESOLUTION';

/**
 * What happened to one seat of the day. `HORAIRES`: the same person keeps the
 * stand on other hours — a créneau a consigne trimmed — one line rather than a
 * seat retired plus a seat filled.
 */
export type TypeChangementSiege = 'NOUVEAU' | 'RETIRE' | 'REMPLACE' | 'HORAIRES';

/** Somebody holding a seat — the id the screen links, the name it prints. */
export interface TitulaireSiege {
  animateurId: string;
  nomAffiche: string;
}

/** One seat of the day whose holder changed, named by stand, day and hours. */
export interface ChangementSiege {
  standId: string;
  standNom: string;
  date: string;
  /** The hours of the seat — on a `HORAIRES` line, the hours it has now. */
  heureDebut: string;
  heureFin: string;
  /** Only on a `HORAIRES` line: the hours the reference held the seat on. Null otherwise. */
  heureDebutAvant: string | null;
  heureFinAvant: string | null;
  /** Who held it in the reference; null for an empty seat or one the reference did not hold. */
  avant: TitulaireSiege | null;
  /** Who holds it now; null for an empty seat or one the plan no longer holds. */
  apres: TitulaireSiege | null;
  type: TypeChangementSiege;
}

/** One change of one person's day, worded as their mail would word it. */
export interface ChangementAnimateurLigne {
  type: 'AJOUT' | 'RETRAIT' | 'DEPLACEMENT';
  libelle: string;
}

/** One person whose day differs from the reference, and every line they would read. */
export interface ChangementAnimateur {
  animateurId: string;
  nomAffiche: string;
  changements: ChangementAnimateurLigne[];
}

/** What moved on one day of the plan since a reference. */
export interface ChangementsJournee {
  jour: string;
  reference: ReferenceChangements;
  /** False when the reference does not exist: nothing to compare, and the counts say nothing. */
  referenceDisponible: boolean;
  referenceLe: string | null;
  nouveaux: number;
  retires: number;
  remplaces: number;
  /** Seats the same person keeps on other hours. */
  horairesModifies: number;
  animateursConcernes: number;
  parVacation: ChangementSiege[];
  parAnimateur: ChangementAnimateur[];
}

/* -------------------------- Realised vs planned -------------------------- */

/** How the realised was obtained: declared in the application today, observed by a check-in later. */
export type RealisedNature = 'DECLARED' | 'OBSERVED';

/** What became of a published seat, or where an unannounced one came from. */
export type RealisedOutcome =
  'REPLACED' | 'EMPTIED' | 'REMOVED' | 'HOURS_CHANGED' | 'REFILLED' | 'ADDED';

/** The counters of a cell or of a total; minutes, never hours, on the wire. */
export interface GapCounts {
  publishedSeats: number;
  keptSeats: number;
  absences: number;
  replacements: number;
  emptySeats: number;
  removedSeats: number;
  addedSeats: number;
  publishedMinutes: number;
  realisedMinutes: number;
  lostMinutes: number;
  /** `absences / publishedSeats`, null without a published seat. */
  absenceRate: number | null;
  /** `replacements / publishedSeats`, null without a published seat. */
  replacementRate: number | null;
}

/** One elapsed day — its last timeslot over — and the publication it is measured against. */
export interface RealisedDay {
  date: string;
  /** True when a publication was in force when the day started: the only days the totals sum. */
  counted: boolean;
  referencePublishedAt: string | null;
  /**
   * Nothing had been published before the day started: the first publication after stands in,
   * and the day is drawn but never counted — that publication already holds its changes.
   */
  lateReference: boolean;
}

/** The gap of one stand on one day. */
export interface RealisedCell {
  standId: string;
  standNom: string;
  date: string;
  counts: GapCounts;
  /** The stand was closed for the rest of that day (« Fermer maintenant »). */
  closed: boolean;
  closureReason: string | null;
}

/** A total over several cells: a stand id, a date or a game category id. */
export interface GapTotal {
  key: string;
  label: string;
  counts: GapCounts;
}

/** Réalisé vs planifié: the gap between the published plan and the plan held, per stand and per elapsed day. */
export interface RealisedVsPlanned {
  /** False while nothing was ever published: no reference to measure against. */
  referenceAvailable: boolean;
  nature: RealisedNature;
  /** False when the past rule is off (`PASSE_FIGE=false`): the realised is no longer guaranteed. */
  frozenPast: boolean;
  today: string;
  days: RealisedDay[];
  cells: RealisedCell[];
  byStand: GapTotal[];
  byDay: GapTotal[];
  /** A stand offering several game categories counts under each. */
  byTypologie: GapTotal[];
  event: GapCounts;
}

/** One shift of a cell whose holder or hours moved, and what the measure made of it. */
export interface RealisedLine {
  seat: ChangementSiege;
  outcome: RealisedOutcome;
  /** Its published holder was recorded missing on it. */
  absence: boolean;
}

/** One cell opened: its counters and the shifts behind them, holders named (admin screen only). */
export interface CellDetail {
  date: string;
  standId: string;
  standNom: string;
  referenceAvailable: boolean;
  referencePublishedAt: string | null;
  lateReference: boolean;
  counts: GapCounts;
  lines: RealisedLine[];
  /** Why the stand was closed for the rest of the day (« Fermer maintenant »); `null` when it was not. */
  closureReason: string | null;
}

/** The measure the previous edition left, frozen at the end of its event. */
export interface PreviousEdition {
  available: boolean;
  editionId: string | null;
  editionNom: string | null;
  firstDay: string | null;
  lastDay: string | null;
  countedDays: number | null;
  frozenAt: string | null;
  event: GapCounts | null;
  byTypologie: GapTotal[];
}

/* --------------------------- Edition consignes (issue #4) --------------------------- */

/**
 * One stretch of a day, `[debut, fin)`, hours as `HH:mm:ss` from the server
 * (`HH:mm` is accepted when sent back). `fin` null reads « jusqu'à minuit »,
 * the convention of every dated window of this application.
 */
export interface FenetreConsigne {
  debut: string;
  fin: string | null;
}

/**
 * One stand opened on one compensation window. `effectif` null inherits the
 * highest headcount the band took from the stand, or its minimum when nothing
 * was lost.
 */
export interface OuvertureConsigne {
  standId: string;
  debut: string;
  fin: string | null;
  effectif: number | null;
}

/**
 * The meal windows a consigne runs its own date on, when the edition's do not
 * fit — the teams ate during the closed band, the evening reopened 18h–22h.
 * Each field `null` keeps the edition's value; a window needs both bounds or
 * none; `coupureMinutes` is above zero; the justification is required as soon
 * as one field is set. Holds on the consigne's date only and leaves with it:
 * the edition's legal parameters never move. Only the meal windows are
 * overridable — the meal break is the organiser's rule — never the legal caps.
 */
export interface RepasConsigne {
  midiDebut: string | null;
  midiFin: string | null;
  soirDebut: string | null;
  soirFin: string | null;
  coupureMinutes: number | null;
  justification: string;
}

/**
 * What the organiser imposes on the whole event for one date: a band every
 * stand is shut on — an arrêté préfectoral, typically — and the compensation
 * chosen for it, stand by stand. One value per date.
 */
export interface ConsigneEdition {
  date: string;
  fermetureDebut: string;
  /** `null` = until midnight. */
  fermetureFin: string | null;
  motif: string | null;
  /** Name of the preset the consigne was made from, `null` when typed freely. */
  prereglage: string | null;
  /** The day's default compensation windows, what a ticked stand receives before any adjustment. */
  fenetres: FenetreConsigne[];
  ouvertures: OuvertureConsigne[];
  /** The meal windows restated for the date, `null` when the edition's apply. */
  repas: RepasConsigne | null;
  /** Ids of the créneaux the consigne added to the grid because none covered an opening. */
  creneauxAjoutes: number[];
  creeLe: string | null;
  modifieLe: string | null;
}

/** A named preset — « Plan canicule » — the band, the motif and the default windows, kept on the edition. */
export interface PrereglageConsigne {
  id: string;
  nom: string;
  fermetureDebut: string;
  fermetureFin: string | null;
  motif: string;
  fenetres: FenetreConsigne[];
  /** The meal windows a consigne made from the preset restates, `null` for the edition's. */
  repas: RepasConsigne | null;
  creeLe: string | null;
  modifieLe: string | null;
}

/** What one modified day cost, read off the seats: kept in the statistics for good. */
export interface IndicateurConsigne {
  date: string;
  motif: string;
  siegesNominaux: number;
  siegesSousConsigne: number;
  minutesFermees: number;
  minutesRouvertes: number;
  animateursConcernes: number;
}

/** `GET /api/consignes`: everything the screen reads in one call. */
export interface EtatConsignes {
  consignes: ConsigneEdition[];
  prereglages: PrereglageConsigne[];
  /** The server's today (the simulated clock respected): only dates strictly after it can move. */
  aujourdhui: string;
  indicateurs: IndicateurConsigne[];
}

/** Body of `POST /api/consignes/preselection`: a date and a band, to read the stands against. */
export interface DemandePreselectionConsigne {
  date: string;
  fermetureDebut: string;
  fermetureFin?: string | null;
}

/**
 * One stand read against a date and a band: what it loses, what it would
 * inherit, and whether the screen proposes it ticked.
 */
export interface LigneStandConsigne {
  standId: string;
  standNom: string;
  minutesPerdues: number;
  effectifHerite: number;
  /** The stand typed dated hours on that day: set aside with a reason, but still tickable. */
  exceptionDatee: boolean;
  motif: string | null;
  preCoche: boolean;
  /** What the consigne this date already carries opens on this stand; empty otherwise. */
  ouvertures: OuvertureConsigne[];
}

export interface PreselectionConsigne {
  date: string;
  creneauxDuJour: number;
  stands: LigneStandConsigne[];
}

/**
 * Body of `POST /api/consignes` and its preview: one request covering several
 * dates, the shape an arrêté takes. Hours may be sent as `HH:mm`.
 */
export interface DemandeConsigne {
  dates: string[];
  fermetureDebut: string;
  fermetureFin?: string | null;
  motif: string;
  prereglage?: string | null;
  fenetres: FenetreConsigne[];
  ouvertures: OuvertureConsigne[];
  /** `null` when the edition's meal windows apply. */
  repas: RepasConsigne | null;
  /**
   * The `modifieLe` read on each consigne this request replaces, by date: the
   * server refuses the write (409, `MODIFICATION_CONCURRENTE`) if one was
   * written since. A date with no entry, or none at all, checks nothing.
   */
  modifieLe?: Record<string, string> | null;
}

/** A vacation of the grid named by its day and hours. */
export interface VacationRef {
  date: string;
  heureDebut: string;
  heureFin: string | null;
}

/** What one day of consigne costs, before it is written — `POST /api/consignes/apercu`. */
export interface ApercuConsigneJour {
  date: string;
  dejaSousConsigne: boolean;
  creneauxDuJour: number;
  siegesAvant: number;
  siegesApres: number;
  minutesAvant: number;
  minutesApres: number;
  creneauxAAjouter: FenetreConsigne[];
  creneauxARetirer: VacationRef[];
  vacationsSansSiege: VacationRef[];
  standsOuverts: number;
  standsEntrants: string[];
  standsSortants: string[];
  standsExceptionCoches: string[];
  mineursConcernes: number;
  majeursDisponibles: number;
  /** The day's « relu et accepté » would be withdrawn (ADR 0039). */
  validationRetiree: boolean;
  verrousTouches: number;
  contraintesTouchees: number;
  animateursDansLaBande: number;
}

/** Body of `POST /api/consignes/levee` and its preview. */
export interface LeveeConsigne {
  dates: string[];
}

/** What lifting one date would do — `POST /api/consignes/levee/apercu`. */
export interface ApercuLeveeConsigne {
  date: string;
  sousConsigne: boolean;
  creneauxARetirer: VacationRef[];
  validationRetiree: boolean;
  animateursSurLesCreneauxRetires: number;
  /** Available that day, yet their frozen days (locked or past) already fill its week: 0 when the lift is not at risk. */
  animateursSansJourLibre: number;
  /** How many of them reopening `joursADeverrouiller` frees; the others are held by the past or another lock. */
  animateursLiberes: number;
  /** The JOUR-locked days whose reopening gives them a day back. */
  joursADeverrouiller: string[];
}

/** A consigne as the espace animateur states it: the dates where this person holds a seat. */
export interface ConsigneEspaceView {
  date: string;
  fermetureDebut: string;
  fermetureFin: string | null;
  motif: string;
}

/** A stand of this person's planning closed for the rest of a day from the Aujourd'hui screen. */
export interface StandClosureEspaceView {
  date: string;
  standId: string;
  standName: string;
  since: string;
  reason: string | null;
}

/** The consigne of the day the Jour J screen looks at. */
export interface ConsigneJourJ {
  fermetureDebut: string;
  fermetureFin: string | null;
  motif: string;
}

/** A consigne as a snapshot carries it: what was in force at the capture. */
export interface ConsigneSnapshot {
  date: string;
  fermetureDebut: string;
  fermetureFin: string | null;
  motif: string;
}

/* ------------- Fiche 360° of one animateur (`/api/animateurs/{id}/fiche`) ------------- */

/** The three regimes of the Code du travail, derived from the birth date on one date. */
export type RegimeLegal = 'MOINS_DE_16' | 'MINEUR' | 'MAJEUR';

/** The legal regime on one date, derived from the birth date — never stored. */
export interface LegalRegime {
  date: string;
  /** `null` to a read-only session, which reads the bracket alone. */
  age: number | null;
  regime: RegimeLegal;
}

/** One seat of the persisted plan, as the fiche lists it. */
export interface ProfileSeat {
  posteId: string;
  standId: string | null;
  standNom: string | null;
  creneauId: number;
  date: string | null;
  heureDebut: string | null;
  heureFin: string | null;
  emplacementId: string | null;
  emplacementNom: string | null;
  /** Already started at the current horizon: listed, dimmed. */
  passe: boolean;
  /** A lock of the edition covers it. */
  verrouille: boolean;
}

/** Another animateur named by an ad hoc constraint. */
export interface ProfileColleague {
  id: string;
  nom: string;
}

/** One ad hoc constraint naming the animateur, its references spelled out. */
export interface ProfileAdjustment {
  id: string;
  type: TypeContrainteAdHoc;
  creneauId: number | null;
  date: string | null;
  heureDebut: string | null;
  heureFin: string | null;
  standId: string | null;
  standNom: string | null;
  autres: ProfileColleague[];
  raison: string | null;
}

/**
 * Everything the application knows about one animateur. The equity part is the
 * Équité report narrowed to this person's line (none without a seat), its
 * syntheses those of the whole plan; the fragility part is their line of the
 * Fragilité report — nothing is computed twice.
 */
export interface AnimateurProfile {
  animateur: Animateur;
  /** ISO dates carrying a timeslot. */
  joursEvenement: string[];
  regimeDebut: LegalRegime | null;
  regimeFin: LegalRegime | null;
  /** The persisted plan holds at least one assigned seat. */
  planCalcule: boolean;
  equite: RapportEquite;
  fragilite: AnimateurFragilite | null;
  competencesRares: CompetenceRare[];
  affectations: ProfileSeat[];
  confirmation: ConfirmationView | null;
  dernierePublicationLe: string | null;
  echangesEnCours: DemandeEchangeView[];
  ajustements: ProfileAdjustment[];
  verrous: VerrouillagePlanning[];
  declarationEnAttente: DeclarationAdminView | null;
}

/** One seat of the day an off day was written on: freed, and offered to a replacement, or kept under a lock. */
export interface DaySeat {
  posteId: string;
  standId: string | null;
  standNom: string | null;
  creneauId: number;
  date: string;
  heureDebut: string;
  heureFin: string;
}

/**
 * What one click on the fiche's availability strip did
 * (`PUT`/`DELETE /api/animateurs/{id}/jours-indisponibles/{date}`): the day's
 * state, the seats marking it freed, the ones a lock kept in place, and how
 * many already started it kept (ADR 0056).
 */
export interface DayOff {
  date: string;
  unavailable: boolean;
  freedSeats: DaySeat[];
  lockedSeatsKept: DaySeat[];
  startedSeatsKept: number;
  /** What writing the day raised on the fiche (a day the event does not cover); empty when cancelling. */
  avertissements: Avertissement[];
}

/* ----------------------------- Wall display ----------------------------- */

/** A live wall display link, as the admin lists it — never its token. */
export interface AffichageMuralLink {
  id: number;
  libelle: string;
  /** Full names on screen rather than the first name and an initial. */
  fullNames: boolean;
  /** Created for a few emplacements: the screen shows `emplacements` only, nothing once they are gone. */
  restricted: boolean;
  /** Emplacement ids a restricted link shows. */
  emplacements: string[];
  createdAt: string;
  /** Last read by a screen, to the minute; `null` while none opened it. */
  lastAccessAt: string | null;
}

export interface AffichageMuralLinkRequest {
  libelle: string;
  fullNames: boolean;
  emplacements: string[];
}

/** A link just created: the only answer that ever carries its token. */
export interface CreatedAffichageMuralLink {
  link: AffichageMuralLink;
  token: string;
}

export interface QrCodeRequest {
  link: string;
}

/** A QR code as `size` rows of `size` characters, `'1'` for a dark module. */
export interface QrCodeView {
  size: number;
  rows: string[];
}

/**
 * What the band shouts about: seats opened since the publication, a shift
 * starting within half an hour with a seat nobody holds, a break without relay
 * within the hour. The holes the published plan already had stay in the tiles.
 */
export type MuralAlertType = 'NEW_EMPTY_SEATS' | 'STARTING_SOON' | 'BREAK_WITHOUT_RELAY';

/** One shift of a stand; `end` falls on the next day for a shift crossing midnight. */
export interface MuralShift {
  start: string;
  end: string;
  /** Disambiguated among the day's holders: a second letter of the last name, then all of it. */
  noms: string[];
  emptySeats: number;
  /** Among `emptySeats`, those the published plan had somebody on: « nouveau ». */
  newEmptySeats: number;
}

export interface MuralStand {
  standId: string;
  standNom: string;
  emplacementId: string | null;
  emplacementNom: string | null;
  vacations: MuralShift[];
}

export interface MuralAlert {
  type: MuralAlertType;
  standNom: string;
  start: string;
  end: string;
  count: number;
  nom: string | null;
}

/** A stand closed from a minute to the end of the day, and why. */
export interface MuralClosure {
  standNom: string;
  since: string;
  reason: string | null;
}

export interface MuralConsigne {
  closedFrom: string;
  /** `null` for a band running until midnight. */
  closedUntil: string | null;
  motif: string | null;
}

/** The wall display of the day, read on the server's clock (`now`). */
export interface AffichageMuralView {
  edition: string;
  libelle: string | null;
  jour: string;
  now: string;
  nextDay: string | null;
  stands: MuralStand[];
  alerts: MuralAlert[];
  consigne: MuralConsigne | null;
  closures: MuralClosure[];
  /**
   * People whose schedule differs from the published plan: « peut différer de
   * celui envoyé » is said only when this is not zero, with the number.
   */
  unpublishedChanges: number;
  /** The application's version: the wall display reloads itself when it changes. */
  version: string;
}

/* ---------------------- Delta between two editions ---------------------- */

/** What became of a row from one edition to the other. */
export type DeltaChange = 'ADDED' | 'REMOVED' | 'MODIFIED';

/**
 * Which key matched two rows across editions — never the id, which two
 * editions share by coincidence (ADR 0050). `NOM` is the fallback the screen
 * flags: the rows carried no code to match on.
 */
export type DeltaMatch = 'CODE' | 'NOM' | 'EMAIL' | 'IDENTITE' | 'POSITION';

export type DeltaFamily =
  | 'TYPOLOGIE'
  | 'EMPLACEMENT'
  | 'STAND'
  | 'ANIMATEUR'
  | 'JOURNEE_TYPE'
  | 'CRENEAU'
  | 'PARAMETRE'
  | 'AJUSTEMENT';

export type DeltaValueGroup = 'LEGAL' | 'CONSTRAINT_ACTIVE' | 'CONSTRAINT_WEIGHT' | 'AJUSTEMENT';

export interface DeltaSide {
  id: string;
  nom: string;
}

export interface DeltaFamilyCount {
  family: DeltaFamily;
  added: number;
  removed: number;
  modified: number;
  /** Rows paired by their name for want of a code, changed or not. */
  matchedByName: number;
}

export interface DeltaSummary {
  families: DeltaFamilyCount[];
  /** Opening days: the dates carrying a timeslot. */
  referenceDays: number;
  targetDays: number;
  /** Target minus reference. */
  seatDifference: number;
  hoursToFillDifference: number;
}

/** One row of a referential that differs; `fields` are names, never values. */
export interface DeltaLine {
  change: DeltaChange;
  matching: DeltaMatch | null;
  referenceId: string | null;
  /** What « ouvrir dans l'édition B » opens. */
  targetId: string | null;
  code: string | null;
  /** For an animateur, the name: this admin screen only, never the CSV or MCP. */
  label: string | null;
  fields: string[];
}

/** One shift aligned on the rank of its opening day, or a whole day (`start` null). */
export interface DeltaTimeslotLine {
  change: DeltaChange;
  matching: DeltaMatch | null;
  day: number;
  start: string | null;
  referenceDate: string | null;
  targetDate: string | null;
  referenceId: string | null;
  targetId: string | null;
  fields: string[];
}

/** A setting or a count whose value differs; `label` is the constraint's, from the catalogue. */
export interface DeltaValueLine {
  group: DeltaValueGroup;
  key: string;
  label: string | null;
  /** `null` for a weight left at its default. */
  referenceValue: string | null;
  targetValue: string | null;
}

/** The Volumétrie of one edition, its fill ratio computed by the server. */
export interface DeltaVolumes {
  animateurCount: number;
  posteCount: number;
  hoursToFill: number;
  hoursAvailable: number;
  /** `null` when nobody is available. */
  fillRatio: number | null;
}

/** `GET /api/editions/{a}/delta/{b}`: differences only, the volumes side by side. */
export interface EditionDelta {
  reference: DeltaSide;
  target: DeltaSide;
  summary: DeltaSummary;
  /** The reference has animateurs and none was found in the target: a duplication without the people. */
  noAnimateurMatched: boolean;
  typologies: DeltaLine[];
  emplacements: DeltaLine[];
  stands: DeltaLine[];
  animateurs: DeltaLine[];
  journeesTypes: DeltaLine[];
  creneaux: DeltaTimeslotLine[];
  parametres: DeltaValueLine[];
  ajustements: DeltaValueLine[];
  referenceVolumes: DeltaVolumes;
  targetVolumes: DeltaVolumes;
}

/** `GET /api/rh/editions`: one edition the caller may read the compliance report of. */
export interface EditionAccessible {
  id: string;
  nom: string;
  /** The edition the screen opens on. */
  active: boolean;
}

/** The ceilings the compliance report was checked against, in hours. */
export interface PlafondsConformite {
  hebdomadaireMajeurHeures: number;
  hebdomadaireMineurHeures: number;
  vacationHeures: number;
  reposQuotidienHeures: number;
  /** What differs from the legal default, one sentence each. */
  ecartsAuxDefauts: string[];
}

export interface SyntheseConformite {
  personnes: number;
  mineurs: number;
  ecarts: number;
  semainesEnDepassement: number;
  heuresTravail: number;
  heuresDimanche: number;
  heuresFerie: number;
  heuresNuit: number;
}

/** One legal rule and how many times the published plan breaks it. */
export interface RegleConformite {
  nom: string;
  libelle: string;
  mineurs: boolean;
  ecarts: number;
}

/** One breach of a legal rule, as a sentence. */
export interface BreachConformite {
  regle: string;
  libelle: string;
  texte: string;
}

export interface PersonneConformite {
  animateurId: string;
  nom: string;
  mineur: boolean;
  heuresParSemaine: Record<string, number>;
  heuresTotal: number;
  plafondHebdomadaire: number;
  semainesEnDepassement: string[];
  heuresDimanche: number;
  heuresFerie: number;
  heuresNuit: number;
  reposQuotidienMinHeures?: number | null;
  ecartsDetail: BreachConformite[];
}

/** `GET /api/rh/editions/{id}/conformite`: the report of the published plan of one edition. */
export interface RapportConformite {
  editionId: string;
  editionNom?: string | null;
  publieLe: string;
  genereLe: string;
  plafonds: PlafondsConformite;
  synthese: SyntheseConformite;
  semaines: string[];
  regles: RegleConformite[];
  personnes: PersonneConformite[];
  /** The minors of the plan whose legal representative is not recorded. */
  mineursSansRepresentant: MinorWithoutRepresentative[];
  /** The authorisations still to obtain (L4153-3, D4153-5) for the minors under 16 on the first day of the edition. */
  autorisationsManquantes: MissingAuthorisation[];
}

/** One authorisation still to obtain: an id and a name, the state it stands at and that state's date. */
export interface MissingAuthorisation {
  animateurId: string;
  nom: string;
  type: TypeAutorisation;
  etat: EtatAutorisation;
  date: string | null;
}

/** The two authorisations an animateur under 16 on the first day of the event needs (L4153-3, D4153-5). */
export type TypeAutorisation = 'INSPECTION_TRAVAIL' | 'REPRESENTANT_LEGAL';

/** « sans objet »: not due, e.g. a volunteer — the inspectorate's authorisation is only owed for an employee. */
export type EtatAutorisation = 'A_DEMANDER' | 'DEMANDEE' | 'RECUE' | 'SANS_OBJET';

/** One authorisation: its state and the date of that state (asked or received), never the document. */
export interface Autorisation {
  type: TypeAutorisation;
  etat: EtatAutorisation;
  date: string | null;
  /** The stored stamp, `null` while at « à demander »: sent back with a write as its precondition. */
  modifieLe: string | null;
}

/** `GET /api/animateurs/{id}/autorisations`: `concerne` is false unless under 16 on the first day of the edition. */
export interface AutorisationsMineur {
  concerne: boolean;
  autorisations: Autorisation[];
}

/** The body of `PUT /api/animateurs/{id}/autorisations/{type}`. */
export interface AutorisationEnvoyee {
  etat: EtatAutorisation;
  date: string | null;
  modifieLe: string | null;
}

/** A minor of the plan with no legal representative recorded: an id and a name, nothing of a contact. */
export interface MinorWithoutRepresentative {
  animateurId: string;
  nom: string;
}

/**
 * The two people to call about an animateur: whoever to warn in an emergency and, for a
 * minor, their legal representative. A third party's data — never in an export, in the
 * scenario file, in the MCP tools or in a colleague's espace.
 */
export interface ContactsAnimateur {
  urgenceNom?: string | null;
  urgenceTelephone?: string | null;
  representantNom?: string | null;
  representantTelephone?: string | null;
  /**
   * When the stored row was last written, `null` when there is none: sent back with a write, the server refuses
   * it (409, `MODIFICATION_CONCURRENTE`) if somebody else — the animateur or the organisation — saved since.
   */
  modifieLe?: string | null;
}

/** `GET /api/rh/editions/{id}/contacts`: one animateur holding contacts, or a minor. */
export interface ContactAnimateurView {
  animateurId: string;
  nom: string;
  mineur: boolean;
  contacts: ContactsAnimateur;
}

/** The answer of a contacts write: what is stored and the warnings of the write. */
export interface ContactsEnregistres {
  contacts: ContactsAnimateur;
  avertissements: Avertissement[];
}

/** `/api/espace-animateur/{jeton}/telephone`: my own number on the fiche, and the stamp a save sends back. */
export interface TelephoneAnimateur {
  telephone: string | null;
  modifieLe: string | null;
}

/** `GET /api/espace-animateur/{jeton}/notifications-push`: whether push is offered, and this person's devices. */
export interface PushStateView {
  available: boolean;
  /** The VAPID public key a browser subscribes against; empty when push is not offered. */
  publicKey: string;
  devices: number;
  maxDevices: number;
}

/** The three fields of `PushSubscription.toJSON()`, what registering a device sends. */
export interface PushSubscriptionRequest {
  endpoint: string;
  p256dh: string;
  auth: string;
}

/** The address of a device to withdraw — in the body, never in a path. */
export interface PushDeviceRequest {
  endpoint: string;
}
