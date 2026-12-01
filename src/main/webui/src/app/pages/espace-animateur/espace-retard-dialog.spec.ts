// « J'arriverai en retard »: one seat, a duration from the closed list, and a
// payload that is a report on that seat — never a free value.

import { provideZonelessChangeDetection } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { EspaceRetardDialog, RetardDialogData } from './espace-retard-dialog';

describe('EspaceRetardDialog', () => {
  let fixture: ComponentFixture<EspaceRetardDialog>;
  let close: ReturnType<typeof vi.fn>;

  const data: RetardDialogData = {
    date: '2026-07-11',
    poste: { creneauId: 7, standId: 's1', libelle: 'Cirque, 09:00–12:00' },
  };

  function root(): HTMLElement {
    return fixture.nativeElement as HTMLElement;
  }

  function button(label: string): HTMLButtonElement {
    const found = Array.from(root().querySelectorAll('button')).find((each) =>
      (each.textContent ?? '').includes(label),
    );
    if (!found) {
      throw new Error(`no button "${label}"`);
    }
    return found;
  }

  beforeEach(async () => {
    close = vi.fn();
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        { provide: MAT_DIALOG_DATA, useValue: data },
        { provide: MatDialogRef, useValue: { close } },
      ],
    });
    fixture = TestBed.createComponent(EspaceRetardDialog);
    await fixture.whenStable();
    fixture.detectChanges();
  });

  it('names the seat and offers the four durations of the closed list', () => {
    expect(root().textContent).toContain('Cirque, 09:00–12:00');
    const labels = Array.from(root().querySelectorAll('mat-radio-button')).map((each) =>
      (each.textContent ?? '').trim(),
    );
    expect(labels).toEqual(['15 minutes', '30 minutes', '1 heure', '2 heures ou plus']);
  });

  it('sends a report on that seat with the default duration', () => {
    button("Prévenir l'organisation").click();

    expect(close).toHaveBeenCalledWith({
      portee: 'POSTE',
      date: '2026-07-11',
      creneauId: 7,
      standId: 's1',
      motif: null,
      delayMinutes: 30,
    });
  });

  it('sends the duration the animateur chose', async () => {
    const radios = root().querySelectorAll<HTMLInputElement>('input[type="radio"]');
    radios[2].click();
    fixture.detectChanges();
    await fixture.whenStable();

    button("Prévenir l'organisation").click();

    expect(close).toHaveBeenCalledWith(expect.objectContaining({ delayMinutes: 60 }));
  });
});
