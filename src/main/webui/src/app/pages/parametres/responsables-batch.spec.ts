import { provideZonelessChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ComptesApi } from '../../core/api/comptes-api';
import { ResultatResponsables } from '../../core/models';
import { NotificationService } from '../../core/notification.service';
import { ResponsablesBatch } from './responsables-batch';

const APERCU: ResultatResponsables = {
  applique: false,
  lignes: [
    {
      numero: 1,
      email: 'a@x.fr',
      stands: ['Buvette'],
      standsAjoutes: ['Buvette'],
      compteACreer: true,
      droitExistant: false,
      droitAAccorder: true,
      invitationAEnvoyer: true,
      refus: null,
    },
    {
      numero: 2,
      email: null,
      stands: [],
      standsAjoutes: [],
      compteACreer: false,
      droitExistant: false,
      droitAAccorder: false,
      invitationAEnvoyer: false,
      refus: 'Adresse e-mail invalide.',
    },
  ],
};

describe('ResponsablesBatch', () => {
  const api = { previewResponsables: vi.fn(), inviteResponsables: vi.fn() };

  beforeEach(() => {
    api.previewResponsables.mockReset().mockResolvedValue(APERCU);
    api.inviteResponsables.mockReset().mockResolvedValue({ ...APERCU, applique: true });
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        { provide: ComptesApi, useValue: api },
        { provide: NotificationService, useValue: { notify: vi.fn() } },
      ],
    });
  });

  it('reads the list first, writes nothing, and only confirms what was previewed', async () => {
    const fixture = TestBed.createComponent(ResponsablesBatch);
    const batch = fixture.componentInstance;
    const applied = vi.fn();
    batch.applied.subscribe(applied);

    batch['text'].set('a@x.fr ; Buvette');
    await batch['preview']();
    fixture.detectChanges();
    expect(api.previewResponsables).toHaveBeenCalledWith('a@x.fr ; Buvette');
    expect(api.inviteResponsables).not.toHaveBeenCalled();
    expect(batch['accepted']()).toBe(1);
    expect(batch['refus']()).toBe(1);
    expect(fixture.nativeElement.textContent).toContain('Confirmer et envoyer');

    // An edited list is no longer the one that was read.
    batch['edit']('a@x.fr ; Autre');
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).not.toContain('Confirmer et envoyer');

    await batch['preview']();
    await batch['apply']();
    expect(api.inviteResponsables).toHaveBeenCalledWith('a@x.fr ; Autre');
    expect(applied).toHaveBeenCalledTimes(1);

    // Once applied, the lines say what was done and the list is cleared.
    fixture.detectChanges();
    const done = fixture.nativeElement.textContent;
    expect(done).toContain('compte créé');
    expect(done).toContain('droit accordé');
    expect(done).toContain('invitation envoyée');
    expect(done).not.toContain('compte à créer');
    expect(done).not.toContain('invitation par e-mail');
    expect(batch['text']()).toBe('');
    expect(fixture.nativeElement.querySelector('textarea').value).toBe('');
  });

  it('names the missing list instead of calling the server', async () => {
    const fixture = TestBed.createComponent(ResponsablesBatch);
    await fixture.componentInstance['preview']();
    expect(api.previewResponsables).not.toHaveBeenCalled();
  });
});
