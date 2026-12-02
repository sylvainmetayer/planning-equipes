import { describe, expect, it } from 'vitest';
import { VacationResponsable } from '../../core/models';
import {
  contactOf,
  daysOf,
  personLabel,
  personLabels,
  repereOf,
  splitDays,
  staffingLabel,
  vacancyLabel,
  windowLabel,
} from './responsable';

function vacation(debut: string, fin: string, pourvus = 1, vides = 0): VacationResponsable {
  return { debut, fin, pourvus, vides, manqueSignale: false, personnes: [] };
}

describe('responsable', () => {
  it('reads the window of a shift off its local date-times', () => {
    expect(windowLabel(vacation('2026-07-11T10:00:00', '2026-07-11T12:30:00'))).toBe(
      '10:00 – 12:30',
    );
  });

  it('says full, or how many of the seats are held and how many are left', () => {
    expect(staffingLabel(vacation('', '', 2, 0))).toBe('Complet (2/2)');
    expect(staffingLabel(vacation('', '', 1, 1))).toBe('1 sur 2 — 1 siège à pourvoir');
    expect(staffingLabel(vacation('', '', 1, 2))).toBe('1 sur 3 — 2 sièges à pourvoir');
  });

  it('counts the seats to fill today and over the whole event', () => {
    const stand = {
      vacations: [
        vacation('2026-07-11T10:00:00', '2026-07-11T12:00:00', 1, 1),
        vacation('2026-07-12T10:00:00', '2026-07-12T12:00:00', 0, 2),
      ],
    };
    expect(vacancyLabel(stand, '2026-07-11')).toBe(
      "1 siège à pourvoir aujourd'hui, 3 sur l'événement",
    );
    expect(vacancyLabel(stand, '2026-07-10')).toBe(
      "Aucun siège à pourvoir aujourd'hui, 3 sur l'événement",
    );
    expect(vacancyLabel({ vacations: [vacation('2026-07-11T10:00:00', '', 2, 0)] }, '')).toBe(
      'Tous les sièges sont pourvus',
    );
  });

  it('groups the shifts by day', () => {
    const jours = daysOf({
      vacations: [
        vacation('2026-07-11T10:00:00', '2026-07-11T12:00:00'),
        vacation('2026-07-11T14:00:00', '2026-07-11T16:00:00'),
        vacation('2026-07-12T10:00:00', '2026-07-12T12:00:00'),
      ],
    });
    expect(jours.map((j) => [j.jour, j.vacations.length])).toEqual([
      ['2026-07-11', 2],
      ['2026-07-12', 1],
    ]);
  });

  it('keeps a contact only when it names a phone or an address', () => {
    expect(contactOf(null)).toBeNull();
    expect(contactOf({ telephone: ' ', email: '' })).toBeNull();
    expect(contactOf({ telephone: ' 06 ', email: null })).toEqual({ telephone: '06', email: null });
  });

  it('writes a name as first then last', () => {
    expect(personLabel({ prenom: 'Alice', nom: 'Martin' })).toBe('Alice Martin');
    expect(
      personLabels({
        personnes: [
          { prenom: 'Alice', nom: 'Martin' },
          { prenom: 'Bruno', nom: 'Petit' },
        ],
      }),
    ).toBe('Alice Martin, Bruno Petit');
  });

  describe('around now', () => {
    const stand = {
      vacations: [
        vacation('2026-07-10T10:00:00', '2026-07-10T12:00:00'),
        vacation('2026-07-11T10:00:00', '2026-07-11T12:00:00'),
        vacation('2026-07-11T14:00:00', '2026-07-11T16:00:00'),
        vacation('2026-07-11T17:00:00', '2026-07-11T19:00:00'),
        vacation('2026-07-13T10:00:00', '2026-07-13T12:00:00'),
      ],
    };

    it('names the shift under way, the next one and the rest of the day', () => {
      const repere = repereOf(stand, new Date(2026, 6, 11, 11, 0));
      expect(repere.enCours?.debut).toBe('2026-07-11T10:00:00');
      expect(repere.suivante?.debut).toBe('2026-07-11T14:00:00');
      expect(repere.reste.map((v) => v.debut)).toEqual(['2026-07-11T17:00:00']);
      expect(repere.ferme).toBe(false);
    });

    it('says the stand is closed on a day inside the event without a shift', () => {
      const repere = repereOf(stand, new Date(2026, 6, 12, 9, 0));
      expect(repere).toMatchObject({ actif: true, ferme: true, enCours: null, suivante: null });
    });

    it('stays silent outside the days of the stand', () => {
      expect(repereOf(stand, new Date(2026, 5, 1, 9, 0)).actif).toBe(false);
      expect(repereOf(stand, new Date(2026, 8, 1, 9, 0)).actif).toBe(false);
    });

    it('still names a shift that started yesterday and runs past midnight', () => {
      const nuit = { vacations: [vacation('2026-07-11T22:00:00', '2026-07-12T02:00:00')] };
      expect(repereOf(nuit, new Date(2026, 6, 12, 1, 0)).enCours).not.toBeNull();
    });

    it('knows the event is over once the last shift has ended', () => {
      expect(repereOf(stand, new Date(2026, 6, 13, 12, 30)).termine).toBe(true);
      expect(repereOf(stand, new Date(2026, 6, 13, 11, 0)).termine).toBe(false);
    });

    it('folds the days before today and keeps the ones after', () => {
      const { passes, avenir } = splitDays(stand, '2026-07-11');
      expect(passes.map((j) => j.jour)).toEqual(['2026-07-10']);
      expect(avenir.map((j) => j.jour)).toEqual(['2026-07-13']);
    });
  });
});
