// The pure side of the wall display: which shift is under way and which comes
// next, how the tiles are paginated, how long the screen has been offline.
// Everything is read against the server's moment (`now`), advanced by
// the time elapsed since the read — never against the television's own clock,
// which nobody sets.

import { MuralShift, MuralStand } from '../../core/models';

/** How often the screen reads the server again. */
export const RAFRAICHISSEMENT_MS = 60_000;

/**
 * How long a read may take before it counts as failed: shorter than the
 * refresh period, so a hung connection never overlaps the next read and the
 * offline mention appears instead of a frozen « mis à jour il y a ».
 */
export const READ_TIMEOUT_MS = 20_000;

/**
 * How often the screen tries again once the server answered « unknown link »:
 * slower than the ordinary refresh, since a revoked link does not come back —
 * but a 404 can also be a restart or a proxy hiccup, so it is not the end.
 */
export const DEAD_LINK_RETRY_MS = 5 * 60_000;

/** Consecutive 404s before the screen concludes the link is unknown or revoked. */
export const DEAD_LINK_AFTER = 3;

/**
 * Past this age the data on screen is said to be stale — tiles greyed, the
 * hour of the data in a band: three missed reads, never one hiccup.
 */
export const STALE_AFTER_MS = 3 * 60_000;

/** How long a page of tiles stays on screen before the next one. */
export const ROTATION_MS = 15_000;

/**
 * A stand at the moment on screen: every shift under way — two can overlap on
 * one stand (10–14 and 12–16), and both hold people — and the next one to
 * start.
 */
export interface StandMoment {
  stand: MuralStand;
  current: MuralShift[];
  next: MuralShift | null;
}

/** A group of tiles under one emplacement heading, on one page. */
export interface GroupeEmplacement {
  emplacementNom: string | null;
  stands: StandMoment[];
}

/**
 * Minutes since the epoch of a local ISO date-time (`2026-07-08T13:30:00`),
 * read as a wall-clock value with no time zone: the server sends local times,
 * and comparing two of them must not depend on where the browser thinks it is.
 */
export function minutesOf(iso: string): number {
  const [date, time = '00:00'] = iso.split('T');
  const [y, m, d] = date.split('-').map(Number);
  const [h, mi] = time.split(':').map(Number);
  return Date.UTC(y, m - 1, d, h, mi) / 60_000;
}

/**
 * The server's moment `elapsedMs` after it was read, as a local ISO
 * date-time — so a shift ends on screen at the right minute between two reads.
 */
export function advance(now: string, elapsedMs: number): string {
  const [date, time = '00:00:00'] = now.split('T');
  const [y, m, d] = date.split('-').map(Number);
  const [h, mi, s = 0] = time.split(':').map(Number);
  const moment = new Date(Date.UTC(y, m - 1, d, h, mi, Math.floor(s)) + Math.max(0, elapsedMs));
  return moment.toISOString().slice(0, 19);
}

/**
 * The shifts under way at `now` — started, not ended; a shift crossing
 * midnight carries its end on the next day, so it stays under way after 0:00 —
 * and the earliest one starting after `now`.
 */
export function momentOf(stand: MuralStand, now: string): StandMoment {
  const at = minutesOf(now);
  const shifts = [...stand.vacations].sort(
    (a, b) => minutesOf(a.start) - minutesOf(b.start) || minutesOf(a.end) - minutesOf(b.end),
  );
  const current = shifts.filter(
    (shift) => minutesOf(shift.start) <= at && minutesOf(shift.end) > at,
  );
  const next = shifts.find((shift) => minutesOf(shift.start) > at) ?? null;
  return { stand, current, next };
}

/**
 * Nothing under way anywhere — before the opening, between two shifts —: the
 * stands of the next shift to start, as if it were under way, so the screen
 * shows who takes their post at 10:00 and the seats still empty. `null` when a
 * shift is under way or none is left today.
 */
export function prochaineVague(
  moments: readonly StandMoment[],
): { heure: string; moments: StandMoment[] } | null {
  if (moments.some((moment) => moment.current.length > 0)) {
    return null;
  }
  const debuts = moments.flatMap((moment) => (moment.next ? [moment.next.start] : []));
  if (debuts.length === 0) {
    return null;
  }
  const premier = Math.min(...debuts.map(minutesOf));
  const vague = moments.flatMap((moment) =>
    moment.next && minutesOf(moment.next.start) === premier
      ? [{ stand: moment.stand, current: [moment.next], next: null }]
      : [],
  );
  return { heure: heureOf(vague[0].current[0].start), moments: vague };
}

/** The seats nobody holds on the shifts under way of one stand. */
export function placesLibres(moment: StandMoment): number {
  return moment.current.reduce((somme, shift) => somme + shift.emptySeats, 0);
}

/**
 * The stands with an empty seat first, the others after, each in the server's
 * order: what the room has to act on is on the first page.
 */
export function libresDabord(moments: readonly StandMoment[]): StandMoment[] {
  return [...moments].sort((a, b) => Number(placesLibres(b) > 0) - Number(placesLibres(a) > 0));
}

/** The header's summary: people on the shifts under way, and the seats left empty. */
export function synthese(moments: readonly StandMoment[]): { enPoste: number; libres: number } {
  return moments.reduce(
    (total, moment) => ({
      enPoste:
        total.enPoste + moment.current.reduce((somme, shift) => somme + shift.noms.length, 0),
      libres: total.libres + placesLibres(moment),
    }),
    { enPoste: 0, libres: 0 },
  );
}

/** A key telling two shifts of one stand apart: its window. */
export function shiftKey(shift: MuralShift): string {
  return `${shift.start}/${shift.end}`;
}

/** `HH:mm` of a local ISO date-time. */
export function heureOf(iso: string): string {
  return iso.slice(11, 16);
}

/** What the screen measured of its own layout, in CSS pixels. */
export interface ScreenMeasure {
  /** Width of the tile grid. */
  largeurGrille: number;
  /** Height left for the tiles: the window, less the header and the band. */
  hauteurDisponible: number;
  /** The tallest tile rendered, its gap included. */
  hauteurTuile: number;
  /** One tile's width, its gap included. */
  largeurTuile: number;
}

/**
 * How many tiles fit, read from the tiles <b>as drawn</b>: a tile guessed at
 * 300 px that measures 190 used to turn 65 stands over ten pages where six
 * would do. Before the first measure, a conservative guess.
 */
export function tilesPerPage(
  mesure: ScreenMeasure | null,
  largeur: number,
  hauteur: number,
): number {
  if (!mesure || mesure.hauteurTuile <= 0 || mesure.largeurTuile <= 0) {
    const colonnes = Math.max(1, Math.floor(largeur / 420));
    const lignes = Math.max(1, Math.floor((hauteur * 0.7) / 220));
    return colonnes * lignes;
  }
  // Rounded, not floored: the grid stretches its columns to fill its width, so
  // the ratio is a whole number the browser's rounding of a 394.67 px tile
  // reads as 2.997 — which used to lay three columns out and count two.
  const colonnes = Math.max(1, Math.round(mesure.largeurGrille / mesure.largeurTuile));
  const lignes = Math.max(1, Math.floor(mesure.hauteurDisponible / mesure.hauteurTuile));
  return colonnes * lignes;
}

/** Stands closed at the moment, gathered by the hour they reopen — one line, out of the rotation. */
export interface StandsFermes {
  /** `HH:mm` of the reopening, `null` for « fermé pour la journée ». */
  reouverture: string | null;
  noms: string[];
}

/**
 * The stands with no shift under way, out of the pages: a page of « Fermé —
 * réouverture à 18:00 » tiles is a page nobody reads. One line per reopening
 * hour, earliest first, then the stands closed for the day.
 */
export function standsFermes(moments: readonly StandMoment[]): StandsFermes[] {
  const byTime = new Map<string | null, string[]>();
  for (const moment of moments.filter((each) => each.current.length === 0)) {
    const heure = moment.next ? heureOf(moment.next.start) : null;
    byTime.set(heure, [...(byTime.get(heure) ?? []), moment.stand.standNom]);
  }
  return [...byTime.entries()]
    .map(([reouverture, noms]) => ({ reouverture, noms }))
    .sort((a, b) => {
      if (a.reouverture === null) {
        return 1;
      }
      return b.reouverture === null ? -1 : a.reouverture.localeCompare(b.reouverture);
    });
}

/** One column of the printed table: a shift window of the day. */
export interface ColonneImpression {
  cle: string;
  libelle: string;
}

/** One row of the printed table: a stand, and its shift in each column (or none). */
export interface LigneImpression {
  stand: MuralStand;
  cellules: (MuralShift | null)[];
}

/**
 * The day on paper as a table, stands × shifts: one column per distinct shift
 * window of the day, in start order, and each stand's shift in its column —
 * where one tile per stand used to lay 20 groups over 6 000 px.
 */
export function tableauImpression(stands: readonly MuralStand[]): {
  colonnes: ColonneImpression[];
  lignes: LigneImpression[];
} {
  const fenetres = new Map<string, MuralShift>();
  for (const stand of stands) {
    for (const shift of stand.vacations) {
      fenetres.set(shiftKey(shift), shift);
    }
  }
  const colonnes = [...fenetres.values()]
    .sort((a, b) => minutesOf(a.start) - minutesOf(b.start) || minutesOf(a.end) - minutesOf(b.end))
    .map((shift) => ({
      cle: shiftKey(shift),
      libelle: `${heureOf(shift.start)}–${heureOf(shift.end)}`,
    }));
  const lignes = stands.map((stand) => {
    const byKey = new Map(stand.vacations.map((shift) => [shiftKey(shift), shift]));
    return { stand, cellules: colonnes.map((colonne) => byKey.get(colonne.cle) ?? null) };
  });
  return { colonnes, lignes };
}

/** The items cut into pages of `perPage`; always at least one page, even empty. */
export function paginate<T>(items: readonly T[], perPage: number): T[][] {
  const taille = Math.max(1, Math.floor(perPage));
  const pages: T[][] = [];
  for (let debut = 0; debut < items.length; debut += taille) {
    pages.push(items.slice(debut, debut + taille));
  }
  return pages.length > 0 ? pages : [[]];
}

/** The page after `index`, back to the first after the last. */
export function nextPage(index: number, count: number): number {
  return count <= 1 ? 0 : (index + 1) % count;
}

/** `1/3` — shown only when there is more than one page. */
export function pageLabel(index: number, count: number): string | null {
  return count > 1 ? `${index + 1}/${count}` : null;
}

/**
 * Consecutive tiles of the same emplacement under one heading. The server
 * already orders the stands by emplacement, so a page never splits a group it
 * could have kept, and a group cut by a page break is headed on both pages.
 */
export function groupByEmplacement(moments: readonly StandMoment[]): GroupeEmplacement[] {
  const groupes: GroupeEmplacement[] = [];
  for (const moment of moments) {
    const nom = moment.stand.emplacementNom;
    const dernier = groupes.at(-1);
    if (dernier?.emplacementNom === nom) {
      dernier.stands.push(moment);
    } else {
      groupes.push({ emplacementNom: nom, stands: [moment] });
    }
  }
  return groupes;
}

/**
 * The screen's offset, `x y` in pixels, for `ms` since it was opened: one of
 * four positions a few pixels apart, a new one every hour — against the
 * header and the clock marking a panel left on all week.
 */
export function decalageHoraire(ms: number): string {
  const positions = ['0px 0px', '6px 0px', '6px 6px', '0px 6px'];
  return positions[Math.floor(ms / 3_600_000) % positions.length];
}

/** Whole minutes since the last successful read, for « hors ligne depuis … ». */
export function minutesSince(sinceMs: number, nowMs: number): number {
  return Math.max(0, Math.floor((nowMs - sinceMs) / 60_000));
}
