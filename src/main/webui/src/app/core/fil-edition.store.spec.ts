import { provideZonelessChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { EditionsApi } from './api/editions-api';
import { FilEditionStore } from './fil-edition.store';
import { EtatEdition } from './models';
import { etatEdition } from './testing/etat-edition';
import { fakeOf } from './testing/fake';

describe('FilEditionStore', () => {
  const etat = vi.fn((): Promise<EtatEdition> => Promise.resolve(etatEdition()));

  beforeEach(() => {
    etat.mockReset();
    etat.mockImplementation(() => Promise.resolve(etatEdition()));
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        { provide: EditionsApi, useValue: fakeOf<EditionsApi>({ etat }) },
      ],
    });
  });

  it('knows nothing until the state is read', () => {
    const store = TestBed.inject(FilEditionStore);

    expect(store.etat()).toBeNull();
    expect(store.etapes()).toEqual([]);
    expect(store.currentStep()).toBeNull();
    expect(store.compteur()).toBe(0);
  });

  it('reads the steps, the step in progress and the count of decisions', async () => {
    const store = TestBed.inject(FilEditionStore);

    await store.reload();

    expect(store.etapes().map((etape) => etape.statut)).toEqual([
      'complete',
      'complete',
      'encours',
      'ferme',
      'ferme',
      'ferme',
    ]);
    expect(store.currentStep()).toBe('relire');
    expect(store.aTraiter().map((ligne) => ligne.id)).toEqual(['journees']);
    expect(store.compteur()).toBe(1);
  });

  it('shares a read in flight', async () => {
    const store = TestBed.inject(FilEditionStore);

    await Promise.all([store.reload(), store.reload()]);

    expect(etat).toHaveBeenCalledOnce();
  });

  it('keeps the last good reading across a failed refresh, and says it failed', async () => {
    const store = TestBed.inject(FilEditionStore);
    await store.reload();
    etat.mockRejectedValue(new Error('503'));

    await store.reload();

    expect(store.etat()).not.toBeNull();
    expect(store.erreur()).toBe(true);
    expect(store.indisponible()).toBe(false);
  });

  it('is unavailable when the first read fails', async () => {
    etat.mockRejectedValue(new Error('503'));
    const store = TestBed.inject(FilEditionStore);

    await store.ready();

    expect(store.indisponible()).toBe(true);
  });

  it('is ready at once once a state is held', async () => {
    const store = TestBed.inject(FilEditionStore);
    await store.reload();
    etat.mockClear();

    await store.ready();

    expect(etat).not.toHaveBeenCalled();
  });
});
