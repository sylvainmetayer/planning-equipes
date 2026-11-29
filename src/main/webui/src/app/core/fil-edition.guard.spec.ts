import { provideZonelessChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import {
  ActivatedRouteSnapshot,
  Router,
  RouterStateSnapshot,
  UrlTree,
  provideRouter,
} from '@angular/router';
import { beforeEach, describe, expect, it } from 'vitest';
import { EditionsApi } from './api/editions-api';
import { currentStepGuard } from './fil-edition.guard';
import { EtatEdition } from './models';
import { etatEdition } from './testing/etat-edition';

const etat = etatEdition;

describe('currentStepGuard', () => {
  let reponse: () => Promise<EtatEdition>;

  beforeEach(() => {
    reponse = () => Promise.resolve(etat());
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideRouter([]),
        { provide: EditionsApi, useValue: { etat: () => reponse() } },
      ],
    });
  });

  const run = (): Promise<boolean | UrlTree> =>
    TestBed.runInInjectionContext(() =>
      currentStepGuard({} as ActivatedRouteSnapshot, {} as RouterStateSnapshot),
    ) as Promise<boolean | UrlTree>;

  it('leads to the landing of the step in progress', async () => {
    const target = await run();

    expect(TestBed.inject(Router).serializeUrl(target as UrlTree)).toBe('/relire');
  });

  it('leads to Calculer on its tab when no plan is computed', async () => {
    reponse = () =>
      Promise.resolve(
        etat({
          resolution: { resolue: false, faisable: null, dataStale: false, solveEnCours: false },
        }),
      );

    const target = await run();

    expect(TestBed.inject(Router).serializeUrl(target as UrlTree)).toBe('/journee?onglet=calculer');
  });

  it('keeps the former home for an edition with nothing entered', async () => {
    reponse = () =>
      Promise.resolve(
        etat({
          referentiels: { stands: 0, animateurs: 0, creneaux: 0, typologiesOrphelines: 0 },
          resolution: { resolue: false, faisable: null, dataStale: false, solveEnCours: false },
          coherence: { bloquants: 0, aVerifier: 0, informations: 0 },
        }),
      );

    expect(await run()).toBe(true);
  });

  it('keeps the former home when the state cannot be read', async () => {
    reponse = () => Promise.reject(new Error('503'));

    expect(await run()).toBe(true);
  });
});
