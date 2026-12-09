// The pure side of the Planning page's « Par personne » axis (issue #713): the
// animateurs × days grid with the stand and the hours in the cells, coloured
// work / rest / unavailable as the Jours de repos grid did (`pages/repos`, whose
// builder this reads), and at the right the summary columns, joined person by
// person: the hours from the Heures report — on the plan its toggle names —
// and the counts it does not carry from the Équité report. Kept out of the
// component so a hundred and fifty lines are tested without rendering one.

import { intlLocale } from '../../core/locale';
import {
  AMPLITUDE_ELEVEE_HEURES,
  DUREE_HEBDOMADAIRE_MAX_HEURES,
  DUREE_HEBDOMADAIRE_MAX_MINEUR_HEURES,
  HeuresAnimateur,
  HeuresRapport,
  HoursSource,
  LigneEquite,
  PlanningEvenement,
  PosteAffectation,
  RapportEquite,
} from '../../core/models';
import { correspondAuFiltre } from '../../core/text-filter';
import { endMinutesOfDay, formatHeure, minutesOfDay } from '../../core/time-of-day';
import { SortState } from '../../core/view-query-params';
import {
  COLUMNS_AFTER_WEEKS,
  columnConstraint,
  formatColonne,
  isWeek,
  libelleColonne,
  libelleSolveur,
} from '../equite/equite';
import { JourEvenement } from '../journee/journee';
import {
  TRI_NOM,
  CaseGrille,
  ColonneSynthese,
  LigneGrille,
  PiedGrille,
  ValeurSynthese,
} from '../planning-grille/planning-grille';
import { buildTableauRepos, LigneRepos, StatutJour, totauxParJour } from '../repos/repos';

/** What a cell shows: the stand and the hours, or the colour alone. */
export type DensitePersonne = 'detail' | 'compact';

/**
 * Reads the `densite` param on this axis. `compact` is the colour alone;
 * anything else is the detail — `confort`, the Jours de repos grid's « with
 * the hours », included, so its bookmarks land on what they asked for.
 */
export function readDensitePersonne(value: string | null): DensitePersonne {
  return value === 'compact' ? 'compact' : 'detail';
}

/**
 * The plan the hours are read from, as the `source` param names it; anything
 * else — its absence included — leaves the choice to the server.
 */
export function readHoursSource(value: string | null): HoursSource | null {
  return value === 'publie' || value === 'persiste' ? value : null;
}

/**
 * The grid of the days; the frise, one proportional bar per person, a month
 * on one screen; the synthesis, the Équité and payroll columns in a table of
 * their own — beside the days they took a screen's width the days needed.
 */
export type PersonView = 'grille' | 'frise' | 'synthese';

export function readPersonView(value: string | null): PersonView {
  return value === 'frise' || value === 'synthese' ? value : 'grille';
}

/** The summary column of the distance to the median of the hours. */
export const MEDIAN_GAP = 'ecartMediane';
/** The two payroll counters the Heures report adds to the Équité ones. */
export const HEURES_DIMANCHE = 'heuresDimanche';
export const NUIT_PAIE = 'heuresNuit';
/** The longest opening span of a day, and how many days pass the flag threshold. */
export const AMPLITUDE_MAX = 'amplitudeMaxHeures';
export const JOURS_AMPLITUDE = 'joursAmplitudeElevee';

/**
 * The summary columns the Heures report fills rather than the Équité one: the
 * hours, their distance to the median, the weeks, the evening, the public
 * holidays and the two payroll counters. They are read on the plan the hours
 * toggle names — the publication, as soon as there is one — so the table and
 * the payroll CSV, read from that same report, say the same thing. The other
 * columns are counts the Heures report does not carry, and stay the Équité's,
 * on the persisted plan.
 */
const HOURS_REPORT_COLUMNS: ReadonlySet<string> = new Set([
  'heuresTotal',
  MEDIAN_GAP,
  'heuresSoiree',
  'heuresJourFerie',
  HEURES_DIMANCHE,
  NUIT_PAIE,
  AMPLITUDE_MAX,
  JOURS_AMPLITUDE,
]);

/** Whether a summary column is read from the Heures report: see {@link HOURS_REPORT_COLUMNS}; the weeks too. */
export function fromHoursReport(cle: string): boolean {
  return HOURS_REPORT_COLUMNS.has(cle) || isWeek(cle);
}

/**
 * The summary columns, in the order of the table: the hours, their distance,
 * the weeks — those of the Heures report, the plan the hours are read on —,
 * then the rest.
 */
export function summaryKeys(heures: HeuresRapport | null): string[] {
  const [soiree, weekEnd, ferie, ...reste] = COLUMNS_AFTER_WEEKS;
  return [
    'heuresTotal',
    MEDIAN_GAP,
    ...(heures?.semaines ?? []),
    soiree,
    weekEnd,
    ferie,
    HEURES_DIMANCHE,
    NUIT_PAIE,
    AMPLITUDE_MAX,
    JOURS_AMPLITUDE,
    ...reste,
  ];
}

/** A summary column's title, as its header shows it. */
export function libelleSynthese(cle: string): string {
  switch (cle) {
    case MEDIAN_GAP:
      return $localize`:@@planningPersonne.col.ecart:Écart méd.`;
    case HEURES_DIMANCHE:
      return $localize`:@@planningPersonne.col.dimanche:Dimanche`;
    case NUIT_PAIE:
      return $localize`:@@planningPersonne.col.nuitPaie:Nuit (paie)`;
    case AMPLITUDE_MAX:
      return $localize`:@@planningPersonne.col.amplitudeMax:Amplitude max`;
    case JOURS_AMPLITUDE:
      return $localize`:@@planningPersonne.col.joursAmplitude:Jours en amplitude élevée`;
    case 'postesPenibles':
      return $localize`:@@planningPersonne.col.exigeants:Sièges exigeants`;
    default:
      return libelleColonne(cle);
  }
}

/** What a header's title adds: the payroll bound, the evening, the rule the solver measures it with. */
function titreSynthese(
  cle: string,
  equite: RapportEquite | null,
  heures: HeuresRapport | null,
): string {
  switch (cle) {
    case MEDIAN_GAP:
      return $localize`:@@planningPersonne.col.ecart.titre:Heures de la personne moins la médiane des heures`;
    case HEURES_DIMANCHE:
      return $localize`:@@planningPersonne.col.dimanche.titre:Heures un dimanche, pour la paie`;
    case NUIT_PAIE:
      return $localize`:@@planningPersonne.col.nuitPaie.titre:Heures après 22 h, pour la paie : une borne fixe, qui n'est pas la soirée`;
    case AMPLITUDE_MAX:
      return $localize`:@@planningPersonne.col.amplitudeMax.titre:Plus longue amplitude d'une journée, du premier début à la dernière fin, pauses comprises`;
    case JOURS_AMPLITUDE: {
      const seuil = seuilAmplitudeHeures(heures);
      return heures?.regleAmplitudeActive
        ? $localize`:@@planningPersonne.col.joursAmplitudeRegle.titre:Journées dont l'amplitude dépasse ${seuil}:seuil: h, le plafond de la règle Amplitude d'une journée`
        : $localize`:@@planningPersonne.col.joursAmplitude.titre:Journées dont l'amplitude dépasse ${seuil}:seuil: h`;
    }
    case 'heuresSoiree': {
      const heure = (equite?.heureDebutSoiree ?? '').slice(0, 5);
      return $localize`:@@planningPersonne.col.soiree.titre:Heures après ${heure}:heure:, le début de soirée réglé dans Règles du planning`;
    }
    default:
      return libelleSolveur(columnConstraint(equite, cle));
  }
}

/** The value of one person in one summary column; null when the reports know nothing of them there. */
function valeur(
  cle: string,
  equite: LigneEquite | undefined,
  heures: HeuresAnimateur | undefined,
  medianeHeures: number | null,
): number | null {
  if (fromHoursReport(cle)) {
    return hoursValue(cle, heures, medianeHeures);
  }
  if (!equite) {
    return null;
  }
  const brute = equite[cle as keyof LigneEquite];
  return typeof brute === 'number' ? brute : null;
}

/** One column the Heures report fills, for one person; null when they hold no seat in the plan it read. */
function hoursValue(
  cle: string,
  heures: HeuresAnimateur | undefined,
  medianeHeures: number | null,
): number | null {
  if (!heures) {
    return null;
  }
  switch (cle) {
    case 'heuresTotal':
      return heures.total;
    case MEDIAN_GAP:
      return medianeHeures === null ? null : heures.total - medianeHeures;
    case 'heuresSoiree':
      return heures.heuresSoiree;
    case 'heuresJourFerie':
      return heures.heuresJourFerie;
    case HEURES_DIMANCHE:
      return heures.heuresDimanche;
    case NUIT_PAIE:
      return heures.heuresNuit;
    case AMPLITUDE_MAX:
      return heures.amplitudeMaxHeures;
    case JOURS_AMPLITUDE:
      return heures.joursAmplitudeElevee;
    default:
      return heures.heuresParSemaine[cle] ?? 0;
  }
}

/**
 * The people the Heures report saw holding a seat: it lists every animateur,
 * a week only for those who work in the plan it read. The others are known
 * nothing of — a dash, as the Équité says of whoever holds no seat, and out of
 * the median, which the Équité took over its seated people alone.
 */
function seatedHours(heures: HeuresRapport | null): HeuresAnimateur[] {
  return (heures?.animateurs ?? []).filter(
    (ligne) => Object.keys(ligne.heuresParSemaine).length > 0,
  );
}

/** The middle value, or the mean of the two middle ones; null for nobody — as the Équité synthesis. */
function median(valeurs: readonly number[]): number | null {
  if (valeurs.length === 0) {
    return null;
  }
  const triees = [...valeurs].sort((a, b) => a - b);
  const milieu = Math.floor(triees.length / 2);
  return triees.length % 2 === 1 ? triees[milieu] : (triees[milieu - 1] + triees[milieu]) / 2;
}

/** Hours, a count or a rate, the way the Équité screen wrote them; a signed distance for the median column. */
function formatValue(cle: string, amount: number | null): string {
  if (amount === null) {
    return '—';
  }
  const locale = intlLocale();
  if (cle === MEDIAN_GAP) {
    const signe = amount > 0.05 ? '+' : '';
    return `${signe}${amount.toLocaleString(locale, { maximumFractionDigits: 1 })}`;
  }
  const format =
    cle === HEURES_DIMANCHE || cle === NUIT_PAIE || cle === AMPLITUDE_MAX
      ? 'heures'
      : formatColonne(cle);
  switch (format) {
    case 'heures':
      return amount.toLocaleString(locale, { maximumFractionDigits: 1 });
    case 'taux':
      return amount.toLocaleString(locale, { style: 'percent', maximumFractionDigits: 0 });
    default:
      return String(amount);
  }
}

/** Below this, a distance to the median is noise, not a colour. */
const NEGLIGIBLE_GAP = 0.05;

/** Above the median in red, below in the « positive » colour: the reading of the Équité screen. */
function gapClass(amount: number | null): string {
  if (amount === null || Math.abs(amount) < NEGLIGIBLE_GAP) {
    return '';
  }
  return amount > 0 ? 'planning-personne-au-dessus' : 'planning-personne-en-dessous';
}

/** One stretch of a day on one stand: `10:00–13:00` and its stand. */
export interface SeatSpan {
  hours: string;
  stand: string;
}

/** One day of one person: the stands and the windows held, and the seat a click opens. */
interface JourneePersonne {
  stands: string[];
  fenetres: string[];
  /** The seats in the order of the day, back-to-back seats on one stand joined into one stretch. */
  seats: { stand: string; start: string; end: string }[];
  posteId: string;
  /** A window running past the start of the evening. */
  soiree: boolean;
}

export interface CasePersonne extends CaseGrille {
  statut: StatutJour;
  /** `Tir, Dixit` — the stands held that day; empty on a day without a seat. */
  stands: string;
  /** `09:00–12:00, 18:00–22:00`. */
  heures: string;
  /** One line per stretch: the hours and the stand together, which the two lists above keep apart. */
  seats: SeatSpan[];
  posteId: string | null;
}

export interface LignePersonne extends LigneGrille {
  animateurId: string;
  nom: string;
  cases: CasePersonne[];
  repos: LigneRepos;
  /** The summary values, to sort by. */
  valeurs: Readonly<Record<string, number | null>>;
}

export interface TableauPersonnes {
  lignes: LignePersonne[];
  colonnes: ColonneSynthese[];
  /** The columns no line has a value in but zero: hidden unless asked for. */
  vides: string[];
  pied: PiedGrille;
}

/** What the filters of the page keep. */
export interface FiltresPersonne {
  animateur: string;
  /** The stands the stand, location and game-category filters leave: the people holding a seat on one. */
  standsRetenus: ReadonlySet<string> | null;
  recherche: string;
  sansReposSeulement: boolean;
  /** Shows the columns every line leaves at zero. */
  toutesColonnes: boolean;
  tri: SortState;
}

function detailsByDay(
  postes: readonly PosteAffectation[],
  debutSoiree: number | null,
): Map<string, Map<number, JourneePersonne>> {
  const byPerson = new Map<string, Map<number, JourneePersonne>>();
  const tries = [...postes].sort(
    (gauche, droite) =>
      (gauche.heureDebutEffective ?? gauche.creneau?.heureDebut ?? '').localeCompare(
        droite.heureDebutEffective ?? droite.creneau?.heureDebut ?? '',
      ) || gauche.id.localeCompare(droite.id),
  );
  for (const poste of tries) {
    const animateur = poste.animateur;
    const creneau = poste.creneau;
    if (!animateur || !creneau) {
      continue;
    }
    let byDay = byPerson.get(animateur.id);
    if (!byDay) {
      byDay = new Map();
      byPerson.set(animateur.id, byDay);
    }
    const debut = poste.heureDebutEffective ?? creneau.heureDebut;
    const fin = poste.heureFinEffective ?? creneau.heureFin;
    const journee = byDay.get(creneau.jour) ?? {
      stands: [],
      fenetres: [],
      seats: [],
      posteId: poste.id,
      soiree: false,
    };
    const stand = poste.stand?.nom || poste.stand?.id || '';
    if (stand && !journee.stands.includes(stand)) {
      journee.stands.push(stand);
    }
    journee.fenetres.push(`${formatHeure(debut)}–${formatHeure(fin)}`);
    const previous = journee.seats.at(-1);
    if (previous?.stand === stand && minutesOfDay(previous.end) === minutesOfDay(debut)) {
      previous.end = fin;
    } else {
      journee.seats.push({ stand, start: debut, end: fin });
    }
    if (debutSoiree !== null && endMinutesOfDay(fin) > Math.max(debutSoiree, minutesOfDay(debut))) {
      journee.soiree = true;
    }
    byDay.set(creneau.jour, journee);
  }
  return byPerson;
}

function comparer(gauche: LignePersonne, droite: LignePersonne, tri: SortState): number {
  if (tri.active === TRI_NOM) {
    return gauche.nom.localeCompare(droite.nom);
  }
  // A person the reports know nothing of counts as the lowest value: first
  // ascending, last descending. Two of them are equal — `-∞ - -∞` is NaN, and
  // a comparator answering NaN leaves the order to the engine.
  const a = gauche.valeurs[tri.active] ?? null;
  const b = droite.valeurs[tri.active] ?? null;
  if (a === null || b === null) {
    if (a === b) {
      return 0;
    }
    return a === null ? -1 : 1;
  }
  return a - b;
}

/** Where a week's hours stand against the weekly ceilings. */
type WeekLevel = 'depassement' | 'verifier' | 'normal';

/**
 * A week past 48 h breaches the ceiling everybody is held to; past 35 h, the
 * ceiling of a minor, it is to be checked — the grid does not say who is one,
 * the reader does. A week of 52 h and one of 12 h must not look alike.
 */
function weekLevel(heures: number | null): WeekLevel {
  if (heures === null) {
    return 'normal';
  }
  if (heures > DUREE_HEBDOMADAIRE_MAX_HEURES) {
    return 'depassement';
  }
  return heures > DUREE_HEBDOMADAIRE_MAX_MINEUR_HEURES ? 'verifier' : 'normal';
}

/** A week's value, flagged when it passes a ceiling: a class, and a title saying which. */
function weekValue(cle: string, heures: number | null): ValeurSynthese {
  const text = formatValue(cle, heures);
  const adultCeiling = DUREE_HEBDOMADAIRE_MAX_HEURES;
  const minorCeiling = DUREE_HEBDOMADAIRE_MAX_MINEUR_HEURES;
  switch (weekLevel(heures)) {
    case 'depassement':
      return {
        texte: text,
        classe: 'planning-personne-depassement',
        titre: $localize`:@@planningPersonne.semaine.depassement:${text}:heures: h — au-dessus du plafond légal de ${adultCeiling}:plafond: h par semaine`,
      };
    case 'verifier':
      return {
        texte: text,
        classe: 'planning-personne-verifier',
        titre: $localize`:@@planningPersonne.semaine.verifier:${text}:heures: h — au-dessus du plafond de ${minorCeiling}:plafond: h applicable à un mineur`,
      };
    default:
      return { texte: text };
  }
}

/** A column the footer adds up: the hours, never a count per person, a rate or a distance. */
function totalled(cle: string): boolean {
  return (
    cle === HEURES_DIMANCHE ||
    cle === NUIT_PAIE ||
    (cle !== MEDIAN_GAP && formatColonne(cle) === 'heures')
  );
}

/** Animateur id → the stands they hold a seat on, for the stand filters. */
function standsHeld(postes: readonly PosteAffectation[]): Map<string, Set<string>> {
  const standsOf = new Map<string, Set<string>>();
  for (const poste of postes) {
    if (poste.animateur && poste.stand) {
      const ensemble = standsOf.get(poste.animateur.id) ?? new Set<string>();
      ensemble.add(poste.stand.id);
      standsOf.set(poste.animateur.id, ensemble);
    }
  }
  return standsOf;
}

/** Whether a person's line passes the filters: the person, their stands, the rest, the search. */
function kept(
  ligneRepos: LigneRepos,
  byDay: Map<number, JourneePersonne>,
  stands: ReadonlySet<string> | undefined,
  filtres: FiltresPersonne,
): boolean {
  const id = ligneRepos.animateurId;
  const retenus = filtres.standsRetenus;
  if (filtres.animateur && id !== filtres.animateur) {
    return false;
  }
  if (retenus && ![...(stands ?? [])].some((stand) => retenus.has(stand))) {
    return false;
  }
  if (filtres.sansReposSeulement && !ligneRepos.sansRepos) {
    return false;
  }
  const personStands = [...byDay.values()].flatMap((journee) => journee.stands);
  return correspondAuFiltre(filtres.recherche, [ligneRepos.nom, id, ...personStands]);
}

/** One day of one person: what the cell shows, its colour, and what it says when read aloud. */
function personCase(
  jour: JourEvenement,
  cellule: LigneRepos['cellules'][number] | undefined,
  journee: JourneePersonne | undefined,
): CasePersonne {
  const statut = cellule?.statut ?? 'repos';
  const classes = [`planning-personne-${statut}`];
  if (cellule?.conflit) {
    classes.push('planning-personne-conflit');
  }
  if (journee?.soiree) {
    classes.push('planning-personne-soiree');
  }
  const stands = journee?.stands.join(', ') ?? '';
  const dayHours = journee?.fenetres.join(', ') ?? '';
  return {
    statut,
    stands,
    heures: dayHours,
    seats: (journee?.seats ?? []).map((seat) => ({
      hours: `${formatHeure(seat.start)}–${formatHeure(seat.end)}`,
      stand: seat.stand,
    })),
    posteId: journee?.posteId ?? null,
    classe: classes.join(' '),
    libelle: journee
      ? `${cellule?.tooltip ?? jour.title} — ${stands} ${dayHours}`
      : (cellule?.tooltip ?? jour.title),
    active: journee !== undefined,
  };
}

/**
 * The hours of the people on screen, added up: what the roster costs, week
 * by week and overall, and what the payroll's premiums weigh.
 */
function footerTotals(
  keys: readonly string[],
  lignes: readonly LignePersonne[],
): Record<string, string> {
  const totals: Record<string, string> = {};
  for (const key of keys) {
    if (totalled(key)) {
      totals[key] = formatValue(
        key,
        lignes.reduce((somme, ligne) => somme + (ligne.valeurs[key] ?? 0), 0),
      );
    }
  }
  return totals;
}

/** The span, in hours, past which a day is flagged: 12 h, or the ceiling of the rule while it is on. */
function seuilAmplitudeHeures(heures: HeuresRapport | null): number {
  return heures ? heures.seuilAmplitudeMinutes / 60 : AMPLITUDE_ELEVEE_HEURES;
}

/** An opening span past the threshold, or a count of such days, flagged like a week to check. */
function amplitudeValue(cle: string, amount: number | null, seuil: number): ValeurSynthese {
  const text = formatValue(cle, amount);
  const flagged = cle === AMPLITUDE_MAX ? (amount ?? 0) > seuil : (amount ?? 0) > 0;
  if (!flagged) {
    return { texte: text };
  }
  return {
    texte: text,
    classe: 'planning-personne-verifier',
    titre: $localize`:@@planningPersonne.amplitude.elevee:Amplitude au-delà de ${seuil}:seuil: h sur au moins une journée`,
  };
}

/** One person's summary columns, the median gap colouring the hours. */
function syntheseOf(
  keys: readonly string[],
  valeurs: Record<string, number | null>,
  seuilAmplitude: number,
): Record<string, ValeurSynthese> {
  const gap = gapClass(valeurs[MEDIAN_GAP] ?? null);
  const synthese: Record<string, ValeurSynthese> = {};
  for (const key of keys) {
    const amount = valeurs[key] ?? null;
    if (isWeek(key)) {
      synthese[key] = weekValue(key, amount);
    } else if (key === AMPLITUDE_MAX || key === JOURS_AMPLITUDE) {
      synthese[key] = amplitudeValue(key, amount, seuilAmplitude);
    } else {
      synthese[key] = {
        texte: formatValue(key, amount),
        classe: key === MEDIAN_GAP || key === 'heuresTotal' ? gap : '',
      };
    }
  }
  return synthese;
}

/**
 * The grid: one line per animateur of the plan the filters keep, in the Jours
 * de repos order (longest run of worked days first) or in the order a column
 * asks for; one cell per day of the page; the Équité and payroll columns at
 * the right, the always-empty ones listed apart; the footer counting who rests
 * each day, over the lines on screen.
 */
export function buildTableauPersonnes(
  planning: PlanningEvenement | null,
  jours: readonly JourEvenement[],
  equite: RapportEquite | null,
  heures: HeuresRapport | null,
  filtres: FiltresPersonne,
): TableauPersonnes {
  const postes = planning?.postes ?? [];
  const repos = buildTableauRepos(postes, planning?.animateurs ?? []);
  const debutSoiree = equite?.heureDebutSoiree ? minutesOfDay(equite.heureDebutSoiree) : null;
  const details = detailsByDay(postes, debutSoiree);
  const equityById = new Map((equite?.lignes ?? []).map((ligne) => [ligne.animateurId, ligne]));
  const seated = seatedHours(heures);
  const hoursById = new Map(seated.map((ligne) => [ligne.animateurId, ligne]));
  const medianeHeures = median(seated.map((ligne) => ligne.total));
  const keys = summaryKeys(heures);
  const standsOf = filtres.standsRetenus ? standsHeld(postes) : new Map<string, Set<string>>();

  // Every person's summary, before any filter: the always-empty columns are
  // read over the whole plan.
  const valeursById = new Map<string, Record<string, number | null>>();
  for (const ligneRepos of repos.lignes) {
    const id = ligneRepos.animateurId;
    const valeurs: Record<string, number | null> = {};
    for (const key of keys) {
      valeurs[key] = valeur(key, equityById.get(id), hoursById.get(id), medianeHeures);
    }
    valeursById.set(id, valeurs);
  }

  const dayColumn = new Map(repos.jours.map((colonne, index) => [colonne.jour, index]));
  const lignes: LignePersonne[] = [];
  for (const ligneRepos of repos.lignes) {
    const id = ligneRepos.animateurId;
    const byDay = details.get(id) ?? new Map<number, JourneePersonne>();
    if (!kept(ligneRepos, byDay, standsOf.get(id), filtres)) {
      continue;
    }
    const cases = jours.map((jour) =>
      personCase(jour, ligneRepos.cellules[dayColumn.get(jour.jour) ?? -1], byDay.get(jour.jour)),
    );
    const valeurs = valeursById.get(id) ?? {};
    const synthese = syntheseOf(keys, valeurs, seuilAmplitudeHeures(heures));
    lignes.push({
      id,
      animateurId: id,
      nom: ligneRepos.nom,
      cases,
      repos: ligneRepos,
      valeurs,
      synthese,
      classe: ligneRepos.sansRepos ? 'planning-personne-sans-repos' : '',
    });
  }

  const tri = filtres.tri;
  const triees =
    tri.active && tri.direction
      ? [...lignes].sort((a, b) => (tri.direction === 'asc' ? 1 : -1) * comparer(a, b, tri))
      : lignes;

  // Empty over the whole plan, never over the lines a filter kept: the column
  // is hidden because the edition has nothing to say there, not because the
  // one person on screen happens to be at zero.
  const vides = keys.filter(
    (cle) => cle !== MEDIAN_GAP && [...valeursById.values()].every((valeurs) => !valeurs[cle]),
  );
  const cachees = filtres.toutesColonnes ? new Set<string>() : new Set(vides);
  const colonnes = keys
    .filter((cle) => !cachees.has(cle))
    .map((cle) => ({
      key: cle,
      label: libelleSynthese(cle),
      titre: titreSynthese(cle, equite, heures),
    }));

  const totaux = totauxParJour(
    repos.jours,
    triees.map((ligne) => ligne.repos),
  );
  const totals = footerTotals(keys, triees);
  return {
    lignes: triees,
    colonnes,
    vides,
    pied: {
      libelle: $localize`:@@planningPersonne.footer.label:Au repos ce jour-là`,
      cases: jours.map((jour) => String(totaux[dayColumn.get(jour.jour) ?? -1]?.repos ?? '')),
      synthese: totals,
    },
  };
}
