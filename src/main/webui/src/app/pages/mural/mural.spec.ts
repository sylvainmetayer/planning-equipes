import { describe, expect, it } from 'vitest';

import { MuralShift, MuralStand } from '../../core/models';
import {
  advance,
  decalageHoraire,
  groupByEmplacement,
  heureOf,
  minutesSince,
  momentOf,
  nextPage,
  pageLabel,
  paginate,
  shiftKey,
  standsFermes,
  tableauImpression,
  tilesPerPage,
  libresDabord,
  prochaineVague,
  synthese,
} from './mural';

function shift(start: string, end: string, noms: string[] = []): MuralShift {
  return { start, end, noms, emptySeats: 0, newEmptySeats: 0 };
}

function stand(id: string, emplacementNom: string | null, vacations: MuralShift[]): MuralStand {
  return { standId: id, standNom: id, emplacementId: null, emplacementNom, vacations };
}

const JOUR = '2026-07-08';

describe('mural — the shift under way and the next one', () => {
  const jeux = stand('jeux', 'Nord', [
    shift(`${JOUR}T14:00:00`, `${JOUR}T18:00:00`),
    shift(`${JOUR}T09:00:00`, `${JOUR}T13:00:00`),
  ]);

  it('reads both against the moment given, whatever order the shifts came in', () => {
    const moment = momentOf(jeux, `${JOUR}T10:00:00`);

    expect(moment.current.map((each) => each.start)).toEqual([`${JOUR}T09:00:00`]);
    expect(moment.next?.start).toBe(`${JOUR}T14:00:00`);
  });

  it('has no shift under way between two shifts, and names the reopening', () => {
    const moment = momentOf(jeux, `${JOUR}T13:30:00`);

    expect(moment.current).toEqual([]);
    expect(moment.next?.start).toBe(`${JOUR}T14:00:00`);
  });

  it('counts a shift as over at its end minute', () => {
    expect(momentOf(jeux, `${JOUR}T13:00:00`).current).toEqual([]);
    expect(momentOf(jeux, `${JOUR}T18:00:00`).next).toBeNull();
  });

  it('keeps a shift crossing midnight under way after 0:00', () => {
    const bar = stand('bar', null, [shift(`${JOUR}T22:00:00`, '2026-07-09T02:00:00')]);

    expect(momentOf(bar, '2026-07-09T01:00:00').current[0]?.start).toBe(`${JOUR}T22:00:00`);
    expect(momentOf(bar, '2026-07-09T02:00:00').current).toEqual([]);
  });

  it('shows every shift under way when two overlap on one stand, and the earliest next one', () => {
    const accueil = stand('accueil', null, [
      shift(`${JOUR}T16:00:00`, `${JOUR}T20:00:00`, ['Noé']),
      shift(`${JOUR}T12:00:00`, `${JOUR}T16:00:00`, ['Léo']),
      shift(`${JOUR}T10:00:00`, `${JOUR}T14:00:00`, ['Camille']),
      shift(`${JOUR}T15:00:00`, `${JOUR}T19:00:00`, ['Inès']),
    ]);

    const moment = momentOf(accueil, `${JOUR}T13:00:00`);

    expect(moment.current.flatMap((each) => each.noms)).toEqual(['Camille', 'Léo']);
    expect(moment.next?.noms).toEqual(['Inès']);
  });

  it('tells two shifts of one stand apart by their window', () => {
    expect(shiftKey(shift(`${JOUR}T10:00:00`, `${JOUR}T14:00:00`))).not.toBe(
      shiftKey(shift(`${JOUR}T10:00:00`, `${JOUR}T12:00:00`)),
    );
  });
});

describe('mural — the server clock, advanced locally', () => {
  it('adds the elapsed time to the server moment, across midnight', () => {
    expect(advance(`${JOUR}T23:59:30`, 45_000)).toBe('2026-07-09T00:00:15');
    expect(advance(`${JOUR}T10:00:00`, -5_000)).toBe(`${JOUR}T10:00:00`);
  });

  it('prints the time of day of a moment', () => {
    expect(heureOf(`${JOUR}T09:05:00`)).toBe('09:05');
  });

  it('counts the minutes and seconds since the last good read', () => {
    expect(minutesSince(0, 3 * 60_000 + 59_000)).toBe(3);
    expect(minutesSince(10_000, 0)).toBe(0);
  });
});

describe('mural — pagination', () => {
  it('cuts the tiles into pages and always keeps one', () => {
    expect(paginate([1, 2, 3, 4, 5], 2)).toEqual([[1, 2], [3, 4], [5]]);
    expect(paginate([], 4)).toEqual([[]]);
    expect(paginate([1, 2], 0)).toEqual([[1], [2]]);
  });

  it('turns the pages round and labels them only when there are several', () => {
    expect(nextPage(0, 3)).toBe(1);
    expect(nextPage(2, 3)).toBe(0);
    expect(nextPage(0, 1)).toBe(0);
    expect(pageLabel(0, 3)).toBe('1/3');
    expect(pageLabel(0, 1)).toBeNull();
  });

  it('guesses before the first measure, and fits at least one tile on any screen', () => {
    expect(tilesPerPage(null, 1920, 1080)).toBe(12);
    expect(tilesPerPage(null, 300, 200)).toBe(1);
  });

  /**
   * The acceptance criterion: 65 stands open on a 1080p television, tiles
   * measured at 190 px, in six pages or fewer — where a tile guessed at 300 px
   * turned them over ten.
   */
  it('reads the tiles as drawn: 65 open stands in six pages or fewer', () => {
    const perPage = tilesPerPage(
      // Four columns of 452 px stretched over 1 856 px, each gap counted once more.
      { largeurGrille: 1872, hauteurDisponible: 840, hauteurTuile: 206, largeurTuile: 468 },
      1920,
      1080,
    );
    expect(perPage).toBe(16);
    expect(
      paginate(
        Array.from({ length: 65 }, (_, index) => index),
        perPage,
      ).length,
    ).toBeLessThanOrEqual(6);
  });
});

describe('mural — whether every seat is held', () => {
  const at = `${JOUR}T10:00:00`;
  const plein = stand('Plein', 'Nord', [shift(`${JOUR}T09:00:00`, `${JOUR}T13:00:00`, ['A', 'B'])]);
  const troue = stand('Troué', 'Nord', [
    { ...shift(`${JOUR}T09:00:00`, `${JOUR}T13:00:00`, ['C']), emptySeats: 2, newEmptySeats: 1 },
    // Later in the day: not counted until it is under way.
    { ...shift(`${JOUR}T14:00:00`, `${JOUR}T18:00:00`), emptySeats: 3, newEmptySeats: 0 },
  ]);

  it('sums the people on post and the seats left empty, on the shifts under way only', () => {
    expect(synthese([momentOf(plein, at), momentOf(troue, at)])).toEqual({ enPoste: 3, libres: 2 });
  });

  it('puts the stands with an empty seat first, the others in their order', () => {
    const autre = stand('Autre', 'Nord', [shift(`${JOUR}T09:00:00`, `${JOUR}T13:00:00`, ['D'])]);
    expect(
      libresDabord([momentOf(plein, at), momentOf(troue, at), momentOf(autre, at)]).map(
        (moment) => moment.stand.standNom,
      ),
    ).toEqual(['Troué', 'Plein', 'Autre']);
  });
});

describe('mural — nothing under way yet', () => {
  const dix = stand('Dix', 'Nord', [
    { ...shift(`${JOUR}T10:00:00`, `${JOUR}T14:00:00`, ['A']), emptySeats: 1, newEmptySeats: 0 },
  ]);
  const midi = stand('Midi', 'Nord', [shift(`${JOUR}T12:00:00`, `${JOUR}T16:00:00`, ['B'])]);

  it('shows the team of the next shift at 8:00, its empty seats with it', () => {
    const vague = prochaineVague([
      momentOf(dix, `${JOUR}T08:00:00`),
      momentOf(midi, `${JOUR}T08:00:00`),
    ]);

    expect(vague?.heure).toBe('10:00');
    expect(vague?.moments.map((moment) => moment.stand.standNom)).toEqual(['Dix']);
    expect(vague?.moments[0].current[0].emptySeats).toBe(1);
  });

  it('has no next shift once one is under way, nor after the last', () => {
    expect(
      prochaineVague([momentOf(dix, `${JOUR}T11:00:00`), momentOf(midi, `${JOUR}T11:00:00`)]),
    ).toBeNull();
    expect(prochaineVague([momentOf(dix, `${JOUR}T20:00:00`)])).toBeNull();
  });
});

describe('mural — against a marked panel', () => {
  it('moves the screen a few pixels once an hour, round four positions', () => {
    expect(decalageHoraire(0)).toBe('0px 0px');
    expect(decalageHoraire(59 * 60_000)).toBe('0px 0px');
    expect(decalageHoraire(60 * 60_000)).toBe('6px 0px');
    expect(decalageHoraire(4 * 60 * 60_000)).toBe('0px 0px');
  });
});

describe('mural — columns on a fractional width', () => {
  /**
   * 720p: three columns of 394.67 px over 1 216 px, which `offsetWidth` reads
   * as 395 — 1 232 / 411 = 2.997, once counted as two columns of four rows.
   */
  it('counts the columns the grid draws, not the floor of a rounded width', () => {
    expect(
      tilesPerPage(
        { largeurGrille: 1232, hauteurDisponible: 470, hauteurTuile: 144, largeurTuile: 411 },
        1280,
        720,
      ),
    ).toBe(9);
  });
});

describe('mural — the stands closed at the moment', () => {
  const at = `${JOUR}T13:30:00`;

  it('keeps them out of the pages, on one line per reopening hour', () => {
    const moments = [
      stand('Stand 12', null, [shift(`${JOUR}T18:00:00`, `${JOUR}T22:00:00`)]),
      stand('Stand 14', null, [shift(`${JOUR}T18:00:00`, `${JOUR}T22:00:00`)]),
      stand('Stand 3', null, [shift(`${JOUR}T14:00:00`, `${JOUR}T16:00:00`)]),
      stand('Stand 7', null, [shift(`${JOUR}T09:00:00`, `${JOUR}T12:00:00`)]),
      stand('Ouvert', null, [shift(`${JOUR}T13:00:00`, `${JOUR}T15:00:00`)]),
    ].map((each) => momentOf(each, at));

    expect(standsFermes(moments)).toEqual([
      { reouverture: '14:00', noms: ['Stand 3'] },
      { reouverture: '18:00', noms: ['Stand 12', 'Stand 14'] },
      { reouverture: null, noms: ['Stand 7'] },
    ]);
  });
});

describe('mural — the day on paper', () => {
  it('lays the stands against the shift windows of the day, in start order', () => {
    const tableau = tableauImpression([
      stand('a', null, [shift(`${JOUR}T14:00:00`, `${JOUR}T18:00:00`, ['Léo'])]),
      stand('b', null, [
        shift(`${JOUR}T09:00:00`, `${JOUR}T13:00:00`, ['Inès']),
        shift(`${JOUR}T14:00:00`, `${JOUR}T18:00:00`),
      ]),
    ]);

    expect(tableau.colonnes.map((colonne) => colonne.libelle)).toEqual([
      '09:00–13:00',
      '14:00–18:00',
    ]);
    expect(tableau.lignes[0].cellules[0]).toBeNull();
    expect(tableau.lignes[0].cellules[1]?.noms).toEqual(['Léo']);
    expect(tableau.lignes[1].cellules[0]?.noms).toEqual(['Inès']);
  });
});

describe('mural — emplacement groups', () => {
  it('heads consecutive tiles of the same emplacement once', () => {
    const at = `${JOUR}T10:00:00`;
    const groupes = groupByEmplacement(
      [
        stand('a', 'Nord', []),
        stand('b', 'Nord', []),
        stand('c', 'Sud', []),
        stand('d', null, []),
      ].map((each) => momentOf(each, at)),
    );

    expect(groupes.map((groupe) => groupe.emplacementNom)).toEqual(['Nord', 'Sud', null]);
    expect(groupes[0].stands.map((moment) => moment.stand.standId)).toEqual(['a', 'b']);
  });
});
