import { describe, expect, it } from 'vitest';
import { BatchReport, DayPreview } from '../../core/models';
import { daysConcerned, defaultPassed, needsConfirmation, reasonLabel } from './day-states-batch';

const jour = (key: string, over: Partial<DayPreview> = {}): DayPreview => ({
  jour: key,
  etat: 'A_RELIRE',
  sansCreneau: false,
  tousSatisfaits: true,
  prerequis: [{ code: 'SIEGES_VIDES', connu: true, satisfait: true, nombre: 0 }],
  ...over,
});

describe('a range of days moved at once', () => {
  const days: DayPreview[] = [
    jour('2026-07-11'),
    jour('2026-07-12', { sansCreneau: true, prerequis: [] }),
    jour('2026-07-13', {
      tousSatisfaits: false,
      prerequis: [{ code: 'SIEGES_VIDES', connu: true, satisfait: false, nombre: 2 }],
    }),
    jour('2026-07-14', {
      tousSatisfaits: false,
      prerequis: [{ code: 'ECARTS_DURS', connu: false, satisfait: false, nombre: 0 }],
    }),
  ];

  it('passes by default the days with a prerequisite known to be missed, never an unchecked one', () => {
    expect(defaultPassed(days)).toEqual(['2026-07-13']);
  });

  it('counts only the days it would really write', () => {
    expect(daysConcerned(days, new Set(defaultPassed(days)))).toBe(2);
    expect(daysConcerned(days, new Set())).toBe(3);
  });

  it('asks before freezing, and before nothing else', () => {
    expect(needsConfirmation('FIGEE')).toBe(true);
    expect(needsConfirmation('RELUE')).toBe(false);
    expect(needsConfirmation('A_RELIRE')).toBe(false);
  });

  it('gives the server sentence of a refusal as its reason', () => {
    const refusee: BatchReport['jours'][number] = {
      jour: '2026-07-11',
      issue: 'REFUSEE',
      raison: 'Aucun créneau ce jour-là : 2026-07-11',
    };
    expect(reasonLabel(refusee)).toBe('Aucun créneau ce jour-là : 2026-07-11');
    expect(reasonLabel({ jour: '2026-07-11', issue: 'POSEE', raison: null })).toBe('');
  });
});
