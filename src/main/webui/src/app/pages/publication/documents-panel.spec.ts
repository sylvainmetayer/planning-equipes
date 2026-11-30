// The four documents of Diffuser: each one says who it is for, and what it
// says on the way goes to the page's output panel.

import { provideZonelessChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { beforeEach, describe, expect, it } from 'vitest';
import { PlanningApi } from '../../core/api/planning-api';
import { SolverJobService } from '../../core/solver-job.service';
import { fakeOf, provideFake } from '../../core/testing/fake';
import { DocumentsPanel } from './documents-panel';

describe('DocumentsPanel', () => {
  const planningApi = fakeOf<PlanningApi>({
    exportFeuilles: () => Promise.resolve(''),
    exportBundle: () => Promise.resolve(''),
    exportGlobalPdf: () => Promise.resolve(''),
    exportPublicationDiff: () => Promise.resolve(''),
  });

  beforeEach(() => {
    Object.values(planningApi).forEach((stub) => stub.mockReset());
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideRouter([]),
        provideFake(PlanningApi, planningApi),
        { provide: SolverJobService, useValue: { editingLocked: () => false } },
      ],
    });
  });

  it('names who each document is for, and never says « Exporter »', async () => {
    const fixture = TestBed.createComponent(DocumentsPanel);
    await fixture.whenStable();
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';

    expect(text).toContain('Une feuille par personne');
    expect(text).toContain("L'archive des plannings individuels");
    expect(text).toContain("Le classeur de l'organisateur");
    expect(text).toContain('Le détail des changements');
    expect(text).not.toContain('Exporter');
  });

  it('asks the server for the archive, with nothing uploaded, and reports the outcome', async () => {
    planningApi.exportBundle.mockResolvedValue('Téléchargement démarré.');
    const fixture = TestBed.createComponent(DocumentsPanel);
    const messages: string[] = [];
    fixture.componentInstance.reported.subscribe((message) => messages.push(message));

    await fixture.componentInstance['archive']();

    expect(planningApi.exportBundle).toHaveBeenCalledExactlyOnceWith();
    expect(messages.at(-1)).toBe('Téléchargement démarré.');
  });

  it('shows the bar and the duration on the card being built, and only there', async () => {
    let finish = (): void => undefined;
    planningApi.exportBundle.mockImplementation(
      () => new Promise<string>((resolve) => (finish = () => resolve('ok'))),
    );
    const fixture = TestBed.createComponent(DocumentsPanel);
    const pending = fixture.componentInstance['archive']();
    fixture.detectChanges();
    const root = fixture.nativeElement as HTMLElement;

    expect(root.querySelectorAll('mat-progress-bar')).toHaveLength(1);
    expect(root.textContent).toContain('quelques secondes');

    finish();
    await pending;
    fixture.detectChanges();
    expect(root.querySelectorAll('mat-progress-bar')).toHaveLength(0);
  });

  it('reports a refusal rather than staying silent', async () => {
    planningApi.exportGlobalPdf.mockRejectedValue(new Error('Planning vide.'));
    const fixture = TestBed.createComponent(DocumentsPanel);
    const messages: string[] = [];
    fixture.componentInstance.reported.subscribe((message) => messages.push(message));

    await fixture.componentInstance['classeur']();

    expect(messages.at(-1)).toContain('Planning vide.');
  });
});
