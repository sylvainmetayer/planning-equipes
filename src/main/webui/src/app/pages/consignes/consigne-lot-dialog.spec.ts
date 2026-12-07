// « Modifier la sélection »: only the fields typed leave, each date with the
// stamp read on its consigne, and nothing is saved before a preview.

import { provideZonelessChangeDetection, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { describe, expect, it, vi } from 'vitest';
import { ConsignesApi } from '../../core/api/consignes-api';
import { ApercuConsigneJour, ConsigneEdition } from '../../core/models';
import { ReferenceCrudService } from '../../core/reference-crud.service';
import { SolverJobService } from '../../core/solver-job.service';
import { fakeOf, provideFake } from '../../core/testing/fake';
import { ConsigneLotData, ConsigneLotDialog } from './consigne-lot-dialog';

function consigne(date: string, modifieLe: string): ConsigneEdition {
  return { date, fermetureDebut: '12:00', modifieLe } as ConsigneEdition;
}

describe('ConsigneLotDialog', () => {
  it('previews then saves the fields typed, one stamp per date, and closes', async () => {
    const jour = { date: '2027-02-05', siegesAvant: 4, siegesApres: 2 } as ApercuConsigneJour;
    const api = fakeOf<ConsignesApi>({
      apercuLot: vi.fn(async () => [jour]),
      modifierLot: vi.fn(async () => [jour]),
    });
    const close = vi.fn();
    const data: ConsigneLotData = {
      consignes: [consigne('2027-02-05', 't1'), consigne('2027-02-06', 't2')],
      prereglages: [],
    };
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideFake(ConsignesApi, api),
        provideFake(ReferenceCrudService, fakeOf<ReferenceCrudService>({ reportError: vi.fn() })),
        provideFake(SolverJobService, fakeOf<SolverJobService>({ editingLocked: signal(false) })),
        { provide: MatDialogRef, useValue: { close } },
        { provide: MAT_DIALOG_DATA, useValue: data },
      ],
    });
    const fixture = TestBed.createComponent(ConsigneLotDialog);
    const dialog = fixture.componentInstance;

    // Nothing typed: nothing leaves.
    await dialog['preview']();
    expect(api.apercuLot).not.toHaveBeenCalled();

    // An end alone is not a band: it stays home.
    dialog['fermetureFin'].set('16:00');
    dialog['motif'].set(' Vigilance orange ');
    await dialog['preview']();
    fixture.detectChanges();
    await fixture.whenStable();

    const lot = {
      dates: ['2027-02-05', '2027-02-06'],
      fermetureDebut: null,
      fermetureFin: null,
      motif: 'Vigilance orange',
      prereglage: null,
      modifieLe: { '2027-02-05': 't1', '2027-02-06': 't2' },
    };
    expect(api.apercuLot).toHaveBeenCalledWith(lot);
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Sièges : 4 → 2');

    await dialog['save']();
    expect(api.modifierLot).toHaveBeenCalledWith(lot);
    expect(close).toHaveBeenCalledWith(true);
  });
});
