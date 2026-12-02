// The guided creation's two writes — the stand, then its hours — and what a
// failure between them leaves: the stand kept, a retry sending the hours
// alone, never a second stand, and closing onto the new stand's fiche — and
// its draft: an interrupted wizard comes back filled, a saved one leaves none.

import { provideZonelessChangeDetection, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatDialog, MatDialogRef } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { StandsApi } from '../../core/api/stands-api';
import { ApiService } from '../../core/api.service';
import { NotificationService } from '../../core/notification.service';
import { ReferenceCrudService } from '../../core/reference-crud.service';
import { ReferenceDataStore } from '../../core/reference-data.store';
import { SolverJobService } from '../../core/solver-job.service';
import { LOCAL_DRAFT_STORAGE, SESSION_DRAFT_STORAGE } from '../../core/brouillon-formulaire';
import { fakeDialogRef, memoryStorage } from '../../core/testing/brouillon';
import { StandCreationDialog } from './stand-creation-dialog';

/** A stand of three on every window, where the first step said one: a grid to write. */
function filled(): StandCreationDialog {
  const dialog = TestBed.createComponent(StandCreationDialog).componentInstance;
  dialog['nom'].set('Loup-Garou');
  dialog['typologies'].set(['T1']);
  dialog['windows'].set([{ key: '10:00-12:00', label: '10:00–12:00', open: true, effectif: 3 }]);
  dialog['weekdays'].set([{ day: 6, open: true }]);
  return dialog;
}

describe('StandCreationDialog', () => {
  const store = {
    typologies: signal([{ id: 'T1', label: 'Enfance' }]),
    emplacements: signal([]),
    stands: signal([]),
    save: vi.fn(() => Promise.resolve({ id: 'S9' })),
    reload: vi.fn(() => Promise.resolve(undefined)),
  };
  const standsApi = {
    openings: vi.fn(() =>
      Promise.resolve({
        jours: [],
        stands: [],
        standsJamaisOuverts: 0,
        postesTotal: 0,
        anomalies: [],
      }),
    ),
    saveOpeningsGrid: vi.fn(),
  };
  const crud = { reportError: vi.fn() };
  const dialogRef = fakeDialogRef(vi.fn());
  let storage = memoryStorage();

  beforeEach(() => {
    vi.clearAllMocks();
    storage = memoryStorage();
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideRouter([]),
        { provide: ApiService, useValue: { get: vi.fn(() => Promise.resolve([])) } },
        { provide: ReferenceDataStore, useValue: store },
        { provide: StandsApi, useValue: standsApi },
        { provide: ReferenceCrudService, useValue: crud },
        { provide: NotificationService, useValue: { notify: vi.fn() } },
        { provide: MatDialog, useValue: { open: vi.fn() } },
        { provide: MatDialogRef, useValue: dialogRef },
        { provide: SolverJobService, useValue: { editingLocked: signal(false) } },
        { provide: LOCAL_DRAFT_STORAGE, useFactory: () => storage },
        { provide: SESSION_DRAFT_STORAGE, useValue: null },
      ],
    });
  });

  it('keeps the stand when its hours fail, and a retry sends the hours alone', async () => {
    standsApi.saveOpeningsGrid.mockRejectedValueOnce(new Error('grille refusée'));
    standsApi.saveOpeningsGrid.mockResolvedValueOnce({ stands: [] });
    const dialog = filled();

    await dialog['create']();
    expect(store.save).toHaveBeenCalledOnce();
    expect(crud.reportError).toHaveBeenCalled();
    expect(dialog['createdId']()).toBe('S9');
    expect(dialog['hoursError']()).toContain("ses horaires n'ont pas été enregistrés");
    expect(dialogRef.close).not.toHaveBeenCalled();

    await dialog['create']();
    expect(store.save).toHaveBeenCalledOnce();
    expect(standsApi.saveOpeningsGrid).toHaveBeenCalledTimes(2);
    expect(dialogRef.close).toHaveBeenCalledWith('S9');
  });

  it('closes onto the new stand when cancelled after its hours failed', async () => {
    standsApi.saveOpeningsGrid.mockRejectedValueOnce(new Error('grille refusée'));
    const dialog = filled();

    await dialog['create']();
    dialog['cancel']();

    expect(dialogRef.close).toHaveBeenCalledWith('S9');
  });

  it('writes no grid when the hours were left as laid', async () => {
    const dialog = filled();
    dialog['windows'].set([{ key: '10:00-12:00', label: '10:00–12:00', open: true, effectif: 1 }]);

    await dialog['create']();

    expect(standsApi.saveOpeningsGrid).not.toHaveBeenCalled();
    expect(dialogRef.close).toHaveBeenCalledWith('S9');
  });

  it('stays open for another stand, keeping categories, location and hours', async () => {
    const dialog = filled();
    dialog['emplacementId'].set('E1');

    await dialog['create'](true);

    expect(dialogRef.close).not.toHaveBeenCalled();
    expect(dialog['nom']()).toBe('');
    expect(dialog['createdId']()).toBeNull();
    expect(dialog['typologies']()).toEqual(['T1']);
    expect(dialog['emplacementId']()).toBe('E1');
    expect(dialog['windows']()[0].effectif).toBe(3);

    dialog['nom'].set('Dixit');
    await dialog['create'](true);
    expect(store.save).toHaveBeenCalledTimes(2);
    expect(standsApi.saveOpeningsGrid).toHaveBeenCalledTimes(2);
  });

  it('offers an interrupted wizard back filled, and drops the draft once saved', async () => {
    const first = TestBed.createComponent(StandCreationDialog);
    const typed = first.componentInstance;
    typed['nom'].set('Loup-Garou');
    typed['effectifMax'].set(4);
    typed['typologies'].set(['T1']);
    typed['emplacementId'].set('E1');
    TestBed.tick();
    // The tab closes before the auto-save delay: the pending write goes out on destroy.
    first.destroy();
    expect(storage.entries.size).toBe(1);

    const reopened = TestBed.createComponent(StandCreationDialog).componentInstance;
    expect(reopened['nom']()).toBe('');
    expect(reopened['formDraft'].found()).not.toBeNull();
    reopened['formDraft'].resume();
    expect(reopened['nom']()).toBe('Loup-Garou');
    expect(reopened['effectifMax']()).toBe(4);
    expect(reopened['typologies']()).toEqual(['T1']);
    expect(reopened['emplacementId']()).toBe('E1');

    await reopened['create']();
    expect(dialogRef.close).toHaveBeenCalledWith('S9');
    expect(storage.entries.size).toBe(0);
  });

  it('drops the hours of a draft whose grid has changed since, and lays them afresh', async () => {
    const dialog = TestBed.createComponent(StandCreationDialog).componentInstance;
    dialog['applyDraft']({
      nom: 'Dixit',
      code: '',
      effectifMin: 2,
      effectifMax: 4,
      reserveMajeurs: false,
      typologies: ['T1'],
      emplacementId: null,
      windows: [{ key: '10:00-12:00', label: '10:00–12:00', open: true, effectif: 3 }],
      weekdays: [{ day: 6, open: true }],
      laidEffectif: 2,
    });
    expect(dialog['draftState']().windows).toHaveLength(1);

    await vi.waitFor(() => expect(dialog['openings'].hasValue()).toBe(true));
    dialog['onStep'](3);

    // The edition has no column any more: the draft's line has nowhere to go.
    expect(dialog['windows']()).toEqual([]);
    expect(dialog['laidEffectif']()).toBe(2);
    expect(dialog['draftState']().windows).toEqual([]);
  });

  it('closes an untouched wizard at once, before any stand is written', () => {
    const dialog = TestBed.createComponent(StandCreationDialog).componentInstance;

    dialog['cancel']();

    expect(dialogRef.close).toHaveBeenCalledWith(null);
  });
});
