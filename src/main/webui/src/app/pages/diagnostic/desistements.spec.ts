import { describe, expect, it } from 'vitest';
import { PreviousEdition, WithdrawalSimulation } from '../../core/models';
import { chancesSur10, phraseBorne, phraseIncertitude, tauxPropose } from './desistements';

function simulation(partiel: Partial<WithdrawalSimulation>): WithdrawalSimulation {
  return {
    rate: 0.08,
    seed: 1,
    drawsRequested: 500,
    drawsDone: 500,
    bound: 'NONE',
    simulatedSlots: 10,
    alreadyShortSlots: 0,
    pastDaysExcluded: 0,
    exposedSlots: 0,
    probabilityAnyShort: 0,
    meanShortSlots: 0,
    margin: 0.044,
    solveRunning: false,
    mostExposed: [],
    ...partiel,
  };
}

describe('chancesSur10', () => {
  it('rounds a probability to tenths and says it in words', () => {
    expect(chancesSur10(0.31)).toBe('environ 3 chances sur 10');
    expect(chancesSur10(0.12)).toBe('environ 1 chance sur 10');
    expect(chancesSur10(0.02)).toBe("moins d'une chance sur 10");
    expect(chancesSur10(0.97)).toBe('presque 10 chances sur 10');
  });

  it('keeps « never » and « always » apart from the rounding', () => {
    expect(chancesSur10(0)).toBe('aucune chance sur 10');
    expect(chancesSur10(1)).toBe('10 chances sur 10');
  });
});

describe('phraseIncertitude', () => {
  it('says the margin in points with the number of draws', () => {
    expect(phraseIncertitude(simulation({}))).toContain('500 tirages');
    expect(phraseIncertitude(simulation({}))).toContain('4 points près');
  });
});

describe('phraseBorne', () => {
  it('says which bound cut the run, and nothing when none did', () => {
    expect(phraseBorne(simulation({}))).toBeNull();
    expect(phraseBorne(simulation({ bound: 'TIME', drawsDone: 120 }))).toContain(
      '120 tirages sur les 500',
    );
    expect(phraseBorne(simulation({ bound: 'SIZE', drawsDone: 80 }))).toContain('mémoire');
  });
});

describe('tauxPropose', () => {
  const precedente = (absenceRate: number | null): PreviousEdition => ({
    available: true,
    editionId: 'e1',
    editionNom: '2025',
    firstDay: null,
    lastDay: null,
    countedDays: null,
    frozenAt: null,
    event: { absenceRate } as PreviousEdition['event'],
    byTypologie: [],
  });

  it('proposes the measured rate in percent', () => {
    expect(tauxPropose(precedente(0.0834))).toBe(8.3);
  });

  it('invents nothing without a measured edition', () => {
    expect(tauxPropose(precedente(null))).toBeNull();
    expect(tauxPropose(null)).toBeNull();
    expect(tauxPropose({ ...precedente(0.1), available: false })).toBeNull();
  });
});
