// The numbers of the people to call, on the silent and the failed lines of Diffuser.

import { provideZonelessChangeDetection, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AnimateursApi } from '../../core/api/animateurs-api';
import { PlanningApi } from '../../core/api/planning-api';
import { EditionStore } from '../../core/edition.store';
import type { LigneEnvoi } from '../../core/models';
import { SolverJobService } from '../../core/solver-job.service';
import { ConfirmService } from '../../shared/confirm-dialog';
import { EnvoisTable } from './envois-table';

function ligne(partiel: Partial<LigneEnvoi>): LigneEnvoi {
  return {
    animateurId: 'a1',
    nomAffiche: 'Alice Martin',
    email: true,
    affecte: true,
    version: null,
    envoi: null,
    rappelVeilleLe: null,
    rappelVeilleEchec: false,
    relanceLe: null,
    relanceEchec: false,
    confirmation: 'NON_VU',
    confirmeLe: null,
    aPrevenir: false,
    differe: false,
    joursAPrevenir: [],
    telephone: null,
    ...partiel,
  };
}

describe('EnvoisTable', () => {
  const planningApi = { deliveryState: vi.fn(), plannedPublication: vi.fn() };
  let fixture: ComponentFixture<EnvoisTable>;

  beforeEach(() => {
    planningApi.plannedPublication.mockResolvedValue({ planifiee: null, fuseau: 'Europe/Paris' });
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideRouter([]),
        { provide: PlanningApi, useValue: planningApi },
        { provide: AnimateursApi, useValue: {} },
        { provide: ConfirmService, useValue: { ask: vi.fn() } },
        { provide: EditionStore, useValue: { inactive: signal(false) } },
        { provide: SolverJobService, useValue: { editingLocked: () => false } },
      ],
    });
  });

  async function render(personnes: LigneEnvoi[]): Promise<HTMLElement> {
    planningApi.deliveryState.mockResolvedValue({
      derniereVersion: null,
      relancesAutomatiques: true,
      nombreConcernes: 0,
      personnes,
    });
    fixture = TestBed.createComponent(EnvoisTable);
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(fixture.nativeElement.querySelectorAll('tbody tr').length).toBe(personnes.length);
    });
    return fixture.nativeElement as HTMLElement;
  }

  it('offers the call on a line that has a number, and nothing broken on one that has none', async () => {
    const racine = await render([
      ligne({ telephone: '06 12 34 56 78' }),
      ligne({ animateurId: 'a2', nomAffiche: 'Bruno Durand', telephone: null }),
    ]);
    const liens = [...racine.querySelectorAll<HTMLAnchorElement>('a.diffuser-appel')];
    expect(liens.map((lien) => lien.getAttribute('href'))).toEqual(['tel:0612345678']);
    expect(liens[0].getAttribute('aria-label')).toBe('Appeler Alice Martin');
    expect(racine.querySelectorAll('tbody tr')[1].querySelector('.diffuser-appel')).toBeNull();
  });

  it('shows a number without a digit as text, never as a dead link', async () => {
    const racine = await render([ligne({ telephone: 'inconnu' })]);
    expect(racine.querySelector('a.diffuser-appel')).toBeNull();
    expect(racine.querySelector('span.diffuser-appel')!.textContent).toContain('inconnu');
  });
});
