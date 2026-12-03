// The authorisations of a minor under 16: shown only to a concerned animateur, a dated state asks for its
// date, and a save sends the state with the stored stamp back.

import { provideZonelessChangeDetection, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiError } from '../../core/api.service';
import { AnimateursApi } from '../../core/api/animateurs-api';
import { Autorisation, AutorisationsMineur } from '../../core/models';
import { SolverJobService } from '../../core/solver-job.service';
import { fakeOf, provideFake } from '../../core/testing/fake';
import { AnimateurAutorisations } from './animateur-autorisations';

function suivi(concerne: boolean, parType: Partial<Autorisation> = {}): AutorisationsMineur {
  return {
    concerne,
    autorisations: [
      { type: 'INSPECTION_TRAVAIL', etat: 'A_DEMANDER', date: null, modifieLe: null, ...parType },
      { type: 'REPRESENTANT_LEGAL', etat: 'A_DEMANDER', date: null, modifieLe: null },
    ],
  };
}

describe('AnimateurAutorisations', () => {
  const api = fakeOf<AnimateursApi>({
    autorisations: () => Promise.resolve(suivi(true)),
    saveAutorisation: () => Promise.resolve({} as Autorisation),
  });

  beforeEach(() => {
    api.autorisations.mockReset();
    api.saveAutorisation.mockReset();
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideFake(AnimateursApi, api),
        { provide: SolverJobService, useValue: { editingLocked: signal(false) } },
      ],
    });
  });

  async function create(lu: AutorisationsMineur): Promise<{ page: HTMLElement; fixture: any }> {
    api.autorisations.mockResolvedValue(lu);
    const fixture = TestBed.createComponent(AnimateurAutorisations);
    fixture.componentRef.setInput('animateurId', 'A1');
    fixture.detectChanges();
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(api.autorisations).toHaveBeenCalled();
    });
    await fixture.whenStable();
    fixture.detectChanges();
    return { page: fixture.nativeElement as HTMLElement, fixture };
  }

  it('shows nothing for an animateur who is not concerned', async () => {
    const { page } = await create(suivi(false));
    expect(page.querySelector('.subform')).toBeNull();
  });

  it('shows the two authorisations of a concerned animateur', async () => {
    const { page } = await create(suivi(true));
    expect(page.querySelectorAll('.competence-row')).toHaveLength(2);
    expect(page.textContent).toContain("Autorisation de l'inspection du travail");
    expect(page.textContent).toContain('Accord écrit du représentant légal');
  });

  it('sends the state with its date and the stored stamp', async () => {
    const { page, fixture } = await create(
      suivi(true, { etat: 'DEMANDEE', date: '2026-03-01', modifieLe: '2026-03-01T10:00:00Z' }),
    );
    const date = page.querySelector<HTMLInputElement>('input[type="date"]')!;
    date.value = '2026-03-05';
    date.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    page.querySelector<HTMLButtonElement>('button')!.click();

    expect(api.saveAutorisation).toHaveBeenCalledWith('A1', 'INSPECTION_TRAVAIL', {
      etat: 'DEMANDEE',
      date: '2026-03-05',
      modifieLe: '2026-03-01T10:00:00Z',
    });
  });

  it('keeps what was typed after a stale refusal and sends the fresh stamp on the next save', async () => {
    const { page, fixture } = await create(
      suivi(true, { etat: 'DEMANDEE', date: '2026-03-01', modifieLe: '2026-03-01T10:00:00Z' }),
    );
    api.saveAutorisation.mockRejectedValueOnce(
      new ApiError(409, 'conflict', 'modifiée', 'MODIFICATION_CONCURRENTE', '2026-03-02T10:00:00Z'),
    );
    const date = page.querySelector<HTMLInputElement>('input[type="date"]')!;
    date.value = '2026-03-05';
    date.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    page.querySelector<HTMLButtonElement>('button')!.click();
    await vi.waitFor(() => expect(api.saveAutorisation).toHaveBeenCalledTimes(1));
    await fixture.whenStable();
    fixture.detectChanges();

    expect(page.querySelector<HTMLInputElement>('input[type="date"]')!.value).toBe('2026-03-05');
    expect(api.autorisations).toHaveBeenCalledTimes(1);
    page.querySelector<HTMLButtonElement>('button')!.click();
    expect(api.saveAutorisation).toHaveBeenLastCalledWith('A1', 'INSPECTION_TRAVAIL', {
      etat: 'DEMANDEE',
      date: '2026-03-05',
      modifieLe: '2026-03-02T10:00:00Z',
    });
  });

  it('says so when the read fails instead of hiding the block', async () => {
    api.autorisations.mockRejectedValue(new ApiError(500, 'technical', 'panne'));
    const fixture = TestBed.createComponent(AnimateurAutorisations);
    fixture.componentRef.setInput('animateurId', 'A1');
    fixture.detectChanges();
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(fixture.nativeElement.textContent).toContain('panne');
    });
  });
});
