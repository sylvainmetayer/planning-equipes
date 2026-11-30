// « Et si… » on Besoin: hypotheses add up, each change asks the server again, nothing is applied from here.

import { provideZonelessChangeDetection, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { describe, expect, it, vi } from 'vitest';
import { AnalysesApi } from '../../core/api/analyses-api';
import { Hypothesis, SimulatedBounds, StaffingSimulation } from '../../core/models';
import { ReferenceDataStore } from '../../core/reference-data.store';
import { applyLink, gap, StaffingWhatIf } from './what-if';

function bornes(overrides: Partial<SimulatedBounds> = {}): SimulatedBounds {
  return {
    picSimultane: 3,
    picAvecPause: 3,
    picRepas: 0,
    chargeTotal: 1,
    rotationTotal: 1,
    enchainementTotal: 1,
    minimumTotal: 3,
    majeursMin: 3,
    effectif: 4,
    marge: 1,
    majeurs: 3,
    margeMajeurs: 0,
    ...overrides,
  };
}

async function monter() {
  const simulateStaffing = vi.fn((hypotheses: readonly Hypothesis[]): Promise<StaffingSimulation> =>
    Promise.resolve({
      avant: bornes(),
      apres: bornes({ effectif: 4 + hypotheses.length, marge: 1 + hypotheses.length }),
      ecart: bornes({ effectif: hypotheses.length, marge: hypotheses.length }),
      parHypothese: hypotheses.map((hypothese) => ({
        hypothese,
        bornes: bornes({ effectif: 5, marge: 2 }),
        ecart: bornes({ effectif: 1, marge: 1, minimumTotal: 0 }),
      })),
    }),
  );
  TestBed.configureTestingModule({
    providers: [
      provideZonelessChangeDetection(),
      provideRouter([]),
      { provide: AnalysesApi, useValue: { simulateStaffing } },
      {
        provide: ReferenceDataStore,
        useValue: {
          stands: signal([]),
          creneaux: signal([]),
          reload: vi.fn(() => Promise.resolve()),
        },
      },
    ],
  });
  const fixture = TestBed.createComponent(StaffingWhatIf);
  await fixture.whenStable();
  const racine = fixture.nativeElement as HTMLElement;
  const bouton = (texte: string) =>
    Array.from(racine.querySelectorAll('button')).find((b) => b.textContent!.includes(texte))!;
  return { fixture, racine, simulateStaffing, bouton };
}

describe('StaffingWhatIf', () => {
  it('asks nothing of the server before a hypothesis is added', async () => {
    const { racine, simulateStaffing } = await monter();

    expect(simulateStaffing).not.toHaveBeenCalled();
    expect(racine.querySelector('table')).toBeNull();
  });

  it('adds hypotheses up and sends them all at once, each with its own row', async () => {
    const { fixture, racine, simulateStaffing, bouton } = await monter();

    bouton("Ajouter l'hypothèse").click();
    await fixture.whenStable();
    bouton("Ajouter l'hypothèse").click();
    await fixture.whenStable();

    expect(simulateStaffing).toHaveBeenLastCalledWith([
      { type: 'MAJEURS', nombre: 1 },
      { type: 'MAJEURS', nombre: 1 },
    ]);
    const lignes = Array.from(racine.querySelectorAll('tbody th')).map((th) =>
      th.textContent!.trim(),
    );
    expect(lignes).toEqual([
      "L'édition telle qu'elle est",
      '+1 majeur(s)',
      '+1 majeur(s)',
      'Toutes ensemble',
    ]);
    expect(racine.textContent).toContain('(+1)');
    expect(racine.textContent).toContain("Les bornes disent l'impossible, jamais le faisable");
  });

  it('removing a hypothesis asks again without it', async () => {
    const { fixture, simulateStaffing, bouton } = await monter();
    bouton("Ajouter l'hypothèse").click();
    await fixture.whenStable();

    bouton('Retirer').click();
    await fixture.whenStable();

    expect(simulateStaffing).toHaveBeenCalledTimes(1);
    expect(fixture.nativeElement.querySelector('table')).toBeNull();
  });

  it('says what is missing instead of sending an empty hypothesis', async () => {
    const { fixture, racine, simulateStaffing, bouton } = await monter();
    const select = racine.querySelector<HTMLSelectElement>('select[name="whatIfType"]')!;
    select.value = 'STAND_FERME';
    select.dispatchEvent(new Event('change'));
    await fixture.whenStable();

    bouton("Ajouter l'hypothèse").click();
    await fixture.whenStable();

    expect(simulateStaffing).not.toHaveBeenCalled();
    expect(racine.querySelector('[role="alert"]')?.textContent).toContain('le stand');
  });
});

describe('what-if helpers', () => {
  it('prints a gap with its sign, and none as « = »', () => {
    expect(gap(2)).toBe('+2');
    expect(gap(-1)).toBe('−1');
    expect(gap(0)).toBe('=');
  });

  it('leads each hypothesis to the screen where it is made, never applying it', () => {
    expect(applyLink({ type: 'MINEURS', nombre: 1 })).toEqual(['/animateurs']);
    expect(applyLink({ type: 'STAND_FERME', standId: 'S1', date: '2026-07-10' })).toEqual([
      '/stands',
      'S1',
    ]);
    expect(applyLink({ type: 'CRENEAUX_FUSIONNES', creneauId: 1, creneauSuivantId: 2 })).toEqual([
      '/calendrier',
    ]);
  });
});
