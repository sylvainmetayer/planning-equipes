import { describe, expect, it } from 'vitest';
import { RapportOuvertures } from '../../core/models';
import { Cellules, colonnes, libelleColonne, saisie } from './grille-horaires';

/**
 * Two days: 10-12, 14-20 and a nocturne 20-00 on the first, 10-12 and 14-20
 * on the second — the nocturne is what a day copy must not invent.
 */
function rapport(): RapportOuvertures {
  const jour = (date: string, jour: number, ids: number[], nocturne: boolean) => ({
    date,
    jour,
    heureDebut: '10:00',
    heureFin: nocturne ? '00:00' : '20:00',
    minutes: nocturne ? 720 : 480,
    nombreCreneaux: ids.length,
    ferie: null,
    creneaux: ids.map((id, rang) => ({
      id,
      tranche: 0,
      heureDebut: ['10:00', '14:00', '20:00'][rang],
      heureFin: ['12:00', '20:00', '00:00'][rang],
    })),
  });
  const cellule = (creneauId: number, effectif: number | null, partiel = false) => ({
    creneauId,
    tranche: 0,
    effectif,
    partiel,
    segments: [],
  });
  const jourStand = (date: string, creneaux: ReturnType<typeof cellule>[]) => ({
    date,
    etat: 'OUVERT_TOTAL' as const,
    source: 'REGLE' as const,
    fenetres: [],
    minutesOuvertes: 0,
    minutesAmplitude: 0,
    postes: 0,
    creneaux,
  });
  return {
    jours: [jour('2026-07-08', 1, [1, 2, 3], true), jour('2026-07-09', 2, [4, 5], false)],
    stands: [
      {
        standId: 'A',
        nom: 'Stand A',
        effectifMin: 2,
        jours: [
          jourStand('2026-07-08', [cellule(1, 2), cellule(2, 4), cellule(3, 4)]),
          jourStand('2026-07-09', [cellule(4, 2), cellule(5, 4)]),
        ],
        minutesOuvertes: 0,
        postes: 0,
        modifieLe: '2026-09-06T10:00:00Z',
      },
      {
        standId: 'B',
        nom: 'Stand B',
        effectifMin: 1,
        jours: [
          jourStand('2026-07-08', [cellule(1, 1, true), cellule(2, null), cellule(3, null)]),
          jourStand('2026-07-09', [cellule(4, null), cellule(5, null)]),
        ],
        minutesOuvertes: 0,
        postes: 0,
        modifieLe: '2026-09-06T10:00:00Z',
      },
    ],
    standsJamaisOuverts: 0,
    postesTotal: 0,
    anomalies: [],
  };
}

describe('colonnes et cellules', () => {
  it('déroule une colonne par créneau, jour après jour, avec son rang dans le jour', () => {
    const cols = colonnes(rapport());
    expect(cols.map((colonne) => colonne.creneauId)).toEqual([1, 2, 3, 4, 5]);
    expect(cols.map((colonne) => colonne.colonneId)).toEqual([
      '1@10:00-12:00',
      '2@14:00-20:00',
      '3@20:00-00:00',
      '4@10:00-12:00',
      '5@14:00-20:00',
    ]);
    expect(cols.map((colonne) => colonne.rang)).toEqual([0, 1, 2, 0, 1]);
    expect(cols.map(libelleColonne)).toEqual(['10-12', '14-20', '20-00', '10-12', '14-20']);
  });

  // L'API envoie « HH:mm:ss » : tester la forme brute laissait toutes les heures
  // finir par « :00 », et 13:30-14:30 s'affichait « 13-14 ».
  it('libelle une demi-heure avec ses minutes, telle que l’API l’envoie', () => {
    expect(
      libelleColonne({
        date: '',
        creneauId: 1,
        colonneId: '1@13:30-14:30',
        heureDebut: '13:30:00',
        heureFin: '14:30:00',
        rang: 0,
      }),
    ).toBe('13:30-14:30');
    expect(
      libelleColonne({
        date: '',
        creneauId: 1,
        colonneId: '1@10:00-12:00',
        heureDebut: '10:00:00',
        heureFin: '12:00:00',
        rang: 0,
      }),
    ).toBe('10-12');
  });
});

describe('saisie', () => {
  it('sends every cell of the stands named, each with its column bounds, and the stamp read', () => {
    const cellules: Cellules = new Map([
      [
        'B',
        new Map<string, number | null>([
          ['1@10:00-12:00', 1],
          ['2@14:00-20:00', 3],
        ]),
      ],
    ]);

    expect(
      saisie(cellules, ['B'], colonnes(rapport()), {
        modifieLeParStand: new Map([['B', '2026-09-06T10:00:00Z']]),
      }),
    ).toEqual([
      {
        standId: 'B',
        modifieLe: '2026-09-06T10:00:00Z',
        cellules: [
          { creneauId: 1, heureDebut: '10:00', heureFin: '12:00', effectif: 1 },
          { creneauId: 2, heureDebut: '14:00', heureFin: '20:00', effectif: 3 },
        ],
        aplatir: false,
      },
    ]);
  });
});
