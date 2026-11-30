import { provideZonelessChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ValidationsApi } from '../../core/api/validations-api';
import { BatchReport, DayPreview } from '../../core/models';
import { ValidationsStore } from '../../core/validations.store';
import { ConfirmService } from '../../shared/confirm-dialog';
import { DayStatesBatchDialog } from './day-states-batch-dialog';

const jour = (key: string, over: Partial<DayPreview> = {}): DayPreview => ({
  jour: key,
  etat: 'A_RELIRE',
  sansCreneau: false,
  tousSatisfaits: true,
  prerequis: [],
  ...over,
});

const RAPPORT: BatchReport = {
  etat: 'RELUE',
  posees: 1,
  dejaDansCetEtat: 0,
  refusees: 1,
  passees: 0,
  jours: [
    { jour: '2026-07-11', issue: 'POSEE', raison: null },
    { jour: '2026-07-13', issue: 'REFUSEE', raison: 'Aucun créneau ce jour-là' },
  ],
};

describe('DayStatesBatchDialog', () => {
  const previewRange = vi.fn();
  const setRange = vi.fn();
  const ask = vi.fn();
  const close = vi.fn();

  beforeEach(() => {
    previewRange.mockReset().mockResolvedValue([
      jour('2026-07-11'),
      jour('2026-07-12', { sansCreneau: true }),
      jour('2026-07-13', {
        tousSatisfaits: false,
        prerequis: [{ code: 'SIEGES_VIDES', connu: true, satisfait: false, nombre: 2 }],
      }),
    ]);
    setRange.mockReset().mockResolvedValue(RAPPORT);
    ask.mockReset().mockResolvedValue(true);
    close.mockReset();
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        { provide: MAT_DIALOG_DATA, useValue: { debut: '2026-07-11', fin: '2026-07-13' } },
        { provide: MatDialogRef, useValue: { close } },
        { provide: ValidationsApi, useValue: { previewRange } },
        { provide: ValidationsStore, useValue: { setRange } },
        { provide: ConfirmService, useValue: { ask } },
      ],
    });
  });

  async function monter() {
    const fixture = TestBed.createComponent(DayStatesBatchDialog);
    await fixture.whenStable();
    return { fixture, racine: fixture.nativeElement as HTMLElement };
  }

  const clickApply = (racine: HTMLElement) =>
    racine.querySelector<HTMLButtonElement>('button.write-action')!.click();

  it('lists the days, ignores one without timeslot and passes the one with a missed prerequisite', async () => {
    const { racine } = await monter();

    expect(previewRange).toHaveBeenCalledWith('2026-07-11', '2026-07-13');
    expect(racine.querySelectorAll('mat-checkbox')).toHaveLength(2);
    expect(racine.textContent).toContain('aucun créneau, ignorée');
    const coches = [...racine.querySelectorAll<HTMLInputElement>('mat-checkbox input')].map(
      (input) => input.checked,
    );
    expect(coches).toEqual([false, true]);
  });

  it('writes the range with the days to pass, then shows what became of each day', async () => {
    const { fixture, racine } = await monter();

    clickApply(racine);
    await fixture.whenStable();

    expect(ask).not.toHaveBeenCalled();
    expect(setRange).toHaveBeenCalledWith('2026-07-11', {
      etat: 'RELUE',
      jusqua: '2026-07-13',
      commentaire: null,
      passer: ['2026-07-13'],
    });
    expect(racine.querySelector('[role="status"]')?.textContent).toContain('1');
    expect(racine.textContent).toContain('Aucun créneau ce jour-là');
    // The dialog now closes with the sentence of the report.
    racine.querySelector<HTMLButtonElement>('mat-dialog-actions button')!.click();
    expect(close).toHaveBeenCalledWith(expect.stringContaining('posée(s)'));
  });

  it('asks before freezing and writes nothing when the answer is no', async () => {
    const { fixture, racine } = await monter();
    racine.querySelector<HTMLButtonElement>('mat-button-toggle[value="FIGEE"] button')!.click();
    await fixture.whenStable();
    ask.mockResolvedValueOnce(false);

    clickApply(racine);
    await fixture.whenStable();

    expect(ask).toHaveBeenCalledTimes(1);
    expect(setRange).not.toHaveBeenCalled();
  });

  it('keeps the dialog open on the refusal of the server and says it', async () => {
    setRange.mockRejectedValueOnce(new Error('Un calcul est en cours'));
    const { fixture, racine } = await monter();

    clickApply(racine);
    await fixture.whenStable();

    expect(racine.textContent).toContain('Un calcul est en cours');
    expect(close).not.toHaveBeenCalled();
  });

  it('says it when the preview cannot be read', async () => {
    previewRange.mockRejectedValueOnce(new Error('Aperçu indisponible'));
    const { racine } = await monter();

    expect(racine.textContent).toContain('Aperçu indisponible');
  });
});
