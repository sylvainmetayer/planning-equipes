import { provideZonelessChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiError } from '../../core/api.service';
import { AnalysesApi } from '../../core/api/analyses-api';
import { RealiseApi } from '../../core/api/realise-api';
import { PreviousEdition, WithdrawalSimulation } from '../../core/models';
import { DesistementsSection } from './desistements-section';

const RESULTAT: WithdrawalSimulation = {
  rate: 0.08,
  seed: 1,
  drawsRequested: 500,
  drawsDone: 500,
  bound: 'NONE',
  simulatedSlots: 4,
  alreadyShortSlots: 0,
  pastDaysExcluded: 0,
  exposedSlots: 1,
  probabilityAnyShort: 0.3,
  meanShortSlots: 0.3,
  margin: 0.044,
  solveRunning: false,
  mostExposed: [
    {
      standId: 'S1',
      standName: 'Escape',
      creneauId: 7,
      date: '2026-07-10',
      jour: 1,
      start: '10:00',
      end: '12:00',
      seats: 1,
      probability: 0.3,
      probabilityWithReinforcement: 0.1,
    },
  ],
};

describe('DesistementsSection', () => {
  const withdrawals = vi.fn(() => Promise.resolve(RESULTAT));
  let precedente: PreviousEdition;

  beforeEach(() => {
    withdrawals.mockClear();
    precedente = {
      available: false,
      editionId: null,
      editionNom: null,
      firstDay: null,
      lastDay: null,
      countedDays: null,
      frozenAt: null,
      event: null,
      byTypologie: [],
    };
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideRouter([]),
        { provide: AnalysesApi, useValue: { withdrawals } },
        { provide: RealiseApi, useValue: { previousEdition: () => Promise.resolve(precedente) } },
      ],
    });
  });

  async function monter() {
    const fixture = TestBed.createComponent(DesistementsSection);
    await fixture.whenStable();
    return fixture;
  }

  it('invents no rate without a measured previous edition, and asks for one', async () => {
    const fixture = await monter();
    const racine = fixture.nativeElement as HTMLElement;

    expect(racine.textContent).toContain('Aucune édition précédente mesurée');
    racine.querySelector<HTMLButtonElement>('button[type="submit"]')!.click();
    await fixture.whenStable();

    expect(withdrawals).not.toHaveBeenCalled();
    expect(racine.textContent).toContain("Taux d'absence");
  });

  it('proposes the measured rate, sends it as a fraction and says the result in words', async () => {
    precedente = {
      ...precedente,
      available: true,
      editionNom: '2025',
      event: { absenceRate: 0.08 } as PreviousEdition['event'],
    };
    const fixture = await monter();
    const racine = fixture.nativeElement as HTMLElement;

    racine.querySelector<HTMLButtonElement>('button[type="submit"]')!.click();
    await fixture.whenStable();

    expect(withdrawals).toHaveBeenCalledWith(0.08, 1, 500);
    expect(racine.textContent).toContain('Réalisé de 2025');
    expect(racine.textContent).toContain('environ 3 chances sur 10');
    expect(racine.textContent).toContain('environ 1 chance sur 10');
    expect(racine.querySelector('a[href^="/journee"]')).not.toBeNull();
  });

  it('says a refusal for a simulation already running, without the error prefix', async () => {
    precedente = {
      ...precedente,
      available: true,
      editionNom: '2025',
      event: { absenceRate: 0.08 } as PreviousEdition['event'],
    };
    withdrawals.mockImplementationOnce(() =>
      Promise.reject(new ApiError(409, 'conflict', 'Une simulation est déjà en cours.')),
    );
    const fixture = await monter();
    const racine = fixture.nativeElement as HTMLElement;

    racine.querySelector<HTMLButtonElement>('button[type="submit"]')!.click();
    await fixture.whenStable();

    expect(racine.textContent).toContain(
      'Une simulation est déjà en cours, réessayez dans un instant.',
    );
    expect(racine.textContent).not.toContain('Erreur :');
  });
});
