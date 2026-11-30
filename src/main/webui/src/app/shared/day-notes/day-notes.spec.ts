import { provideZonelessChangeDetection, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { NotesSiegesApi } from '../../core/api/notes-sieges-api';
import { NoteSiegeView } from '../../core/models';
import { ReferenceDataStore } from '../../core/reference-data.store';
import { DayNotes } from './day-notes';

const note = (over: Partial<NoteSiegeView> = {}): NoteSiegeView => ({
  standId: 'S1',
  jour: '2026-07-10',
  heureDebut: '10:00:00',
  heureFin: '12:00:00',
  texte: 'Apporter la rallonge',
  modifieLe: '2026-07-01T08:00:00Z',
  orpheline: false,
  ...over,
});

describe('DayNotes', () => {
  const ofDay = vi.fn();
  const remove = vi.fn();

  beforeEach(() => {
    ofDay.mockReset();
    remove.mockReset().mockResolvedValue(undefined);
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        { provide: NotesSiegesApi, useValue: { ofDay, remove } },
        {
          provide: ReferenceDataStore,
          useValue: { stands: signal([{ id: 'S1', nom: 'Escape' }]) },
        },
      ],
    });
  });

  async function monter() {
    const fixture = TestBed.createComponent(DayNotes);
    fixture.componentRef.setInput('jour', '2026-07-10');
    await fixture.whenStable();
    return { fixture, racine: fixture.nativeElement as HTMLElement };
  }

  it('renders nothing for a day without notes', async () => {
    ofDay.mockResolvedValue([]);
    const { racine } = await monter();

    expect(ofDay).toHaveBeenCalledWith('2026-07-10');
    expect(racine.querySelector('section')).toBeNull();
  });

  it('reads each note with the name of its stand, and offers no deletion for a live seat', async () => {
    ofDay.mockResolvedValue([
      note(),
      note({ standId: 'S9', heureDebut: '14:00:00', heureFin: '16:00:00' }),
    ]);
    const { racine } = await monter();

    const lignes = [...racine.querySelectorAll('li')].map((li) => li.textContent ?? '');
    expect(lignes[0]).toContain('Escape');
    expect(lignes[0]).toContain('10:00–12:00');
    expect(lignes[0]).toContain('Apporter la rallonge');
    // A stand the referential no longer knows is named by its id.
    expect(lignes[1]).toContain('S9');
    expect(racine.querySelector('button')).toBeNull();
  });

  it('deletes an orphan note and reads the day again', async () => {
    ofDay.mockResolvedValueOnce([note({ orpheline: true })]).mockResolvedValue([]);
    const { fixture, racine } = await monter();
    expect(racine.textContent).toContain('Siège disparu');

    racine.querySelector<HTMLButtonElement>('button')!.click();
    await fixture.whenStable();

    expect(remove).toHaveBeenCalledTimes(1);
    expect(ofDay).toHaveBeenCalledTimes(2);
    expect(racine.querySelector('section')).toBeNull();
  });

  it('says why an orphan could not be deleted and keeps the note', async () => {
    ofDay.mockResolvedValue([note({ orpheline: true })]);
    remove.mockRejectedValueOnce(new Error('Un calcul est en cours'));
    const { fixture, racine } = await monter();

    racine.querySelector<HTMLButtonElement>('button')!.click();
    await fixture.whenStable();

    expect(racine.textContent).toContain('Un calcul est en cours');
    expect(racine.querySelectorAll('li')).toHaveLength(1);
  });
});
