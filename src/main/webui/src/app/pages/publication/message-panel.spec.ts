// « Message à l'équipe »: the count and the list before anything leaves, the
// confirmation that repeats the count, one key per send, a selection that moved
// refused and read again, and the date the words stay on show.

import { provideZonelessChangeDetection, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { TeamMessageApi } from '../../core/api/team-message-api';
import { EditionStore } from '../../core/edition.store';
import { ReferenceDataStore } from '../../core/reference-data.store';
import { SolverJobService } from '../../core/solver-job.service';
import { ConfirmService } from '../../shared/confirm-dialog';
import { provideSession } from '../../core/testing/session';
import { MessagePanel } from './message-panel';
import { dayAfter } from './team-message';

const preview = {
  nombre: 2,
  sansEmail: 1,
  destinataires: [
    { animateurId: 'A', nomAffiche: 'Alice Martin', aEmail: true },
    { animateurId: 'C', nomAffiche: 'Chloé Durand', aEmail: false },
  ],
};

describe('MessagePanel', () => {
  const api = { preview: vi.fn(), send: vi.fn(), history: vi.fn() };
  const confirm = { ask: vi.fn() };
  const inactive = signal(false);
  let fixture: ComponentFixture<MessagePanel>;
  let panel: MessagePanel;

  beforeEach(() => {
    inactive.set(false);
    for (const stub of [api.preview, api.send, api.history, confirm.ask]) {
      stub.mockReset();
    }
    api.preview.mockResolvedValue(preview);
    api.history.mockResolvedValue([]);
    api.send.mockResolvedValue({
      id: 1,
      destinataires: 2,
      envoyes: 1,
      sansEmail: [preview.destinataires[1]],
      echecs: [],
    });
    confirm.ask.mockResolvedValue(true);
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideRouter([]),
        provideSession(),
        { provide: TeamMessageApi, useValue: api },
        { provide: ConfirmService, useValue: confirm },
        { provide: EditionStore, useValue: { inactive } },
        { provide: SolverJobService, useValue: { editingLocked: () => false } },
        {
          provide: ReferenceDataStore,
          useValue: {
            reload: vi.fn().mockResolvedValue(undefined),
            creneaux: () => [],
            stands: () => [],
            typologies: () => [],
          },
        },
      ],
    });
    fixture = TestBed.createComponent(MessagePanel);
    panel = fixture.componentInstance;
    fixture.detectChanges();
  });

  async function write(): Promise<void> {
    panel['subject'].set('Les portes ouvrent à 8 h 30');
    panel['text'].set('Soyez là à 8 h.');
    await panel['showRecipients']();
    fixture.detectChanges();
  }

  it('shows the exact count and the people before anything can be sent', async () => {
    expect(panel['readyToSend']()).toBe(false);

    await write();

    const text = (fixture.nativeElement as HTMLElement).textContent!;
    expect(api.preview).toHaveBeenCalledWith('TOUS', null);
    expect(text).toContain('Alice Martin');
    expect(text).toContain('Chloé Durand');
    expect(text).toContain('Envoyer à 2 personne(s)');
    expect(panel['readyToSend']()).toBe(true);
  });

  it('asks for a new preview as soon as the scope changes', async () => {
    await write();

    panel['chooseScope']('STAND');

    expect(panel['preview']()).toBeNull();
    expect(panel['readyToSend']()).toBe(false);
    expect(panel['readyToPreview']()).toBe(false);
    panel['chooseValue']('S1');
    expect(panel['readyToPreview']()).toBe(true);
  });

  it('confirms with the count, then sends the count it showed under one key', async () => {
    await write();

    await panel['send']();

    // Two selected, one without an address: the confirmation says both numbers.
    const question = confirm.ask.mock.calls[0][0];
    expect(question.message).toContain('part par e-mail à 1 personne(s)');
    expect(question.message).toContain('Les personnes sans adresse e-mail (1) ne recevront rien');
    expect(question.confirmLabel).toBe('Envoyer à 1 personne(s)');
    const demande = api.send.mock.calls[0][0];
    expect(demande).toMatchObject({
      perimetre: 'TOUS',
      objet: 'Les portes ouvrent à 8 h 30',
      texte: 'Soyez là à 8 h.',
      nombreAttendu: 2,
    });
    expect(demande.cle).toBeTruthy();
    // The report names who had no address; the form is emptied for the next message.
    expect(panel['report']()?.sansEmail[0].nomAffiche).toBe('Chloé Durand');
    expect(panel['subject']()).toBe('');
    expect(panel['preview']()).toBeNull();
  });

  it('sends nothing when the confirmation is declined', async () => {
    confirm.ask.mockResolvedValue(false);
    await write();

    await panel['send']();

    expect(api.send).not.toHaveBeenCalled();
  });

  it('keeps the words on show for 7 days by default, and sends no date once emptied', async () => {
    expect(panel['displayUntil']()).toBe(dayAfter(new Date(), 7));
    await write();
    await panel['send']();
    expect(api.send.mock.calls[0][0].afficherJusquau).toBe(dayAfter(new Date(), 7));

    await write();
    panel['displayUntil'].set('');
    await panel['send']();
    expect(api.send.mock.calls[1][0].afficherJusquau).toBeNull();
  });

  it('says the selection moved and reads the people again when the server refuses the count', async () => {
    await write();
    api.send.mockRejectedValue(new Error('La sélection a changé'));
    api.preview.mockResolvedValue({ ...preview, nombre: 3 });

    await panel['send']();

    expect(panel['error']()).not.toBe('');
    expect(panel['preview']()?.nombre).toBe(3);
    expect(api.send).toHaveBeenCalledTimes(1);
  });

  it('keeps the send button off on an inactive edition', async () => {
    inactive.set(true);
    await write();

    const button = (fixture.nativeElement as HTMLElement).querySelector(
      'button[aria-describedby="message-edition-inactive"]',
    ) as HTMLButtonElement;
    expect(button.disabled).toBe(true);
  });
});
