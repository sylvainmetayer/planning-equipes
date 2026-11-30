import { provideZonelessChangeDetection, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { NotesSiegesApi } from '../../core/api/notes-sieges-api';
import { ApiError, CODE_MODIFICATION_CONCURRENTE } from '../../core/api.service';
import { NoteSiegeView } from '../../core/models';
import { NotificationService } from '../../core/notification.service';
import { SessionStore } from '../../core/session.store';
import { ConfirmService } from '../confirm-dialog';
import { NoteSiege } from './note-siege';

const KEY = { standId: 'S1', jour: '2026-07-10', heureDebut: '10:00', heureFin: '12:00' };

const NOTE: NoteSiegeView = {
  standId: 'S1',
  jour: '2026-07-10',
  heureDebut: '10:00:00',
  heureFin: '12:00:00',
  texte: 'Apporter la rallonge',
  modifieLe: '2026-07-01T08:00:00Z',
  orpheline: false,
};

describe('NoteSiege', () => {
  const ofDay = vi.fn();
  const save = vi.fn();
  const remove = vi.fn();
  const askThreeWay = vi.fn();
  const notify = vi.fn();
  const lectureSeule = signal(false);

  beforeEach(() => {
    ofDay.mockReset().mockResolvedValue([NOTE]);
    save.mockReset().mockResolvedValue(NOTE);
    remove.mockReset().mockResolvedValue(undefined);
    askThreeWay.mockReset();
    notify.mockReset();
    lectureSeule.set(false);
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        { provide: NotesSiegesApi, useValue: { ofDay, save, remove } },
        { provide: ConfirmService, useValue: { askThreeWay } },
        { provide: NotificationService, useValue: { notify } },
        { provide: SessionStore, useValue: { lectureSeule } },
      ],
    });
  });

  async function monter() {
    const fixture = TestBed.createComponent(NoteSiege);
    fixture.componentRef.setInput('key', KEY);
    await fixture.whenStable();
    const racine = fixture.nativeElement as HTMLElement;
    const textarea = racine.querySelector<HTMLTextAreaElement>('textarea')!;
    const boutons = () => [...racine.querySelectorAll<HTMLButtonElement>('button')];
    return { fixture, racine, textarea, boutons };
  }

  it('shows the stored note of its seat group, whatever the seconds of the hours', async () => {
    const { textarea, racine } = await monter();

    expect(ofDay).toHaveBeenCalledWith('2026-07-10');
    expect(textarea.value).toBe('Apporter la rallonge');
    expect(racine.textContent).toContain('20/280');
  });

  it('saves the draft with the stamp it was read with and says so', async () => {
    const { fixture, textarea, boutons } = await monter();
    textarea.value = 'Rallonge et rouleau';
    textarea.dispatchEvent(new Event('input'));
    await fixture.whenStable();

    boutons()[0].click();
    await fixture.whenStable();

    expect(save).toHaveBeenCalledWith(KEY, 'Rallonge et rouleau', NOTE.modifieLe);
    expect(notify).toHaveBeenCalledWith(expect.objectContaining({ variant: 'success' }));
    expect(ofDay).toHaveBeenCalledTimes(2);
  });

  it('deletes the note and reads the day again', async () => {
    const { fixture, boutons } = await monter();

    boutons()[1].click();
    await fixture.whenStable();

    expect(remove).toHaveBeenCalledWith(KEY);
    expect(notify).toHaveBeenCalledWith(expect.objectContaining({ variant: 'success' }));
    expect(ofDay).toHaveBeenCalledTimes(2);
  });

  it('offers no deletion when the seat has no note', async () => {
    ofDay.mockResolvedValue([]);
    const { boutons } = await monter();

    expect(boutons()).toHaveLength(1);
  });

  it('says a refusal of the server and stays as it was', async () => {
    save.mockRejectedValueOnce(new Error('Note trop longue'));
    const { fixture, racine, boutons } = await monter();

    boutons()[0].click();
    await fixture.whenStable();

    expect(racine.textContent).toContain('Note trop longue');
    expect(notify).not.toHaveBeenCalled();
  });

  describe('when somebody else wrote the note meanwhile', () => {
    const stale = () =>
      new ApiError(
        409,
        'conflict',
        'Note modifiée',
        CODE_MODIFICATION_CONCURRENTE,
        '2026-07-02T09:00:00Z',
      );

    it('writes again on the stamp it was given when the user overwrites', async () => {
      save.mockRejectedValueOnce(stale());
      askThreeWay.mockResolvedValue(true);
      const { fixture, boutons } = await monter();

      boutons()[0].click();
      await fixture.whenStable();

      expect(save).toHaveBeenLastCalledWith(KEY, 'Apporter la rallonge', '2026-07-02T09:00:00Z');
      expect(notify).toHaveBeenCalledTimes(1);
    });

    it('reads the day again and writes nothing when the user reloads', async () => {
      save.mockRejectedValueOnce(stale());
      askThreeWay.mockResolvedValue(false);
      const { fixture, boutons } = await monter();

      boutons()[0].click();
      await fixture.whenStable();

      expect(save).toHaveBeenCalledTimes(1);
      expect(ofDay).toHaveBeenCalledTimes(2);
      expect(notify).not.toHaveBeenCalled();
    });

    it('does nothing when the user dismisses the question', async () => {
      save.mockRejectedValueOnce(stale());
      askThreeWay.mockResolvedValue(null);
      const { fixture, boutons } = await monter();

      boutons()[0].click();
      await fixture.whenStable();

      expect(save).toHaveBeenCalledTimes(1);
      expect(ofDay).toHaveBeenCalledTimes(1);
    });
  });
});
