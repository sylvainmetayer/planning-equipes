import { provideZonelessChangeDetection } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiError } from '../../core/api.service';
import { AnalysesApi } from '../../core/api/analyses-api';
import { WithdrawalSimulation } from '../../core/models';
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

  beforeEach(() => {
    withdrawals.mockClear();
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideRouter([]),
        { provide: AnalysesApi, useValue: { withdrawals } },
      ],
    });
  });

  async function monter() {
    const fixture = TestBed.createComponent(DesistementsSection);
    await fixture.whenStable();
    return fixture;
  }

  /** Types the absence rate the way a reader does: the field starts empty, nothing is invented. */
  async function saisir(fixture: ComponentFixture<DesistementsSection>, taux: string) {
    const champ = (fixture.nativeElement as HTMLElement).querySelector<HTMLInputElement>(
      'input[name="taux"]',
    )!;
    champ.value = taux;
    champ.dispatchEvent(new Event('input'));
    await fixture.whenStable();
  }

  it('invents no rate and asks for one', async () => {
    const fixture = await monter();
    const racine = fixture.nativeElement as HTMLElement;

    racine.querySelector<HTMLButtonElement>('button[type="submit"]')!.click();
    await fixture.whenStable();

    expect(withdrawals).not.toHaveBeenCalled();
    expect(racine.textContent).toContain("Taux d'absence");
  });

  it('sends the typed rate as a fraction and says the result in words', async () => {
    const fixture = await monter();
    const racine = fixture.nativeElement as HTMLElement;
    await saisir(fixture, '8');

    racine.querySelector<HTMLButtonElement>('button[type="submit"]')!.click();
    await fixture.whenStable();

    expect(withdrawals).toHaveBeenCalledWith(0.08, 1, 500);
    expect(racine.textContent).toContain('environ 3 chances sur 10');
    expect(racine.textContent).toContain('environ 1 chance sur 10');
    expect(racine.querySelector('a[href^="/journee"]')).not.toBeNull();
  });

  it('says a refusal for a simulation already running, without the error prefix', async () => {
    withdrawals.mockImplementationOnce(() =>
      Promise.reject(new ApiError(409, 'conflict', 'Une simulation est déjà en cours.')),
    );
    const fixture = await monter();
    const racine = fixture.nativeElement as HTMLElement;
    await saisir(fixture, '8');

    racine.querySelector<HTMLButtonElement>('button[type="submit"]')!.click();
    await fixture.whenStable();

    expect(racine.textContent).toContain(
      'Une simulation est déjà en cours, réessayez dans un instant.',
    );
    expect(racine.textContent).not.toContain('Erreur :');
  });

  it('agrees the excluded days and short timeslots with their count', async () => {
    withdrawals.mockImplementationOnce(() =>
      Promise.resolve({ ...RESULTAT, pastDaysExcluded: 1, alreadyShortSlots: 2 }),
    );
    const fixture = await monter();
    const racine = fixture.nativeElement as HTMLElement;
    await saisir(fixture, '8');

    racine.querySelector<HTMLButtonElement>('button[type="submit"]')!.click();
    await fixture.whenStable();

    expect(racine.textContent).toContain('1 journée déjà passée est hors du calcul.');
    expect(racine.textContent).toContain(
      "2 créneaux déjà sous l'effectif minimum ne sont pas comptés.",
    );
  });
});
