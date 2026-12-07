// The selection of the Consignes table: only days to come are ticked, and the
// two bulk gestures — change, lift — leave with exactly those days.

import { provideZonelessChangeDetection, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { describe, expect, it, vi } from 'vitest';
import { ConsignesApi } from '../../core/api/consignes-api';
import { ConsigneEdition, EtatConsignes } from '../../core/models';
import { NotificationService } from '../../core/notification.service';
import { ReferenceCrudService } from '../../core/reference-crud.service';
import { ReferenceDataStore } from '../../core/reference-data.store';
import { SolverJobService } from '../../core/solver-job.service';
import { noDraftStorage } from '../../core/testing/brouillon';
import { ConfirmService } from '../../shared/confirm-dialog';
import { ConsigneLeveeDialog } from './consigne-levee-dialog';
import { ConsigneLotDialog } from './consigne-lot-dialog';
import { ConsignesPage } from './consignes-page';

function consigne(date: string): ConsigneEdition {
  return {
    date,
    fermetureDebut: '12:00:00',
    fermetureFin: '16:00:00',
    motif: 'Canicule',
    prereglage: null,
    fenetres: [],
    ouvertures: [],
    repas: null,
    creneauxAjoutes: [],
    creeLe: null,
    modifieLe: 't-' + date,
  };
}

describe('ConsignesPage — the selection', () => {
  it('ticks the days to come only, and changes or lifts exactly those', async () => {
    const etat = {
      aujourdhui: '2027-02-05',
      consignes: [consigne('2027-02-04'), consigne('2027-02-06'), consigne('2027-02-07')],
      prereglages: [],
      indicateurs: [],
    } as unknown as EtatConsignes;
    const open = vi.fn(() => ({ afterClosed: () => of(true) }));
    const reload = vi.fn(async () => undefined);
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideRouter([]),
        { provide: ConsignesApi, useValue: { etat: vi.fn(async () => etat) } },
        { provide: ReferenceDataStore, useValue: { creneaux: signal([]) } },
        { provide: ReferenceCrudService, useValue: { reload, reportError: vi.fn() } },
        { provide: MatDialog, useValue: { open } },
        { provide: ConfirmService, useValue: {} },
        { provide: NotificationService, useValue: { notify: vi.fn() } },
        { provide: SolverJobService, useValue: { editingLocked: signal(false) } },
        ...noDraftStorage(),
      ],
    });
    const fixture = TestBed.createComponent(ConsignesPage);
    fixture.detectChanges();
    await fixture.whenStable();
    const page = fixture.componentInstance;

    page['selection'].toggleAll();
    fixture.detectChanges();
    expect(page['selection'].selectedIds()).toEqual(['2027-02-06', '2027-02-07']);
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Lever la sélection');

    page['lever'](null, page['selection'].selectedIds());
    expect(open).toHaveBeenLastCalledWith(
      ConsigneLeveeDialog,
      expect.objectContaining({
        data: expect.objectContaining({ datesInitiales: ['2027-02-06', '2027-02-07'] }),
      }),
    );

    page['selection'].toggle('2027-02-07');
    page['editSelection']();
    expect(open).toHaveBeenLastCalledWith(
      ConsigneLotDialog,
      expect.objectContaining({
        data: { consignes: [expect.objectContaining({ date: '2027-02-06' })], prereglages: [] },
      }),
    );
    expect(page['selection'].hasSelection()).toBe(false);
  });
});
